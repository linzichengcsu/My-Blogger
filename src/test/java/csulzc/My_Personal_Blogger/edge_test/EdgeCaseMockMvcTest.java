package csulzc.My_Personal_Blogger.edge_test;

import tools.jackson.databind.ObjectMapper;
import csulzc.My_Personal_Blogger.api.dto.article.ArticleCreateRequest;
import csulzc.My_Personal_Blogger.api.dto.article.ArticleDetailDTO;
import csulzc.My_Personal_Blogger.api.dto.comment.CommentCreateRequest;
import csulzc.My_Personal_Blogger.api.dto.user.UserDetailDTO;
import csulzc.My_Personal_Blogger.api.dto.user.UserRegisterRequest;
import csulzc.My_Personal_Blogger.config.JwtProperties;
import csulzc.My_Personal_Blogger.controller.ArticleController;
import csulzc.My_Personal_Blogger.controller.CommentController;
import csulzc.My_Personal_Blogger.controller.FileController;
import csulzc.My_Personal_Blogger.controller.UserController;
import csulzc.My_Personal_Blogger.domain.entity.Article;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.security.AuthorizationGuard;
import csulzc.My_Personal_Blogger.security.CurrentUser;
import csulzc.My_Personal_Blogger.security.CurrentUserResolver;
import csulzc.My_Personal_Blogger.security.JwtTokenProvider;
import csulzc.My_Personal_Blogger.security.RequestSourceResolver;
import csulzc.My_Personal_Blogger.service.business.ArticleService;
import csulzc.My_Personal_Blogger.service.business.CommentService;
import csulzc.My_Personal_Blogger.service.business.UserService;
import csulzc.My_Personal_Blogger.service.infrastructure.Base64Service;
import csulzc.My_Personal_Blogger.service.infrastructure.FileStorageService;
import csulzc.My_Personal_Blogger.service.infrastructure.JwtBlacklistService;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.BDDMockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 用户输入边界测试（JUnit + MockMvc）。
 * <p>
 * 按空值语义、不可见/控制字符、Unicode 编码、超长截断、注入字符、
 * JSON/HTTP 特殊输入六类边界数据组织用例，全部在 MVC 切片中执行，
 * 不依赖数据库、Redis 与外部中间件。
 * </p>
 */
@WebMvcTest(controllers = {
        UserController.class,
        ArticleController.class,
        CommentController.class,
        FileController.class
})
@ActiveProfiles("test")
@DisplayName("用户输入边界测试（JUnit + MockMvc）")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Import({
        EdgeCaseMockMvcTest.TestSecurityConfig.class,
        JwtTokenProvider.class,
        JwtProperties.class,
        RequestSourceResolver.class,
        JwtBlacklistService.class
})
class EdgeCaseMockMvcTest {

    @TestConfiguration
    @EnableWebSecurity
    static class TestSecurityConfig {
        @Bean
        @Primary
        public SecurityFilterChain testSecurityFilterChain(HttpSecurity http) throws Exception {
            http
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth
                            .anyRequest().permitAll()
                    );
            return http.build();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private csulzc.My_Personal_Blogger.service.infrastructure.ContentSupervisionService contentSupervisionService;

    @MockitoBean
    private ArticleService articleService;

    @MockitoBean
    private CommentService commentService;

    @MockitoBean
    private FileStorageService storageService;

    @MockitoBean
    private Base64Service base64Service;

    @MockitoBean
    private CurrentUserResolver currentUserResolver;

    @MockitoBean
    private AuthorizationGuard authorizationGuard;

    private final CurrentUser currentUser =
            new CurrentUser(1L, "testuser", User.UserRole.USER, User.UserStatus.ACTIVE);

    private static final String VALID_EMAIL = "edge@example.com";
    private static final String VALID_PASSWORD = "Abc123!x";

    private UserDetailDTO userDetailDTO;
    private ArticleDetailDTO articleDetailDTO;

    @BeforeEach
    void setUp() {
        given(currentUserResolver.requireCurrentUser()).willReturn(currentUser);
        given(currentUserResolver.currentUserOrNull()).willReturn(currentUser);

        userDetailDTO = UserDetailDTO.builder()
                .id(1L)
                .username("testuser")
                .email("test@example.com")
                .displayName("测试用户")
                .status(User.UserStatus.ACTIVE)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        articleDetailDTO = ArticleDetailDTO.builder()
                .id(1L)
                .title("边界测试文章标题")
                .content("这是一段用于边界测试的文章内容，长度满足最小要求。")
                .status(Article.ArticleStatus.DRAFT)
                .likeCount(0)
                .favoriteCount(0)
                .commentCount(0)
                .isLiked(false)
                .isFavorite(false)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        given(userService.register(any(UserRegisterRequest.class), any(User.UserRole.class)))
                .willReturn(userDetailDTO);
        given(articleService.createArticle(any(CurrentUser.class), any(ArticleCreateRequest.class)))
                .willReturn(articleDetailDTO);
        given(base64Service.decodeBase64ToFile(anyString(), anyString()))
                .willReturn("stored.txt");
    }

