# 行吟博客移动端 UI 设计与配套实现说明

> 对应规划：`docs/mobile-development-plan.md`
> 适用版本：前端 v1.2.x（React 19 + TypeScript + Vite 6 + Ant Design 5）
> 范围：响应式 H5 + PWA 基础能力；管理后台不做移动端适配。

---

## 一、方案与边界

采用规划中的**路线 A + B 的第一步**：

- 在现有 React 工程内增加移动端布局、组件和页面变体，复用 `api / types / stores / hooks`，不新建独立客户端，不维护两套业务逻辑。
- 手机（< 768px）使用 `MobileLayout`（顶部栏 + 底部 Tab + 安全区）；平板与桌面继续使用原有 `SiteLayout`，桌面端体验不变。
- 新增 `SearchPage`、`NotificationsPage` 两个移动端主要入口；其余页面通过断点与组件变体适配。
- PWA 采用“可安装 + 首页壳离线兜底 + 静态资源缓存”，**不缓存 `/api`**，暂不实现推送、离线写作、管理后台移动化。

桌面/移动切换唯一入口：`frontend/src/components/ResponsiveLayout.tsx`。

---

## 二、信息架构

### 2.1 移动端底部 Tab

| Tab | 路径 | 说明 |
|---|---|---|
| 首页 | `/` | 单列信息流、无限滚动 |
| 搜索 | `/search` | 搜索历史、关键词高亮、结果无限滚动 |
| 写文章 | `/write` | 未登录由 `RequireAuth` 带 `from` 跳转登录 |
| 通知 | `/notifications` | 独立通知中心，替代桌面 Popover |
| 我的 | `/profile` | 未登录跳转登录，登录后回到个人中心 |

底部 Tab 在以下页面隐藏，避免与页面级操作栏叠加：

- 文章详情 `/articles/:id`（页面底部操作栏：点赞 / 评论 / 分享）
- 写作与编辑 `/write`、`/edit/:id`（底部操作栏：存草稿或保存修改 / 发布）
- 私信 `/messages*`
- 登录 / 注册 / 找回密码
- 管理后台 `/admin*`

### 2.2 路由变化

| 路径 | 说明 |
|---|---|
| `/search` | 新增，移动端搜索 Tab 与全站可用 |
| `/notifications` | 新增，需登录 |
| 其余路径 | 与桌面端共用，分享链接保持一致 |

### 2.3 登录后返回原页面

- `RequireAuth` 跳转登录时携带 `state.from = pathname + search`。
- 登录 / 注册成功后回到该站内路径；仅允许以 `/` 开头且不以 `//` 开头的地址。
- 401 刷新失败时同样记录当前地址，避免丢失文章参数。

---

## 三、设计令牌

统一定义在 `frontend/src/styles/mobile.css`：

| 类别 | 令牌 / 规则 | 值 |
|---|---|---|
| 主色 | `--app-primary` | `#fa541c` |
| 主色浅底 | `--app-primary-soft` | `#fff2ed` |
| 正文色 | `--app-text` | `#1f1f1f` |
| 次要文字 | `--app-text-secondary` | `#8c8c8c` |
| 页面底色 | `--app-bg` | `#f5f5f5` |
| 页面留白 | `--mobile-gutter` | `16px` |
| 顶部栏 | `--mobile-header-h` | `52px` + 顶部安全区 |
| 底部 Tab | `--mobile-tabbar-h` | `56px` + 底部安全区 |
| 底部操作栏 | `--mobile-actionbar-h` | `56px` + 底部安全区 |
| 卡片圆角 | `.mobile-article-card` / `.mobile-card` | `12px` |
| 卡片内边距 | feed 卡片 | `14px` |
| 正文排版 | `.markdown-body`（移动端） | `16px / 1.8` |
| 标题 | 文章详情 | `22px / 1.4`，信息流标题两行截断 |
| 触摸目标 | 底部 Tab、顶部按钮、操作栏 | `≥ 44px` |
| 安全区 | `env(safe-area-inset-*)` | 顶部 / 底部 / 左右 |
| 视口高度 | `100dvh`（回退 `100vh`） | 动态视口 |
| 图片比例 | 信息流与文章头图 | `16 / 9`，`object-fit: cover` |
| 输入字号 | 移动端输入框 | 最小 `16px`，避免 iOS 聚焦放大 |

