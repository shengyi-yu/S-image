"""
Router Agent - 路由智能体

职责: 识别用户意图，派发给对应的 Agent
"""
import json
import logging
import re
from typing import List, Optional

import httpx
from langchain_openai import ChatOpenAI
from langchain_core.messages import HumanMessage, SystemMessage
from langchain_core.runnables import RunnableConfig
from langchain.agents import create_agent
from langchain.tools import tool
from langgraph.checkpoint.memory import InMemorySaver
from config.settings import get_settings
from services.agents.chat_agent import ChatAgent
from services.agents.image_agent import ImageRecognitionAgent
from pydantic import SecretStr


logger = logging.getLogger(__name__)


# ========== 全局工具定义 ==========

# 创建子Agent实例（模块级单例）
_chat_agent = ChatAgent()
_image_agent = ImageRecognitionAgent()


@tool
def chat(message: str) -> str:
    """普通对话、问答、聊天"""
    return _chat_agent.chat_sync(message)


@tool
def analyze_image(image_url: str) -> str:
    """分析图片内容、识别图片，输入图片的URL地址"""
    try:
        result = _image_agent.analyze_image_sync(image_url)
        return f"图片分析结果：\n- 描述：{result.description}\n- 标签：{', '.join(result.tags)}\n- 场景：{result.scene}\n- 风格：{result.style}"
    except Exception as e:
        return f"图片分析失败：{str(e)}"


# ========== 第 5 步：AI 找图（搜用户自己的图库）==========

_GENERIC_KEYWORDS = {
    "图片", "照片", "图像", "图", "相片", "相册", "图库",
    "找图", "搜图", "搜索", "查找", "找", "搜", "帮我", "我想", "我要",
    "一下", "一张", "那张", "这张", "那张图", "这张图",
    "我的", "自己", "上传过", "之前传", "先前传",
}

_KEYWORD_SPLIT_PATTERN = re.compile(
    r"[\s,，。.!！?？、;；:：\"'“”‘’（）()\[\]【】]+"
)

_KEYWORD_CONNECTOR_PATTERN = re.compile(r"[的和与或在里中上拍的到有是个张]")

# 关键词提取器按需创建，避免测试或未配置模型时在模块导入阶段失败。
_keyword_llm: Optional[ChatOpenAI] = None


def _normalize_user_id(user_id: object) -> Optional[int]:
    """把 config 中的身份收口成正整数；非法身份一律拒绝。"""
    try:
        normalized = int(user_id)
    except (TypeError, ValueError):
        return None
    return normalized if normalized > 0 else None


def _normalize_keywords(raw_keywords: object) -> List[str]:
    """清洗 LLM/规则产出的关键词：去空格、去重、去泛化词、限制长度。"""
    if not isinstance(raw_keywords, list):
        return []

    keywords: List[str] = []
    seen = set()
    for raw in raw_keywords:
        if not isinstance(raw, str):
            continue
        keyword = raw.strip(" \t\r\n,，。.!！?？、;；:：\"'“”‘’()（）[]【】")
        if not keyword or keyword in _GENERIC_KEYWORDS:
            continue
        if len(keyword) > 20:
            keyword = keyword[:20]
        dedupe_key = keyword.casefold()
        if dedupe_key in seen:
            continue
        seen.add(dedupe_key)
        keywords.append(keyword)
        if len(keywords) >= 6:
            break
    return keywords


def _parse_keyword_response(content: object) -> List[str]:
    """解析模型返回的 JSON 数组，兼容 Markdown 代码围栏和 {"keywords": []}。"""
    if isinstance(content, list):
        content = "".join(
            item.get("text", "") if isinstance(item, dict) else str(item)
            for item in content
        )
    text = str(content or "").strip()
    if text.startswith("```"):
        text = re.sub(r"^```(?:json)?\s*|\s*```$", "", text, flags=re.IGNORECASE)

    try:
        parsed = json.loads(text)
    except json.JSONDecodeError:
        match = re.search(r"\[[\s\S]*\]", text)
        if not match:
            return []
        try:
            parsed = json.loads(match.group(0))
        except json.JSONDecodeError:
            return []

    if isinstance(parsed, dict):
        parsed = parsed.get("keywords")
    return _normalize_keywords(parsed)


