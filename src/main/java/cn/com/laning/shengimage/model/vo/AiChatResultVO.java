package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * AI 对话结果。危险操作会返回 needConfirm，前端确认后调用 /ai/chat/confirm。
 */
@Data
public class AiChatResultVO implements Serializable {

    private Long conversationId;

    private String reply;

    private boolean needConfirm;

    private String confirmationMessage;

    private List<String> pendingActions;

    private static final long serialVersionUID = 1L;
}
