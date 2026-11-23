package cn.com.laning.shengimage.service;

import cn.com.laning.shengimage.model.dto.album.AlbumAddRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumConfirmPublishRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumEditRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumMovePictureRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumPictureQueryRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumPublishRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumQueryRequest;
import cn.com.laning.shengimage.model.entity.Album;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.vo.AlbumMovePictureResultVO;
import cn.com.laning.shengimage.model.vo.AlbumVO;
import cn.com.laning.shengimage.model.vo.PictureVO;
import cn.com.laning.shengimage.model.vo.PublishCheckResultVO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;

import javax.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 针对表【album(相册)】的数据库操作 Service
 *
 * 继承 IService<Album> 白送 save / page / lambdaQuery 等常用方法，
 * 所以接口里只需要声明"业务特有"的方法。
 */
public interface AlbumService extends IService<Album> {

    /**
     * 创建相册
     *
     * @param albumAddRequest 创建请求
     * @param loginUser       当前登录用户（由 Controller 从 session 取出，不信任前端）
     * @return 新相册 id
     */
    long createAlbum(AlbumAddRequest albumAddRequest, User loginUser);

    /**
     * 编辑相册（增量更新：只改传了的字段）
     *
     * 和创建的关键区别：validAlbum(album, false) 允许名称为 null（表示不改名），
     * 但如果传了名字，就必须是合法的（trim 后非空、长度 ≤ 30）。
     *
     * @param albumEditRequest 编辑请求（null 字段 = 不修改）
     * @param loginUser        当前登录用户
     */
    void editAlbum(AlbumEditRequest albumEditRequest, User loginUser);

    /**
     * 发布 / 取消发布相册到广场
     *
     * 单独一个方法而不是复用 editAlbum，因为"发布"是业务动作不是改字段 ——
     * 4c 在这里插入敏感内容审查，疑似敏感（medium）要用户确认。
     *
     * 4c 变更：返回值从 void 改为审查结果，三种结局看 PublishCheckResultVO 的注释：
     * published=true 已发布 / needConfirm=true 要前端弹窗 / high 和检测未完成直接抛异常。
     * 注意：取消发布（isPublic=0）不做审查，自己撤下自己的东西不需要审查。
     *
     * @param albumPublishRequest 发布请求（id + 目标状态 isPublic 0/1）
     * @param loginUser           当前登录用户
     * @return 发布审查结果
     */
    PublishCheckResultVO publishAlbum(AlbumPublishRequest albumPublishRequest, User loginUser);

    /**
     * 确认发布（4c 二次接口 /album/publish/confirm）
     *
     * 场景：publishAlbum 检测到 medium 返回 needConfirm=true，前端弹窗后用户坚持发布，
     * 走这里做两件事：① 留痕（publishConfirmedBy/At）② 真正发布（isPublic=1）。
     * high 风险的图根本不允许走到这一步（法务红线）。
     *
     * @param albumConfirmPublishRequest 确认请求（相册 id）
     * @param loginUser                  当前登录用户
     */
    void confirmPublish(AlbumConfirmPublishRequest albumConfirmPublishRequest, User loginUser);

    /**
     * 实体转 VO（填充创建者信息）
     */
    AlbumVO getAlbumVO(Album album, HttpServletRequest request);

    /**
     * 分页实体转 VO（批量填充创建者，避免 N+1 查询）
     */
    Page<AlbumVO> getAlbumVOPage(Page<Album> albumPage, HttpServletRequest request);

    /**
     * 获取相册详情：公开相册任何人可看，私有相册仅本人/管理员可看。
     */
    AlbumVO getAlbumDetail(Long albumId, User loginUser, HttpServletRequest request);

    /**
     * 分页查询相册内图片。
     */
    Page<PictureVO> listAlbumPictures(AlbumPictureQueryRequest queryRequest,
                                      User loginUser,
                                      HttpServletRequest request);

    /**
     * 校验相册参数
     *
     * @param album 待校验的相册对象
     * @param add   是否是新增场景（新增和修改的校验规则通常不同）
     */
    void validAlbum(Album album, boolean add);

    /**
     * 校验用户对相册是否有操作权限（越权防护的核心）
     *
     * @param loginUser 当前登录用户
     * @param album     目标相册
     */
    void checkAlbumAuth(User loginUser, Album album);

    /**
     * 【测试专用】查某个用户的全部相册，包括被逻辑删除的
     *
     * 用途：和 listMyAlbums（过滤了已删除）对比，验证 @TableLogic 逻辑删除是否生效。
     * 实现走 AlbumMapper 的手写 @Select，绕开 MP 自动加的 isDelete = 0 条件。
     *
     * @param userId 用户 id
     * @return 全部相册（含 isDelete = 1 的）
     */
    List<Album> listMyAlbumsIncludingDeleted(Long userId);

    /**
     * 把图片放进相册 / 移出相册
     *
     * 【业务语义】
     *   一张图同一时间只属于一个相册（picture.albumId 单值）。
     *   targetAlbumId 为 null 表示"移出相册"，把 picture.albumId 置空（回到未分类）。
     *
     * 【事务边界】★★ 本步最难的地方，三件事必须同生共死
     *   1. 改 picture.albumId（图片归属）
     *   2. 改【旧相册】的 pictureCount（-1，如果这张图原来在某个相册里）
     *   3. 改【新相册】的 pictureCount（+1，如果 targetAlbumId 非空）
     *   任何一件失败，全部回滚。否则会出现"图在 A 相册，但 A 的计数是 0"这种脏数据。
     *   实现方式：项目里用 TransactionTemplate 手动开事务，
     *   参照 PictureServiceImpl.uploadPicture 的写法：
     *       transactionTemplate.execute(status -> { ... return xxx; });
     *
     * 【权限校验】缺一不可
     *   a. 图片必须是当前用户的（否则别人能改你图片的归属）
     *   b. 目标相册必须是当前用户的（否则能往别人相册里塞图）
     *      → 用 checkAlbumAuth(loginUser, targetAlbum) 判断
     *
     * 【封面维护】album.coverUrl 是冗余字段，必须一起维护，否则列表页显示错乱
     *   - 移入时：如果目标相册还没有封面（coverUrl 为空），把这张图的 url 设为封面
     *   - 移出时：如果移出的这张图正好是旧相册的封面，必须处理。
     *     两种做法，选一种（在代码注释里说明为什么）：
     *       简单做法：清空 coverUrl（用户可以手动再设封面）
     *       进阶做法：取旧相册里剩下的第一张图当封面（要多查一次库）
     *
     * 【幂等性】
     *   如果图片已经在目标相册里了（picture.albumId == targetAlbumId），
     *   直接返回成功，不要重复加减 pictureCount —— 否则点两次按钮计数就错了。
     *
     * 【批量扩展】
     *   以后要"一次移动多张图"，把 pictureId 改成 List<Long>，
     *   在同一个事务里循环处理即可（跳过已经在目标相册的，保证幂等）。
     *
     * @param movePictureRequest 移动请求（pictureId + targetAlbumId）
     * @param loginUser          当前登录用户（由 Controller 从 session 取，不信任前端）
     */
    AlbumMovePictureResultVO movePictureToAlbum(AlbumMovePictureRequest movePictureRequest, User loginUser);

    /**
     * 获取查询条件
     */
    QueryWrapper<Album> getQueryWrapper(AlbumQueryRequest albumQueryRequest);
}
