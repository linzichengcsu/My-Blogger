/**
 * React 19 对 antd v5 的兼容补丁，必须在使用 antd 前导入。
 * https://ant.design/docs/react/react-19-cn
 */
import '@ant-design/v5-patch-for-react-19'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import 'dayjs/locale/zh-cn'
import './index.css'
import App from './App'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)

// PWA：仅在生产构建且安全上下文（HTTPS / localhost）注册 Service Worker。
// Vite 开发服务器不启用，避免开发时缓存干扰热更新。
if (import.meta.env.PROD && 'serviceWorker' in navigator && window.isSecureContext) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch((error) => {
      // 注册失败不影响普通 H5 使用
      console.warn('Service Worker 注册失败', error)
    })
  })
}
