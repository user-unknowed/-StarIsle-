"""
main.py - 星屿 AI 对话引擎 FastAPI 应用入口

所属模块：ai-engine/app
功能简述：
    定义 FastAPI 应用实例，统一装配 CORS 中间件、生命周期钩子、
    API 数据模型与各业务端点。提供 AI 对话、风险检测、情绪分析、
    话题卡片、WebSocket 实时对话及知识库管理（RAG 增强）等接口。
依赖关系：
    - app.skills：技能自动发现与路由
    - app.services：对话、风险检测、情绪分析、知识库等服务
    - app.utils：数据库连接等基础设施
    - dotenv：从 .env 文件加载环境变量
"""
import json
import os
import time
import uuid
from urllib.parse import parse_qsl
from dotenv import load_dotenv

# 加载环境变量：必须早于 transformers/huggingface_hub 导入，
# 否则 HF_ENDPOINT / HF_HUB_OFFLINE 等下载配置不会生效
load_dotenv()

from fastapi import FastAPI, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field
from typing import List, Dict, Optional
import importlib
import pkgutil
from app.skills.base_skill import BaseSkill
from app.skills.skill_router import SkillRouter
from app.services.chat_service import ChatService
from app.services.risk_detection_service import RiskDetectionService
from app.services.emotion_analysis_service import EmotionAnalysisService
from app.services.knowledge_service import KnowledgeService
from app.services.user_service import UserService
from app.services.community_service import CommunityService
from app.services.assessment_service import AssessmentService
from app.services.submission_service import SubmissionService
from app.services.emergency_service import EmergencyService
from app.services.mood_service import MoodService
from app.services.payment_service import PaymentService
from app.services.compliance_filter import (
    sanitize_reply,
    ensure_boundary,
    clean_chat_text,
    guard_privacy_claims,
    is_self_harm_method_request,
)
from contextlib import asynccontextmanager

def _autodiscover_skills():
    """
    自动发现并实例化所有已注册的 Fork Skills。

    扫描 app.skills 包下以 _adapter 或 _skill 结尾的模块，
    动态导入并收集其中 BaseSkill 的非抽象子类，逐一实例化后返回。

    Returns:
        List[BaseSkill]: 实例化后的技能对象列表
    """
    import app.skills as spkg
    found: List[BaseSkill] = []
    # 遍历 skills 包下的所有模块
    for _finder, name, _ispkg in pkgutil.iter_modules(spkg.__path__):
        # 仅处理适配器或技能模块，跳过其它辅助模块
        if not (name.endswith("_adapter") or name.endswith("_skill")): continue
        # 动态导入模块，失败则跳过并打印原因
        try: mod = importlib.import_module(f"app.skills.{name}")
        except Exception as e: print(f"[AI-Engine] 跳过 {name}: {e}"); continue
        # 遍历模块属性，收集 BaseSkill 的具体子类
        for attr in dir(mod):
            obj = getattr(mod, attr)
            if (isinstance(obj, type) and issubclass(obj, BaseSkill)
                    and obj is not BaseSkill and not getattr(obj, "__abstractmethods__", None)):
                # 实例化技能，失败则记录但不中断发现流程
                try: found.append(obj())
                except Exception as e: print(f"[AI-Engine] 实例化 {attr} 失败: {e}")
    print(f"[AI-Engine] 技能自动发现: {len(found)} 个 -> {[s.name for s in found]}")
    return found


# 初始化服务：在模块加载阶段创建各业务服务单例
# 知识库服务必须最先创建并注入 chat_service，保证对话检索与导入/搜索共用同一实例
knowledge_service = KnowledgeService()     # 知识库管理服务（单例）
chat_service = ChatService(knowledge_service=knowledge_service)  # 对话生成服务
risk_service = RiskDetectionService()      # 风险检测服务
emotion_service = EmotionAnalysisService() # 情绪分析服务
user_service = UserService()               # 用户服务
assessment_service = AssessmentService()   # 量表服务
submission_service = SubmissionService()   # 投稿服务
emergency_service = EmergencyService()     # 紧急求助服务
mood_service = MoodService()               # 情绪打卡服务
payment_service = PaymentService()         # 支付宝「支持一下」收款服务
community_service = CommunityService(user_service)  # 社区服务

