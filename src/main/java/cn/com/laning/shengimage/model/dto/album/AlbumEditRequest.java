package cn.com.laning.shengimage.model.dto.album;

import lombok.Data;

import java.io.Serializable;

/**
 * 编辑相册请求（增量更新：null 表示"这个字段不修改"）
 *
 * 和 AlbumAddRequest 的区别：
 *   Add 必须给 albumName（新建不能没名字）
 *   Edit 可以只给想改的字段，其余传 null 或不传
 *
 * 这就是为什么 validAlbum(album, add) 要有 add 参数 —— 同一套校验，两种场景规则不同。
 */
@Data
public class AlbumEditRequest implements Serializable {

    /**
     * 要编辑的相册 id（必须有）
     */
    private Long id;

    /**
     * 相册名称。null = 不修改
     */
    private String albumName;

    /**
     * 相册简介。null = 不修改
     */
    private String introduction;

    /**
     * 是否公开：0-私有 1-公开。null = 不修改
     */
    private Integer isPublic;

    private static final long serialVersionUID = 1L;
}
