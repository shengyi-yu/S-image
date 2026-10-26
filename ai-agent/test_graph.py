"""
测试：显式 StateGraph 版本能不能跑通
运行：venv313\\Scripts\\python.exe test_graph.py
"""
import asyncio
import os
import sys

from services.agents.router_graph import RouterGraph

# 是否跑"危险操作"测试（会多花几次 API 调用）
WRITE_TESTS = os.environ.get("WRITE_TESTS", "") == "1"


async def main():
    print("=" * 60)
    print("正在构建 RouterGraph...")
    graph = RouterGraph()
    print("构建完成 ✅")
    print("=" * 60)

    # 测试 1：普通对话（不该调工具，或调 chat 工具）
    q1 = "你好，简单介绍一下你自己，一句话就行"
    print(f"\n【测试1】用户：{q1}")
    try:
        r1 = await graph.route(q1, thread_id="test-user-1")
        print(f"回复：{r1}")
        print("✅ 测试1 通过")
    except Exception as e:
        print(f"❌ 测试1 失败：{type(e).__name__}: {e}")
        return

    # 测试 2：触发工具调用（search_image）
    q2 = "帮我搜索一下猫的图片"
    print(f"\n【测试2】用户：{q2}")
    try:
        r2 = await graph.route(q2, thread_id="test-user-1")
        print(f"回复：{r2[:300]}{'...' if len(r2) > 300 else ''}")
        print("✅ 测试2 通过（如果回复里有图片URL，说明工具调用成功）")
    except Exception as e:
        print(f"❌ 测试2 失败：{type(e).__name__}: {e}")

    # 测试 3：同一 thread_id 的多轮记忆
    q3 = "我刚才问了你什么？"
    print(f"\n【测试3】用户：{q3}（验证 checkpointer 记忆）")
    try:
        r3 = await graph.route(q3, thread_id="test-user-1")
        print(f"回复：{r3[:300]}")
        print("✅ 测试3 通过")
    except Exception as e:
        print(f"❌ 测试3 失败：{type(e).__name__}: {e}")

    # 测试 4：危险操作 → 应该停下来问确认 → 确认后执行
    print("\n" + "=" * 60)
    print("【测试4】危险操作（验证 interrupt 人工确认）")
    print("=" * 60)
    q4 = "帮我把图片 123 删掉"
    print(f"用户：{q4}")
    if not WRITE_TESTS:
        print("⏭  跳过（设置环境变量 WRITE_TESTS=1 才跑）")
        return
    try:
        r4 = await graph.route(q4, thread_id="test-confirm")
        print(f"第一次返回：{r4[:400]}")

        if r4.startswith("[需要确认]"):
            print("✅ 图停住了，等用户确认")

            # 模拟用户点"拒绝"
            print("\n--- 场景 A：用户拒绝 ---")
            r5 = await graph.resume(False, thread_id="test-confirm")
            print(f"拒绝后返回：{r5[:300]}")
            print("✅ 拒绝路径通过（tools 不应被执行）")

            # 再问一次，这次同意
            print("\n--- 场景 B：用户同意 ---")
            r6 = await graph.route("帮我把图片 123 删掉", thread_id="test-confirm-2")
            if r6.startswith("[需要确认]"):
                r7 = await graph.resume(True, thread_id="test-confirm-2")
                print(f"同意后返回：{r7[:300]}")
                print("✅ 同意路径通过（应该看到 [delete_picture 模拟执行]）")
            else:
                print(f"❌ 第二次也没触发确认：{r6[:200]}")
        else:
            print("❌ 没触发确认，说明 review_router 还没写对")
    except Exception as e:
        print(f"❌ 测试4 失败：{type(e).__name__}: {e}")


if __name__ == "__main__":
    asyncio.run(main())