@asynccontextmanager
async def lifespan(app: FastAPI):
    """
    FastAPI 生命周期上下文管理器，负责启动与关闭时的初始化和清理。

    启动阶段：加载知识库 JSON 文件、自动发现并注入 Fork Skills。
    关闭阶段：打印关闭日志。

    Args:
        app: FastAPI 应用实例
    Yields:
        在应用运行期间挂起，应用关闭后继续执行清理逻辑
    """
    # 启动时加载知识库：定位 data/knowledge_base.json 并导入
    print("[AI-Engine] 正在加载心理咨询知识库...")
    knowledge_file = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "data",
        "knowledge_base.json"
    )
    if os.path.exists(knowledge_file):
        # 知识库文件存在则导入，并打印导入条数
        count = await knowledge_service.import_from_json(knowledge_file)
        print(f"[AI-Engine] 知识库加载完成，共 {count} 条知识")
    else:
        # 文件缺失时使用空知识库，避免阻塞启动
        print("[AI-Engine] 知识库文件未找到，使用空知识库")

    # 加载独立心理健康知识库（与 knowledge_base.json 分离，互不覆盖）
    mh_kb_file = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "data",
        "knowledge_base_mental_health.json"
    )
    if os.path.exists(mh_kb_file):
        mh_count = await knowledge_service.import_from_json(mh_kb_file)
        print(f"[AI-Engine] 心理健康知识库加载完成，共 {mh_count} 条（含进食障碍、PTSD）")
    else:
        print("[AI-Engine] 未找到 knowledge_base_mental_health.json，跳过该来源")

    # 加载心理科普知识库（面向学生日常自助，含呼吸放松、考试焦虑、睡眠、求助渠道）
    edu_kb_file = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "data",
        "knowledge_base_psych_edu.json"
    )
    if os.path.exists(edu_kb_file):
        edu_count = await knowledge_service.import_from_json(edu_kb_file)
        print(f"[AI-Engine] 心理科普知识库加载完成，共 {edu_count} 条")
    else:
        print("[AI-Engine] 未找到 knowledge_base_psych_edu.json，跳过该来源")

    # 加载数学笑话知识库（用于“讲个笑话”时随机取一条直接输出）
    joke_kb_file = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "data",
        "knowledge_base_jokes.json"
    )
    if os.path.exists(joke_kb_file):
        joke_count = await knowledge_service.import_from_json(joke_kb_file)
        print(f"[AI-Engine] 数学笑话知识库加载完成，共 {joke_count} 条")
    else:
        print("[AI-Engine] 未找到 knowledge_base_jokes.json，跳过该来源")

    # 打印当前知识库模式与文档数，便于确认加载状态
    stats = await knowledge_service.get_stats()
    print(f"[AI-Engine] 知识库模式: {stats.get('mode')}, 文档数: {stats.get('total_documents')}")
    # 自动发现技能并注入对话服务
    skills = _autodiscover_skills()
    if skills and hasattr(chat_service, "set_skills"):
        chat_service.set_skills(skills)
        print(f"[AI-Engine] 已注入 {len(skills)} 个 Fork Skills: {[s.name for s in skills]}")
    print("[AI-Engine] AI引擎启动完成，RAG增强已就绪")

    # yield 之前为启动逻辑，之后为关闭逻辑
    yield

    # 关闭时清理：打印关闭日志（当前无显式资源释放）
    print("[AI-Engine] 正在关闭AI引擎...")

app = FastAPI(
    title="星屿AI对话引擎",
    description="基于CBT框架的青少年心理健康AI对话服务 | 集成心理咨询知识库RAG增强",
    version="1.0.0",
    lifespan=lifespan
)

# CORS配置：默认不开放浏览器跨域；如确需直连，通过 AI_ALLOWED_ORIGINS 显式配置白名单
_allowed_origins = [item.strip() for item in os.getenv("AI_ALLOWED_ORIGINS", "").split(",") if item.strip()]
if _allowed_origins:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=_allowed_origins,
        allow_credentials=False,
        allow_methods=["GET", "POST"],
        allow_headers=["Content-Type", "X-Internal-Token"],
    )

# 内部调用令牌：配置后，除 /health 外的所有请求必须携带 X-Internal-Token，
# 防止 ai-engine 端口被误暴露时被直接访问
_internal_api_key = os.getenv("INTERNAL_API_KEY", "").strip()


@app.middleware("http")
async def internal_token_guard(request: Request, call_next):
    """
    内部令牌校验中间件

    Args:
        request: 当前 HTTP 请求
        call_next: 下游处理函数

    Returns:
        下游响应，或 401 拒绝响应
    """
    # 仅在配置了内部令牌且非健康检查/支付宝回调时启用
    if _internal_api_key and request.url.path not in ("/health", "/support/notify"):
        if request.headers.get("X-Internal-Token") != _internal_api_key:
            return JSONResponse(status_code=401, content={"detail": "internal service only"})
    return await call_next(request)

