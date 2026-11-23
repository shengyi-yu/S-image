package cn.com.laning.shengimage.controller;

import cn.com.laning.shengimage.common.BaseResponse;
import cn.com.laning.shengimage.common.DeleteRequest;
import cn.com.laning.shengimage.common.ResultUtils;
import cn.com.laning.shengimage.exception.BusinessException;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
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
import cn.com.laning.shengimage.service.AlbumService;
import cn.com.laning.shengimage.service.UserService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 相册接口
 *
 * 一条规矩：Controller 只做三件事 —— 收参数、取登录用户、调 Service。
 * 业务逻辑一律写在 Service 里（比如校验、权限判断），Controller 保持"薄"。
 *
 * 访问前缀：/api/album（context-path 是 /api，见 application.yaml）
 * 调试地址：http://localhost:8123/api/album/add
 * 接口文档：http://localhost:8123/api/doc.html （Knife4j，新接口会自动出现）
 */
@Slf4j
@RestController
@RequestMapping("/album")
public class AlbumController {

    @Resource
    private AlbumService albumService;

    @Resource
    private UserService userService;

    /**
     * 创建相册
     *
     * 说明：这里没有写 @AuthCheck，因为 userService.getLoginUser(request) 本身
     * 在没登录时就会抛 40100 未登录。也就是说"取登录用户"这个动作天然要求登录。
     * 需要"必须是管理员"的接口，才额外加 @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)。
     */
    @PostMapping("/add")
    public BaseResponse<Long> addAlbum(@RequestBody AlbumAddRequest albumAddRequest,
                                       HttpServletRequest request) {
        ThrowUtils.throwIf(albumAddRequest == null, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        long albumId = albumService.createAlbum(albumAddRequest, loginUser);
        return ResultUtils.success(albumId);
    }

    /**
     * 分页获取【我的】相册列表
     *
     * 关键设计：下面强行把 userId 覆盖成登录用户。
     * 前端就算传 {"userId": 别人id} 也会被无视 —— 这叫"服务端不信任前端参数"。
     * 少了这一行，任何人都能翻别人的相册列表。
     */
    @PostMapping("/list/my")
    public BaseResponse<Page<Album>> listMyAlbum(@RequestBody AlbumQueryRequest albumQueryRequest,
                                                 HttpServletRequest request) {
        ThrowUtils.throwIf(albumQueryRequest == null, ErrorCode.PARAMS_ERROR);
        long current = albumQueryRequest.getCurrent();
        long size = albumQueryRequest.getPageSize();
        // 限制一页最多 20 条，防止有人一次把库撸空（项目里 SpaceController 也是这么防的）
        ThrowUtils.throwIf(size > 20, ErrorCode.PARAMS_ERROR, "每页最多 20 条");

        User loginUser = userService.getLoginUser(request);
        // ↓↓↓ 这一行是防越权的关键：不信前端，只认登录态
        albumQueryRequest.setUserId(loginUser.getId());

        Page<Album> albumPage = albumService.page(new Page<>(current, size),
                albumService.getQueryWrapper(albumQueryRequest));
        return ResultUtils.success(albumPage);
    }

    /**
     * 获取相册详情。公开相册允许游客查看，私有相册需要本人或管理员登录。
     */
    @PostMapping("/get/vo")
    public BaseResponse<AlbumVO> getAlbumVO(@RequestBody AlbumQueryRequest albumQueryRequest,
                                            HttpServletRequest request) {
        ThrowUtils.throwIf(albumQueryRequest == null || albumQueryRequest.getId() == null
                || albumQueryRequest.getId() <= 0, ErrorCode.PARAMS_ERROR, "相册 id 不能为空");
        User loginUser = getOptionalLoginUser(request);
        return ResultUtils.success(albumService.getAlbumDetail(
                albumQueryRequest.getId(), loginUser, request));
    }

    /**
     * 分页查询相册内图片。
     */
    @PostMapping("/list/picture/vo")
    public BaseResponse<Page<PictureVO>> listAlbumPictures(
            @RequestBody AlbumPictureQueryRequest albumPictureQueryRequest,
            HttpServletRequest request) {
        ThrowUtils.throwIf(albumPictureQueryRequest == null
                || albumPictureQueryRequest.getAlbumId() == null
                || albumPictureQueryRequest.getAlbumId() <= 0,
                ErrorCode.PARAMS_ERROR, "相册 id 不能为空");
        ThrowUtils.throwIf(albumPictureQueryRequest.getPageSize() > 20,
                ErrorCode.PARAMS_ERROR, "每页最多 20 条");
        User loginUser = getOptionalLoginUser(request);
        return ResultUtils.success(albumService.listAlbumPictures(
                albumPictureQueryRequest, loginUser, request));
    }

    /**
     * 删除相册
     *
     * 这个方法演示了"操作已有数据"的标准四步：
     *   1. 校验参数
     *   2. 查数据是否存在（不存在报 40400）
     *   3. 校验权限 —— 调用你在 AlbumServiceImpl 里填的 checkAlbumAuth
     *   4. 执行删除（删除是逻辑删除，isDelete 置 1，数据还在库里）
     */
    @PostMapping("/delete")
    public BaseResponse<Boolean> deleteAlbum(@RequestBody DeleteRequest deleteRequest,
                                             HttpServletRequest request) {
        // 注意：DeleteRequest 的 id 是 Long（包装类型），可能为 null。
        // 如果写成 getId() <= 0，当 id 没传时会发生自动拆箱 NPE，
        // 所以必须先判 null（项目里 SpaceController 就没判，是个小隐患，你可以顺手去修）。
        ThrowUtils.throwIf(deleteRequest == null || deleteRequest.getId() == null
                || deleteRequest.getId() <= 0, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        long id = deleteRequest.getId();
        // 判断是否存在
        Album oldAlbum = albumService.getById(id);
        ThrowUtils.throwIf(oldAlbum == null, ErrorCode.NOT_FOUND_ERROR);
        // 仅本人或管理员可删除（就是这一步在挡越权）
        albumService.checkAlbumAuth(loginUser, oldAlbum);
        // 操作数据库（逻辑删除）
        boolean result = albumService.removeById(id);
        ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR);
        return ResultUtils.success(true);
    }

    /**
     * 把图片放进相册 / 移出相册
     *
     * 请求体：{"pictureId": 123, "targetAlbumId": 456}   ← 移进相册 456
     *        {"pictureId": 123}                          ← targetAlbumId 省略 = 移出相册
     *
     * 这里只做三件事（业务全在 Service 里，含事务和权限）：
     *   1. 校验参数格式（pictureId 必须有）
     *   2. 取登录用户
     *   3. 调 service
     */
    @PostMapping("/move-picture")
    public BaseResponse<AlbumMovePictureResultVO> movePicture(
            @RequestBody AlbumMovePictureRequest movePictureRequest,
            HttpServletRequest request) {
        // pictureId 是 Long（包装类型），必须先判 null 再比大小，否则 null 会拆箱 NPE
        ThrowUtils.throwIf(movePictureRequest == null || movePictureRequest.getPictureId() == null
                || movePictureRequest.getPictureId() <= 0, ErrorCode.PARAMS_ERROR, "图片 id 不能为空");
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(albumService.movePictureToAlbum(movePictureRequest, loginUser));


    }

    /**
     * 【仅测试用】返回我的全部相册，包括被逻辑删除的
     *
     * 用途：和 /album/list/my 对比，验证 @TableLogic 逻辑删除是否生效。
     *   /album/list/my   → 只看得到 isDelete = 0 的
     *   /album/debug/my-all → isDelete = 1 的也能看到
     *
     * ⚠️ 生产环境不该暴露这种"能看到已删数据"的接口，这里只服务于静态测试页。
     */
    @PostMapping("/debug/my-all")
    public BaseResponse<List<Album>> debugListMyAll(HttpServletRequest request) {
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(albumService.listMyAlbumsIncludingDeleted(loginUser.getId()));
    }

    /**
     * 编辑相册（增量更新：只改传了的字段）
     *
     * 请求体示例：
     *   {"id": 123, "albumName": "新名字"}          ← 只改名字
     *   {"id": 123, "introduction": "新简介"}       ← 只改简介
     *   {"id": 123, "isPublic": 1}                 ← 发布到广场
     *   {"id": 123, "albumName": "新名字", "isPublic": 0}   ← 改多个字段
     *
     * 不传的字段 = 不修改（这就是 DTO 里全是包装类型的原因，null 是有意义的）
     */
    @PostMapping("/edit")
    public BaseResponse<Boolean> editAlbum(@RequestBody AlbumEditRequest albumEditRequest,
                                           HttpServletRequest request) {
        // id 是 Long，必须先判 null 再比大小，否则 null 拆箱 NPE
        ThrowUtils.throwIf(albumEditRequest == null || albumEditRequest.getId() == null
                || albumEditRequest.getId() <= 0, ErrorCode.PARAMS_ERROR, "相册 id 不能为空");
        User loginUser = userService.getLoginUser(request);
        albumService.editAlbum(albumEditRequest, loginUser);
        return ResultUtils.success(true);
    }

    /**
     * 发布 / 取消发布相册到广场
     *
     * 请求体：{"id": 123, "isPublic": 1}   ← 发布到广场（所有人可见）
     *        {"id": 123, "isPublic": 0}   ← 取消发布（收回私有）
     *
     * 为什么和 /edit 分开？因为"发布"是业务动作 —— 4b 步会在这里插入敏感内容审查，
     * 4c 步会要求用户确认。如果只是改字段，这些流程没地方挂。
     */
    @PostMapping("/publish")
    public BaseResponse<PublishCheckResultVO> publishAlbum(@RequestBody AlbumPublishRequest albumPublishRequest,
                                                           HttpServletRequest request) {
        ThrowUtils.throwIf(albumPublishRequest == null || albumPublishRequest.getId() == null
                || albumPublishRequest.getId() <= 0, ErrorCode.PARAMS_ERROR, "相册 id 不能为空");
        User loginUser = userService.getLoginUser(request);
        // 4c：返回审查结果，三种结局见 PublishCheckResultVO 注释
        // （published=true 已发布 / needConfirm=true 要弹窗 / high 抛异常）
        PublishCheckResultVO result = albumService.publishAlbum(albumPublishRequest, loginUser);
        return ResultUtils.success(result);
    }

    /**
     * 确认发布（4c 二次接口）
     *
     * 场景：/publish 返回 needConfirm=true 后，前端弹窗 → 用户点"确认发布" → 调这里
     * 请求体：{"id": 相册id}
     */
    @PostMapping("/publish/confirm")
    public BaseResponse<Boolean> confirmPublish(@RequestBody AlbumConfirmPublishRequest albumConfirmPublishRequest,
                                                HttpServletRequest request) {
        ThrowUtils.throwIf(albumConfirmPublishRequest == null || albumConfirmPublishRequest.getId() == null
                || albumConfirmPublishRequest.getId() <= 0, ErrorCode.PARAMS_ERROR, "相册 id 不能为空");
        User loginUser = userService.getLoginUser(request);
        albumService.confirmPublish(albumConfirmPublishRequest, loginUser);
        return ResultUtils.success(true);
    }

    /**
     * 公开页面允许游客访问，私有页面再要求登录。
     */
    private User getOptionalLoginUser(HttpServletRequest request) {
        try {
            return userService.getLoginUser(request);
        } catch (BusinessException e) {
            return null;
        }
    }
}
