-- 为文章与用户增加对外公开标识 public_id，避免地址栏/分享链接暴露自增主键。
-- 使用 MySQL RANDOM_BYTES 为存量数据生成 128 位随机标识（32 位十六进制）。

ALTER TABLE articles ADD COLUMN public_id VARCHAR(32) NULL;
UPDATE articles SET public_id = LOWER(HEX(RANDOM_BYTES(16))) WHERE public_id IS NULL;
ALTER TABLE articles MODIFY COLUMN public_id VARCHAR(32) NOT NULL;
ALTER TABLE articles ADD UNIQUE KEY uk_articles_public_id (public_id);

ALTER TABLE users ADD COLUMN public_id VARCHAR(32) NULL;
UPDATE users SET public_id = LOWER(HEX(RANDOM_BYTES(16))) WHERE public_id IS NULL;
ALTER TABLE users MODIFY COLUMN public_id VARCHAR(32) NOT NULL;
ALTER TABLE users ADD UNIQUE KEY uk_users_public_id (public_id);
