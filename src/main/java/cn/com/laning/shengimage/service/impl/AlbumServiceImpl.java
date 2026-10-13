package cn.com.laning.shengimage.service.impl;

import cn.com.laning.shengimage.exception.BusinessException;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
import cn.com.laning.shengimage.mapper.AlbumMapper;
import cn.com.laning.shengimage.mapper.PictureMapper;
import cn.com.laning.shengimage.model.dto.album.AlbumAddRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumMovePictureRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumQueryRequest;
import cn.com.laning.shengimage.model.entity.Album;
import cn.com.laning.shengimage.model.entity.Picture;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.service.AlbumService;
import cn.com.laning.shengimage.service.UserService;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.annotation.Resource;
import java.util.Date;
import java.util.List;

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
     * 校验用户对相册是否有操作权限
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
        // =====================================================================
        // TODO(你填)：实现这个方法。下面是"菜谱"，照着做，但代码要自己写。
        //
        // ─────────────────────────────────────────────────────────────
        // 第 1 步：查数据（在事务外面查，事务里只做"改"）
        // ─────────────────────────────────────────────────────────────
        //   1.1 从 movePictureRequest 取 pictureId、targetAlbumId
        //   1.2 查图片：
        //       Picture picture = pictureMapper.selectById(pictureId);
        //       查不到 -> throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "图片不存在")
        //   1.3 查目标相册（targetAlbumId 可能是 null！分两种情况）：
        //       Album targetAlbum = null;
        //       if (targetAlbumId != null) {
        //           targetAlbum = this.getById(targetAlbumId);   // this = 本类，getById 是 ServiceImpl 白送的
        //           查不到 -> throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "相册不存在")
        //       }
        //
        // ─────────────────────────────────────────────────────────────
        // 第 2 步：权限校验（★安全，缺一不可）
        // ─────────────────────────────────────────────────────────────
        //   2.1 图片必须是当前用户的（否则别人能改你图片的归属）：
        //       if (!picture.getUserId().equals(loginUser.getId()) && !userService.isAdmin(loginUser)) {
        //           throw new BusinessException(ErrorCode.NO_AUTH_ERROR);
        //       }
        //   2.2 目标相册必须是当前用户的（否则能往别人相册塞图）：
        //       if (targetAlbum != null) {
        //           this.checkAlbumAuth(loginUser, targetAlbum);   // ← 复用你写过的越权校验！
        //       }
        //
        // ─────────────────────────────────────────────────────────────
        // 第 3 步：幂等性判断（★别忘了，否则点两次按钮计数就错）
        // ─────────────────────────────────────────────────────────────
        //   Long oldAlbumId = picture.getAlbumId();    // 图片原来在哪个相册（可能是 null）
        //   if (ObjUtil.equals(oldAlbumId, targetAlbumId)) {
        //       return;      // 已经在目标位置了，什么都不做，直接返回
        //   }
        //   注意用 ObjUtil.equals 而不是 == ：两个都是 null 时，null == null 在基本类型比较里OK，
        //   但 Long 是对象，用 .equals 比较更稳，而 oldAlbumId 可能是 null，直接 .equals 会 NPE。
        //
        // ─────────────────────────────────────────────────────────────
        // 第 4 步：事务（★★ 本步核心，三件事同生共死）
        // ─────────────────────────────────────────────────────────────
        //   参照 PictureServiceImpl.uploadPicture 的写法：
        //
        //   transactionTemplate.execute(status -> {
        //       // 4.1 改图片归属
        //       // ⚠️⚠️ 隐藏坑：MyBatis-Plus 的 updateById 会【跳过 null 字段】！
        //       //      所以想把 albumId 置空（移出相册），用 updateById 是【做不到】的，
        //       //      必须用 LambdaUpdateWrapper 显式 set：
        //       pictureMapper.update(null, new LambdaUpdateWrapper<Picture>()
        //               .eq(Picture::getId, picture.getId())
        //               .set(Picture::getAlbumId, targetAlbumId));   // null 也能 set 进去
        //       ← 想不到这个就会中招：移出相册时 albumId 纹丝不动，但你没报错，静默失败
        //
        //       // 4.2 旧相册计数 -1（如果原来在某个相册里）
        //       if (oldAlbumId != null) {
        //           this.lambdaUpdate().eq(Album::getId, oldAlbumId)
        //                   .setSql("pictureCount = pictureCount - 1").update();
        //       }
        //
        //       // 4.3 新相册计数 +1（如果目标相册非 null）
        //       if (targetAlbumId != null) {
        //           this.lambdaUpdate().eq(Album::getId, targetAlbumId)
        //                   .setSql("pictureCount = pictureCount + 1").update();
        //       }
        //
        //       // 4.4 封面维护（简单做法）：
        //       //   移入时：如果目标相册 coverUrl 为空 -> 把这张图的 url 设为封面
        //       //   移出时：如果旧相册的 coverUrl 就是这张图的 url -> 清空旧相册的 coverUrl
        //       //   （在代码里写一句注释说明为什么选"清空"而不是"自动选下一张"）
        //
        //       return true;
        //   });
        //
        // ─────────────────────────────────────────────────────────────
        // 已经注入好的东西（直接用，不用自己写）：
        //   pictureMapper         —— 操作 picture 表
        //   transactionTemplate   —— 开事务
        //   userService           —— 判断是不是管理员
        //   this                  —— 本类，能调 getById / lambdaUpdate / checkAlbumAuth
        // 需要自己 import 的类：
        //   com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper
        // =====================================================================

        throw new UnsupportedOperationException("movePictureToAlbum 还没实现，先跑起来会看到这个异常");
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
