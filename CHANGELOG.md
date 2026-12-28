# 行吟博客 — 变更日志

本项目所有重要变更都会记录在此文件中，格式基于 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，并遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

---

## [1.0.0] - 2026-11-02

首次正式发布。经过约 8 个月的开发与迭代，前后端完整功能齐备，支持生产环境部署。

### ✨ 新增功能

**后端核心**
- 用户注册 / 登录 / 刷新 Token（JWT 无状态认证，JJWT 0.12.3）
- 三级角色体系：`USER`、`ADMIN`、`SUPER_ADMIN`，注册接口禁止创建超管
- 基于 Origin 的请求来源检测，前端请求强制普通用户权限
- 仅凭 Token 的 `/me` 个人中心：查询 / 修改信息 / 修改密码
- 用户启停、锁定 / 解锁、软删除等管理能力
- 密码 BCrypt 加密 + 复杂度校验（PasswordValidator）

**内容管理**
- 文章 CRUD、发布 / 归档、批量操作、点赞、浏览计数
- 分类无限层级树（顶级分类 + 子分类查询），分类归属创建者
- 评论发表、回复、审核、批量删除 / 批量审核
- Markdown 渲染（CommonMark + GFM 表格扩展）

**系统能力**
- Spring Cache + Redis 缓存（可开关 `app.cache.enabled`）
- 业务逻辑与中间件解耦合，Redis/ES 故障时自动降级
- Redis 缓存雪崩防护（TTL 抖动）、缓存击穿防护（互斥写入）、缓存穿透防护（空值缓存 + Guard AOP）
- ElasticSearch 9.4.5 全文检索（IK 中文分词）
- 文件上传（本地磁盘）+ Base64 互转接口，类型白名单校验（jpeg/png/gif/webp，≤5MB）
- AOP 统一请求日志 + SQL 参数绑定打印 + 敏感字段脱敏
- Flyway 数据库迁移（5 个版本），HikariCP 连接池调优（生产 20 连接 + 泄漏检测）
- JWT 黑名单（登出后旧 Token 立即失效）
- 登录失败次数限制（防止暴力破解）
- 邮箱验证码重置密码（SMTP 可配置）
- OpenAPI / Swagger UI 文档、Actuator + Prometheus 监控
- 开发 / 生产双环境配置隔离（`application-dev.yml` / `application-prod.yml`），测试环境使用 H2

**前端**
- React 19 + TypeScript 5.7 + Vite 6 单页应用
- React Router 7 路由，Ant Design 5 UI 组件库
- 用户认证、文章列表 / 详情 / 编辑、分类浏览、评论交互
- 个人中心、管理后台 Dashboard + 用户 / 文章 / 分类 / 评论管理
- Markdown 预览（react-markdown + remark-gfm）
- Tailwind CSS 4 + Ant Design v5-patch-for-react-19

### 🔧 工程化

- Spring Boot 4.1.1（Spring Boot Starter Parent 4.1.1）
- Spring Security 6、Spring Data JPA、Spring Data Redis、Spring Data Elasticsearch
- Docker Compose 完整容器化：MySQL 9.7 + Redis 7.4 + ElasticSearch 9.4.5 + Spring Boot + Nginx
- Spring Boot 瘦 Jar 多阶段 Dockerfile（利用 `jarmode=tools`）
- GitHub Actions CI：后端增量测试（基于 git diff 智能映射）+ 前端 typecheck & build
- Maven Surefire 配置 JDK 21 attach self（解决 Mockito inline mock maker 问题）
- OpenAPI Maven Plugin 自动从运行中的应用生成 `openapi.yaml`

### 🧪 测试覆盖

- 48+ 测试类，分布于 Entity / Repository / Service / Controller / Security 五层
- 端到端 API 集成测试 `ApiIntegrationTest`（32 用例，`@SpringBootTest(webEnvironment = RANDOM_PORT)` + `TestRestTemplate`，走真实安全过滤器链）
- 测试环境使用 H2（`MODE=MySQL`）+ 独立配置，不依赖外部 MySQL / Redis
- 前端单元测试：Vitest + Testing Library（jsdom），覆盖工具函数、请求层（Token 与 401 刷新）、API 客户端、登录态上下文与核心组件
- 本地环境压测脚本（k6 + Python），含主场景 / 雪崩 / 击穿 / 穿透 / 搜索五种场景

### 🐛 已修复的重要问题

