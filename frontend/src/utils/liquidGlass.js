// 液态玻璃：CSS 负责高光、边缘光和通透质感（所有浏览器）；
// 边缘折射（背后内容在玻璃边缘被"弯折"，带轻微色散）用 SVG 位移滤镜实现，只有 Chromium 内核（Chrome/Edge）支持。
import { reactive } from 'vue'

const KEY = 'scm-lg'
export const lg = reactive({ on: false, lens: true, lensSupported: false })

const LENS_SEL = '.side, .top, .el-dialog, .el-drawer, .lg-lens'
const NS = 'http://www.w3.org/2000/svg'
let svg = null, seq = 0, mo = null
const tracked = new Map() // element -> { id, ro, timer }

function detectLens() {
  try {
    const ua = navigator.userAgent
    const chromium = !!window.chrome || /Chrom(e|ium)\//.test(ua)
    return chromium && !/Firefox\//.test(ua) && CSS.supports('backdrop-filter', 'blur(1px)')
  } catch { return false }
}

export function loadLg() {
  try {
    const v = JSON.parse(localStorage.getItem(KEY) || 'null')
    if (v) { lg.on = v.on === true; lg.lens = v.lens !== false }   // v2.0 起默认是「标准」主题；只有用户明确打开过液态玻璃才继续用
  } catch { /* 用默认 */ }
  lg.lensSupported = detectLens()
  if (window.matchMedia && window.matchMedia('(prefers-reduced-transparency: reduce)').matches) { lg.on = false }
  apply()
}
export function setLg(patch) {
  Object.assign(lg, patch)
  try { localStorage.setItem(KEY, JSON.stringify({ on: lg.on, lens: lg.lens })) } catch { /* ignore */ }
  apply()
}

function apply() {
  const root = document.documentElement
  root.classList.toggle('lg', lg.on)
  const lens = lg.on && lg.lens && lg.lensSupported
  root.classList.toggle('lg-lens-on', lens)
  if (lens) startLens(); else stopLens()
}

// ---- 位移贴图：圆角矩形边缘一圈"凸透镜"式折射，RG 通道编码位移方向 ----
function buildMap(w, h, r, bezel) {
  const sc = 0.5
  const W = Math.max(2, Math.round(w * sc)), H = Math.max(2, Math.round(h * sc))
  const c = document.createElement('canvas'); c.width = W; c.height = H
  const x = c.getContext('2d'), img = x.createImageData(W, H), d = img.data
  const hw = w / 2, hh = h / 2
  for (let j = 0; j < H; j++) {
    for (let i = 0; i < W; i++) {
      const px = (i + 0.5) / sc - hw, py = (j + 0.5) / sc - hh
      const qx = Math.abs(px) - (hw - r), qy = Math.abs(py) - (hh - r)
      const ox = Math.max(qx, 0), oy = Math.max(qy, 0), out = Math.hypot(ox, oy)
      const sdf = out + Math.min(Math.max(qx, qy), 0) - r
      const depth = -sdf
      let R = 128, G = 128
      if (depth >= 0 && depth <= bezel) {
        const t = 1 - depth / bezel, mag = t * t * (3 - 2 * t) // 平滑：边缘最强，向内衰减
        let nx, ny
        if (qx > 0 || qy > 0) { nx = out ? (ox / out) * Math.sign(px) : 0; ny = out ? (oy / out) * Math.sign(py) : 0 }
        else if (qx > qy) { nx = Math.sign(px); ny = 0 } else { nx = 0; ny = Math.sign(py) }
        R = 128 - nx * mag * 127; G = 128 - ny * mag * 127
      }
      const k = (j * W + i) * 4
      d[k] = R; d[k + 1] = G; d[k + 2] = 128; d[k + 3] = 255
    }
  }
  x.putImageData(img, 0, 0)
  return c.toDataURL('image/png')
}

