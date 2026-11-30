"""
Router Graph —— 显式 StateGraph 版本的 RouterAgent

这个文件是 router.py 的"手写版"：
    router.py     用 create_agent(黑盒, 1 行)
    router_graph  用 StateGraph(显式, 看得见每个节点和边)

两者行为等价。写它的目的是：
    1. 搞清楚 create_agent 内部到底做了什么
    2. 以后要往图里插自定义节点（敏感审查、人工确认）时，只有显式图能做
"""
from typing import Annotated, TypedDict

import httpx
from langchain_core.messages import AIMessage, HumanMessage, SystemMessage, trim_messages
from langchain_core.messages.utils import count_tokens_approximately
from langchain_core.runnables import RunnableConfig
from langchain_core.tools import tool
from langchain_openai import ChatOpenAI
from langgraph.checkpoint.memory import InMemorySaver
from langgraph.graph import END, StateGraph
from langgraph.graph.message import add_messages
from langgraph.prebuilt import ToolNode, tools_condition
from langgraph.types import Command, interrupt
from pydantic import SecretStr

from config.settings import get_settings
from services.agents.router import TOOLS as BASE_TOOLS, _normalize_user_id


# =====================================================================
# ① 状态定义：图里流动的数据
# =====================================================================
class AgentState(TypedDict, total=False):
    """
    messages: 对话历史
      Annotated[list, add_messages] 里的 add_messages 是【reducer】：
        - 没有 reducer  → 替换整个列表（历史丢失）
        - 有 add_messages → 追加到末尾（历史累积）

    confirmed: 危险操作是否被用户确认
      由 confirm 节点写入，after_confirm 路由读取。

    total=False 的意思是【所有字段都可以不出现】：
      入口只给 messages 就行，confirmed 由节点按需添加。
      如果写 total=True（默认），每个字段都必须出现，会很麻烦。
    """
    messages: Annotated[list, add_messages]
    confirmed: bool


# =====================================================================
# ①.5 工具：现有工具 + 真正调用 Java 管理图片的危险工具
# =====================================================================
@tool
def find_album(query: str, config: RunnableConfig) -> str:
    """按名称在用户自己的相册里查找相册 id，供移动图片前使用。"""
    user_id = _config_user_id(config)
    if user_id is None:
        return "用户身份缺失，无法查找相册"
    try:
        result = _call_java_picture_action(
            "/internal/ai/albums/search",
            {"userId": user_id, "albumName": query, "limit": 10},
        )
        if result.get("code") != 0:
            return f"查找相册失败：{result.get('message') or '未知错误'}"
        albums = result.get("data") or []
        if not albums:
            return f"没有找到名称包含“{query}”的相册"
        lines = [f"找到 {len(albums)} 个相册："]
        for index, album in enumerate(albums, 1):
            visibility = "公开" if album.get("isPublic") == 1 else "私有"
            lines.append(
                f"{index}. {album.get('albumName')}（ID: {album.get('id')}，"
                f"{visibility}，{album.get('pictureCount') or 0} 张图片）"
            )
        return "\n".join(lines)
    except Exception as exc:
        return f"查找相册失败：{str(exc)}"


@tool
def delete_picture(picture_id: str, config: RunnableConfig) -> str:
    """删除一张图片。

    Args:
        picture_id: 要删除的图片 id
    """
    user_id = _config_user_id(config)
    if user_id is None:
        return "用户身份缺失，无法删除图片"
    try:
        picture_name = _get_picture_name(user_id, picture_id)
        result = _call_java_picture_action(
            "/internal/ai/pictures/delete",
            {"userId": user_id, "pictureId": picture_id},
        )
        if result.get("code") != 0:
            return f"删除失败：{result.get('message') or '未知错误'}"
        return f"已删除{picture_label(picture_name, picture_id)}"
    except Exception as exc:
        return f"删除失败：{str(exc)}"