def _fallback_keywords(query: str) -> List[str]:
    """模型不可用时的本地降级：去掉口语填充词，再按常见连接词拆分。"""
    cleaned = query.strip()
    for phrase in sorted(_GENERIC_KEYWORDS, key=len, reverse=True):
        cleaned = cleaned.replace(phrase, " ")

    candidates: List[str] = []
    for part in _KEYWORD_SPLIT_PATTERN.split(cleaned):
        part = part.strip()
        if not part:
            continue
        candidates.append(part)
        candidates.extend(
            token.strip()
            for token in _KEYWORD_CONNECTOR_PATTERN.split(part)
            if token.strip()
        )
        # 无连接词的英文/数字串本身已经可检索，不再制造过宽的 2 字切片。
    return _normalize_keywords(candidates)


def _get_keyword_llm() -> Optional[ChatOpenAI]:
    global _keyword_llm
    settings = get_settings()
    if not settings.deepseek_api_key:
        return None
    if _keyword_llm is None:
        _keyword_llm = ChatOpenAI(
            model=settings.deepseek_model,
            api_key=SecretStr(settings.deepseek_api_key),
            base_url=settings.deepseek_base_url,
            temperature=0,
        )
    return _keyword_llm


def _extract_keywords(query: str) -> List[str]:
    """让 LLM 提取 2~6 个短检索词；失败时降级到本地关键词规则。"""
    llm = _get_keyword_llm()
    if llm is not None:
        try:
            response = llm.invoke([
                SystemMessage(content=(
                    "你是私人图库检索关键词提取器。"
                    "从用户描述中提取 2~6 个适合匹配图片 AI 标签和描述的短词。"
                    "保留主体、场景、颜色、地点和时间；可补充常见同义词，"
                    "但不要输出句子、解释，也不要输出“图片/照片/帮我找”等泛化词。"
                    "只返回 JSON 字符串数组，例如：[\"海边\",\"日落\",\"沙滩\"]"
                )),
                HumanMessage(content=query),
            ])
            keywords = _parse_keyword_response(response.content)
            if keywords:
                return keywords
        except Exception as exc:
            logger.warning("图库检索关键词提取失败，使用本地降级规则: %s", exc)

    return _fallback_keywords(query)


def _search_pictures_via_java(
        user_id: int,
        keywords: List[str],
        limit: int = 10,
) -> List[dict]:
    """调 Java 内部检索接口（机械部分：HTTP + token 鉴权，我写）

    POST {internal_api_base_url}/internal/ai/search-pictures
    Headers: X-AI-Token
    Body:   {"userId": ..., "keywords": [...], "limit": 10}
    返回 Java 的 {code, data:[...]} 信封
    """
    settings = get_settings()
    resp = httpx.post(
        f"{settings.internal_api_base_url}/internal/ai/search-pictures",
        headers={"X-AI-Token": settings.internal_api_token},
        json={"userId": user_id, "keywords": keywords, "limit": limit},
        timeout=15.0,
    )
    resp.raise_for_status()
    payload = resp.json()
    if not isinstance(payload, dict):
        raise ValueError("Java 搜图接口返回格式不正确")
    if payload.get("code") != 0:
        raise ValueError(payload.get("message") or "Java 搜图接口调用失败")
    pictures = payload.get("data")
    return pictures if isinstance(pictures, list) else []


