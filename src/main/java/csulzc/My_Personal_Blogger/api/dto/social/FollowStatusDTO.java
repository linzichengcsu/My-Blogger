package csulzc.My_Personal_Blogger.api.dto.social;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 当前用户与目标用户的关注关系状态及计数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FollowStatusDTO {

    private Long userId;

    /** 当前用户是否已关注目标用户 */
    private boolean following;

    /** 目标用户是否关注了当前用户 */
    private boolean followedBy;

    /** 目标用户的粉丝数 */
    private long followerCount;

    /** 目标用户的关注数 */
    private long followingCount;
}
