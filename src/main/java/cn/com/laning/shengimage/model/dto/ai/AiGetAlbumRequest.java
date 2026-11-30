package cn.com.laning.shengimage.model.dto.ai;

import lombok.Data;

import java.io.Serializable;

/**
 * 内部按相册 ID 获取展示信息。
 */
@Data
public class AiGetAlbumRequest implements Serializable {

    private Long userId;

    private Long albumId;

    private static final long serialVersionUID = 1L;
}
