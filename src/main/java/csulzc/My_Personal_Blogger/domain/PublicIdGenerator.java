package csulzc.My_Personal_Blogger.domain;

import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * 对外公开标识生成器。
 *
 * <p>使用 {@link SecureRandom} 生成 128 位随机数并以 32 位十六进制串表示，
 * 用于地址栏/分享链接，替代自增主键，避免 ID 可枚举。碰撞概率可忽略，
 * 数据库侧另有唯一索引兜底。</p>
 */
public final class PublicIdGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int BYTE_LENGTH = 16;

    private PublicIdGenerator() {
    }

    public static String generate() {
        byte[] bytes = new byte[BYTE_LENGTH];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
