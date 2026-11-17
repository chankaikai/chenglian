import { reactive } from 'vue'
import http from '../api/http'

/** 预设主题：mode=dark 时背景用深色渐变。 */
export const PRESETS = [
  { id: 'light', name: '清透浅色', mode: 'light', brand: '#3b82f6', brand2: '#6366f1', bg: ['#e0ecff', '#f1ebff', '#e6f7f4'] },
  { id: 'dark', name: '深邃夜色', mode: 'dark', brand: '#5b9bff', brand2: '#8b7bff', bg: ['#0c1224', '#15122b', '#0b1f26'] },
  { id: 'ocean', name: '海洋蓝', mode: 'light', brand: '#0284c7', brand2: '#06b6d4', bg: ['#dff3ff', '#e0f7fa', '#e8f5ff'] },
  { id: 'forest', name: '森林绿', mode: 'light', brand: '#059669', brand2: '#65a30d', bg: ['#e3f7ea', '#eef8dc', '#e0f2f1'] },
  { id: 'sunset', name: '落日橙', mode: 'light', brand: '#ea580c', brand2: '#f59e0b', bg: ['#fff0e0', '#fff6dc', '#ffe8ec'] },
  { id: 'violet', name: '紫罗兰', mode: 'light', brand: '#7c3aed', brand2: '#c026d3', bg: ['#efe7ff', '#f8e8ff', '#e8ecff'] },
  { id: 'rose', name: '玫瑰粉', mode: 'light', brand: '#e11d48', brand2: '#f472b6', bg: ['#ffe4ec', '#fff0f5', '#fde8f0'] },
  { id: 'graphite', name: '石墨灰', mode: 'dark', brand: '#94a3b8', brand2: '#64748b', bg: ['#14171c', '#1b1f27', '#101317'] },
]
const KEY = 'scm-theme'
export const theme = reactive({ ...PRESETS[0], custom: false })

function mix(hex, to, r) {
  const n = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16))
  const a = n(hex), b = n(to)
  return '#' + a.map((v, i) => Math.round(v * (1 - r) + b[i] * r).toString(16).padStart(2, '0')).join('')
}

/** 把主题写到页面：深浅模式、主色/辅色、背景渐变，同时覆盖 Element Plus 的主色。 */
export function applyTheme(t = theme) {
  const root = document.documentElement
  root.classList.toggle('dark', t.mode === 'dark')
  const s = root.style
  s.setProperty('--brand', t.brand)
  s.setProperty('--brand-2', t.brand2)
  s.setProperty('--page-bg', `linear-gradient(135deg, ${t.bg[0]} 0%, ${t.bg[1]} 45%, ${t.bg[2]} 100%)`)
  s.setProperty('--el-color-primary', t.brand)
  s.setProperty('--el-color-primary-dark-2', mix(t.brand, '#000000', 0.2))
  ;[3, 5, 7, 8, 9].forEach((n) => s.setProperty(`--el-color-primary-light-${n}`, mix(t.brand, t.mode === 'dark' ? '#000000' : '#ffffff', n / 10)))
}

export function setTheme(t, persist = true) {
  Object.assign(theme, { custom: false }, t, { bg: [...t.bg] })
  applyTheme()
  try { localStorage.setItem(KEY, JSON.stringify(theme)); localStorage.setItem('theme', theme.mode) } catch { /* ignore */ }
  if (persist) saveRemote()
}

export function loadLocal() {
  try {
    const v = JSON.parse(localStorage.getItem(KEY) || 'null')
    if (v && v.brand && v.bg?.length === 3) { Object.assign(theme, v); applyTheme(); return }
    if (localStorage.getItem('theme') === 'dark') Object.assign(theme, PRESETS[1])
  } catch { /* ignore */ }
  applyTheme()
}

import { locale, setLocale } from './i18n'
let timer = null
/** 把语言和主题存到账号上，换电脑登录后保持一致。 */
export function saveRemote() {
  clearTimeout(timer)
  timer = setTimeout(() => http.put('/settings/ui', { lang: locale.value, theme: JSON.stringify(theme) }, { silent: true }).catch(() => {}), 400)
}
export async function loadRemote() {
  try {
    const d = await http.get('/settings/ui', { silent: true })
    if (d?.lang) setLocale(d.lang)
    if (d?.theme) {
      const v = JSON.parse(d.theme)
      if (v?.brand && v.bg?.length === 3) setTheme(v, false)
    }
  } catch { /* 取不到就沿用本机设置 */ }
}
