import { ref, watch } from 'vue'
import { DICT } from './i18n-dict'
import { locale, dictKey } from './i18n'

/**
 * 全局页面翻译：监听整个页面里的中文文字（正文、placeholder、title），
 * 先查内置词典，查不到再用浏览器自带的离线翻译（Chrome / Edge 的 Translator API，文字不会发到任何服务器），
 * 译文按语言缓存在本机。聊天内容、在线文档、输入框里用户自己写的内容不翻译。
 */
const CJK = /[一-鿿]/
const SKIP = 'script,style,textarea,input,code,pre,[contenteditable="true"],.ProseMirror,.chat-bubble,.x-spreadsheet,.no-i18n,[data-no-i18n],canvas,svg'
const ATTRS = ['placeholder', 'title', 'aria-label']
const BCP = { 'zh-TW': 'zh-Hant', 'zh-HK': 'zh-Hant', 'zh-MO': 'zh-Hant' }

/** idle | ready | downloading | needs-click | unsupported */
export const mtStatus = ref('idle')
export const mtProgress = ref(0)

const texts = new WeakMap()   // Text → { orig, out }
const attrs = new WeakMap()   // Element → { attr: { orig, out } }
const cache = new Map()       // `${lang}|${zh}` → 译文
const pending = new Set()
let translator = null, translatorLang = null, working = false, timer = null, saveTimer = null, blocked = ''

function loadCache(lang) {
  try { const o = JSON.parse(localStorage.getItem('scm-mt-' + lang) || '{}'); for (const k in o) cache.set(lang + '|' + k, o[k]) } catch { /* ignore */ }
}
function saveCache(lang) {
  clearTimeout(saveTimer)
  saveTimer = setTimeout(() => {
    const o = {}; let n = 0
    for (const [k, v] of cache) if (k.startsWith(lang + '|') && n++ < 4000) o[k.slice(lang.length + 1)] = v
    try { localStorage.setItem('scm-mt-' + lang, JSON.stringify(o)) } catch { /* 容量满了就不存 */ }
  }, 1500)
}

function lookup(core) {
  const lang = locale.value
  const d = DICT[dictKey(lang)]?.[core]
  if (d !== undefined) return d
  const c = cache.get(lang + '|' + core)
  if (c !== undefined) return c
  if (mtStatus.value !== 'ready') return DICT.en?.[core]   // 没有机器翻译时，至少给英文
  return undefined
}

function split(s) { const m = s.match(/^(\s*)([\s\S]*?)(\s*)$/); return [m[1], m[2], m[3]] }

function render(orig) {
  const [a, core, b] = split(orig)
  const tr = lookup(core)
  if (tr === undefined) { pending.add(core); return null }
  return a + tr + b
}

function doText(node) {
  const rec = texts.get(node)
  const cur = node.nodeValue
  const orig = rec && cur === rec.out ? rec.orig : cur
  if (!orig || !CJK.test(orig)) { texts.delete(node); return }
  if (locale.value === 'zh-CN') { if (cur !== orig) node.nodeValue = orig; texts.delete(node); return }
  const out = render(orig)
  if (out === null || out === cur) { texts.set(node, { orig, out: out ?? orig }); return }
  texts.set(node, { orig, out })
  node.nodeValue = out
}

function doAttr(el, name) {
  const v = el.getAttribute(name)
  if (!v) return
  const m = attrs.get(el) || {}
  const rec = m[name]
  const orig = rec && v === rec.out ? rec.orig : v
  if (!CJK.test(orig)) { delete m[name]; return }
  if (locale.value === 'zh-CN') { if (v !== orig) el.setAttribute(name, orig); delete m[name]; return }
  const out = render(orig)
  m[name] = { orig, out: out ?? orig }
  attrs.set(el, m)
  if (out !== null && out !== v) el.setAttribute(name, out)
}

function skipped(el) { return !el || (el.closest && el.closest(SKIP)) }

function scan(root) {
  if (!root) return
  if (root.nodeType === 3) { if (!skipped(root.parentElement)) doText(root); return }
  if (root.nodeType !== 1 || skipped(root)) return
  const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT)
  let n
  while ((n = w.nextNode())) if (!skipped(n.parentElement)) doText(n)
  const els = [root, ...root.querySelectorAll('[placeholder],[title],[aria-label]')]
  for (const el of els) if (!skipped(el)) for (const a of ATTRS) if (el.hasAttribute?.(a)) doAttr(el, a)
}

async function getTranslator(lang) {
  if (translator && translatorLang === lang) return translator
  translator = null; translatorLang = null
  const API = globalThis.Translator
  if (!API) { mtStatus.value = 'unsupported'; return null }
  const opts = { sourceLanguage: 'zh', targetLanguage: BCP[lang] || lang }
  try {
    const a = await API.availability(opts)
    if (a === 'unavailable') { mtStatus.value = 'unsupported'; return null }
    if (a !== 'available' && !navigator.userActivation?.isActive) { mtStatus.value = 'needs-click'; return null }
    mtStatus.value = a === 'available' ? 'ready' : 'downloading'
    translator = await API.create({ ...opts, monitor(m) { m.addEventListener('downloadprogress', (e) => { mtProgress.value = Math.round(e.loaded * 100) }) } })
    translatorLang = lang
    mtStatus.value = 'ready'
    return translator
  } catch { mtStatus.value = 'needs-click'; return null }
}

async function work() {
  if (working || !pending.size || locale.value === 'zh-CN') return
  if (blocked === locale.value) { pending.clear(); return }
  working = true
  const lang = locale.value
  try {
    const tr = await getTranslator(lang)
    if (!tr) { blocked = lang; pending.clear(); scan(document.body); pending.clear(); return }
    let done = 0
    for (const core of [...pending]) {
      pending.delete(core)
      if (lang !== locale.value) break
      try { const r = await tr.translate(core); if (r) { cache.set(lang + '|' + core, r); done++ } } catch { /* 个别文字翻不了就保持原样 */ }
      if (done && done % 30 === 0) scan(document.body)
    }
    if (done) { saveCache(lang); scan(document.body) }
  } finally { working = false }
}

let queue = new Set()
function flush() {
  const q = queue; queue = new Set()
  for (const n of q) scan(n)
  if (pending.size) work()
}

/** 在应用启动时调用一次。 */
export function startDomI18n() {
  const mo = new MutationObserver((ms) => {
    // 中文界面不需要翻译：直接跳过，避免大表格每次渲染都被逐个文本节点扫描（切换语言时 apply 会整页重扫并还原）
    if (locale.value === 'zh-CN') return
    for (const m of ms) {
      if (m.type === 'childList') m.addedNodes.forEach((n) => queue.add(n))
      else if (m.type === 'characterData') queue.add(m.target)
      else if (m.type === 'attributes') { if (!skipped(m.target)) doAttr(m.target, m.attributeName) }
    }
    clearTimeout(timer)
    timer = setTimeout(flush, 60)
  })
  mo.observe(document.body, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ATTRS })
  let loaded = ''
  const apply = () => {
    if (locale.value !== 'zh-CN' && loaded !== locale.value) { loadCache(locale.value); loaded = locale.value }
    translator = null; translatorLang = null; blocked = ''
    mtStatus.value = 'idle'
    scan(document.body)
    if (pending.size) work()
  }
  watch(locale, apply)
  apply()
}

/** 设置页里的按钮：用户点击后才允许下载语言包。 */
export async function enableMachineTranslation() {
  translator = null; blocked = ''
  await getTranslator(locale.value)
  scan(document.body)
  work()
}
