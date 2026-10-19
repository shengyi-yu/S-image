package cn.com.laning.shengimage.model.dto.album;

import lombok.Data;

import java.io.Serializable;

/**
 * 发布 / 取消发布相册请求
 *
 * 为什么单独一个接口，而不是用 AlbumEditRequest 传 isPublic？
 *   因为"发布"是个【业务动作】，不只是改个字段 ——
 *   4b 步会在发布前插入敏感内容审查，4c 步会要求用户确认。
 *   如果只是改字段，这些流程没地方挂。
 */
@Data
public class AlbumPublishRequest implements Serializable {

    /**
     * 相册 id（必须有）
     */
    private Long id;

    /**
     * 目标状态：1-发布到广场  0-取消发布（收回私有）
     */
    private Integer isPublic;

    private static final long serialVersionUID = 1L;
}