- 慢 SQL 全量排查与优化（Dashboard 统计、弃用 schema）
- N+1 查询、全量加载、内存过滤、批量删除性能问题
- 分类归属澄清：分类为用户个人资产，文章创建不再强制要求分类
- Docker 容器内邮件发送失败（SMTP 连接问题）
- 文件存储从硬编码本地磁盘抽象为 StorageService 接口
- Spring Boot 4.1.1 大版本迁移兼容（TestRestTemplate 位置变化、layertools 移除等）
- 前端文章发布字数统计错误、图片上传失败

### ⚠️ 已知限制

- 文件存储当前仅支持本地磁盘，接口已抽象为 `StorageService`，预留对象存储（OSS/S3）切换扩展
- 前端单元测试已覆盖工具函数、请求层、API 客户端、登录态与核心组件，但页面级集成测试尚未接入
- 邮件验证码功能需配置 SMTP 环境变量才可使用，未配置时静默跳过
- Admin 管理接口暂未在 CI 中覆盖端到端测试

### 🛠 技术栈一览

| 类别 | 技术 |
|------|------|
| 语言 / 框架 | Java 21、Spring Boot 4.1.1、React 19、TypeScript 5.7 |
| 持久层 | Spring Data JPA (Hibernate 6)、Flyway |
| 数据库 | MySQL 9.7（dev/prod）、H2（测试）、Redis 7.4（缓存）、ElasticSearch 9.4.5（搜索） |
| 安全 | Spring Security、JJWT 0.12.3、BCrypt |
| 中间件 | HikariCP、Actuator + Prometheus |
| 接口文档 | springdoc-openapi 3.1.1 |
| 前端 | Ant Design 5、React Router 7、Vite 6、Tailwind CSS 4 |
| 构建 | Maven 3.9、npm（随 Node 22 内置）、Docker Compose |
| 测试 | JUnit 5、Mockito、AssertJ、Spring Boot Test、Vitest、Testing Library、k6 |

---

[1.0.0]: https://github.com/linzichengcsu/My-Personal-Blogger/releases/tag/v1.0.0

## [1.0.1] - 2026-11-03

### 🐛 已修复的重要问题
修复了项目`docker compose build`因 pnpm 到 npm 的迁移未能及时同步到`docker-compose.yml`导致的构建失败的问题

## [1.0.2] - 2026-11-05

### 🐛 已修复的重要问题
- 修复了前端文章内容输入框点单词回车会吞掉换行符的问题
- 修复了缓存驱逐策略错误导致的前端已被删除或归档的文章错误地显示在主页的问题

### 📖 新增文档
- 增加了适合非技术背景用户快速一键启动的说明文档`QUICK_START_FOR_BEGINNERS.md`，位于根目录下

## [1.0.3] - 2026-11-08

### ✨ 新增功能

- Docker Compose 新增 MailHog 本地 SMTP 服务（SMTP 端口 1025、Web 收件箱 8025，仅绑定 127.0.0.1），开发与演示环境无需真实邮箱即可联调验证码邮件
- 邮件发件人支持配置友好显示名：新增环境变量 `SMTP_FROM_NAME` / 配置项 `app.smtp.from-name`（默认"行吟博客"），收件箱展示更清晰

### 🔧 优化变更

- `.env.example` 与 `deploy/.env.example` 补充完整的 SMTP 配置段，默认示例切换为 QQ 邮箱真实投递（`smtp.qq.com:465` SSL），并附授权码获取方式与「SMTP_FROM 必须与 SMTP_USERNAME 一致」等关键配置注释
- Docker Compose 中 blog 服务增加 2GB 内存上限，避免容器无限制占用宿主机内存
- `QUICK_START_FOR_BEGINNERS.md` 终端启动说明补充 macOS Terminal（原仅提及 Windows PowerShell）

### 🐛 已修复的重要问题

- 统一时间管理逻辑：实体层时间字段改用 `java.time.Instant` 并按 UTC 存储，DTO 层通过新增的 `DateTimeUtils` 工具类统一格式化，配合 Hibernate `time_zone: UTC`，彻底消除前后端时区歧义
- 启用 `application-dev.yml` 与 `application-prod.yml` 中此前被注释的 `app.smtp` 配置段，使 `SMTP_*` 环境变量能正确绑定到邮件服务属性，修复配置注入不生效的问题
- 邮件 From 头对发件人显示名按 RFC 2047 进行 Base64 编码，避免非 ASCII 字符或空格引发 SMTP 地址解析异常（如 "Domain contains illegal character"），降低邮件被拒收或进入垃圾箱的概率

