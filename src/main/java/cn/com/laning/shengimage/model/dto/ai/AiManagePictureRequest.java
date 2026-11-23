package cn.com.laning.shengimage.model.dto.ai;

import lombok.Data;

import java.io.Serializable;

/**
 * Python AI 服务调用 Java 管理图片的内部请求。
 */
@Data
public class AiManagePictureRequest implements Serializable {

    private Long userId;

    private Long pictureId;

    private Long albumId;

    /**
     * AI 图已经通过人工确认后，允许把 medium 风险图片移入公开相册。
     */
    private Boolean confirmSensitive;

    private static final long serialVersionUID = 1L;
}
