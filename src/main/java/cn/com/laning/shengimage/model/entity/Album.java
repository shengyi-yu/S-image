package cn.com.laning.shengimage.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 相册（私人图库的相册/分类层级）
 *
 * 对照表【album】，字段名必须和数据库列名完全一致
 * （因为 map-underscore-to-camel-case: false）
 */
@TableName(value = "album")
@Data
public class Album implements Serializable {

    /**
     * id
     *
     * 注意 IdType.ASSIGN_ID：由 MyBatis-Plus 生成雪花 id（和 Space 一致），
     * 不是数据库自增。如果你想改成数据库自增，把这里换成 IdType.AUTO，
     * 同时确认建表语句里的 auto_increment 生效。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 相册名称
     */
    private String albumName;

    /**
     * 相册简介
     */
    private String introduction;

    /**
     * 封面图 url（冗余字段，由后续"设置封面"接口维护）
     */
    private String coverUrl;

    /**
     * 相册内图片数量（冗余计数，由后续"移动图片到相册"接口在事务里维护）
     */
    private Long pictureCount;

    /**
     * 是否公开分享到广场：0-私有 1-公开
     */
    private Integer isPublic;

    /**
     * 创建用户 id
     */
    private Long userId;

    /**
     * 发布确认人 id（4c 敏感审查留痕：谁确认发布了这个相册）
     */
    private Long publishConfirmedBy;

    /**
     * 发布确认时间（留痕，审计追溯用："用户自己确认过的"）
     */
    private Date publishConfirmedAt;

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
     * 是否删除
     *
     * @TableLogic：MyBatis-Plus 逻辑删除标记。
     * 加了它之后，removeById() 不会真删，而是执行 update album set isDelete = 1；
     * 所有查询也会自动带上 isDelete = 0 的条件。这是"回收站"功能的基础。
     */
    @TableLogic
    private Integer isDelete;

    private static final long serialVersionUID = 1L;
}
