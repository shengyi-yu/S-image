package cn.com.laning.shengimage.model.vo;

import cn.com.laning.shengimage.model.entity.AiMessage;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;
import java.util.Date;

@Data
public class AiMessageVO implements Serializable {

    private Long id;

    private Long conversationId;

    private String role;

    private String content;

    private String messageType;

    private String extraJson;

    private Date createTime;

    private static final long serialVersionUID = 1L;

    public static AiMessageVO objToVo(AiMessage message) {
        if (message == null) {
            return null;
        }
        AiMessageVO vo = new AiMessageVO();
        BeanUtils.copyProperties(message, vo);
        return vo;
    }
}
