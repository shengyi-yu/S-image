package cn.com.laning.shengimage.controller;

import cn.com.laning.shengimage.common.BaseResponse;
import cn.com.laning.shengimage.common.ResultUtils;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
import cn.com.laning.shengimage.model.dto.ai.AiSearchPicturesRequest;
import cn.com.laning.shengimage.model.dto.ai.AiManagePictureRequest;
import cn.com.laning.shengimage.model.dto.ai.AiGetAlbumRequest;
import cn.com.laning.shengimage.model.dto.ai.AiSearchAlbumsRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumMovePictureRequest;
import cn.com.laning.shengimage.model.entity.Album;
import cn.com.laning.shengimage.model.entity.User;
import cn.com.laning.shengimage.model.vo.AlbumVO;
import cn.com.laning.shengimage.model.vo.AiSearchPictureVO;
import cn.com.laning.shengimage.model.vo.AiAlbumRefVO;
import cn.com.laning.shengimage.model.vo.AiPictureRefVO;
import cn.com.laning.shengimage.model.vo.AlbumMovePictureResultVO;
import cn.com.laning.shengimage.service.AlbumService;
import cn.com.laning.shengimage.service.PictureService;
import cn.com.laning.shengimage.service.UserService;
import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 内部 AI 接口（服务间调用，不对前端开放）
 *
 * 安全设计（验收手册 D3）：
 * 1. 内部 token 鉴权：Headers: X-AI-Token，前端不知道这个 token，无法直调
 * 2. userId 必传且由 Java 注入给 Python、Python 原样带回 —— 永远不让前端指定身份
 * 3. 只返回公开字段（AiSearchPictureVO，DTO/VO 没字段 = 禁止看）
 */
@Slf4j
@RestController
@RequestMapping("/internal/ai")
public class InternalAiController {

    @Resource
    private PictureService pictureService;

    @Resource
    private AlbumService albumService;

    @Resource
    private UserService userService;

    /**
     * 内部密钥（配置在 application.yaml 的 ai-agent.internal-token）
     */
    @Value("${ai-agent.internal-token:}")
    private String internalToken;

    /**
     * 关键词搜图（供 Python find_picture 工具调用）
     */
    @PostMapping("/search-pictures")
    public BaseResponse<List<AiSearchPictureVO>> searchPictures(
            @RequestBody AiSearchPicturesRequest request,
            @RequestHeader(value = "X-AI-Token", required = false) String token) {
        // ① 内部 token 鉴权（内部接口的第一道门）
        checkToken(token);
        // ② 参数校验
        ThrowUtils.throwIf(request == null || request.getUserId() == null
                || request.getUserId() <= 0, ErrorCode.PARAMS_ERROR, "userId 不能为空");
        ThrowUtils.throwIf(request.getKeywords() == null || request.getKeywords().isEmpty(),
                ErrorCode.PARAMS_ERROR, "keywords 不能为空");
        // ③ 检索（核心逻辑在 PictureService，返回公开字段）
        List<AiSearchPictureVO> result = pictureService.searchPicturesByKeywords(
                request.getUserId(), request.getKeywords(), request.getLimit());
        return ResultUtils.success(result);
    }

    /**
     * 按名称搜索当前用户的相册，供 AI 把"旅行相册"解析成真实 albumId。
     */
    @PostMapping("/albums/search")
    public BaseResponse<List<AlbumVO>> searchAlbums(
            @RequestBody AiSearchAlbumsRequest request,
            @RequestHeader(value = "X-AI-Token", required = false) String token) {
        checkToken(token);
        ThrowUtils.throwIf(request == null || request.getUserId() == null
                || request.getUserId() <= 0, ErrorCode.PARAMS_ERROR, "userId 不能为空");
        int limit = request.getLimit() == null ? 10 : Math.max(1, Math.min(request.getLimit(), 20));
        List<Album> albums = albumService.lambdaQuery()
                .eq(Album::getUserId, request.getUserId())
                .like(StrUtil.isNotBlank(request.getAlbumName()),
                        Album::getAlbumName, request.getAlbumName())
                .orderByDesc(Album::getEditTime)
                .last("LIMIT " + limit)
                .list();
        return ResultUtils.success(albums.stream()
                .map(AlbumVO::objToVo)
                .collect(Collectors.toList()));
    }

