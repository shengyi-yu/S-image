package cn.com.laning.shengimage.model.dto.album;

import cn.com.laning.shengimage.common.PageRequest;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;

/**
 * 查询相册请求（分页）
 *
 * 继承 PageRequest 就白送了 current / pageSize / sortField / sortOrder。
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class AlbumQueryRequest extends PageRequest implements Serializable {

    /**
     * id
     */
    private Long id;

    /**
     * 创建用户 id
     */
    private Long userId;

    /**
     * 相册名称（模糊搜索）
     */
    private String albumName;

    /**
     * 是否公开：0-私有 1-公开
     */
    private Integer isPublic;

    private static final long serialVersionUID = 1L;
}
