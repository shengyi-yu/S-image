package cn.com.laning.shengimage.mapper;

import cn.com.laning.shengimage.model.entity.Album;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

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

}
