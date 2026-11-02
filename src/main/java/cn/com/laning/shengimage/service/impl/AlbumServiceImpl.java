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
import cn.com.laning.shengimage.model.dto.album.AlbumPublishRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumQueryRequest;
import cn.com.laning.shengimage.model.entity.Album;
import cn.com.laning.shengimage.model.entity.Picture;
import cn.com.laning.shengimage.model.entity.PictureAiAnalysis;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.vo.AlbumVO;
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
 *
 * 本文件里有 3 处 TODO 等着你填，搜索 "TODO(你填" 就能定位。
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

        // =====================================================================
        // TODO(你填 1/3)：同一用户下相册名不能重复
        //
        // 要求：如果该用户已经有同名相册，抛
        //       new BusinessException(ErrorCode.OPERATION_ERROR, "相册名已存在")
        //
        // 提示（MyBatis-Plus 的 lambdaQuery，一行就能查"是否存在"）：
        //   boolean exists = this.lambdaQuery()
        //           .eq(Album::getUserId, album.getUserId())
        //           .eq(Album::getAlbumName, album.getAlbumName())
        //           .exists();
        //   ThrowUtils.throwIf(exists, ErrorCode.OPERATION_ERROR, "相册名已存在");
        //
        // 想一下：为什么条件里必须带 userId？
        //   因为不同用户当然可以都有叫"旅行"的相册，只有"同一个人名下"才要求唯一。
        // =====================================================================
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
        // TODO(你填)：四小段，按请求流程顺序写
        //
        // ① 查数据（事务外查，事务里只做"改"）
        //    Album oldAlbum = this.getById(albumEditRequest.getId());
        //    查不到 -> throw NOT_FOUND_ERROR "相册不存在"
        Album oldalbum = this.getById(albumEditRequest.getId());
        if(oldalbum == null){
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        }
        // ② 越权校验
        //    this.checkAlbumAuth(loginUser, oldAlbum);   ← 复用你写过的
        this.checkAlbumAuth(loginUser, oldalbum);
        // ③ 组装要改的字段（增量：只把非 null 的塞进去）
        //    Album update = new Album();
        //    update.setId(albumEditRequest.getId());
        //    if (albumEditRequest.getAlbumName() != null) update.setAlbumName(albumEditRequest.getAlbumName());
        //    if (albumEditRequest.getIntroduction() != null) update.setIntroduction(...);
        //    if (albumEditRequest.getIsPublic() != null) update.setIsPublic(...);
        //    update.setEditTime(new Date());
        //
        //    ★ 关键：先调 this.validAlbum(update, false) 校验，再更新。
        //      add=false 允许 albumName 为 null（表示不改名），但传了就必须合法（trim 非空、≤30）
        //      ← 这就是 validAlbum 那个 add 参数存在的意义，第 1 步埋的伏笔现在兑现
        Album update = new Album();
        update.setId(albumEditRequest.getId());
        if(albumEditRequest.getAlbumName() != null) update.setAlbumName(albumEditRequest.getAlbumName());
        if(albumEditRequest.getIntroduction() != null) update.setIntroduction(albumEditRequest.getIntroduction());
        if(albumEditRequest.getIsPublic() != null) update.setIsPublic(albumEditRequest.getIsPublic());
        update.setEditTime(new Date());
        this.validAlbum(update, false);

        // ④ 更新
        //    boolean result = this.updateById(update);
        //    ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "编辑相册失败");
        //
        //    ⚠️⚠️ 这里用 updateById 是【对的】！
        //      和 movePictureToAlbum 里"必须用 LambdaUpdateWrapper"正好相反：
        //        · 移出相册：需要把 albumId 【写成 null】→ updateById 做不到（跳过 null）
        //        · 编辑相册：null 表示【这个字段不改】→ updateById 跳过 null 正是想要的
        //      同一个机制，两种意图，选错就静默失败。

        boolean result = this.updateById(update);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "相册编辑失败");
    }

    /**
     * 发布 / 取消发布相册到广场
     * （详见 AlbumService.publishAlbum 的 Javadoc）
     */
    @Override
    public PublishCheckResultVO publishAlbum(AlbumPublishRequest albumPublishRequest, User loginUser) {
        // TODO(你填)：四小段
        //
        // ① 查数据
        //    Album album = this.getById(albumPublishRequest.getId());
        //    查不到 -> throw NOT_FOUND_ERROR "相册不存在"
        Album album = this.getById(albumPublishRequest.getId());
        if(album == null) throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        // ② 越权校验
        //    this.checkAlbumAuth(loginUser, album);
        this.checkAlbumAuth(loginUser, album);
        // ③ 校验 isPublic 值合法（必须是 0 或 1，其它值报 PARAMS_ERROR "发布状态不合法"）
        //    Integer targetStatus = albumPublishRequest.getIsPublic();
        //    提示：targetStatus 可能是 null，要先判空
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

        // ⑤ 更新
        //    Album update = new Album();
        //    update.setId(album.getId());
        //    update.setIsPublic(targetStatus);
        //    update.setEditTime(new Date());
        //    boolean result = this.updateById(update);
        //    ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "发布状态更新失败");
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

        // =====================================================================
        // TODO(你填 2/3)：相册名校验
        //
        // 要求（对照 SpaceServiceImpl.validAlbum 的写法，一模一样就行）：
        //   1) 新增时（add == true）名称不能为空：
        //        StrUtil.isBlank(albumName) -> throw new BusinessException(ErrorCode.PARAMS_ERROR, "相册名称不能为空")
        //   2) 名字两边可能有空格（" 旅行 "），先 trim，再把 trim 后的值写回 album：
        //        album.setAlbumName(StrUtil.trim(albumName));
        //      然后重新判断 trim 后是不是空的（防止用户只打空格）—— 这是"你以为填了其实是空"的经典坑
        //   3) 长度上限 30 个字符（数据库 varchar(128) 是硬上限，业务上限更严，和空间名保持一致）：
        //        超过就抛 PARAMS_ERROR "相册名称过长"
        //   4) 简介 introduction 如果传了，长度不能超过 200：
        //        StrUtil.isNotBlank(...) && length > 200 -> 抛 PARAMS_ERROR "简介过长"
        //
        // 注意：校验失败一律用 throw new BusinessException(ErrorCode.XXX, "给用户看的中文提示")
        // =====================================================================

        // 下面这行只是占位，保证现在能编译通过；你写完上面的逻辑后可以删掉它
        log.debug("validAlbum 占位日志，albumName = {}, add = {}", albumName, add);
    }

    /**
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



        // =====================================================================
        // TODO(你填 3/3)：越权校验（整个改造里最重要的一处，面试必问）
        //
        // 背景：如果把"删除相册"的 id 随便改一个数字，就能删掉别人的相册，
        //       那就是越权漏洞。所有"操作已有数据"的接口都必须先过这一关。
        //
        // 要求：只有【相册创建者本人】或【管理员】才能操作，否则抛 NO_AUTH_ERROR。
        //
        // 提示：
        //   boolean isOwner = album.getUserId().equals(loginUser.getId());
        //   boolean isAdmin = userService.isAdmin(loginUser);
        //   if (!isOwner && !isAdmin) {
        //       throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        //   }
        //
        // 顺便想清楚两个问题（想好就行，不用写代码）：
        //   a) 公开分享到广场的相册（isPublic = 1），陌生人能删它吗？—— 不能，公开只代表"能看"。
        //      所以这里不判断 isPublic，公开与否不影响"能不能改"。
        //   b) 那"能看"的权限谁来管？—— 由广场列表接口负责，那里只查 isPublic = 1 的数据。
        //      也就是说：写操作靠这个方法把关，读操作靠查询条件把关。
        // =====================================================================

        // 下面这行只是占位，你写完上面的逻辑后可以删掉它
        log.debug("checkAlbumAuth 占位日志，albumId = {}", album.getId());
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
    public void movePictureToAlbum(AlbumMovePictureRequest movePictureRequest, User loginUser) {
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
            return;
        }

        // lambda 捕获的局部变量必须是"有效 final"（只能赋值一次），
        // 而上面两个 Album 都是先声明后赋值，所以复制一份给 lambda 用（对象还是同一个）
        final Album finalTargetAlbum = targetAlbum;
        final Album finalOldAlbum = oldAlbum;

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
            return true;
        });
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