## [1.0.4] - 2026-11-15

### ✨ 新增功能

- 新增一键并发/性能测试脚本 `scripts/concurrent-test/run.cmd`（PowerShell 5+），支持 `-All` / `-MysqlOnly` / `-Perf` / `-TestPattern` 选择测试范围，并可通过 `-Scale` / `-Threads` / `-Profile`（smoke / default / high / extreme）在不改源码的前提下调整压测压力
- 新增 Docker 环境一体化压测脚本 `scripts/loadtest-docker/run.cmd`：自动拉起隔离的压测栈（`deploy/docker-compose.loadtest.yml`）→ 等待健康检查 → 运行容器化 k6 → 输出汇总 → 可选拆栈，宿主机无需安装 k6
- 新增基于 Testcontainers 的并发正确性测试 `ConcurrentCorrectnessTest` / `MysqlConcurrentCorrectnessTest`，用真实 MySQL 复现生产语义（`INSERT IGNORE` 静默去重、InnoDB 行级锁），Docker 不可用时自动跳过，默认 `mvn test` 不依赖 Docker
- 新增 `StressParams` 统一压测参数类，压测线程数、循环次数、批量大小等可通过 `-Dstress.*` 系统属性覆盖

### 🔧 优化变更

- **收藏夹（Category）扁平化（不兼容变更）**：移除父子层级，所有收藏夹平级；删除 `GET /api/categories/top-level`、`/tree`、`/my/tree`、`/{categoryId}/subcategories`、`/{categoryId}/path`、`/{categoryId}/article-count`、`/stats/top-level` 接口及 `CategoryTreeDTO`；`CategoryDTO` / `CategoryRequest` 移除 `parentCategoryId`、`parentCategoryName`、`subCategories` 字段；新增 Flyway 迁移 `V6__flatten_categories.sql` 删除 `categories.parent_category_id` 列及其外键
- 同步精简收藏夹服务与仓储层：删除树构建、路径查询、子分类统计、顶级分类查询等冗余逻辑，收藏夹缓存移除 `category:tree`，只保留 `category:list`（1 小时）/ `category:detail`（30 分钟）/ `category:stats`（10 分钟）
- JWT 认证改为按角色继承构建权限（`SUPER_ADMIN` ⊃ `ADMIN` ⊃ `USER`），使 `@PreAuthorize("hasRole('ADMIN')")` 对超级管理员同样生效，与 `SecurityContextUtil.isAdmin()` 语义保持一致
- `loadtest` profile 下放开 `GET /api/categories/**` 匿名访问，便于压测收藏夹只读接口的缓存命中率（生产环境仍需鉴权）
- 前端收藏夹管理页与写文章页改为平级结构：移除树形选择器（`TreeSelect`）与树拍平逻辑，直接使用收藏夹列表作为下拉/多选选项
- 测试环境 H2 会话锁超时提升至 60s（`SET LOCK_TIMEOUT 60000`），避免高并发压测时队尾线程抛 `LockTimeoutException` 造成结果失真

### 🐛 已修复的重要问题

- 修复公开的作者文章列表接口 `GET /api/articles/author/{authorId}` 对匿名访客返回 403 的问题：改用不校验归属权的 `getUserProfile`，避免触发 `validateOwnershipOrAdmin`
- 修复分类树逻辑与收藏夹实际需求不一致导致的服务层臃肿、缓存键冗余与查询开销问题（随收藏夹扁平化一并移除）

### 📖 新增文档

- 新增 `PERF_TEST_LOG.md`（由 `CACHE_TEST_LOG.md` 重命名并扩充），补充雪崩 / 穿透 / 击穿专项测试与并发正确性测试的指令与结果记录
- 更新 `docs/docker-redis-elasticsearch-deployment.md` 中的缓存键说明与故障排查示例（`category:tree` → `category:list`）

## [1.1.0] - 2026-11-26

### ✨ 新增功能

**标签系统**
- 新增文章标签（Tag）功能：标签 CRUD、文章多标签关联，后端 `TagController` + `TagService` + `TagRepository` + `ArticleTagRepository`，DTO 含 `TagDTO` / `TagRequest`
- 前端 Tags API、类型定义、写文章页标签选择器、文章详情页标签展示、管理后台文章标签管理
- Flyway 迁移 `V8__create_tags.sql` 新建 `tags` 与 `article_tags` 关联表
- `GET /api/tags/**` 放行匿名访问，其余操作需鉴权

