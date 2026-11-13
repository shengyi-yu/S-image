package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 内部搜图返回项（4d/第 5 步）
 *
 * 只放"展示需要"的公开字段 —— 不返回 userId/isDelete 等内部字段（最小暴露原则）
 */
@Data
public class AiSearchPictureVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 图片 id（雪花 19 位，前端一律当字符串用）
     */
    private Long id;

    /**
     * 图片地址
     */
    private String url;

    /**
     * 缩略图地址
     */
    private String thumbnailUrl;

    /**
     * 图片名
     */
    private String name;

    /**
     * AI 标签（JSON 数组字符串）
     */
    private String aiTags;

    /**
     * AI 描述
     */
    private String aiDescription;
}
