package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

@Data
public class AiConversationVO implements Serializable {

    private Long id;

    private String title;

    private String summary;

    private String lastMessage;

    private Date createTime;

    private Date updateTime;

    private static final long serialVersionUID = 1L;
}
