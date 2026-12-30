import axios from 'axios'
import { ElMessage } from 'element-plus'
import { TOKEN_KEY, clearLoginSession } from './auth.js'

// 登录 token 的 localStorage 键名，与后端 sa-token.token-name 保持一致
export { TOKEN_KEY }
const DEVICE_KEY = 'lemon-device-id'

// 生产终端没有后台登录态；为每个浏览器生成持久的随机终端标识，仅用于审计关联匿名操作。
// 不采集硬件指纹，可在浏览器清除该 localStorage 项来重置。
function getAuditDeviceId() {
  try {
    const cached = localStorage.getItem(DEVICE_KEY)
    if (cached && /^[A-Za-z0-9_-]{8,64}$/.test(cached)) return cached
    const generated = typeof crypto?.randomUUID === 'function'
      ? crypto.randomUUID()
      : `dev-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 14)}`
    localStorage.setItem(DEVICE_KEY, generated)
    return generated
  } catch {
    return ''
  }
}

// 实例只在模块加载时创建一次：原来写进 request() 里，每次请求都新建一个 axios 实例
// 并重复注册两个拦截器，请求越多越慢，拦截器也会不停堆积。
const http = axios.create({
  // 服务器基础路径
  baseURL: import.meta.env.VITE_BASE_URL, // 获取对应环境的路径
  // 超时时间：导出 Excel / 年度统计可能跑十几秒，5 秒太短
  timeout: 15000
})

// 请求拦截器
http.interceptors.request.use(
  config => {
    const deviceId = getAuditDeviceId()
    if (deviceId) {
      config.headers = { ...(config.headers || {}), 'X-Device-Id': deviceId }
    }
    // 清理空查询参数，避免后端 Integer/Long 参数接收空字符串时报 400
    if (config.params && typeof config.params === 'object') {
      const cleanedParams = {}
      Object.keys(config.params).forEach(key => {
        const value = config.params[key]
        if (value !== '' && value !== null && value !== undefined) {
          cleanedParams[key] = value
        }
      })
      config.params = cleanedParams
    }
    // 提交幂等：调用方传了 idempotencyKey 就带上去重头，重复提交后端只处理一次
    if (config.idempotencyKey) {
      config.headers = { ...(config.headers || {}), 'X-Idempotency-Key': config.idempotencyKey }
      delete config.idempotencyKey
    }
    // 登录鉴权：本地有 token 就自动带上，后台接口据此识别当前登录人
    const token = localStorage.getItem(TOKEN_KEY)
    if (token) {
      config.headers = { ...(config.headers || {}), [TOKEN_KEY]: token }
    }
    return config
  },
  error => {
    return Promise.reject(error)
  }
)

// 响应拦截器：2xx 直接返回；业务码 401 清登录态并跳登录页；其余交给调用方 catch
http.interceptors.response.use(
  response => {
    const body = response.data
    if (body && body.status === 401) {
      clearLoginSession()
      // 已经在登录页就别再跳，避免死循环
      const path = window.location.pathname
      if (path !== '/login' && !path.startsWith('/admin/login')) {
        const loginBase = path.startsWith('/admin') ? '/admin/login' : '/login'
        const redirect = encodeURIComponent(window.location.pathname + window.location.search)
        window.location.href = `${loginBase}?redirect=${redirect}`
      }
      return Promise.reject(new Error(body.message || '未登录或登录已过期'))
    }
    if (body && body.status === 403) {
      const message = body.message || '当前账号无权执行该操作'
      ElMessage.error(message)
      const handledError = new Error(message)
      handledError.__handled = true
      return Promise.reject(handledError)
    }
    return response
  },
  async error => {
    // 导出类接口是 responseType: 'blob'，后端用 409 + JSON 说明「为什么导不出来」时，
    // 这里如果不解析，调用方只会拿到一个没人处理的 rejection，页面上没有任何提示。
    const response = error?.response
    const data = response?.data
    const contentType = response?.headers?.['content-type'] || ''
    if (data instanceof Blob && contentType.includes('application/json')) {
      let message = '操作失败'
      try {
        const text = await data.text()
        message = JSON.parse(text).message || message
      } catch (parseError) {
        // 不是合法 JSON 就沿用默认提示
      }
      ElMessage.error(message)
      const handledError = new Error(message)
      handledError.__handled = true
      return Promise.reject(handledError)
    }
    return Promise.reject(error)
  }
)

export function request(config) {
  return http(config)
}
