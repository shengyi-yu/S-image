-- =====================================================================
-- 第 2 步：把图片放进相册
-- 给 picture 表加 albumId，让图片可以归类到某个相册
--
-- 设计说明：
-- 1. 一张图同一时间只属于一个相册（picture.albumId 单值，文件夹式）。
--    albumId 为空 = 未归类（不等于"不在空间里"，那是 spaceId 管的事）。
--    以后要"一张图在多个相册"（Google Photos 式），加中间表 picture_album，
--    这个字段作废，但 album 表一个字都不用改。
-- 2. albumId 和 spaceId 是两个独立维度：
--    spaceId 管"图存在谁的仓库、谁能看"（权限/配额）
--    albumId 管"图归到哪一类"（整理）
--    所以一张公共图（spaceId=null）也可以有相册，一张私有图也可以没相册。
-- 3. 列名必须是驼峰 albumId（map-underscore-to-camel-case: false）。
-- =====================================================================

ALTER TABLE picture
    ADD COLUMN albumId BIGINT NULL COMMENT '所属相册 id（为空表示未归类）';

CREATE INDEX idx_albumId ON picture (albumId);
