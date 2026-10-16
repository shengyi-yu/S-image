package cn.com.laning.shengimage.model.dto.album;

import lombok.Data;

import java.io.Serializable;

/**
 * 把图片放进相册 / 移出相册的请求
 *
 * 语义：一张图同一时间只属于一个相册。
 * targetAlbumId 为 null 表示"移出相册"（回到未分类）。
 *
 * 注意：这里【故意不包含 userId】，也不包含旧相册 id。
 * 旧相册要从 picture 表查出来才知道（图片当前在哪个相册，是数据的状态，不是用户的输入）。
 */
@Data
public class AlbumMovePictureRequest implements Serializable {

    /**
     * 要移动的图片 id
     */
    private Long pictureId;

    /**
     * 目标相册 id。
     * null 表示"移出相册"（把 picture.albumId 置空，回到未分类）
     */
    private Long targetAlbumId;

    private static final long serialVersionUID = 1L;
}
