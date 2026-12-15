package csulzc.My_Personal_Blogger.security;

import csulzc.My_Personal_Blogger.domain.entity.User;
import org.springframework.stereotype.Component;

/**
 * 权限策略的唯一出口：角色、归属与状态判断全部集中在此。
 *
 * <p>纯逻辑组件，不读取 {@code SecurityContextHolder}，因此可被业务服务安全依赖。
 * 业务服务收到显式的 {@link CurrentUser} 后，通过本组件完成鉴权。</p>
 */
@Component
public class AuthorizationGuard {

    /** 要求管理员权限。*/
    public void requireAdmin(CurrentUser currentUser) {
        if (currentUser == null || !currentUser.isAdmin()) {
            throw new SecurityException("需要管理员权限");
        }
    }

    /**
     * 要求当前用户是资源所有者或管理员。
     *
     * @param ownerId 资源所有者 ID；为 null 表示历史数据无归属，仅管理员可操作
     */
    public void requireOwnerOrAdmin(CurrentUser currentUser, Long ownerId, String resourceName) {
        if (currentUser == null) {
            throw new SecurityException("请先登录");
        }
        if (ownerId == null || (!currentUser.id().equals(ownerId) && !currentUser.isAdmin())) {
            throw new SecurityException("无权限操作此" + resourceName);
        }
    }

    /** 要求账号处于可用状态（非禁用、非锁定）。*/
    public void requireActive(CurrentUser currentUser) {
        if (currentUser == null) {
            throw new SecurityException("请先登录");
        }
        if (currentUser.status() == User.UserStatus.INACTIVE) {
            throw new IllegalStateException("用户已被禁用，请联系管理员");
        }
        if (currentUser.status() == User.UserStatus.LOCKED) {
            throw new IllegalStateException("用户已被锁定，请联系管理员");
        }
    }

    /** 是否有权查看指定作者的全部状态文章（作者本人或管理员）。*/
    public boolean canViewAllStatuses(CurrentUser currentUser, Long authorId) {
        if (currentUser == null) {
            return false;
        }
        return currentUser.isAdmin() || currentUser.id().equals(authorId);
    }
}
