# 行吟博客 📝

> ”心怀热诚，再次一路行吟。“
> ——2026年3月22日，开发者的20岁生日

[![JDK](https://img.shields.io/badge/JDK-21-orange)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen)](https://spring.io/projects/spring-boot)
[![MySQL](https://img.shields.io/badge/MySQL-9.7-%23007396)](https://www.mysql.com/)
[![React](https://img.shields.io/badge/React-19-blue)](https://react.dev/)
[![TypeScript](https://img.shields.io/badge/TypeScript-5.7-blue)](https://www.typescriptlang.org/)
[![Redis](https://img.shields.io/badge/Redis-7.4-%23ea527f)](https://redis.io/)
[![ElasticSearch](https://img.shields.io/badge/ElasticSearch-9.4.5-%230057b7)](https://www.elastic.co/cn/)
[![License](https://img.shields.io/badge/License-MIT-blue)](LICENSE)
[![Release](https://img.shields.io/badge/release-v1.3.0-green)](https://github.com/linzichengcsu/My-Blogger/releases)
[![CI](https://github.com/linzichengcsu/My-Blogger/actions/workflows/backend-test.yml/badge.svg)](https://github.com/linzichengcsu/My-Blogger/actions/workflows/backend-test.yml)

行吟博客 —— 基于 **Spring Boot 4.1.1** 与 **React 19** 构建的博客项目，提供用户认证、文章与评论、标签与通知、关注 / 粉丝、站内私信、文件上传、移动端 H5 / PWA、管理后台等完整博客能力。目前项目已被收录到[XERJ Corpus Hub](https://hub.xerj.org/corpus/linzichengcsu--my-blogger)，为[XERJ](https://xerj.org/)提供数据支持。


> **当前状态**：✅ v1.2.0 为上一个已知稳定版本，已在 Ubuntu Server 26.04 LTS 虚拟机上完成准生产部署，灰度测试域名：<https://blog.bardblog.top>；v1.3.0 已完成 GitHub 发布，将继续部署到该虚拟机进行灰度验证。
> **下一步规划**：考察微博、CSDN、掘金等博客类平台的功能，前后端同步调整代码。

---

## 📑 目录

- [功能特性](#功能特性)
- [技术栈](#技术栈)
- [快速开始](#快速开始)
- [配置说明](#配置说明)
- [API 文档](#api-文档)
- [测试](#测试)
- [后端结构](#后端结构)
- [前端结构](#前端结构)
- [生产部署要点](#生产部署要点)
- [开发日志](#开发日志)
- [已知问题及解决规划](#已知问题及解决规划)
- [License](#license)
- [鸣谢](#鸣谢)

---

## ✨ 功能特性

**用户与权限**

- [x] 注册 / 登录 / 刷新 Token（JWT 无状态认证）
- [x] 三级角色体系：`USER`、`ADMIN`、`SUPER_ADMIN`，注册接口禁止创建超管
- [x] 基于 Origin 的请求来源检测：前端请求强制普通用户权限
- [x] 仅凭 Token 的 `/me` 个人中心：查询 / 修改信息 / 修改密码
- [x] 用户启停、锁定 / 解锁、软删除等管理能力
- [x] 密码 BCrypt 加密 + 复杂度校验

**社交互动**

- [x] 用户关注 / 取消关注（幂等），个人主页展示关注与粉丝计数
- [x] 个人中心「关注」「粉丝」标签页，分页浏览并展示回关状态
- [x] 站内私信：新窗口会话、轮询刷新，未互关时对方回复前仅可发送 1 条
- [x] 私信隐私保护：正文默认仅存服务端内存，用户主动「同步私信记录」并确认后才落库
- [x] 关注 / 私信事件接入站内通知（私信通知不含正文）

**内容管理**

- [x] 文章 CRUD、发布 / 归档、批量操作、点赞、浏览计数
- [x] 文章标签系统：多标签关联、标签 CRUD、按标签筛选
- [x] 分类（收藏夹）平级管理，归属创建者
- [x] 评论发表、回复、审核、批量删除 / 批量审核
- [x] 站内通知：评论发表 / 回复自动通知作者
- [x] Markdown 渲染（CommonMark + GFM 表格扩展）

**系统能力**

- [x] Spring Cache + Redis 缓存，可开关（`app.cache.enabled`）
- [x] 业务逻辑方法与中间件实现解耦合，可实现中间件故障时的降级处理
- [x] 文件上传：默认本地磁盘，支持切换 MinIO（S3 兼容对象存储）+ Base64 互转接口，类型白名单校验
- [x] AOP 统一请求日志 + SQL 参数绑定打印 + 敏感字段脱敏
- [x] Flyway 数据库迁移（生产环境）、HikariCP 连接池调优
- [x] OpenAPI / Swagger UI 文档、Actuator + Prometheus 监控
- [x] 开发 / 生产双环境配置隔离，测试环境使用 H2 数据库
- [x] Zustand 全局状态管理（authStore / articleStore / notificationStore）
- [x] 组件职责清晰：UI 展示 ↔ Store 状态 ↔ API 请求，避免 Props 层层透传

**移动端与 PWA**

- [x] 响应式布局：`< 768px` 自动切换移动端外壳（顶部栏 + 底部 Tab + 安全区），桌面端体验保持不变
- [x] 移动端首页信息流、搜索、通知中心、文章详情、写作、私信、个人中心适配，支持无限滚动、关键词高亮、阅读进度、分享与图片全屏预览
- [x] 移动端写作支持本地草稿自动保存与恢复，图片上传前客户端压缩
- [x] PWA：manifest + Service Worker（仅生产环境注册，缓存静态资源，不拦截 `/api`），支持添加到主屏幕
- [x] 新增路由 `/search`、`/notifications`；管理后台不做移动端适配，窄屏提示使用电脑访问

---

## 🛠 技术栈

| 类别      | 技术                                                             |
|---------|----------------------------------------------------------------|
| 语言 / 框架 | Java 21、Spring Boot 4.1.1                                      |
| 持久层     | Spring Data JPA (Hibernate 6)、Flyway                           |
| 数据库     | MySQL 9.7（dev/prod）、H2（测试）、Redis（缓存）、MinIO（对象存储）|
| 安全      | Spring Security、Nimbus JOSE+JWT 10.11.1、BCrypt                  |
| 中间件     | Flyway、HikariCP、Actuator、Prometheus、ElasticSearch              |
| 接口文档    | springdoc-openapi 3.1.1（Swagger UI）                            |
| 前端模板    | React 19 + TypeScript 5.7 + Vite 6 + Zustand + PWA（Service Worker） |
| 其他      | Lombok、AOP、Actuator、CommonMark、commons-lang3、MinIO SDK 8.6.0 |
| 测试      | JUnit 5、Mockito、AssertJ、Spring Boot Test、Vitest、Testing Library |

---

## 🚀 快速开始

### 前置要求

| 依赖      | 版本 |
|---------|---|
| JDK     | 21 |
| Maven   | 3.9+ |
| MySQL   | 8.0+ |
| Redis   | 6.0+（Docker 亦可） |
| Node.js | 20.0+ |
| npm     | 10+（随 Node 22 内置） |
| React   | 19 |
| ElasticSearch | 9.4.5 |


### 1. 克隆项目
```bash
git clone https://github.com/linzichengcsu/My-Personal-Blogger.git
cd My-Personal-Blogger
```
### 2. 创建数据库
```sql
CREATE DATABASE csulzc_blogdb_dev CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
```

### 3.配置环境变量（推荐）
开发环境默认配置在 `src/main/resources/application-dev.yml` 中，可优先使用环境变量覆盖：
```bash
export SPRING_DATASOURCE_URL=jdbc:mysql://localhost:3306/csulzc_blogdb_dev?useSSL=false&serverTimezone=UTC
export SPRING_DATASOURCE_USERNAME=root
export SPRING_DATASOURCE_PASSWORD=123456
export SPRING_REDIS_HOST=localhost
export SPRING_REDIS_PORT=6379
```

### 4. 运行项目
```bash
mvn spring-boot:run
```

### 5. 启动前端React项目
```bash
cd frontend
npm install
npm run typecheck
npm run test:run
npm run build
npm run dev
```

### 6. 验证

| 地址 | 说明                     |
|---|------------------------|
| `http://localhost:8080/swagger-ui.html` | Swagger UI             |
| `http://localhost:8080/v3/api-docs` | OpenAPI JSON           |
| `http://localhost:8080/actuator/health` | 健康检查                   |
| `openapi.yaml` | 项目根目录离线 API 文档（将会定期同步） |

### 7. 补充：Docker启动（如需在本地建镜像、跑容器、做压测）
```bash
cd deploy
docker compose build
docker compose up -d
docker compose ps
docker compose logs -f --tail 30
docker compose down
```

---

## ⚙️ 配置说明

### 双环境对比

| 项目 | dev | prod |
|---|---|---|
| 数据库 | `csulzc_blogdb_dev`，`ddl-auto: update` | `csulzc_blogdb_prod`，`ddl-auto: validate` |
| Flyway | 关闭 | 开启（`baseline-on-migrate: true`） |
| SQL 日志 | 打印 + 参数绑定 | 关闭 |
| 连接池 | 默认 | HikariCP 20 连接 + 泄漏检测 |
| JWT 有效期 | 24h / 刷新 7d | 1h / 刷新 1d |
| 缓存 | Spring Cache + Redis | 同左 + Hibernate 二级缓存 |
| 监控 | — | Actuator + Prometheus |
| 文件目录 | `./uploads` | `/var/www/uploads` |

> 注意：
> - 生产环境请务必修改 `application-prod.yml` 中的数据库账号密码，并开启 Flyway 迁移。
> - 测试环境默认使用 H2 数据库。
> - 请勿使用真实姓名、电话、地址等作为测试数据，可使用随机数据生成工具生成，或“宋江”“卢俊义”等熟知的虚构人物。
> - 开发环境默认使用 MySQL，可修改 `application-dev.yml` 中的数据库配置。
> - 请务必确认`./uploads`目录存在且具有写权限。
> - 敏感字段请勿明文存储，可在开发环境下创建.env文件并将其加入.gitignore中。
> - 生产和开发环境中禁止使用默认账号密码。

### 核心环境变量

| 变量 | 说明 | 默认值 |
|---|---|---|
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis 连接 | localhost / 6379 / 空 |
| `JWT_SECRET` | JWT 签名密钥（≥32 字符） | dev 内置占位值 |
| `DB_USERNAME` / `DB_PASSWORD` | 生产库账号 | root / change-me-in-production |

---

## 📖 API 文档

完整接口定义见项目根目录 [openapi.yaml](openapi.yaml)，主要模块：

| 模块 | 前缀 | 说明 |
|---|---|---|
| 用户 | `/api/users` | 注册、登录、刷新、`/me` 个人中心、关注 / 粉丝、用户管理（部分 ADMIN） |
| 文章 | `/api/articles` | CRUD、发布 / 归档、搜索、批量操作、点赞 / 浏览 |
| 标签 | `/api/tags` | 标签 CRUD、公开浏览、文章标签关联 |
| 分类 | `/api/categories` | 分类 CRUD |
| 评论 | `/api/comments` | 评论 / 回复、审核、批量操作 |
| 私信 | `/api/messages` | 会话列表、发送私信、同步私信记录（需登录） |
| 通知 | `/api/notifications` | 未读数、列表、标记已读 |
| 文件 | `/api/files` | 上传、Base64 转换、本地 / MinIO 双存储 |
| 管理端 | `/api/admin` | 看板统计（ADMIN） |

统一响应结构为 `Result<T>`（`api.response.Result`），错误由全局异常处理器统一转换为标准格式。

---

## 🧪 测试

项目已覆盖Entity、Repository、Service、Controller、Security五层测试，并新增**接口自动化集成测试**：
- 测试环境使用 H2（`MODE=MySQL`）+ 独立配置 `application-test.properties`
- 测试代码位于 `src/test/java/csulzc/My_Personal_Blogger/`

### 接口自动化测试（端到端 HTTP 层）

`ApiIntegrationTest`（`src/test/java/csulzc/My_Personal_Blogger/ApiIntegrationTest.java`）基于
`@SpringBootTest(webEnvironment = RANDOM_PORT)` + `TestRestTemplate`，走真实的安全过滤器链（JWT 鉴权），
覆盖用户注册/登录/刷新令牌、管理员权限、分类/文章/评论 CRUD 等核心业务流程，且已针对鉴权与业务规则做状态断言。

运行方式（`test` Profile，使用 H2，无需本地 MySQL / Redis）：

```bash
mvn -Dtest=ApiIntegrationTest test
```

接入 CI：任意 Maven 项目/流水线执行上述命令即可；也可按需拆分到 `integration-test` 阶段，或扩展为按模块的多个测试类。
运行前提与项目一致：JDK 21 + Maven。

### 前端单元测试（Vitest + Testing Library）

前端使用 **Vitest**（jsdom 环境）+ **@testing-library/react**，测试代码位于 `frontend/src/__tests__/`，覆盖：

- 工具函数与路由常量（`utils.ts`、`constants/routes.ts`）
- 请求层（Token 存取、`Result` / `ApiResponse` 解包、401 静默刷新与重放）
- API 客户端（认证、文章、用户、文件上传）
- 登录态上下文（`AuthContext` 的恢复、登录、登出、管理员判定）
- 组件渲染（`ArticleCard`、`MarkdownView`、`SiteLayout` 导航与搜索交互）

```bash
cd frontend
npm run test:run        # 单次运行
npm run test            # 监听模式
npm run test:coverage   # 运行并生成覆盖率报告（coverage/）
```

前端 CI（`.github/workflows/frontend-test.yml`）在 typecheck 后自动执行 `npm run test:run`。

---

## 📂 后端结构
```
src/main/java/csulzc/My_Personal_Blogger\
├── api/ # DTO（article/category/comment/user/dashboard）+ 统一响应与全局异常\
├── aspect/ # AOP 请求日志切面（含敏感脱敏） \
├── config/ # 安全、CORS、Redis、JWT、OpenAPI、文件存储、管理员初始化\
├── controller/ # REST 控制器（users/follows/messages/articles/categories/comments/files/admin） \
├── domain/entity/ # JPA 实体（User/Article/Category/Comment/Admin + BaseEntity）\
├── repository/ # Spring Data JPA 仓储层 \
├── search/ # ElasticSearch 索引层 \
├── security/ # JWT 过滤器与令牌、密码校验、来源解析、安全上下文工具 \
└── service/ # 业务逻辑层
```

## 📂 前端结构
```
frontend\
├── public/                   # PWA manifest、Service Worker、图标与 favicon
├── src\
│   ├── api/                  # 与后端的数据接口层
│   ├── components/           # 通用 UI 组件层（mobile/ 下为移动端专用组件）
│   ├── constants/            # 全站路由路径与状态常量
│   ├── hooks/                # 断点、无限滚动、通用请求等 Hook
│   ├── layouts/              # MobileLayout 移动端外壳
│   ├── lib/                  # 浏览器端工具（图片压缩等）
│   ├── pages/                # 页面（mobile/ 下为移动端页面变体）
│   ├── stores/               # Zustand 全局状态
│   ├── styles/               # mobile.css 移动端设计令牌与样式
│   ├── types/                # 基本数据结构
├── vite.config.ts            # 开发代理 /api → http://localhost:8080，并配置 '@' 别名
├── tsconfig.json             # 严格模式 + '@/*' 路径映射
└── package.json
```

## 🚢 生产部署要点

1. **数据库**：先由 Flyway 执行 `V1__create_production_schema.sql` 和 `V2__create_production_indexes.sql` 迁移（生产索引）。
2. **密钥**：务必通过 `JWT_SECRET` 注入强密钥，长度 ≥ 32 字符。
3. **TLS**：prod 数据源已启用 SSL 校验，请确保 MySQL 开启 SSL。
4. **日志**：自动滚动写入 `/var/log/blog/application.log`，Tomcat 访问日志同目录。
5. **监控**：`/actuator/prometheus` 可直接对接 Prometheus + Grafana。
6. **资源目录**：确认 `/var/www/uploads` 存在且应用有写权限。
7. **准生产 / 灰度环境**：当前稳定版本 v1.2.0 已部署在 VMware 中的 Ubuntu Server 26.04 LTS 虚拟机（Docker Compose 编排），通过 Cloudflare Tunnel 对外提供服务，灰度测试域名 `https://blog.bardblog.top`；完整虚拟机与域名化步骤见 [docs/ubuntu-vmware-deployment-manual.md](docs/ubuntu-vmware-deployment-manual.md)。v1.3.0 发布后将继续部署到该虚拟机进行灰度验证。

## 📅 开发日志

- 3月2日：项目创建
- 3月8日：Entity 层完成并测试通过
- 3月16日：Repository 层完成并测试通过
- 3月21日：DTO 模块完成
- 3月23日：引入 Qoder AI 辅助编程
- 3月28日：Service 层初步编码完成，采取了与Redis、ElasticSearch等中间件解耦合的设计策略
- 4月5日：Service 层全部测试通过
- 4月19日：RESTful API 与计算机网络基础学习、Controller 层开发完成并测试通过
- 4月29日：部署 MySQL、JWT、OpenAPI 组件，引入文件系统，后端功能初步完善
- 5月10日：各业务 API 测试通过
- 5月21日：引入管理员功能
- 5月29日：支持 Base64 文件编码，提供文件与 Base64 互转 API
- 6月17日：增强认证逻辑，引入 JWT 与 BCrypt 密码学组件
- 6月30日：鲁棒性补强
- 7月4日：生产环境配置完成，部署数据库索引
- 7月22日：显式编写 openapi.yaml，进入 Apifox 联调准备阶段
- 8月15日：开始用户与鉴权部分联调，按实际业务增补 API
- 9月2日：用户业务接口测试完成（管理员接口由于不对外暴露，将在日后逐步测试）
- 9月14日：React简易前端页面开发完成
- 9月20日：Spring Boot大版本更新到4.1.1
- 9月22日：在GitHub Action中添加基于前后端自动化测试的CI流水线
- 10月10日：进行了全面的慢SQL排查与优化，系统响应速度提升明显
- 10月15日：完成了项目主体的Docker镜像部署和容器化，确保了项目的一致性和可移植性
- 11月3日：补齐社区文档（CODE_OF_CONDUCT / SECURITY / CONTRIBUTING）、配置分支保护规则与安全扫描（Dependabot + Secret scanning），加固开发环境 JWT 密钥配置，正式发布 v1.0.0
- 12月19日：新增关注 / 粉丝与站内私信功能，发布 v1.2.0
- 12月23日：补充 Ubuntu Server 26.04 LTS 虚拟机部署手册，将灰度测试域名 `https://blog.bardblog.top` 加入后端可信来源
- 12月24日：完成移动端 H5 与 PWA 基础能力适配
- 12月28日：v1.2.0 在虚拟机完成准生产部署，整理 v1.3.0 发布内容

## 🐞 已知问题及解决规划

| 问题              | 现状与影响                              | 解决规划 | 优先级 |
|-----------------|------------------------------------|---|---|
| 文件存储绑定本地磁盘（已解决）      | 单机存储，不利于水平扩展与备份                    | 抽象存储接口（当前本地实现），预留对象存储（OSS/S3）切换 | P3 |
| 状态管理问题（已解决） | 数据在前端的状态管理问题，导致前端出现较多的业务逻辑缺陷（如已删除或已归档的文章仍能显示在首页）| 经排查，实际为缓存驱逐策略错误导致，已修复| P1 |
| 并发虚拟用户线程数（VUS）瓶颈 | VUS 达到 100 时，系统响应时间增加趋势遇到拐点，导致系统性能下降 | 优化并发处理逻辑，引入异步处理机制（如Kafka）等 | P2 |


---

## 📄 License

[MIT](LICENSE)

## 声明
- 部分Agent Skill脚本来自知名开源库[InterviewGuide](https://github.com/Snailclimb/interview-guide)
- 前端Component层使用了Ant Design等成熟的开源设计框架，确保了跨平台的用户体验
- 引入了 MRSQLGen 微服务（FSE 2026 论文[《Validating-LLM-Generated-SQL-Queries-Through-Metamorphic-Prompting》](https://conf.researchr.org/details/fse-2026/fse-2026-research-papers/52/Validating-LLM-Generated-SQL-Queries-Through-Metamorphic-Prompting)的复现），用于生成SQL语句，支持动态参数绑定，确保了SQL语句的安全性和效率
- 域名服务由阿里巴巴平台提供，灰度测试阶段的代理服务由Cloudflare Tunnel提供，维护者仅负责项目主体的开发与维护，不对域名服务与代理服务的质量负责
- 本项目维护者明确且公开地反对 Anthropic 限制公众使用其大模型开展独立预训练研究，并对疑似相关研究暗中降级的做法。这是个人道德与社会立场声明，**不是对 MIT 协议任何条款的修改、限制或收回**；MIT 授予的权利对所有人（包括 Anthropic 及其关联方）依然完整有效。不过中国有句古话，维护者想要分享给大家：**”土广不足以为安，人众不足以为强。若土广者安，人众者强，则桀纣之后将存。“**