package cn.com.laning.shengimage.service.impl;

import cn.com.laning.shengimage.exception.BusinessException;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
import cn.com.laning.shengimage.manager.CosManager;
import cn.com.laning.shengimage.manager.FileManager;
import cn.com.laning.shengimage.manager.upload.FilePictureUpload;
import cn.com.laning.shengimage.manager.upload.PictureUploadTemplate;
import cn.com.laning.shengimage.manager.upload.UrlPictureUpload;
import cn.com.laning.shengimage.mapper.AlbumMapper;
import cn.com.laning.shengimage.mapper.PictureMapper;
import cn.com.laning.shengimage.model.dto.file.UploadPictureResult;
import cn.com.laning.shengimage.model.dto.picture.*;
import cn.com.laning.shengimage.model.entity.Picture;
import cn.com.laning.shengimage.model.entity.Space;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.entity.Album;
import cn.com.laning.shengimage.model.enums.PictureReviewStatusEnum;
import cn.com.laning.shengimage.model.vo.AiSearchPictureVO;
import cn.com.laning.shengimage.model.vo.PictureVO;
import cn.com.laning.shengimage.model.vo.PictureReanalyzeResultVO;
import cn.com.laning.shengimage.model.vo.UserVO;
import cn.com.laning.shengimage.service.PictureAiService;
import cn.com.laning.shengimage.service.PictureService;
import cn.com.laning.shengimage.service.SpaceService;
import cn.com.laning.shengimage.service.UserService;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.jdbc.SQL;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.BeanUtils;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * @author lenovo
 * @description 针对表【picture(图片)】的数据库操作Service实现
 * @createDate 2026-04-24 20:09:26
 */
