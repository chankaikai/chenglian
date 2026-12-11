<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PptSlide from './PptSlide.vue'
import { W, H, uid, textBox, blankSlide, blankModel, fromPptx, toPptx, elStyle, cssText } from '../../utils/ppt'

const props = defineProps({ blob: Blob, name: String })
const emit = defineEmits(['save', 'dirty'])

const model = ref({ slides: [blankSlide()] })
const cur = ref(0)
const selId = ref(null)
const editId = ref(null)
const scale = ref(0.8)
const wrap = ref(null)
const ready = ref(false)
const presenting = ref(false)
const pIndex = ref(0)
const pScale = ref(1)
let undo = [], redo = [], clip = ''
let ro = null

const slide = computed(() => model.value.slides[cur.value])
const sel = computed(() => (slide.value ? slide.value.els.find((e) => e.id === selId.value) : null))

onMounted(async () => {
  try {
    model.value = props.blob && props.blob.size ? await fromPptx(props.blob) : blankModel()
  } catch (e) { ElMessage.error('这个 PPT 文件无法解析，已打开空白页（不会覆盖原文件，除非你点保存）'); model.value = blankModel() }
  ready.value = true
  await nextTick(); fit()
  ro = new ResizeObserver(fit); wrap.value && ro.observe(wrap.value)
  window.addEventListener('keydown', onKey); document.addEventListener('fullscreenchange', onFs)
})
onBeforeUnmount(() => { ro && ro.disconnect(); window.removeEventListener('keydown', onKey); document.removeEventListener('fullscreenchange', onFs); window.removeEventListener('resize', fitP); stopMove() })

function fit() {
  if (!wrap.value) return
  const w = wrap.value.clientWidth - 32, h = wrap.value.clientHeight - 32
  scale.value = Math.max(0.3, Math.min(w / W, h / H, 1.6))
}

// ---------- 历史
const snap = () => JSON.stringify(model.value)
function push() { undo.push(snap()); if (undo.length > 60) undo.shift(); redo = []; emit('dirty') }
function doUndo() { if (!undo.length) return; redo.push(snap()); model.value = JSON.parse(undo.pop()); fixSel(); emit('dirty') }
function doRedo() { if (!redo.length) return; undo.push(snap()); model.value = JSON.parse(redo.pop()); fixSel(); emit('dirty') }
function fixSel() { if (cur.value >= model.value.slides.length) cur.value = model.value.slides.length - 1; if (!sel.value) selId.value = null }

// ---------- 幻灯片
function addSlide() { push(); model.value.slides.splice(cur.value + 1, 0, blankSlide()); cur.value++; selId.value = null }
function dupSlide() { push(); const c = JSON.parse(JSON.stringify(slide.value)); c.id = uid(); c.els.forEach((e) => { e.id = uid() }); model.value.slides.splice(cur.value + 1, 0, c); cur.value++ }
function delSlide() {
  if (model.value.slides.length === 1) return ElMessage.warning('至少保留一页')
  push(); model.value.slides.splice(cur.value, 1); cur.value = Math.min(cur.value, model.value.slides.length - 1); selId.value = null
}
function moveSlide(d) {
  const i = cur.value, j = i + d, a = model.value.slides
  if (j < 0 || j >= a.length) return
  push(); [a[i], a[j]] = [a[j], a[i]]; cur.value = j
}
function setBg(v) { push(); slide.value.bg = v }

// ---------- 元素
function add(el) { push(); slide.value.els.push(el); selId.value = el.id }
function addText() { add(textBox()) }
function addShape(type) { add({ id: uid(), type, x: 360, y: 190, w: 240, h: 160, text: '', size: 24, color: '#ffffff', bold: false, italic: false, align: 'center', fill: '#4f6bff', line: '' }) }
function addImage() {
  const i = document.createElement('input'); i.type = 'file'; i.accept = 'image/png,image/jpeg,image/gif,image/webp'
  i.onchange = () => {
    const f = i.files[0]; if (!f) return
    if (f.size > 5 * 1048576) return ElMessage.warning('单张图片请控制在 5MB 以内')
    const r = new FileReader()
    r.onload = () => {
      const im = new Image()
      im.onload = () => { const k = Math.min(1, 640 / im.width, 400 / im.height); add({ id: uid(), type: 'image', x: Math.round((W - im.width * k) / 2), y: Math.round((H - im.height * k) / 2), w: Math.round(im.width * k), h: Math.round(im.height * k), src: r.result }) }
      im.src = r.result
    }
    r.readAsDataURL(f)
  }
  i.click()
}
function patch(o) { if (!sel.value) return; push(); Object.assign(sel.value, o) }
function del() { if (!sel.value) return; push(); slide.value.els = slide.value.els.filter((e) => e.id !== selId.value); selId.value = null }
function dup() { if (!sel.value) return; push(); const c = { ...sel.value, id: uid(), x: sel.value.x + 20, y: sel.value.y + 20 }; slide.value.els.push(c); selId.value = c.id }
function layer(top) { if (!sel.value) return; push(); const a = slide.value.els, i = a.findIndex((e) => e.id === selId.value), [e] = a.splice(i, 1); top ? a.push(e) : a.unshift(e) }

