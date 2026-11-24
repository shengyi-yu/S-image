-- AI 会话与消息持久化
-- Java 是产品聊天记录的唯一数据源；LangGraph Checkpointer 只负责图执行状态。

CREATE TABLE IF NOT EXISTS ai_conversation (
    id BIGINT NOT NULL COMMENT '会话 id',
    userId BIGINT NOT NULL COMMENT '归属用户',
    title VARCHAR(100) NOT NULL DEFAULT '新对话',
    summary TEXT NULL COMMENT '较早消息的滚动摘要',
    summaryUntilMessageId BIGINT NULL COMMENT '摘要已覆盖到哪条消息',
    createTime DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updateTime DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    isDelete TINYINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_user_update (userId, isDelete, updateTime)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_message (
    id BIGINT NOT NULL AUTO_INCREMENT,
    conversationId BIGINT NOT NULL,
    role VARCHAR(20) NOT NULL COMMENT 'user / assistant / system / tool',
    content LONGTEXT NOT NULL,
    messageType VARCHAR(32) NOT NULL DEFAULT 'text',
    extraJson LONGTEXT NULL COMMENT '附件、待确认操作等结构化数据',
    tokenCount INT NULL,
    createTime DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_conversation_id (conversationId, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