def _format_picture_results(pictures: List[dict]) -> str:
    """把 Java 返回的公开字段整理成 LLM 可直接展示的紧凑文本。"""
    lines = [f"在你的私人图库中找到 {len(pictures)} 张相关图片："]
    for index, picture in enumerate(pictures, 1):
        name = str(picture.get("name") or "未命名图片").strip()
        picture_id = str(picture.get("id") or "").strip()
        description = str(picture.get("aiDescription") or "").strip()
        tags = str(picture.get("aiTags") or "").strip()
        url = str(picture.get("thumbnailUrl") or picture.get("url") or "").strip()

        lines.append(f"{index}. {name}" + (f"（ID: {picture_id}）" if picture_id else ""))
        if tags:
            lines.append(f"   标签: {tags}")
        if description:
            if len(description) > 100:
                description = description[:100] + "..."
            lines.append(f"   描述: {description}")
        if url:
            lines.append(f"   地址: {url}")
    return "\n".join(lines)


@tool
def find_picture(query: str, config: RunnableConfig) -> str:
    """在用户自己的私人图库里找图片（不是搜互联网！）。
    当用户想找自己上传过的图片时使用，输入用户对图片的自然语言描述，
    例如："找那张海边的日落"、"我之前传的那张小狗照片"。"""

    # ★ 用户身份从 config 取（Java 服务端注入，不信前端）——没有身份就不许搜
    user_id = _normalize_user_id(
        config.get("configurable", {}).get("user_id") if config else None
    )
    if user_id is None:
        return "用户身份缺失，无法搜索图库"

    normalized_query = str(query or "").strip()
    if not normalized_query:
        return "请告诉我想找什么样的图片"

    keywords = _extract_keywords(normalized_query)
    if not keywords:
        return "我没能从描述中提取出有效的找图关键词，请换一种说法"

    try:
        pictures = _search_pictures_via_java(user_id, keywords)

        # 第一次没有命中时换本地规则提取的更强关键词再试一次。
        if not pictures:
            retry_keywords = _fallback_keywords(normalized_query)
            if retry_keywords and retry_keywords != keywords:
                pictures = _search_pictures_via_java(user_id, retry_keywords)
    except (httpx.HTTPError, ValueError, OSError) as exc:
        logger.warning("调用 Java 图库检索失败: %s", exc)
        return "图库搜索暂时不可用，请稍后再试"
    except Exception as exc:
        logger.exception("图库检索出现未预期异常: %s", exc)
        return "图库搜索暂时不可用，请稍后再试"

    if not pictures:
        return "你的图库里没有找到相关图片"
    return _format_picture_results(pictures)


# 工具列表（全局定义，只创建一次）
# search_image 已退役：原来是"搜网络图片"，第 5 步改成搜用户自己的图库（find_picture）
TOOLS = [chat, find_picture, analyze_image]


# ========== Router Agent ==========

class RouterAgent:
    """
    主智能体

    职责：协调子 Agent，管理对话记忆
    """

    def __init__(self):
        self.settings = get_settings()

        self.llm = ChatOpenAI(
            model=self.settings.deepseek_model,
            api_key=SecretStr(self.settings.deepseek_api_key),
            base_url=self.settings.deepseek_base_url
        )

        self.system_prompt = """你是一个智能助手，可以帮用户：
- 普通对话（使用 chat 工具）
- 在用户自己的私人图库里找图片（使用 find_picture 工具，如"找那张海边的日落"）
- 分析图片（使用 analyze_image 工具）

不论对方使用什么语言，请用中文回答问题。
根据用户需求，调用合适的工具完成任务。"""

        # 创建 Agent（只创建一次）
        self.agent = create_agent(
            self.llm,
            TOOLS,
            system_prompt=self.system_prompt,
            checkpointer=InMemorySaver(),
        )


    async def route(self, message: str, thread_id: str = "default", user_id: int = None) -> str:
        """
        处理用户请求

        Args:
            message: 用户消息
            thread_id: 会话ID（用于区分不同用户的对话）
            user_id: 登录用户 id（Java 服务端注入；台阶 2 的 find_picture 工具用它做越权隔离）

        Returns:
            回复内容
        """
        # user_id 放进 configurable：工具（find_picture）运行时从 config 取身份做越权隔离
        config = {"configurable": {"thread_id": thread_id, "user_id": user_id}}
        response = await self.agent.ainvoke(
            {"messages": [HumanMessage(content=message)]},
            config=config
        )
        return response["messages"][-1].content
