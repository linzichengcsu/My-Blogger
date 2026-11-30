package csulzc.My_Personal_Blogger.security;

import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 认证主体读取工具。
 *
 * <p>只负责从 Spring Security 上下文解析「当前用户是谁」，不承载任何权限判断。
 * 权限策略统一由 {@link AuthorizationGuard} 负责，业务服务通过
 * {@link CurrentUserResolver} 获取 {@link CurrentUser}，不得直接依赖本类。</p>
 */
@Component
@RequiredArgsConstructor
public class SecurityContextUtil {

    private final UserRepository userRepository;

    /**
     * 获取当前登录用户ID
     */
    public Long getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new SecurityException("请先登录");
        }

        Object principal = authentication.getPrincipal();
        if (principal instanceof Long) {
            return (Long) principal;
        }

        throw new SecurityException("请先登录");
    }

    /**
     * 获取当前登录用户实体（带数据库查询）
     */
    public User getCurrentUser() {
        Long userId = getCurrentUserId();

        return userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
    }

    /**
     * 获取当前登录用户ID（未登录返回 null，不抛异常）
     */
    public Long getCurrentUserIdOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }

        Object principal = authentication.getPrincipal();
        return principal instanceof Long ? (Long) principal : null;
    }
}
