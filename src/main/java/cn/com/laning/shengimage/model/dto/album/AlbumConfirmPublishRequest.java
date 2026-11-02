package cn.com.laning.shengimage.model.dto.album;

import lombok.Data;

import java.io.Serializable;

/**
 * 确认发布请求（4c 二次接口 /album/publish/confirm 的请求体）
 *
 * 只有相册 id —— 确认动作的语义是"我已知晓敏感提示，坚持发布这个相册"，
 * 发布的目标状态固定是 isPublic=1，不需要前端传（DTO 没字段 = 禁止改，决策 7）
 */
@Data
public class AlbumConfirmPublishRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 相册 id
     */
    private Long id;
}
