package cn.com.laning.shengimage.model.dto.ai;

import lombok.Data;

import java.io.Serializable;

/**
 * 内部按相册名搜索当前用户相册。
 */
@Data
public class AiSearchAlbumsRequest implements Serializable {

    private Long userId;

    private String albumName;

    private Integer limit;

    private static final long serialVersionUID = 1L;
}