@tool
def move_picture(picture_id: str, album_id: str, config: RunnableConfig) -> str:
    """把一张图片移入指定相册。

    Args:
        picture_id: 要移动的图片 id
        album_id: 目标相册 id
    """
    user_id = _config_user_id(config)
    if user_id is None:
        return "用户身份缺失，无法移动图片"
    try:
        picture_name = _get_picture_name(user_id, picture_id)
        album_name = _get_album_name(user_id, album_id)
        result = _call_java_picture_action(
            "/internal/ai/pictures/move",
            {
                "userId": user_id,
                "pictureId": picture_id,
                "albumId": album_id,
                # 图里的 confirm 节点已经取得用户确认，Java 仍会执行风险审查。
                "confirmSensitive": True,
            },
        )
        if result.get("code") != 0:
            return f"移动失败：{result.get('message') or '未知错误'}"
        data = result.get("data") or {}
        if not data.get("moved"):
            return "图片未移动，目标相册要求再次确认"
        return (
            f"已把{picture_label(picture_name, picture_id)}"
            f"移入{album_label(album_name, album_id)}"
        )
    except Exception as exc:
        return f"移动失败：{str(exc)}"


def _config_user_id(config: RunnableConfig | None) -> int | None:
    value = config.get("configurable", {}).get("user_id") if config else None
    return _normalize_user_id(value)


def _get_picture_name(user_id: int, picture_id: object) -> str | None:
    try:
        result = _call_java_picture_action(
            "/internal/ai/pictures/get",
            {"userId": user_id, "pictureId": picture_id},
        )
        return (result.get("data") or {}).get("name")
    except Exception:
        return None


def _get_album_name(user_id: int, album_id: object) -> str | None:
    try:
        result = _call_java_picture_action(
            "/internal/ai/albums/get",
            {"userId": user_id, "albumId": album_id},
        )
        return (result.get("data") or {}).get("albumName")
    except Exception:
        return None


def picture_label(name: str | None, picture_id: object) -> str:
    return f"图片「{name}」" if name else f"图片 {picture_id}"


def album_label(name: str | None, album_id: object) -> str:
    return f"相册「{name}」" if name else f"相册 {album_id}"


def _call_java_picture_action(path: str, payload: dict) -> dict:
    settings = get_settings()
    response = httpx.post(
        f"{settings.internal_api_base_url}{path}",
        headers={"X-AI-Token": settings.internal_api_token},
        json=payload,
        timeout=30.0,
    )
    response.raise_for_status()
    body = response.json()
    if not isinstance(body, dict):
        raise ValueError("Java 图片管理接口返回格式不正确")
    return body


TOOLS = BASE_TOOLS + [find_album, move_picture, delete_picture]

# 哪些工具算"危险操作"（执行前必须让用户确认）
DANGEROUS_TOOLS = {"delete_picture", "move_picture"}


# =====================================================================
# ② LLM 节点：让模型看消息、决定要不要调工具
# =====================================================================
def make_agent_node(llm_with_tools, system_prompt: str):
    """
    因为要传 llm 和 prompt，用闭包造一个节点函数。
    节点函数的签名是固定的：输入 state，返回 state 的【增量】。
    """

    def call_model(state: AgentState, config: RunnableConfig):
        messages = list(state["messages"])

        # 第一次进来时，把 system prompt 放在最前面
        if not messages or not isinstance(messages[0], SystemMessage):
            messages = [SystemMessage(content=system_prompt)] + list(messages)

        summary = config.get("configurable", {}).get("summary") if config else None
        if summary:
            messages = [
                messages[0],
                SystemMessage(content=f"以下是较早对话的压缩摘要，请作为长期上下文：\n{summary}"),
                *messages[1:],
            ]

        # Checkpointer 保存完整历史；模型只接收预算内的最近消息，避免上下文无限增长。
        messages = trim_messages(
            messages,
            max_tokens=6000,
            token_counter=count_tokens_approximately,
            strategy="last",
            allow_partial=False,
            include_system=True,
            start_on="human",
        )

        # ★ 关键：用 bind_tools 之后的 llm，它才会在回复里带 tool_calls
        response = llm_with_tools.invoke(messages)

        # 只返回新增部分，reducer 负责追加到 state
        return {"messages": [response]}

    return call_model


