import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api', () => ({
  getAccessToken: vi.fn(),
  clearAuthTokens: vi.fn(),
  getMyInfo: vi.fn(),
  login: vi.fn(),
  logout: vi.fn(),
}))

import { getAccessToken, clearAuthTokens, getMyInfo, login, logout } from '@/api'
import { useAuthStore } from '@/stores/authStore'

const mocked = {
  getAccessToken: vi.mocked(getAccessToken),
  clearAuthTokens: vi.mocked(clearAuthTokens),
  getMyInfo: vi.mocked(getMyInfo),
  login: vi.mocked(login),
  logout: vi.mocked(logout),
}

const initialState = {
  user: null,
  loading: true,
  isLoggedIn: false,
  isAdmin: false,
}

beforeEach(() => {
  vi.clearAllMocks()
  useAuthStore.setState(initialState)
})

describe('authStore', () => {
  it('本地无 Token 时保持未登录状态', async () => {
    mocked.getAccessToken.mockReturnValue(null)

    await useAuthStore.getState().init()

    const state = useAuthStore.getState()
    expect(state.loading).toBe(false)
    expect(state.user).toBeNull()
    expect(state.isLoggedIn).toBe(false)
    expect(mocked.getMyInfo).not.toHaveBeenCalled()
  })

  it('本地有 Token 时拉取用户信息并恢复登录态', async () => {
    mocked.getAccessToken.mockReturnValue('token')
    mocked.getMyInfo.mockResolvedValue({ id: 1, displayName: '张三', role: 'USER' })

    await useAuthStore.getState().init()

    const state = useAuthStore.getState()
    expect(state.user?.displayName).toBe('张三')
    expect(state.isLoggedIn).toBe(true)
    expect(state.isAdmin).toBe(false)
    expect(state.loading).toBe(false)
  })

  it('管理员角色 isAdmin 为 true', async () => {
    mocked.getAccessToken.mockReturnValue('token')
    mocked.getMyInfo.mockResolvedValue({ id: 1, displayName: '管理员', role: 'SUPER_ADMIN' })

    await useAuthStore.getState().init()

    expect(useAuthStore.getState().isAdmin).toBe(true)
  })

  it('拉取用户信息失败时清理 Token', async () => {
    mocked.getAccessToken.mockReturnValue('token')
    mocked.getMyInfo.mockRejectedValue(new Error('401'))

    await useAuthStore.getState().init()

    const state = useAuthStore.getState()
    expect(mocked.clearAuthTokens).toHaveBeenCalledTimes(1)
    expect(state.user).toBeNull()
    expect(state.loading).toBe(false)
  })

  it('login 成功后刷新用户信息', async () => {
    mocked.login.mockImplementation(async () => {
      mocked.getAccessToken.mockReturnValue('new-token')
      return { accessToken: 'a', user: { id: 2, displayName: '李四', role: 'USER' } }
    })
    mocked.getMyInfo.mockResolvedValue({ id: 2, displayName: '李四', role: 'USER' })

    const result = await useAuthStore.getState().login({ username: 'u', password: 'p' })

    expect(mocked.login).toHaveBeenCalledWith({ username: 'u', password: 'p' })
    expect(result?.displayName).toBe('李四')
    expect(useAuthStore.getState().user?.displayName).toBe('李四')
  })

  it('logout 清理用户状态', async () => {
    mocked.getAccessToken.mockReturnValue('token')
    mocked.getMyInfo.mockResolvedValue({ id: 1, displayName: '张三', role: 'USER' })
    await useAuthStore.getState().init()

    useAuthStore.getState().logout()

    expect(mocked.logout).toHaveBeenCalledTimes(1)
    expect(useAuthStore.getState().user).toBeNull()
    expect(useAuthStore.getState().isLoggedIn).toBe(false)
  })
})
