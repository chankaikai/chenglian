<script setup>
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'

/** 图片标注：画笔、矩形、椭圆、箭头、文字、马赛克、水印，颜色/粗细可选，可撤销；保存时按原格式（png/jpg）覆盖。 */
const props = defineProps({ blob: Blob, name: String, ext: String })
const emit = defineEmits(['save', 'dirty'])
const cv = ref(null)
const tool = ref('pen')
const color = ref('#e53935')
const size = ref(4)
const shapes = reactive([])
const wm = ref(null)           // 水印 {text,color}
let img = null, drawing = null, scale = 1, url = ''
const COLORS = ['#e53935', '#fb8c00', '#fdd835', '#43a047', '#1e88e5', '#8e24aa', '#212121', '#ffffff']

onMounted(() => {
  if (!props.blob) return
  url = URL.createObjectURL(props.blob)
  img = new Image()
  img.onload = () => {
    const max = 3000
    scale = Math.min(1, max / Math.max(img.naturalWidth, img.naturalHeight))
    cv.value.width = Math.round(img.naturalWidth * scale); cv.value.height = Math.round(img.naturalHeight * scale)
    render()
  }
  img.onerror = () => ElMessage.error('图片无法打开')
  img.src = url
})
onBeforeUnmount(() => { if (url) URL.revokeObjectURL(url) })

function pos(e) {
  const r = cv.value.getBoundingClientRect()
  return { x: (e.clientX - r.left) * cv.value.width / r.width, y: (e.clientY - r.top) * cv.value.height / r.height }
}
function arrow(g, a, b, w) {
  const ang = Math.atan2(b.y - a.y, b.x - a.x), h = Math.max(12, w * 4)
  g.beginPath(); g.moveTo(a.x, a.y); g.lineTo(b.x, b.y); g.stroke()
  g.beginPath(); g.moveTo(b.x, b.y); g.lineTo(b.x - h * Math.cos(ang - 0.4), b.y - h * Math.sin(ang - 0.4)); g.lineTo(b.x - h * Math.cos(ang + 0.4), b.y - h * Math.sin(ang + 0.4)); g.closePath(); g.fillStyle = g.strokeStyle; g.fill()
}
function mosaic(g, s) {
  const x = Math.min(s.a.x, s.b.x), y = Math.min(s.a.y, s.b.y), w = Math.abs(s.a.x - s.b.x), h = Math.abs(s.a.y - s.b.y)
  if (w < 2 || h < 2) return
  const bs = Math.max(8, s.size * 3)
  const t = document.createElement('canvas'); t.width = Math.max(1, Math.ceil(w / bs)); t.height = Math.max(1, Math.ceil(h / bs))
  const tg = t.getContext('2d'); tg.imageSmoothingEnabled = true
  tg.drawImage(cv.value, x, y, w, h, 0, 0, t.width, t.height)
  g.save(); g.imageSmoothingEnabled = false; g.drawImage(t, 0, 0, t.width, t.height, x, y, t.width * bs, t.height * bs); g.restore()
}
function paint(g, s) {
  g.strokeStyle = s.color; g.fillStyle = s.color; g.lineWidth = s.size; g.lineCap = 'round'; g.lineJoin = 'round'
  if (s.type === 'pen') { g.beginPath(); s.pts.forEach((p, i) => (i ? g.lineTo(p.x, p.y) : g.moveTo(p.x, p.y))); g.stroke() }
  else if (s.type === 'rect') g.strokeRect(s.a.x, s.a.y, s.b.x - s.a.x, s.b.y - s.a.y)
  else if (s.type === 'ellipse') { g.beginPath(); g.ellipse((s.a.x + s.b.x) / 2, (s.a.y + s.b.y) / 2, Math.abs(s.b.x - s.a.x) / 2, Math.abs(s.b.y - s.a.y) / 2, 0, 0, Math.PI * 2); g.stroke() }
  else if (s.type === 'arrow') arrow(g, s.a, s.b, s.size)
  else if (s.type === 'text') { g.font = `bold ${s.size * 5 + 10}px "Microsoft YaHei",sans-serif`; g.textBaseline = 'top'; g.fillText(s.text, s.a.x, s.a.y) }
  else if (s.type === 'mosaic') mosaic(g, s)
}
function render(extra) {
  const g = cv.value.getContext('2d')
  g.clearRect(0, 0, cv.value.width, cv.value.height)
  g.drawImage(img, 0, 0, cv.value.width, cv.value.height)
  shapes.forEach((s) => paint(g, s))
  if (extra) paint(g, extra)
  if (wm.value) {
    g.save(); g.globalAlpha = 0.28; g.fillStyle = wm.value.color; const fs = Math.max(18, cv.value.width / 22)
    g.font = `bold ${fs}px "Microsoft YaHei",sans-serif`; g.rotate(-Math.PI / 6)
    const stepX = g.measureText(wm.value.text).width + fs * 2, stepY = fs * 3.2, diag = cv.value.width + cv.value.height
    for (let y = -diag; y < diag; y += stepY) for (let x = -diag; x < diag; x += stepX) g.fillText(wm.value.text, x, y)
    g.restore()
  }
}
function down(e) {
  if (!img) return
  const p = pos(e)
  if (tool.value === 'text') {
    const t = window.prompt('输入文字')
    if (t) { shapes.push({ type: 'text', color: color.value, size: size.value, a: p, text: t }); emit('dirty'); render() }
    return
  }
  drawing = { type: tool.value, color: color.value, size: size.value, a: p, b: p, pts: [p] }
  cv.value.setPointerCapture(e.pointerId)
}
function move(e) {
  if (!drawing) return
  const p = pos(e); drawing.b = p
  if (drawing.type === 'pen') drawing.pts.push(p)
  render(drawing.type === 'mosaic' ? null : drawing)
  if (drawing.type === 'mosaic') { const g = cv.value.getContext('2d'); g.save(); g.strokeStyle = '#6c7bff'; g.setLineDash([6, 4]); g.strokeRect(drawing.a.x, drawing.a.y, p.x - drawing.a.x, p.y - drawing.a.y); g.restore() }
}
function up() {
  if (!drawing) return
  shapes.push(drawing); drawing = null; emit('dirty'); render()
}
function undo() { shapes.pop(); emit('dirty'); render() }
function addWatermark() {
  const t = window.prompt('水印文字（留空清除水印）', wm.value ? wm.value.text : '仅限内部使用')
  if (t === null) return
  wm.value = t ? { text: t, color: color.value } : null; emit('dirty'); render()
}
function toBlob(type) {
  return new Promise((res) => cv.value.toBlob(res, type, 0.92))
}
async function save() {
  const type = props.ext === 'png' ? 'image/png' : 'image/jpeg'
  emit('save', await toBlob(type))
}
async function exportAs(fmt) {
  const b = await toBlob(fmt === 'png' ? 'image/png' : 'image/jpeg')
  import('../../utils/nexus').then((m) => m.download(b, (props.name || '图片').replace(/\.\w+$/, '') + (fmt === 'png' ? '.png' : '.jpg')))
}
async function pdf() {
  const u = cv.value.toDataURL('image/png')
  import('../../utils/nexus').then((m) => m.printAsPdf(`<img src="${u}" style="max-width:100%">`, props.name))
}
defineExpose({ save, pdf })
</script>

