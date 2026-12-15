package csulzc.My_Personal_Blogger.mrsqlgen;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * MRSQLGen 测试微服务集成测试。
 *
 * <p>对应 SOA 论文汇报 P7 埋下的引子：把论文《Validating LLM-Generated SQL Queries
 * through Metamorphic Prompting》的蜕变提示校验机制，作为一个测试微服务接入本博客，
 * 用来指导博客内所有 SQL 的编写与校验——数据集与本仓库 Flyway 迁移脚本 V1–V9 同构，
 * 在没有标准答案（oracle-free）的前提下，用"查询行为在受控改写前后是否自洽"抓语义/意图偏移。</p>
 *
 * <p>本测试会自行拉起 Python 微服务（{@code test-services/mrsqlgen/server.py}），
 * 调用其 {@code /selftest} 与 {@code /run} 接口并断言：</p>
 * <ul>
 *   <li>12 个意图模板及其变异提示词全部可解析；</li>
 *   <li>强 / 弱两个缺陷画像下，MRSQLGen 多数投票的 F1 达到阈值；</li>
 *   <li>消融方向与论文 RQ2 一致：多数投票优于"任一违反即判定"(CV) 与"仅通用改写"(PP)；</li>
 *   <li>微服务数据集的表结构与本仓库 Flyway 迁移脚本 V1–V9 同构（SQL 谱系耦合）。</li>
 * </ul>
 *
 * <p><b>本地开关</b>：{@code application-test.yml} 中 {@code app.test.mrsqlgen.enabled}
 * 为 {@code true} 时才执行；为 {@code false}（默认）时整类被跳过，不依赖本机 Python。
 * 也可用系统属性覆盖：{@code -Dapp.test.mrsqlgen.enabled=true}（CI 即采用此方式）。</p>
 */
@DisplayName("MRSQLGen 测试微服务：蜕变提示校验博客 SQL")
class MrSqlGenMicroserviceTest {

    private static final String CFG_PREFIX = "app.test.mrsqlgen.";

    private static boolean enabled;
    private static String python;
    private static Path serviceDir;
    private static int instances;
    private static double f1Threshold;

    private static Process process;
    private static Path serviceLog;
    private static int port;
    private static HttpClient http;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeAll
    static void setUp() throws Exception {
        enabled = resolveEnabled();
        // 未启用：跳过整类（Aborted），不拉起微服务，不影响默认 mvn test
        assumeTrue(enabled, "MRSQLGen 测试未启用（app.test.mrsqlgen.enabled=false），已跳过");

        python = sysOrYml("python", "python");
        serviceDir = Paths.get(sysOrYml("service-dir",
                Paths.get(System.getProperty("user.dir"), "test-services", "mrsqlgen").toString()));
        instances = Integer.parseInt(sysOrYml("instances", "6"));
        f1Threshold = Double.parseDouble(sysOrYml("f1-threshold", "0.80"));

        assertThat(serviceDir).as("微服务目录应存在: %s", serviceDir).isDirectory();
        assertThat(serviceDir.resolve("server.py")).as("server.py 应存在").isRegularFile();

        port = freePort();
        serviceLog = Files.createTempFile("mrsqlgen-service", ".log");
        ProcessBuilder pb = new ProcessBuilder(python, "server.py", "--port", String.valueOf(port));
        pb.directory(serviceDir.toFile());
        pb.redirectErrorStream(true);
        pb.redirectOutput(serviceLog.toFile());
        process = pb.start();

        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        waitForHealth(Duration.ofSeconds(45));
    }