// ---------- 拖动与缩放
let mv = null
function startMove(ev, el, mode) {
  if (editId.value === el.id) return
  ev.preventDefault(); ev.stopPropagation()
  selId.value = el.id
  mv = { el, mode, sx: ev.clientX, sy: ev.clientY, ox: el.x, oy: el.y, ow: el.w, oh: el.h, pushed: false }
  window.addEventListener('pointermove', onMove); window.addEventListener('pointerup', stopMove)
}
function onMove(ev) {
  if (!mv) return
  const dx = (ev.clientX - mv.sx) / scale.value, dy = (ev.clientY - mv.sy) / scale.value
  if (!mv.pushed && (Math.abs(dx) > 1 || Math.abs(dy) > 1)) { push(); mv.pushed = true }
  if (!mv.pushed) return
  const e = mv.el, m = mv.mode
  if (m === 'move') { e.x = Math.round(mv.ox + dx); e.y = Math.round(mv.oy + dy); return }
  let x = mv.ox, y = mv.oy, w = mv.ow, h = mv.oh
  if (m.includes('e')) w = mv.ow + dx
  if (m.includes('s')) h = mv.oh + dy
  if (m.includes('w')) { w = mv.ow - dx; x = mv.ox + dx }
  if (m.includes('n')) { h = mv.oh - dy; y = mv.oy + dy }
  if (w < 20) { if (m.includes('w')) x -= 20 - w; w = 20 }
  if (h < 20) { if (m.includes('n')) y -= 20 - h; h = 20 }
  Object.assign(e, { x: Math.round(x), y: Math.round(y), w: Math.round(w), h: Math.round(h) })
}
function stopMove() { mv = null; window.removeEventListener('pointermove', onMove); window.removeEventListener('pointerup', stopMove) }

async function startEdit(el) {
  if (el.type === 'image') return
  selId.value = el.id; editId.value = el.id
  await nextTick()
  const d = document.getElementById('ppt-edit-' + el.id)
  if (d) { d.focus(); const r = document.createRange(); r.selectNodeContents(d); const s = window.getSelection(); s.removeAllRanges(); s.addRange(r) }
}
function endEdit(ev, el) {
  const t = ev.target.innerText.replace(/\n$/, '')
  if (t !== el.text) { push(); el.text = t }
  editId.value = null
}

function onKey(ev) {
  if (presenting.value) return presentKey(ev)
  const tag = (ev.target.tagName || '').toLowerCase()
  if (editId.value || ['input', 'textarea', 'select'].includes(tag) || ev.target.isContentEditable) return
  const c = ev.ctrlKey || ev.metaKey
  if (c && ev.key.toLowerCase() === 'z') { ev.preventDefault(); ev.shiftKey ? doRedo() : doUndo() }
  else if (c && ev.key.toLowerCase() === 'y') { ev.preventDefault(); doRedo() }
  else if (c && ev.key.toLowerCase() === 'd') { ev.preventDefault(); dup() }
  else if (c && ev.key.toLowerCase() === 'c' && sel.value) { ev.preventDefault(); clip = JSON.stringify(sel.value); ElMessage.info('已复制') }
  else if (c && ev.key.toLowerCase() === 'x' && sel.value) { ev.preventDefault(); clip = JSON.stringify(sel.value); del() }
  else if (c && ev.key.toLowerCase() === 'v' && clip) { ev.preventDefault(); const e = JSON.parse(clip); e.id = uid(); e.x += 24; e.y += 24; add(e); clip = JSON.stringify(e) }
  else if (c && ev.key.toLowerCase() === 'm') { ev.preventDefault(); addSlide() }
  else if (c && ev.key.toLowerCase() === 'a' && slide.value.els.length) { ev.preventDefault(); selId.value = slide.value.els[slide.value.els.length - 1].id }
  else if (ev.key === 'PageDown') { ev.preventDefault(); cur.value = Math.min(model.value.slides.length - 1, cur.value + 1); selId.value = null }
  else if (ev.key === 'PageUp') { ev.preventDefault(); cur.value = Math.max(0, cur.value - 1); selId.value = null }
  else if (ev.key === 'F5') { ev.preventDefault(); present() }
  else if (ev.key === 'Escape') { selId.value = null }
  else if (sel.value && (ev.key === 'Delete' || ev.key === 'Backspace')) { ev.preventDefault(); del() }
  else if (sel.value && ev.key.startsWith('Arrow')) {
    ev.preventDefault(); const s = ev.shiftKey ? 10 : 1
    push(); if (ev.key === 'ArrowLeft') sel.value.x -= s; if (ev.key === 'ArrowRight') sel.value.x += s; if (ev.key === 'ArrowUp') sel.value.y -= s; if (ev.key === 'ArrowDown') sel.value.y += s
  }
}