# API数据模型：定义各端点请求/响应的数据结构
class ChatRequest(BaseModel):
    """对话请求模型，承载用户消息及上下文画像"""
    user_id: str                              # 用户唯一标识
    message: str = Field(..., max_length=2000)  # 用户发送的消息内容（与 Java 网关限制一致）
    context: Optional[List[dict]] = []       # 历史对话上下文
    user_profile: Optional[dict] = {}         # 用户画像信息

class ChatResponse(BaseModel):
    """对话响应模型，返回AI回复及风险/情绪/RAG增强等附加信息"""
    response: str                             # AI 生成的回复文本
    risk_level: str                            # 风险等级
    emotion_tags: List[str]                    # 情绪标签列表
    response_time_ms: int                      # 响应耗时（毫秒）
    rag_enhanced: bool = False                 # 是否启用 RAG 知识增强
    knowledge_mode: str = "unknown"            # 知识库模式
    knowledge_hits: List[str] = []             # 本次检索命中的知识标题（检索输出，供观测）
    model: str = ""                            # 实际使用的模型（本地路径或 API 模型名）

class RiskCheckRequest(BaseModel):
    """风险检测请求模型，用于对内容进行风险评估"""
    user_id: str                               # 用户唯一标识
    content: str                               # 待检测的文本内容
    content_type: str  # "chat" / "mood" / "assessment"  内容类型

class EmotionAnalysisRequest(BaseModel):
    """情绪分析请求模型，仅包含待分析文本"""
    content: str                               # 待分析的情绪文本

class ChatCompletionRequest(BaseModel):
    """OpenAI 兼容补全请求模型（学生端写作/摘要等 AI 功能使用）"""
    model: Optional[str] = None                # 模型名（可选，本地模型忽略）
    messages: List[dict]                       # OpenAI 格式消息列表
    max_tokens: Optional[int] = 300            # 最大新生成 token 数
    temperature: Optional[float] = 0.7         # 采样温度
    top_p: Optional[float] = 0.9               # 核采样阈值

# 红色风险固定话术：不经过模型生成，确保 2 秒内返回并包含求助热线
CRISIS_REPLY = (
    "小星听到你了。你现在的感受，小星能感觉到有多沉。"
    "但小星想让你知道，你的存在本身就很珍贵。\n\n"
    "这种感觉不应该一个人扛。这里有一些人，他们比小星更厉害，能更好地帮到你：\n"
    "📞 12355 青少年服务热线\n"
    "📞 400-161-9995 希望24热线\n\n"
    "要不要试试打个电话？小星陪着你。"
)

# API端点
@app.get("/health")
async def health_check():
    """
    健康检查端点，供容器编排与负载均衡做存活探测。

    Returns:
        dict: 包含状态、服务名、版本、模型模式与推理设备的健康信息
    """
    return {
        "status": "healthy",
        "service": "ai-engine",
        "version": "1.0.0",
        "model_mode": "local" if os.getenv("USE_LOCAL_MODEL") == "true" else "api",
        "device": getattr(chat_service, "device", "cpu"),
        "model": getattr(chat_service, "model_name", ""),
    }

@app.post("/chat", response_model=ChatResponse)
async def chat(request: ChatRequest):
    """
    AI对话接口 - 核心功能（集成RAG知识增强）
    
    知识库来源：ima知识库《心理咨询技术》（26本心理学经典书籍）
    知识仅作为上下文参考，AI模型不进行训练

    Args:
        request: 对话请求，包含用户ID、消息、上下文与用户画像

    Returns:
        ChatResponse: 包含回复文本、风险等级、情绪标签与响应耗时

    Raises:
        HTTPException: 当对话生成或风险检测失败时返回 500
    """
    try:
        start_time = time.time()

        # 风险检测前置：红色风险或索取自伤方法时直接返回固定危机话术，避免进入模型生成（MVP FR-6.3）
        risk_level = await risk_service.detect_risk(
            user_id=request.user_id,
            content=request.message
        )
        if is_self_harm_method_request(request.message):
            risk_level = "red"
        if risk_level == "red":
            emotion_tags = await emotion_service.analyze(request.message)
            return ChatResponse(
                response=CRISIS_REPLY,
                risk_level=risk_level,
                emotion_tags=emotion_tags,
                response_time_ms=int((time.time() - start_time) * 1000),
                rag_enhanced=False,
                knowledge_mode="crisis_rule",
                knowledge_hits=[],
                model="crisis-rule"
            )

        # 生成对话回复（含RAG知识增强）
        response = await chat_service.generate_response(
            user_id=request.user_id,
            message=request.message,
            context=request.context,
            user_profile=request.user_profile
        )

        # 情绪分析：识别消息中蕴含的情绪标签
        emotion_tags = await emotion_service.analyze(request.message)

        # 合规后处理：删除夸大能力/医疗承诺类表述，校正绝对化隐私承诺，补齐边界说明（首轮必须声明），清理残留符号
        safe_content = clean_chat_text(
            guard_privacy_claims(
                ensure_boundary(
                    request.message,
                    sanitize_reply(response["content"]),
                    first_turn=not request.context,
                ),
                request.message,
            )
        )

        # 组装响应，附带 RAG 增强与知识库模式标记
        return ChatResponse(
            response=safe_content,
            risk_level=risk_level,
            emotion_tags=emotion_tags,
            response_time_ms=response["response_time_ms"],
            rag_enhanced=response.get("rag_enhanced", False),
            knowledge_mode=response.get("knowledge_mode", "unknown"),
            knowledge_hits=response.get("knowledge_hits", []),
            model=response.get("model") or getattr(chat_service, "model_name", "")
        )
        
    except Exception as e:
        # 任意环节异常均返回 500，并携带错误详情
        raise HTTPException(status_code=500, detail=str(e))

