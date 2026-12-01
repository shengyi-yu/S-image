package cn.com.laning.shengimage.service;

import cn.com.laning.shengimage.manager.AiAgentClient;
import cn.com.laning.shengimage.mapper.PictureAiAnalysisMapper;
import cn.com.laning.shengimage.mapper.PictureMapper;
import cn.com.laning.shengimage.model.dto.ai.AiAnalyzeResult;
import cn.com.laning.shengimage.model.entity.Picture;
import cn.com.laning.shengimage.model.entity.PictureAiAnalysis;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * AI 图片信息补全服务（异步）
 *
 * 设计要点：
 * 1. 独立成一个 Bean，是为了让 @Async 通过 Spring 代理生效（同类内 this 调用不生效）
 * 2. AI 生成失败绝不能影响上传主流程：异常全部捕获，只记日志
 */
@Service
@Slf4j
public class PictureAiService {

    private static final int MAX_ATTEMPTS = 3;

    @Resource
    private AiAgentClient aiAgentClient;

    @Resource
    private PictureMapper pictureMapper;

    /**
     * AI 分析日志表（事件溯源：每次分析追加一条，不覆盖旧的）
     * 4b 新增注入，改造 fillAiInfo 时用它写日志
     */
    @Resource
    private PictureAiAnalysisMapper pictureAiAnalysisMapper;

    /**
     * 异步调用 Python 端分析图片，把 AI 标签/描述/敏感判定写回数据库
     *
     * 日志策略：每次分析追加一条 picture_ai_analysis（成功失败都记），不覆盖旧的
     * 冗余策略：最新结果写回 picture.sensitiveStatus / sensitiveTags / sensitiveCheckTime
     */
    @Async
    public void fillAiInfo(Picture picture) {
        if (picture == null || picture.getId() == null) {
            log.warn("AI 补全跳过：图片为空或 id 未生成");
            return;
        }

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            PictureAiAnalysis analysisLog = createProcessingLog(picture.getId(), attempt);
            try {
                AiAnalyzeResult result = aiAgentClient.analyze(picture.getUrl(), null);
                if (!isSuccessfulAnalysis(result)) {
                    markFailed(analysisLog, "AI 分析无结果或结果解析失败");
                    if (!waitBeforeRetry(picture.getId(), attempt)) {
                        return;
                    }
                    continue;
                }

                analysisLog.setStatus(2);
                analysisLog.setResult(JSONUtil.toJsonStr(result));
                analysisLog.setModelVersion(result.getModelVersion());
                analysisLog.setUpdateTime(new Date());
                pictureAiAnalysisMapper.updateById(analysisLog);
                writeAnalysisResult(picture.getId(), result);
                return;
            } catch (Exception e) {
                log.error("AI 标签生成异常, pictureId = {}, attempt = {}",
                        picture.getId(), attempt + 1, e);
                markFailed(analysisLog, StrUtil.nullToEmpty(e.getMessage()));
                if (!waitBeforeRetry(picture.getId(), attempt)) {
                    return;
                }
            }
        }
        log.error("AI 分析达到最大重试次数, pictureId = {}", picture.getId());
    }

    private PictureAiAnalysis createProcessingLog(Long pictureId, int retryCount) {
        PictureAiAnalysis analysisLog = new PictureAiAnalysis();
        analysisLog.setPictureId(pictureId);
        analysisLog.setTaskType("sensitive");
        analysisLog.setStatus(1);
        analysisLog.setRetryCount(retryCount);
        analysisLog.setCreateTime(new Date());
        analysisLog.setUpdateTime(new Date());
        pictureAiAnalysisMapper.insert(analysisLog);
        return analysisLog;
    }

    private void markFailed(PictureAiAnalysis analysisLog, String errorMessage) {
        try {
            analysisLog.setStatus(3);
            analysisLog.setErrorMessage(StrUtil.maxLength(errorMessage, 500));
            analysisLog.setUpdateTime(new Date());
            pictureAiAnalysisMapper.updateById(analysisLog);
        } catch (Exception logException) {
            log.warn("AI 失败日志写入失败, pictureId = {}", analysisLog.getPictureId(), logException);
        }
    }

    private boolean waitBeforeRetry(Long pictureId, int attempt) {
        if (attempt >= MAX_ATTEMPTS - 1) {
            return false;
        }
        try {
            Thread.sleep(1000L * (attempt + 1));
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("AI 重试等待被中断, pictureId = {}", pictureId);
            return false;
        }
    }

    private void writeAnalysisResult(Long pictureId, AiAnalyzeResult result) {
        List<String> sensitiveTags = result.getSensitiveTags();
        int sensitiveStatus = (sensitiveTags != null && !sensitiveTags.isEmpty()) ? 2 : 1;

        Picture update = new Picture();
        update.setId(pictureId);
        update.setAiTags(result.getTags() == null ? "[]" : JSONUtil.toJsonStr(result.getTags()));
        update.setAiDescription(result.getDescription());
        update.setSensitiveStatus(sensitiveStatus);
        update.setSensitiveTags(sensitiveTags == null ? null : JSONUtil.toJsonStr(sensitiveTags));
        update.setSensitiveCheckTime(new Date());
        update.setRiskLevel(deriveRiskLevel(result.getRiskLevel(), sensitiveTags));

        boolean updated = pictureMapper.updateById(update) > 0;
        if (!updated) {
            log.warn("AI 标签入库失败，pictureId = {}", pictureId);
        } else {
            log.info("AI 标签生成成功, pictureId = {}, tags = {}", pictureId, result.getTags());
        }
    }

    private boolean isSuccessfulAnalysis(AiAnalyzeResult result) {
        if (result == null || Boolean.FALSE.equals(result.getAnalysisSuccess())) {
            return false;
        }
        if (result.getTags() != null && result.getTags().contains("解析失败")) {
            return false;
        }
        return StrUtil.isNotBlank(result.getDescription())
                || (result.getTags() != null && !result.getTags().isEmpty());
    }

    private String deriveRiskLevel(String riskLevel, List<String> sensitiveTags) {
        if (StrUtil.isNotBlank(riskLevel)) {
            return riskLevel;
        }
        if (sensitiveTags == null || sensitiveTags.isEmpty()) {
            return "low";
        }
        for (String tag : sensitiveTags) {
            if (Arrays.asList("身份证", "护照", "银行卡", "隐私部位", "家庭住址").contains(tag)) {
                return "high";
            }
        }
        return "medium";
    }
}
