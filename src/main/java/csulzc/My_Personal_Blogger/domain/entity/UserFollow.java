package csulzc.My_Personal_Blogger.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 用户关注关系。
 *
 * <p>以「关注方 + 被关注方」作为联合主键，天然保证同一对用户不会重复关注；
 * {@code createdAt} 即关注时间。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@IdClass(UserFollowId.class)
@Table(name = "user_follows")
public class UserFollow {

    /** 关注方用户 ID */
    @Id
    @Column(name = "follower_id", nullable = false)
    private Long followerId;

    /** 被关注方用户 ID */
    @Id
    @Column(name = "followee_id", nullable = false)
    private Long followeeId;

    /** 关注时间 */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