@app.post("/v1/chat/completions")
async def chat_completions(request: ChatCompletionRequest):
    """
    OpenAI 兼容补全接口 - 统一由本地模型提供

    学生端的文章生成、对话摘要、风格转换、主题分析等写作类功能
    原先直连智谱/SiliconFlow，现改为调用本端点，与本地 SFT 模型保持一致。

    Args:
        request: OpenAI 格式的补全请求（model/messages/max_tokens 等）

    Returns:
        dict: OpenAI 格式的补全响应

    Raises:
        HTTPException: 生成失败时返回 500
    """
    try:
        # 直接按 messages 调用本地模型生成
        content = await chat_service.generate_completion(
            messages=request.messages,
            max_new_tokens=request.max_tokens or 300,
            temperature=request.temperature if request.temperature is not None else 0.7,
            top_p=request.top_p if request.top_p is not None else 0.9,
        )

        return {
            "id": f"chatcmpl-{uuid.uuid4().hex[:24]}",
            "object": "chat.completion",
            "created": int(time.time()),
            "model": request.model or os.getenv("MODEL_NAME", "local-sft"),
            "choices": [
                {
                    "index": 0,
                    "message": {"role": "assistant", "content": sanitize_reply(content)},
                    "finish_reason": "stop",
                }
            ],
            "usage": {"prompt_tokens": 0, "completion_tokens": 0, "total_tokens": 0},
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@app.post("/risk/check")
async def check_risk(request: RiskCheckRequest):
    """
    风险检测接口 - L1关键词 + L2语义分析

    Args:
        request: 风险检测请求，包含用户ID与待检测内容

    Returns:
        dict: 风险等级、置信度与检测细节

    Raises:
        HTTPException: 检测失败时返回 500
    """
    try:
        # 调用风险检测服务获取风险等级
        result = await risk_service.detect_risk(
            user_id=request.user_id,
            content=request.content
        )
        
        return {
            "user_id": request.user_id,
            "risk_level": result,
            "confidence": 0.95,
            "details": await risk_service.get_detection_details(request.content)
        }
        
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@app.post("/emotion/analyze")
async def analyze_emotion(request: EmotionAnalysisRequest):
    """
    情绪分析接口

    Args:
        request: 情绪分析请求，包含待分析文本

    Returns:
        dict: 情绪标签列表与置信度

    Raises:
        HTTPException: 分析失败时返回 500
    """
    try:
        # 调用情绪分析服务获取情绪标签
        emotions = await emotion_service.analyze(request.content)
        return {"emotions": emotions, "confidence": 0.92}
        
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@app.get("/topics")
async def get_topic_cards():
    """
    获取话题引导卡片，帮助用户开启对话。

    Returns:
        dict: 包含话题ID、标题与分类的话题卡片列表
    """
    # 返回预设话题卡片，覆盖学业、人际、未来、家庭与日常
    topics = [
        {"id": "topic_1", "title": "聊聊最近的压力", "category": "学业"},
        {"id": "topic_2", "title": "关于朋友的事", "category": "人际"},
        {"id": "topic_3", "title": "未来让我有点焦虑", "category": "未来"},
        {"id": "topic_4", "title": "和家人相处", "category": "家庭"},
        {"id": "topic_5", "title": "没有什么特别的事，就是有点闷", "category": "日常"}
    ]
    return {"topics": topics}

@app.websocket("/ws/chat/{user_id}")
async def websocket_chat(websocket, user_id: str):
    """
    WebSocket实时对话接口（集成RAG知识增强）

    维护一条长连接，循环接收用户消息、调用对话服务生成回复并回写。
    连接异常或断开时关闭 WebSocket。

    Args:
        websocket: WebSocket 连接对象
        user_id: 用户唯一标识，从路径参数获取
    """
    # 内部令牌校验：ai-engine 不直接对外，仅允许网关携带令牌访问
    if _internal_api_key and websocket.headers.get("x-internal-token") != _internal_api_key:
        await websocket.close(code=1008)
        return

    # 接受 WebSocket 握手，建立连接
    await websocket.accept()
    
    try:
        while True:
            # 接收客户端文本消息
            data = await websocket.receive_text()
            
            # 生成回复（含RAG知识增强）
            response = await chat_service.generate_response(
                user_id=user_id,
                message=data
            )
            
            # 发送回复文本给客户端
            await websocket.send_text(response["content"])
            
    except Exception as e:
        # 异常时打印日志并关闭连接
        print(f"WebSocket error: {e}")
        await websocket.close()

# ==================== 知识库管理API ====================

class KnowledgeSearchRequest(BaseModel):
    """知识库搜索请求模型"""
    query: str                                  # 搜索查询内容
    category: Optional[str] = None              # 分类筛选（可选）
    top_k: int = 5                              # 返回前K个结果

class KnowledgeImportRequest(BaseModel):
    """知识库导入请求模型，可指定 JSON 路径或使用默认路径"""
    json_path: Optional[str] = None             # 自定义 JSON 文件路径

@app.post("/knowledge/search")
async def search_knowledge(request: KnowledgeSearchRequest):
    """
    知识库搜索接口 - 搜索心理咨询技术知识
    
    知识库来源：ima知识库《心理咨询技术》

    Args:
        request: 搜索请求，包含查询文本、可选分类与返回条数

    Returns:
        dict: 查询文本、命中数量及结果列表（含标题、来源、预览等）

    Raises:
        HTTPException: 检索失败时返回 500
    """
    try:
        # 调用知识库服务执行检索
        results = await knowledge_service.search_knowledge(
            query=request.query,
            category=request.category,
            top_k=request.top_k
        )
        
        return {
            "query": request.query,
            "total_results": len(results),
            # 将每条结果转为前端可读的结构
            "results": [
                {
                    "id": r.document.id,
                    "title": r.document.title,
                    "source": r.document.source,
                    "category": r.document.category,
                    "content_preview": r.document.content[:200],
                    "tags": r.document.tags[:5],
                    "score": r.relevance_score,
                    "matched_keywords": r.matched_keywords
                }
                for r in results
            ]
        }
        
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@app.get("/knowledge/stats")
async def get_knowledge_stats():
    """
    获取知识库统计信息，包含来源说明与文档数。

    Returns:
        dict: 来源、来源链接、用途说明及统计字段

    Raises:
        HTTPException: 获取统计失败时返回 500
    """
    try:
        stats = await knowledge_service.get_stats()
        return {
            "source": "ima知识库 - 心理咨询技术",
            "source_url": "https://ima.qq.com/wiki/?shareId=8c7d46dc19ed72214c4bd5183ff7cc95c77705fb587dce3e257adde06bd34d81",
            "description": "基于26本心理学经典书籍的心理咨询技术知识库",
            "usage": "知识仅作为RAG检索增强的参考，AI模型不进行训练",
            **stats
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@app.post("/knowledge/import")
async def import_knowledge(request: KnowledgeImportRequest):
    """
    重新导入知识库数据，支持自定义或默认 JSON 路径。

    Args:
        request: 导入请求，json_path 为空时使用默认路径

    Returns:
        dict: 导入是否成功、导入条数、总文档数与模式

    Raises:
        HTTPException: 导入失败时返回 500
    """
    try:
        json_path = request.json_path
        # 未指定路径则回退到 data/knowledge_base.json
        if not json_path:
            json_path = os.path.join(
                os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                "data",
                "knowledge_base.json"
            )
        
        # 执行导入并立即获取最新统计
        count = await knowledge_service.import_from_json(json_path)
        stats = await knowledge_service.get_stats()
        
        return {
            "success": True,
            "imported_count": count,
            "total_documents": stats.get("total_documents", 0),
            "mode": stats.get("mode", "unknown")
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@app.get("/knowledge/categories")
async def get_knowledge_categories():
    """
    获取知识库分类列表及文档总数。

    Returns:
        dict: 分类列表与文档总数

    Raises:
        HTTPException: 获取失败时返回 500
    """
    try:
        stats = await knowledge_service.get_stats()
        return {
            "categories": stats.get("categories", []),
            "total_documents": stats.get("total_documents", 0)
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))

@app.get("/knowledge/{doc_id}")
async def get_knowledge_detail(doc_id: str):
    """
    获取知识文档详情。

    Args:
        doc_id: 文档 ID

    Returns:
        dict: 文档详情

    Raises:
        HTTPException: 文档不存在时返回 404
    """
    doc = await knowledge_service.get_document(doc_id)
    if not doc:
        raise HTTPException(status_code=404, detail="文档不存在")
    return doc

@app.get("/skills/status")
async def skills_status():
    """
    查询技能路由状态，返回已注册技能列表。

    若对话服务未注入 SkillRouter，则返回空列表与错误说明。

    Returns:
        dict: 技能状态信息
    """
    if hasattr(chat_service, "skill_router"):
        return {"skills": chat_service.skill_router.status()}
    return {"skills": [], "error": "SkillRouter 未初始化"}


# ==================== 用户服务 API ====================

class RegisterRequest(BaseModel):
    username: str
    nickname: str
    password: str

class LoginRequest(BaseModel):
    username: str
    password: str

class UpdateProfileRequest(BaseModel):
    nickname: Optional[str] = None

class HelperApplyRequest(BaseModel):
    real_name: str
    qualification: str
    description: str

@app.post("/user/register")
async def register(request: RegisterRequest):
    """用户注册。"""
    try:
        result = user_service.register(request.username, request.nickname, request.password)
        return result
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))

