package cn.com.laning.shengimage.model.dto.picture;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 批量重新分析图片请求。
 */
@Data
public class PictureReanalyzeRequest implements Serializable {

    private List<Long> ids;

    private static final long serialVersionUID = 1L;
}
