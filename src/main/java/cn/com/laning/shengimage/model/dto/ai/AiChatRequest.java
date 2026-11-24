package cn.com.laning.shengimage.model.dto.ai;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 对话请求
 *
 * 注意：曾经有 threadId 字段（前端传用户 id），已删除 —— 身份永远由服务端从 session 注入，
 * "DTO 没字段 = 禁止改"（决策 7），让 IDOR 在类型层面就不存在
 */
@Data
public class AiChatRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 用户消息
     */
    private String message;

    /**
     * 目标会话 id。为空时自动创建新会话。
     */
    private Long conversationId;
}
