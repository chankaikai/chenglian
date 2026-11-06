import axios from 'axios'
import { ElMessage, ElMessageBox } from 'element-plus'

export const http = axios.create({ baseURL: '/api/v1', timeout: 20000 })
http.interceptors.request.use(config => { const token = localStorage.getItem('scm_token'); if (token) config.headers.Authorization = `Bearer ${token}`; return config })
let kicking = false
http.interceptors.response.use(r => r, async e => {
  // 下载/预览接口的 responseType 是 blob，出错时服务端的 JSON 也被包成了 Blob，要先解出来才能看到真正的原因
  if (e.response?.data instanceof Blob) { try { e.response.data = JSON.parse(await e.response.data.text()) } catch { /* 不是 JSON，保持原样 */ } }
  const message = e.response?.data?.message || '网络连接失败，请确认服务已启动'
  const replaced = e.response?.status === 401 && e.response?.data?.code === 'SESSION_REPLACED'
  if (replaced) {
    // 账号在别处登录，旧会话被挤下线：只弹一次提示，确认后回到登录页
    if (!kicking && !location.pathname.includes('/login')) {
      kicking = true; localStorage.removeItem('scm_token')
      ElMessageBox.alert(message, '账号在其他地方登录', { type: 'warning', confirmButtonText: '重新登录', showClose: false, closeOnClickModal: false, closeOnPressEscape: false }).finally(() => { location.href = '/login' })
    }
    return Promise.reject(e)
  }
  if (kicking) return Promise.reject(e)
  if (e.config?.headers?.['X-Silent'] && e.response?.status !== 401) return Promise.reject(e)
  ElMessage.error(message)
  if (e.response?.status === 401 && !location.pathname.includes('/login')) { localStorage.removeItem('scm_token'); location.href = '/login' }
  return Promise.reject(e)
})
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
