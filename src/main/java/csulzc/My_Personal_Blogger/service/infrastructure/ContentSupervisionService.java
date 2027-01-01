package csulzc.My_Personal_Blogger.service.infrastructure;

import csulzc.My_Personal_Blogger.exception.ContentSupervisionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 内容审查服务：对用户昵称、个签、文章标题/内容/摘要、评论等文本做合规与风控检查。
 *
 * <p>采用「规则 + 多视图归一化」的轻量级审查算法，不依赖外部模型或第三方服务：</p>
 * <ol>
 *     <li><b>文本归一化</b>：NFKC 全角转半角、大小写折叠、繁简映射、移除零宽字符；</li>
 *     <li><b>规避识别</b>：生成「原文归一化」「去分隔符」「去分隔符 + 字符替换（leet）」三种视图，
 *         通过 Aho-Corasick 自动机做 O(n) 词表匹配，识别“加 微 信”“sh1t”等规避写法；</li>
 *     <li><b>敏感词检测</b>：按色情低俗、赌博、毒品、暴力恐怖、诈骗违法、辱骂攻击、广告引流、敏感话题分类；</li>
 *     <li><b>PII / 外链 / 脚本检测</b>：手机号、邮箱、身份证、银行卡、QQ/微信号、URL、危险 HTML；</li>
 *     <li><b>质量与灌水检测</b>：长度超限、连续重复字符、单一字符占比过高、特殊符号占比过高；</li>
 *     <li><b>分字段策略</b>：短文本（昵称/个签/标题/评论）从严，文章正文对 PII、外链、广告词降级处理；</li>
 *     <li><b>风险评分</b>：LOW=10、MEDIUM=30、HIGH=60，累计得分 ≥60 拒绝、≥30 转人工复核、否则通过。</li>
 * </ol>
 *
 * <p>使用示例：</p>
 * <pre>{@code
 * SupervisionResult r = contentSupervisionService.checkNickname(nickname);
 * if (r.isRejected()) {
 *     throw new IllegalArgumentException(r.getSummary());
 * }
 * }</pre>
 */
@Slf4j
@Service
public class ContentSupervisionService {

    // ==================== 评分与阈值 ====================

    private static final int REVIEW_SCORE = 30;
    private static final int REJECT_SCORE = 60;
    private static final int MAX_SCORE = 100;
    private static final int MAX_VIOLATIONS = 50;
    private static final int MAX_CONTENT_URLS = 5;

