/**
 * 登录 / 注册 / 忘记密码（同一文件导出三个页面，减少层级）。
 * 居中卡片式布局，登录/注册成功后统一进入首页。
 */
import { useEffect, useState } from 'react'
import { BookOutlined, LockOutlined, MailOutlined, SafetyOutlined, UserOutlined } from '@ant-design/icons'
import { Button, Card, Form, Input, message, Steps, Typography } from 'antd'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { forgotPassword, register, sendPasswordResetCode } from '@/api'
import { ApiError } from '@/api/request'
import { useAuthStore } from '@/stores'
import type { UserLoginRequest, UserPasswordCodeRequest, UserPasswordResetRequest, UserRegisterRequest } from '@/types'
import { ROUTES } from '@/constants/routes'
import { PASSWORD_RULES, USERNAME_RULES } from '@/constants/validation'
import { useIsMobile } from '@/hooks/useBreakpoint'

const { Title, Text } = Typography

function AuthCard({ title, children, footer }: { title: string; children: React.ReactNode; footer: React.ReactNode }) {
  const isMobile = useIsMobile()
  return (
    <div style={{ display: 'flex', justifyContent: 'center', paddingTop: isMobile ? 8 : 48 }}>
      <Card
        style={{ width: isMobile ? '100%' : 400, boxShadow: isMobile ? 'none' : undefined }}
        styles={{ body: { padding: isMobile ? 16 : 32 } }}
      >
        <div style={{ textAlign: 'center', marginBottom: isMobile ? 16 : 24 }}>
          <BookOutlined style={{ fontSize: isMobile ? 30 : 36, color: '#fa541c' }} />
          <Title level={3} style={{ margin: '12px 0 0' }}>
            {title}
          </Title>
        </div>
        {children}
        <div style={{ textAlign: 'center', marginTop: 16 }}>{footer}</div>
      </Card>
    </div>
  )
}

/** 读取登录守卫留下的来源地址，校验为站内路径后回到原页面 */
function useReturnPath(): string {
  const location = useLocation()
  const from = (location.state as { from?: string } | null)?.from
  if (!from || !from.startsWith('/') || from.startsWith('//')) return ROUTES.home
  if (from === ROUTES.login || from === ROUTES.register) return ROUTES.home
  return from
}

export function LoginPage() {
  const navigate = useNavigate()
  const returnPath = useReturnPath()
  const login = useAuthStore((s) => s.login)
  const [loading, setLoading] = useState(false)

  const onFinish = async (values: UserLoginRequest) => {
    setLoading(true)
    try {
      await login(values)
      message.success('登录成功')
      // 从文章/个人中心被拦截来时回到原页面，否则回首页
      navigate(returnPath, { replace: true })
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '登录失败，请重试')
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthCard
      title="欢迎回来"
      footer={
        <Text type="secondary">
          还没有账号？<Link to={ROUTES.register}>立即注册</Link>
          <span style={{ margin: '0 8px' }}>·</span>
          <Link to={ROUTES.forgotPassword}>忘记密码</Link>
        </Text>
      }
    >
      <Form size="large" onFinish={onFinish} autoComplete="off">
        <Form.Item name="username" rules={[{ required: true, message: '请输入用户名' }]}>
          <Input
            prefix={<UserOutlined />}
            placeholder="用户名"
            autoComplete="username"
            autoCapitalize="none"
            inputMode="text"
          />
        </Form.Item>
        <Form.Item name="password" rules={[{ required: true, message: '请输入密码' }]}>
          <Input.Password
            prefix={<LockOutlined />}
            placeholder="密码"
            autoComplete="current-password"
          />
        </Form.Item>
        <Button type="primary" htmlType="submit" block loading={loading}>
          登录
        </Button>
      </Form>
    </AuthCard>
  )
}