### 断点

| 断点 | 范围 | 布局 |
|---|---|---|
| xs | < 576px | 单列 + 底部 Tab |
| sm | 576–767px | 单列加宽 |
| md | 768–1023px | 桌面外壳 / 窄侧栏 |
| lg+ | ≥ 1024px | 现有桌面布局 |

断点入口：`frontend/src/hooks/useBreakpoint.ts`，`useIsMobile()` 对应 `< 768px`。

---

## 四、页面设计

| 页面 | 移动端设计 |
|---|---|
| 首页 | 渐变欢迎区 + 搜索胶囊；热门收藏夹横向 chips；单列卡片；无限滚动；骨架屏、失败重试、到底提示 |
| 搜索 | 大号搜索框；本地搜索历史（最多 10 条）；关键词高亮；结果无限滚动；空态与失败重试 |
| 文章详情 | 标题 22px；作者信息直接跳转主页（桌面端保留 Popover）；16:9 封面；Markdown 代码块 / 表格横向滚动；图片点击全屏预览；顶部阅读进度条；底部点赞 / 评论 / 分享操作栏 |
| 评论 | 保留登录引导；登录后评论输入区可被底部“评论”按钮滚动定位并聚焦；分页在移动端使用 simple 模式 |
| 登录 / 注册 / 找回密码 | 全宽卡片；邮箱 / 密码输入类型与自动填充；密码可见切换（antd 默认）；`interactive-widget=resizes-content` 辅助键盘避让 |
| 个人中心 | 资料卡 + 退出登录；Tab 横向滚动；我的文章在移动端改为紧凑卡片，操作按钮换行；收藏夹搜索移入卡片内；分页 simple 模式 |
| 用户主页 | 资料卡纵向堆叠；关注 / 私信按钮等宽；私信在当前标签页打开；文章使用移动端卡片 |
| 通知中心 | 独立页面；未读高亮；全部已读 / 刷新；单条已读；删除（确认）；加载更多；点击按类型跳转文章 / 用户 / 私信 |
| 写文章 | 编辑 / 预览切换（非双栏）；标题、摘要、收藏夹、标签、状态、封面纵向排布；底部固定“存草稿 / 发布”；新建文章本地草稿自动保存（800ms 防抖）与恢复 / 丢弃提示 |
| 私信 | 单列主从切换：未选会话显示会话列表，选中后显示聊天；消息区独立滚动；输入区在移动端 sticky；新消息只滚动消息容器 |
| 管理后台 | 不改造；窄屏给出“请使用电脑浏览器访问”的提示 |

---

## 五、组件与文件

| 文件 | 职责 |
|---|---|
| `frontend/src/layouts/MobileLayout.tsx` | 顶部栏、底部 Tab、安全区、离线提示、通知轮询、阅读进度、返回位置恢复 |
| `frontend/src/components/ResponsiveLayout.tsx` | 按断点切换移动 / 桌面外壳 |
| `frontend/src/components/mobile/MobileArticleCard.tsx` | 移动端信息流卡片，封面懒加载、两行截断、关键词高亮 |
| `frontend/src/components/mobile/ShareButton.tsx` | Web Share API，失败或不可用时复制链接 |
| `frontend/src/components/mobile/ReadingProgress.tsx` | 文章阅读进度条 |
| `frontend/src/components/MarkdownView.tsx` | Markdown 正文 + 图片全屏预览（Esc / 点击空白关闭） |
| `frontend/src/components/HighlightText.tsx` | 搜索关键词高亮，自动转义正则 |
| `frontend/src/pages/mobile/MobileHomePage.tsx` | 移动端首页 |
| `frontend/src/pages/SearchPage.tsx` | 搜索页 |
| `frontend/src/pages/NotificationsPage.tsx` | 通知中心 |
| `frontend/src/pages/HomePageDesktop.tsx` | 原桌面首页主体（从 `HomePage.tsx` 拆出） |
| `frontend/src/hooks/useBreakpoint.ts` | 断点判断 |
| `frontend/src/hooks/useInfiniteArticles.ts` | 分页接口累积为无限滚动 |
| `frontend/src/hooks/useInfiniteScroll.ts` | IntersectionObserver 哨兵 |
| `frontend/src/hooks/useOnlineStatus.ts` | 在线 / 离线状态 |
| `frontend/src/hooks/useNotificationPolling.ts` | 移动端未读数 60 秒轮询 |
| `frontend/src/lib/image.ts` | 客户端图片压缩（最长边限制 + JPEG 重编码） |
| `frontend/src/styles/mobile.css` | 移动端全局样式与设计令牌 |