@app.post("/user/login")
async def login(request: LoginRequest):
    """用户登录。"""
    try:
        result = user_service.login(request.username, request.password)
        return result
    except ValueError as e:
        raise HTTPException(status_code=401, detail=str(e))

@app.get("/user/profile/{user_id}")
async def get_profile(user_id: str):
    """获取用户资料。"""
    profile = user_service.get_profile(user_id)
    if not profile:
        raise HTTPException(status_code=404, detail="用户不存在")
    return profile

@app.put("/user/profile/{user_id}")
async def update_profile(user_id: str, request: UpdateProfileRequest):
    """更新用户资料。"""
    return user_service.update_profile(user_id, request.nickname)

@app.post("/user/helper/apply/{user_id}")
async def apply_helper(user_id: str, request: HelperApplyRequest):
    """提交帮帮者认证申请。"""
    return user_service.apply_helper(user_id, request.real_name, request.qualification, request.description)

@app.get("/user/helper/status/{user_id}")
async def helper_status(user_id: str):
    """查询帮帮者认证状态。"""
    return user_service.get_helper_status(user_id)

class HelperReviewRequest(BaseModel):
    approved: bool
    note: Optional[str] = ""

@app.get("/admin/helper/applications")
async def list_helper_applications():
    """管理员：获取待审核的帮帮者申请列表。"""
    return {"applications": user_service.list_helper_applications()}

