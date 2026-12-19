package csulzc.My_Personal_Blogger.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 用户私信记录（仅保存用户主动点击「同步私信记录」后的会话快照）。
 *
 * <p>一个用户对同一会话只保留一份自己的快照，因此使用
 * 「同步发起者 ID + 对方用户 ID」作为联合主键。未点击同步前，
 * 会话仅存在于服务端内存（且请求日志对消息正文脱敏），不会写入数据库。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@IdClass(UserPrivateMessageId.class)
@Table(name = "user_private_messages")
public class UserPrivateMessage {

    /** 同步发起者（数据归属者）用户 ID */
    @Id
    @Column(name = "sender_id", nullable = false)
    private Long senderId;

    /** 会话对方用户 ID */
    @Id
    @Column(name = "receiver_id", nullable = false)
    private Long receiverId;

    /** 会话快照（JSON 数组，逐条消息含发送者、内容、发送时间） */
    @Column(name = "content", nullable = false, columnDefinition = "LONGTEXT")
    private String content;

    /** 快照中的消息条数 */
    @Column(name = "message_count", nullable = false)
    private int messageCount;

    /** 快照中最后一条消息的发送时间 */
    @Column(name = "last_message_at")
    private Instant lastMessageAt;

    /** 用户点击同步的时间 */
    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;

    @PrePersist
    @PreUpdate
    protected void onSave() {
        syncedAt = Instant.now();
    }
}