---

## 六、关键交互

### 6.1 信息流与搜索

- 列表沿用现有 `GET /api/articles` 与 `GET /api/articles/search` 的 `page / size` 分页，不新增后端接口。
- 滚动进入底部 240px 触发下一页；同时保留“继续上滑加载更多 / 点击重试”文字，避免依赖 observe 能力。
- 卡片统一封面 16:9、标题两行、摘要两行，减少加载前后的布局抖动。
- 搜索历史存于 `localStorage`，键名 `blog.search.history`。

### 6.2 阅读与分享

- 分享优先 `navigator.share`，取消分享不提示；不可用时复制绝对地址。
- 图片预览通过事件委托接管 Markdown 内 `<img>`，不改变 Markdown 渲染结构。
- 返回位置按历史条目 `location.key` 记录在内存；POP 返回时等待内容高度足够（最多约 2 秒）后恢复。
- 浏览数仍只在登录后上报（沿用现有后端限制）；未登录不发送 `view` 请求。

### 6.3 写作与草稿

- 新建文章草稿保存在 `localStorage` 的 `blog.article.local_draft`，输入 800ms 后自动保存。
- 进入写作页检测到草稿时，顶部给出“恢复 / 丢弃”提示，不弹遮罩；未处理前不覆盖草稿。
- 编辑已有文章不使用本地草稿，避免覆盖服务器版本。
- 保存 / 发布成功后清除本地草稿。
- 封面上传前压缩到最长边 1920px，头像压缩到 1024px；GIF / SVG 和小于 500KB 的文件不处理。

### 6.4 通知与登录态

- 移动端通知轮询在 `MobileLayout` 中统一进行，未登录不请求。
- 通知详情独立成页，做法是分页加载；删除 / 全部已读后同步通知 store 与未读数。
- 未登录时通知 Tab 不展示历史未读数，避免退出登录后徽标残留。

---

## 七、PWA 与发布

### 7.1 文件

| 文件 | 说明 |
|---|---|
| `frontend/public/manifest.webmanifest` | 应用名称、图标、主题色、快捷方式 |
| `frontend/public/icons/*` | 192 / 512 / maskable / apple-touch 图标 |
| `frontend/public/favicon.ico`、`favicon.svg` | 浏览器图标 |
| `frontend/public/sw.js` | Service Worker |
| `frontend/src/main.tsx` | 仅生产环境 + 安全上下文注册 SW |

图标由 `frontend/scripts/generate-pwa-icons.py` 生成（依赖 Pillow），可重复执行。

### 7.2 缓存策略

| 请求 | 策略 |
|---|---|
| 页面导航 | 网络优先；失败回退到缓存的 `index.html` |
| `/assets/*`（带 hash） | 缓存优先，长期有效 |
| 图标 / manifest / 图片等 | stale-while-revalidate |
| `/api/*` | 不拦截，始终走网络，不缓存登录态与隐私数据 |
| 非 GET / 跨域 | 不拦截 |

发布时若需强制清空旧缓存，递增 `sw.js` 中的 `CACHE_VERSION`。

### 7.3 Nginx（`deploy/frontend/nginx.conf`）