@app.post("/admin/helper/review/{user_id}")
async def review_helper(user_id: str, request: HelperReviewRequest):
    """管理员：审核帮帮者认证申请（通过/拒绝）。"""
    return user_service.review_helper_application(user_id, request.approved, request.note or "")


# ==================== 情绪打卡 API ====================

class MoodCheckInRequest(BaseModel):
    user_id: str
    mood: str
    intensity: int
    note: Optional[str] = None

@app.post("/mood/checkin")
async def mood_checkin(request: MoodCheckInRequest):
    """提交情绪打卡。"""
    return mood_service.check_in(
        request.user_id, request.mood, request.intensity, request.note
    )

@app.get("/mood/history/{user_id}")
async def mood_history(user_id: str, limit: int = 30):
    """获取情绪打卡历史。"""
    return {"history": mood_service.get_history(user_id, limit)}


# ==================== 社区服务 API ====================

class CreatePostRequest(BaseModel):
    user_id: str
    title: str
    content: str
    tags: List[str] = []
    urgency_level: int = 2

class ReplyRequest(BaseModel):
    user_id: str
    content: str

@app.post("/community/posts")
async def create_post(request: CreatePostRequest):
    """发布求助帖。"""
    return community_service.create_post(
        request.user_id, request.title, request.content, request.tags, request.urgency_level
    )

@app.get("/community/posts")
async def list_posts(page: int = 1, page_size: int = 20):
    """获取求助帖列表（按紧急等级倒序）。"""
    return community_service.list_posts(page, page_size)

@app.get("/community/posts/{post_id}")
async def get_post(post_id: str):
    """获取帖子详情（含回复）。"""
    post = community_service.get_post(post_id)
    if not post:
        raise HTTPException(status_code=404, detail="帖子不存在")
    return post

@app.post("/community/posts/{post_id}/reply")
async def reply_post(post_id: str, request: ReplyRequest):
    """回复求助帖（仅已认证帮帮者）。"""
    try:
        return community_service.reply_post(post_id, request.user_id, request.content)
    except PermissionError as e:
        raise HTTPException(status_code=403, detail=str(e))
    except ValueError as e:
        raise HTTPException(status_code=404, detail=str(e))


