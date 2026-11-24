package cn.com.laning.shengimage.model.dto.ai;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 危险操作确认请求。threadId 和 userId 均由 Java 服务端注入。
 */
@Data
public class AiChatConfirmRequest implements Serializable {

    private Long conversationId;

    private Boolean approved;

    private static final long serialVersionUID = 1L;
}
