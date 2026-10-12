-- =====================================================================
-- 相册表（私人图库的"相册/分类"层级）
-- 新增日期：第一次改造（feature/personal-album）
--
-- 设计说明（重要，先读懂再改）：
-- 1. 为什么不用 picture.category？
--    category 只是个字符串，不能重命名、不能设封面、不能统计数量、删不掉。
--    相册是"实体"，要能改名、能设封面、能算图片数，所以单独建表。
-- 2. 一张图属于一个相册还是多个？
--    当前设计：一张图只属于一个相册（像文件夹），靠后续给 picture 表加 albumId 字段实现。
--    以后若想"一张图同时属于多个相册"（像 Google Photos），再加一张中间表
--    picture_album(pictureId, albumId) 即可演进，不用推翻现在的表。
-- 3. 列名为什么是驼峰（albumName）而不是下划线（album_name）？
--    因为 application.yaml 里配了 mybatis-plus.configuration.map-underscore-to-camel-case: false，
--    所以列名必须和 Java 字段名一模一样，否则 MyBatis-Plus 找不到列（会报 Unknown column）。
-- =====================================================================

create table if not exists album
(
    id           bigint auto_increment comment 'id' primary key,
    albumName    varchar(128)                           not null comment '相册名称',
    introduction varchar(512)                           null comment '相册简介',
    coverUrl     varchar(512)                           null comment '封面图 url（冗余字段，列表页直接展示，不用每张都去查图片表）',
    pictureCount bigint       default 0                 not null comment '相册内图片数量（冗余计数，和 space.totalCount 一个套路，靠事务保证一致）',
    isPublic     tinyint      default 0                 not null comment '是否公开分享到广场：0-私有 1-公开',
    userId       bigint                                 not null comment '创建用户 id',
    createTime   datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    editTime     datetime     default CURRENT_TIMESTAMP not null comment '编辑时间',
    updateTime   datetime     default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete     tinyint      default 0                 not null comment '是否删除（逻辑删除，值 1 表示已删）',
    index idx_userId (userId),        -- 「我的相册列表」按 userId 查，必须建索引
    index idx_albumName (albumName),  -- 按相册名搜索
    index idx_isPublic (isPublic)     -- 分享广场只查公开相册
) comment '相册' collate = utf8mb4_unicode_ci;
