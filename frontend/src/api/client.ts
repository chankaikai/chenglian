// 群组空间（移植自 chenglian）使用的接口适配层：复用本系统的 token / 登录提示机制
import axios from 'axios'
import { ElMessage, ElMessageBox } from 'element-plus'

export const http = axios.create({ baseURL: '/api', timeout: 30000 })
http.interceptors.request.use(cfg => {
  const t = localStorage.getItem('token')
  if (t) (cfg.headers as any).Authorization = `Bearer ${t}`
  return cfg
})
let kicking = false
http.interceptors.response.use(
  r => {
    const body: any = r.data
    if (!(body instanceof Blob) && body && typeof body === 'object' && body.code && body.code !== 200) {
      if (!(r.config.headers as any)?.['X-Silent']) ElMessage.error(body.message || '操作失败')
      return Promise.reject(body)
    }
    return r
  },
  async e => {
    if (e.response?.data instanceof Blob) {
      try { e.response.data = JSON.parse(await e.response.data.text()) } catch { /* 非 JSON */ }
    }
    const status = e.response?.status
    const msg = e.response?.data?.message
    if (status === 401 && !location.pathname.includes('/login')) {
      if (!kicking) {
        kicking = true
        if (msg) sessionStorage.setItem('login_notice', msg)
        localStorage.removeItem('token'); localStorage.removeItem('user')
        location.href = '/login'
      }
      return Promise.reject(e)
    }
    if (!kicking) ElMessage.error(msg || (status ? '请求失败，请稍后重试' : '无法连接服务器，请检查网络后重试'))
    return Promise.reject(e)
  }
)
export async function api<T = any>(method: string, url: string, data?: any, params?: any, headers?: Record<string, string>): Promise<T> {
  const r = await http.request({ method, url, data, params, headers })
  return (r.data as any).data as T
}
void ElMessageBox
