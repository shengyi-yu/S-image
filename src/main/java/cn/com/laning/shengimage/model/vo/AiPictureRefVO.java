package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 内部工具确认弹窗使用的图片简要信息。
 */
@Data
public class AiPictureRefVO implements Serializable {

    private Long id;

    private String name;

    private static final long serialVersionUID = 1L;
}
