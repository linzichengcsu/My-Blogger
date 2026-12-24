/**
 * 全站路由路径常量。
 * 页面/组件一律引用此处，禁止硬编码路径字符串。
 *
 * 含主键的路径统一使用后端签发的 publicId（不可枚举的随机串），
 * 地址栏不暴露自增 ID；对应页面再用 publicId 调后端公开查询接口。
 */
export const ROUTES = {
  home: '/',
  search: '/search',
  notifications: '/notifications',
  login: '/login',
  register: '/register',
  forgotPassword: '/forgot-password',
  article: (publicId: string) => `/articles/${publicId}`,
  user: (publicId: string) => `/u/${publicId}`,
  messages: '/messages',
  message: (publicId: string) => `/messages/${publicId}`,
  profile: '/profile',
  write: '/write',
  edit: (publicId: string) => `/edit/${publicId}`,
  admin: '/admin',
  adminDashboard: '/admin/dashboard',
  adminArticles: '/admin/articles',
  adminCategories: '/admin/categories',
  adminComments: '/admin/comments',
  adminUsers: '/admin/users',
} as const
