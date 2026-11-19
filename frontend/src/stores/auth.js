import { defineStore } from 'pinia'
import http from '../api/http'
import { canSee, canItem } from '../utils/menuAccess'

export const useAuth = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    user: JSON.parse(localStorage.getItem('user') || 'null'),
    avatarVer: 0
  }),
  actions: {
    /** 返回后端的 step：OK 已登录；2FA / 2FA_SETUP 需继续验证 */
    async login(username, password) {
      const d = await http.post('/auth/login', { username, password })
      if (d.step === 'OK') this.accept(d)
      return d
    },
    async verify2fa(ticket, code) {
      const d = await http.post('/auth/2fa/verify', { ticket, code })
      if (d.token) this.accept(d)
      return d
    },
    async skip2fa(ticket) {
      const d = await http.post('/auth/2fa/skip', { ticket })
      if (d.token) this.accept(d)
      return d
    },
    accept(d) {
      // 勾选「7 天内免登录」时才保存刷新令牌（后端对需要 2FA 的高权限角色不发放）
      if (d.refreshToken && localStorage.getItem('stay_login') === '1') localStorage.setItem('refresh_token', d.refreshToken)
      else localStorage.removeItem('refresh_token')
      this.token = d.token
      this.user = d.user
      localStorage.setItem('token', d.token)
      localStorage.setItem('user', JSON.stringify(d.user))
    },
    setToken(token, patch) {
      this.token = token
      localStorage.setItem('token', token)
      if (patch) {
        this.user = { ...this.user, ...patch }
        localStorage.setItem('user', JSON.stringify(this.user))
      }
    },
    logout() {
      const rt = localStorage.getItem('refresh_token')
      if (rt) http.post('/auth/refresh/revoke', { refreshToken: rt }, { silent: true }).catch(() => {})
      this.token = ''
      this.user = null
      localStorage.removeItem('token')
      localStorage.removeItem('user')
      localStorage.removeItem('refresh_token')
    },
    canSee(mod) { return canSee(this.user, mod) },
    canItem(path, hasWork) { return canItem(this.user, path, hasWork) },
    hasRole(...codes) {
      return !!this.user && this.user.roles?.some((r) => codes.includes(r))
    }
  }
})
