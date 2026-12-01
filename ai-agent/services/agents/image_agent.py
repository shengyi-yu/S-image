"""
Image Recognition Agent - 图片识别智能体

职责: 图片内容分析、标签生成、物体识别
使用多模态模型 (mimo-v2.5)
"""
import json
import re
from typing import List
from pydantic import BaseModel, Field
from langchain_openai import ChatOpenAI
from langchain_core.messages import HumanMessage, SystemMessage
from config.settings import get_settings


class ImageAnalysisResult(BaseModel):
    """图片分析结果"""
    description: str = Field(description="图片描述")
    tags: List[str] = Field(description="标签列表")
    objects: List[str] = Field(description="识别到的物体")
    style: str = Field(description="图片风格")
    scene: str = Field(description="场景描述")
    # 4b 新增：敏感分析（给发布审查用）
    sensitiveTags: List[str] = Field(default_factory=list, description="敏感标签：身份证/人脸/车牌等")
    riskLevel: str = Field(default="low", description="风险等级：low/medium/high")
    analysisSuccess: bool = Field(default=True, description="模型结果是否被成功解析")


class ImageRecognitionAgent:
    """
    图片识别智能体

    使用 mimo-v2.5 多模态模型分析图片
    """

    def __init__(self):
        self.settings = get_settings()
        self.llm = ChatOpenAI(
            model=self.settings.vision_model,
            api_key=self.settings.vision_api_key,
            base_url=self.settings.vision_base_url,
            max_completion_tokens=2048,
            default_headers={"Authorization": f"Bearer {self.settings.vision_api_key}"}
        )
        self.system_prompt = """你是一名图片分析员。
请分析图片内容，并以JSON格式返回结果：
{
    "sensitiveTags": ["敏感标签1"],
    "riskLevel": "low",
    "description": "简洁图片描述，不超过120字",
    "tags": ["标签1", "标签2"],
    "objects": ["物体1", "物体2"],
    "style": "图片风格",
    "scene": "场景描述"
}

【敏感内容识别】（用于内容安全审查）：
- 检测图片中是否包含：身份证、护照、银行卡、人脸、车牌、手机号、邮箱、家庭住址、
  隐私部位、暴力血腥、政治敏感元素
- sensitiveTags 列出命中的敏感项；如果没有命中就返回空数组 []
- riskLevel 评级：
    low    = 无任何敏感内容
    medium = 人脸、车牌、手机号等个人信息
    high   = 身份证、银行卡、护照、隐私等高风险
只返回JSON，不要返回其他内容。"""

    def analyze_image_sync(self, image_url: str, question: str = None) -> ImageAnalysisResult:
        """
        同步分析图片内容（用于工具调用）

        Args:
            image_url: 图片URL
            question: 可选的特定问题

        Returns:
            分析结果
        """
        # 构建多模态消息
        message = HumanMessage(content=[
            {"type": "text", "text": question or "请分析这张图片"},
            {"type": "image_url", "image_url": {"url": image_url}}
        ])

        # 调用 LLM（同步）
        response = self.llm.invoke([
            SystemMessage(content=self.system_prompt),
            message
        ])

        return _parse_analysis_response(str(response.content))

    async def analyze_image(self, image_url: str, question: str = None) -> ImageAnalysisResult:
        """
        异步分析图片内容

        Args:
            image_url: 图片URL
            question: 可选的特定问题

        Returns:
            分析结果
        """
        # 用同步方法包装成异步
        import asyncio
        loop = asyncio.get_event_loop()
        return await loop.run_in_executor(
            None,
            lambda: self.analyze_image_sync(image_url, question)
        )

    def generate_tags_sync(self, image_url: str) -> List[str]:
        """
        同步生成标签

        Args:
            image_url: 图片URL

        Returns:
            标签列表
        """
        result = self.analyze_image_sync(image_url)
        return result.tags

    async def generate_tags(self, image_url: str) -> List[str]:
        """
        异步生成标签

        Args:
            image_url: 图片URL

        Returns:
            标签列表
        """
        result = await self.analyze_image(image_url)
        return result.tags


