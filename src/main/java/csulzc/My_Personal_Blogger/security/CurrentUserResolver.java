package csulzc.My_Personal_Blogger.security;

import csulzc.My_Personal_Blogger.domain.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Web 安全上下文到业务身份的唯一适配层。
 *
 * <p>仅本组件允许依赖 {@link SecurityContextUtil}；控制器解析出 {@link CurrentUser}
 * 后显式传给业务服务，业务服务不再接触 Spring Security。</p>
 */
@Component
@RequiredArgsConstructor
public class CurrentUserResolver {

    private final SecurityContextUtil securityContextUtil;

    /**
     * 获取已登录用户；未登录或用户不存在时抛出异常。
     * 不校验账号状态，写操作由 {@link AuthorizationGuard#requireActive} 显式校验。
     */
    public CurrentUser requireCurrentUser() {
        return toCurrentUser(securityContextUtil.getCurrentUser());
    }

    /** 获取已登录用户；匿名访客返回 null（供公开接口使用，匿名时避免查库）。*/
    public CurrentUser currentUserOrNull() {
        if (securityContextUtil.getCurrentUserIdOrNull() == null) {
            return null;
        }
        return toCurrentUser(securityContextUtil.getCurrentUser());
    }

    private CurrentUser toCurrentUser(User user) {
        return new CurrentUser(user.getId(), user.getUsername(), user.getRole(), user.getStatus());
    }
}
