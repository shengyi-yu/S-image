"""
请求/响应模型（≈ Java 的 model/dto + model/vo）

Pydantic BaseModel = DTO + 参数校验 + JSON 序列化，三合一：
  - 字段声明即结构（自动生成 JSON schema）
  - 类型不符自动返回 422，不用手写校验
  - 返回时自动序列化成 JSON

拆分理由：数据结构和 HTTP 层是两种职责。schemas 会持续增长
（find_picture / embed 的模型都在路上），从 routes.py 里分出来留好扩展位。
将来接口变多，再按业务域拆成 schemas/ 目录（schemas/chat.py、schemas/analyze.py...）。
"""
from pydantic import BaseModel
from typing import Optional, List


# ========== 对话 ==========

class ChatHistoryItem(BaseModel):
    role: str
    content: str


class ChatRequest(BaseModel):
    message: str
    thread_id: Optional[str] = "default"
    # 台阶 1：登录用户 id（Java 服务端注入，find_picture 越权隔离用）
    user_id: Optional[int] = None
    history: List[ChatHistoryItem] = []
    summary: Optional[str] = None


class ChatData(BaseModel):
    """对话结果；危险操作时 needConfirm=true。"""
    reply: str
    needConfirm: bool = False
    confirmationMessage: Optional[str] = None
    pendingActions: List[str] = []


class ChatResponse(BaseModel):
    code: int = 0
    message: str = "success"
    data: Optional[ChatData] = None


class ChatConfirmRequest(BaseModel):
    thread_id: Optional[str] = "default"
    user_id: Optional[int] = None
    approved: bool


class SummarizeRequest(BaseModel):
    existing_summary: Optional[str] = None
    messages: List[ChatHistoryItem] = []


# ========== 图片分析 ==========

class AnalyzeRequest(BaseModel):
    """图片分析请求（供 Java 端调用）"""
    image_url: str
    question: Optional[str] = None


class AnalyzeData(BaseModel):
    """图片分析结果"""
    description: str
    tags: List[str]
    objects: List[str]
    style: str
    scene: str
    # 4b 新增：敏感分析（供 Java 端发布审查用）
    sensitiveTags: List[str] = []
    riskLevel: str = "low"
    modelVersion: str = ""
    analysisSuccess: bool = True


class AnalyzeResponse(BaseModel):
    code: int = 0
    message: str = "success"
    data: Optional[AnalyzeData] = None
