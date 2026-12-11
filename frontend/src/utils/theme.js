import { reactive } from 'vue'
import http from '../api/http'

/** 预设主题：mode=dark 时背景用深色渐变。 */
export const PRESETS = [
  // v2.0 起默认的「标准」主题：纯色背景，深青色品牌色。下面的彩色渐变主题都保留，可在个性化里选。
  { id: 'std', name: '标准浅色', mode: 'light', brand: '#0f766e', brand2: '#0f766e', bg: ['#f6f7f9', '#f6f7f9', '#f6f7f9'] },
  { id: 'std-dark', name: '标准深色', mode: 'dark', brand: '#2dd4bf', brand2: '#2dd4bf', bg: ['#0f1115', '#0f1115', '#0f1115'] },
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

/** 相对亮度与对比度（WCAG），用来保证按钮白字、链接文字在任何主题色下都达到 4.5:1 */
const hexRgb = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16))
function lum(hex) {
  const [r, g, b] = hexRgb(hex).map((v) => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4 })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}
function contrast(a, b) { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05) }
/** 把 hex 朝 toward 方向一点点混合，直到与 against 的对比度 >= min */
function ensure(hex, against, min, toward) {
  let c = hex
  for (let i = 1; i <= 20 && contrast(c, against) < min; i++) c = mix(hex, toward, i * 0.05)
  return c
}

/** 把主题写到页面：深浅模式、主色/辅色、背景渐变，同时覆盖 Element Plus 的主色。 */
export function applyTheme(t = theme) {
  const root = document.documentElement
  root.classList.toggle('dark', t.mode === 'dark')
  const s = root.style
  s.setProperty('--brand', t.brand)
  s.setProperty('--brand-2', t.brand2)
  s.setProperty('--page-bg', `linear-gradient(135deg, ${t.bg[0]} 0%, ${t.bg[1]} 45%, ${t.bg[2]} 100%)`)
  const dark = t.mode === 'dark'
  s.setProperty('--brand-strong', ensure(t.brand, '#ffffff', 4.5, '#000000'))                       // 按钮底色：白字 >= 4.5:1
  const text = dark ? ensure(t.brand, '#12162a', 4.5, '#ffffff') : ensure(t.brand, '#f7f9ff', 4.5, '#000000')
  s.setProperty('--brand-text', text)                                                                // 文字/链接色：在面板上 >= 4.5:1
  s.setProperty('--el-color-primary', text)
  s.setProperty('--el-color-primary-dark-2', mix(t.brand, '#000000', 0.2))
  ;[3, 5, 7, 8, 9].forEach((n) => s.setProperty(`--el-color-primary-light-${n}`, mix(t.brand, t.mode === 'dark' ? '#000000' : '#ffffff', n / 10)))
}

export function setTheme(t, persist = true) {
  Object.assign(theme, { custom: false }, t, { bg: [...t.bg] })
  applyTheme()
  try { localStorage.setItem(KEY, JSON.stringify(theme)); localStorage.setItem('theme', theme.mode) } catch { /* ignore */ }
  if (persist) saveRemote()
}

/** v2.0 起默认换成「标准」主题：每个浏览器只迁移一次，之后用户自己选什么就是什么 */
const MIG = 'scm-ui-v2', MIG_SYNC = 'scm-ui-v2-sync'
function migrateV2() {
  try {
    if (localStorage.getItem(MIG) === '1') return false
    localStorage.setItem(MIG, '1')
    localStorage.setItem(MIG_SYNC, '1')   // 登录后把标准主题同步到账号，别让账号里存的旧主题又盖回来
    localStorage.removeItem(KEY)
    localStorage.removeItem('scm-lg')
    const dark = window.matchMedia?.('(prefers-color-scheme: dark)').matches
    Object.assign(theme, dark ? PRESETS[1] : PRESETS[0], { bg: [...(dark ? PRESETS[1] : PRESETS[0]).bg] })
    localStorage.setItem(KEY, JSON.stringify(theme))
    applyTheme()
    return true
  } catch { return false }
}

export function loadLocal() {
  if (migrateV2()) return
  try {
    const v = JSON.parse(localStorage.getItem(KEY) || 'null')
    if (v && v.brand && v.bg?.length === 3) { Object.assign(theme, v); applyTheme(); return }
    const saved = localStorage.getItem('theme')
    if (saved === 'dark') Object.assign(theme, PRESETS[1])
    else if (!saved && window.matchMedia?.('(prefers-color-scheme: dark)').matches) Object.assign(theme, PRESETS[1])   // 没选过主题时跟随系统深色模式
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
    let pending = false
    try { pending = localStorage.getItem(MIG_SYNC) === '1' } catch { /* ignore */ }
    if (pending) {   // 刚迁移到标准主题：以本机为准并写回账号
      try { localStorage.removeItem(MIG_SYNC) } catch { /* ignore */ }
      saveRemote()
      return
    }
    if (d?.theme) {
      const v = JSON.parse(d.theme)
      if (v?.brand && v.bg?.length === 3) setTheme(v, false)
    }
  } catch { /* 取不到就沿用本机设置 */ }
}