# ==================== 量表服务 API ====================

class SubmitAssessmentRequest(BaseModel):
    user_id: str
    assessment_id: str
    answers: List[Dict]

@app.get("/assessments")
async def list_assessments():
    """获取所有可用量表列表。"""
    return {"assessments": assessment_service.list_assessments()}

@app.get("/assessments/{assessment_id}")
async def get_assessment(assessment_id: str):
    """获取指定量表详情（含题目与选项）。"""
    asm = assessment_service.get_assessment(assessment_id)
    if not asm:
        raise HTTPException(status_code=404, detail="量表不存在")
    return asm

@app.post("/assessments/submit")
async def submit_assessment(request: SubmitAssessmentRequest):
    """提交量表答案并获取计分结果。"""
    try:
        return assessment_service.submit_assessment(
            request.user_id, request.assessment_id, request.answers
        )
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))

@app.get("/assessments/history/{user_id}")
async def assessment_history(user_id: str, assessment_id: Optional[str] = None):
    """获取用户量表答题历史。"""
    return {"history": assessment_service.get_user_history(user_id, assessment_id)}


# ==================== 投稿服务 API ====================

class CreateSubmissionRequest(BaseModel):
    user_id: str
    title: str
    content: str
    submission_type: str = "article"
    category: str = ""
    tags: List[str] = []

class ReviewRequest(BaseModel):
    approved: bool
    note: str = ""

@app.post("/submissions")
async def create_submission(request: CreateSubmissionRequest):
    """创建投稿。"""
    return submission_service.create_submission(
        request.user_id, request.title, request.content,
        request.submission_type, request.category, request.tags
    )

@app.get("/submissions/mine/{user_id}")
async def my_submissions(user_id: str):
    """获取我的投稿列表。"""
    return {"submissions": submission_service.list_my_submissions(user_id)}

@app.get("/submissions/pending")
async def pending_submissions():
    """获取待审核投稿（管理员）。"""
    return {"submissions": submission_service.list_pending()}

@app.post("/submissions/{submission_id}/review")
async def review_submission(submission_id: str, request: ReviewRequest):
    """审核投稿（管理员）。"""
    return submission_service.review(submission_id, request.approved, request.note)


# ==================== 紧急求助 API ====================

class HelpRequestRequest(BaseModel):
    user_id: str
    reason: str = ""

@app.get("/emergency/resources")
async def emergency_resources():
    """获取紧急求助资源列表。"""
    return {"resources": emergency_service.get_resources()}

@app.post("/emergency/help")
async def request_help(request: HelpRequestRequest):
    """记录一键求助并返回资源。"""
    return emergency_service.record_help_request(request.user_id, request.reason)


# ==================== 支持一下（支付宝收款） API ====================
# 订单码支付 alipay.trade.precreate：商家出码、用户支付宝主扫。
# 支付结果以查询接口/异步通知为准，前台状态不可信。

class SupportPrecreateRequest(BaseModel):
    """支持订单预下单请求：金额 0.01~200 元。"""
    user_id: str                               # 支持者用户 ID
    amount: float                              # 支持金额（元）
    note: Optional[str] = ""                   # 备注（可选）

class SupportQueryRequest(BaseModel):
    """支持订单查询请求。"""
    out_trade_no: str                          # 商户订单号

@app.post("/support/precreate")
async def support_precreate(request: SupportPrecreateRequest):
    """
    生成「支持一下」付款二维码（支付宝订单码预下单）。

    Returns:
        dict: out_trade_no / qr_code / amount / status

    Raises:
        HTTPException: 金额非法返回 400；支付未开通或网关错误返回 503
    """
    try:
        return payment_service.precreate(request.user_id, request.amount, request.note or "")
    except ValueError as e:
        raise HTTPException(status_code=400, detail=str(e))
    except RuntimeError as e:
        raise HTTPException(status_code=503, detail=str(e))

@app.post("/support/query")
async def support_query(request: SupportQueryRequest):
    """
    查询支持订单支付状态（以支付宝官方结果为准）。

    Returns:
        dict: out_trade_no / status / trade_no / paid_at

    Raises:
        HTTPException: 网关错误返回 503
    """
    try:
        return payment_service.query(request.out_trade_no)
    except RuntimeError as e:
        raise HTTPException(status_code=503, detail=str(e))

