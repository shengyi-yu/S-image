package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 图片移入相册结果。
 *
 * 目标相册已公开时，移入图片等价于发布新内容，因此也可能要求用户确认。
 */
@Data
public class AlbumMovePictureResultVO implements Serializable {

    /**
     * 是否已完成移动
     */
    private boolean moved;

    /**
     * 是否需要用户确认后再次移动
     */
    private boolean needConfirm;

    /**
     * 风险等级：low / medium
     */
    private String riskLevel;

    /**
     * 触发确认的敏感标签
     */
    private List<String> sensitiveTags;

    private static final long serialVersionUID = 1L;
}
