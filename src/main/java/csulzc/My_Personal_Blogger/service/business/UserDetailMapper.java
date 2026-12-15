package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.user.UserDetailDTO;
import csulzc.My_Personal_Blogger.domain.entity.User;

/**
 * 用户详情 DTO 映射。
 *
 * <p>计数由调用方提供：单用户场景直接 count，列表场景由批量查询预加载，
 * 避免映射器自身触发查询。</p>
 */
public final class UserDetailMapper {

    private UserDetailMapper() {
    }

    public static UserDetailDTO toDetail(User user, long articleCount, long commentCount) {
        return UserDetailDTO.builder()
                .id(user.getId())
                .publicId(user.getPublicId())
                .username(user.getUsername())
                .email(user.getEmail())
                .displayName(user.getDisplayName())
                .avatar(user.getAvatar())
                .bio(user.getBio())
                .status(user.getStatus())
                .role(user.getRole())
                .lastLoginAt(user.getLastLoginAt())
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .articleCount(articleCount)
                .commentCount(commentCount)
                .favoriteCount(0L) // 可根据需求扩展
                .build();
    }
}
