import axios from 'axios'
import { ElMessage } from 'element-plus'
import { token, notifyAuthExpired } from '../utils/auth'

const http = axios.create({
  baseURL: '/api/v1',
  timeout: 15000
})

http.interceptors.request.use((config) => {
  if (token.value) {
    config.headers.Authorization = `Bearer ${token.value}`
  }
  return config
})

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body === 'object' && Object.prototype.hasOwnProperty.call(body, 'code')) {
      if (body.code === 0) {
        return body.data
      }
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || '请求失败'))
    }
    return body
  },
  (error) => {
    const response = error.response
    const body = response?.data
    const message = body?.message || error.message || '网络异常，请稍后重试'
    if (response?.status === 401) {
      ElMessage.warning('登录已失效，请重新登录')
      notifyAuthExpired()
    } else {
      ElMessage.error(message)
    }
    return Promise.reject(error)
  }
)

export default http
