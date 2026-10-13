package cn.com.laning.shengimage.mapper;

import cn.com.laning.shengimage.model.entity.Album;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 针对表【album(相册)】的数据库操作 Mapper
 *
 * 这个接口看起来是空的，但继承 BaseMapper<Album> 之后就已经白送了
 * insert / deleteById / updateById / selectById / selectList / selectPage ... 全套单表 CRUD。
 * 这也是为什么项目里几乎看不到手写 SQL：XML 只在 src/main/resources/generator/mapper/ 下
 * 留了自动生成的壳，真正的查询都靠 Service 里的 QueryWrapper 拼。
 *
 * 什么时候才需要在这里写方法？—— 多表联查、复杂统计（比如"每个相册的图片数"聚合）时，
 * 可以在这里加方法并去 resources/generator/mapper/AlbumMapper.xml 写 SQL。
 *
 * @Entity cn.com.laning.shengimage.model.entity.Album
 */
public interface AlbumMapper extends BaseMapper<Album> {

    /**
     * 【测试专用】查某个用户的全部相册，包括被逻辑删除的。
     *
     * 为什么要绕开 @TableLogic？
     *   因为我们要"看见"被删掉的行，才能验证逻辑删除到底有没有生效。
     *
     * 为什么 @Select 能绕开？
     *   MyBatis-Plus 的逻辑删除（@TableLogic）只作用于它【自动生成】的 SQL
     *   （save / getById / lambdaQuery 那些）。手写的 @Select 会原样执行，MP 不会改它。
     *
     * ⚠️ 这既是能力也是风险：
     *   能查到"已删除"数据（测试需要），
     *   也可能不小心把已删数据泄漏给前端（生产环境要小心，这个方法只给测试页用）。
     *
     * @param userId 用户 id
     * @return 该用户的全部相册（含 isDelete = 1 的）
     */
    @Select("select * from album where userId = #{userId} order by id desc")
    List<Album> selectAllByUserIdIncludingDeleted(Long userId);
}
