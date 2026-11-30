"""第 6 步 AI 管理图库的离线测试。"""
import unittest
from unittest.mock import Mock, patch

from services.agents import router_graph


class AiManageToolTests(unittest.TestCase):
    @patch("services.agents.router_graph._get_album_name", return_value="旅行")
    @patch("services.agents.router_graph._get_picture_name", return_value="海边日落.jpg")
    def test_dangerous_description_uses_human_names(self, _picture_name, _album_name):
        description = router_graph.describe_dangerous([{
            "name": "move_picture",
            "args": {"picture_id": "1", "album_id": "2"},
        }], 123)
        self.assertIn("海边日落.jpg", description)
        self.assertIn("旅行", description)
        self.assertNotIn("把图片 1", description)

    @patch("services.agents.router_graph.httpx.post")
    def test_find_album_calls_java_with_user_identity(self, post):
        response = Mock()
        response.raise_for_status.return_value = None
        response.json.return_value = {
            "code": 0,
            "data": [{
                "id": "10",
                "albumName": "旅行",
                "isPublic": 0,
                "pictureCount": 3,
            }],
        }
        post.return_value = response

        result = router_graph.find_album.func(
            "旅行",
            {"configurable": {"user_id": 123}},
        )

        self.assertIn("旅行", result)
        self.assertIn("ID: 10", result)
        _, kwargs = post.call_args
        self.assertEqual(kwargs["json"]["userId"], 123)
        self.assertEqual(kwargs["headers"]["X-AI-Token"],
                         router_graph.get_settings().internal_api_token)

    @patch("services.agents.router_graph.httpx.post")
    def test_move_picture_marks_human_confirmation(self, post):
        response = Mock()
        response.raise_for_status.return_value = None
        response.json.return_value = {
            "code": 0,
            "data": {"moved": True, "needConfirm": False},
        }
        post.return_value = response

        result = router_graph.move_picture.func(
            "1",
            "2",
            {"configurable": {"user_id": 123}},
        )

        self.assertIn("已把图片", result)
        _, kwargs = post.call_args
        self.assertTrue(kwargs["json"]["confirmSensitive"])
        self.assertEqual(kwargs["json"]["pictureId"], "1")
        self.assertEqual(kwargs["json"]["albumId"], "2")

    @patch("services.agents.router_graph.httpx.post")
    def test_delete_picture_calls_java(self, post):
        response = Mock()
        response.raise_for_status.return_value = None
        response.json.return_value = {"code": 0, "data": True}
        post.return_value = response

        result = router_graph.delete_picture.func(
            "9",
            {"configurable": {"user_id": 123}},
        )

        self.assertIn("已删除图片 9", result)
        _, kwargs = post.call_args
        self.assertEqual(kwargs["json"], {"userId": 123, "pictureId": "9"})


class ChatResultTests(unittest.TestCase):
    def test_interrupt_converts_to_confirmation_payload(self):
        interrupt = Mock()
        interrupt.value = {
            "message": "AI 想删除图片 9，确认吗？",
            "tool_calls": [{
                "name": "delete_picture",
                "args": {"picture_id": "9"},
            }],
        }
        graph = router_graph.RouterGraph.__new__(router_graph.RouterGraph)
        result = graph._to_chat_result({"__interrupt__": [interrupt]})

        self.assertTrue(result["needConfirm"])
        self.assertIn("删除图片 9", result["pendingActions"][0])


if __name__ == "__main__":
    unittest.main()