# =====================================================================
# ③ 自定义观察节点  ← ★ 台阶 2：你要写的部分（只填函数体）
# =====================================================================
def log_node(state: AgentState):
    """
    观察节点：什么都不改，只把"这一圈发生了什么"打印出来。

    它插在 agent 之后、条件判断之前，所以：
      - LLM 每决策一次，它就跑一次
      - 能看到"LLM 这次决定调什么工具、参数是什么"

    【节点三规则复习】
      1. 参数必须是 state（LangGraph 会把当前状态传进来）
      2. 返回值是【增量】，不是整个 state
      3. 只观察不改数据时，返回 {} 就行 ← 这个节点就是这种

    【你要写什么（3-5 行）】
      messages = state["messages"]     # 拿消息列表
      last = messages[-1]              # 最后一条 = LLM 刚才的回复
      # last 是 AIMessage：如果它决定调工具，last.tool_calls 是个非空列表
      #    每个元素形如 {"name": "search_image", "args": {"query": "猫"}, "id": "..."}
      # 如果它不打算调工具，last.tool_calls 是空列表 []
      # 打印：消息总数 + 要不要调工具（要调的话，把工具名和参数打出来）
      return {}

    【验证标准】
      跑 test_graph.py，如果看到类似输出就算成功：
        [log_node] 共 3 条消息 → 调用工具: search_image({"query": "猫"})
        [log_node] 共 5 条消息 → 不调工具，准备回答
    """
    # TODO(你填)：打印这一圈的信息
    messages = state["messages"]
    last = messages[-1]
    tool_calls = getattr(last, "tool_calls", [])

    if tool_calls:
        for tc in tool_calls:
            print(f"[log] 共 {len(messages)} 条 → 调工具 {tc['name']}，参数 {tc['args']}")
    else:
        print(f"[log] 共 {len(messages)} 条 → 不调工具，准备回答")
    return {}

def my_tools_router(state: AgentState) -> str:
    """
    自己写的路由函数，等价于 LangGraph 的 tools_condition

    逻辑：
      1. 拿最后一条消息
      2. 看它有没有 tool_calls（有 = LLM 决定调工具）
      3. 有 → 返回 "tools"（去执行工具）
         没有 → 返回 END（结束）
    """
    last = state["messages"][-1]
    if last.tool_calls:
        return "tools"
    else:
        return "end"


# =====================================================================
# ③ 操作审查：危险操作要先问用户（★ 台阶 3）
# =====================================================================
def review_router(state: AgentState) -> str:
    """
    操作审查路由：判断 LLM 这次要做的操作危不危险。

    和 my_tools_router 的区别：
        my_tools_router 只分两种：调工具 / 结束
        review_router   分三种：危险操作 / 普通工具 / 结束

    返回值（要配合 _build() 里的映射字典）：
        "need_confirm" → 去 confirm 节点（暂停等用户确认）
        "tools"        → 直接执行
        "end"          → 结束

    【你要写什么（约 8 行）】
        last = state["messages"][-1]
        tool_calls = getattr(last, "tool_calls", [])

        if not tool_calls:                      # 没工具调用 → 结束
            return "end"

        for tc in tool_calls:                   # 逐个检查工具名
            if tc["name"] in DANGEROUS_TOOLS:   # 命中危险工具
                return "need_confirm"

        return "tools"                          # 都是安全工具 → 直接执行

    【验收】对 AI 说"删掉图片 123"，应该停下来问确认，而不是直接执行。
    """
    # TODO(你填)
    messages = state["messages"]
    last = messages[-1]
    tool_calls = getattr(last, "tool_calls", [])
    if not tool_calls:
         return "end"

    for tc in tool_calls:
        if tc["name"] in DANGEROUS_TOOLS:
            return "need_confirm"
    return "tools"


def describe_dangerous(tool_calls: list[dict], user_id: int | None = None) -> str:
    """
    把危险的工具调用翻译成【人类能看懂的一句话】

    为什么要这一步？
        原始数据是给程序看的：{"name": "delete_picture", "args": {"picture_id": "123"}}
        用户看不懂这个。要翻成："删除图片 123"

    以后接真接口时，这里还能调 Java 查图片名，变成："删除图片「海边的日落.jpg」"
    """
    parts = []
    for tc in tool_calls:
        name = tc.get("name", "未知工具")
        args = tc.get("args", {}) or {}
        if name == "delete_picture":
            picture_id = args.get("picture_id", "?")
            picture_name = _get_picture_name(user_id, picture_id) if user_id else None
            parts.append(f"删除{picture_label(picture_name, picture_id)}")
        elif name == "move_picture":
            picture_id = args.get("picture_id", "?")
            album_id = args.get("album_id", "?")
            picture_name = _get_picture_name(user_id, picture_id) if user_id else None
            album_name = _get_album_name(user_id, album_id) if user_id else None
            parts.append(
                f"把{picture_label(picture_name, picture_id)}"
                f"移到{album_label(album_name, album_id)}"
            )
        else:
            parts.append(f"{name}（参数 {args}）")
    return "；".join(parts) if parts else "未知操作"


