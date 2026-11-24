package cn.com.laning.shengimage.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI 会话中的一条展示消息。
 */
@TableName("ai_message")
@Data
public class AiMessage implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;

    private String role;

    private String content;

    private String messageType;

    private String extraJson;

    private Integer tokenCount;

    private Date createTime;

    private static final long serialVersionUID = 1L;
}
