package cn.com.laning.shengimage.model.dto.album;

import cn.com.laning.shengimage.common.PageRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;

/**
 * 相册内图片分页查询。
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class AlbumPictureQueryRequest extends PageRequest implements Serializable {

    /**
     * 相册 id（必传）
     */
    private Long albumId;

    /**
     * 图片名称、简介、AI 标签/描述的统一搜索词
     */
    private String searchText;

    private static final long serialVersionUID = 1L;
}
