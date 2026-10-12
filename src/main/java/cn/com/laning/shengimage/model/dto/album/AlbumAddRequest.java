package cn.com.laning.shengimage.model.dto.album;

import lombok.Data;

import java.io.Serializable;

/**
 * 创建相册请求
 *
 * DTO = 前端传进来的请求体。注意这里【故意不包含 userId】，
 * 因为 userId 必须由服务端从登录态里取，绝不能让前端传（否则任何人都能往别人相册里塞数据）。
 */
@Data
public class AlbumAddRequest implements Serializable {

    /**
     * 相册名称
     */
    private String albumName;

    /**
     * 相册简介
     */
    private String introduction;

    /**
     * 是否公开：0-私有 1-公开（不传默认 0，私密优先）
     */
    private Integer isPublic;

    private static final long serialVersionUID = 1L;
}