<template>
  <div class="ie">
    <div class="wd-bar">
      <button v-for="t in [['pen', '画笔'], ['rect', '矩形'], ['ellipse', '椭圆'], ['arrow', '箭头'], ['text', '文字'], ['mosaic', '马赛克']]" :key="t[0]" :class="{ on: tool === t[0] }" @click="tool = t[0]">{{ t[1] }}</button>
      <button @click="addWatermark">水印</button><i />
      <span v-for="c in COLORS" :key="c" class="ie-c" :class="{ on: color === c }" :style="{ background: c }" @click="color = c" />
      <input v-model="color" type="color" class="ie-pick" title="自定义颜色" /><i />
      <label>粗细<input v-model.number="size" type="range" min="2" max="16" /></label><i />
      <button :disabled="!shapes.length" @click="undo">撤销</button>
      <button @click="exportAs('png')">另存 PNG</button><button @click="exportAs('jpg')">另存 JPEG</button>
    </div>
    <div class="ie-stage"><canvas ref="cv" @pointerdown="down" @pointermove="move" @pointerup="up" @pointercancel="up" /></div>
  </div>
</template>

<style>
.ie { display: flex; flex-direction: column; height: 100%; min-height: 0; }
.ie-stage { flex: 1; overflow: auto; background: repeating-conic-gradient(#e9edf7 0 25%, #f6f8fd 0 50%) 0 0 / 20px 20px; border-radius: 12px; display: grid; place-items: center; padding: 12px; }
.ie-stage canvas { max-width: 100%; max-height: 100%; touch-action: none; cursor: crosshair; box-shadow: 0 6px 24px rgba(40,60,140,.2); background: #fff; }
.ie-c { width: 20px; height: 20px; border-radius: 50%; border: 2px solid #fff; box-shadow: 0 0 0 1px rgba(0,0,0,.2); cursor: pointer; } .ie-c.on { box-shadow: 0 0 0 2px #6c7bff; }
.ie-pick { width: 28px; height: 24px; border: 0; padding: 0; background: none; cursor: pointer; }
.wd-bar label input[type=range] { width: 80px; }
</style>