    /**
     * AI 把图片移入相册。权限、计数、封面和公开相册审查全部复用 Java 业务逻辑。
     */
    @PostMapping("/pictures/move")
    public BaseResponse<AlbumMovePictureResultVO> movePicture(
            @RequestBody AiManagePictureRequest request,
            @RequestHeader(value = "X-AI-Token", required = false) String token) {
        checkToken(token);
        validateManageRequest(request);
        User user = userService.getById(request.getUserId());
        ThrowUtils.throwIf(user == null, ErrorCode.NO_AUTH_ERROR, "用户不存在");

        AlbumMovePictureRequest moveRequest = new AlbumMovePictureRequest();
        moveRequest.setPictureId(request.getPictureId());
        moveRequest.setTargetAlbumId(request.getAlbumId());
        moveRequest.setConfirmSensitive(Boolean.TRUE.equals(request.getConfirmSensitive()));
        return ResultUtils.success(albumService.movePictureToAlbum(moveRequest, user));
    }

    /**
     * AI 删除图片。删除前仍由 PictureService 做用户身份和空间权限校验。
     */
    @PostMapping("/pictures/delete")
    public BaseResponse<Boolean> deletePicture(
            @RequestBody AiManagePictureRequest request,
            @RequestHeader(value = "X-AI-Token", required = false) String token) {
        checkToken(token);
        validateManageRequest(request);
        User user = userService.getById(request.getUserId());
        ThrowUtils.throwIf(user == null, ErrorCode.NO_AUTH_ERROR, "用户不存在");
        pictureService.deletePicture(request.getPictureId(), user);
        return ResultUtils.success(true);
    }

    /**
     * 为 AI 确认弹窗解析图片显示名称。
     */
    @PostMapping("/pictures/get")
    public BaseResponse<AiPictureRefVO> getPictureRef(
            @RequestBody AiManagePictureRequest request,
            @RequestHeader(value = "X-AI-Token", required = false) String token) {
        checkToken(token);
        validateManageRequest(request);
        User user = userService.getById(request.getUserId());
        ThrowUtils.throwIf(user == null, ErrorCode.NO_AUTH_ERROR, "用户不存在");
        cn.com.laning.shengimage.model.entity.Picture picture =
                pictureService.getById(request.getPictureId());
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        ThrowUtils.throwIf(!picture.getUserId().equals(user.getId()) && !userService.isAdmin(user),
                ErrorCode.NO_AUTH_ERROR, "无权访问该图片");

        AiPictureRefVO result = new AiPictureRefVO();
        result.setId(picture.getId());
        result.setName(picture.getName());
        return ResultUtils.success(result);
    }

    /**
     * 为 AI 确认弹窗解析相册显示名称。
     */
    @PostMapping("/albums/get")
    public BaseResponse<AiAlbumRefVO> getAlbumRef(
            @RequestBody AiGetAlbumRequest request,
            @RequestHeader(value = "X-AI-Token", required = false) String token) {
        checkToken(token);
        ThrowUtils.throwIf(request == null || request.getUserId() == null
                || request.getAlbumId() == null, ErrorCode.PARAMS_ERROR, "相册参数不合法");
        User user = userService.getById(request.getUserId());
        ThrowUtils.throwIf(user == null, ErrorCode.NO_AUTH_ERROR, "用户不存在");
        Album album = albumService.getById(request.getAlbumId());
        ThrowUtils.throwIf(album == null, ErrorCode.NOT_FOUND_ERROR, "相册不存在");
        albumService.checkAlbumAuth(user, album);

        AiAlbumRefVO result = new AiAlbumRefVO();
        result.setId(album.getId());
        result.setAlbumName(album.getAlbumName());
        return ResultUtils.success(result);
    }

    private void checkToken(String token) {
        ThrowUtils.throwIf(internalToken == null || internalToken.isEmpty()
                || !internalToken.equals(token), ErrorCode.NO_AUTH_ERROR, "内部接口鉴权失败");
    }

    private void validateManageRequest(AiManagePictureRequest request) {
        ThrowUtils.throwIf(request == null || request.getUserId() == null
                || request.getUserId() <= 0 || request.getPictureId() == null
                || request.getPictureId() <= 0, ErrorCode.PARAMS_ERROR, "图片管理参数不合法");
    }
}