// ---------- 放映
async function present() {
  pIndex.value = cur.value; presenting.value = true; fitP()
  window.addEventListener('resize', fitP)
  try { await document.documentElement.requestFullscreen() } catch { /* 不支持全屏时仍可放映 */ }
}
function fitP() { pScale.value = Math.min(window.innerWidth / W, window.innerHeight / H) }
function endPresent() {
  presenting.value = false; window.removeEventListener('resize', fitP)
  if (document.fullscreenElement) document.exitFullscreen().catch(() => {})
}
function pgo(d) { const n = pIndex.value + d; if (n >= model.value.slides.length) return endPresent(); if (n >= 0) pIndex.value = n }
function presentKey(ev) {
  if (ev.key === 'Escape') endPresent()
  else if (['ArrowRight', 'ArrowDown', 'PageDown', ' ', 'Enter'].includes(ev.key)) { ev.preventDefault(); pgo(1) }
  else if (['ArrowLeft', 'ArrowUp', 'PageUp', 'Backspace'].includes(ev.key)) { ev.preventDefault(); pgo(-1) }
}
function onFs() { if (!document.fullscreenElement && presenting.value) endPresent() }

// ---------- 输出
async function save() {
  const b = await toPptx(model.value)
  emit('save', b)
  return b
}
function pdf() {
  const esc = (s) => String(s || '').replace(/[&<>]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' })[c])
  const pages = model.value.slides.map((s) => `<div class="pg" style="background:${s.bg}">` + s.els.map((e) => e.type === 'image' ? `<img src="${e.src}" style="${cssText(elStyle(e))}">` : `<div style="${cssText(elStyle(e))}">${esc(e.text)}</div>`).join('') + '</div>').join('')
  const w = window.open('', '_blank')
  if (!w) return ElMessage.warning('浏览器拦截了弹出窗口，请允许后重试')
  w.document.open(); w.document.write(`<!DOCTYPE html><html><head><meta charset="utf-8"><title>${esc(props.name)}</title><style>@page{size:960px 540px;margin:0}html,body{margin:0}.pg{width:960px;height:540px;position:relative;overflow:hidden;page-break-after:always;-webkit-print-color-adjust:exact;print-color-adjust:exact}</style></head><body>${pages}</body></html>`); w.document.close()
  w.focus(); setTimeout(() => w.print(), 500)
}
defineExpose({ save, pdf, present })
</script>

<template>
  <div v-if="ready" class="pp">
    <div class="wd-bar pp-bar">
      <button @click="addSlide">＋ 新页</button><button @click="dupSlide">复制页</button><button @click="delSlide">删除页</button>
      <button @click="moveSlide(-1)">↑</button><button @click="moveSlide(1)">↓</button><i />
      <button @click="addText">文本框</button><button @click="addShape('rect')">矩形</button><button @click="addShape('ellipse')">圆/椭圆</button><button @click="addImage">图片</button><i />
      <button @click="doUndo">↶</button><button @click="doRedo">↷</button><i />
      <label title="页面背景">背景<input type="color" :value="slide.bg" @input="(e) => setBg(e.target.value)" /></label><i />
      <button class="on" @click="present">▶ 放映</button>
    </div>
    <div v-if="sel" class="wd-bar pp-bar">
      <template v-if="sel.type !== 'image'">
        <label>字号<input type="number" min="8" max="200" :value="sel.size" style="width:56px" @change="(e) => patch({ size: Math.max(8, Math.min(200, +e.target.value || 20)) })" /></label>
        <label>文字<input type="color" :value="sel.color" @input="(e) => patch({ color: e.target.value })" /></label>
        <button :class="{ on: sel.bold }" @click="patch({ bold: !sel.bold })"><b>B</b></button><button :class="{ on: sel.italic }" @click="patch({ italic: !sel.italic })"><em>I</em></button>
        <button :class="{ on: sel.align === 'left' }" @click="patch({ align: 'left' })">左</button><button :class="{ on: sel.align === 'center' }" @click="patch({ align: 'center' })">中</button><button :class="{ on: sel.align === 'right' }" @click="patch({ align: 'right' })">右</button><i />
        <label>填充<input type="color" :value="sel.fill || '#ffffff'" @input="(e) => patch({ fill: e.target.value })" /></label><button @click="patch({ fill: '' })">无填充</button>
        <label>边框<input type="color" :value="sel.line || '#000000'" @input="(e) => patch({ line: e.target.value })" /></label><button @click="patch({ line: '' })">无边框</button><i />
      </template>
      <button @click="layer(true)">置顶</button><button @click="layer(false)">置底</button><button @click="dup">复制</button><button @click="del">删除</button>
    </div>
    <div class="pp-main">
      <div class="pp-thumbs">
        <div v-for="(s, i) in model.slides" :key="s.id" class="pp-th" :class="{ on: i === cur }" @click="cur = i; selId = null">
          <span class="pp-no">{{ i + 1 }}</span><PptSlide :slide="s" :scale="0.16" />
        </div>
      </div>
      <div ref="wrap" class="pp-stage-wrap" @pointerdown.self="selId = null">
        <div class="pp-stage" :style="{ width: W * scale + 'px', height: H * scale + 'px' }" @pointerdown.self="selId = null">
          <div class="pp-inner" :style="{ width: W + 'px', height: H + 'px', background: slide.bg, transform: `scale(${scale})` }" @pointerdown.self="selId = null">
            <template v-for="e in slide.els" :key="e.id">
              <img v-if="e.type === 'image'" :src="e.src" :style="elStyle(e)" draggable="false" class="pp-el" :class="{ sel: e.id === selId }" @pointerdown="(ev) => startMove(ev, e, 'move')" />
              <div v-else-if="editId === e.id" :id="'ppt-edit-' + e.id" :style="{ ...elStyle(e), outline: '2px solid #4f6bff', userSelect: 'text', cursor: 'text' }" contenteditable="plaintext-only" @blur="(ev) => endEdit(ev, e)" @keydown.esc="(ev) => ev.target.blur()">{{ e.text }}</div>
              <div v-else :style="elStyle(e)" class="pp-el" :class="{ sel: e.id === selId }" @pointerdown="(ev) => startMove(ev, e, 'move')" @dblclick="startEdit(e)">{{ e.text }}</div>
            </template>
            <template v-if="sel && editId !== sel.id">
              <i v-for="m in ['nw', 'ne', 'sw', 'se']" :key="m" class="pp-h" :class="'h-' + m"
                 :style="{ left: (m.includes('w') ? sel.x : sel.x + sel.w) - 7 + 'px', top: (m.includes('n') ? sel.y : sel.y + sel.h) - 7 + 'px' }" @pointerdown="(ev) => startMove(ev, sel, m)" />
            </template>
          </div>
        </div>
      </div>
    </div>
    <div v-if="presenting" class="pp-show" @click="pgo(1)" @contextmenu.prevent="pgo(-1)">
      <PptSlide :slide="model.slides[pIndex]" :scale="pScale" />
      <div class="pp-hint">{{ pIndex + 1 }} / {{ model.slides.length }}　· 点击/→ 下一页　· ← 上一页　· Esc 退出</div>
    </div>
  </div>
</template>

<style>
.pp { display: flex; flex-direction: column; height: 100%; min-height: 0; gap: 6px; }
.pp-bar { margin-bottom: 0 !important; }
.pp-main { flex: 1; display: flex; gap: 10px; min-height: 0; }
.pp-thumbs { width: 176px; overflow: auto; display: flex; flex-direction: column; gap: 8px; padding: 6px; background: rgba(255,255,255,.55); border-radius: 12px; }
.pp-th { position: relative; border: 2px solid transparent; border-radius: 6px; cursor: pointer; background: #fff; line-height: 0; }
.pp-th.on { border-color: #4f6bff; } .pp-no { position: absolute; left: 4px; top: 2px; font-size: 12px; line-height: 1.2; color: #667; z-index: 2; background: rgba(255,255,255,.8); padding: 0 3px; border-radius: 3px; }
.pp-stage-wrap { flex: 1; min-width: 0; display: grid; place-items: center; background: rgba(120,140,200,.14); border-radius: 12px; overflow: auto; }
.pp-stage { position: relative; box-shadow: 0 6px 24px rgba(40,60,140,.2); background: #fff; flex: none; }
.pp-inner { position: absolute; left: 0; top: 0; transform-origin: 0 0; overflow: hidden; }
.pp-el { cursor: move; } .pp-el.sel { outline: 2px solid #4f6bff; outline-offset: 0; }
.pp-h { position: absolute; width: 14px; height: 14px; background: #fff; border: 2px solid #4f6bff; border-radius: 3px; z-index: 9; }
.h-nw, .h-se { cursor: nwse-resize; } .h-ne, .h-sw { cursor: nesw-resize; }
.pp-show { position: fixed; inset: 0; background: #000; z-index: 4000; display: grid; place-items: center; cursor: pointer; }
.pp-hint { position: fixed; bottom: 8px; left: 0; right: 0; text-align: center; color: rgba(255,255,255,.35); font-size: 12px; pointer-events: none; }
</style>
