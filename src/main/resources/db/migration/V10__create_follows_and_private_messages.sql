-- ============================================
-- V10: 用户关注关系 + 用户私信记录
-- ============================================

-- 关注关系：以「关注方 + 被关注方」为联合主键，天然避免重复关注
CREATE TABLE user_follows (
    follower_id BIGINT      NOT NULL COMMENT '关注方用户 ID',
    followee_id BIGINT      NOT NULL COMMENT '被关注方用户 ID',
    created_at  DATETIME(6) NOT NULL COMMENT '关注时间',

    PRIMARY KEY (follower_id, followee_id),
    INDEX idx_user_follows_followee_created (followee_id, created_at),
    INDEX idx_user_follows_follower_created (follower_id, created_at),
    CONSTRAINT fk_user_follows_follower FOREIGN KEY (follower_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_follows_followee FOREIGN KEY (followee_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_general_ci;

-- 私信记录：仅当用户主动点击「同步私信记录」时写入
-- 以「同步发起者 + 会话对方」为联合主键，每个用户各存一份自己的会话快照
CREATE TABLE user_private_messages (
    sender_id       BIGINT      NOT NULL COMMENT '同步发起者（数据归属者）用户 ID',
    receiver_id     BIGINT      NOT NULL COMMENT '会话对方用户 ID',
    content         LONGTEXT    NOT NULL COMMENT '会话快照 JSON',
    message_count   INT         NOT NULL DEFAULT 0 COMMENT '快照消息条数',
    last_message_at DATETIME(6) NULL COMMENT '快照最后一条消息时间',
    synced_at       DATETIME(6) NOT NULL COMMENT '用户点击同步的时间',

    PRIMARY KEY (sender_id, receiver_id),
    INDEX idx_user_private_messages_receiver (receiver_id),
    CONSTRAINT fk_user_private_messages_sender FOREIGN KEY (sender_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_private_messages_receiver FOREIGN KEY (receiver_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_general_ci;
