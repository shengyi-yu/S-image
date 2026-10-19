package cn.com.laning.shengimage.controller;

import cn.com.laning.shengimage.common.BaseResponse;
import cn.com.laning.shengimage.common.ResultUtils;
import cn.com.laning.shengimage.exception.ErrorCode;
import cn.com.laning.shengimage.exception.ThrowUtils;
import cn.com.laning.shengimage.model.dto.album.AlbumQueryRequest;
import cn.com.laning.shengimage.model.entity.Album;
import cn.com.laning.shengimage.model.vo.AlbumVO;
import cn.com.laning.shengimage.service.AlbumService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;

/**
 * 分享广场接口（公开内容）
 *
 * 和 /album 的区别：
 *   /album  —— 你自己的相册（写操作，靠 checkAlbumAuth 把关）
 *   /square —— 所有人的公开相册（只读，靠【查询条件】把关）
 *
 * ★ 读权限的两种做法，这是第二种：
 *   1. 写操作：调 checkAlbumAuth 判断"是不是你的"
 *   2. 读操作：查询条件强制 isPublic = 1，前端传什么都改不了
 */
@Slf4j
@RestController
@RequestMapping("/square")
public class SquareController {

    @Resource
    private AlbumService albumService;

    /**
     * 广场列表：只返回公开的相册（isPublic = 1）
     *
     * ⚠️ 安全关键：第 3 行强制把 isPublic 覆盖成 1。
     *   如果不这么做，前端传 {"isPublic": 0} 就能看到所有人的私有相册 —— 越权泄漏。
     *   和 /album/list/my 里"强制 userId = 登录用户"是同一个套路：服务端不信任前端参数。
     *
     * 请求体：{"pageSize": 10}                       ← 只看公开的
     *        {"pageSize": 10, "albumName": "旅行"}   ← 在广场里搜相册名
     */
    @PostMapping("/list/page/vo")
    public BaseResponse<Page<AlbumVO>> listPublicAlbumByPage(@RequestBody AlbumQueryRequest albumQueryRequest,
                                                             HttpServletRequest request) {
        ThrowUtils.throwIf(albumQueryRequest == null, ErrorCode.PARAMS_ERROR);
        long current = albumQueryRequest.getCurrent();
        long size = albumQueryRequest.getPageSize();
        // 防爬虫：一页最多 20 条
        ThrowUtils.throwIf(size > 20, ErrorCode.PARAMS_ERROR, "每页最多 20 条");

        // ★★ 防越权的核心：服务端强制只查公开相册，无视前端传的 isPublic
        albumQueryRequest.setIsPublic(1);

        Page<Album> albumPage = albumService.page(new Page<>(current, size),
                albumService.getQueryWrapper(albumQueryRequest));
        // 转 VO（填充创建者昵称，广场卡片要显示"谁分享的"）
        return ResultUtils.success(albumService.getAlbumVOPage(albumPage, request));
    }
}
