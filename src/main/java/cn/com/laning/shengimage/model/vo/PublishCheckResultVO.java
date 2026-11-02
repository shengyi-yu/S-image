package cn.com.laning.shengimage.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 发布审查结果（4c）
 *
 * 三种结局，用两个布尔位表达（别用一个 status 字符串，容易出现非法组合）：
 * 1. 审查通过并已发布：      published=true,  needConfirm=false
 * 2. 疑似敏感（medium），     published=false, needConfirm=true  → 前端弹窗 → /album/publish/confirm
 *    需要用户确认
 * 3. 直接拒绝（high / 检测    不返回对象，直接抛 BusinessException（法务红线不给确认机会）
 *    未完成）
 */
@Data
public class PublishCheckResultVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 是否已真正发布到广场
     */
    private boolean published;

    /**
     * 是否需要用户二次确认（riskLevel=medium 时为 true）
     */
    private boolean needConfirm;

    /**
     * 风险等级：low / medium（high 不会出现在返回里，直接被拒绝）
     */
    private String riskLevel;

    /**
     * 涉及的敏感标签（合并去重，如 ["人脸","车牌"]，给前端弹窗展示用）
     */
    private List<String> sensitiveTags;
}
