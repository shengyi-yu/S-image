package cn.com.laning.shengimage.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI 分析日志（事件溯源 / 审计日志）
 *
 * 一张图可能被多次分析（模型升级后重跑、人工复核），这里【追加记录】不覆盖旧的。
 * 最新结果的副本存在 picture.sensitiveStatus / sensitiveTags（冗余字段）。
 *
 * 口诀：日志存历史，冗余存当前。
 *
 * 为什么没有 isDelete？
 *   日志表不逻辑删除 —— 审计日志必须保留完整历史，删了就失去追溯价值。
 */
@TableName(value = "picture_ai_analysis")
@Data
public class PictureAiAnalysis implements Serializable {

    /**
     * id（日志表用数据库自增，雪花 id 对日志没有意义）
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 关联图片 id
     */
    private Long pictureId;

    /**
     * 任务类型：sensitive / tag / ocr / face
     */
    private String taskType;

    /**
     * 任务状态：0-待处理 1-处理中 2-成功 3-失败
     * （和业务结果是两个维度：任务跑完没 ≠ 图片是不是敏感）
     */
    private Integer status;

    /**
     * 业务判定结果(JSON)，如 {"riskLevel":"high","tags":["身份证"]}
     */
    private String result;

    /**
     * 失败原因
     */
    private String errorMessage;

    /**
     * 模型版本（升级后重跑能区分新旧判定）
     */
    private String modelVersion;

    /**
     * 重试次数
     */
    private Integer retryCount;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    private static final long serialVersionUID = 1L;
}
