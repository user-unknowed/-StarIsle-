"""
test_payment_service.py - 支付宝「支持一下」收款服务单元测试

所属模块：ai-engine/tests
功能简述：
    验证 app/services/payment_service.py 的支付能力与安全约束：
      1. 配置判定：开关/AppID/密钥齐备才可用
      2. precreate：金额上下限校验、订单落库（降级内存）、业务错误抛出
      3. query：以支付宝结果更新本地订单，查询失败时回退本地记录
      4. verify_notify / apply_notify：RSA2 验签、金额一致性校验
      5. _call_gateway：请求签名、notify_url 注入、响应验签与异常处理
测试对象：app.services.payment_service.PaymentService

说明：测试不连接真实 MongoDB 与支付宝网关，订单存储走降级内存模式，
      网关调用通过 httpx.Client 替身与本地生成的 RSA 密钥完成。
"""
import base64
import json
from urllib.parse import parse_qsl

import pytest
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa

import app.services.payment_service as payment_module
from app.services.payment_service import PaymentService

_ALIPAY_ENV_KEYS = (
    "SUPPORT_ENABLED",
    "ALIPAY_APP_ID",
    "ALIPAY_PRIVATE_KEY",
    "ALIPAY_PUBLIC_KEY",
    "ALIPAY_GATEWAY",
    "ALIPAY_SIGN_TYPE",
    "ALIPAY_NOTIFY_URL",
)


class _UnavailableDB:
    """数据库替身：获取集合即失败，使服务进入降级内存模式。"""

    def get_collection(self, collection_name):
        raise RuntimeError("test: database unavailable")


def _clear_alipay_env(monkeypatch):
    for key in _ALIPAY_ENV_KEYS:
        monkeypatch.delenv(key, raising=False)


def _new_service(monkeypatch):
    monkeypatch.setattr(payment_module, "get_db_connection", lambda: _UnavailableDB())
    return PaymentService()


def _new_configured_service(monkeypatch, keys, notify_url=None):
    _clear_alipay_env(monkeypatch)
    monkeypatch.setenv("SUPPORT_ENABLED", "true")
    monkeypatch.setenv("ALIPAY_APP_ID", "2021000000000000")
    monkeypatch.setenv("ALIPAY_PRIVATE_KEY", keys["app_private"])
    monkeypatch.setenv("ALIPAY_PUBLIC_KEY", keys["gateway_public"])
    monkeypatch.setenv("ALIPAY_SIGN_TYPE", "RSA2")
    if notify_url:
        monkeypatch.setenv("ALIPAY_NOTIFY_URL", notify_url)
    return _new_service(monkeypatch)


def _generate_keypair():
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    private_pem = key.private_bytes(
        serialization.Encoding.PEM,
        serialization.PrivateFormat.PKCS8,
        serialization.NoEncryption(),
    ).decode("utf-8")
    public_pem = key.public_key().public_bytes(
        serialization.Encoding.PEM,
        serialization.PublicFormat.SubjectPublicKeyInfo,
    ).decode("utf-8")
    return private_pem, public_pem


@pytest.fixture(scope="module")
def keys():
    """应用密钥对（请求签名）与网关密钥对（响应/通知验签）。"""
    app_private, app_public = _generate_keypair()
    gateway_private, gateway_public = _generate_keypair()
    return {
        "app_private": app_private,
        "app_public": app_public,
        "gateway_private": gateway_private,
        "gateway_public": gateway_public,
    }


@pytest.fixture
def service(monkeypatch):
    """未配置支付（默认关闭）的服务实例。"""
    _clear_alipay_env(monkeypatch)
    return _new_service(monkeypatch)


def _sign(content: str, private_pem: str) -> str:
    key = serialization.load_pem_private_key(private_pem.encode("utf-8"), password=None)
    signature = key.sign(content.encode("utf-8"), padding.PKCS1v15(), hashes.SHA256())
    return base64.b64encode(signature).decode("utf-8")


def _sign_content(values, private_pem: str) -> str:
    """与 _build_sign_content 一致的待签名内容（key 字典序、跳过空值）。"""
    content = "&".join(
        f"{k}={str(values[k])}" for k in sorted(values) if str(values[k]) != ""
    )
    return _sign(content, private_pem)


