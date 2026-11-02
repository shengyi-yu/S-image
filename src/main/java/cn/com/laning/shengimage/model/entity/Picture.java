package cn.com.laning.shengimage.model.entity;


import com.baomidou.mybatisplus.annotation.*;

import java.util.Date;
import lombok.Data;

/**
 * 图片
 * @TableName picture
 */
@TableName(value ="picture")
@Data
public class Picture {
    /**
     * id
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 图片 url
     */
    private String url;

    /**
     * 缩略图 url
     */
    private String thumbnailUrl;


    /**
     * 图片名称
     */
    private String name;

    /**
     * 简介
     */
    private String introduction;

    /**
     * 分类
     */
    private String category;

    /**
     * 标签（JSON 数组）
     */
    private String tags;

    /**
     * AI 生成的标签(JSON)
     * 数据库列名为 ai_tags（与其它驼峰列不同，需显式指定）
     */
    @TableField("ai_tags")
    private String aiTags;

    /**
     * AI 生成的描述
     * 数据库列名为 ai_description（与其它驼峰列不同，需显式指定）
     */
    @TableField("ai_description")
    private String aiDescription;

    /**
     * 敏感检测结果（冗余字段：最新一次分析的副本，真相在 picture_ai_analysis 表）
     *
     * 0-未检测 1-正常 2-疑似敏感 3-确认敏感
     * 为什么要冗余？发布审查要"秒查"（毫秒级），不能每次都 join 日志表。
     */
    private Integer sensitiveStatus;

    /**
     * 敏感标签(JSON)：["身份证","人脸"]（冗余字段）
     */
    private String sensitiveTags;

    /**
     * 上次敏感分析时间（冗余字段，用于判断"要不要重跑"）
     */
    private Date sensitiveCheckTime;

    /**
     * AI 风险等级（low / medium / high），冗余存当前（决策 5）
     *
     * 4c 发布审查用它做三档判定；真相在 picture_ai_analysis.result 的 JSON 里
     */
    private String riskLevel;

    /**
     * 图片体积
     */
    private Long picSize;

    /**
     * 图片宽度
     */
    private Integer picWidth;

    /**
     * 图片高度
     */
    private Integer picHeight;

    /**
     * 图片宽高比例
     */
    private Double picScale;

    /**
     * 图片格式
     */
    private String picFormat;

    /**
     * 创建用户 id
     */
    private Long userId;

    /**
     * 图片空间id
     */
    private Long spaceId;

    /**
     * 所属相册 id（为空表示未归类）
     *
     * 设计：一张图同一时间只属于一个相册（文件夹式）。
     * albumId 和 spaceId 是两个独立维度：
     *   spaceId 管"图存在谁的仓库、谁能看"（权限/配额）
     *   albumId 管"图归到哪一类"（整理）
     */
    private Long albumId;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 编辑时间
     */
    private Date editTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 是否删除
     */
    @TableLogic
    private Integer isDelete;

    /**
     * 审核状态：0-待审核; 1-通过; 2-拒绝
     */
    private Integer reviewStatus;

    /**
     * 审核信息
     */
    private String reviewMessage;

    /**
     * 审核人 ID
     */
    private Long reviewerId;

    /**
     * 审核时间
     */
    private Date reviewTime;
}