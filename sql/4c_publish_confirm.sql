-- 4c 发布审查：确认留痕 + riskLevel 冗余列
-- 决策点 1：riskLevel 三档冗余到 picture（决策 5"冗余存当前"的延伸，发布审查秒查）
-- 决策点 3：留痕落 album 表（审计回答"谁在何时确认发布这个相册"，动作主体是相册）

ALTER TABLE picture
    ADD COLUMN riskLevel VARCHAR(16) NULL COMMENT 'AI 风险等级 low/medium/high（冗余存当前，真相在 picture_ai_analysis.result）';

ALTER TABLE album
    ADD COLUMN publishConfirmedBy BIGINT NULL COMMENT '发布确认人 id（敏感审查留痕）',
    ADD COLUMN publishConfirmedAt DATETIME NULL COMMENT '发布确认时间（可审计追溯）';