class _FakeResponse:
    def __init__(self, content: bytes):
        self.content = content

    def raise_for_status(self):
        return None


def _patch_client(monkeypatch, content: bytes):
    """替换 httpx.Client，返回捕获的请求表单。"""
    captured = {}

    class _FakeClient:
        def __init__(self, *args, **kwargs):
            pass

        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc, tb):
            return False

        def post(self, url, data=None):
            captured["url"] = url
            captured["data"] = data
            return _FakeResponse(content)

    monkeypatch.setattr(payment_module.httpx, "Client", lambda *a, **k: _FakeClient())
    return captured


def _precreate_response(qr_code: str = "https://qr.alipay.com/test") -> dict:
    return {"code": "10000", "msg": "Success", "qr_code": qr_code}


def _patch_precreate(monkeypatch, service, node):
    monkeypatch.setattr(
        service,
        "_call_gateway",
        lambda method, biz_content: {"alipay_trade_precreate_response": node},
    )


def _create_order(service, monkeypatch, amount: float = 1.0) -> str:
    _patch_precreate(monkeypatch, service, _precreate_response())
    return service.precreate("user-1", amount)["out_trade_no"]


def _notify_params(keys, **overrides) -> dict:
    params = {
        "out_trade_no": "SUP20260101120000ABCDEF",
        "trade_status": "TRADE_SUCCESS",
        "total_amount": "1.00",
    }
    params.update(overrides)
    params["sign"] = _sign_content(params, keys["gateway_private"])
    params["sign_type"] = "RSA2"
    return params


# ==================== 配置判定 ====================

def test_is_configured_false_without_env(service):
    """默认未开启且无密钥时不可用。"""
    assert service.is_configured() is False


def test_is_configured_requires_all_fields(monkeypatch, keys):
    """开关、AppID、私钥、公钥齐备才为 True。"""
    configured = _new_configured_service(monkeypatch, keys)
    assert configured.is_configured() is True

    monkeypatch.delenv("ALIPAY_PUBLIC_KEY")
    missing_key = _new_service(monkeypatch)
    assert missing_key.is_configured() is False

    monkeypatch.setenv("SUPPORT_ENABLED", "false")
    disabled = _new_service(monkeypatch)
    assert disabled.is_configured() is False


# ==================== precreate ====================

def test_precreate_rejects_out_of_range_amount(service):
    """金额超出 0.01~200 元时直接拒绝，不触达网关。"""
    for bad_amount in (0, -1, 200.01, 1000):
        with pytest.raises(ValueError, match="金额需在"):
            service.precreate("user-1", bad_amount)


def test_precreate_success_saves_order(monkeypatch, service):
    """预下单成功：金额四舍五入、订单落库、状态与码串正确。"""
    _patch_precreate(service=service, monkeypatch=monkeypatch, node=_precreate_response("qr-123"))

    result = service.precreate("user-1", 12.345, note="x" * 30)

    assert result["amount"] == 12.35
    assert result["status"] == "WAIT_BUYER_PAY"
    assert result["qr_code"] == "qr-123"
    assert result["out_trade_no"].startswith("SUP")

    order = service._get_order(result["out_trade_no"])
    assert order["user_id"] == "user-1"
    assert order["amount"] == 12.35
    # 备注截断为前 20 字符拼入 subject
    assert order["subject"] == "星屿·支持一下（" + "x" * 20 + "）"
    assert order["paid_at"] is None


def test_precreate_accepts_upper_bound(monkeypatch, service):
    """200 元上限本身应被接受。"""
    _patch_precreate(service=service, monkeypatch=monkeypatch, node=_precreate_response())
    assert service.precreate("user-1", 200.0)["amount"] == 200.0


def test_precreate_raises_on_business_error(monkeypatch, service):
    """支付宝返回非 10000 时抛出带业务信息的 RuntimeError。"""
    _patch_precreate(
        service=service,
        monkeypatch=monkeypatch,
        node={"code": "40004", "sub_msg": "交易创建失败"},
    )
    with pytest.raises(RuntimeError, match="交易创建失败"):
        service.precreate("user-1", 1.0)


# ==================== query ====================

