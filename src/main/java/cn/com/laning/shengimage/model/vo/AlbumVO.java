package cn.com.laning.shengimage.model.vo;

import cn.com.laning.shengimage.model.entity.Album;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;
import java.util.Date;

/**
 * 相册返回体（给前端看的形状）
 *
 * 为什么不直接返回 Album 实体？
 *   1. Album 里有些字段不该暴露给陌生人（比如 isDelete、以后可能加的内部标记）
 *   2. VO 可以塞"关联查询出来的字段"（这里是创建者 UserVO），实体塞不下
 *
 * 对照 SpaceVO / PictureVO 是同一个套路。
 */
@Data
public class AlbumVO implements Serializable {

    private Long id;

    private String albumName;

    private String introduction;

    /**
     * 封面图 url
     */
    private String coverUrl;

    /**
     * 相册内图片数量
     */
    private Long pictureCount;

    /**
     * 是否公开：0-私有 1-已发布到广场
     */
    private Integer isPublic;

    private Long userId;

    private Date createTime;

    /**
     * 创建者信息（关联查询填充，广场卡片上要显示"谁分享的"）
     */
    private UserVO user;

    /**
     * 实体 -> VO（字段同名才能拷过去）
     */
    public static AlbumVO objToVo(Album album) {
        if (album == null) {
            return null;
        }
        AlbumVO albumVO = new AlbumVO();
        BeanUtils.copyProperties(album, albumVO);
        return albumVO;
    }
}