@Service
@Slf4j
public class PictureServiceImpl extends ServiceImpl<PictureMapper, Picture>
        implements PictureService {


    @Resource
    private UserService userService;

    @Resource
    private FileManager fileManager;

    @Resource
    private FilePictureUpload filePictureUpload;

    @Resource
    private UrlPictureUpload urlPictureUpload;

    @Resource
    private CosManager cosManager;

    @Resource
    private SpaceService spaceService;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private PictureAiService pictureAiService;

    @Resource
    private AlbumMapper albumMapper;

    /**
     * 数据校验
     * @param picture
     */
    @Override
    public void validPicture(Picture picture) {
        ThrowUtils.throwIf(picture == null, ErrorCode.PARAMS_ERROR);
        // 从对象中取值
        Long id = picture.getId();
        String url = picture.getUrl();
        String introduction = picture.getIntroduction();
        // 修改数据时，id 不能为空，有参数则校验
        ThrowUtils.throwIf(ObjUtil.isNull(id), ErrorCode.PARAMS_ERROR, "id 不能为空");
        if (StrUtil.isNotBlank(url)) {
            ThrowUtils.throwIf(url.length() > 1024, ErrorCode.PARAMS_ERROR, "url 过长");
        }
        if (StrUtil.isNotBlank(introduction)) {
            ThrowUtils.throwIf(introduction.length() > 800, ErrorCode.PARAMS_ERROR, "简介过长");
        }
    }

    /**
     * 图片审核
     *
     * @param pictureReviewRequest
     * @param loginUser
     */
    @Override
    public void doPictureReview(PictureReviewRequest pictureReviewRequest, User loginUser) {
        // 1. 校验参数
        ThrowUtils.throwIf(pictureReviewRequest == null, ErrorCode.PARAMS_ERROR);
        Long id = pictureReviewRequest.getId();
        Integer reviewStatus = pictureReviewRequest.getReviewStatus();
        PictureReviewStatusEnum reviewStatusEnum = PictureReviewStatusEnum.getEnumByValue(reviewStatus);
        String reviewMessage = pictureReviewRequest.getReviewMessage();
        if (id == null || reviewStatusEnum == null || PictureReviewStatusEnum.REVIEWING.equals(reviewStatusEnum)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR);
        }
        // 2. 判断图片是否存在
        Picture oldPicture = this.getById(id);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        // 3. 校验审核状态是否重复
        if (oldPicture.getReviewStatus().equals(reviewStatus)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请勿重复审核");
        }
        // 4. 数据库操作
        Picture updatePicture = new Picture();
        BeanUtil.copyProperties(pictureReviewRequest, updatePicture);
        updatePicture.setReviewerId(loginUser.getId());
        updatePicture.setReviewTime(new Date());
        boolean result = this.updateById(updatePicture);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);


    }


    /**
     * 上传图片
     *
     * @param inputSource
     * @param pictureUploadRequest
     * @param loginUser
     * @return
     */
    @Override
    public PictureVO uploadPicture(Object inputSource, PictureUploadRequest pictureUploadRequest, User loginUser) {
        // 校验参数
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
        // 校验空间是否存在
        Long spaceId = pictureUploadRequest.getSpaceId();
        if(spaceId != null){
            Space space = spaceService.getById(spaceId);
            ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
            // 校验是否有空间权限，或者是否为管理员
            if(!loginUser.getId().equals(space.getUserId()) && !userService.isAdmin(loginUser)){
                throw new BusinessException(ErrorCode.NO_AUTH_ERROR, "没有空间权限");
            }
            // 校验额度
            if(space.getTotalCount() >= space.getMaxCount()){
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "空间条数不足");
            }
            if(space.getTotalSize() >= space.getMaxSize()){
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "空间大小不足");
            }
        }
        // 用于判断是新增还是更新图片
        Long pictureId = null;
        if (pictureUploadRequest != null) {
            pictureId = pictureUploadRequest.getId();
        }
        // 如果是更新图片，需要校验图片是否存在
        if (pictureId != null) {
            Picture oldPicture = this.getById(pictureId);
            ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
            // 校验是否拥有权限
            if (!oldPicture.getUserId().equals(loginUser.getId()) && !userService.isAdmin(loginUser)) {
                throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
            }
            // 校验空间是否一致
            if(spaceId == null){
                if(oldPicture.getSpaceId() != null){
                    spaceId = oldPicture.getSpaceId();
                }
            } else {
                if(ObjUtil.notEqual(spaceId, oldPicture.getSpaceId())){
                    throw new BusinessException(ErrorCode.PARAMS_ERROR, "空间id不一致");
                }
            }
        }
        // 上传图片，得到信息
        // 按照用户 id 划分目录 => 按照空间划分目录
        String uploadPathPrefix;
        if(spaceId == null){
            // 个人图库中尚未归档到空间/相册的图片
            uploadPathPrefix = String.format("library/%s", loginUser.getId());
        } else {
            // 上传到私有空间
            uploadPathPrefix = String.format("space/%s", spaceId);
        }


        // 根据inputSource 区分上传方式
        PictureUploadTemplate pictureUploadTemplate = filePictureUpload;
        if(inputSource instanceof String){
            pictureUploadTemplate = urlPictureUpload;
        }
        UploadPictureResult uploadPictureResult = pictureUploadTemplate.uploadPicture(inputSource, uploadPathPrefix);
        // 构造要入库的图片信息
        Picture picture = new Picture();
        picture.setSpaceId(spaceId);
        picture.setUrl(uploadPictureResult.getUrl());
        picture.setThumbnailUrl(uploadPictureResult.getThumbnailUrl());
        String picName = uploadPictureResult.getPicName();
        if(pictureUploadRequest != null && StrUtil.isNotBlank(pictureUploadRequest.getPicName())) {
            picName = pictureUploadRequest.getPicName();
        }
        picture.setName(picName);
        picture.setPicSize(uploadPictureResult.getPicSize());
        picture.setPicWidth(uploadPictureResult.getPicWidth());
        picture.setPicHeight(uploadPictureResult.getPicHeight());
        picture.setPicScale(uploadPictureResult.getPicScale());
        picture.setPicFormat(uploadPictureResult.getPicFormat());
        picture.setUserId(loginUser.getId());
        // 补充审核参数
        this.fileReviewParams(picture, loginUser);
        // 如果 pictureId 不为空，表示更新，否则是新增
        if (pictureId != null) {
            // 如果是更新，需要补充 id 和编辑时间
            picture.setId(pictureId);
            picture.setEditTime(new Date());
        }
        // 操作数据库
        // 开启事务
        Long finalSpaceId = spaceId;
        // 更新图片时，需要减去旧图片的大小和数量
        Long oldPicSize = 0L;
        if (pictureId != null) {
            Picture oldPicture = this.getById(pictureId);
            if (oldPicture != null && oldPicture.getSpaceId() != null) {
                oldPicSize = oldPicture.getPicSize() != null ? oldPicture.getPicSize() : 0L;
            }
        }
        Long finalOldPicSize = oldPicSize;
        Long finalPictureId = pictureId;
        transactionTemplate.execute(status -> {
            // 插入数据
            boolean result = this.saveOrUpdate(picture);
            ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "图片上传失败");
            // 只有私有空间才更新额度
            if (finalSpaceId != null) {
                // 新增时 +newSize, 更新时 +newSize - oldSize（净差值）
                long sizeDiff = picture.getPicSize() - finalOldPicSize;
                // 新增时 +1, 更新时 +0
                int countDiff = (finalPictureId != null) ? 0 : 1;
                boolean update = spaceService.lambdaUpdate()
                        .eq(Space::getId, finalSpaceId)
                        .setSql("totalSize = totalSize + " + sizeDiff)
                        .setSql("totalCount = totalCount + " + countDiff)
                        .update();
                ThrowUtils.throwIf(!update, ErrorCode.OPERATION_ERROR, "额度更新失败");
            }
            return picture;
        });

        // 更新空间的使用额度

        // 异步调用 AI 生成标签/描述（失败不影响上传，由 PictureAiService 内部兜底）
        pictureAiService.fillAiInfo(picture);

        return PictureVO.objToVo(picture);
    }

    /**
     * 分页获取图片封装
     * @param picturePage 分页数据
     * @param request     请求
     */
    @Override
    public Page<PictureVO> getPictureVOPage(Page<Picture> picturePage, HttpServletRequest request) {
        List<Picture> pictureList = picturePage.getRecords();
        Page<PictureVO> pictureVOPage = new Page<>(picturePage.getCurrent(), picturePage.getSize(), picturePage.getTotal());
        if (CollUtil.isEmpty(pictureList)) {
            return pictureVOPage;
        }
        // 对象列表 => 封装对象列表
        List<PictureVO> pictureVOList = pictureList.stream().map(PictureVO::objToVo).collect(Collectors.toList());
        // 1. 关联查询用户信息
        Set<Long> userIdSet = pictureList.stream().map(Picture::getUserId).collect(Collectors.toSet());
        Map<Long, List<User>> userIdUserListMap = userService.listByIds(userIdSet).stream()
                .collect(Collectors.groupingBy(User::getId));
        // 2. 填充信息
        pictureVOList.forEach(pictureVO -> {
            Long userId = pictureVO.getUserId();
            User user = null;
            if (userIdUserListMap.containsKey(userId)) {
                user = userIdUserListMap.get(userId).get(0);
            }
            pictureVO.setUser(userService.getUserVO(user));
        });
        pictureVOPage.setRecords(pictureVOList);
        return pictureVOPage;
    }


    @Override
    public PictureVO getPictureVO(Picture picture, HttpServletRequest request) {
        // 对象转封装类
        PictureVO pictureVO = PictureVO.objToVo(picture);
        // 关联查询用户信息
        Long userId = picture.getUserId();
        if (userId != null && userId > 0) {
            User user = userService.getById(userId);
            UserVO userVO = userService.getUserVO(user);
            pictureVO.setUser(userVO);
        }
        return pictureVO;
    }


    @Override
    public QueryWrapper<Picture> getQueryWrapper(PictureQueryRequest pictureQueryRequest) {
        QueryWrapper<Picture> queryWrapper = new QueryWrapper<>();
        if (pictureQueryRequest == null) {
            return queryWrapper;
        }
        // 从对象中取值
        Long id = pictureQueryRequest.getId();
        String name = pictureQueryRequest.getName();
        String introduction = pictureQueryRequest.getIntroduction();
        String category = pictureQueryRequest.getCategory();
        List<String> tags = pictureQueryRequest.getTags();
        Long picSize = pictureQueryRequest.getPicSize();
        Integer picWidth = pictureQueryRequest.getPicWidth();
        Integer picHeight = pictureQueryRequest.getPicHeight();
        Double picScale = pictureQueryRequest.getPicScale();
        String picFormat = pictureQueryRequest.getPicFormat();
        String searchText = pictureQueryRequest.getSearchText();
        Long userId = pictureQueryRequest.getUserId();
        Integer reviewStatus = pictureQueryRequest.getReviewStatus();
        String reviewMessage = pictureQueryRequest.getReviewMessage();
        Long reviewerId = pictureQueryRequest.getReviewerId();
        Long spaceId = pictureQueryRequest.getSpaceId();
        Long albumId = pictureQueryRequest.getAlbumId();
        boolean nullSpaceId = pictureQueryRequest.isNullSpaceId();
        String sortField = pictureQueryRequest.getSortField();
        String sortOrder = pictureQueryRequest.getSortOrder();
        // 从多字段中搜索
        if (StrUtil.isNotBlank(searchText)) {
            // 需要拼接查询条件
            // 加入 AI 生成的标签/描述，让 AI 标签也能被搜索到
            queryWrapper.and(qw -> qw.like("name", searchText)
                    .or()
                    .like("introduction", searchText)
                    .or()
                    .like("ai_tags", searchText)
                    .or()
                    .like("ai_description", searchText)
            );
        }
        queryWrapper.eq(ObjUtil.isNotEmpty(id), "id", id);
        queryWrapper.eq(ObjUtil.isNotEmpty(userId), "userId", userId);
        queryWrapper.eq(ObjUtil.isNotEmpty(spaceId), "spaceId", spaceId);
        queryWrapper.eq(ObjUtil.isNotEmpty(albumId), "albumId", albumId);
        queryWrapper.isNull(nullSpaceId, "spaceId");
        queryWrapper.like(StrUtil.isNotBlank(name), "name", name);
        queryWrapper.like(StrUtil.isNotBlank(introduction), "introduction", introduction);
        queryWrapper.like(StrUtil.isNotBlank(picFormat), "picFormat", picFormat);
        queryWrapper.like(ObjUtil.isNotEmpty(reviewMessage), "reviewMessage", reviewMessage);
        queryWrapper.eq(StrUtil.isNotBlank(category), "category", category);
        queryWrapper.eq(ObjUtil.isNotEmpty(picWidth), "picWidth", picWidth);
        queryWrapper.eq(ObjUtil.isNotEmpty(picHeight), "picHeight", picHeight);
        queryWrapper.eq(ObjUtil.isNotEmpty(picSize), "picSize", picSize);
        queryWrapper.eq(ObjUtil.isNotEmpty(picScale), "picScale", picScale);
        queryWrapper.eq(ObjUtil.isNotEmpty(reviewStatus), "reviewStatus", reviewStatus);
        queryWrapper.eq(ObjUtil.isNotEmpty(reviewerId), "reviewerId", reviewerId);
        // JSON 数组查询
        if (CollUtil.isNotEmpty(tags)) {
            for (String tag : tags) {
                queryWrapper.like("tags", "\"" + tag + "\"");
            }
        }
        // 排序
        queryWrapper.orderBy(StrUtil.isNotEmpty(sortField), sortOrder.equals("ascend"), sortField);
        return queryWrapper;
    }


    /**
     * 填充审核参数
     *
     * @param picture
     * @param loginUser
     */
    @Override
    public void fileReviewParams(Picture picture, User loginUser) {
        if (userService.isAdmin(loginUser)) {
            // 管理员自动过审
            picture.setReviewStatus(PictureReviewStatusEnum.PASS.getValue());
            picture.setReviewerId(loginUser.getId());
            picture.setReviewTime(new Date());
            picture.setReviewMessage("管理员自动过审");
        } else {
            // 普通用户编辑和创建都需要审核
            picture.setReviewStatus(PictureReviewStatusEnum.REVIEWING.getValue());
        }

    }

    @Override
    public void deletePicture(long pictureId, User loginUser) {
        ThrowUtils.throwIf(pictureId <= 0, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
        // 判断是否存在
        Picture oldPicture = this.getById(pictureId);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR);
        // 校验权限
        checkPictureAuth(loginUser, oldPicture);
        Album oldAlbum = oldPicture.getAlbumId() == null
                ? null : albumMapper.selectById(oldPicture.getAlbumId());

        transactionTemplate.execute(status -> {
            // 操作数据库
            boolean result = this.removeById(pictureId);
            ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
            if (oldAlbum != null) {
                int albumUpdated = albumMapper.update(null, new LambdaUpdateWrapper<Album>()
                        .eq(Album::getId, oldAlbum.getId())
                        .setSql("pictureCount = GREATEST(pictureCount - 1, 0)"));
                ThrowUtils.throwIf(albumUpdated <= 0, ErrorCode.OPERATION_ERROR, "相册计数更新失败");

                if (oldPicture.getUrl() != null
                        && oldPicture.getUrl().equals(oldAlbum.getCoverUrl())) {
                    Picture nextCover = this.lambdaQuery()
                            .eq(Picture::getAlbumId, oldAlbum.getId())
                            .orderByDesc(Picture::getCreateTime)
                            .last("LIMIT 1")
                            .one();
                    int coverUpdated = albumMapper.update(null, new LambdaUpdateWrapper<Album>()
                            .eq(Album::getId, oldAlbum.getId())
                            .set(Album::getCoverUrl, nextCover == null ? null : nextCover.getUrl()));
                    ThrowUtils.throwIf(coverUpdated <= 0, ErrorCode.OPERATION_ERROR, "相册封面更新失败");
                }
            }
            // 只有私有空间才释放额度
            if (oldPicture.getSpaceId() != null) {
                boolean update = spaceService.lambdaUpdate()
                        .eq(Space::getId, oldPicture.getSpaceId())
                        .setSql("totalSize = GREATEST(totalSize - " + safeLong(oldPicture.getPicSize()) + ", 0)")
                        .setSql("totalCount = GREATEST(totalCount - 1, 0)")
                        .update();
                ThrowUtils.throwIf(!update, ErrorCode.OPERATION_ERROR, "额度更新失败");
            }
            return oldPicture;
        });
        // 异步清理文件
        this.clearPictureFile(oldPicture);
    }

    @Override
    public void editPicture(PictureEditRequest pictureEditRequest, User loginUser) {
        // 在此处将实体类和 DTO 进行转换
        Picture picture = new Picture();
        BeanUtils.copyProperties(pictureEditRequest, picture);
        // 注意将 list 转为 string
        picture.setTags(JSONUtil.toJsonStr(pictureEditRequest.getTags()));
        // 设置编辑时间
        picture.setEditTime(new Date());
        // 数据校验
        this.validPicture(picture);
        // 判断是否存在
        long id = pictureEditRequest.getId();
        Picture oldPicture = this.getById(id);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR);
        // 校验权限
        checkPictureAuth(loginUser, oldPicture);
        // 补充审核参数
        this.fileReviewParams(picture, loginUser);
        // 操作数据库
        boolean result = this.updateById(picture);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
    }



    @Override
    public int uploadPictureByBatch(PictureUploadByBatchRequest pictureUploadByBatchRequest, User loginUser) {
        String searchText = pictureUploadByBatchRequest.getSearchText();
        // 格式化数量
        Integer count = pictureUploadByBatchRequest.getCount();
        ThrowUtils.throwIf(count > 30, ErrorCode.PARAMS_ERROR, "最多 30 条");
        String namePrefix = pictureUploadByBatchRequest.getNamePrefix();
        if (StrUtil.isBlank(namePrefix)) {
            namePrefix = searchText;
        }
        // 要抓取的地址
        String fetchUrl = String.format("https://cn.bing.com/images/async?q=%s&mmasync=1", searchText);
        Document document;
        try {
            document = Jsoup.connect(fetchUrl).get();
        } catch (IOException e) {
            log.error("获取页面失败", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "获取页面失败");
        }
        Element div = document.getElementsByClass("dgControl").first();
        if (ObjUtil.isNull(div)) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "获取元素失败");
        }
        Elements aElementList = div.select("a.iusc");
        int uploadCount = 0;
        for (Element aElement : aElementList) {
            // 从 a.iusc 的 m 属性获取原图 URL
            String mAttr = aElement.attr("m");
            String fileUrl = null;
            if (StrUtil.isNotBlank(mAttr)) {
                try {
                    cn.hutool.json.JSONObject mJson = cn.hutool.json.JSONUtil.parseObj(mAttr);
                    fileUrl = mJson.getStr("murl");
                } catch (Exception e) {
                    log.warn("解析 m 属性失败: {}", mAttr);
                }
            }
            if (StrUtil.isBlank(fileUrl)) {
                log.info("原图 URL 为空，已跳过");
                continue;
            }
            // 处理图片上传地址，防止出现转义问题
            int questionMarkIndex = fileUrl.indexOf("?");
            if (questionMarkIndex > -1) {
                fileUrl = fileUrl.substring(0, questionMarkIndex);
            }
            // 上传图片
            PictureUploadRequest pictureUploadRequest = new PictureUploadRequest();
            if (StrUtil.isNotBlank(namePrefix)) {
                // 设置图片名称，序号连续递增
                pictureUploadRequest.setPicName(namePrefix + (uploadCount + 1));
            }
            try {
                PictureVO pictureVO = this.uploadPicture(fileUrl, pictureUploadRequest, loginUser);
                log.info("图片上传成功, id = {}", pictureVO.getId());
                uploadCount++;
            } catch (Exception e) {
                log.error("图片上传失败", e);
                continue;
            }
            if (uploadCount >= count) {
                break;
            }
        }
        return uploadCount;
    }

    @Async
    @Override
    public void clearPictureFile(Picture oldPicture) {
        // 判断图片是否为多条记录使用
        String pictureUrl = oldPicture.getUrl();
        long count = this.lambdaQuery()
                .eq(Picture::getUrl, pictureUrl)
                .count();
        // 还有其他记录在使用，不许清理
        if(count > 0){
            return;
        }
        // 删除图片
        if (!cosManager.deleteObjectByUrl(pictureUrl)) {
            log.warn("跳过非 COS 图片文件清理, url = {}", pictureUrl);
        }
        // 删除缩略图
        String thumbnailUrl = oldPicture.getThumbnailUrl();
        if(StrUtil.isNotBlank(thumbnailUrl)){
            cosManager.deleteObjectByUrl(thumbnailUrl);
        }
    }

    private long safeLong(Long value) {
        return value == null ? 0L : Math.max(value, 0L);
    }

    /**
     * LIKE 通配符转义：把用户输入里的 % _ \ 变成普通字符，防 LIKE 注入
     * （不转义时搜 "%" 会命中全部图片）。反斜杠必须第一个处理。
     */
    private String escapeLike(String keyword) {
        return keyword.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    /**
     * 关键词搜图（第 5 步台阶 1：内部 AI 检索，供 Python find_picture 工具调用）
     *
     * 流程：① 参数收口 → ② 一次 SQL 拼条件（userId 越权隔离 + 关键词 OR 命中）
     *      → ③ 命中计分排序 → ④ 转 VO（只给公开字段）
     * 计分：ai_tags 命中 ×2、ai_description 命中 ×1；平局按创建时间新者优先
     */
    @Override
    public List<AiSearchPictureVO> searchPicturesByKeywords(Long userId, List<String> keywords, Integer limit) {
        if (userId == null || userId <= 0 || keywords == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "参数不合法");
        }
        int realLimit = (limit == null || limit <= 0) ? 10 : Math.min(limit, 20);
        List<String> validKeywords = keywords.stream()
                .filter(kw -> kw != null && !kw.trim().isEmpty())
                .map(String::trim)
                .distinct()                                  // LLM 偶尔给重复词，去重防重复计分
                .collect(Collectors.toList());
        if (validKeywords.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "keywords 不能为空");
        }
        LambdaQueryWrapper<Picture> Wrapper = new LambdaQueryWrapper<Picture>()
                .eq(Picture::getUserId, userId)
                .and(w -> {
                    for(int i=0; i<validKeywords.size(); i++){
                        String safe = escapeLike(validKeywords.get(i));
                        if(i > 0){
                            w.or();
                        }
                        w.like(Picture::getAiTags, safe)
                                .or()
                                .like(Picture::getAiDescription, safe);
                    }
                });
        List<Picture> matched = list(Wrapper);
        Map<Long, Integer> scoreMap = new HashMap<>();
        for (Picture picture : matched) {
            int score = 0;
            String aiTag = StrUtil.nullToEmpty(picture.getAiTags());
            String aiDescription = StrUtil.nullToEmpty(picture.getAiDescription());
            for (String validKeyword : validKeywords) {
                if (aiTag.contains(validKeyword)) {
                    score += 2;
                }
                if (aiDescription.contains(validKeyword)) {
                    score++;
                }
            }
            scoreMap.put(picture.getId(), score);
        }
        matched.sort(Comparator
                .comparingInt((Picture p) -> scoreMap.get(p.getId())).reversed()
                .thenComparing(Picture::getCreateTime, Comparator.reverseOrder())
                .thenComparing(Picture::getId, Comparator.reverseOrder()));
        List<AiSearchPictureVO> ans = new ArrayList<>();
        int size = Math.min(realLimit, matched.size());       // ★ 截断：只取前 N 名
        for (int i = 0; i < size; i++) {
            AiSearchPictureVO vo = new AiSearchPictureVO();
            BeanUtils.copyProperties(matched.get(i), vo);     // ★ 一张表抄一张表（bean → bean）
            ans.add(vo);
        }
        return ans;
    }

    @Override
    public PictureReanalyzeResultVO reanalyzePictures(List<Long> pictureIds, User loginUser) {
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
        ThrowUtils.throwIf(CollUtil.isEmpty(pictureIds), ErrorCode.PARAMS_ERROR, "图片 id 不能为空");

        List<Long> uniqueIds = pictureIds.stream()
                .filter(Objects::nonNull)
                .filter(id -> id > 0)
                .distinct()
                .limit(20)
                .collect(Collectors.toList());
        ThrowUtils.throwIf(uniqueIds.isEmpty(), ErrorCode.PARAMS_ERROR, "图片 id 不合法");

        List<Long> acceptedIds = new ArrayList<>();
        List<Long> skippedIds = new ArrayList<>();
        for (Long pictureId : uniqueIds) {
            Picture picture = this.getById(pictureId);
            if (picture == null) {
                skippedIds.add(pictureId);
                continue;
            }
            try {
                this.checkPictureAuth(loginUser, picture);
            } catch (BusinessException e) {
                skippedIds.add(pictureId);
                continue;
            }
            pictureAiService.fillAiInfo(picture);
            acceptedIds.add(pictureId);
        }

        PictureReanalyzeResultVO result = new PictureReanalyzeResultVO();
        result.setAcceptedIds(acceptedIds);
        result.setSkippedIds(skippedIds);
        return result;
    }


    @Override
    public void checkPictureAuth(User loginUser, Picture picture) {
        Long spaceId = picture.getSpaceId();
        Long loginUserId = loginUser.getId();
        if(spaceId == null){
            if(!picture.getUserId().equals(loginUserId) && !userService.isAdmin(loginUser)){
                throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
            }
        } else {
            // 私有空间只有管理员可以操作
            if(!picture.getUserId().equals(loginUserId)){
                throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
            }
        }
    }

}