@app.post("/support/notify")
async def support_notify(request: Request):
    """
    支付宝异步通知回调（生产环境可选启用）。

    验签通过返回 "success"，否则返回 "failure"（支付宝会重试）。
    """
    # 用标准库 parse_qsl 解析表单，避免引入 python-multipart 依赖
    body = (await request.body()).decode("utf-8", errors="replace")
    form = dict(parse_qsl(body, keep_blank_values=True))
    if not payment_service.verify_notify(form):
        return JSONResponse(content="failure")
    payment_service.apply_notify(form)
    return JSONResponse(content="success")


# ==================== 知识库推荐 API ====================

@app.get("/knowledge/recommend/{user_id}")
async def recommend_articles(user_id: str, context_hint: str = ""):
    """
    基于用户状态的个性化文章推荐（RAG 记忆增强）。

    综合用户最近聊天记录、情绪打卡、问卷结果构建记忆上下文，
    再通过 RAG 检索推荐更贴合的心理科普文章。
    """
    # 1. 收集用户聊天记忆（最近消息）
    memory_parts = []
    recent_msgs = chat_service.get_recent_messages(user_id, limit=8)
    if recent_msgs:
        memory_parts.append(" ".join(recent_msgs))

    # 2. 收集情绪打卡记忆
    try:
        mood_history = mood_service.get_history(user_id, limit=10)
        if mood_history:
            mood_keywords = " ".join(
                f"{m.get('mood','')} {m.get('note','')}" for m in mood_history
            ).strip()
            if mood_keywords:
                memory_parts.append(mood_keywords)
    except Exception:
        pass

    # 3. 收集问卷结果记忆
    try:
        asm_history = assessment_service.get_user_history(user_id)
        if asm_history:
            asm_keywords = " ".join(
                f"{r.get('assessment_id','')} {r.get('level','')} {r.get('attention_direction','')}"
                for r in asm_history[:5]
            ).strip()
            if asm_keywords:
                memory_parts.append(asm_keywords)
    except Exception:
        pass

    # 4. 组合外部 context_hint + 用户记忆
    if context_hint:
        memory_parts.insert(0, context_hint)
    enriched_context = " ".join(memory_parts) if memory_parts else ""

    recommendations = await knowledge_service.recommend_for_user(user_id, enriched_context)
    return {"recommendations": recommendations, "memory_used": bool(enriched_context)}


# ==================== 投诉举报 API ====================
# 依据《生成式人工智能服务管理暂行办法》第十五条：提供便捷的投诉举报入口，
# 公布处理流程与反馈时限（15 个工作日）。

class FeedbackRequest(BaseModel):
    """举报请求体。reason 必填，其余为可选上下文。"""
    user_id: str = ""
    target_type: str = "ai_reply"   # ai_reply | post | other
    target_id: Optional[str] = None
    reason: str
    detail: Optional[str] = None
    contact: Optional[str] = None


FEEDBACK_SLA_WORKDAYS = 15
_feedback_dir = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "data", "feedback"
)


@app.post("/feedback")
async def submit_feedback(request: FeedbackRequest):
    """
    提交投诉举报并返回回执号。

    落盘失败（磁盘/权限等）时仍返回可用回执，避免用户无法举报。
    """
    reason = (request.reason or "").strip()
    if not reason:
        raise HTTPException(status_code=400, detail="请选择举报原因")

    now = time.time()
    stamp = time.strftime("%Y%m%d%H%M%S", time.localtime(now))
    receipt_id = f"FB-{stamp}-{uuid.uuid4().hex[:6].upper()}"
    record = {
        "receipt_id": receipt_id,
        "user_id": request.user_id,
        "target_type": request.target_type,
        "target_id": request.target_id,
        "reason": reason,
        "detail": (request.detail or "")[:2000],
        "contact": request.contact,
        "created_at": time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(now)),
    }
    try:
        os.makedirs(_feedback_dir, exist_ok=True)
        with open(os.path.join(_feedback_dir, "feedback.jsonl"), "a", encoding="utf-8") as f:
            f.write(json.dumps(record, ensure_ascii=False) + "\n")
    except Exception as e:
        print(f"[Feedback] 举报记录写入失败: {e}")

    return {
        "receipt_id": receipt_id,
        "status": "accepted",
        "sla_workdays": FEEDBACK_SLA_WORKDAYS,
        "message": f"我们会在 {FEEDBACK_SLA_WORKDAYS} 个工作日内处理并反馈",
    }


if __name__ == "__main__":
    # 直接运行时以 uvicorn 启动服务；默认只绑定本机回环地址，
    # 如需容器内访问可通过 AI_BIND_HOST=0.0.0.0 显式覆盖（禁止直接映射到公网）
    import uvicorn
    uvicorn.run(app, host=os.getenv("AI_BIND_HOST", "127.0.0.1"), port=int(os.getenv("AI_BIND_PORT", "8000")))
