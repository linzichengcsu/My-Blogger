package csulzc.My_Personal_Blogger.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import csulzc.My_Personal_Blogger.config.JwtProperties;
import csulzc.My_Personal_Blogger.domain.entity.User;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.Date;
import java.util.UUID;

@Getter
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private final JwtProperties jwtProperties;

    /**
     * 生成访问令牌
     */
    public String generateAccessToken(Long userId, String username, User.UserRole role, long expiration) {
        return generateAccessToken(userId, username, role, expiration, false);
    }

    /**
     * 生成访问令牌
     *
     * @param rememberMe 「7天免登录」：true 时写入 rememberMe claim，
     *                   登出时不会被拉黑，等 token 自然过期（168h）
     */
    public String generateAccessToken(Long userId, String username, User.UserRole role, long expiration, boolean rememberMe) {
        return generateToken(userId, username, role.name(), expiration, rememberMe);
    }

    /**
     * 生成刷新令牌
     */
    public String generateRefreshToken(Long userId, String username, User.UserRole role, long expiration) {
        return generateToken(userId, username, role.name(), expiration);
    }

    /**
     * 生成令牌（携带角色）
     */
    public String generateToken(Long userId, String username, String role, long expiration) {
        return generateToken(userId, username, role, expiration, false);
    }

    /**
     * 生成令牌（携带角色 + 可选免登录标记）
     */
    public String generateToken(Long userId, String username, String role, long expiration, boolean rememberMe)
    {
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + expiration);

        JWTClaimsSet.Builder claimsBuilder = new JWTClaimsSet.Builder()
                .claim("userId", userId)
                .claim("username", username)
                .claim("role", role)
                .claim("type", "access")
                .jwtID(UUID.randomUUID().toString())
                .subject(username)
                .issueTime(now)
                .expirationTime(expiryDate)
                .notBeforeTime(now);
        if (rememberMe) {
            claimsBuilder.claim("rememberMe", true);
        }

        SignedJWT signedJWT = new SignedJWT(new JWSHeader(signingAlgorithm()), claimsBuilder.build());
        try {
            signedJWT.sign(new MACSigner(getSigningKeyBytes()));
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT签名失败", e);
        }
        return signedJWT.serialize();
    }

    /**
     * 从令牌中获取用户ID
     */
    public Long getUserIdFromToken(String token) {
        Object userId = parseToken(token).getClaim("userId");
        if (!(userId instanceof Number number)) {
            throw new InvalidTokenException("Token中缺少用户ID");
        }
        return number.longValue();
    }

    /**
     * 从令牌中获取用户名
     */
    public String getUsernameFromToken(String token) {
        return parseToken(token).getSubject();
    }

    /**
     * 从令牌中获取用户角色
     */
    public String getRoleFromToken(String token) {
        Object role = parseToken(token).getClaim("role");
        return role instanceof String s ? s : null;
    }

    /**
     * 从令牌中获取 jti（令牌唯一标识，用于黑名单）
     */
    public String getJtiFromToken(String token) {
        return parseToken(token).getJWTID();
    }

    /**
     * 从令牌中获取签发时间
     */
    public Date getIssuedAtFromToken(String token) {
        return parseToken(token).getIssueTime();
    }

    /**
     * 从令牌中获取过期时间
     */
    public Date getExpirationFromToken(String token) {
        return parseToken(token).getExpirationTime();
    }

    /**
     * 判断是否为「7天免登录」token（是则登出时不拉黑，等自然过期）
     */
    public boolean isRememberMeToken(String token) {
        return Boolean.TRUE.equals(parseToken(token).getClaim("rememberMe"));
    }

    /**
     * 验证令牌是否有效
     */
    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true;
        } catch (InvalidTokenException | IllegalArgumentException e) {
            log.error("JWT验证失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 解析并校验签名、有效期（仅接受 JWS，JWE 一律拒绝）
     */
    private JWTClaimsSet parseToken(String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidTokenException("Token为空");
        }
        try {
            SignedJWT signedJWT = SignedJWT.parse(token);
            if (!signingAlgorithm().equals(signedJWT.getHeader().getAlgorithm())) {
                throw new InvalidTokenException("Token签名算法不受支持");
            }
            if (!signedJWT.verify(new MACVerifier(getSigningKeyBytes()))) {
                throw new InvalidTokenException("Token签名无效");
            }

            JWTClaimsSet claims = signedJWT.getJWTClaimsSet();
            Date now = new Date();
            Date expiration = claims.getExpirationTime();
            if (expiration == null) {
                throw new InvalidTokenException("Token缺少过期时间");
            }
            if (now.after(expiration)) {
                throw new InvalidTokenException("Token已过期");
            }
            Date notBefore = claims.getNotBeforeTime();
            if (notBefore != null && now.before(notBefore)) {
                throw new InvalidTokenException("Token尚未生效");
            }
            return claims;
        } catch (ParseException | JOSEException e) {
            throw new InvalidTokenException("Token解析失败: " + e.getMessage());
        }
    }

    /**
     * 按密钥长度选择 HMAC 算法（与原 jjwt 行为一致）
     */
    private JWSAlgorithm signingAlgorithm() {
        int keyLength = getSigningKeyBytes().length;
        if (keyLength >= 64) {
            return JWSAlgorithm.HS512;
        }
        if (keyLength >= 48) {
            return JWSAlgorithm.HS384;
        }
        return JWSAlgorithm.HS256;
    }

    /**
     * 获取签名密钥字节
     */
    private byte[] getSigningKeyBytes() {
        return jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 从请求头中提取令牌
     */
    public String extractTokenFromHeader(String authHeader) {
        if (authHeader != null && authHeader.startsWith(jwtProperties.getTokenPrefix())) {
            return authHeader.substring(jwtProperties.getTokenPrefix().length());
        }
        return null;
    }

    private static class InvalidTokenException extends RuntimeException {
        InvalidTokenException(String message) {
            super(message);
        }
    }

}
