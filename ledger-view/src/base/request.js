import axios from 'axios'

// 登录 token 的 localStorage 键名，与后端 sa-token.token-name 保持一致
export const TOKEN_KEY = 'lemon-token'
const USER_KEY = 'lemon-user'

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
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
      // 已经在登录页就别再跳，避免死循环
      if (!window.location.pathname.startsWith('/admin/login')) {
        const redirect = encodeURIComponent(window.location.pathname + window.location.search)
        window.location.href = `/admin/login?redirect=${redirect}`
      }
      return Promise.reject(new Error(body.message || '未登录或登录已过期'))
    }
    return response
  },
  error => Promise.reject(error)
)

export function request(config) {
  return http(config)
}