def confirm_node(state: AgentState, config: RunnableConfig) -> dict:
    """
    危险操作前的确认节点（用 interrupt 暂停）

    ⚠️⚠️ 重要规则：恢复时这个节点会【从头重跑】！
        所以 interrupt(...) 之前只能做"纯计算 / 读数据"，
        绝不能写数据库、发消息、扣钱 —— 否则会执行两次。

    执行过程：
        1. 第一次跑：走到 interrupt(...) 停下，图返回 {"__interrupt__": [...]}
        2. 调用方拿到问题，去问用户
        3. 用户回答后，调用方 graph.ainvoke(Command(resume=答案), config)
        4. 【节点从头重跑】，这次 interrupt(...) 直接返回用户答案，继续往下走
    """
    last = state["messages"][-1]
    tool_calls = getattr(last, "tool_calls", [])

    # 纯计算（无副作用）：挑出危险的工具调用
    dangerous = [
        {"name": tc["name"], "args": tc["args"]}
        for tc in tool_calls
        if tc["name"] in DANGEROUS_TOOLS
    ]

    # ★ 暂停，把问题抛给调用方
    #   两份数据分工不同：
    #     message    → 给人看（自然语言，说清"做什么、对谁做"）
    #     tool_calls → 给程序看（结构化，前端可以渲染富 UI，比如显示图片缩略图）
    user_id = _config_user_id(config)
    actions = [describe_dangerous([tool_call], user_id) for tool_call in dangerous]
    description = "；".join(actions) if actions else "未知操作"
    answer = interrupt({
        "type": "confirm",
        "message": f"AI 想执行：{description}。确认吗？",
        "tool_calls": dangerous,
        "actions": actions,
    })

    # 把用户的选择写进 state，供 after_confirm 路由使用
    return {"confirmed": bool(answer)}


def after_confirm(state: AgentState) -> str:
    """确认之后：同意就执行工具，不同意就结束"""
    return "tools" if state.get("confirmed") else "end"


