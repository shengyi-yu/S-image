package cn.com.laning.shengimage.model.vo;

import cn.com.laning.shengimage.model.entity.Picture;
import cn.hutool.json.JSONUtil;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;
import java.util.Date;
import java.util.List;

@Data
public class PictureVO implements Serializable {

    /**
     * id
     */
    private Long id;

    /**
     * 图片 url
     */
    private String url;

    /**
     * 缩略图 url
     */
    private String thumbnailUrl;


    /**
     * 图片名称
     */
    private String name;

    /**
     * 简介
     */
    private String introduction;

    /**
     * 标签
     */
    private List<String> tags;

    /**
     * AI 生成的标签
     */
    private List<String> aiTags;

    /**
     * AI 生成的描述
     */
    private String aiDescription;

    /**
     * 最新敏感检测状态：0-未检测 1-正常 2-疑似敏感 3-确认敏感
     */
    private Integer sensitiveStatus;

    /**
     * 最新风险等级：low / medium / high
     */
    private String riskLevel;

    /**
     * 敏感标签（供图片主人查看，发布前审查使用）
     */
    private List<String> sensitiveTags;

    /**
     * 最近一次敏感检测时间
     */
    private Date sensitiveCheckTime;

    /**
     * 分类
     */
    private String category;

    /**
     * 文件体积
     */
    private Long picSize;

    /**
     * 图片宽度
     */
    private Integer picWidth;

    /**
     * 图片高度
     */
    private Integer picHeight;

    /**
     * 图片比例
     */
    private Double picScale;

    /**
     * 图片格式
     */
    private String picFormat;

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 空间 id
     */
    private Long spaceId;

    /**
     * 所属相册 id
     */
    private Long albumId;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 编辑时间
     */
    private Date editTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 创建用户信息
     */
    private UserVO user;

    private static final long serialVersionUID = 1L;

    /**
     * 封装类转对象
     */
    public static Picture voToObj(PictureVO pictureVO) {
        if (pictureVO == null) {
            return null;
        }
        Picture picture = new Picture();
        BeanUtils.copyProperties(pictureVO, picture);
        // 类型不同，需要转换  
        picture.setTags(JSONUtil.toJsonStr(pictureVO.getTags()));
        picture.setAiTags(JSONUtil.toJsonStr(pictureVO.getAiTags()));
        return picture;
    }

    /**
     * 对象转封装类
     */
    public static PictureVO objToVo(Picture picture) {
        if (picture == null) {
            return null;
        }
        PictureVO pictureVO = new PictureVO();
        BeanUtils.copyProperties(picture, pictureVO);
        // 类型不同，需要转换  
        pictureVO.setTags(JSONUtil.toList(picture.getTags(), String.class));
        pictureVO.setAiTags(JSONUtil.toList(picture.getAiTags(), String.class));
        pictureVO.setSensitiveTags(JSONUtil.toList(picture.getSensitiveTags(), String.class));
        return pictureVO;
    }
}
