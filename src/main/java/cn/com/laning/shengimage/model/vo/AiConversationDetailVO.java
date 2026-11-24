package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class AiConversationDetailVO implements Serializable {

    private AiConversationVO conversation;

    private List<AiMessageVO> messages;

    private static final long serialVersionUID = 1L;
}
