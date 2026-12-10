import { ref } from 'vue'
import { DICT } from './i18n-dict'

/** 18 种界面语言。flag 是 flag-icons 的国家码；el 是 Element Plus 组件库语言包文件名。 */
export const LANGS = [
  { code: 'zh-CN', name: '简体中文（中国大陆）', short: '简体中文', flag: 'cn', el: 'zh-cn' },
  { code: 'zh-HK', name: '繁體中文（中國香港）', short: '繁體中文·香港', flag: 'hk', el: 'zh-tw' },
  { code: 'zh-MO', name: '繁體中文（中國澳門）', short: '繁體中文·澳門', flag: 'mo', el: 'zh-tw' },
  { code: 'zh-TW', name: '繁體中文（中國台灣）', short: '繁體中文·台灣', flag: 'tw', el: 'zh-tw' },
  { code: 'en', name: 'English', short: 'English', flag: 'us', el: 'en' },
  { code: 'ja', name: '日本語', short: '日本語', flag: 'jp', el: 'ja' },
  { code: 'ko', name: '한국어', short: '한국어', flag: 'kr', el: 'ko' },
  { code: 'es', name: 'Español', short: 'Español', flag: 'es', el: 'es' },
  { code: 'fr', name: 'Français', short: 'Français', flag: 'fr', el: 'fr' },
  { code: 'de', name: 'Deutsch', short: 'Deutsch', flag: 'de', el: 'de' },
  { code: 'ru', name: 'Русский', short: 'Русский', flag: 'ru', el: 'ru' },
  { code: 'pt', name: 'Português', short: 'Português', flag: 'pt', el: 'pt' },
  { code: 'it', name: 'Italiano', short: 'Italiano', flag: 'it', el: 'it' },
  { code: 'ar', name: 'العربية', short: 'العربية', flag: 'sa', el: 'ar', rtl: true },
  { code: 'tr', name: 'Türkçe', short: 'Türkçe', flag: 'tr', el: 'tr' },
  { code: 'vi', name: 'Tiếng Việt', short: 'Tiếng Việt', flag: 'vn', el: 'vi' },
  { code: 'th', name: 'ไทย', short: 'ไทย', flag: 'th', el: 'th' },
  { code: 'id', name: 'Bahasa Indonesia', short: 'Bahasa Indonesia', flag: 'id', el: 'id' },
  { code: 'hi', name: 'हिन्दी', short: 'हिन्दी', flag: 'in', el: 'hi' },
  { code: 'pl', name: 'Polski', short: 'Polski', flag: 'pl', el: 'pl' },
]

/** 香港、澳门沿用繁体（台湾）词典 */
export const dictKey = (c) => (c === 'zh-HK' || c === 'zh-MO' ? 'zh-TW' : c)

const KEY = 'scm-lang'
function initial() {
  try { const v = localStorage.getItem(KEY); if (v && LANGS.some((l) => l.code === v)) return v } catch { /* ignore */ }
  const nav = (navigator.language || 'zh-CN').toLowerCase()
  return LANGS.find((l) => l.code.toLowerCase() === nav)?.code || LANGS.find((l) => l.code.split('-')[0] === nav.split('-')[0])?.code || 'zh-CN'
}
export const locale = ref(initial())

const elModules = import.meta.glob('/node_modules/element-plus/es/locale/lang/*.mjs')
export const elLocale = ref(null)
async function loadEl(code) {
  const l = LANGS.find((x) => x.code === code)
  const f = elModules[`/node_modules/element-plus/es/locale/lang/${l?.el}.mjs`] || elModules['/node_modules/element-plus/es/locale/lang/zh-cn.mjs']
  if (f) { try { elLocale.value = (await f()).default } catch { /* 组件库语言包加载失败时保持原样 */ } }
}

/** 把中文原文翻译成当前语言：词典里没有的（包括尚未翻译的语言）依次回退到英文、再回退到原文。 */
export function t(zh) {
  if (locale.value === 'zh-CN' || zh == null) return zh
  const k = dictKey(locale.value)
  return DICT[k]?.[zh] ?? DICT.en?.[zh] ?? zh
}

export function setLocale(code, persist = true) {
  if (!LANGS.some((l) => l.code === code)) return
  locale.value = code
  if (persist) { try { localStorage.setItem(KEY, code) } catch { /* ignore */ } }
  const l = LANGS.find((x) => x.code === code)
  document.documentElement.lang = code
  // 页面样式目前是左右写死的，设成 rtl 会让布局错位；文字本身的从右到左由浏览器按字符自动处理。等样式改成逻辑属性后再恢复 l?.rtl
  document.documentElement.dir = 'ltr'
  loadEl(code)
}
setLocale(locale.value, false)
