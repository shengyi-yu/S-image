package cn.com.laning.shengimage.service;

import cn.com.laning.shengimage.mapper.PictureAiAnalysisMapper;
import cn.com.laning.shengimage.mapper.PictureMapper;
import cn.com.laning.shengimage.model.entity.Picture;
import cn.com.laning.shengimage.model.entity.PictureAiAnalysis;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.Date;
import java.util.List;

/**
 * AI 分析失败兜底扫描。
 *
 * 上传主流程已经不依赖 AI；这里只负责把遗漏的"未检测"图片重新推入异步队列。
 */
@Component
@Slf4j
public class PictureAiRetryScheduler {

    private static final long PROCESSING_TIMEOUT_MILLIS = 10 * 60 * 1000L;

    @Resource
    private PictureMapper pictureMapper;

    @Resource
    private PictureAiAnalysisMapper pictureAiAnalysisMapper;

    @Resource
    private PictureAiService pictureAiService;

    @Scheduled(initialDelay = 600_000L, fixedDelay = 1_800_000L)
    public void retryPendingPictures() {
        List<Picture> candidates = pictureMapper.selectList(
                new LambdaQueryWrapper<Picture>()
                        .and(wrapper -> wrapper.isNull(Picture::getSensitiveStatus)
                                .or()
                                .eq(Picture::getSensitiveStatus, 0))
                        .orderByAsc(Picture::getUpdateTime)
                        .last("LIMIT 10"));
        if (candidates.isEmpty()) {
            return;
        }

        Date processingDeadline = new Date(System.currentTimeMillis() - PROCESSING_TIMEOUT_MILLIS);
        for (Picture picture : candidates) {
            PictureAiAnalysis latest = pictureAiAnalysisMapper.selectOne(
                    new LambdaQueryWrapper<PictureAiAnalysis>()
                            .eq(PictureAiAnalysis::getPictureId, picture.getId())
                            .orderByDesc(PictureAiAnalysis::getId)
                            .last("LIMIT 1"));
            if (latest != null) {
                if (Integer.valueOf(1).equals(latest.getStatus())
                        && latest.getCreateTime() != null
                        && latest.getCreateTime().after(processingDeadline)) {
                    continue;
                }
                if (Integer.valueOf(3).equals(latest.getStatus())
                        && latest.getRetryCount() != null
                        && latest.getRetryCount() >= 2) {
                    continue;
                }
            }
            pictureAiService.fillAiInfo(picture);
        }
        log.info("AI 兜底扫描已提交 {} 张待检测图片", candidates.size());
    }
}
