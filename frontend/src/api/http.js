import axios from 'axios'
import { ElMessage } from 'element-plus'

const http = axios.create({ baseURL: '/api', timeout: 15000 })

http.interceptors.request.use((cfg) => {
  const t = localStorage.getItem('token')
  if (t) cfg.headers.Authorization = `Bearer ${t}`
  return cfg
})

http.interceptors.response.use(
  (res) => {
    const body = res.data
    if (body && body.code && body.code !== 200) {
      if (!res.config.silent) ElMessage.error(body.message || '操作失败')
      return Promise.reject(body)
    }
    return body.data
  },
  (err) => {
    const status = err.response?.status
    const msg = err.response?.data?.message
    if (status === 401 && !location.pathname.includes('/login')) {
      if (msg) sessionStorage.setItem('login_notice', msg)
      localStorage.removeItem('token')
      localStorage.removeItem('user')
      location.href = '/login'
      return Promise.reject(err)
    }
    if (!err.config?.silent) ElMessage.error(msg || (status ? '请求失败，请稍后重试' : '无法连接服务器，请检查网络后重试'))
    return Promise.reject(err)
  }
)

export default http
