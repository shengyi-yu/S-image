package cn.com.laning.shengimage.service;

import cn.com.laning.shengimage.manager.AiAgentClient;
import cn.com.laning.shengimage.mapper.PictureAiAnalysisMapper;
import cn.com.laning.shengimage.mapper.PictureMapper;
import cn.com.laning.shengimage.model.dto.ai.AiAnalyzeResult;
import cn.com.laning.shengimage.model.entity.Picture;
import cn.com.laning.shengimage.model.entity.PictureAiAnalysis;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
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

        // ① 插入"处理中"日志（在 try 之前，catch 里还要用）
        PictureAiAnalysis analysisLog = new PictureAiAnalysis();
        analysisLog.setPictureId(picture.getId());
        analysisLog.setTaskType("sensitive");
        analysisLog.setStatus(1);   // 1 = 处理中
        analysisLog.setRetryCount(0);
        analysisLog.setCreateTime(new Date());
        pictureAiAnalysisMapper.insert(analysisLog);

        try {
            AiAnalyzeResult result = aiAgentClient.analyze(picture.getUrl(), null);

            if (result == null || result.getTags() == null || result.getTags().isEmpty()) {
                log.warn("AI 分析无结果，跳过，pictureId = {}", picture.getId());
                // ② 失败也要写日志（审计的价值就是失败留痕）
                analysisLog.setStatus(3);   // 3 = 失败
                analysisLog.setErrorMessage("AI 分析无结果");
                pictureAiAnalysisMapper.updateById(analysisLog);
                return;
            }

            // ③ 成功：更新日志 + 存 result JSON（供追溯"当时判成什么"）
            analysisLog.setStatus(2);   // 2 = 成功
            analysisLog.setResult(JSONUtil.toJsonStr(result));
            pictureAiAnalysisMapper.updateById(analysisLog);

            // ④ 推导敏感判定（业务规则在代码里，不靠 prompt）
            List<String> sensitiveTags = result.getSensitiveTags();
            int sensitiveStatus = (sensitiveTags != null && !sensitiveTags.isEmpty()) ? 2 : 1;
            // 有敏感标签 → 2(疑似敏感)；无 → 1(正常)；分析失败 → 不改(保持 0 未检测)

            // 只更新 AI 字段，避免覆盖用户手动修改的其它字段
            Picture update = new Picture();
            update.setId(picture.getId());
            update.setAiTags(JSONUtil.toJsonStr(result.getTags()));
            update.setAiDescription(result.getDescription());
            // ⑤ 冗余字段一起更新（"存当前"）
            update.setSensitiveStatus(sensitiveStatus);
            update.setSensitiveTags(sensitiveTags == null ? null : JSONUtil.toJsonStr(sensitiveTags));
            update.setSensitiveCheckTime(new Date());
            // 4c：riskLevel 也冗余（发布审查三档判定要秒查，决策点 1）
            update.setRiskLevel(result.getRiskLevel());

            boolean updated = pictureMapper.updateById(update) > 0;
            if (!updated) {
                log.warn("AI 标签入库失败，pictureId = {}", picture.getId());
            } else {
                log.info("AI 标签生成成功, pictureId = {}, tags = {}", picture.getId(), result.getTags());
            }
        } catch (Exception e) {
            log.error("AI 标签生成异常, pictureId = {}", picture.getId(), e);
            // ⑥ 异常时也要更新日志为失败
            try {
                analysisLog.setStatus(3);
                analysisLog.setErrorMessage(e.getMessage());
                pictureAiAnalysisMapper.updateById(analysisLog);
            } catch (Exception ignore) {
                // 日志记录本身失败不能影响主流程（这里是异步任务，本来也不影响上传）
            }
        }
    }
}
