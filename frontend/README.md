# 个人博客系统前端 · Model 层框架

基于后端 `openapi.yaml`（v1.2.0）生成的 React + TypeScript 数据模型层与 API 客户端。
遵循 `skills/frontend.md` 目录约定：API 客户端位于 `src/api/`，共享类型位于 `src/types/`。

## 目录结构

```
frontend\
├── public/                   # PWA manifest、Service Worker、图标、favicon
├── scripts/                  # generate-pwa-icons.py（依赖 Pillow）
├── src\
│   ├── api/                  # 与后端的数据接口层
│   ├── components/           # 通用 UI 组件
│   │   └── mobile/           # 移动端专用组件（信息流卡片、分享、阅读进度）
│   ├── constants/            # 路由、状态、通知元信息
│   ├── hooks/                # 断点、无限滚动、通用请求等 Hook
│   ├── layouts/              # MobileLayout（桌面外壳仍在 components/SiteLayout.tsx）
│   ├── lib/                  # 浏览器端工具（图片压缩）
│   ├── pages/                # 页面（mobile/ 下为移动端页面变体）
│   ├── stores/               # Zustand 全局状态
│   ├── styles/               # mobile.css（移动端设计令牌与全局样式）
│   ├── types/                # 基本数据结构
│   └── test/                 # Vitest 测试初始化
├── vite.config.ts            # 开发代理 /api → http://localhost:8080，'@' 别名
├── vitest.config.ts          # 单元测试配置
├── tsconfig.json             # 严格模式 + '@/*' 路径映射
└── package.json
```

## 核心设计

### 1. 响应解包（request.ts）

后端接口返回 `Result<T> = { data, message, code }`（成功 code=200），
看板接口返回 `ApiResponse<T> = { success, message, data, ... }`。
`http.get/post/put/del` 会自动解包，**页面拿到的是业务数据而非包装体**：

```ts
import { getArticleList } from '@/api'          // 或相对导入 './api'

// 返回 Promise<PageResponse<ArticleListItemDTO>>，失败时抛 ApiError
const { content, totalElements } = await getArticleList({ page: 0, size: 10 })
```

错误统一为 `ApiError`（含 `message`、业务 `code`、HTTP `status`）：

```ts
import { ApiError } from '@/api/request'
try {
  await login({ username, password })
} catch (e) {
  if (e instanceof ApiError) console.error(e.message, e.code)
}
```

### 2. 登录态与 401 静默刷新

- 登录成功后 `login()` 自动将 `accessToken/refreshToken` 存入 localStorage；
- 请求拦截器自动附加 `Authorization: Bearer <token>`；
- 响应遇到 401 时，自动用 refreshToken 调用 `/users/refresh` 换新 token 并**重放原请求**（并发请求会排队等待），刷新失败则清理登录态并触发登出回调：

```ts
import { setUnauthorizedHandler } from '@/api/request'

// 在应用入口注册：跳转登录页等
setUnauthorizedHandler(() => {
  window.location.href = '/login'
})
```

### 3. 分页参数

后端 `PageRequestDTO` 以扁平 query 接收（`@ModelAttribute`），
与 openapi 中 `pageRequest: $ref` 的写法等价：

```
GET /api/articles?page=0&size=10&sortBy=createdAt&sortDirection=desc
```

注意：只有**文章模块**使用 `PageRequestDTO`（支持 `page/size/sortBy/sortDirection`）；
用户、分类、评论模块由 `@RequestParam` 逐个声明，仅支持 `page/size/sortBy`，
多传 `sortDirection` 不会报错但也不会生效。

### 4. 路径别名与认证要求

`@/` 别名已在 `tsconfig.json`（`paths`）与 `vite.config.ts`（`resolve.alias`）中同步配置，
可直接使用 `@/api`、`@/types`（相对导入同样可用）：

```ts
import { getArticleList } from '@/api'
import type { ArticleListItemDTO } from '@/types'
```

接口的认证要求与后端 `SecurityConfig` 保持一致，各函数的 JSDoc 中已逐条标注：

| 接口范围 | 认证要求 |
| --- | --- |
| `POST /api/users/register`、`/login`、`/refresh` | 公开 |
| `GET /api/articles/**`、`GET /api/users/{id}/profile`、`GET /api/users/username/{name}` | 公开 |
| `GET /api/users/**` 中带 `@PreAuthorize` 的接口（详情 / 活动 / 列表 / 搜索 / 统计） | ADMIN |
| 文章写操作（含 `POST /{id}/view`、`POST /{id}/like`、批量操作） | 需登录 |
| `/api/categories/**`、`/api/comments/**`、文件上传下载删除 | 需登录 |
| `/api/admin/**`（含看板统计，返回 `ApiResponse<T>`） | ADMIN |

> 后端 `GET /api/files/**` 在 `SecurityConfig` 中放行，但 `FileController` 方法级
> `@PreAuthorize("isAuthenticated()")` 仍要求登录，因此下载文件同样需要 Token。

## 页面中使用示例

```tsx
import { useEffect, useState } from 'react'
import { getArticleList, viewArticle } from './api'
import type { ArticleListItemDTO } from './types'

export default function ArticleListPage() {
  const [articles, setArticles] = useState<ArticleListItemDTO[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    getArticleList({ page: 0, size: 10 })
      .then((res) => setArticles(res.content))
      .finally(() => setLoading(false))
  }, [])

  // ...
}
```

## 移动端与 PWA

- 断点：`< 768px` 使用 `layouts/MobileLayout.tsx`，其余宽度沿用 `components/SiteLayout.tsx`，由 `components/ResponsiveLayout.tsx` 切换。
- 移动端主要入口：底部 Tab 为 首页 / 搜索 / 写文章 / 通知 / 我的；新增路由 `/search`、`/notifications`。
- 设计规范与实现说明：`../docs/mobile-ui-design-spec.md`，规划原文：`../docs/mobile-development-plan.md`。
- PWA：`public/manifest.webmanifest` + `public/sw.js`；Service Worker 仅生产环境注册，不拦截 `/api`。图标可用 `python scripts/generate-pwa-icons.py` 重新生成。
- 发布后请按 Nginx / Cloudflare 的缓存约定清理 `/index.html` 与 `/sw.js` 缓存。
- 桌面端关键路径保持不变；管理后台不做移动端适配，窄屏仅提示使用电脑访问。

## 环境与验证

| 用途 | 命令 |
| --- | --- |
| 安装依赖 | `cd frontend && npm install` |
| 类型检查 | `cd frontend && npm run typecheck` |
| 单元测试 | `cd frontend && npm run test:run` |
| 构建 | `cd frontend && npm run build` |
| 开发启动 | `cd frontend && npm run dev`（5173，代理 /api → localhost:8080） |

> 注意：若沙箱/CI 环境限制 esbuild 的 spawn（`spawn EPERM`），
> 请退出受限环境后在常规终端执行 `npm run build`。

## 后续扩展（页面层）

- 页面组件 → `frontend/src/pages/`
- 可复用组件 → `frontend/src/components/`
- 路由路径常量 → `frontend/src/constants/routes.ts`
- UI 延续 React + TailwindCSS 4 + Ant Design 5，不再引入其他 UI 框架
- 移动端规则统一收敛在 `src/styles/mobile.css` 与 `src/hooks/useBreakpoint.ts`，避免各页面散落媒体查询
