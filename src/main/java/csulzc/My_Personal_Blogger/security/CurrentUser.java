package csulzc.My_Personal_Blogger.security;

import csulzc.My_Personal_Blogger.domain.entity.User;

/**
 * 业务层可见的当前登录用户快照（不可变）。
 *
 * <p>业务服务通过显式参数接收本类型，从而与 Spring Web 安全上下文解耦；
 * 本类型不依赖任何 Spring Security API。</p>
 */
public record CurrentUser(Long id, String username, User.UserRole role, User.UserStatus status) {

    /** 是否具备管理员权限（ADMIN / SUPER_ADMIN）。*/
    public boolean isAdmin() {
        return role == User.UserRole.ADMIN || role == User.UserRole.SUPER_ADMIN;
    }
}