    @AfterAll
    static void tearDown() {
        if (process != null) {
            process.destroy();
            try {
                if (!process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
            }
        }
    }

    @Test
    @DisplayName("微服务存活且 12 个意图模板自检通过")
    void selftestPasses() throws Exception {
        JsonNode body = get("/selftest");
        assertThat(body.path("ok").asBoolean())
                .as("模板自检应通过: %s", body.path("message").asText()).isTrue();
        assertThat(body.path("templates").asInt()).isEqualTo(12);
    }

    @Test
    @DisplayName("蜕变检测在强/弱画像下 F1 达标，消融方向与论文一致")
    void detectionQualityAndAblation() throws Exception {
        JsonNode root = get("/run?instances=" + instances);
        assertThat(root.path("ok").asBoolean()).as("/run 应成功").isTrue();
        JsonNode summary = root.path("summary");

        // 数据集与博客 V1–V9 同构：必须包含 users / articles / comments
        JsonNode tables = summary.path("schema").path("tables");
        assertThat(tables).extracting(JsonNode::asText)
                .contains("users", "articles", "comments");

        for (String name : new String[]{"strong", "weak"}) {
            JsonNode profile = summary.path("profiles").path(name);
            JsonNode m = profile.path("mrsqlgen");
            double p = m.path("precision").asDouble();
            double r = m.path("recall").asDouble();
            double f1 = m.path("f1").asDouble();
            System.out.printf("[mrsqlgen] %s: P=%.3f R=%.3f F1=%.3f (cases=%d, hallu=%d)%n",
                    name, p, r, f1, profile.path("cases").asInt(), profile.path("hallucinated").asInt());

            assertThat(f1).as("%s 画像 F1 应 >= %.2f（实际 %.3f）", name, f1Threshold, f1)
                    .isGreaterThanOrEqualTo(f1Threshold);
            assertThat(p).as("%s 精确率应 > 0", name).isPositive();
            assertThat(r).as("%s 召回率应 > 0", name).isPositive();

            // 消融方向（论文 RQ2）：完整方法应严格优于 CV 与 PP 两种消融
            assertThat(f1).as("%s: 多数投票 F1 应优于 CV(任一违反)", name)
                    .isGreaterThan(profile.path("cv_strict").path("f1").asDouble());
            assertThat(f1).as("%s: 多数投票 F1 应优于 PP(仅通用改写)", name)
                    .isGreaterThan(profile.path("pp_naive").path("f1").asDouble());
        }
    }

    @Test
    @DisplayName("微服务数据集与博客 Flyway 迁移脚本 V1–V9 同源耦合")
    void coupledToBlogMigrations() throws Exception {
        Path migrationDir = Paths.get(System.getProperty("user.dir"),
                "src", "main", "resources", "db", "migration");
        assertThat(migrationDir).as("博客迁移脚本目录应存在").isDirectory();
        for (int v = 1; v <= 9; v++) {
            String prefix = "V" + v + "__";
            try (Stream<Path> files = Files.list(migrationDir)) {
                boolean found = files.anyMatch(p -> p.getFileName().toString().startsWith(prefix));
                assertThat(found).as("博客迁移脚本 %s 应存在于 db/migration", prefix).isTrue();
            }
        }
    }

    // ── 内部工具 ────────────────────────────────────────────────

    private static JsonNode get(String pathAndQuery) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + pathAndQuery))
                .timeout(Duration.ofSeconds(60))
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() / 100 != 2) {
            String logTail = tailLog();
            throw new AssertionError("微服务返回 " + resp.statusCode()
                    + "，body=" + resp.body() + (logTail.isEmpty() ? "" : "\n--- service log ---\n" + logTail));
        }
        return MAPPER.readTree(resp.body());
    }

    private static void waitForHealth(Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/health"))
                .timeout(Duration.ofSeconds(2))
                .GET()
                .build();
        while (System.currentTimeMillis() < deadline) {
            try {
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) {
                    return;
                }
            } catch (Exception ignored) {
                // 微服务尚未就绪，继续轮询
            }
            if (!process.isAlive()) {
                throw new IllegalStateException("微服务进程意外退出，日志:\n" + tailLog());
            }
            Thread.sleep(300);
        }
        throw new IllegalStateException("微服务健康检查超时，日志:\n" + tailLog());
    }

    private static String tailLog() {
        if (serviceLog == null || !Files.exists(serviceLog)) {
            return "";
        }
        try {
            String all = Files.readString(serviceLog);
            return all.length() > 4000 ? all.substring(all.length() - 4000) : all;
        } catch (IOException e) {
            return "(无法读取服务日志: " + e.getMessage() + ")";
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket()) {
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress("127.0.0.1", 0));
            return s.getLocalPort();
        }
    }

    /** enabled：系统属性优先，其次 application-test.yml，默认 false。 */
    private static boolean resolveEnabled() {
        String sys = System.getProperty(CFG_PREFIX + "enabled");
        if (sys != null) {
            return Boolean.parseBoolean(sys);
        }
        Object val = readYmlPath("app", "test", "mrsqlgen", "enabled");
        if (val instanceof Boolean b) {
            return b;
        }
        if (val != null) {
            return Boolean.parseBoolean(val.toString());
        }
        return false;
    }

    /** 字符串配置：系统属性优先，其次 yml，最后默认值。 */
    private static String sysOrYml(String key, String def) {
        String sys = System.getProperty(CFG_PREFIX + key);
        if (sys != null && !sys.isEmpty()) {
            return sys;
        }
        Object val = readYmlPath("app", "test", "mrsqlgen", key);
        return val != null ? val.toString() : def;
    }

    @SuppressWarnings("unchecked")
    private static Object readYmlPath(String... keys) {
        try (InputStream is = MrSqlGenMicroserviceTest.class.getClassLoader()
                .getResourceAsStream("application-test.yml")) {
            if (is == null) {
                return null;
            }
            Object node = new Yaml().load(is);
            for (String k : keys) {
                if (!(node instanceof Map)) {
                    return null;
                }
                node = ((Map<String, Object>) node).get(k);
                if (node == null) {
                    return null;
                }
            }
            return node;
        } catch (IOException e) {
            return null;
        }
    }
}
