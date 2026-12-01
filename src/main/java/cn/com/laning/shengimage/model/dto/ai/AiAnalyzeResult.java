package cn.com.laning.shengimage.model.dto.ai;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * AI 图片分析结果（对应 Python 端 /api/ai/analyze 的返回 data 字段）
 */
@Data
public class AiAnalyzeResult implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 图片描述
     */
    private String description;

    /**
     * 标签列表
     */
    private List<String> tags;

    /**
     * 识别到的物体
     */
    private List<String> objects;

    /**
     * 图片风格
     */
    private String style;

    /**
     * 场景描述
     */
    private String scene;

    /**
     * 敏感标签：["身份证","人脸","车牌"]（4b 新增）
     *
     * 注意：Python 端 /analyze 还没返回这个字段，暂时是 null。
     * 4b-3 会改 Python 端返回它 —— 这就是"向后兼容"：Java 先加字段，Python 慢慢补齐，
     * 中间状态（null）是安全的。
     */
    private List<String> sensitiveTags;

    /**
     * 风险等级：low / medium / high（4b 新增）
     */
    private String riskLevel;

    /**
     * 产生本次结果的多模态模型版本。
     */
    private String modelVersion;

    /**
     * 模型结果是否被成功解析。false 表示不能据此更新敏感状态。
     */
    private Boolean analysisSuccess;
}
