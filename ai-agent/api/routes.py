"""
API 路由
"""
from fastapi import APIRouter
from api.schemas import (
    AnalyzeData,
    AnalyzeRequest,
    AnalyzeResponse,
    ChatConfirmRequest,
    ChatData,
    ChatRequest,
    ChatResponse,
)
from services.agents.router_graph import RouterGraph
from services.agents.image_agent import ImageRecognitionAgent

router = APIRouter()

# 创建 Agent 单例
_router = None
_image_agent = None


def get_router() -> RouterGraph:
    """获取带 interrupt 确认能力的 RouterGraph 单例"""
    global _router
    if _router is None:
        _router = RouterGraph()
    return _router


def get_image_agent() -> ImageRecognitionAgent:
    """获取图片识别 Agent 单例"""
    global _image_agent
    if _image_agent is None:
        _image_agent = ImageRecognitionAgent()
    return _image_agent


# ========== 请求/响应模型 ==========
# 已拆到 api/schemas.py（≈ Java 的 dto/vo 包）：数据结构和 HTTP 层分离


# ========== 路由 ==========

@router.get("/health")
def health():
    """健康检查"""
    return {"status": "ok", "service": "ai-agent-service"}


@router.post("/chat", response_model=ChatResponse)
async def chat(request: ChatRequest):
    """
    AI 对话接口

    直接调用 RouterAgent 处理
    """
    router = get_router()
    response = await router.route_result(
        message=request.message,
        thread_id=request.thread_id,
        user_id=request.user_id,
    )
    return ChatResponse(
        code=0,
        data=ChatData(**response),
    )


@router.post("/chat/confirm", response_model=ChatResponse)
async def confirm_chat(request: ChatConfirmRequest):
    """
    恢复被 interrupt 暂停的危险操作。
    """
    router = get_router()
    response = await router.resume_result(
        answer=request.approved,
        thread_id=request.thread_id,
        user_id=request.user_id,
    )
    return ChatResponse(code=0, data=ChatData(**response))


@router.post("/analyze", response_model=AnalyzeResponse)
async def analyze(request: AnalyzeRequest):
    """
    图片分析接口（结构化 JSON，供 Java 端上传后调用）

    入参: image_url 图片地址, question 可选的分析问题
    出参: description/tags/objects/style/scene
    """
    image_agent = get_image_agent()
    try:
        result = await image_agent.analyze_image(
            image_url=request.image_url,
            question=request.question
        )
        return AnalyzeResponse(
            code=0,
            data=AnalyzeData(
                description=result.description,
                tags=result.tags,
                objects=result.objects,
                style=result.style,
                scene=result.scene,
                sensitiveTags=result.sensitiveTags,
                riskLevel=result.riskLevel,
                modelVersion=image_agent.settings.vision_model,
            )
        )
    except Exception as e:
        return AnalyzeResponse(
            code=1,
            message=f"图片分析失败: {str(e)}",
            data=None
        )