def _clean_json_text(content: str) -> str:
    text = content.strip()
    if text.startswith("```"):
        text = re.sub(r"^```(?:json)?\s*", "", text, flags=re.IGNORECASE)
        text = re.sub(r"\s*```$", "", text)
    start = text.find("{")
    return text[start:] if start >= 0 else text


def _extract_string_field(content: str, field: str) -> str:
    match = re.search(
        rf'"{re.escape(field)}"\s*:\s*"((?:\\.|[^"\\])*)"',
        content,
        flags=re.DOTALL,
    )
    if not match:
        return ""
    try:
        return json.loads(f'"{match.group(1)}"')
    except json.JSONDecodeError:
        return match.group(1).replace("\\n", "\n").replace('\\"', '"')


def _extract_list_field(content: str, field: str) -> List[str]:
    match = re.search(
        rf'"{re.escape(field)}"\s*:\s*\[(.*?)\]',
        content,
        flags=re.DOTALL,
    )
    if not match:
        return []
    values: List[str] = []
    for raw in re.findall(r'"((?:\\.|[^"\\])*)"', match.group(1)):
        try:
            value = json.loads(f'"{raw}"')
        except json.JSONDecodeError:
            value = raw
        if value:
            values.append(value)
    return values


def _infer_risk_level(sensitive_tags: List[str], fallback: str = "") -> str:
    normalized = {tag.strip().lower() for tag in sensitive_tags if tag.strip()}
    high_risk_tags = {
        "身份证", "护照", "银行卡", "隐私部位", "家庭住址",
        "id card", "passport", "bank card", "credit card",
    }
    medium_risk_tags = {
        "人脸", "车牌", "手机号", "邮箱", "真实姓名", "个人账号",
        "face", "license plate", "phone", "email", "address",
    }
    if normalized & high_risk_tags:
        return "high"
    if normalized & medium_risk_tags:
        return "medium"
    if fallback in {"low", "medium", "high"}:
        return fallback
    return "low" if not sensitive_tags else "medium"


def _parse_analysis_response(content: str) -> ImageAnalysisResult:
    text = _clean_json_text(content)
    parsed = None

    candidates = [text]
    last_brace = text.rfind("}")
    if last_brace >= 0:
        candidates.append(text[:last_brace + 1])
    candidates.extend(
        re.sub(r",\s*([}\]])", r"\1", candidate)
        for candidate in list(candidates)
    )
    for candidate in candidates:
        try:
            value = json.loads(candidate)
            if isinstance(value, dict):
                parsed = value
                break
        except json.JSONDecodeError:
            continue

    data = parsed or {}
    sensitive_tags = data.get("sensitiveTags") or _extract_list_field(text, "sensitiveTags")
    risk_level = (
        data.get("riskLevel")
        or _extract_string_field(text, "riskLevel")
        or _infer_risk_level(sensitive_tags)
    )
    description = data.get("description") or _extract_string_field(text, "description")
    tags = data.get("tags") or _extract_list_field(text, "tags")
    objects = data.get("objects") or _extract_list_field(text, "objects")
    style = data.get("style") or _extract_string_field(text, "style") or "未知"
    scene = data.get("scene") or _extract_string_field(text, "scene") or "未知"

    analysis_success = bool(tags and description)
    if not tags and not description:
        description = text[:2000]
        tags = ["解析失败"]
        analysis_success = False

    return ImageAnalysisResult(
        description=description,
        tags=tags,
        objects=objects,
        style=style,
        scene=scene,
        sensitiveTags=sensitive_tags,
        riskLevel=_infer_risk_level(sensitive_tags, risk_level),
        analysisSuccess=analysis_success,
    )
