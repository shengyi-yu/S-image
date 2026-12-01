"""多模态模型响应解析的离线测试。"""
import unittest

from services.agents.image_agent import _parse_analysis_response


class ImageParserTests(unittest.TestCase):
    def test_valid_fenced_json(self):
        result = _parse_analysis_response(
            '```json\n{"description":"猫咪","tags":["猫"],'
            '"objects":[],"style":"照片","scene":"室内",'
            '"sensitiveTags":[],"riskLevel":"low"}\n```'
        )
        self.assertEqual(result.description, "猫咪")
        self.assertEqual(result.tags, ["猫"])
        self.assertEqual(result.riskLevel, "low")
        self.assertTrue(result.analysisSuccess)

    def test_truncated_json_salvages_sensitive_fields(self):
        content = (
            '{\n'
            '  "description": "一张包含身份证和真实姓名的注册截图",\n'
            '  "tags": ["游戏注册", "注册表单"],\n'
            '  "objects": ["输入框", "身份证"],\n'
            '  "style": "网页截图",\n'
            '  "scene": "用户注册场景",\n'
            '  "sensitiveTags": ["身份证", "真实姓名", "个人账号"],\n'
            '  "risk'
        )
        result = _parse_analysis_response(content)
        self.assertNotIn("解析失败", result.tags)
        self.assertEqual(result.tags, ["游戏注册", "注册表单"])
        self.assertEqual(result.sensitiveTags, ["身份证", "真实姓名", "个人账号"])
        self.assertEqual(result.riskLevel, "high")
        self.assertTrue(result.analysisSuccess)

    def test_invalid_content_falls_back(self):
        result = _parse_analysis_response("模型没有返回结构化数据")
        self.assertEqual(result.tags, ["解析失败"])
        self.assertEqual(result.sensitiveTags, [])
        self.assertFalse(result.analysisSuccess)


if __name__ == "__main__":
    unittest.main()