    private ResultActions performRegister(String username) throws Exception {
        UserRegisterRequest request = UserRegisterRequest.builder()
                .username(username)
                .email(VALID_EMAIL)
                .password(VALID_PASSWORD)
                .build();
        return mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)));
    }

    private ResultActions performRegisterWithDisplayName(String displayName) throws Exception {
        UserRegisterRequest request = UserRegisterRequest.builder()
                .username("edge_user")
                .email(VALID_EMAIL)
                .password(VALID_PASSWORD)
                .displayName(displayName)
                .build();
        return mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)));
    }

    // ==================== 一、空值语义边界 ====================

    @Test
    @Order(1)
    @DisplayName("N1 空值语义 - JSON 请求缺失 username 字段，字段为 null")
    void testN1_Register_MissingUsernameField() throws Exception {
        String body = "{\"email\":\"" + VALID_EMAIL + "\",\"password\":\"" + VALID_PASSWORD + "\"}";

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数验证失败"))
                .andExpect(jsonPath("$.data.username").value("用户名不能为空"));
    }

    @Test
    @Order(2)
    @DisplayName("N2 空值语义 - JSON 显式 null，避免 equals() 触发 NPE")
    void testN2_Register_ExplicitNullUsername() throws Exception {
        String body = "{\"username\":null,\"email\":\"" + VALID_EMAIL
                + "\",\"password\":\"" + VALID_PASSWORD + "\"}";

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数验证失败"))
                .andExpect(jsonPath("$.data.username").value("用户名不能为空"));
    }

    @Test
    @Order(3)
    @DisplayName("N3 空值语义 - 空字符串 \"\"，isEmpty() 判断边界")
    void testN3_Register_EmptyStringUsername() throws Exception {
        performRegister("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数验证失败"))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(4)
    @DisplayName("N4 空值语义 - 单个空格 \" \"，@NotBlank 拦截")
    void testN4_Register_BlankSpaceUsername() throws Exception {
        performRegister(" ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数验证失败"))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(5)
    @DisplayName("N5 空值语义 - 空格 + Tab \"  \\t  \"，trim() 后为空")
    void testN5_Register_SpaceAndTabUsername() throws Exception {
        performRegister("  \t  ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数验证失败"))
                .andExpect(jsonPath("$.data.username").exists());
    }

    // ==================== 二、不可见 & 控制字符 ====================

    @Test
    @Order(6)
    @DisplayName("C1 控制字符 - NUL 字符 \\0")
    void testC1_Register_NulChar() throws Exception {
        performRegister("\u0000")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(7)
    @DisplayName("C2 控制字符 - JSON 中显式 \\u0000")
    void testC2_Register_JsonUnicodeNul() throws Exception {
        String body = "{\"username\":\"\\u0000\",\"email\":\"" + VALID_EMAIL
                + "\",\"password\":\"" + VALID_PASSWORD + "\"}";

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(8)
    @DisplayName("C3 控制字符 - 换行符 \\n")
    void testC3_Register_NewlineChar() throws Exception {
        performRegister("\n")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(9)
    @DisplayName("C4 控制字符 - Windows 换行 \\r\\n")
    void testC4_Register_CrlfChars() throws Exception {
        performRegister("\r\n")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(10)
    @DisplayName("C5 控制字符 - Tab \\t")
    void testC5_Register_TabChar() throws Exception {
        performRegister("\t")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(11)
    @DisplayName("C6 控制字符 - 垂直 Tab \\u000B")
    void testC6_Register_VerticalTabChar() throws Exception {
        performRegister("\u000B")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(12)
    @DisplayName("C7 不可见字符 - 零宽空格 \\u200B")
    void testC7_Register_ZeroWidthSpace() throws Exception {
        performRegister("\u200B")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(13)
    @DisplayName("C8 不可见字符 - BOM \\uFEFF")
    void testC8_Register_BomChar() throws Exception {
        performRegister("\uFEFF")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    // ==================== 三、Unicode & 编码陷阱 ====================

    @Test
    @Order(14)
    @DisplayName("U1 Unicode - Emoji 代理对 😀（length=2）")
    void testU1_DisplayName_EmojiSurrogatePair() throws Exception {
        performRegisterWithDisplayName("😀")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<UserRegisterRequest> captor = ArgumentCaptor.forClass(UserRegisterRequest.class);
        then(userService).should().register(captor.capture(), any(User.UserRole.class));
        assertEquals("😀", captor.getValue().getDisplayName());
    }

    @Test
    @Order(15)
    @DisplayName("U2 Unicode - Emoji 组合 👨‍👩‍👧‍👦")
    void testU2_DisplayName_EmojiFamilyCombination() throws Exception {
        String family = "👨‍👩‍👧‍👦";
        performRegisterWithDisplayName(family)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<UserRegisterRequest> captor = ArgumentCaptor.forClass(UserRegisterRequest.class);
        then(userService).should().register(captor.capture(), any(User.UserRole.class));
        assertEquals(family, captor.getValue().getDisplayName());
    }

    @Test
    @Order(16)
    @DisplayName("U3 Unicode - 预组合 é 与组合字符 e\\u0301 不被归一化")
    void testU3_DisplayName_ComposedAndDecomposedE() throws Exception {
        String value = "é|e\u0301";
        performRegisterWithDisplayName(value)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<UserRegisterRequest> captor = ArgumentCaptor.forClass(UserRegisterRequest.class);
        then(userService).should().register(captor.capture(), any(User.UserRole.class));
        assertEquals(value, captor.getValue().getDisplayName());
    }

    @Test
    @Order(17)
    @DisplayName("U4 Unicode - 中文 UTF-8 \"中文测试\"")
    void testU4_DisplayName_Chinese() throws Exception {
        performRegisterWithDisplayName("中文测试")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<UserRegisterRequest> captor = ArgumentCaptor.forClass(UserRegisterRequest.class);
        then(userService).should().register(captor.capture(), any(User.UserRole.class));
        assertEquals("中文测试", captor.getValue().getDisplayName());
    }

    @Test
    @Order(18)
    @DisplayName("U5 Unicode - 4 字节 UTF-8 字符 𠮷")
    void testU5_DisplayName_FourByteChar() throws Exception {
        performRegisterWithDisplayName("𠮷")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<UserRegisterRequest> captor = ArgumentCaptor.forClass(UserRegisterRequest.class);
        then(userService).should().register(captor.capture(), any(User.UserRole.class));
        assertEquals("𠮷", captor.getValue().getDisplayName());
    }

    @Test
    @Order(19)
    @DisplayName("U6 Unicode - 全角字符 ＡＢＣ")
    void testU6_DisplayName_FullWidthChars() throws Exception {
        performRegisterWithDisplayName("ＡＢＣ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<UserRegisterRequest> captor = ArgumentCaptor.forClass(UserRegisterRequest.class);
        then(userService).should().register(captor.capture(), any(User.UserRole.class));
        assertEquals("ＡＢＣ", captor.getValue().getDisplayName());
    }

    // ==================== 四、超长与截断边界 ====================

    @Test
    @Order(20)
    @DisplayName("L1 超长边界 - 文件名 255 个字符（VARCHAR(255) 上界）")
    void testL1_Base64Upload_FileNameLength255() throws Exception {
        String fileName = "a".repeat(255);

        mockMvc.perform(post("/api/files/upload-base64")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "base64Data", "dGVzdA==",
                                "fileName", fileName))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("Base64文件上传成功"));
    }

    @Test
    @Order(21)
    @DisplayName("L2 超长边界 - 文件名 256 个字符，刚好溢出")
    void testL2_Base64Upload_FileNameLength256() throws Exception {
        String fileName = "a".repeat(256);

        mockMvc.perform(post("/api/files/upload-base64")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "base64Data", "dGVzdA==",
                                "fileName", fileName))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数验证失败"))
                .andExpect(jsonPath("$.data.fileName").value("文件名长度不能超过255"));
    }

    @Test
    @Order(22)
    @DisplayName("L3 超长边界 - 文章内容 65535 个字符（TEXT 上限）")
    void testL3_Article_ContentLength65535() throws Exception {
        ArticleCreateRequest request = ArticleCreateRequest.builder()
                .title("边界测试文章标题")
                .content("a".repeat(65535))
                .build();

        mockMvc.perform(post("/api/articles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("文章创建成功"));
    }

    @Test
    @Order(23)
    @DisplayName("L4 超长边界 - 100 个 Emoji，UTF-16 长度翻倍为 200")
    void testL4_Article_EmojiContentLengthDoubled() throws Exception {
        String content = "😀".repeat(100);
        ArticleCreateRequest request = ArticleCreateRequest.builder()
                .title("边界测试文章标题")
                .content(content)
                .build();

        mockMvc.perform(post("/api/articles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        ArgumentCaptor<ArticleCreateRequest> captor = ArgumentCaptor.forClass(ArticleCreateRequest.class);
        then(articleService).should().createArticle(any(CurrentUser.class), captor.capture());
        assertEquals(200, captor.getValue().getContent().length());
    }

    @Test
    @Order(24)
    @DisplayName("L5 超长边界 - 10MB 字符串请求体，拒绝并避免 DoS")
    void testL5_Comment_Content10MbString() throws Exception {
        CommentCreateRequest request = CommentCreateRequest.builder()
                .content("a".repeat(10 * 1024 * 1024))
                .build();

        mockMvc.perform(post("/api/comments/article/{articleId}", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数验证失败"))
                .andExpect(jsonPath("$.data.content").value("评论长度必须在1-500之间"));

        then(commentService).shouldHaveNoInteractions();
    }

    // ==================== 五、注入 & 特殊语义字符 ====================

    @Test
    @Order(25)
    @DisplayName("S1 注入字符 - SQL 注入 payload ' OR 1=1 --")
    void testS1_Register_SqlInjectionPayload() throws Exception {
        performRegister("' OR 1=1 --")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(26)
    @DisplayName("S2 注入字符 - XSS payload <script>alert(1)</script>")
    void testS2_Register_XssPayload() throws Exception {
        performRegister("<script>alert(1)</script>")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(27)
    @DisplayName("S3 注入字符 - 表达式注入 ${7*7}")
    void testS3_Register_ExpressionInjection() throws Exception {
        performRegister("${7*7}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(28)
    @DisplayName("S4 注入字符 - SpEL 注入 #{7*7}")
    void testS4_Register_SpelInjection() throws Exception {
        performRegister("#{7*7}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(29)
    @DisplayName("S5 注入字符 - 路径穿越 ../../etc/passwd")
    void testS5_Register_PathTraversalPayload() throws Exception {
        performRegister("../../etc/passwd")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(30)
    @DisplayName("S6 注入字符 - URL 参数中的 %00（NUL）")
    void testS6_Search_UrlEncodedNul() throws Exception {
        mockMvc.perform(get("/api/users/search")
                        .queryParam("keyword", "\u0000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("搜索关键词包含非法字符"));
    }

    // ==================== 六、JSON / HTTP 特殊输入 ====================

    @Test
    @Order(31)
    @DisplayName("J1 JSON 特殊输入 - {\"username\": null} 显式 null")
    void testJ1_Register_JsonExplicitNull() throws Exception {
        String body = "{\"username\": null, \"email\": \"" + VALID_EMAIL
                + "\", \"password\": \"" + VALID_PASSWORD + "\"}";

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").value("用户名不能为空"));
    }

    @Test
    @Order(32)
    @DisplayName("J2 JSON 特殊输入 - {} 字段全部缺失")
    void testJ2_Register_JsonEmptyObject() throws Exception {
        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("参数验证失败"))
                .andExpect(jsonPath("$.data.username").exists())
                .andExpect(jsonPath("$.data.email").exists())
                .andExpect(jsonPath("$.data.password").exists());
    }

    @Test
    @Order(33)
    @DisplayName("J3 JSON 特殊输入 - {\"username\": \"\"} 空字符串")
    void testJ3_Register_JsonEmptyString() throws Exception {
        String body = "{\"username\":\"\",\"email\":\"" + VALID_EMAIL
                + "\",\"password\":\"" + VALID_PASSWORD + "\"}";

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(34)
    @DisplayName("J4 JSON 特殊输入 - {\"username\": \" \"} 空格")
    void testJ4_Register_JsonBlankString() throws Exception {
        String body = "{\"username\":\" \",\"email\":\"" + VALID_EMAIL
                + "\",\"password\":\"" + VALID_PASSWORD + "\"}";

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(35)
    @DisplayName("J5 JSON 特殊输入 - {\"username\": \"\\u0000\"} NUL")
    void testJ5_Register_JsonNulString() throws Exception {
        String body = "{\"username\":\"\\u0000\",\"email\":\"" + VALID_EMAIL
                + "\",\"password\":\"" + VALID_PASSWORD + "\"}";

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.data.username").exists());
    }

    @Test
    @Order(36)
    @DisplayName("J6 HTTP 特殊输入 - ?keyword（URL 参数无值）")
    void testJ6_Search_QueryParamWithoutValue() throws Exception {
        mockMvc.perform(get("/api/users/search?keyword"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @Order(37)
    @DisplayName("J7 HTTP 特殊输入 - ?keyword=（URL 参数空值）")
    void testJ7_Search_QueryParamEmptyValue() throws Exception {
        mockMvc.perform(get("/api/users/search?keyword="))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("搜索关键词不能为空"));
    }

    @Test
    @Order(38)
    @DisplayName("J8 HTTP 特殊输入 - ?keyword=%00（URL NUL）")
    void testJ8_Search_QueryParamUrlNul() throws Exception {
        mockMvc.perform(get("/api/users/search")
                        .queryParam("keyword", "\u0000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("搜索关键词包含非法字符"));
    }
}