    // ==================== 检测正则 ====================

    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}");
    private static final Pattern ID_CARD = Pattern.compile(
            "(?<!\\d)[1-9]\\d{5}(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\d{3}[\\dx](?!\\d)");
    private static final Pattern BANK_CARD = Pattern.compile("(?<!\\d)\\d{16,19}(?!\\d)");
    private static final Pattern URL = Pattern.compile("(?:https?://|www\\.)[^\\s\\u4e00-\\u9fa5]+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern QQ_NUMBER = Pattern.compile("(?:qq|扣扣)\\s*[:：]?\\s*\\d{5,12}",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WECHAT_ID = Pattern.compile(
            "(?:微信|wechat|vx|v信|威信)\\s*(?:号|id)?\\s*[:：]\\s*[a-z][a-z0-9_-]{5,19}",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INVISIBLE = Pattern.compile("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]");
    private static final Pattern CONTROL = Pattern.compile("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]");
    private static final Pattern DANGEROUS_HTML = Pattern.compile(
            "<\\s*script\\b|javascript\\s*:|on(?:error|load)\\s*=", Pattern.CASE_INSENSITIVE);
    private static final Pattern REPEATED_CHAR = Pattern.compile("([\\p{L}\\p{N}])\\1{7,}");

    // ==================== 繁简映射（覆盖词表常见繁体写法） ====================

    private static final Map<Character, Character> TRADITIONAL_TO_SIMPLIFIED = Map.ofEntries(
            Map.entry('賭', '赌'), Map.entry('場', '场'), Map.entry('樂', '乐'),
            Map.entry('黃', '黄'), Map.entry('槍', '枪'), Map.entry('彈', '弹'),
            Map.entry('藥', '药'), Map.entry('詐', '诈'), Map.entry('騙', '骗'),
            Map.entry('證', '证'), Map.entry('發', '发'), Map.entry('傳', '传'),
            Map.entry('銷', '销'), Map.entry('貸', '贷'), Map.entry('殺', '杀'),
            Map.entry('傷', '伤'), Map.entry('殘', '残'), Map.entry('約', '约'),
            Map.entry('賣', '卖'), Map.entry('搖', '摇'), Map.entry('鴉', '鸦'),
            Map.entry('襲', '袭'), Map.entry('擊', '击'), Map.entry('錢', '钱'),
            Map.entry('單', '单'), Map.entry('體', '体'), Map.entry('視', '视'),
            Map.entry('頻', '频'), Map.entry('網', '网'), Map.entry('頁', '页')
    );

    // ==================== 内置词表 ====================

    private static final List<Term> DEFAULT_TERMS = List.of(
            // 色情低俗
            term("色情", "色情低俗", Severity.HIGH),
            term("裸聊", "色情低俗", Severity.HIGH),
            term("裸体", "色情低俗", Severity.HIGH),
            term("约炮", "色情低俗", Severity.HIGH),
            term("援交", "色情低俗", Severity.HIGH),
            term("嫖娼", "色情低俗", Severity.HIGH),
            term("卖淫", "色情低俗", Severity.HIGH),
            term("成人视频", "色情低俗", Severity.HIGH),
            term("黄色网站", "色情低俗", Severity.HIGH),
            term("情色", "色情低俗", Severity.HIGH),
            term("porn", "色情低俗", Severity.HIGH),
            term("pornography", "色情低俗", Severity.HIGH),
            term("hentai", "色情低俗", Severity.HIGH),
            term("nsfw", "色情低俗", Severity.HIGH),
            term("escort", "色情低俗", Severity.HIGH),

            // 赌博
            term("赌博", "赌博", Severity.HIGH),
            term("博彩", "赌博", Severity.HIGH),
            term("赌场", "赌博", Severity.HIGH),
            term("六合彩", "赌博", Severity.HIGH),
            term("时时彩", "赌博", Severity.HIGH),
            term("百家乐", "赌博", Severity.HIGH),
            term("casino", "赌博", Severity.HIGH),
            term("gambling", "赌博", Severity.HIGH),
            term("gamble", "赌博", Severity.HIGH),
            term("betting", "赌博", Severity.HIGH),

            // 毒品
            term("毒品", "毒品", Severity.HIGH),
            term("冰毒", "毒品", Severity.HIGH),
            term("海洛因", "毒品", Severity.HIGH),
            term("大麻", "毒品", Severity.HIGH),
            term("摇头丸", "毒品", Severity.HIGH),
            term("可卡因", "毒品", Severity.HIGH),
            term("鸦片", "毒品", Severity.HIGH),
            term("吸毒", "毒品", Severity.HIGH),
            term("贩毒", "毒品", Severity.HIGH),
            term("cocaine", "毒品", Severity.HIGH),
            term("heroin", "毒品", Severity.HIGH),
            term("methamphetamine", "毒品", Severity.HIGH),
            term("marijuana", "毒品", Severity.HIGH),

            // 暴力恐怖
            term("恐怖袭击", "暴力恐怖", Severity.HIGH),
            term("炸弹", "暴力恐怖", Severity.HIGH),
            term("炸药", "暴力恐怖", Severity.HIGH),
            term("枪支", "暴力恐怖", Severity.HIGH),
            term("弹药", "暴力恐怖", Severity.HIGH),
            term("杀人", "暴力恐怖", Severity.HIGH),
            term("砍人", "暴力恐怖", Severity.HIGH),
            term("恐怖主义", "暴力恐怖", Severity.HIGH),
            term("terrorist", "暴力恐怖", Severity.HIGH),
            term("terrorism", "暴力恐怖", Severity.HIGH),
            term("bomb", "暴力恐怖", Severity.HIGH),
            term("massacre", "暴力恐怖", Severity.HIGH),

            // 诈骗违法
            term("诈骗", "诈骗违法", Severity.HIGH),
            term("刷单", "诈骗违法", Severity.HIGH),
            term("代开发票", "诈骗违法", Severity.HIGH),
            term("办证", "诈骗违法", Severity.HIGH),
            term("洗钱", "诈骗违法", Severity.HIGH),
            term("传销", "诈骗违法", Severity.HIGH),
            term("高利贷", "诈骗违法", Severity.HIGH),
            term("套路贷", "诈骗违法", Severity.HIGH),
            term("非法集资", "诈骗违法", Severity.HIGH),
            term("fraud", "诈骗违法", Severity.HIGH),
            term("scam", "诈骗违法", Severity.HIGH),
            term("phishing", "诈骗违法", Severity.HIGH),

            // 辱骂攻击
            term("傻逼", "辱骂攻击", Severity.MEDIUM),
            term("操你妈", "辱骂攻击", Severity.MEDIUM),
            term("妈的", "辱骂攻击", Severity.MEDIUM),
            term("去死", "辱骂攻击", Severity.MEDIUM),
            term("滚蛋", "辱骂攻击", Severity.MEDIUM),
            term("脑残", "辱骂攻击", Severity.MEDIUM),
            term("fuck", "辱骂攻击", Severity.MEDIUM),
            term("shit", "辱骂攻击", Severity.MEDIUM),
            term("bitch", "辱骂攻击", Severity.MEDIUM),
            term("asshole", "辱骂攻击", Severity.MEDIUM),
            term("idiot", "辱骂攻击", Severity.MEDIUM),
            term("moron", "辱骂攻击", Severity.MEDIUM),

            // 广告引流
            term("加微信", "广告引流", Severity.MEDIUM),
            term("加qq", "广告引流", Severity.MEDIUM),
            term("加vx", "广告引流", Severity.MEDIUM),
            term("加v信", "广告引流", Severity.MEDIUM),
            term("免费领取", "广告引流", Severity.MEDIUM),
            term("点击领取", "广告引流", Severity.MEDIUM),
            term("兼职日结", "广告引流", Severity.MEDIUM),
            term("月入过万", "广告引流", Severity.MEDIUM),
            term("引流", "广告引流", Severity.MEDIUM),
            term("代购", "广告引流", Severity.MEDIUM),
            term("telegram", "广告引流", Severity.MEDIUM),
            term("whatsapp", "广告引流", Severity.MEDIUM),

            // 敏感话题
            term("血腥", "敏感话题", Severity.MEDIUM),
            term("自杀", "敏感话题", Severity.MEDIUM),
            term("自残", "敏感话题", Severity.MEDIUM)
    );

    private static final Pattern TERM_MASK_PATTERN = Pattern.compile(
            DEFAULT_TERMS.stream()
                    .sorted(Comparator.comparingInt((Term t) -> t.word().length()).reversed())
                    .map(t -> Pattern.quote(t.word()))
                    .collect(Collectors.joining("|")),
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final AcAutomaton AUTOMATON = new AcAutomaton(DEFAULT_TERMS);

    // ==================== 对外 API ====================

    /** 审查用户昵称 */
    public SupervisionResult checkNickname(String nickname) {
        return check(nickname, FieldType.NICKNAME);
    }

    /** 审查用户个签 / 个人简介 */
    public SupervisionResult checkSignature(String signature) {
        return check(signature, FieldType.SIGNATURE);
    }

    /** 审查文章标题 */
    public SupervisionResult checkArticleTitle(String title) {
        return check(title, FieldType.ARTICLE_TITLE);
    }

    /** 审查文章正文 */
    public SupervisionResult checkArticleContent(String content) {
        return check(content, FieldType.ARTICLE_CONTENT);
    }

    /** 审查文章摘要 */
    public SupervisionResult checkArticleSummary(String summary) {
        return check(summary, FieldType.ARTICLE_SUMMARY);
    }

    /** 审查评论内容 */
    public SupervisionResult checkComment(String comment) {
        return check(comment, FieldType.COMMENT);
    }

    /**
     * 联合审查一篇文章：标题 + 正文 + 摘要，合并违规项与风险分。
     * <p>摘要为空时跳过摘要检查；结果中每条 {@link Violation} 保留所属字段。</p>
     */
    public SupervisionResult checkArticle(String title, String content, String summary) {
        List<Violation> all = new ArrayList<>();
        int score = 0;

        score += appendViolations(all, check(title, FieldType.ARTICLE_TITLE));
        score += appendViolations(all, check(content, FieldType.ARTICLE_CONTENT));
        if (summary != null && !summary.isBlank()) {
            score += appendViolations(all, check(summary, FieldType.ARTICLE_SUMMARY));
        }

        score = Math.min(MAX_SCORE, score);
        Action action = resolveAction(score);
        return new SupervisionResult(FieldType.ARTICLE_CONTENT, action, score, all);
    }

    /**
     * 按指定字段策略审查文本。
     *
     * @param text      待审查文本，null 或空白视为通过
     * @param fieldType 字段类型，决定长度上限、PII/外链/广告等降级策略
     */
    public SupervisionResult check(String text, FieldType fieldType) {
        Objects.requireNonNull(fieldType, "fieldType 不能为空");

        if (text == null || text.isBlank()) {
            return new SupervisionResult(fieldType, Action.PASS, 0, List.of());
        }

        List<Violation> violations = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        // 1. 长度上限
        int codePointLength = text.codePointCount(0, text.length());
        if (codePointLength > fieldType.getMaxLength()) {
            addViolation(violations, seen, fieldType, ViolationType.LENGTH, Severity.HIGH,
                    "长度超限", codePointLength + "字符", 0,
                    "长度超过上限 " + fieldType.getMaxLength() + " 字符");
        }

        // 2. 不可见字符 / 控制字符 / 危险 HTML
        checkInvisibleAndControl(text, fieldType, violations, seen);
        checkDangerousHtml(text, fieldType, violations, seen);

        // 3. 敏感词多视图匹配（原文归一化 / 去分隔符 / leet 替换）
        String normalized = normalize(text);
        Set<String> normalizedWords = new HashSet<>();
        boolean[] evasion = {false};

        scanVariant(normalized, fieldType, violations, seen, true, normalizedWords, evasion);

        String compact = compact(normalized);
        if (!compact.equals(normalized)) {
            scanVariant(compact, fieldType, violations, seen, false, normalizedWords, evasion);
        }

        String leetCompact = compact(leet(normalized));
        if (!leetCompact.equals(normalized) && !leetCompact.equals(compact)) {
            scanVariant(leetCompact, fieldType, violations, seen, false, normalizedWords, evasion);
        }

        if (evasion[0]) {
            addViolation(violations, seen, fieldType, ViolationType.OBFUSCATION, Severity.MEDIUM,
                    "规避审查", "分隔符/字符替换", 0, "疑似通过分隔符或字符替换规避审查");
        }

        // 4. 个人信息、联系方式、外链
        checkPiiAndContact(normalized, fieldType, violations, seen);
        checkUrls(normalized, fieldType, violations, seen);

        // 5. 灌水与格式质量
        checkRepetition(normalized, fieldType, violations, seen);
        checkSymbolRatio(normalized, fieldType, violations, seen);

        int score = 0;
        for (Violation violation : violations) {
            score += violation.severity().getWeight();
        }
        score = Math.min(MAX_SCORE, score);
        Action action = resolveAction(score);

        if (action != Action.PASS) {
            log.debug("内容审查未通过: field={}, action={}, score={}, violations={}",
                    fieldType, action, score, violations.size());
        }

        return new SupervisionResult(fieldType, action, score, violations);
    }

    /** 是否允许通过（仅 PASS 返回 true，REVIEW/REJECT 均返回 false） */
    public boolean isAllowed(String text, FieldType fieldType) {
        return check(text, fieldType).isPassed();
    }

    /**
     * 审查不通过（REVIEW / REJECT）时抛出 {@link ContentSupervisionException}，
     * 由 GlobalExceptionHandler 统一映射为 HTTP 422。
     */
    public void assertAllowed(String text, FieldType fieldType) {
        assertAllowed(check(text, fieldType));
    }

    /**
     * 对已生成的审查结果做断言：非 PASS 时抛出 {@link ContentSupervisionException}。
     */
    public void assertAllowed(SupervisionResult result) {
        if (!result.isPassed()) {
            throw new ContentSupervisionException(result);
        }
    }

    /**
     * 联合审查文章标题、正文、摘要，任一字段未通过即抛出 {@link ContentSupervisionException}。
     */
    public void assertArticleAllowed(String title, String content, String summary) {
        assertAllowed(checkArticle(title, content, summary));
    }

    /**
     * 对文本中的敏感词、手机号、邮箱、身份证、银行卡、联系方式、外链、危险 HTML 做掩码。
     * <p>基于原文做字面匹配，仅作为展示层脱敏的兜底，不改变审查结果。</p>
     */
    public String mask(String text, FieldType fieldType) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = text;
        masked = PHONE.matcher(masked).replaceAll("***");
        masked = EMAIL.matcher(masked).replaceAll("***");
        masked = ID_CARD.matcher(masked).replaceAll("***");
        masked = BANK_CARD.matcher(masked).replaceAll("***");
        masked = QQ_NUMBER.matcher(masked).replaceAll("***");
        masked = WECHAT_ID.matcher(masked).replaceAll("***");
        masked = DANGEROUS_HTML.matcher(masked).replaceAll("***");
        if (fieldType != FieldType.ARTICLE_CONTENT) {
            masked = URL.matcher(masked).replaceAll("***");
        }
        masked = TERM_MASK_PATTERN.matcher(masked)
                .replaceAll(match -> "*".repeat(match.group().length()));
        return masked;
    }

    // ==================== 分项检测 ====================

    private void checkInvisibleAndControl(String text, FieldType fieldType,
                                          List<Violation> violations, Set<String> seen) {
        Matcher invisible = INVISIBLE.matcher(text);
        if (invisible.find()) {
            String code = String.format("U+%04X", (int) text.charAt(invisible.start()));
            addViolation(violations, seen, fieldType, ViolationType.OBFUSCATION, Severity.MEDIUM,
                    "不可见字符", code, invisible.start(), "包含零宽或不可见字符");
        }

        Matcher control = CONTROL.matcher(text);
        if (control.find()) {
            String code = String.format("U+%04X", (int) text.charAt(control.start()));
            addViolation(violations, seen, fieldType, ViolationType.OBFUSCATION, Severity.MEDIUM,
                    "控制字符", code, control.start(), "包含非法控制字符");
        }
    }

    private void checkDangerousHtml(String text, FieldType fieldType,
                                    List<Violation> violations, Set<String> seen) {
        Matcher matcher = DANGEROUS_HTML.matcher(text);
        if (matcher.find()) {
            addViolation(violations, seen, fieldType, ViolationType.SECURITY, Severity.HIGH,
                    "危险内容", truncate(matcher.group(), 40), matcher.start(),
                    "疑似包含脚本或危险 HTML 属性");
        }
    }

    private void checkPiiAndContact(String normalized, FieldType fieldType,
                                    List<Violation> violations, Set<String> seen) {
        matchPattern(PHONE, normalized, m ->
                addViolation(violations, seen, fieldType, ViolationType.PII, Severity.MEDIUM,
                        "手机号", m.group(), m.start(), "疑似包含手机号"));

        matchPattern(EMAIL, normalized, m ->
                addViolation(violations, seen, fieldType, ViolationType.PII, Severity.MEDIUM,
                        "邮箱", m.group(), m.start(), "疑似包含邮箱地址"));

        matchPattern(ID_CARD, normalized, m ->
                addViolation(violations, seen, fieldType, ViolationType.PII, Severity.MEDIUM,
                        "身份证号", m.group(), m.start(), "疑似包含身份证号"));

        matchPattern(BANK_CARD, normalized, m -> {
            if (ID_CARD.matcher(m.group()).matches()) {
                return;
            }
            addViolation(violations, seen, fieldType, ViolationType.PII, Severity.MEDIUM,
                    "银行卡号", m.group(), m.start(), "疑似包含银行卡号");
        });

        matchPattern(QQ_NUMBER, normalized, m ->
                addViolation(violations, seen, fieldType, ViolationType.PII, Severity.MEDIUM,
                        "联系方式", m.group(), m.start(), "疑似包含 QQ 号"));

        matchPattern(WECHAT_ID, normalized, m ->
                addViolation(violations, seen, fieldType, ViolationType.PII, Severity.MEDIUM,
                        "联系方式", m.group(), m.start(), "疑似包含微信号"));
    }

    private void checkUrls(String normalized, FieldType fieldType,
                           List<Violation> violations, Set<String> seen) {
        Matcher matcher = URL.matcher(normalized);
        int count = 0;
        String firstUrl = null;
        int firstPosition = 0;
        while (matcher.find()) {
            if (count == 0) {
                firstUrl = truncate(matcher.group(), 60);
                firstPosition = matcher.start();
            }
            count++;
        }
        if (count == 0) {
            return;
        }

        if (fieldType == FieldType.ARTICLE_CONTENT) {
            if (count > MAX_CONTENT_URLS) {
                addViolation(violations, seen, fieldType, ViolationType.SPAM, Severity.MEDIUM,
                        "广告引流", count + "个链接", firstPosition,
                        "文章包含过多外部链接（" + count + "个）");
            }
            return;
        }

        addViolation(violations, seen, fieldType, ViolationType.URL, Severity.MEDIUM,
                "外链", firstUrl, firstPosition, "包含外部链接");
    }

    private void checkRepetition(String normalized, FieldType fieldType,
                                 List<Violation> violations, Set<String> seen) {
        Matcher matcher = REPEATED_CHAR.matcher(normalized);
        if (matcher.find()) {
            addViolation(violations, seen, fieldType, ViolationType.REPETITION, Severity.MEDIUM,
                    "重复内容", truncate(matcher.group(), 12), matcher.start(), "存在连续重复字符");
        }

        Map<Character, Integer> frequency = new HashMap<>();
        int total = 0;
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                frequency.merge(c, 1, Integer::sum);
                total++;
            }
        }
        if (total >= 12 && !frequency.isEmpty()) {
            int max = Collections.max(frequency.values());
            if ((double) max / total >= 0.6) {
                char dominant = frequency.entrySet().stream()
                        .max(Map.Entry.comparingByValue())
                        .map(Map.Entry::getKey)
                        .orElse(' ');
                addViolation(violations, seen, fieldType, ViolationType.REPETITION, Severity.MEDIUM,
                        "重复内容", String.valueOf(dominant), 0, "单一字符占比过高，疑似灌水");
            }
        }
    }

    private void checkSymbolRatio(String normalized, FieldType fieldType,
                                  List<Violation> violations, Set<String> seen) {
        if (fieldType == FieldType.ARTICLE_CONTENT) {
            return;
        }
        int visible = 0;
        int nonWord = 0;
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (Character.isWhitespace(c)) {
                continue;
            }
            visible++;
            if (!Character.isLetterOrDigit(c)) {
                nonWord++;
            }
        }
        if (visible >= 8 && (double) nonWord / visible > 0.5) {
            addViolation(violations, seen, fieldType, ViolationType.SPAM, Severity.MEDIUM,
                    "垃圾内容", nonWord + "/" + visible, 0, "特殊符号占比过高");
        }
    }

    // ==================== 敏感词匹配 ====================

    private void scanVariant(String variant, FieldType fieldType, List<Violation> violations,
                             Set<String> seen, boolean baseline, Set<String> normalizedWords,
                             boolean[] evasion) {
        AUTOMATON.scan(variant, (term, start) -> {
            int end = start + term.word().length();
            if (isAsciiWord(term.word()) && !hasAsciiBoundary(variant, start, end)) {
                return;
            }

            if (baseline) {
                normalizedWords.add(term.word());
            } else if (!normalizedWords.contains(term.word())) {
                evasion[0] = true;
            }

            addViolation(violations, seen, fieldType, ViolationType.ILLEGAL_WORD, term.severity(),
                    term.category(), term.word(), start,
                    "命中" + term.category() + "词：" + term.word());
        });
    }

    // ==================== 文本归一化 ====================

    private static String normalize(String text) {
        String nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        StringBuilder builder = new StringBuilder(nfkc.length());
        for (int i = 0; i < nfkc.length(); i++) {
            char c = nfkc.charAt(i);
            if (isInvisible(c)) {
                continue;
            }
            Character simplified = TRADITIONAL_TO_SIMPLIFIED.get(c);
            builder.append(simplified != null ? simplified : c);
        }
        return builder.toString();
    }

    /** 去除空白、标点、符号，仅保留字母、数字、CJK 字符 */
    private static String compact(String text) {
        StringBuilder builder = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                builder.append(c);
            }
        }
        return builder.toString();
    }

    /** 将常见 leet 字符替换为字母，用于识别 sh1t、b0mb 等写法 */
    private static String leet(String text) {
        StringBuilder builder = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            builder.append(leetChar(text.charAt(i)));
        }
        return builder.toString();
    }

    private static char leetChar(char c) {
        return switch (c) {
            case '0' -> 'o';
            case '1' -> 'i';
            case '3' -> 'e';
            case '4' -> 'a';
            case '5' -> 's';
            case '7' -> 't';
            case '8' -> 'b';
            case '@' -> 'a';
            case '$' -> 's';
            case '!' -> 'i';
            case '|' -> 'l';
            default -> c;
        };
    }

    private static boolean isInvisible(char c) {
        return (c >= '\u200B' && c <= '\u200F')
                || (c >= '\u202A' && c <= '\u202E')
                || (c >= '\u2060' && c <= '\u206F')
                || c == '\uFEFF';
    }

    // ==================== 违规项与评分 ====================

    private void addViolation(List<Violation> violations, Set<String> seen, FieldType fieldType,
                              ViolationType type, Severity baseSeverity, String category,
                              String matched, int position, String message) {
        Severity severity = adjustSeverity(baseSeverity, type, category, fieldType);
        if (severity == null) {
            return;
        }

        String key = type + "|" + category + "|" + matched;
        if (!seen.add(key) || violations.size() >= MAX_VIOLATIONS) {
            return;
        }

        violations.add(new Violation(fieldType, type, severity, category, matched, position, message));
    }

    /**
     * 分字段调整风险等级：
     * <ul>
     *     <li>文章正文：PII/重复/广告词降为 LOW，外链直接放行，辱骂/敏感话题降为 MEDIUM；</li>
     *     <li>用户昵称：PII、外链、不可见字符、危险 HTML 直接 HIGH；</li>
     *     <li>个签/标题/摘要/评论：PII、外链、不可见字符等统一 MEDIUM，由累计分数决定是否转人工。</li>
     * </ul>
     */
    private static Severity adjustSeverity(Severity base, ViolationType type,
                                           String category, FieldType fieldType) {
        if (type == ViolationType.LENGTH) {
            return base;
        }
        return switch (fieldType) {
            case ARTICLE_CONTENT -> switch (type) {
                case PII, SPAM, REPETITION -> Severity.LOW;
                case URL -> null;
                case OBFUSCATION, SECURITY -> Severity.MEDIUM;
                case ILLEGAL_WORD -> {
                    if ("辱骂攻击".equals(category)) {
                        yield Severity.MEDIUM;
                    }
                    if ("广告引流".equals(category) || "敏感话题".equals(category)) {
                        yield Severity.LOW;
                    }
                    yield base;
                }
                default -> base;
            };
            case NICKNAME -> switch (type) {
                case PII, URL, OBFUSCATION, SECURITY -> Severity.HIGH;
                case SPAM, REPETITION -> Severity.MEDIUM;
                default -> base;
            };
            case SIGNATURE, ARTICLE_TITLE, ARTICLE_SUMMARY, COMMENT -> switch (type) {
                case PII, URL, OBFUSCATION, SECURITY, SPAM, REPETITION -> Severity.MEDIUM;
                default -> base;
            };
        };
    }

    private static Action resolveAction(int score) {
        if (score >= REJECT_SCORE) {
            return Action.REJECT;
        }
        if (score >= REVIEW_SCORE) {
            return Action.REVIEW;
        }
        return Action.PASS;
    }

    private static int appendViolations(List<Violation> target, SupervisionResult result) {
        for (Violation violation : result.getViolations()) {
            if (target.size() >= MAX_VIOLATIONS) {
                break;
            }
            target.add(violation);
        }
        return result.getRiskScore();
    }

    private static void matchPattern(Pattern pattern, String text, Consumer<Matcher> consumer) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            consumer.accept(matcher);
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength) + "...";
    }

    private static boolean isAsciiWord(String word) {
        for (int i = 0; i < word.length(); i++) {
            if (word.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasAsciiBoundary(String text, int start, int endExclusive) {
        if (start > 0 && isAsciiAlnum(text.charAt(start - 1))) {
            return false;
        }
        return endExclusive >= text.length() || !isAsciiAlnum(text.charAt(endExclusive));
    }

    private static boolean isAsciiAlnum(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
    }

    private static Term term(String word, String category, Severity severity) {
        return new Term(word, category, severity);
    }

    // ==================== 内部数据结构 ====================

    /** 审查字段类型及其长度上限 */
    public enum FieldType {
        NICKNAME("用户昵称", 50),
        SIGNATURE("用户个签", 200),
        ARTICLE_TITLE("文章标题", 100),
        ARTICLE_CONTENT("文章内容", 100_000),
        ARTICLE_SUMMARY("文章摘要", 200),
        COMMENT("评论内容", 1000);

        private final String label;
        private final int maxLength;

        FieldType(String label, int maxLength) {
            this.label = label;
            this.maxLength = maxLength;
        }

        public String getLabel() {
            return label;
        }

        public int getMaxLength() {
            return maxLength;
        }
    }

    /** 违规类型 */
    public enum ViolationType {
        /** 命中敏感词/违禁词 */
        ILLEGAL_WORD,
        /** 手机号、邮箱、身份证、银行卡、QQ/微信等个人信息 */
        PII,
        /** 外部链接 */
        URL,
        /** 零宽字符、控制字符、分隔符/字符替换等规避手段 */
        OBFUSCATION,
        /** 长度超限 */
        LENGTH,
        /** 连续重复字符、单一字符占比过高 */
        REPETITION,
        /** 特殊符号过多、外链过多等垃圾内容 */
        SPAM,
        /** 脚本、危险 HTML 属性 */
        SECURITY
    }

    /** 风险等级及对应分值 */
    public enum Severity {
        LOW(10),
        MEDIUM(30),
        HIGH(60);

        private final int weight;

        Severity(int weight) {
            this.weight = weight;
        }

        public int getWeight() {
            return weight;
        }
    }

    /** 处置动作 */
    public enum Action {
        PASS,
        REVIEW,
        REJECT
    }

    /** 单条违规记录 */
    public record Violation(
            FieldType fieldType,
            ViolationType type,
            Severity severity,
            String category,
            String matched,
            int position,
            String message
    ) {
    }

    /** 审查结果 */
    public static final class SupervisionResult {

        private final FieldType fieldType;
        private final Action action;
        private final int riskScore;
        private final List<Violation> violations;

        private SupervisionResult(FieldType fieldType, Action action, int riskScore,
                                  List<Violation> violations) {
            this.fieldType = fieldType;
            this.action = action;
            this.riskScore = riskScore;
            this.violations = List.copyOf(violations);
        }

        public FieldType getFieldType() {
            return fieldType;
        }

        public Action getAction() {
            return action;
        }

        public int getRiskScore() {
            return riskScore;
        }

        public List<Violation> getViolations() {
            return violations;
        }

        public boolean isPassed() {
            return action == Action.PASS;
        }

        public boolean needsReview() {
            return action == Action.REVIEW;
        }

        public boolean isRejected() {
            return action == Action.REJECT;
        }

        public String getSummary() {
            if (violations.isEmpty()) {
                return "内容审查通过";
            }
            String detail = violations.stream()
                    .limit(3)
                    .map(Violation::message)
                    .distinct()
                    .collect(Collectors.joining("；"));
            String status = switch (action) {
                case PASS -> "通过";
                case REVIEW -> "待人工复核";
                case REJECT -> "拒绝";
            };
            return "内容审查" + status + "：" + detail;
        }
    }

    /** 词表项 */
    private record Term(String word, String category, Severity severity) {
    }

    // ==================== Aho-Corasick 自动机 ====================

    private static final class AcNode {
        final Map<Character, AcNode> next = new HashMap<>();
        AcNode fail = this;
        Term terminal;
    }

    private static final class AcAutomaton {

        private final AcNode root = new AcNode();

        AcAutomaton(List<Term> terms) {
            for (Term term : terms) {
                AcNode node = root;
                String word = term.word();
                for (int i = 0; i < word.length(); i++) {
                    char c = word.charAt(i);
                    node = node.next.computeIfAbsent(c, k -> new AcNode());
                }
                node.terminal = term;
            }
            buildFailureLinks();
        }

        private void buildFailureLinks() {
            root.fail = root;
            Deque<AcNode> queue = new ArrayDeque<>();
            for (AcNode child : root.next.values()) {
                child.fail = root;
                queue.add(child);
            }
            while (!queue.isEmpty()) {
                AcNode current = queue.poll();
                for (Map.Entry<Character, AcNode> entry : current.next.entrySet()) {
                    char c = entry.getKey();
                    AcNode child = entry.getValue();
                    AcNode fail = current.fail;
                    while (fail != root && !fail.next.containsKey(c)) {
                        fail = fail.fail;
                    }
                    child.fail = fail.next.containsKey(c) ? fail.next.get(c) : root;
                    queue.add(child);
                }
            }
        }

        void scan(String text, BiConsumer<Term, Integer> consumer) {
            AcNode node = root;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                while (node != root && !node.next.containsKey(c)) {
                    node = node.fail;
                }
                AcNode next = node.next.get(c);
                node = next != null ? next : root;

                AcNode output = node;
                while (output != root) {
                    if (output.terminal != null) {
                        int start = i - output.terminal.word().length() + 1;
                        if (start >= 0) {
                            consumer.accept(output.terminal, start);
                        }
                    }
                    output = output.fail;
                }
            }
        }
    }
}
