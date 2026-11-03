import axios from 'axios'
import { ElMessage } from 'element-plus'

export const http = axios.create({ baseURL: '/api/v1', timeout: 20000 })
http.interceptors.request.use(config => { const token = localStorage.getItem('scm_token'); if (token) config.headers.Authorization = `Bearer ${token}`; return config })
http.interceptors.response.use(r => r, e => { const message = e.response?.data?.message || '网络连接失败，请确认服务已启动'; ElMessage.error(message); if (e.response?.status === 401 && !location.pathname.includes('/login')) { localStorage.removeItem('scm_token'); location.href = '/login' } return Promise.reject(e) })
export async function api<T = any>(method: string, url: string, data?: any, params?: any, headers?: Record<string,string>): Promise<T> { const r = await http.request({ method, url, data, params, headers }); return r.data.data as T }

/** 按模块导出 Excel：传入勾选的编号；没有勾选时由调用方传当前列表全部编号。 */
export async function downloadExport(module: string, ids: any[] | undefined, title: string) {
  const r = await http.post(`/export/${module}`, { ids }, { responseType: 'blob' })
  const d = new Date(), p = (n: number) => String(n).padStart(2, '0')
  const stamp = `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}_${p(d.getHours())}${p(d.getMinutes())}`
  const url = URL.createObjectURL(r.data as Blob)
  const link = document.createElement('a')
  link.href = url; link.download = `${title}_${stamp}.xlsx`; link.click()
  URL.revokeObjectURL(url)
}
