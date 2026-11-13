package cn.com.laning.shengimage.controller;

import cn.com.laning.shengimage.common.BaseResponse;
import cn.com.laning.shengimage.common.ResultUtils;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
import cn.com.laning.shengimage.model.dto.ai.AiSearchPicturesRequest;
import cn.com.laning.shengimage.model.vo.AiSearchPictureVO;
import cn.com.laning.shengimage.service.PictureService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;

/**
 * 内部 AI 接口（服务间调用，不对前端开放）
 *
 * 安全设计（验收手册 D3）：
 * 1. 内部 token 鉴权：Headers: X-AI-Token，前端不知道这个 token，无法直调
 * 2. userId 必传且由 Java 注入给 Python、Python 原样带回 —— 永远不让前端指定身份
 * 3. 只返回公开字段（AiSearchPictureVO，DTO/VO 没字段 = 禁止看）
 */
@Slf4j
@RestController
@RequestMapping("/internal/ai")
public class InternalAiController {

    @Resource
    private PictureService pictureService;

    /**
     * 内部密钥（配置在 application.yaml 的 ai-agent.internal-token）
     */
    @Value("${ai-agent.internal-token:}")
    private String internalToken;

    /**
     * 关键词搜图（供 Python find_picture 工具调用）
     */
    @PostMapping("/search-pictures")
    public BaseResponse<List<AiSearchPictureVO>> searchPictures(
            @RequestBody AiSearchPicturesRequest request,
            @RequestHeader(value = "X-AI-Token", required = false) String token) {
        // ① 内部 token 鉴权（内部接口的第一道门）
        ThrowUtils.throwIf(internalToken == null || internalToken.isEmpty()
                || !internalToken.equals(token), ErrorCode.NO_AUTH_ERROR, "内部接口鉴权失败");
        // ② 参数校验
        ThrowUtils.throwIf(request == null || request.getUserId() == null
                || request.getUserId() <= 0, ErrorCode.PARAMS_ERROR, "userId 不能为空");
        ThrowUtils.throwIf(request.getKeywords() == null || request.getKeywords().isEmpty(),
                ErrorCode.PARAMS_ERROR, "keywords 不能为空");
        // ③ 检索（核心逻辑在 PictureService，返回公开字段）
        List<AiSearchPictureVO> result = pictureService.searchPicturesByKeywords(
                request.getUserId(), request.getKeywords(), request.getLimit());
        return ResultUtils.success(result);
    }
}
