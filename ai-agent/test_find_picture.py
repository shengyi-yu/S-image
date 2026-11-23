"""第 5 步 find_picture 的离线单元测试。

运行：venv313\\Scripts\\python.exe -m unittest test_find_picture -v
"""
import unittest
from unittest.mock import Mock, patch

import httpx

from services.agents import router


class KeywordTests(unittest.TestCase):
    def test_parse_keyword_response_handles_fence_and_duplicates(self):
        content = '```json\n["海边", "日落", "海边", "图片"]\n```'
        self.assertEqual(router._parse_keyword_response(content), ["海边", "日落"])

    def test_fallback_keywords_remove_conversational_filler(self):
        keywords = router._fallback_keywords("帮我找那张海边的日落照片")
        self.assertIn("海边", keywords)
        self.assertIn("日落", keywords)
        self.assertNotIn("照片", keywords)

    def test_normalize_keywords_limits_count(self):
        keywords = router._normalize_keywords([f"词{i}" for i in range(10)])
        self.assertEqual(len(keywords), 6)


class JavaSearchTests(unittest.TestCase):
    @patch("services.agents.router.httpx.post")
    def test_java_search_sends_token_identity_and_keywords(self, post):
        response = Mock()
        response.raise_for_status.return_value = None
        response.json.return_value = {
            "code": 0,
            "data": [{"id": "1", "name": "海边日落.jpg"}],
        }
        post.return_value = response

        result = router._search_pictures_via_java(123, ["海边", "日落"], 5)

        self.assertEqual(result[0]["name"], "海边日落.jpg")
        _, kwargs = post.call_args
        self.assertEqual(kwargs["headers"]["X-AI-Token"], router.get_settings().internal_api_token)
        self.assertEqual(
            kwargs["json"],
            {"userId": 123, "keywords": ["海边", "日落"], "limit": 5},
        )

    @patch("services.agents.router.httpx.post")
    def test_java_search_rejects_business_error(self, post):
        response = Mock()
        response.raise_for_status.return_value = None
        response.json.return_value = {"code": 40100, "message": "内部接口鉴权失败"}
        post.return_value = response

        with self.assertRaisesRegex(ValueError, "内部接口鉴权失败"):
            router._search_pictures_via_java(123, ["海边"])


class FindPictureTests(unittest.TestCase):
    @patch("services.agents.router._search_pictures_via_java", return_value=[])
    @patch("services.agents.router._extract_keywords", return_value=["海边"])
    def test_tool_receives_user_identity_from_runnable_config(self, _extract, search):
        router.find_picture.invoke(
            {"query": "找海边"},
            config={"configurable": {"user_id": 123}},
        )
        search.assert_called_once_with(123, ["海边"])

    def test_missing_user_identity_is_rejected(self):
        result = router.find_picture.func("找海边", {"configurable": {}})
        self.assertEqual(result, "用户身份缺失，无法搜索图库")

    @patch("services.agents.router._search_pictures_via_java")
    @patch("services.agents.router._extract_keywords", return_value=["海边", "日落"])
    def test_find_picture_formats_results(self, _extract, search):
        search.return_value = [{
            "id": "1",
            "name": "海边日落.jpg",
            "aiTags": '["海边","日落"]',
            "aiDescription": "海边日落风景",
            "thumbnailUrl": "https://example.com/thumb.jpg",
        }]

        result = router.find_picture.func(
            "找那张海边的日落",
            {"configurable": {"user_id": "123"}},
        )

        search.assert_called_once_with(123, ["海边", "日落"])
        self.assertIn("海边日落.jpg", result)
        self.assertIn("https://example.com/thumb.jpg", result)

    @patch("services.agents.router._search_pictures_via_java")
    def test_empty_result_retries_with_fallback_keywords(self, search):
        search.side_effect = [[], [{
            "id": "2",
            "name": "旅行.jpg",
            "aiDescription": "海边旅行",
            "url": "https://example.com/travel.jpg",
        }]]

        with patch(
                "services.agents.router._extract_keywords",
                return_value=["海边落日"],
        ):
            result = router.find_picture.func(
                "帮我找那张海边的日落照片",
                {"configurable": {"user_id": 123}},
            )

        self.assertEqual(search.call_count, 2)
        self.assertIn("旅行.jpg", result)

    @patch("services.agents.router._search_pictures_via_java", return_value=[])
    @patch("services.agents.router._extract_keywords", return_value=["不存在"])
    def test_empty_after_retry_does_not_invent_results(self, _extract, _search):
        result = router.find_picture.func(
            "不存在的图片",
            {"configurable": {"user_id": 123}},
        )
        self.assertEqual(result, "你的图库里没有找到相关图片")

    @patch(
        "services.agents.router._search_pictures_via_java",
        side_effect=httpx.ConnectError("refused"),
    )
    @patch("services.agents.router._extract_keywords", return_value=["海边"])
    def test_java_unavailable_returns_safe_message(self, _extract, _search):
        result = router.find_picture.func(
            "找海边",
            {"configurable": {"user_id": 123}},
        )
        self.assertEqual(result, "图库搜索暂时不可用，请稍后再试")


if __name__ == "__main__":
    unittest.main()
