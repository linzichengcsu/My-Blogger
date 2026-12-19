package csulzc.My_Personal_Blogger.domain.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 关注关系联合主键：关注方 ID + 被关注方 ID。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserFollowId implements Serializable {

    private Long followerId;

    private Long followeeId;
}