def test_query_updates_order_from_gateway(monkeypatch, service):
    """查询成功：以网关状态更新本地订单并记录 paid_at。"""
    out_trade_no = _create_order(service, monkeypatch, amount=1.0)
    monkeypatch.setattr(
        service,
        "_call_gateway",
        lambda method, biz_content: {
            "alipay_trade_query_response": {
                "code": "10000",
                "trade_status": "TRADE_SUCCESS",
                "trade_no": "T-100",
            }
        },
    )

    result = service.query(out_trade_no)

    assert result["status"] == "TRADE_SUCCESS"
    assert result["trade_no"] == "T-100"
    order = service._get_order(out_trade_no)
    assert order["status"] == "TRADE_SUCCESS"
    assert order["paid_at"] is not None


def test_query_falls_back_to_local_order_on_business_error(monkeypatch, service):
    """网关报错但本地有订单时，返回本地状态而非抛异常。"""
    out_trade_no = _create_order(service, monkeypatch)
    monkeypatch.setattr(
        service,
        "_call_gateway",
        lambda method, biz_content: {
            "alipay_trade_query_response": {"code": "40004", "sub_msg": "订单不存在"}
        },
    )

    result = service.query(out_trade_no)
    assert result["out_trade_no"] == out_trade_no
    assert result["status"] == "WAIT_BUYER_PAY"


def test_query_raises_when_local_order_absent(monkeypatch, service):
    """网关报错且本地无订单时抛出 RuntimeError。"""
    monkeypatch.setattr(
        service,
        "_call_gateway",
        lambda method, biz_content: {
            "alipay_trade_query_response": {"code": "40004", "sub_msg": "订单不存在"}
        },
    )
    with pytest.raises(RuntimeError, match="订单不存在"):
        service.query("SUP-NOT-EXIST")


# ==================== 异步通知 ====================

def test_verify_notify_accepts_valid_signature(monkeypatch, keys):
    """RSA2 验签通过。"""
    configured = _new_configured_service(monkeypatch, keys)
    assert configured.verify_notify(_notify_params(keys)) is True


def test_verify_notify_rejects_wrong_sign_type(monkeypatch, keys):
    """sign_type 与配置不一致时拒绝。"""
    configured = _new_configured_service(monkeypatch, keys)
    params = _notify_params(keys)
    params["sign_type"] = "RSA"
    assert configured.verify_notify(params) is False


def test_verify_notify_rejects_tampered_params(monkeypatch, keys):
    """签名后篡改参数应验签失败。"""
    configured = _new_configured_service(monkeypatch, keys)
    params = _notify_params(keys)
    params["total_amount"] = "2.00"
    assert configured.verify_notify(params) is False


def test_verify_notify_rejects_malformed_signature(monkeypatch, keys):
    """非法 Base64 签名不抛异常，返回 False。"""
    configured = _new_configured_service(monkeypatch, keys)
    params = _notify_params(keys)
    params["sign"] = "!!!not-base64!!!"
    assert configured.verify_notify(params) is False


def test_apply_notify_marks_order_paid(monkeypatch, service):
    """金额一致且状态成功时更新订单。"""
    out_trade_no = _create_order(service, monkeypatch, amount=1.0)
    params = {
        "out_trade_no": out_trade_no,
        "trade_status": "TRADE_SUCCESS",
        "trade_no": "T-200",
        "total_amount": "1.00",
    }
    assert service.apply_notify(params) is True

    order = service._get_order(out_trade_no)
    assert order["status"] == "TRADE_SUCCESS"
    assert order["trade_no"] == "T-200"
    assert order["paid_at"] is not None


def test_apply_notify_rejects_amount_mismatch(monkeypatch, service):
    """通知金额与订单不一致时拒绝更新。"""
    out_trade_no = _create_order(service, monkeypatch, amount=1.0)
    params = {
        "out_trade_no": out_trade_no,
        "trade_status": "TRADE_SUCCESS",
        "trade_no": "T-201",
        "total_amount": "2.00",
    }
    assert service.apply_notify(params) is False
    assert service._get_order(out_trade_no)["status"] == "WAIT_BUYER_PAY"


def test_apply_notify_requires_out_trade_no(service):
    """缺少商户订单号时直接返回 False。"""
    assert service.apply_notify({"trade_status": "TRADE_SUCCESS"}) is False


