package cn.com.laning.shengimage.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 发送给 Python 的最近对话消息。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiHistoryMessage implements Serializable {

    private String role;

    private String content;

    private static final long serialVersionUID = 1L;
}
