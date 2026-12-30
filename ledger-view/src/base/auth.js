// 登录态的本地存储与角色判断统一入口，前台、后台和请求拦截器共用。
export const TOKEN_KEY = 'lemon-token'
export const USER_KEY = 'lemon-user'
export const ROLE_ADMIN = 'admin'
export const ROLE_EMPLOYEE = 'employee'

export function getToken() {
  try {
    return localStorage.getItem(TOKEN_KEY) || ''
  } catch {
    return ''
  }
}

export function getCurrentUser() {
  try {
    const raw = localStorage.getItem(USER_KEY)
    if (!raw) return null
    const user = JSON.parse(raw)
    return user && typeof user === 'object' ? user : null
  } catch {
    return null
  }
}

export function getCurrentRole() {
  const role = getCurrentUser()?.role
  return role === ROLE_ADMIN || role === ROLE_EMPLOYEE ? role : ''
}

export function isAdminRole(role = getCurrentRole()) {
  return role === ROLE_ADMIN
}

export function isAuthenticated() {
  return Boolean(getToken() && getCurrentRole())
}

export function setLoginSession(data) {
  localStorage.setItem(TOKEN_KEY, data.tokenValue)
  localStorage.setItem(USER_KEY, JSON.stringify(data.user))
}

export function clearLoginSession() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
}

/**
 * 前台登录后的回跳地址：只允许站内前台页面，避免跳到管理后台或外部地址。
 */
export function safeFrontRedirect(raw, fallback = '/') {
  if (typeof raw !== 'string' || !raw.startsWith('/') || raw.startsWith('//') || raw.includes('\\')) {
    return fallback
  }
  if (raw === '/login' || raw.startsWith('/login?') || raw === '/admin' || raw.startsWith('/admin/') || raw.startsWith('/admin?')) {
    return fallback
  }
  return raw
}
