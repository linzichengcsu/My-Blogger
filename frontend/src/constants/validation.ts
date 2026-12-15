/**
 * 表单校验规则常量（登录/注册、个人中心、用户管理共用）。
 * 与后端 PasswordValidator 对齐：8-20 位，含大小写字母、数字、特殊字符。
 */
import type { FormRule } from 'antd'

/** 密码强度正则：至少一个小写、一个大写、一个数字、一个特殊字符 */
export const PASSWORD_PATTERN = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9]).+$/

/** 新密码输入框占位文案 */
export const PASSWORD_PLACEHOLDER = '8-20 位，含大小写/数字/特殊字符'

const passwordLengthRule: FormRule = { min: 8, max: 20, message: '密码长度 8-20 位' }
const passwordPatternRule: FormRule = { pattern: PASSWORD_PATTERN, message: '需包含大小写字母、数字和特殊字符' }

/** 注册 / 忘记密码中的密码规则（必填提示为“请输入密码”） */
export const PASSWORD_RULES: FormRule[] = [
  { required: true, message: '请输入密码' },
  passwordLengthRule,
  passwordPatternRule,
]

/** 个人中心 / 用户管理中的新密码规则（必填提示为“请输入新密码”） */
export const NEW_PASSWORD_RULES: FormRule[] = [
  { required: true, message: '请输入新密码' },
  passwordLengthRule,
  passwordPatternRule,
]

/** 用户名规则：3-20 位字母、数字、下划线 */
export const USERNAME_RULES: FormRule[] = [
  { required: true, message: '请输入用户名' },
  { min: 3, max: 20, message: '用户名长度 3-20 位' },
  { pattern: /^[a-zA-Z0-9_]+$/, message: '只能包含字母、数字和下划线' },
]
