package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 批量重新分析受理结果。
 */
@Data
public class PictureReanalyzeResultVO implements Serializable {

    /**
     * 已受理并进入异步分析队列的图片
     */
    private List<Long> acceptedIds;

    /**
     * 不存在或无权限而跳过的图片
     */
    private List<Long> skippedIds;

    private static final long serialVersionUID = 1L;
}
