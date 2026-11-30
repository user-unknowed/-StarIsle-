"""
payment_service.py - 支付宝「支持一下」收款服务（订单码支付）

所属模块：ai-engine/app/services
功能简述：
    对接支付宝开放平台订单码支付（alipay.trade.precreate）：
    - precreate：预下单生成付款二维码码串（用户主扫）
    - query：查询订单支付状态（以查询结果为准，前台状态不可信）
    - verify_notify：异步通知验签（生产环境可选启用）
    签名采用 RSA2（SHA256WithRSA），私钥仅存服务端环境变量。
依赖关系：
    - cryptography：RSA 签名与验签
    - httpx：调用支付宝网关
    - app.utils.db_connection：订单存储（MongoDB 不可用时降级内存字典）
安全红线：
    - 私钥禁止存客户端、禁止写日志、禁止提交公共仓库
    - 支付结果以支付宝异步通知或交易查询接口为准
"""
import base64
import json
import os
import time
import uuid
from datetime import datetime
from typing import Dict, Optional
from urllib.parse import urlencode

import httpx
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding

from app.utils.db_connection import get_db_connection

# 单笔金额上下限（元）：未成年人保护，上限 200 元
MIN_AMOUNT = 0.01
MAX_AMOUNT = 200.0

# 订单超时时间（支付宝 timeout_express）：30 分钟
TIMEOUT_EXPRESS = "30m"

# 默认网关：沙箱环境；生产环境通过 ALIPAY_GATEWAY 覆盖
GATEWAY_SANDBOX = "https://openapi-sandbox.dl.alipaydev.com/gateway.do"
GATEWAY_PROD = "https://openapi.alipay.com/gateway.do"


