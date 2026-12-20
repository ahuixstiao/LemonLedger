// 图片上传统一策略：单文件上限 50MB，与 Nginx / Spring multipart / 后端落盘校验保持一致。
export const UPLOAD_MAX_SIZE_MB = 50
export const UPLOAD_MAX_SIZE_BYTES = UPLOAD_MAX_SIZE_MB * 1024 * 1024
// 普通接口仍使用 15 秒；上传大图单独给 2 分钟，避免慢网络下被默认超时打断。
export const UPLOAD_TIMEOUT_MS = 120000
export const UPLOAD_TOO_LARGE_MESSAGE = `图片大小不能超过 ${UPLOAD_MAX_SIZE_MB}MB`
export const UPLOAD_TIMEOUT_MESSAGE = '上传超时，请检查网络后重试'

// 上传接口的异常统一转成用户能理解的原因，不再把所有失败都显示成“稍后重试”。
export function getUploadErrorMessage(error) {
  const response = error?.response
  if (response?.status === 413) return UPLOAD_TOO_LARGE_MESSAGE
  if (error?.code === 'ECONNABORTED' || error?.code === 'ETIMEDOUT') return UPLOAD_TIMEOUT_MESSAGE
  const data = response?.data
  if (data && typeof data === 'object' && typeof data.message === 'string' && data.message.trim()) {
    return data.message
  }
  return '上传失败，请稍后重试'
}