# =====================================================================
# ④ 建图 + 编译
# =====================================================================
class RouterGraph:
    """显式 StateGraph 版的主智能体"""

    SYSTEM_PROMPT = """你是一个智能助手，可以帮用户：
- 普通对话（使用 chat 工具）
- 在用户自己的私人图库里找图片（使用 find_picture 工具，如"找那张海边的日落"）
- 分析图片（使用 analyze_image 工具）
- 查找相册（使用 find_album 工具把相册名解析成 album_id）
- 把图片移入相册（先找图和相册取得 id，再使用 move_picture 工具）
- 删除图片（先找图取得图片 id，再使用 delete_picture 工具）

不论对方使用什么语言，请用中文回答问题。
根据用户需求，调用合适的工具完成任务。"""

    def __init__(self):
        self.settings = get_settings()

        self.llm = ChatOpenAI(
            model=self.settings.deepseek_model,
            # SecretStr 是 pydantic 的类型：类型声明要的是它，运行时传 str 也能自动转换。
            # 额外好处：SecretStr 的 repr 会隐藏明文，日志里不会泄漏密钥。
            api_key=SecretStr(self.settings.deepseek_api_key),
            base_url=self.settings.deepseek_base_url,
        )
        # ★ 一定要 bind_tools，否则 LLM 不知道有哪些工具可调，
        #   回复里就不会出现 tool_calls，条件边永远不会走 tools 分支
        self.llm_with_tools = self.llm.bind_tools(TOOLS)

        self.graph = self._build()

    def _build(self):
        builder = StateGraph(AgentState)

        # ---- 节点 ----
        builder.add_node("agent", make_agent_node(self.llm_with_tools, self.SYSTEM_PROMPT))
        # 台阶 2：观察节点（打印每圈的决策）
        builder.add_node("log", log_node)
        # ToolNode：读 tool_calls → 执行 → 结果包成 ToolMessage
        builder.add_node("tools", ToolNode(TOOLS))
        # ★ 台阶 3：危险操作确认节点（内部用 interrupt 暂停）
        builder.add_node("confirm", confirm_node)

        # ---- 入口 ----
        builder.set_entry_point("agent")

        # ---- agent → log ----
        builder.add_edge("agent", "log")

        # ---- ★ log 之后变成三条路（原来只有两条）----
        # review_router 返回：
        #   "tools"        → 普通工具，直接执行
        #   "need_confirm" → 危险工具，先去 confirm 节点问用户
        #   "end"          → 不调工具，结束
        builder.add_conditional_edges("log", review_router, {
            "tools": "tools",
            "need_confirm": "confirm",
            "end": END,
        })

        # ---- ★ confirm 之后两条路 ----
        # after_confirm 看 state["confirmed"]：
        #   用户确认 → tools（真执行）
        #   用户拒绝 → 结束
        builder.add_conditional_edges("confirm", after_confirm, {
            "tools": "tools",
            "end": END,
        })

        # ---- 回边：工具执行完回到 agent 继续决策 ----
        builder.add_edge("tools", "agent")

        # ---- 编译成可执行的图 ----
        # checkpointer 负责按 thread_id 保存对话状态，实现多轮记忆；
        # ★ interrupt 也依赖 checkpointer 才能"暂停后恢复"
        return builder.compile(checkpointer=InMemorySaver())

    async def route_result(self, message: str, thread_id: str = "default",
                           user_id: int = None, history: list[dict] = None,
                           summary: str = None) -> dict:
        """执行一轮对话并返回结构化结果。"""
        # 显式标注 RunnableConfig：Pylance 会按这个 TypedDict 检查字面量。
        # 不标注的话它推断成 dict[str, dict[str, str]]，和 RunnableConfig 不兼容（误报）
        # user_id 放进 configurable：find_picture 工具从 config 取身份做越权隔离
        config: RunnableConfig = {
            "configurable": {
                "thread_id": thread_id,
                "user_id": user_id,
                "summary": summary,
            }
        }

        state_messages = []
        snapshot = await self.graph.aget_state(config)
        if not snapshot.values.get("messages"):
            for item in history or []:
                content = item.get("content", "")
                if item.get("role") == "assistant":
                    state_messages.append(AIMessage(content=content))
                elif item.get("role") == "user":
                    state_messages.append(HumanMessage(content=content))
        state_messages.append(HumanMessage(content=message))
        result = await self.graph.ainvoke(
            {"messages": state_messages},
            config=config,
        )
        return self._to_chat_result(result)

    async def route(self, message: str, thread_id: str = "default", user_id: int = None) -> str:
        """兼容旧调用方的纯文本接口。"""
        result = await self.route_result(message, thread_id, user_id)
        return result["reply"]

    def _to_chat_result(self, result: dict) -> dict:
        # ★ 如果图在 confirm 节点暂停了，返回值里会多一个 __interrupt__ 键
        if "__interrupt__" in result:
            interrupts = result["__interrupt__"]
            payload = interrupts[0].value if interrupts else {}
            actions = payload.get("actions") or [
                describe_dangerous([tool_call])
                for tool_call in payload.get("tool_calls", [])
            ]
            return {
                "reply": payload.get("message", "该操作需要确认"),
                "needConfirm": True,
                "confirmationMessage": payload.get("message", "该操作需要确认"),
                "pendingActions": actions,
            }

        content = result["messages"][-1].content
        if isinstance(content, list):
            content = "".join(
                item.get("text", "") if isinstance(item, dict) else str(item)
                for item in content
            )
        return {
            "reply": str(content or ""),
            "needConfirm": False,
            "confirmationMessage": None,
            "pendingActions": [],
        }

    async def resume_result(self, answer: bool, thread_id: str = "default",
                            user_id: int = None) -> dict:
        """用户回答了确认弹窗之后，从这里恢复执行。

        用法：
            reply = await graph.route("删掉图片 123", thread_id="t1")
            # reply 是 "[需要确认] {...}"，说明图停住了
            reply2 = await graph.resume(True, thread_id="t1")    # 同意
            # reply2 是执行结果

        Args:
            answer: True = 确认执行，False = 拒绝
        """
        config: RunnableConfig = {
            "configurable": {"thread_id": thread_id, "user_id": user_id}
        }
        # ★ Command(resume=...) 就是"把答案送回那个暂停的 interrupt"
        result = await self.graph.ainvoke(Command(resume=answer), config=config)
        chat_result = self._to_chat_result(result)
        if not answer and not chat_result["reply"]:
            chat_result["reply"] = "已取消操作"
        return chat_result

    async def resume(self, answer: bool, thread_id: str = "default") -> str:
        """兼容旧调用方的纯文本恢复接口。"""
        result = await self.resume_result(answer, thread_id)
        return result["reply"]
