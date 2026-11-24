package cn.com.laning.shengimage.service.impl;

import cn.com.laning.shengimage.exception.BusinessException;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
import cn.com.laning.shengimage.mapper.AlbumMapper;
import cn.com.laning.shengimage.mapper.PictureAiAnalysisMapper;
import cn.com.laning.shengimage.mapper.PictureMapper;
import cn.com.laning.shengimage.model.dto.album.AlbumAddRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumConfirmPublishRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumEditRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumMovePictureRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumPictureQueryRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumPublishRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumQueryRequest;
import cn.com.laning.shengimage.model.dto.picture.PictureQueryRequest;
import cn.com.laning.shengimage.model.entity.Album;
import cn.com.laning.shengimage.model.entity.Picture;
import cn.com.laning.shengimage.model.entity.PictureAiAnalysis;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.vo.AlbumMovePictureResultVO;
import cn.com.laning.shengimage.model.vo.AlbumVO;
import cn.com.laning.shengimage.model.vo.PictureVO;
import cn.com.laning.shengimage.model.vo.PublishCheckResultVO;
import cn.com.laning.shengimage.service.AlbumService;
import cn.com.laning.shengimage.service.PictureAiService;
import cn.com.laning.shengimage.service.PictureService;
import cn.com.laning.shengimage.service.UserService;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSON;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 针对表【album(相册)】的数据库操作 Service 实现
 *
 * 读代码顺序提示：Controller 收请求 -> 这个类写业务 -> ServiceImpl 自带的 save/getById 操作数据库。
 */
