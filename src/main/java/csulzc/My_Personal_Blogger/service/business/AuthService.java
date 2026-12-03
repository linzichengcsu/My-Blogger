package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.user.*;
import csulzc.My_Personal_Blogger.api.dto.utils.DateTimeUtils;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.repository.ArticleRepository;
import csulzc.My_Personal_Blogger.repository.CommentRepository;
import csulzc.My_Personal_Blogger.repository.UserRepository;
import csulzc.My_Personal_Blogger.security.AuthorizationGuard;
import csulzc.My_Personal_Blogger.security.CurrentUser;
import csulzc.My_Personal_Blogger.security.JwtTokenProvider;
import csulzc.My_Personal_Blogger.security.PasswordValidator;
import csulzc.My_Personal_Blogger.service.infrastructure.JwtBlacklistService;
import csulzc.My_Personal_Blogger.service.infrastructure.LightweightMailService;
import csulzc.My_Personal_Blogger.service.infrastructure.LoginAttemptService;
import csulzc.My_Personal_Blogger.service.infrastructure.PasswordResetCodeService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Date;
import java.util.Optional;

/**
 * 认证与凭证服务：注册、登录、Token 刷新/登出、密码找回与修改。
 *
 * <p>从 {@link UserService} 拆出，使账号资料管理与认证流程各自独立；
 * {@link UserService} 保留同名方法作为兼容入口并委托到本服务。</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    /**
     * 恒定时间校验用的哑哈希：用户不存在时也对密码跑一次 BCrypt，
     * 消除「用户不存在直接快速返回」的时序差异，防时序侧信道用户枚举。
     */
    private static final String DUMMY_PASSWORD_HASH = new BCryptPasswordEncoder().encode("login-timing-dummy");

    private final UserRepository userRepository;
    private final ArticleRepository articleRepository;
    private final CommentRepository commentRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthorizationGuard authorizationGuard;
    private final PasswordValidator passwordValidator;
    private final JwtBlacklistService jwtBlacklistService;
    private final LoginAttemptService loginAttemptService;
    private final PasswordResetCodeService passwordResetCodeService;
    private final LightweightMailService lightweightMailService;

    // ==================== 用户注册与登录 ====================

    /**
     * 用户注册
     */
    @Transactional
    public UserDetailDTO register(UserRegisterRequest request, User.UserRole role) {
        passwordValidator.validate(request.getPassword());

        if (userRepository.existsByUsername(request.getUsername())) {
            throw new IllegalArgumentException("用户名已存在");
        }

        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            throw new IllegalArgumentException("邮箱已被注册");
        }

        User.UserRole registerRole = role != null ? role : User.UserRole.USER;
        if (registerRole == User.UserRole.SUPER_ADMIN) {
            throw new IllegalArgumentException("注册接口不允许创建超级管理员");
        }


        User user = User.builder()
                .username(request.getUsername())
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .displayName(StringUtils.hasText(request.getDisplayName())
                        ? request.getDisplayName()
                        : request.getUsername())
                .status(User.UserStatus.ACTIVE)
                .role(registerRole)
                .build();

        User savedUser = userRepository.save(user);
        return convertToDetailDTO(savedUser);
    }

    /**
     * 用户登录
     *
     * <p>登录保护：先检查账号 / IP 维度失败锁定（429），失败统一返回
     * 「用户名或密码错误」并对不存在的用户名执行哑 BCrypt 校验（防枚举与时序侧信道）。</p>
     *
     * @param clientIp 客户端 IP（由控制器解析），用于 IP 维度限流，可为 null
     */
    @Transactional
    public LoginResponseDTO loginWithToken(UserLoginRequest request, String clientIp) {
        loginAttemptService.checkLocked(request.getUsername(), clientIp);

        User user = findUserByLoginId(request.getUsername())
                .orElseGet(() -> {
                    // 用户不存在：同样计入失败，并执行哑哈希校验拉平响应时间
                    loginAttemptService.recordFailure(request.getUsername(), clientIp);
                    passwordEncoder.matches(request.getPassword(), DUMMY_PASSWORD_HASH);
                    throw new IllegalArgumentException("用户名或密码错误");
                });

        // 验证密码
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            loginAttemptService.recordFailure(request.getUsername(), clientIp);
            throw new IllegalArgumentException("用户名或密码错误");
        }

        // 检查用户状态
        if (user.getStatus() == User.UserStatus.INACTIVE) {
            throw new IllegalStateException("用户已被禁用");
        }
        if (user.getStatus() == User.UserStatus.LOCKED) {
            throw new IllegalStateException("用户已被锁定");
        }

        loginAttemptService.recordSuccess(request.getUsername());

        // 更新最后登录时间
        user.setLastLoginAt(DateTimeUtils.now());
        User updatedUser = userRepository.save(user);

        // 生成Token（包含角色信息）；勾选「7天免登录」时签发 168h 长效 token
        boolean rememberMe = Boolean.TRUE.equals(request.getRememberMe());
        long accessExpiration = rememberMe
                ? jwtTokenProvider.getJwtProperties().getRememberMeExpiration()
                : jwtTokenProvider.getJwtProperties().getExpiration();
        String role = updatedUser.getRole().name();
        String accessToken = jwtTokenProvider.generateAccessToken(user.getId(), user.getUsername(), User.UserRole.valueOf(role), accessExpiration, rememberMe);
        String refreshToken = jwtTokenProvider.generateRefreshToken(user.getId(), user.getUsername(), User.UserRole.valueOf(role), jwtTokenProvider.getJwtProperties().getRefreshExpiration());

        UserDetailDTO userDetailDTO = convertToDetailDTO(updatedUser);

        return LoginResponseDTO.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .expiresIn(accessExpiration)
                .user(userDetailDTO)
                .build();
    }

    public LoginResponseDTO refreshToken(String refreshToken) {
        if (!jwtTokenProvider.validateToken(refreshToken)) {
            throw new IllegalArgumentException("无效的刷新令牌");
        }

        Long userId = jwtTokenProvider.getUserIdFromToken(refreshToken);

        // 主动失效检查：登出黑名单 / 用户封禁，命中则拒绝续期
        if (jwtBlacklistService.isBlacklisted(jwtTokenProvider.getJtiFromToken(refreshToken))
                || jwtBlacklistService.isIssuedBeforeBan(userId, jwtTokenProvider.getIssuedAtFromToken(refreshToken))) {
            throw new IllegalArgumentException("刷新令牌已失效");
        }

        String username = jwtTokenProvider.getUsernameFromToken(refreshToken);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));

        // 生成新的Token（包含角色信息）
        String role = user.getRole().name();
        String newAccessToken = jwtTokenProvider.generateAccessToken(userId, username, User.UserRole.valueOf(role), jwtTokenProvider.getJwtProperties().getExpiration());
        String newRefreshToken = jwtTokenProvider.generateRefreshToken(userId, username, User.UserRole.valueOf(role), jwtTokenProvider.getJwtProperties().getRefreshExpiration());

        UserDetailDTO userDetailDTO = convertToDetailDTO(user);

        return LoginResponseDTO.builder()
                .accessToken(newAccessToken)
                .refreshToken(newRefreshToken)
                .tokenType("Bearer")
                .expiresIn(jwtTokenProvider.getJwtProperties().getExpiration())
                .user(userDetailDTO)
                .build();
    }

    /**
     * 用户登出：把 access/refresh token 的 jti 写入黑名单，TTL 为各自剩余有效期，立即失效。
     * 幂等：token 为空或已失效时静默跳过。
     */
    public void logout(String accessToken, String refreshToken) {
        blacklistIfValid(accessToken);
        blacklistIfValid(refreshToken);
    }

    private void blacklistIfValid(String token) {
        if (!StringUtils.hasText(token) || !jwtTokenProvider.validateToken(token)) {
            return;
        }
        // 「7天免登录」token：登出不拉黑，等自然过期（签发后 168h 自动失效）
        if (jwtTokenProvider.isRememberMeToken(token)) {
            return;
        }
        String jti = jwtTokenProvider.getJtiFromToken(token);
        Date expiration = jwtTokenProvider.getExpirationFromToken(token);
        jwtBlacklistService.blacklistToken(jti, expiration.getTime() - System.currentTimeMillis());
    }

    /**
     * 根据登录标识查找用户（用户名或邮箱），找不到返回 empty（由调用方决定错误处理）
     */
    private Optional<User> findUserByLoginId(String loginId) {
        Optional<User> user = userRepository.findByUsername(loginId);
        if (user.isEmpty()) {
            user = userRepository.findByEmail(loginId);
        }
        return user;
    }

    // ==================== 密码找回与修改 ====================

    /**
     * 忘记密码第一步：校验用户名与注册邮箱匹配后，向该邮箱发送验证码（10 分钟有效）。
     *
     * <p>防滥用：发送冷却 60 秒 / 账号，每小时最多 5 次（见 PasswordResetCodeService）。
     * 用户名与邮箱不匹配时统一返回同一错误信息，不泄露哪一项有误。</p>
     */
    public void sendPasswordResetCode(String username, String email) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("用户名或邮箱不正确"));

        if (!user.getEmail().equalsIgnoreCase(email)) {
            throw new IllegalArgumentException("用户名或邮箱不正确");
        }

        String code = passwordResetCodeService.issueCode(username);
        lightweightMailService.sendVerificationCode(user.getEmail(), code, 10);
    }

    /**
     * 忘记密码第二步：校验邮箱验证码后重置密码，并使该用户全部旧 token 失效
     * （防止密码已泄露的旧会话在重置后继续可用）。
     */
    @Transactional
    public void resetPasswordWithCode(String username, String code, String newPassword) {
        passwordValidator.validate(newPassword);

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("验证码错误或已过期"));

        if (!passwordResetCodeService.verifyAndConsume(username, code)) {
            throw new IllegalArgumentException("验证码错误或已过期");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setPasswordUpdatedAt(DateTimeUtils.now());
        userRepository.save(user);
        banUserTokens(user.getId());
    }

    /**
     * 修改密码
     */
    @Transactional
    public void changePassword(Long userId, String oldPassword, String newPassword, CurrentUser currentUser) {
        authorizationGuard.requireOwnerOrAdmin(currentUser, userId, "用户密码");

        passwordValidator.validate(newPassword);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));

        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("原密码错误");
        }

        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("新密码不能与原密码相同");
        }

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setPasswordUpdatedAt(DateTimeUtils.now());
        userRepository.save(user);
    }

    /**
     * 重置密码（管理员功能）
     */
    public void resetPassword(Long userId, String newPassword) {
        passwordValidator.validate(newPassword);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setPasswordUpdatedAt(DateTimeUtils.now());
        userRepository.save(user);
    }

    /**
     * 封禁用户的全部 token：写入封禁时间戳，TTL 取 refresh token 有效期
     *（其到期后该用户旧 token 已全部自然过期，标记可自动清除）
     */
    private void banUserTokens(Long userId) {
        jwtBlacklistService.banUser(userId, System.currentTimeMillis(),
                jwtTokenProvider.getJwtProperties().getRefreshExpiration());
    }

    /**
     * 转换为用户详情 DTO（单用户场景：固定 2 次 count 查询）
     */
    private UserDetailDTO convertToDetailDTO(User user) {
        return UserDetailMapper.toDetail(user,
                articleRepository.countByAuthor(user),
                commentRepository.countByCommenter(user));
    }
}
