package cn.com.laning.shengimage.model.dto.ai;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 内部搜图请求（4d/第 5 步：Python find_picture 工具 → Java 检索）
 *
 * 契约见验收手册 D3：
 * - userId 必传：越权隔离（只搜该用户的图），由 Java 注入给 Python、Python 原样带回，
 *   前端永远不能直接调这个接口（内部 token 鉴权）
 * - keywords：LLM 从自然语言提取的关键词（如 ["海边","日落"]）
 */
@Data
public class AiSearchPicturesRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 用户 id（必传：只搜该用户的图）
     */
    private Long userId;

    /**
     * 检索关键词（LLM 提取，至少一个）
     */
    private List<String> keywords;

    /**
     * 返回条数上限（默认 10，最大 20）
     */
    private Integer limit;
}