export function ForgotPasswordPage() {
  const navigate = useNavigate()
  const [step, setStep] = useState(0)
  const [username, setUsername] = useState('')
  const [loading, setLoading] = useState(false)
  const [countdown, setCountdown] = useState(0)
  const [codeForm] = Form.useForm<UserPasswordCodeRequest>()
  const [resetForm] = Form.useForm<UserPasswordResetRequest & { confirmPassword: string }>()

  // 60 秒发送冷却倒计时（组件卸载时自动清理定时器）
  useEffect(() => {
    if (countdown <= 0) return
    const timer = setInterval(() => setCountdown((c) => c - 1), 1000)
    return () => clearInterval(timer)
  }, [countdown > 0])

  const onSendCode = async (values: UserPasswordCodeRequest) => {
    setLoading(true)
    try {
      await sendPasswordResetCode(values)
      setUsername(values.username)
      setCountdown(60)
      setStep(1)
      message.success('验证码已发送，请查收邮件')
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '验证码发送失败，请重试')
    } finally {
      setLoading(false)
    }
  }

  const onReset = async (values: UserPasswordResetRequest & { confirmPassword: string }) => {
    setLoading(true)
    try {
      await forgotPassword({ username, code: values.code, newPassword: values.newPassword })
      message.success('密码重置成功，请使用新密码登录')
      navigate(ROUTES.login, { replace: true })
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '重置失败，请重试')
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthCard title="忘记密码" footer={<Text type="secondary">想起来了？<Link to={ROUTES.login}>去登录</Link></Text>}>
      <Steps
        size="small"
        current={step}
        items={[{ title: '验证身份' }, { title: '重置密码' }]}
        style={{ marginBottom: 24 }}
      />
      {step === 0 ? (
        <Form form={codeForm} size="large" onFinish={onSendCode} autoComplete="off">
          <Form.Item name="username" rules={[{ required: true, message: '请输入用户名' }]}>
            <Input
              prefix={<UserOutlined />}
              placeholder="用户名"
              autoComplete="username"
              autoCapitalize="none"
            />
          </Form.Item>
          <Form.Item name="email" rules={[{ required: true, message: '请输入注册邮箱' }, { type: 'email', message: '邮箱格式不正确' }]}>
            <Input
              prefix={<MailOutlined />}
              placeholder="注册时使用的邮箱"
              type="email"
              inputMode="email"
              autoComplete="email"
              autoCapitalize="none"
            />
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={loading} disabled={countdown > 0}>
            {countdown > 0 ? `验证码已发送（${countdown}s 后可重发）` : '发送验证码'}
          </Button>
        </Form>
      ) : (
        <Form form={resetForm} size="large" onFinish={onReset} autoComplete="off">
          <Form.Item name="code" rules={[{ required: true, message: '请输入邮箱验证码' }]}>
            <Input
              prefix={<SafetyOutlined />}
              placeholder="邮箱验证码"
              inputMode="numeric"
              autoComplete="one-time-code"
            />
          </Form.Item>
          <Form.Item name="newPassword" rules={PASSWORD_RULES} hasFeedback>
            <Input.Password
              prefix={<LockOutlined />}
              placeholder="新密码（8-20 位，含大小写/数字/特殊字符）"
              autoComplete="new-password"
            />
          </Form.Item>
          <Form.Item
            name="confirmPassword"
            dependencies={['newPassword']}
            rules={[
              { required: true, message: '请再次输入新密码' },
              ({ getFieldValue }) => ({
                validator: (_, value) => (value === getFieldValue('newPassword') ? Promise.resolve() : Promise.reject(new Error('两次输入的密码不一致'))),
              }),
            ]}
          >
            <Input.Password
              prefix={<LockOutlined />}
              placeholder="确认新密码"
              autoComplete="new-password"
            />
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={loading}>
            重置密码
          </Button>
          <Button type="link" block onClick={() => setStep(0)} style={{ marginTop: 8 }}>
            返回上一步
          </Button>
        </Form>
      )}
    </AuthCard>
  )
}

export function RegisterPage() {
  const navigate = useNavigate()
  const returnPath = useReturnPath()
  const login = useAuthStore((s) => s.login)
  const [form] = Form.useForm<UserRegisterRequest>()
  const [loading, setLoading] = useState(false)

  const onFinish = async (values: UserRegisterRequest) => {
    setLoading(true)
    try {
      await register(values)
      await login({ username: values.username, password: values.password })
      message.success('注册成功，已自动登录')
      navigate(returnPath, { replace: true })
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '注册失败，请重试')
    } finally {
      setLoading(false)
    }
  }

  return (
    <AuthCard title="创建账号" footer={<Text type="secondary">已有账号？<Link to={ROUTES.login}>去登录</Link></Text>}>
      <Form form={form} size="large" onFinish={onFinish} autoComplete="off">
        <Form.Item
          name="username"
          rules={USERNAME_RULES}
        >
          <Input
            prefix={<UserOutlined />}
            placeholder="用户名（3-20 位字母数字下划线）"
            autoComplete="username"
            autoCapitalize="none"
          />
        </Form.Item>
        <Form.Item name="email" rules={[{ required: true, message: '请输入邮箱' }, { type: 'email', message: '邮箱格式不正确' }]}>
          <Input
            prefix={<MailOutlined />}
            placeholder="邮箱"
            type="email"
            inputMode="email"
            autoComplete="email"
            autoCapitalize="none"
          />
        </Form.Item>
        <Form.Item name="displayName" rules={[{ max: 50, message: '显示名称不超过 50 个字符' }]}>
          <Input prefix={<UserOutlined />} placeholder="显示名称（可选）" autoComplete="name" />
        </Form.Item>
        <Form.Item name="password" rules={PASSWORD_RULES} hasFeedback>
          <Input.Password
            prefix={<LockOutlined />}
            placeholder="密码（8-20 位，含大小写/数字/特殊字符）"
            autoComplete="new-password"
          />
        </Form.Item>
        <Form.Item
          name="confirmPassword"
          dependencies={['password']}
          rules={[
            { required: true, message: '请再次输入密码' },
            ({ getFieldValue }) => ({
              validator: (_, value) => (value === getFieldValue('password') ? Promise.resolve() : Promise.reject(new Error('两次输入的密码不一致'))),
            }),
          ]}
        >
          <Input.Password
            prefix={<LockOutlined />}
            placeholder="确认密码"
            autoComplete="new-password"
          />
        </Form.Item>
        <Button type="primary" htmlType="submit" block loading={loading}>
          注册
        </Button>
      </Form>
    </AuthCard>
  )
}