function ensureSvg() {
  if (svg) return svg
  svg = document.createElementNS(NS, 'svg')
  svg.setAttribute('width', '0'); svg.setAttribute('height', '0')
  svg.style.cssText = 'position:fixed;left:-9999px;top:-9999px;pointer-events:none'
  svg.appendChild(document.createElementNS(NS, 'defs'))
  document.body.appendChild(svg)
  return svg
}
const mk = (tag, attrs) => { const e = document.createElementNS(NS, tag); for (const k in attrs) e.setAttribute(k, attrs[k]); return e }
const CH = { r: '1 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 1 0', g: '0 0 0 0 0  0 1 0 0 0  0 0 0 0 0  0 0 0 1 0', b: '0 0 0 0 0  0 0 0 0 0  0 0 1 0 0  0 0 0 1 0' }

function build(el, rec) {
  const w = Math.round(el.offsetWidth), h = Math.round(el.offsetHeight)
  if (w < 40 || h < 30) { el.style.backdropFilter = ''; el.style.webkitBackdropFilter = ''; return }
  const cs = getComputedStyle(el)
  const r = Math.min(parseFloat(cs.borderTopLeftRadius) || 16, w / 2, h / 2)
  const bezel = Math.min(26, Math.min(w, h) / 2.6)
  const S = Math.min(46, bezel * 1.8) // 位移强度（像素）
  const f = mk('filter', { id: rec.id, x: '0', y: '0', width: String(w), height: String(h), filterUnits: 'userSpaceOnUse', 'color-interpolation-filters': 'sRGB' })
  f.appendChild(mk('feImage', { href: buildMap(w, h, r, bezel), x: '0', y: '0', width: String(w), height: String(h), preserveAspectRatio: 'none', result: 'map' }))
  // 红、绿、蓝三个通道的折射强度略有不同，边缘出现轻微的彩色色散
  ;[['r', 1], ['g', 1.07], ['b', 1.14]].forEach(([c, k]) => {
    f.appendChild(mk('feDisplacementMap', { in: 'SourceGraphic', in2: 'map', scale: String(S * k), xChannelSelector: 'R', yChannelSelector: 'G', result: 'd' + c }))
    f.appendChild(mk('feColorMatrix', { in: 'd' + c, type: 'matrix', values: CH[c], result: 'c' + c }))
  })
  f.appendChild(mk('feBlend', { in: 'cr', in2: 'cg', mode: 'screen', result: 'rg' }))
  f.appendChild(mk('feBlend', { in: 'rg', in2: 'cb', mode: 'screen' }))
  const old = svg.querySelector('#' + rec.id); if (old) old.remove()
  svg.firstChild.appendChild(f)
  const blur = el.matches('.el-dialog, .el-drawer') ? 8 : 3 // 弹窗里字多，背景模糊多一点保证可读
  const v = `blur(${blur}px) url(#${rec.id}) saturate(180%) brightness(1.05)`
  el.style.backdropFilter = v; el.style.webkitBackdropFilter = v
}

function track(el) {
  if (tracked.has(el)) return
  const rec = { id: 'lgf' + (++seq), timer: null, ro: null }
  rec.ro = new ResizeObserver(() => { clearTimeout(rec.timer); rec.timer = setTimeout(() => build(el, rec), 120) })
  rec.ro.observe(el)
  tracked.set(el, rec)
  build(el, rec)
}
function untrack(el) {
  const rec = tracked.get(el); if (!rec) return
  rec.ro.disconnect(); clearTimeout(rec.timer)
  const old = svg && svg.querySelector('#' + rec.id); if (old) old.remove()
  el.style.backdropFilter = ''; el.style.webkitBackdropFilter = ''
  tracked.delete(el)
}
function scan() {
  document.querySelectorAll(LENS_SEL).forEach(track)
  for (const el of [...tracked.keys()]) if (!el.isConnected) untrack(el)
}
function startLens() {
  ensureSvg(); scan()
  if (!mo) {
    let t = null
    mo = new MutationObserver(() => { clearTimeout(t); t = setTimeout(scan, 80) })
    mo.observe(document.body, { childList: true, subtree: true })
  }
}
function stopLens() {
  if (mo) { mo.disconnect(); mo = null }
  for (const el of [...tracked.keys()]) untrack(el)
}
