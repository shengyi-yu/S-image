-- 修复历史脏数据：结果解析失败的图片曾错误标记为 sensitiveStatus=1（正常）。
-- 保持 ai_tags / ai_description 以便排查，只把敏感检测状态恢复到“未检测”。

UPDATE picture
SET sensitiveStatus = 0,
    sensitiveTags = NULL,
    sensitiveCheckTime = NULL,
    riskLevel = NULL
WHERE isDelete = 0
  AND (
    ai_tags LIKE '%解析失败%'
    OR ai_description LIKE '{"description"%'
  );
