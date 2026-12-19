package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.user.UserProfileDTO;
import csulzc.My_Personal_Blogger.domain.entity.User;

/**
 * 用户公开资料 DTO 的唯一映射出口。
 *
 * <p>此前 {@code UserService}、{@code ArticleListAssembler}、{@code CommentService}、
 * {@code NotificationService} 各自手写一份 {@code UserProfileDTO} 组装逻辑，字段一变就要改多处，
 * 且出现过 {@code commentCount} 漏赋值的问题。所有用户公开资料映射统一走本类。</p>
 *
 * <p>无状态、无依赖，故实现为静态工具类，避免为纯映射引入额外的 Spring Bean 与构造器依赖。</p>
 */
public final class UserProfileMapper {

    private UserProfileMapper() {
    }

    /**
     * 仅映射用户基础字段，计数类字段留空。
     *
     * <p>用于评论者、通知发送者、文章作者等「嵌套展示」场景：这些位置只关心身份信息，
     * 额外统计会产生大量无意义的 count 查询。</p>
     */
    public static UserProfileDTO toProfile(User user) {
        if (user == null) {
            return null;
        }
        UserProfileDTO dto = new UserProfileDTO();
        dto.setId(user.getId());
        dto.setPublicId(user.getPublicId());
        dto.setUsername(user.getUsername());
        dto.setDisplayName(user.getDisplayName());
        dto.setAvatar(user.getAvatar());
        dto.setBio(user.getBio());
        dto.setCreatedAt(user.getCreatedAt());
        return dto;
    }

    /**
     * 映射用户公开资料并填充统计字段（用户主页 / 用户列表使用）。
     *
     * @param articleCount   该用户的文章数
     * @param commentCount   该用户的评论数
     * @param followerCount  该用户的粉丝数
     * @param followingCount 该用户关注的人数
     */
    public static UserProfileDTO toProfile(User user, long articleCount, long commentCount,
                                           long followerCount, long followingCount) {
        UserProfileDTO dto = toProfile(user);
        if (dto == null) {
            return null;
        }
        dto.setArticleCount(articleCount);
        dto.setCommentCount(commentCount);
        dto.setFollowerCount(followerCount);
        dto.setFollowingCount(followingCount);
        return dto;
    }
}
