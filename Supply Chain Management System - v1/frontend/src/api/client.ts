import axios from 'axios'
import { ElMessage } from 'element-plus'

export const http = axios.create({ baseURL: '/api/v1', timeout: 20000 })
http.interceptors.request.use(config => { const token = localStorage.getItem('scm_token'); if (token) config.headers.Authorization = `Bearer ${token}`; return config })
http.interceptors.response.use(r => r, e => { const message = e.response?.data?.message || '网络连接失败，请确认服务已启动'; ElMessage.error(message); if (e.response?.status === 401 && !location.pathname.includes('/login')) { localStorage.removeItem('scm_token'); location.href = '/login' } return Promise.reject(e) })
export async function api<T = any>(method: string, url: string, data?: any, params?: any, headers?: Record<string,string>): Promise<T> { const r = await http.request({ method, url, data, params, headers }); return r.data.data as T }
