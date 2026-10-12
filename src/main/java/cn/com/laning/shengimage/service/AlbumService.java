package cn.com.laning.shengimage.service;

import cn.com.laning.shengimage.model.dto.album.AlbumAddRequest;
import cn.com.laning.shengimage.model.dto.album.AlbumQueryRequest;
import cn.com.laning.shengimage.model.entity.Album;
import cn.com.laning.shengimage.model.entity.User;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.IService;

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
     * 获取查询条件
     */
    QueryWrapper<Album> getQueryWrapper(AlbumQueryRequest albumQueryRequest);
}