已补充：

- `/index.html`：`no-cache, no-store, must-revalidate`
- `/sw.js`：`no-cache, no-store, must-revalidate` + `Service-Worker-Allowed: /`
- `/manifest.webmanifest`：`application/manifest+json`，短缓存
- `/assets/*`：`public, max-age=31536000, immutable`
- `/icons/*`：30 天缓存
- SPA history 回退与 `/api` 反向代理保持不变

### 7.4 Cloudflare 注意事项

1. 部署后执行前端镜像重建 / `npm run build`，并**清理 Cloudflare 对 `/`、`/index.html`、`/sw.js` 的缓存**。
2. 如配置了 “Cache Everything” 规则，请为 `/index.html`、`/sw.js`、`/api/*` 设置 Bypass；`/assets/*` 可保留长缓存。
3. PWA 安装与 Service Worker 要求 HTTPS；已有域名 HTTPS 继续生效。
4. 建议开启 Brotli 与 HTTP/2 或 HTTP/3（Cloudflare 侧通常已默认开启）。
5. 发布后如发现部分用户仍看到旧版本，优先检查 `/sw.js` 响应头与 Cloudflare 缓存规则。

### 7.5 构建验证

在 `frontend/` 执行：

```bash
npm run typecheck
npm run test:run
npm run build
```

当前构建产物中首屏入口 JS gzip 约 337KB，其中 Ant Design 公共部分占主要体积；已通过路由懒加载避免管理后台、Markdown 渲染等进入首屏。规划中 300KB 的目标仍有少量差距，后续可评估移动端按需引入或更轻量的组件层。

---

## 八、验证记录

已在 Windows + Edge（设备模拟）环境下按 390×844 验证：

| 页面 | 检查项 | 结果 |
|---|---|---|
| 首页 | 无横向滚动、5 个 Tab、封面懒加载、无限滚动 | 通过 |
| 搜索 | 关键词高亮、结果卡片、无横向滚动 | 通过 |
| 文章详情 | 底部操作栏、16:9 封面、代码块横向滚动、阅读进度 | 通过 |
| 登录 | 全宽表单、输入类型、返回按钮 | 通过 |
| 用户主页 | 资料卡纵向、移动端文章卡片、底部 Tab | 通过 |
| 通知中心 | 未读高亮、全部已读、删除、未读徽标 | 通过 |
| 个人中心 | 退出登录、Tab、我的文章移动端卡片 | 通过 |
| 写文章 | 底部存草稿 / 发布、编辑预览切换、本地草稿提示 | 通过 |
| 私信 | 单列列表 / 聊天切换、消息滚动 | 通过 |

自动化测试新增：断点 Hook、移动端布局、移动端文章卡片、Markdown 图片预览。

### 真机复核建议

- iOS Safari：底部安全区、软键盘、横竖屏切换、添加到主屏幕。
- Android Chrome：下拉刷新与浏览器地址栏收缩后的视口、PWA 安装。
- 微信内置浏览器：分享、图片预览、输入框聚焦。
- 375 / 390 / 414 三档宽度与长文、宽表格、大图场景。

---

## 九、界面预览

以下截图来自 390×844 设备模拟环境（演示数据，非生产内容），用于核对布局、间距与安全区：

| 首页 | 文章详情 |
|---|---|
| ![移动端首页](assets/mobile/home.png) | ![移动端文章详情](assets/mobile/article.png) |

| 通知中心 | 写文章 |
|---|---|
| ![移动端通知中心](assets/mobile/notifications.png) | ![移动端写作页](assets/mobile/write.png) |

| 个人中心 |
|---|
| ![移动端个人中心](assets/mobile/profile.png) |

## 十、后续可选项

- 通知 SSE / WebSocket 或 Web Push。
- 离线阅读与离线写作（需要 IndexedDB 与冲突策略）。
- 图片多尺寸缩略图（需后端 / 对象存储侧配合）。
- 更轻量的移动端组件层，继续压低首屏 JS。
- 我的评论、深色模式、字体大小调节、文章目录。
