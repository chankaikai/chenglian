import axios from 'axios'
import { ElMessage } from 'element-plus'

const http = axios.create({ baseURL: '/api', timeout: 15000 })

http.interceptors.request.use((cfg) => {
  const t = localStorage.getItem('token')
  if (t) cfg.headers.Authorization = `Bearer ${t}`
  return cfg
})

// 访问令牌过期时，若保存了刷新令牌，则静默换新并重试原请求；多个请求同时过期只刷新一次
let refreshing = null
function refreshToken() {
  const rt = localStorage.getItem('refresh_token')
  if (!rt) return Promise.reject(new Error('no refresh token'))
  if (!refreshing) {
    refreshing = axios.post('/api/auth/refresh', { refreshToken: rt }, { timeout: 15000 })
      .then((r) => {
        const d = r.data?.data
        if (r.data?.code !== 200 || !d?.token) throw new Error('refresh failed')
        localStorage.setItem('token', d.token)
        if (d.refreshToken) localStorage.setItem('refresh_token', d.refreshToken)
        return d.token
      })
      .finally(() => { refreshing = null })
  }
  return refreshing
}

http.interceptors.response.use(
  (res) => {
    const body = res.data
    if (body && body.code && body.code !== 200) {
      if (!res.config.silent) ElMessage.error(body.message || '操作失败')
      return Promise.reject(body)
    }
    return body.data
  },
  async (err) => {
    const status = err.response?.status
    const msg = err.response?.data?.message
    const cfg = err.config
    if (status === 401 && cfg && !cfg._retried && !String(cfg.url || '').startsWith('/auth/') && localStorage.getItem('refresh_token')) {
      try {
        const t = await refreshToken()
        cfg._retried = true
        cfg.headers.Authorization = `Bearer ${t}`
        return http(cfg)
      } catch {
        localStorage.removeItem('refresh_token')   // 刷新失败：走下面的退出登录流程
      }
    }
    if (status === 401 && !location.pathname.includes('/login')) {
      sessionStorage.setItem('login_notice', msg || '登录已过期，请重新登录')
      localStorage.removeItem('token')
      localStorage.removeItem('user')
      location.href = '/login'
      return Promise.reject(err)
    }
    if (!err.config?.silent) ElMessage.error(msg || (status ? (STATUS_TEXT[status] || (status >= 500 ? '服务器出了点问题，已记录，请稍后再试' : '请求没有成功，请刷新页面后重试')) : '无法连接服务器，请检查网络后重试'))
    return Promise.reject(err)
  }
)

/** 服务器没给出说明时，按状态码给出能看懂、知道下一步怎么做的提示 */
const STATUS_TEXT = {
  400: '提交的内容有误，请检查后重试',
  403: '你没有权限执行这个操作，如需使用请联系管理员',
  404: '找不到这条记录，可能已被删除，请刷新页面',
  409: '这条数据刚被其他人修改，请刷新后重试',
  413: '文件太大，请压缩后再上传',
  429: '操作太频繁，请稍等几秒再试'
}

export default http