class PaymentService:
    """
    支付宝订单码支付服务

    未配置（SUPPORT_ENABLED != true 或缺少密钥）时 is_configured() 为 False，
    接口层据此返回「支付功能暂未开通」，不影响其余业务。
    """

    def __init__(self):
        # 订单存储：MongoDB 集合 + 降级内存字典
        self.db = get_db_connection()
        self.collection_name = "support_orders"
        self._in_memory_orders: Dict[str, Dict] = {}
        self._fallback_mode = False
        try:
            self.db.get_collection(self.collection_name)
        except Exception:
            self._fallback_mode = True
            print("[PaymentService] DB not available, entering fallback mode")

        # 支付宝配置（来自环境变量）
        self._enabled = os.getenv("SUPPORT_ENABLED", "false").strip().lower() == "true"
        self._app_id = os.getenv("ALIPAY_APP_ID", "").strip()
        self._gateway = os.getenv("ALIPAY_GATEWAY", GATEWAY_SANDBOX).strip()
        self._sign_type = os.getenv("ALIPAY_SIGN_TYPE", "RSA2").strip().upper()
        self._notify_url = os.getenv("ALIPAY_NOTIFY_URL", "").strip()
        self._private_key_pem = os.getenv("ALIPAY_PRIVATE_KEY", "").strip()
        self._alipay_public_key_pem = os.getenv("ALIPAY_PUBLIC_KEY", "").strip()

    # ==================== 配置状态 ====================

    def is_configured(self) -> bool:
        """支付功能是否可用（开关开启且密钥齐备）。"""
        return (
            self._enabled
            and bool(self._app_id)
            and bool(self._private_key_pem)
            and bool(self._alipay_public_key_pem)
        )

    # ==================== 对外方法 ====================

    def precreate(self, user_id: str, amount: float, note: str = "") -> Dict:
        """
        预下单：生成付款二维码码串。

        Args:
            user_id: 支持者用户 ID
            amount: 支持金额（元，0.01~200）
            note: 备注（可选，用于 subject 附加说明）

        Returns:
            Dict: {out_trade_no, qr_code, amount, status, created_at}

        Raises:
            RuntimeError: 支付未配置或支付宝返回业务错误
        """
        amount = round(float(amount), 2)
        if amount < MIN_AMOUNT or amount > MAX_AMOUNT:
            raise ValueError(f"金额需在 {MIN_AMOUNT}~{MAX_AMOUNT} 元之间")

        out_trade_no = self._gen_out_trade_no()
        subject = "星屿·支持一下"
        if note:
            subject = f"{subject}（{note[:20]}）"

        biz_content = {
            "out_trade_no": out_trade_no,
            "total_amount": f"{amount:.2f}",
            "subject": subject,
            "timeout_express": TIMEOUT_EXPRESS,
        }
        resp = self._call_gateway("alipay.trade.precreate", biz_content)

        node = resp.get("alipay_trade_precreate_response") or {}
        code = node.get("code", "")
        if code != "10000":
            raise RuntimeError(node.get("sub_msg") or node.get("msg") or "支付宝预下单失败")

        qr_code = node.get("qr_code", "")
        order = {
            "_id": out_trade_no,
            "user_id": user_id,
            "amount": amount,
            "subject": subject,
            "status": "WAIT_BUYER_PAY",
            "qr_code": qr_code,
            "trade_no": None,
            "paid_at": None,
            "created_at": datetime.utcnow(),
        }
        self._save_order(order)

        return {
            "out_trade_no": out_trade_no,
            "qr_code": qr_code,
            "amount": amount,
            "status": "WAIT_BUYER_PAY",
            "created_at": order["created_at"].isoformat(),
        }

    def query(self, out_trade_no: str) -> Dict:
        """
        查询订单支付状态（支付宝官方结果，唯一可信来源）。

        Args:
            out_trade_no: 商户订单号

        Returns:
            Dict: {out_trade_no, status, trade_no, paid_at}

        Raises:
            RuntimeError: 支付宝返回业务错误
        """
        resp = self._call_gateway("alipay.trade.query", {"out_trade_no": out_trade_no})
        node = resp.get("alipay_trade_query_response") or {}
        code = node.get("code", "")
        if code != "10000":
            # 订单不存在等场景：返回本地记录状态，不视为致命错误
            local = self._get_order(out_trade_no)
            if local:
                return self._serialize_order(local)
            raise RuntimeError(node.get("sub_msg") or node.get("msg") or "查询订单失败")

        status = node.get("trade_status", "WAIT_BUYER_PAY")
        trade_no = node.get("trade_no", "")
        self._update_order(out_trade_no, status, trade_no)

        local = self._get_order(out_trade_no)
        result = self._serialize_order(local) if local else {
            "out_trade_no": out_trade_no,
            "status": status,
            "trade_no": trade_no,
            "paid_at": None,
        }
        result["status"] = status
        result["trade_no"] = trade_no
        return result

    def verify_notify(self, params: Dict[str, str]) -> bool:
        """
        支付宝异步通知验签（RSA2）。

        Args:
            params: 通知表单参数（含 sign / sign_type）

        Returns:
            bool: 验签通过返回 True
        """
        sign = params.get("sign", "")
        sign_type = params.get("sign_type", "")
        if sign_type and sign_type.upper() != self._sign_type:
            return False
        content = self._build_sign_content({k: v for k, v in params.items() if k not in ("sign", "sign_type")})
        return self._verify_sign(content, sign)

    def apply_notify(self, params: Dict[str, str]) -> bool:
        """
        处理已验签通过的异步通知：更新本地订单状态。

        仅当通知金额与本地订单一致且状态为成功类时才落库。

        Args:
            params: 已验签的通知参数

        Returns:
            bool: 处理成功返回 True
        """
        out_trade_no = params.get("out_trade_no", "")
        trade_status = params.get("trade_status", "")
        trade_no = params.get("trade_no", "")
        if not out_trade_no:
            return False
        order = self._get_order(out_trade_no)
        if order and abs(float(params.get("total_amount", 0)) - float(order.get("amount", 0))) > 0.001:
            return False
        if trade_status in ("TRADE_SUCCESS", "TRADE_FINISHED"):
            self._update_order(out_trade_no, trade_status, trade_no)
        return True

    # ==================== 内部实现 ====================

    def _gen_out_trade_no(self) -> str:
        """生成商户订单号：SUP + 时间戳 + 6 位随机。"""
        stamp = time.strftime("%Y%m%d%H%M%S", time.localtime())
        return f"SUP{stamp}{uuid.uuid4().hex[:6].upper()}"

    def _load_private_key(self):
        """从环境变量加载应用私钥（PKCS8 PEM）。"""
        if not self._private_key_pem:
            raise RuntimeError("支付宝应用私钥未配置")
        try:
            return serialization.load_pem_private_key(
                self._private_key_pem.encode("utf-8"), password=None
            )
        except Exception as e:
            raise RuntimeError("支付宝应用私钥格式错误") from e

    def _load_alipay_public_key(self):
        """从环境变量加载支付宝公钥（PEM）。"""
        if not self._alipay_public_key_pem:
            raise RuntimeError("支付宝公钥未配置")
        try:
            return serialization.load_pem_public_key(self._alipay_public_key_pem.encode("utf-8"))
        except Exception as e:
            raise RuntimeError("支付宝公钥格式错误") from e

    @staticmethod
    def _build_sign_content(params: Dict[str, str]) -> str:
        """按 key 字典序拼接 k=v，用 & 连接，生成待签名内容。"""
        return "&".join(f"{k}={params[k]}" for k in sorted(params) if params[k] not in (None, ""))

    def _sign(self, content: str) -> str:
        """RSA2（SHA256WithRSA）签名并 Base64 编码。"""
        try:
            private_key = self._load_private_key()
            signature = private_key.sign(
                content.encode("utf-8"),
                padding.PKCS1v15(),
                hashes.SHA256(),
            )
            return base64.b64encode(signature).decode("utf-8")
        except RuntimeError:
            raise
        except Exception as e:
            raise RuntimeError("支付宝签名失败") from e

    def _verify_sign(self, content: str, signature_b64: str) -> bool:
        """用支付宝公钥验证 RSA2 签名。"""
        try:
            public_key = self._load_alipay_public_key()
            public_key.verify(
                base64.b64decode(signature_b64),
                content.encode("utf-8"),
                padding.PKCS1v15(),
                hashes.SHA256(),
            )
            return True
        except Exception:
            return False

    def _call_gateway(self, method: str, biz_content: Dict) -> Dict:
        """
        调用支付宝网关：组装公共参数、签名、POST 表单、验签响应。

        Args:
            method: 支付宝接口名（如 alipay.trade.precreate）
            biz_content: 业务参数

        Returns:
            Dict: 已验签的响应 JSON

        Raises:
            RuntimeError: 未配置 / 网络失败 / 响应验签失败
        """
        if not self.is_configured():
            raise RuntimeError("支付功能暂未开通")

        params = {
            "app_id": self._app_id,
            "method": method,
            "format": "JSON",
            "charset": "utf-8",
            "sign_type": self._sign_type,
            "timestamp": time.strftime("%Y-%m-%d %H:%M:%S", time.localtime()),
            "version": "1.0",
            "biz_content": json.dumps(biz_content, ensure_ascii=False),
        }
        if self._notify_url and method == "alipay.trade.precreate":
            params["notify_url"] = self._notify_url

        params["sign"] = self._sign(self._build_sign_content(params))

        try:
            with httpx.Client(timeout=10.0) as client:
                resp = client.post(self._gateway, data=urlencode(params))
            resp.raise_for_status()
            # 容错解码：网关异常页可能返回非 UTF-8 编码
            text = resp.content.decode("utf-8", errors="replace")
        except Exception as e:
            raise RuntimeError(f"支付宝网关调用失败: {type(e).__name__}") from e

        try:
            data = json.loads(text)
        except Exception as e:
            # 网关对未注册 AppID/密钥不匹配的请求可能返回 HTML 错误页
            raise RuntimeError("支付宝网关返回非 JSON 响应（请检查 AppID 与应用私钥是否匹配）") from e

        # 响应验签：签名内容取响应业务节点（去掉 sign 字段）
        sign = data.get("sign", "")
        node_name = method.replace(".", "_") + "_response"
        node = data.get(node_name)
        if node is None:
            raise RuntimeError("支付宝响应缺少业务节点")
        content = self._build_sign_content({k: str(v) for k, v in node.items() if k != "sign"})
        if not self._verify_sign(content, sign):
            raise RuntimeError("支付宝响应验签失败")
        return data

    # ==================== 订单存储 ====================

    def _save_order(self, order: Dict) -> None:
        if self._fallback_mode:
            self._in_memory_orders[order["_id"]] = order
            return
        try:
            self.db.get_collection(self.collection_name).insert_one(order)
        except Exception:
            self._in_memory_orders[order["_id"]] = order

    def _get_order(self, out_trade_no: str) -> Optional[Dict]:
        if self._fallback_mode:
            return self._in_memory_orders.get(out_trade_no)
        try:
            return self.db.get_collection(self.collection_name).find_one({"_id": out_trade_no})
        except Exception:
            return self._in_memory_orders.get(out_trade_no)

    def _update_order(self, out_trade_no: str, status: str, trade_no: str = "") -> None:
        paid_at = datetime.utcnow() if status in ("TRADE_SUCCESS", "TRADE_FINISHED") else None
        update = {"status": status, "trade_no": trade_no, "paid_at": paid_at}
        if self._fallback_mode:
            order = self._in_memory_orders.get(out_trade_no)
            if order:
                order.update(update)
            return
        try:
            self.db.get_collection(self.collection_name).update_one(
                {"_id": out_trade_no}, {"$set": update}
            )
        except Exception:
            order = self._in_memory_orders.get(out_trade_no)
            if order:
                order.update(update)

    @staticmethod
    def _serialize_order(order: Dict) -> Dict:
        return {
            "out_trade_no": str(order["_id"]),
            "amount": order.get("amount"),
            "status": order.get("status", "WAIT_BUYER_PAY"),
            "trade_no": order.get("trade_no") or None,
            "paid_at": order["paid_at"].isoformat() if order.get("paid_at") else None,
        }