def test_apply_notify_ignores_non_success_status(monkeypatch, service):
    """非成功状态不落库，但通知本身视为已处理。"""
    out_trade_no = _create_order(service, monkeypatch, amount=1.0)
    params = {
        "out_trade_no": out_trade_no,
        "trade_status": "WAIT_BUYER_PAY",
        "total_amount": "1.00",
    }
    assert service.apply_notify(params) is True
    assert service._get_order(out_trade_no)["status"] == "WAIT_BUYER_PAY"


# ==================== 网关调用 ====================

def test_call_gateway_signs_request_and_injects_notify_url(monkeypatch, keys):
    """请求带签名，precreate 注入 notify_url，响应验签通过。"""
    service = _new_configured_service(monkeypatch, keys, notify_url="https://example.com/notify")
    node = _precreate_response("qr-gateway")
    payload = {
        "alipay_trade_precreate_response": node,
        "sign": _sign_content(node, keys["gateway_private"]),
    }
    captured = _patch_client(monkeypatch, json.dumps(payload).encode("utf-8"))

    result = service._call_gateway("alipay.trade.precreate", {"out_trade_no": "SUP1"})

    assert result["alipay_trade_precreate_response"]["qr_code"] == "qr-gateway"
    form = dict(parse_qsl(captured["data"]))
    assert form["method"] == "alipay.trade.precreate"
    assert form["app_id"] == "2021000000000000"
    assert form["notify_url"] == "https://example.com/notify"
    assert form["sign"]


def test_call_gateway_omits_notify_url_for_query(monkeypatch, keys):
    """非 precreate 方法不注入 notify_url。"""
    service = _new_configured_service(monkeypatch, keys, notify_url="https://example.com/notify")
    node = {"code": "10000", "trade_status": "WAIT_BUYER_PAY"}
    payload = {
        "alipay_trade_query_response": node,
        "sign": _sign_content(node, keys["gateway_private"]),
    }
    captured = _patch_client(monkeypatch, json.dumps(payload).encode("utf-8"))

    service._call_gateway("alipay.trade.query", {"out_trade_no": "SUP1"})

    form = dict(parse_qsl(captured["data"]))
    assert "notify_url" not in form


def test_call_gateway_rejects_bad_response_signature(monkeypatch, keys):
    """响应签名与应用私钥不匹配（非网关私钥）时拒绝。"""
    service = _new_configured_service(monkeypatch, keys)
    node = _precreate_response()
    payload = {
        "alipay_trade_precreate_response": node,
        "sign": _sign_content(node, keys["app_private"]),
    }
    _patch_client(monkeypatch, json.dumps(payload).encode("utf-8"))

    with pytest.raises(RuntimeError, match="验签失败"):
        service._call_gateway("alipay.trade.precreate", {"out_trade_no": "SUP1"})


def test_call_gateway_rejects_non_json_response(monkeypatch, keys):
    """网关返回 HTML 等非 JSON 内容时抛出可读错误。"""
    service = _new_configured_service(monkeypatch, keys)
    _patch_client(monkeypatch, b"<html>gateway error</html>")

    with pytest.raises(RuntimeError, match="非 JSON"):
        service._call_gateway("alipay.trade.precreate", {"out_trade_no": "SUP1"})


def test_call_gateway_requires_configuration(service):
    """未配置时网关调用直接拒绝。"""
    with pytest.raises(RuntimeError, match="支付功能暂未开通"):
        service._call_gateway("alipay.trade.query", {"out_trade_no": "SUP1"})


# ==================== 内部工具 ====================

def test_gen_out_trade_no_format(service):
    """商户订单号：SUP + 14 位时间戳 + 6 位十六进制。"""
    import re

    out_trade_no = service._gen_out_trade_no()
    assert re.fullmatch(r"SUP\d{14}[0-9A-F]{6}", out_trade_no)


def test_build_sign_content_sorts_and_skips_empty():
    """待签名内容按 key 字典序拼接，跳过空值。"""
    assert PaymentService._build_sign_content({"b": "2", "a": "1", "c": ""}) == "a=1&b=2"
    assert PaymentService._build_sign_content({"a": "1", "b": None}) == "a=1"


def test_verify_sign_returns_false_for_garbage(monkeypatch, keys):
    """非法签名内容不抛异常，返回 False。"""
    service = _new_configured_service(monkeypatch, keys)
    assert service._verify_sign("content", "not-base64") is False