@Service
@Slf4j
public class AlbumServiceImpl extends ServiceImpl<AlbumMapper, Album>
        implements AlbumService {

    @Resource
    private UserService userService;

    @Resource
    private PictureMapper pictureMapper;

    @Resource
    private PictureAiAnalysisMapper pictureAiAnalysisMapper;

    @Resource
    private PictureAiService pictureAiService;
    @Resource
    private PictureService pictureService;

    /**
     * 编程式事务（项目里的写法，参照 PictureServiceImpl.uploadPicture）
     * 用它包住"改图片 + 改旧相册计数 + 改新相册计数"，任何一步失败全部回滚
     */
    @Resource
    private TransactionTemplate transactionTemplate;

    /**
     * 创建相册
     */
    @Override
    public long createAlbum(AlbumAddRequest albumAddRequest, User loginUser) {
        ThrowUtils.throwIf(albumAddRequest == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);

        // 1. DTO -> 实体（字段同名才能拷过去，所以 DTO 的字段名要和实体一致）
        Album album = new Album();
        BeanUtils.copyProperties(albumAddRequest, album);

        // 2. 补默认值：私密优先（不传 isPublic 就当成私有）
        if (album.getIsPublic() == null) {
            album.setIsPublic(0);
        }
        // 新相册里还没有图片
        album.setPictureCount(0L);
        album.setEditTime(new Date());

        // 3. 参数校验（规则写在 validAlbum 里，待你填）
        this.validAlbum(album, true);

        // 4. userId 从登录态取，绝不用前端传的值 —— 这是防越权的第一道关
        album.setUserId(loginUser.getId());

        // 同名检查：同一用户下相册名不能重复（不同用户可以重名，所以条件必须带 userId）
        boolean  exists =  this.lambdaQuery()
                .eq(Album::getUserId, album.getUserId())
                .eq(Album::getAlbumName, album.getAlbumName())
                .exists();
        ThrowUtils.throwIf(exists, ErrorCode.OPERATION_ERROR, "相册名已存在");



        boolean result = this.save(album);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "创建相册失败");
        return album.getId();
    }

    /**
     * 编辑相册（增量更新：只改传了的字段）
     * （详见 AlbumService.editAlbum 的 Javadoc）
     */
    @Override
    public void editAlbum(AlbumEditRequest albumEditRequest, User loginUser) {
        // ① 查数据
        Album oldalbum = this.getById(albumEditRequest.getId());
        if(oldalbum == null){
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        }
        // ② 越权校验
        this.checkAlbumAuth(loginUser, oldalbum);
        // ③ 增量组装：只把非 null 的字段塞进 update（null = 这个字段不改）
        Album update = new Album();
        update.setId(albumEditRequest.getId());
        if(albumEditRequest.getAlbumName() != null) update.setAlbumName(albumEditRequest.getAlbumName());
        if(albumEditRequest.getIntroduction() != null) update.setIntroduction(albumEditRequest.getIntroduction());
        if(albumEditRequest.getIsPublic() != null) update.setIsPublic(albumEditRequest.getIsPublic());
        update.setEditTime(new Date());
        // 先校验再更新（validAlbum 的 add=false：不改名时允许 null，改名就必须合法）
        this.validAlbum(update, false);

        // ④ 更新。这里 updateById 是对的："null = 不改" 正是 updateById 跳 null 的语义
        //   （对比 movePictureToAlbum：那里要把 albumId 写成 null，必须用 LambdaUpdateWrapper）
        boolean result = this.updateById(update);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "相册编辑失败");
    }

    /**
     * 发布 / 取消发布相册到广场
     * （详见 AlbumService.publishAlbum 的 Javadoc）
     */
    @Override
    public PublishCheckResultVO publishAlbum(AlbumPublishRequest albumPublishRequest, User loginUser) {
        // ① 查数据
        Album album = this.getById(albumPublishRequest.getId());
        if(album == null) throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        // ② 越权校验
        this.checkAlbumAuth(loginUser, album);
        // ③ 校验 isPublic 值合法（必须 0 或 1；先判空）
        Integer targetStatus = albumPublishRequest.getIsPublic();
        if(targetStatus == null){
            throw new BusinessException(ErrorCode.PARAMS_ERROR , "请求参数错误");
        }
        if(targetStatus != 1 && targetStatus != 0 ){
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "请求参数错误");
        }
        // ④ ★ 敏感审查（4c 核心）：只有"发布"才审查，取消发布不审查
        //    判定逻辑在下面的 checkSensitiveBeforePublish（4 段菜谱在它头上，这段是你写的）
        PublishCheckResultVO checkResult = null;
        if (Integer.valueOf(1).equals(targetStatus)) {
            checkResult = checkSensitiveBeforePublish(album);
            if (checkResult != null && checkResult.isNeedConfirm()) {
                // medium：这一步不发布！把敏感信息带回去给前端弹窗 → /album/publish/confirm
                return checkResult;
            }
        }

        // ⑤ 更新发布状态
        Album update = new Album();
        update.setId(album.getId());
        update.setIsPublic(targetStatus);
        update.setEditTime(new Date());
        boolean result = this.updateById(update);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "发布状态更新失败");

        // 走到这里 = 审查通过并已生效（取消发布也返回这个，published 表示目标状态已生效）
        PublishCheckResultVO done = new PublishCheckResultVO();
        done.setPublished(true);
        done.setNeedConfirm(false);
        return done;
    }


    private PublishCheckResultVO checkSensitiveBeforePublish(Album album) {
        // ===== 段① 查出相册的所有图（@TableLogic 自动过滤 isDelete，不用手动加条件）=====
        List<Picture> pictureList = pictureService.lambdaQuery()
                .eq(Picture::getAlbumId, album.getId())
                .list();

        // 空相册没风险，直接放行
        if (CollUtil.isEmpty(pictureList)) {
            return null;
        }

        // ===== 段②-a：挑出"没出结果"的图（0=未检测，包含失败停在 0 的；null 防御历史数据）=====
        List<Picture> pendingList = new ArrayList<>();
        for (Picture p : pictureList) {
            Integer st = p.getSensitiveStatus();
            if (st == null || st == 0) {
                pendingList.add(p);
            }
        }

        // ===== 段②-b：一次 IN 查询拿全部日志，Java 分组：最新状态 + 失败次数一起到手 =====
        if (!pendingList.isEmpty()) {
            List<Long> pendingPicIds = pendingList.stream()
                    .map(Picture::getId).collect(Collectors.toList());
            List<PictureAiAnalysis> logs = pictureAiAnalysisMapper.selectList(
                    new LambdaQueryWrapper<PictureAiAnalysis>()
                            .in(PictureAiAnalysis::getPictureId, pendingPicIds)
                            .orderByDesc(PictureAiAnalysis::getId));

            Map<Long, PictureAiAnalysis> latestMap = new HashMap<>();  // 每图最新一条
            Map<Long, Integer> failCountMap = new HashMap<>();         // 每图失败次数（失败预算用）
            for (PictureAiAnalysis log : logs) {
                latestMap.putIfAbsent(log.getPictureId(), log);        // 全局倒序 → 首个即最新
                if (log.getStatus() != null && log.getStatus() == 3) {
                    failCountMap.merge(log.getPictureId(), 1, Integer::sum);
                }
            }

            // 分桶要穷尽（else 兜底）：在跑 → 等；其它（没日志/失败/漏网）→ 重测
            List<Picture> failedPics = new ArrayList<>();
            int pendingCount = 0;
            int maxFail = 0;
            for (Picture p : pendingList) {
                PictureAiAnalysis latest = latestMap.get(p.getId());
                if (latest != null && latest.getStatus() != null && latest.getStatus() == 1) {
                    pendingCount++;                       // 检测中：什么都不做
                } else {
                    failedPics.add(p);                    // 检测失败：等下推一把
                    Integer fc = failCountMap.get(p.getId());
                    if (fc != null && fc > maxFail) {
                        maxFail = fc;
                    }
                }
            }

            // ★ 先推一把：失败的自动重新分析（@Async 立即返回，异常内部兜底）
            for (Picture fp : failedPics) {
                pictureAiService.fillAiInfo(fp);
            }

            // ★ 再报错：两桶的不同命运写进文案（throw 之后发布中断，用户稍后重试）
            throw new BusinessException(ErrorCode.OPERATION_ERROR, String.format(
                    "还有 %d 张检测中、%d 张检测失败%s，稍后请重新发布",
                    pendingCount, failedPics.size(),
                    maxFail > 0 ? "（最多已失败 " + maxFail + " 次，已自动发起重新检测）"
                            : "（已自动发起重新检测）"));
        }

        // ===== 段③：三档聚合判定（真值表：high 一票否决 > medium 要确认 > 全 low 放行）=====
        Set<String> mediumTagSet = new HashSet<>();       // medium 图的敏感标签，合并去重
        for (Picture p : pictureList) {
            String risk = p.getRiskLevel();
            // 防御：4c 之前分析的老图 riskLevel 是空的，用 sensitiveStatus 兜底（2=疑似 → 当 medium）
            if (StrUtil.isBlank(risk)) {
                risk = (p.getSensitiveStatus() != null && p.getSensitiveStatus() == 2) ? "medium" : "low";
            }
            // high 必须先判且直接拒（法务红线，不给确认机会）
            if ("high".equalsIgnoreCase(risk)) {
                throw new BusinessException(ErrorCode.FORBIDDEN_ERROR, "内容涉及敏感信息，不允许发布");
            }
            if ("medium".equalsIgnoreCase(risk)) {
                // 解析这张图的敏感标签 JSON（如 "["人脸","车牌"]"），进集合自动去重
                if (StrUtil.isNotBlank(p.getSensitiveTags())) {
                    List<String> tags = JSONUtil.toList(
                            JSONUtil.parseArray(p.getSensitiveTags()), String.class);
                    mediumTagSet.addAll(tags);
                }
            }
        }

        if (mediumTagSet.isEmpty()) {
            return null;                                  // 全 low → 放行
        }

        // ===== 段④：构造"需要确认"的结果 =====
        PublishCheckResultVO result = new PublishCheckResultVO();
        result.setNeedConfirm(true);
        result.setRiskLevel("medium");
        result.setSensitiveTags(new ArrayList<>(mediumTagSet));
        return result;
    }

    @Override
    public void confirmPublish(AlbumConfirmPublishRequest albumConfirmPublishRequest, User loginUser) {
        // ① 查数据 + 越权
        Album album = this.getById(albumConfirmPublishRequest.getId());
        ThrowUtils.throwIf(album == null, ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        this.checkAlbumAuth(loginUser, album);

        // 确认动作也要重新核对当前状态，防止等待确认期间新增了 high 风险图片。
        this.checkSensitiveBeforePublish(album);

        // ② ★ 留痕 + 发布：写在【同一条 update】里（思考题答案）
        //    为什么一次而不是两次：它们是同一个业务动作（"经确认的发布"）的两个面，
        //    分两条写会短暂出现"已发布但没留痕"的中间态 —— 审计就漏了；
        //    单条 UPDATE 原子，要么都生效要么都不生效
        Album update = new Album();
        update.setId(album.getId());
        update.setIsPublic(1);
        update.setEditTime(new Date());
        update.setPublishConfirmedBy(loginUser.getId());
        update.setPublishConfirmedAt(new Date());
        boolean updated = this.updateById(update);
        ThrowUtils.throwIf(!updated, ErrorCode.OPERATION_ERROR, "确认发布失败");
    }

    /**
     * 实体转 VO（填充创建者信息）
     *
     * 这个是转换逻辑，和 SpaceServiceImpl.getSpaceVO 是同一个套路，我写好了不用你写。
     */
    @Override
    public AlbumVO getAlbumVO(Album album, HttpServletRequest request) {
        AlbumVO albumVO = AlbumVO.objToVo(album);
        Long userId = album.getUserId();
        if (userId != null && userId > 0) {
            User user = userService.getById(userId);
            albumVO.setUser(userService.getUserVO(user));
        }
        return albumVO;
    }

    /**
     * 分页实体转 VO（批量查创建者，避免"每条记录查一次用户"的 N+1 问题）
     */
    @Override
    public Page<AlbumVO> getAlbumVOPage(Page<Album> albumPage, HttpServletRequest request) {
        List<Album> albumList = albumPage.getRecords();
        Page<AlbumVO> albumVOPage = new Page<>(albumPage.getCurrent(), albumPage.getSize(), albumPage.getTotal());
        if (CollUtil.isEmpty(albumList)) {
            return albumVOPage;
        }
        // 1. 一次性查出这批相册的所有创建者（只发一条 SQL）
        Set<Long> userIdSet = albumList.stream().map(Album::getUserId).collect(Collectors.toSet());
        Map<Long, List<User>> userIdUserListMap = userService.listByIds(userIdSet).stream()
                .collect(Collectors.groupingBy(User::getId));
        // 2. 逐条填充
        List<AlbumVO> albumVOList = albumList.stream().map(AlbumVO::objToVo).collect(Collectors.toList());
        albumVOList.forEach(albumVO -> {
            Long userId = albumVO.getUserId();
            User user = null;
            if (userIdUserListMap.containsKey(userId)) {
                user = userIdUserListMap.get(userId).get(0);
            }
            albumVO.setUser(userService.getUserVO(user));
        });
        albumVOPage.setRecords(albumVOList);
        return albumVOPage;
    }

    @Override
    public AlbumVO getAlbumDetail(Long albumId, User loginUser, HttpServletRequest request) {
        Album album = this.getById(albumId);
        ThrowUtils.throwIf(album == null, ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        if (!Integer.valueOf(1).equals(album.getIsPublic())) {
            this.checkAlbumAuth(loginUser, album);
        }
        return this.getAlbumVO(album, request);
    }

    @Override
    public Page<PictureVO> listAlbumPictures(AlbumPictureQueryRequest queryRequest,
                                             User loginUser,
                                             HttpServletRequest request) {
        Album album = this.getById(queryRequest.getAlbumId());
        ThrowUtils.throwIf(album == null, ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        if (!Integer.valueOf(1).equals(album.getIsPublic())) {
            this.checkAlbumAuth(loginUser, album);
        }

        PictureQueryRequest pictureQuery = new PictureQueryRequest();
        pictureQuery.setCurrent(queryRequest.getCurrent());
        pictureQuery.setPageSize(queryRequest.getPageSize());
        pictureQuery.setSortField("createTime");
        pictureQuery.setSortOrder("descend");
        pictureQuery.setAlbumId(album.getId());
        pictureQuery.setSearchText(queryRequest.getSearchText());
        Page<Picture> picturePage = pictureService.page(
                new Page<>(pictureQuery.getCurrent(), pictureQuery.getPageSize()),
                pictureService.getQueryWrapper(pictureQuery));
        Page<PictureVO> pictureVOPage = pictureService.getPictureVOPage(picturePage, request);
        boolean ownerOrAdmin = loginUser != null
                && (album.getUserId().equals(loginUser.getId()) || userService.isAdmin(loginUser));
        if (!ownerOrAdmin) {
            pictureVOPage.getRecords().forEach(pictureVO -> {
                pictureVO.setSensitiveStatus(null);
                pictureVO.setSensitiveTags(null);
                pictureVO.setSensitiveCheckTime(null);
                pictureVO.setRiskLevel(null);
            });
        }
        return pictureVOPage;
    }

    /**
     * 校验相册参数
     */
    @Override
    public void validAlbum(Album album, boolean add) {
        ThrowUtils.throwIf(album == null, ErrorCode.PARAMS_ERROR);
        album.setAlbumName(StrUtil.trim(album.getAlbumName()));
        String albumName = album.getAlbumName();
        if(add){
            if(StrUtil.isBlank(albumName)){
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "相册名不能为空");
            }
        }
        if (albumName != null) {
            if (albumName.isEmpty()) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "相册名称不能为空");
            }
            if (albumName.length() > 30) {
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "相册名称过长");
            }
        }
        if(StrUtil.isNotBlank(album.getIntroduction()) && (album.getIntroduction()).length() > 200){
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "简介过长");
        }
    }

    /**
     * 越权校验（IDOR 防线）：只有相册创建者本人或管理员能操作
     *
     * 公开分享（isPublic=1）只代表"能看"，不代表"能改"，所以这里不判断 isPublic；
     * "能看"由广场列表的查询条件把关 —— 写操作靠本方法把关，读操作靠查询条件把关。
     */
    @Override
    public void checkAlbumAuth(User loginUser, Album album) {
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
        ThrowUtils.throwIf(album == null, ErrorCode.NOT_FOUND_ERROR);
        // 判断是否是本人
        boolean isOwner = album.getUserId().equals(loginUser.getId());
        // 判断是否是管理员
        boolean isAdmin = userService.isAdmin(loginUser);
        if(!isOwner && !isAdmin){
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
    }

    /**
     * 【测试专用】查全部相册（含逻辑删除的），用于验证 @TableLogic 是否生效
     *
     * 这一行是测试基础设施，不是你的作业，我直接写好了。
     * 注意它和 this.lambdaQuery().list() 的区别：
     *   - lambdaQuery() 会自动加 isDelete = 0，看不到已删除的
     *   - 这里走 mapper 的手写 @Select，原样执行 SQL，能看到 isDelete = 1 的
     */
    @Override
    public List<Album> listMyAlbumsIncludingDeleted(Long userId) {
        return this.baseMapper.selectAllByUserIdIncludingDeleted(userId);
    }

    /**
     * 把图片放进相册 / 移出相册
     * （业务语义、事务边界、权限要求，详见 AlbumService.movePictureToAlbum 的 Javadoc）
     */
    @Override
    public AlbumMovePictureResultVO movePictureToAlbum(AlbumMovePictureRequest movePictureRequest,
                                                       User loginUser) {
        Long pictureId = movePictureRequest.getPictureId();
        Long targetAlbumId = movePictureRequest.getTargetAlbumId();

        // ① 查数据：事务外查，事务里只做"改"
        Picture picture = pictureService.getById(pictureId);
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");

        Album targetAlbum = null;
        if (targetAlbumId != null) {
            targetAlbum = this.getById(targetAlbumId);
            ThrowUtils.throwIf(targetAlbum == null, ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        }
        Long oldAlbumId = picture.getAlbumId();
        Album oldAlbum = oldAlbumId != null ? this.getById(oldAlbumId) : null;

        // ② 权限：图片和相册都必须是本人或管理员的
        if (!picture.getUserId().equals(loginUser.getId()) && !userService.isAdmin(loginUser)) {
            throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        }
        if (targetAlbum != null) {
            this.checkAlbumAuth(loginUser, targetAlbum);
        }

        // ③ 幂等：已经在目标位置就直接返回，否则点两次按钮计数会错乱
        if (ObjUtil.equals(oldAlbumId, targetAlbumId)) {
            return buildMoveResult(true, null, null);
        }

        // ③.5 不变量审查：往已公开相册里加图等价于新增公开内容。
        // high 直接拒；medium 必须带确认标记；未检测则发起分析并阻止本次移动。
        boolean confirmedSensitive = false;
        if (targetAlbum != null && Integer.valueOf(1).equals(targetAlbum.getIsPublic())) {
            PublishCheckResultVO pictureCheck = checkPictureBeforeMovingToPublicAlbum(picture);
            if (pictureCheck != null && pictureCheck.isNeedConfirm()) {
                if (!Boolean.TRUE.equals(movePictureRequest.getConfirmSensitive())) {
                    return buildMoveResult(false, pictureCheck.getRiskLevel(),
                            pictureCheck.getSensitiveTags());
                }
                confirmedSensitive = true;
            }
        }

        // lambda 捕获的局部变量必须是"有效 final"（只能赋值一次），
        // 而上面两个 Album 都是先声明后赋值，所以复制一份给 lambda 用（对象还是同一个）
        final Album finalTargetAlbum = targetAlbum;
        final Album finalOldAlbum = oldAlbum;
        final boolean finalConfirmedSensitive = confirmedSensitive;

        // ④ 事务：改归属 + 旧相册计数 + 新相册计数，三件事同生共死，任何一件失败全部回滚
        transactionTemplate.execute(status -> {
            // 4.1 改图片归属。用 LambdaUpdateWrapper 而不是 updateById —— 后者跳过 null，
            //     移出相册时 albumId 根本置不了空（静默失败）
            int pictureUpdated = pictureMapper.update(null, new LambdaUpdateWrapper<Picture>()
                    .eq(Picture::getId, picture.getId())
                    .set(Picture::getAlbumId, targetAlbumId));
            ThrowUtils.throwIf(pictureUpdated <= 0, ErrorCode.OPERATION_ERROR, "图片归属更新失败");
            // 4.2 旧相册计数 -1（如果原来在某个相册里）
            if(oldAlbumId != null){
                boolean update = this.lambdaUpdate().eq(Album::getId, oldAlbumId)
                        .setSql("pictureCount = pictureCount - 1").update();
                ThrowUtils.throwIf(!update, ErrorCode.OPERATION_ERROR, "旧相册额度扣减失败");
            }
            // 4.3 新相册计数 +1（如果目标相册非 null）
            if(targetAlbumId != null){
                boolean update = this.lambdaUpdate().eq(Album::getId, targetAlbumId)
                        .setSql("pictureCount = pictureCount + 1").update();
                ThrowUtils.throwIf(!update, ErrorCode.OPERATION_ERROR, "新相册额度新增失败");
            }

            // 4.4 封面维护：移入时目标相册没封面就用这张图；移出时若是封面就清空。
            //     选"清空"而不是"自动挑下一张"：自动挑要多查一次库，且"哪张算下一张"本身是业务决策，
            //     交给用户手动设置更清晰（有明确的"封面"概念，而不是隐式规则）
            if (finalTargetAlbum != null && StrUtil.isBlank(finalTargetAlbum.getCoverUrl())) {
                boolean coverSet = this.lambdaUpdate().eq(Album::getId, targetAlbumId)
                        .set(Album::getCoverUrl, picture.getUrl()).update();
                ThrowUtils.throwIf(!coverSet, ErrorCode.OPERATION_ERROR, "封面设置失败");
            }
            if (finalOldAlbum != null && picture.getUrl() != null
                    && picture.getUrl().equals(finalOldAlbum.getCoverUrl())) {
                boolean coverCleared = this.lambdaUpdate().eq(Album::getId, oldAlbumId)
                        .set(Album::getCoverUrl, null).update();
                ThrowUtils.throwIf(!coverCleared, ErrorCode.OPERATION_ERROR, "封面清理失败");
            }
            if (finalConfirmedSensitive) {
                boolean confirmed = this.lambdaUpdate().eq(Album::getId, targetAlbumId)
                        .set(Album::getPublishConfirmedBy, loginUser.getId())
                        .set(Album::getPublishConfirmedAt, new Date()).update();
                ThrowUtils.throwIf(!confirmed, ErrorCode.OPERATION_ERROR, "发布确认留痕失败");
            }
            return true;
        });
        return buildMoveResult(true, null, null);
    }

    /**
     * 单张图片移入公开相册前的审查。
     *
     * 返回 null 表示 low、可直接移动；返回 needConfirm 表示 medium。
     * high 和检测未完成直接抛业务异常。
     */
    private PublishCheckResultVO checkPictureBeforeMovingToPublicAlbum(Picture picture) {
        Integer sensitiveStatus = picture.getSensitiveStatus();
        if (sensitiveStatus == null || sensitiveStatus == 0) {
            PictureAiAnalysis latest = pictureAiAnalysisMapper.selectOne(
                    new LambdaQueryWrapper<PictureAiAnalysis>()
                            .eq(PictureAiAnalysis::getPictureId, picture.getId())
                            .orderByDesc(PictureAiAnalysis::getId)
                            .last("LIMIT 1"));
            if (latest == null || !Integer.valueOf(1).equals(latest.getStatus())) {
                pictureAiService.fillAiInfo(picture);
            }
            throw new BusinessException(ErrorCode.OPERATION_ERROR,
                    "图片尚未完成敏感检测，已发起重新检测，请稍后重试");
        }

        String risk = picture.getRiskLevel();
        if (StrUtil.isBlank(risk)) {
            risk = Integer.valueOf(2).equals(sensitiveStatus) ? "medium" : "low";
        }
        if ("high".equalsIgnoreCase(risk)) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ERROR,
                    "图片涉及高风险敏感内容，不允许加入公开相册");
        }
        if (!"medium".equalsIgnoreCase(risk)) {
            return null;
        }

        List<String> sensitiveTags = new ArrayList<>();
        if (StrUtil.isNotBlank(picture.getSensitiveTags())) {
            sensitiveTags = JSONUtil.toList(
                    JSONUtil.parseArray(picture.getSensitiveTags()), String.class);
        }
        PublishCheckResultVO result = new PublishCheckResultVO();
        result.setNeedConfirm(true);
        result.setRiskLevel("medium");
        result.setSensitiveTags(sensitiveTags);
        return result;
    }

    private AlbumMovePictureResultVO buildMoveResult(boolean moved,
                                                     String riskLevel,
                                                     List<String> sensitiveTags) {
        AlbumMovePictureResultVO result = new AlbumMovePictureResultVO();
        result.setMoved(moved);
        result.setNeedConfirm(!moved);
        result.setRiskLevel(riskLevel);
        result.setSensitiveTags(sensitiveTags);
        return result;
    }

    /**
     * 获取查询条件
     */
    @Override
    public QueryWrapper<Album> getQueryWrapper(AlbumQueryRequest albumQueryRequest) {
        QueryWrapper<Album> queryWrapper = new QueryWrapper<>();
        if (albumQueryRequest == null) {
            return queryWrapper;
        }
        Long id = albumQueryRequest.getId();
        Long userId = albumQueryRequest.getUserId();
        String albumName = albumQueryRequest.getAlbumName();
        Integer isPublic = albumQueryRequest.getIsPublic();
        String sortField = albumQueryRequest.getSortField();
        String sortOrder = albumQueryRequest.getSortOrder();

        // 拼查询条件：第一个参数是"要不要拼这段条件"，第二个是列名（和实体字段名一致）
        queryWrapper.eq(ObjUtil.isNotEmpty(id), "id", id);
        queryWrapper.eq(ObjUtil.isNotEmpty(userId), "userId", userId);
        queryWrapper.eq(ObjUtil.isNotEmpty(isPublic), "isPublic", isPublic);
        queryWrapper.like(StrUtil.isNotBlank(albumName), "albumName", albumName);

        // 排序。注意：sortField 是前端传来的，直接拼进 SQL 理论上存在注入风险，
        // 这里先沿用项目里 SpaceServiceImpl 的现有写法，后续可以加字段白名单校验。
        queryWrapper.orderBy(StrUtil.isNotEmpty(sortField), "ascend".equals(sortOrder), sortField);
        return queryWrapper;
    }
}
