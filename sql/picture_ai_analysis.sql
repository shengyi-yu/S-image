-- =====================================================================
-- AI 分析日志表（事件溯源 / 审计日志）
--
-- 为什么要单独一张表，而不是全塞 picture 表？
--   1. 职责分离：picture 描述"图片是什么"，这张表描述"AI 分析任务的进度和结果"
--   2. 生命周期不同：图片创建后基本不变；分析会失败、会重跑、要追溯
--   3. 一张图可能被多次分析（模型升级后重跑），这里【追加记录】不覆盖
--
-- 为什么没有 isDelete 字段？
--   日志表不逻辑删除 —— 审计日志必须保留完整历史，删了就失去追溯价值。
--
-- 口诀：【日志存历史，冗余存当前】
--   这张表存历史（每次分析一条）
--   picture 表存当前（最新结果的副本，让发布审查能秒查）
-- =====================================================================

CREATE TABLE IF NOT EXISTS picture_ai_analysis
(
    id            BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT 'id',
    pictureId     BIGINT       NOT NULL COMMENT '关联图片 id',
    taskType      VARCHAR(32)  NOT NULL COMMENT '任务类型：sensitive/tag/ocr/face',
    status        TINYINT      NOT NULL DEFAULT 0 COMMENT '任务状态：0-待处理 1-处理中 2-成功 3-失败',
    result        VARCHAR(2000)         NULL COMMENT '业务判定结果(JSON)，如 {"riskLevel":"high","tags":["身份证"]}',
    errorMessage  VARCHAR(512)          NULL COMMENT '失败原因',
    modelVersion  VARCHAR(64)           NULL COMMENT '模型版本（升级后重跑能区分）',
    retryCount    INT          NOT NULL DEFAULT 0 COMMENT '重试次数',
    createTime    DATETIME     DEFAULT CURRENT_TIMESTAMP NOT NULL COMMENT '创建时间',
    updateTime    DATETIME     DEFAULT CURRENT_TIMESTAMP NOT NULL ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_pictureId (pictureId),
    INDEX idx_status (status)  -- 定时任务捞失败的重试
) COMMENT 'AI 分析日志' COLLATE = utf8mb4_unicode_ci;

-- picture 表加冗余字段（存"当前"，方便发布审查秒查）
ALTER TABLE picture
    ADD COLUMN sensitiveStatus    TINYINT DEFAULT 0 NULL COMMENT '冗余：最新判定 0-未检测 1-正常 2-疑似敏感 3-确认敏感',
    ADD COLUMN sensitiveTags      VARCHAR(256)      NULL COMMENT '冗余：最新敏感标签(JSON)，如 ["身份证","人脸"]',
    ADD COLUMN sensitiveCheckTime DATETIME          NULL COMMENT '冗余：上次敏感分析时间';
