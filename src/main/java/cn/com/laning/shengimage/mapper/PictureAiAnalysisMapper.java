package cn.com.laning.shengimage.mapper;

import cn.com.laning.shengimage.model.entity.PictureAiAnalysis;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * 针对表【picture_ai_analysis(AI 分析日志)】的数据库操作 Mapper
 *
 * 日志表的典型操作：
 *   - 插入：每次分析插一条（不管成功失败都插）
 *   - 查询：按 pictureId 查最新一条 / 按 status 查失败待重试的
 *
 * 这里不需要写 SQL —— BaseMapper 白送的够用。
 * 如果以后要"查最新一条"，可以加个方法：
 *     SELECT * FROM picture_ai_analysis
 *     WHERE pictureId = ? AND taskType = ?
 *     ORDER BY id DESC LIMIT 1
 *
 * @Entity cn.com.laning.shengimage.model.entity.PictureAiAnalysis
 */
public interface PictureAiAnalysisMapper extends BaseMapper<PictureAiAnalysis> {

}
