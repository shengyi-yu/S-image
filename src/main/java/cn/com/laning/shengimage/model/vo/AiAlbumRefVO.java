package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 内部工具确认弹窗使用的相册简要信息。
 */
@Data
public class AiAlbumRefVO implements Serializable {

    private Long id;

    private String albumName;

    private static final long serialVersionUID = 1L;
}
