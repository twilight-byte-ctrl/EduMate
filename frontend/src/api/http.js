import axios from 'axios'
import { ElMessage } from 'element-plus'
import { clearAuth, getToken } from '@/store'

/**
 * API.md 约定基础路径为 /api/v1。
 * 若后端实际挂在 /api 下，构建/运行时设置 VITE_API_BASE=/api 即可（唯一开关）。
 */
export const API_BASE = (import.meta.env.VITE_API_BASE || '/api').replace(/\/+$/, '')

const service = axios.create({
  baseURL: API_BASE,
  timeout: 30000
})

let unauthorizedHandled = false

function handleUnauthorized() {
  if (unauthorizedHandled) return
  unauthorizedHandled = true
  clearAuth()
  window.dispatchEvent(new CustomEvent('edumate:unauthorized'))
  setTimeout(() => {
    unauthorizedHandled = false
  }, 1500)
}

function notify(message) {
  if (!message) return
  ElMessage.error({ message, grouping: true, duration: 3200 })
}

service.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

service.interceptors.response.use(
  (response) => {
    // 文件下载直接返回原始响应
    if (response.config.responseType === 'blob' || response.config.responseType === 'arraybuffer') {
      return response
    }
    const body = response.data
    if (body && typeof body === 'object' && Object.prototype.hasOwnProperty.call(body, 'code')) {
      if (Number(body.code) === 0) return body.data
      const error = new Error(body.message || '请求失败')
      error.code = body.code
      error.status = response.status
      if (String(body.code).startsWith('401')) handleUnauthorized()
      if (!response.config.silent) notify(error.message)
      return Promise.reject(error)
    }
    return body
  },
  (error) => {
    const config = error.config || {}
    const response = error.response
    let message = '网络异常，请检查后端服务是否已启动'
    let code = null

    if (error.code === 'ECONNABORTED') {
      message = '请求超时，请稍后重试'
      code = 'TIMEOUT'
    } else if (response) {
      const body = response.data
      if (body && typeof body === 'object' && body.message) {
        message = body.message
        code = body.code
      } else if (response.status === 401) {
        message = '登录状态已失效，请重新登录'
      } else if (response.status === 403) {
        message = '没有权限执行该操作'
      } else if (response.status === 404) {
        message = '接口不存在或资源已删除'
      } else if (response.status >= 500) {
        message = '服务暂时不可用，请稍后重试'
      }
      if (response.status === 401) handleUnauthorized()
    }

    if (!config.silent) notify(message)

    const wrapped = new Error(message)
    wrapped.code = code
    wrapped.status = response?.status
    wrapped.config = config
    wrapped.isAxiosError = true
    return Promise.reject(wrapped)
  }
)

export default service