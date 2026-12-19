package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.common.PageResponseDTO;
import csulzc.My_Personal_Blogger.api.dto.user.*;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.repository.ArticleRepository;
import csulzc.My_Personal_Blogger.repository.CommentRepository;
import csulzc.My_Personal_Blogger.repository.UserFollowRepository;
import csulzc.My_Personal_Blogger.repository.UserRepository;
import csulzc.My_Personal_Blogger.security.JwtTokenProvider;
import csulzc.My_Personal_Blogger.security.AuthorizationGuard;
import csulzc.My_Personal_Blogger.security.CurrentUser;
import csulzc.My_Personal_Blogger.service.infrastructure.JwtBlacklistService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 用户账号服务：资料查询/更新、状态管理、统计与搜索。
 *
 * <p>认证与密码相关能力已拆至 {@link AuthService}，此处保留同名方法作为兼容入口并委托调用，
 * 保持控制器与既有调用方无需改动。</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final ArticleRepository articleRepository;
    private final CommentRepository commentRepository;
    private final UserFollowRepository userFollowRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthorizationGuard authorizationGuard;
    private final JwtBlacklistService jwtBlacklistService;
    private final AuthService authService;

    /** 用户可排序字段白名单，避免无索引/不存在字段排序导致 filesort 或 500 */
    private static final Map<String, String> USER_SORT_WHITELIST = Map.of(
            "createdAt", "createdAt",
            "updatedAt", "updatedAt",
            "lastLoginAt", "lastLoginAt",
            "id", "id"
    );

    /**
     * 构建安全的用户排序（非法字段回退到 createdAt）
     */
    private Sort safeSort(String sortBy) {
        return Sort.by(USER_SORT_WHITELIST.getOrDefault(sortBy, "createdAt")).descending();
    }

    // ==================== 认证与密码（委托 AuthService） ====================

    /**
     * 用户注册
     */
    @Transactional
    public UserDetailDTO register(UserRegisterRequest request, User.UserRole role) {
        return authService.register(request, role);
    }

    /**
     * 用户登录（返回 Token）
     */
    @Transactional
    public LoginResponseDTO loginWithToken(UserLoginRequest request, String clientIp) {
        return authService.loginWithToken(request, clientIp);
    }

    /**
     * 刷新 Token
     */
    public LoginResponseDTO refreshToken(String refreshToken) {
        return authService.refreshToken(refreshToken);
    }

    /**
     * 用户登出
     */
    public void logout(String accessToken, String refreshToken) {
        authService.logout(accessToken, refreshToken);
    }

    /**
     * 忘记密码第一步：发送邮箱验证码
     */
    public void sendPasswordResetCode(String username, String email) {
        authService.sendPasswordResetCode(username, email);
    }

    /**
     * 忘记密码第二步：凭邮箱验证码重置密码
     */
    @Transactional
    public void resetPasswordWithCode(String username, String code, String newPassword) {
        authService.resetPasswordWithCode(username, code, newPassword);
    }

    /**
     * 修改密码
     */
    @Transactional
    public void changePassword(Long userId, String oldPassword, String newPassword, CurrentUser currentUser) {
        authService.changePassword(userId, oldPassword, newPassword, currentUser);
    }

    /**
     * 重置密码（管理员功能）
     */
    public void resetPassword(Long userId, String newPassword) {
        authService.resetPassword(userId, newPassword);
    }

    // ==================== 用户信息查询 ====================

    /**
     * 根据 ID 获取用户详情
     */
    public UserDetailDTO getUserDetail(Long userId, CurrentUser currentUser) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));

        // 校验当前登录用户是否为本人或管理员
        authorizationGuard.requireOwnerOrAdmin(currentUser, userId, "用户信息");

        return convertToDetailDTO(user);
    }

    /**
     * 根据用户名获取用户详情
     */
    public UserDetailDTO getUserDetailByUsername(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        return convertToDetailDTO(user);
    }

    /**
     * 获取用户公开资料
     */
    public UserProfileDTO getUserProfile(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        return convertToProfileDTO(user);
    }

    /**
     * 获取用户公开资料（通过用户名）
     * 注：此处仅需用户基础信息，使用 findByUsername（避免 findByUsernameWithArticles 的
     * LEFT JOIN FETCH u.articles 把该用户全部文章实体拉进内存）
     */
    public UserProfileDTO getUserProfileByUsername(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        return convertToProfileDTO(user);
    }

    /**
     * 获取用户公开资料（通过对外公开标识，地址栏访问使用）
     */
    public UserProfileDTO getUserProfileByPublicId(String publicId) {
        User user = userRepository.findByPublicId(publicId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        return convertToProfileDTO(user);
    }

    // ==================== 用户信息更新 ====================

    /**
     * 更新用户信息
     */
    @Transactional
    public UserDetailDTO updateUser(Long userId, UserUpdateRequest request, CurrentUser currentUser) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));

        // 校验当前登录用户是否为本人或管理员
        authorizationGuard.requireOwnerOrAdmin(currentUser, userId, "用户信息");

        // 更新字段
        if (StringUtils.hasText(request.getDisplayName())) {
            user.setDisplayName(request.getDisplayName());
        }
        if (request.getBio() != null) {
            user.setBio(request.getBio());
        }
        if (request.getAvatar() != null) {
            user.setAvatar(request.getAvatar());
        }

        User updatedUser = userRepository.save(user);
        return convertToDetailDTO(updatedUser);
    }

    // ==================== 用户统计信息 ====================

    /**
     * 获取用户活动统计
     */
    public UserActivityDTO getUserActivity(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));

        long articleCount = articleRepository.countByAuthor(user);
        long commentCount = commentRepository.countByCommenter(user);

        return UserActivityDTO.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .displayName(user.getDisplayName())
                .articleCount(articleCount)
                .commentCount(commentCount)
                .likeReceived(calculateTotalLikes(user))
                .lastActiveAt(user.getUpdatedAt())
                .build();
    }

    /**
     * 计算用户获得的总点赞数（SQL 聚合，避免加载该用户全部文章实体）
     */
    private long calculateTotalLikes(User user) {
        return articleRepository.sumLikeCountByAuthor(user);
    }

    /**
     * 统计用户文章数
     */
    public long countUserArticles(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        return articleRepository.countByAuthor(user);
    }

    /**
     * 统计用户评论数
     */
    public long countUserComments(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        return commentRepository.countByCommenter(user);
    }

    // ==================== 用户管理功能 ====================

    /**
     * 启用用户
     */
    @Transactional
    public void activateUser(Long userId, CurrentUser currentUser) {
        authorizationGuard.requireAdmin(currentUser);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        user.setStatus(User.UserStatus.ACTIVE);
        userRepository.save(user);
        // 解除封禁标记，允许新 token 生效
        jwtBlacklistService.unbanUser(userId);
    }

    /**
     * 禁用用户
     */
    @Transactional
    public void deactivateUser(Long userId, CurrentUser currentUser) {
        authorizationGuard.requireAdmin(currentUser);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        user.setStatus(User.UserStatus.INACTIVE);
        userRepository.save(user);
        // 封禁即时生效：iat 早于当前时间的 token 全部失效
        banUserTokens(userId);
    }

    /**
     * 锁定用户
     */
    @Transactional
    public void lockUser(Long userId, CurrentUser currentUser) {
        authorizationGuard.requireAdmin(currentUser);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        user.setStatus(User.UserStatus.LOCKED);
        userRepository.save(user);
        banUserTokens(userId);
    }

    /**
     * 解锁用户
     */
    @Transactional
    public void unlockUser(Long userId, CurrentUser currentUser) {
        authorizationGuard.requireAdmin(currentUser);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
        user.setStatus(User.UserStatus.ACTIVE);
        userRepository.save(user);
        jwtBlacklistService.unbanUser(userId);
    }

    /**
     * 删除用户（软删除或硬删除）
     */
    @Transactional
    public void deleteUser(Long userId, boolean softDelete, CurrentUser currentUser) {
        authorizationGuard.requireAdmin(currentUser);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));

        if (softDelete) {
            user.setStatus(User.UserStatus.INACTIVE);
            userRepository.save(user);
        } else {
            commentRepository.deleteByArticle(null);
            userRepository.delete(user);
        }
        banUserTokens(userId);
    }

    /**
     * 封禁用户的全部 token：写入封禁时间戳，TTL 取 refresh token 有效期
     *（其到期后该用户旧 token 已全部自然过期，标记可自动清除）
     */
    private void banUserTokens(Long userId) {
        jwtBlacklistService.banUser(userId, System.currentTimeMillis(),
                jwtTokenProvider.getJwtProperties().getRefreshExpiration());
    }

    // ==================== 用户查询与搜索 ====================

    /**
     * 分页查询所有用户
     */
    public PageResponseDTO<UserProfileDTO> getAllUsers(int page, int size, String sortBy) {
        Pageable pageable = PageRequest.of(page, size, safeSort(sortBy));
        Page<User> userPage = userRepository.findAll(pageable);

        Map<Long, Long> articleCounts = loadArticleCounts(userPage.getContent());
        Map<Long, Long> commentCounts = loadCommentCounts(userPage.getContent());
        Map<Long, Long> followerCounts = loadFollowerCounts(userPage.getContent());
        Map<Long, Long> followingCounts = loadFollowingCounts(userPage.getContent());

        List<UserProfileDTO> dtos = userPage.getContent().stream()
                .map(user -> convertToProfileDTO(user, articleCounts, commentCounts, followerCounts, followingCounts))
                .collect(Collectors.toList());

        return PageResponseDTO.<UserProfileDTO>builder()
                .content(dtos)
                .page(userPage.getNumber())
                .size(userPage.getSize())
                .totalElements(userPage.getTotalElements())
                .totalPages(userPage.getTotalPages())
                .first(userPage.isFirst())
                .last(userPage.isLast())
                .build();
    }

    /**
     * 根据状态查询用户（数据库过滤，避免全表加载后在内存过滤）
     */
    public List<UserDetailDTO> getUsersByStatus(User.UserStatus status) {
        List<User> users = userRepository.findByStatus(status);

        Map<Long, Long> articleCounts = loadArticleCounts(users);
        Map<Long, Long> commentCounts = loadCommentCounts(users);

        return users.stream()
                .map(user -> convertToDetailDTO(user, articleCounts, commentCounts))
                .collect(Collectors.toList());
    }

    /**
     * 搜索用户（根据用户名或显示名称，数据库模糊查询 + 数据库分页）
     */
    public PageResponseDTO<UserProfileDTO> searchUsers(String keyword, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<User> userPage = userRepository.findByUsernameContainingOrDisplayNameContaining(keyword, keyword, pageable);

        Map<Long, Long> articleCounts = loadArticleCounts(userPage.getContent());
        Map<Long, Long> commentCounts = loadCommentCounts(userPage.getContent());
        Map<Long, Long> followerCounts = loadFollowerCounts(userPage.getContent());
        Map<Long, Long> followingCounts = loadFollowingCounts(userPage.getContent());

        List<UserProfileDTO> dtos = userPage.getContent().stream()
                .map(user -> convertToProfileDTO(user, articleCounts, commentCounts, followerCounts, followingCounts))
                .collect(Collectors.toList());

        return PageResponseDTO.<UserProfileDTO>builder()
                .content(dtos)
                .page(userPage.getNumber())
                .size(userPage.getSize())
                .totalElements(userPage.getTotalElements())
                .totalPages(userPage.getTotalPages())
                .first(userPage.isFirst())
                .last(userPage.isLast())
                .build();
    }

    // ==================== 数据统计功能 ====================

    /**
     * 统计活跃用户数
     */
    public long countActiveUsers() {
        return userRepository.countByStatus(User.UserStatus.ACTIVE);
    }

    /**
     * 统计禁用用户数
     */
    public long countInactiveUsers() {
        return userRepository.countByStatus(User.UserStatus.INACTIVE);
    }

    /**
     * 统计锁定用户数
     */
    public long countLockedUsers() {
        return userRepository.countByStatus(User.UserStatus.LOCKED);
    }

    /**
     * 获取总用户数
     */
    public long getTotalUserCount() {
        return userRepository.count();
    }

    /**
     * 获取最近登录的用户列表
     */
    public List<UserActivityDTO> getRecentlyActiveUsers(int limit) {
        Pageable pageable = PageRequest.of(0, limit, Sort.by("lastLoginAt").descending());
        Page<User> userPage = userRepository.findAll(pageable);
        List<User> users = userPage.getContent();

        // 批量预加载文章数、评论数与获赞总数，避免逐个用户查询（N+1）
        Map<Long, Long> articleCounts = loadArticleCounts(users);
        Map<Long, Long> commentCounts = loadCommentCounts(users);
        Map<Long, Long> likeCounts = loadLikeCounts(users);

        return users.stream()
                .map(user -> UserActivityDTO.builder()
                        .userId(user.getId())
                        .username(user.getUsername())
                        .displayName(user.getDisplayName())
                        .articleCount(articleCounts.getOrDefault(user.getId(), 0L))
                        .commentCount(commentCounts.getOrDefault(user.getId(), 0L))
                        .likeReceived(likeCounts.getOrDefault(user.getId(), 0L))
                        .lastActiveAt(user.getLastLoginAt() != null ? user.getLastLoginAt() : user.getUpdatedAt())
                        .build())
                .collect(Collectors.toList());
    }

    // ==================== 辅助方法 ====================

    /**
     * 转换为用户详情 DTO（单用户场景：固定 2 次 count 查询）
     */
    private UserDetailDTO convertToDetailDTO(User user) {
        return buildDetailDTO(user,
                articleRepository.countByAuthor(user),
                commentRepository.countByCommenter(user));
    }

    /**
     * 转换为用户详情 DTO（列表场景：文章数/评论数由批量查询预加载）
     */
    private UserDetailDTO convertToDetailDTO(User user, Map<Long, Long> articleCounts, Map<Long, Long> commentCounts) {
        return buildDetailDTO(user,
                articleCounts.getOrDefault(user.getId(), 0L),
                commentCounts.getOrDefault(user.getId(), 0L));
    }

    /**
     * 构建用户详情 DTO
     */
    private UserDetailDTO buildDetailDTO(User user, long articleCount, long commentCount) {
        return UserDetailMapper.toDetail(user, articleCount, commentCount);
    }

    /**
     * 转换为用户资料 DTO（单用户场景：固定 4 次 count 查询）
     */
    private UserProfileDTO convertToProfileDTO(User user) {
        return UserProfileMapper.toProfile(user,
                articleRepository.countByAuthor(user),
                commentRepository.countByCommenter(user),
                userFollowRepository.countByFolloweeId(user.getId()),
                userFollowRepository.countByFollowerId(user.getId()));
    }

    /**
     * 转换为用户资料 DTO（列表场景：文章数/评论数/关注数由批量查询预加载）
     */
    private UserProfileDTO convertToProfileDTO(User user,
                                              Map<Long, Long> articleCounts,
                                              Map<Long, Long> commentCounts,
                                              Map<Long, Long> followerCounts,
                                              Map<Long, Long> followingCounts) {
        return UserProfileMapper.toProfile(user,
                articleCounts.getOrDefault(user.getId(), 0L),
                commentCounts.getOrDefault(user.getId(), 0L),
                followerCounts.getOrDefault(user.getId(), 0L),
                followingCounts.getOrDefault(user.getId(), 0L));
    }

    /**
     * 批量查询文章数：userId -> count（一条 SQL 替代逐个 countByAuthor）
     */
    private Map<Long, Long> loadArticleCounts(List<User> users) {
        List<Long> userIds = users.stream().map(User::getId).toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return articleRepository.countByAuthorIds(userIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    /**
     * 批量查询评论数：userId -> count（一条 SQL 替代逐个 countByCommenter）
     */
    private Map<Long, Long> loadCommentCounts(List<User> users) {
        List<Long> userIds = users.stream().map(User::getId).toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return commentRepository.countByCommenterIds(userIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    /**
     * 批量查询获赞总数：userId -> sum(likeCount)（一条 SQL 替代逐个加载全部文章实体）
     */
    private Map<Long, Long> loadLikeCounts(List<User> users) {
        List<Long> userIds = users.stream().map(User::getId).toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return articleRepository.sumLikeCountByAuthorIds(userIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    /**
     * 批量查询粉丝数：userId -> count
     */
    private Map<Long, Long> loadFollowerCounts(List<User> users) {
        List<Long> userIds = users.stream().map(User::getId).toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userFollowRepository.countFollowersByFolloweeIds(userIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    /**
     * 批量查询关注数：userId -> count
     */
    private Map<Long, Long> loadFollowingCounts(List<User> users) {
        List<Long> userIds = users.stream().map(User::getId).toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userFollowRepository.countFollowingByFollowerIds(userIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    /**
     * 检查用户是否存在
     */
    public boolean existsByUsername(String username) {
        return userRepository.existsByUsername(username);
    }

    /**
     * 检查邮箱是否已注册
     */
    public boolean existsByEmail(String email) {
        return userRepository.findByEmail(email).isPresent();
    }
}