**通知系统**
- 新增站内通知（Notification）功能：评论发表/回复时自动通知作者，后端基于 Spring Event 机制（`NotificationTriggeredEvent` + `NotificationEventListener`）
- `NotificationController` 提供未读数查询、通知列表、标记已读等接口，DTO 含 `NotificationDTO` / `NotificationCountDTO`
- 前端 `NotificationBell` 铃铛组件、实时未读计数、通知下拉面板
- Flyway 迁移 `V7__create_notifications.sql` 新建 `notifications` 表

**对象存储（MinIO）**
- 文件存储从硬编码本地磁盘扩展为可切换的对象存储：新增 `MinioStorageService`（实现 `StorageService` 接口），默认仍用 `local`
- 新增 MinIO Java SDK 8.5.17 依赖、`MinioConfig` 配置类
- Docker Compose 内置 MinIO 服务（`minio:latest`，API 9000 + Console 9001），blog 服务 `depends_on` 自动等待 MinIO 就绪
- 通过 `FILE_TYPE=minio` 环境变量或 `app.file.type=minio` 配置即可切换，无需改代码

**前端状态管理**
- 引入 [Zustand](https://github.com/pmndrs/zustand) 作为全局状态管理，替代散落在各组件中的 `useState` / Context 模式
- 按业务拆分为 `authStore`（登录态与用户信息）、`articleStore`（文章列表与筛选）、`notificationStore`（通知未读与列表），入口统一从 `stores/index.ts` 导出
- 重构 `App.tsx`、`SiteLayout`、`NotificationBell`、`HomePage`、`ProfilePage`、`ArticleDetailPage`、`AuthPage` 等组件改用 Store，消除 Props 层层透传

### 🔧 优化变更

- docker-compose.yml 新增 MinIO 服务（`miniodata` volume、127.0.0.1:9001 Console 端口），blog 服务容器内环境变量自动读取 MinIO 连接参数
- `.env.example` 与 `deploy/.env.example` 补充完整 MinIO 配置段（含默认值与安全注释），生产务必覆盖 `MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD`
- `application-dev.yml` 与 `application-prod.yml` 新增 `app.file.type=local` 默认值，与切换开关语义对齐
- `SecurityConfig` 为 `/api/tags/**` 增加与 categories 同等的放行规则（`GET` 公开，其余需鉴权）

### 🐛 已修复的重要问题

- 修复 Dependabot 扫描到的 7 个前端依赖漏洞：升级若干 npm 包版本（涉及 `package-lock.json` 刷新，净减 656 行冗余依赖树）

### 📖 新增文档

- `.env.example` / `deploy/.env.example` 补充 MinIO 对象存储配置说明与默认值注释

## [1.1.1] - 2026-12-15

本版本聚焦安全边界加固、服务层职责拆分与工程质量提升，并修复边界测试中发现的问题。

### ✨ 新增功能

**对外公开标识（publicId）**
- 文章与用户新增不可枚举的对外公开标识 `publicId`：`PublicIdGenerator` 基于 `SecureRandom` 生成 128 位随机数并以 32 位十六进制串表示，数据库侧以唯一索引兜底
- 前端路由全面改用 `publicId`（`/articles/:publicId`、`/u/:publicId`、`/edit/:publicId`），地址栏与分享链接不再暴露自增主键
- Flyway 迁移 `V9__add_public_ids.sql` 为存量文章 / 用户回填 `public_id` 并建立唯一索引

**边界测试**
- 新增后端边界测试脚本 `src/test/java/csulzc/My_Personal_Blogger/edge_test/run-edge-tests.ps1`，覆盖 134 个边界用例，支持 `-LogPath` 将执行日志同时输出到控制台与指定文件
- 新增隔离测试栈 `deploy/docker-compose.edgetest.yml`，边界测试不污染常规开发环境

**MRSQLGen 蜕变测试微服务**
- 新增 `test-services/mrsqlgen` 测试微服务（FSE 2026 论文复现，仅依赖 Python 标准库），以微服务形式校验博客 SQL 的蜕变关系
- 新增 `MrSqlGenMicroserviceTest`，默认跳过、不依赖本机 Python；可用 `-Dapp.test.mrsqlgen.enabled=true` 启用
- 后端 CI 新增该测试的执行步骤，由仓库变量 `RUN_MRSQLGEN_TEST=false` 独立关闭（无需改代码）

### 🔧 优化变更

**后端**
- 安全上下文与业务层解耦：新增 `CurrentUser` / `CurrentUserResolver` / `AuthorizationGuard`，Service 层不再直接依赖 `SecurityContextUtil`，鉴权与归属校验集中到 Web 层
- 服务层职责拆分：从 `UserService` 抽出 `AuthService`（登录 / 刷新 / 登出 / 改密 / 重置密码），从 `ArticleService` 抽出 `ArticleDeletionService`（级联删除与缓存驱逐），并新增 `UserDetailMapper` / `UserProfileMapper` 统一 DTO 装配
- MinIO Java SDK 由 8.5.17 升级至 8.6.0：排除 Kotlin Multiplatform 的空 `okhttp` 根构件并显式引入 `okhttp-jvm` 5.1.0，解决编译期无法访问 `okhttp3.HttpUrl` 的问题
- 后端 CI 触发路径新增 `test-services/**`，测试微服务变更可自动触发流水线

**前端**
- 抽取通用 hooks（`useArticles` / `useComments` / `useMyCategories` / `useAsyncData` / `useAsyncAction` / `usePagedRequest`）与常量模块（`constants/status.ts`、`constants/validation.ts`），页面组件不再堆叠请求与状态逻辑
- 移除已废弃的 `AuthContext` 与 `ApiResponse` 兼容类型，登录态统一由 Zustand `authStore` 管理

### 🐛 已修复的重要问题

- 修复 `@Valid @RequestBody` 字段校验失败被 `HandlerMethodValidationException` 兜底处理为 500 的问题，统一返回 400 与字段级错误 map，与 `MethodArgumentNotValidException` 的响应契约保持一致
- 修复邮箱校验过宽问题：注册与重置密码验证码接口补充邮箱正则约束，拒绝 `@Email` 放行的非法格式
- 修复前端页脚残留旧站点名的问题（`My Personal Blogger` → `Bard Blogger`）

### 📖 新增文档

- README 补充项目被 [XERJ Corpus Hub](https://hub.xerj.org/corpus/linzichengcsu--my-blogger) 收录的链接
- 新增 `docs/mobile-development-plan.md` 移动端开发规划
- 同步 `openapi.yaml` 与 Swagger（`OpenApiConfig`）中的 API 版本号至 1.1.1

## [1.2.0] - 2026-12-19

本版本新增用户社交能力：关注 / 粉丝关系与站内私信，并把关注、私信事件纳入统一通知体系。

### ✨ 新增功能

**用户关注**
- 新增关注关系接口：`POST` / `DELETE /api/users/{userId}/follow` 关注 / 取消关注（幂等）、`GET /api/users/{userId}/follow-status` 查询关系与计数、`GET /api/users/{userId}/followers` 与 `/following` 分页获取粉丝 / 关注列表（公开可读）
- 新增 `FollowController` / `FollowService` / `UserFollowRepository`；用户资料 `UserProfileDTO` 新增 `followingCount`，`followerCount` 不再固定为占位值 0
- 他人主页新增「关注 / 取消关注」按钮，并展示文章、评论、关注、粉丝四项计数
- 个人中心新增「关注」「粉丝」标签页，分页展示用户信息、关注时间与回关状态

**站内私信**
- 新增 `PrivateMessageController` / `PrivateMessageService`：会话列表、会话详情、发送私信、同步私信记录、已同步记录查询（`/api/messages/**` 需登录）
- 从他人主页点击「私信」以新窗口打开 `/messages/:publicId`，页面轮询刷新实时会话
- 发送规则：双方存在任一方向的关注关系时可自由发送；未互关时对方回复前只能发送 1 条；单条消息上限 1000 字符，单会话内存保留最近 200 条
- 隐私约束：私信正文在用户主动点击「同步私信记录」并在确认框中同意前仅保存在服务端内存，不写入数据库；同步后每个用户各存一份属于自己的会话快照，仅本人可见
- 「我的私信」页面支持会话切换、未互关提示、发送限制说明与已同步记录查看

**通知**
- 通知类型新增 `FOLLOW` / `PRIVATE_MESSAGE`：被关注、收到私信时写入铃铛通知，私信通知正文不包含任何私信内容

### 🔧 优化变更

- 用户列表与用户主页批量统计粉丝数 / 关注数，避免逐用户查询造成 N+1
- 请求日志脱敏字段补充 `content`，避免私信正文写入日志

### 🗄 数据库迁移

- 新增 Flyway 迁移 `V10__create_follows_and_private_messages.sql`：`user_follows`（关注方 + 被关注方联合主键，附带关注时间与双向索引）、`user_private_messages`（同步发起者 + 会话对方联合主键，仅保存用户主动同步的会话快照）

### 🧪 测试覆盖

- 新增 `FollowServiceTest`、`PrivateMessageServiceTest` 单元测试，覆盖关注幂等、自关注拦截、私信发送限制与同步落库

### 📖 新增文档

- 同步 `openapi.yaml` 与 Swagger（`OpenApiConfig`）中的 API 版本号至 1.2.0

[1.2.0]: https://github.com/linzichengcsu/My-Personal-Blogger/releases/tag/v1.2.0

## [1.3.0] - 2026-12-28

本版本新增移动端 H5 与 PWA 基础能力，并补齐准生产环境部署与灰度域名配置。

### ✨ 新增功能

**移动端 UI**
- 响应式布局：`< 768px` 自动切换 `MobileLayout`（顶部栏 + 底部 Tab + 安全区），其余宽度继续使用桌面 `SiteLayout`，由 `ResponsiveLayout` 统一切换；桌面端关键路径保持不变
- 移动端首页单列信息流、无限滚动、骨架屏与失败重试；新增 `/search` 搜索页（搜索历史、关键词高亮、结果无限滚动）与 `/notifications` 独立通知中心
- 文章详情适配：阅读进度条、底部点赞 / 评论 / 分享操作栏、Markdown 代码块与表格横向滚动、图片全屏预览
- 移动端写作：编辑 / 预览切换、本地草稿自动保存与恢复、图片上传前客户端压缩（封面最长边 1920px，头像 1024px）
- 移动端私信单列主从切换、个人中心与登录 / 注册 / 找回密码适配；管理后台不做移动端适配，窄屏提示使用电脑访问
- 新增通用 Hook 与工具：`useBreakpoint`、`useInfiniteArticles`、`useInfiniteScroll`、`useOnlineStatus`、`useNotificationPolling`、`lib/image.ts`、`HighlightText`、`ShareButton`、`ReadingProgress`、`MobileArticleCard`
- 新增移动端样式令牌与全局样式 `frontend/src/styles/mobile.css`

**PWA**
- 新增 `public/manifest.webmanifest`、`public/sw.js` 与 192 / 512 / maskable / apple-touch 图标，支持添加到主屏幕
- Service Worker 仅在生产环境注册，页面导航网络优先并回退缓存 `index.html`，`/assets/*` 缓存优先，`/api/*` 不拦截、不缓存登录态与隐私数据
- `index.html` 补充 viewport 安全区、主题色、iOS Web App 与 Open Graph 元信息；新增 `scripts/generate-pwa-icons.py` 重新生成图标
- Nginx 补充 `/index.html`、`/sw.js` 禁止缓存、`manifest.webmanifest` 类型与 `/assets/*` 长缓存配置

**准生产部署与灰度**
- 新增 `docs/ubuntu-vmware-deployment-manual.md`：VMware + Ubuntu Server 26.04 LTS 虚拟机、Docker、Cloudflare Tunnel 与灰度域名 `http://blog.bardblog.top` 的完整部署及排障记录
- `RequestSourceResolver` 可信前端来源新增 `http://blog.bardblog.top`（与 `https://blog.bardblog.top` 并存），覆盖灰度域名的浏览器同源请求与 CORS
- 新增 `docs/mobile-ui-design-spec.md`，同步更新 `docs/mobile-development-plan.md` 的实施状态

### 🔧 优化变更

- 依赖安全加固：后端 JWT 实现由 JJWT 0.12.3 迁移至 Nimbus JOSE+JWT 10.11.1（修复 GHSA-j78m-9g88-c867 解压内存耗尽漏洞），保持原 HMAC 签名与 Token 载荷语义
- 前端 `axios` 升级至 `^1.23.0`、`vite` 升级至 `^6.4.6`，修复 Dependabot 检测到的 2 个依赖漏洞
- 移动端构建产物验证：首屏入口 JS gzip 约 337KB，路由懒加载已隔离管理后台与 Markdown 渲染

### 🧪 测试覆盖

- 前端新增断点 Hook、移动端布局、移动端文章卡片、Markdown 图片预览与图片压缩单元测试

### 📖 新增文档

- 同步 `openapi.yaml`、Swagger（`OpenApiConfig`）、`frontend/README.md` 与包版本号至 1.3.0
- README 补充移动端与 PWA 特性、前端目录结构、准生产 / 灰度环境说明与开发日志

[1.3.0]: https://github.com/linzichengcsu/My-Personal-Blogger/releases/tag/v1.3.0
