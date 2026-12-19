package csulzc.My_Personal_Blogger.api.dto.social;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 关注 / 粉丝列表中的用户条目。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FollowUserDTO {

    private Long id;

    /** 对外公开标识（地址栏/分享使用） */
    private String publicId;

    private String username;

    private String displayName;

    private String avatar;

    private String bio;

    /** 与当前查询用户建立关注关系的时间 */
    private Instant followedAt;

    /** 当前登录用户是否也关注了该用户 */
    private boolean followedByMe;
}
