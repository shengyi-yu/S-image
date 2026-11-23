package cn.com.laning.shengimage.service;

import cn.com.laning.shengimage.model.dto.picture.*;
import cn.com.laning.shengimage.model.dto.user.UserQueryRequest;
import cn.com.laning.shengimage.model.entity.Picture;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.vo.AiSearchPictureVO;
import cn.com.laning.shengimage.model.vo.PictureVO;
import cn.com.laning.shengimage.model.vo.PictureReanalyzeResultVO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * @author lenovo
 * @description 针对表【picture(图片)】的数据库操作Service
 * @createDate 2026-04-24 20:09:26
 */
public interface PictureService extends IService<Picture> {

    /**
     * 上传图片
     *
     * @param inputSource
     * @param pictureUploadRequest
     * @param loginUser
     * @return
     */
    PictureVO uploadPicture(Object inputSource,
                            PictureUploadRequest pictureUploadRequest,
                            User loginUser);

    /**
     * 获取查询条件
     *
     * @param pictureQueryRequest
     * @return
     */
    QueryWrapper<Picture> getQueryWrapper(PictureQueryRequest pictureQueryRequest);

    /**
     * 获取 PictureVO
     *
     * @param picture
     * @param request
     * @return
     */
    PictureVO getPictureVO(Picture picture, HttpServletRequest request);

    /**
     * 获取列表
     *
     * @param picturePage
     * @param request
     * @return
     */
    Page<PictureVO> getPictureVOPage(Page<Picture> picturePage, HttpServletRequest request);

    /**
     * 关键词搜图（第 5 步：内部 AI 检索，供 Python find_picture 调用）
     *
     * 语义：在该用户的图里，找 tags/描述 命中关键词的图，按命中度排序返回公开字段。
     *
     * @param userId   用户 id（越权隔离：只搜这个用户的图）
     * @param keywords LLM 提取的关键词（非空）
     * @param limit    返回上限（null 时默认 10）
     * @return 命中的图片（公开字段），按相关度降序
     */
    List<AiSearchPictureVO> searchPicturesByKeywords(Long userId, List<String> keywords, Integer limit);

    /**
     * 批量重新分析图片（手动重测/模型升级后重跑）。
     */
    PictureReanalyzeResultVO reanalyzePictures(List<Long> pictureIds, User loginUser);

    /**
     * 校验
     *
     * @param picture
     */
    void validPicture(Picture picture);


    /**
     * 图片审核
     *
     * @param pictureReviewRequest
     * @param loginUser
     */
    void doPictureReview(PictureReviewRequest pictureReviewRequest, User loginUser);

    /**
     * 文件审核参数
     *
     * @param picture
     * @param loginUser
     */
    void fileReviewParams(Picture picture, User loginUser);


    /**
     * 删除图片
     * @param pictureId
     * @param loginUser
     */
    void deletePicture(long pictureId, User loginUser);

    /**
     * 编辑图片
     * @param pictureEditRequest
     * @param loginUser
     */
    void editPicture(PictureEditRequest pictureEditRequest, User loginUser);

    /**
     * 批量上传图片
     *
     * @param pictureUploadByBatchRequest
     * @param loginUser
     * @return 返回上传成功的图片数
     */
    int uploadPictureByBatch(PictureUploadByBatchRequest pictureUploadByBatchRequest,
                                 User loginUser);


    /**
     * 删除图片COS
     *
     * @param oldPicture
     */
    void clearPictureFile(Picture oldPicture);


    /**
     * 权限校验
     * @param loginUser
     * @param picture
     */
    void checkPictureAuth(User loginUser, Picture picture);

}
