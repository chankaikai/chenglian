<template><canvas ref="cv" class="scene"></canvas></template>

<script setup>
// 登录页场景：整屏一颗由点阵组成的地球，发光弧线从呼和浩特和各大城市跳向世界各地，
// 弧线落点泛起涟漪；外圈有倾斜的卫星轨道；底部是 8 个环节的数据链，单据沿链流动。
// 随站点主题自动切换深色（星空发光）/ 浅色（晴空淡彩）。开场：地球快速旋转着浮现并逐渐减速。
import { onBeforeUnmount, onMounted, ref } from 'vue'

const MASK = 'AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAD4AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAP//D///+AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAB//3/////AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAB/+f/////AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA8AP////+AAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAf///+AAAAAAAAHwAAH/gAAAAAAAAAAAAAAAAAAAAD///+AAAAAAAAPAAP//4AAAAAAAAAAAAAAHAA/4AB///+AAAAAAAA+AH////+AAAAAAAAAAAAB/4AP/AB///8AAAAAAAB4H////////+AAAAA//h/AD4AD/4A///gAAAA/4AAAH/////////8PgAD/////D8D8P+A//8AAAAD//h///////////////AH////////+D/gf/gAAAAH//9///////////////AH////////8H/Af+AP4AAf//////////////////AD////////wA+AP8AHgAA/j////////////////8AD////////AIAAH4AAAAD/H////////////////wAB///////8APAABwAAAAH/H//////////////+DAAAfgH////4APuAAAAAAAD/D////////////+OfAAAAeAA////8AP/AAAAAAMAOD////////////8APgAABwAAP////gH/gAAAAAOAsP////////////4APAAACAAAH////8P/4AAAAAiAgf////////////wAPAAAAAAAD////+f/8AAAAB3D//////////////wAMAAAAAAAB///////+AAAABHn//////////////5AIAAAAAAAA///////yAAAAAI///////////////9AAAAAAAAAAP/////+HAAAAAB///////////////8AAAAAAAAAAP/////+DgAAAAD///////////////4AAAAAAAAAAf//////gAAAAAB///3/x/////////wAAAAAAAAAAf/////yAAAAAAB/z/gPh/////////jgAAAAAAAAAf/////gAAAAAA/wY/gDh////////8HAAAAAAAAAAf/////AAAAAAA/gOf3/x////////wAAAAAAAAAAAP////8AAAAAAA/ABc//5///////3wGAAAAAAAAAAP////8AAAAAAA/ACM//4///////ggEAAAAAAAAAAH////4AAAAAAAMPgAf/////////4wcAAAAAAAAAAH////4AAAAAAAN/gAA/////////wz4AAAAAAAAAAB////wAAAAAAAf/gAA/////////wBAAAAAAAAAAAA////gAAAAAAA///gB/////////4EAAAAAAAAAAAAf///AAAAAAAB///v//////////4AAAAAAAAAAAAAX/4DAAAAAAAB//////3///////4AAAAAAAAAAAAAL/gBgAAAAAAD////9/z///////4AAAAAAAAAAAAAB/gBgAAAAAAH////+/8P//////wAAAAAAAAAAAAAE/gAAAAAAAAP////+f8wP/////gAAAAAAAAAAAAACfgAAAAAAAAf/////f/4H/////IAAAAAAAAAAAAAAPgAQAAAAAAf/////v/8D/+f/4AAAAAAAAAAAAAAAPwwMAAAAAAf/////n/4A/8P+AAAAAAAAAAAAAAAAHxwBwAAAAAf/////n/wAfwH+AAAAAAAAAAAAAAAAB/gAAAAAAAf/////z/AAfgH+AIAAAAAAAAAAAAAAAD8AAAAAAAf/////z8AAfAB/AIAAAAAAAAAAAAAAAB+AAAAAAA//////5wAAPAB/gMAAAAAAAAAAAAAAAAMAAAAAAAf/////8AAAPAAvgAAAAAAAAAAAAAAAAAEBgAAAAAP//////MAAOAAvAAAAAAAAAAAAAAAAAAGD/wAAAAH//////8AAGAAiAAAAAAAAAAAAAAAAAAB3/4AAAAD//////8AAFAAgADAAAAAAAAAAAAAAAAAP/8AAAAB//////4AABAAgADAAAAAAAAAAAAAAAAAP//gAAAA+D////wAAAAAQDgAAAAAAAAAAAAAAAAAP//wAAAAAA////wAAAADYDgAAAAAAAAAAAAAAAAAP//wAAAAAA////gAAAABofgAAAAAAAAAAAAAAAAAf//4AAAAAA////AAAAAAwfMAAAAAAAAAAAAAAAAAf//8AAAAAA///8AAAAAA4fIAAAAAAAAAAAAAAAAAf///wAAAAAf//4AAAAAAcPMD4AAAAAAAAAAAAAAA////+AAAAAP//wAAAAAAOCIB/AAAAAAAAAAAAAAA/////AAAAAP//wAAAAAAGAAAfwAAAAAAAAAAAAAAf////gAAAAP//wAAAAAADwAAPwAAAAAAAAAAAAAAf////gAAAAH//wAAAAAAAMAAO4AAAAAAAAAAAAAAP////AAAAAH//4AAAAAAAAAAAMAAAAAAAAAAAAAAP///+AAAAAH//4AAAAAAAAAAAAAAAAAAAAAAAAAAH///+AAAAAH//4IAAAAAAAAHiAAAAAAAAAAAAAAAH///8AAAAAP//4IAAAAAAAAnjAAAAAAAAAAAAAAAD///8AAAAAP//w8AAAAAAAB/jgAAAAAAAAAAAAAAA///8AAAAAP//g4AAAAAAAD//gAAAAAAAAAAAAAAAf//8AAAAAP//B4AAAAAAAH//gAAAAAAAAAAAAAAAf//4AAAAAH/+B4AAAAAAAf//4AAAAAAAAAAAAAAAf//4AAAAAH//BwAAAAAAD///8AAAAAAAAAAAAAAAf//AAAAAAD/+BwAAAAAAD///+AAAAAAAAAAAAAAAf/+AAAAAAD/8AgAAAAAAD////AAAAAAAAAAAAAAAf/8AAAAAAD/8AAAAAAAAD////AAAAAAAAAAAAAAA//8AAAAAAB/8AAAAAAAAD////AAAAAAAAAAAAAAA//4AAAAAAB/4AAAAAAAAB////AAAAAAAAAAAAAAA//wAAAAAAA/wAAAAAAAAB////AAAAAAAAAAAAAAA//gAAAAAAA/gAAAAAAAAB/h/+AAAAAAAAAAAAAAA//AAAAAAAA/AAAAAAAAAB8A/+AAAAAAAAAAAAAAB/8AAAAAAAAAAAAAAAAAAAAAf8AAQAAAAAAAAAAAB/8AAAAAAAAAAAAAAAAAAAAAH8AAIAAAAAAAAAAAB/wAAAAAAAAAAAAAAAAAAAAAA4AAOAAAAAAAAAAAB/gAAAAAAAAAAAAAAAAAAAAAAAAAMAAAAAAAAAAAB/AAAAAAAAAAAAAAAAAAAAAAAYAAwAAAAAAAAAAAB+AAAAAAAAAAAAAAAAAAAAAAAYABwAAAAAAAAAAAD8AAAAAAAAAAAAAAAAAAAAAAAAADAAAAAAAAAAAAD8AAAAAAAAAAAAAAAAAAAAAAAAAGAAAAAAAAAAAAD4AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAD4AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAADwAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABwAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA4AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABwAAAAAAAAAAAAAH/////8AAAAAAAAAAAAAAAAAAHwAAAAAAAAAAA//////////8AAAAAAAAAAAAAAAAfgAAAAAAAAH//////////////wAAAAAAAAAAAAAB/wAAAAAf//////////////////wAAAAAAAAAAD///8AAAD////////////////////8AAAAAAA////////AAA//////////////////////gAAAAH/////////8AH//////////////////////4AAH////////////h///////////////////////+////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////'
const NX = 240, NY = 120, RES = 1.5
const STAGES = [
  ['需求发布', '采购方发布需求，供应商在线响应'], ['报价比价', '价格、交期、历史评分一目了然'], ['订单接收', '供应商确认接单并反馈生产进度'],
  ['发货审核', '仓储核对发货申请，生成物流单'], ['在途跟踪', '节点实时更新，延迟自动预警'], ['收货验收', '实收数量、验收结果和照片留痕'],
  ['退换货', '不合格品走退换货流程'], ['对账结算', '验收后自动生成对账单，双方确认结算']
]
// [名称, 经度, 纬度]。第一个是总部所在地呼和浩特。
const CITIES = [['呼和浩特', 111.7, 40.8], ['上海', 121.5, 31.2], ['北京', 116.4, 39.9], ['深圳', 114.1, 22.5], ['新加坡', 103.8, 1.35], ['东京', 139.7, 35.7],
  ['首尔', 127, 37.6], ['孟买', 72.9, 19.1], ['新德里', 77.2, 28.6], ['迪拜', 55.3, 25.2], ['伊斯坦布尔', 29, 41], ['莫斯科', 37.6, 55.8], ['伦敦', -0.1, 51.5],
  ['巴黎', 2.35, 48.9], ['法兰克福', 8.7, 50.1], ['鹿特丹', 4.5, 51.9], ['拉各斯', 3.4, 6.5], ['开罗', 31.2, 30], ['内罗毕', 36.8, -1.3], ['约翰内斯堡', 28, -26.2],
  ['开普敦', 18.4, -33.9], ['圣保罗', -46.6, -23.5], ['布宜诺斯艾利斯', -58.4, -34.6], ['圣地亚哥', -70.7, -33.4], ['墨西哥城', -99.1, 19.4], ['洛杉矶', -118.2, 34],
  ['旧金山', -122.4, 37.8], ['芝加哥', -87.6, 41.9], ['纽约', -74, 40.7], ['多伦多', -79.4, 43.7], ['悉尼', 151.2, -33.9], ['墨尔本', 145, -37.8], ['奥克兰', 174.8, -36.8],
  ['雅加达', 106.8, -6.2], ['曼谷', 100.5, 13.8], ['胡志明市', 106.7, 10.8], ['马尼拉', 121, 14.6], ['台北', 121.5, 25], ['利雅得', 46.7, 24.7], ['温哥华', -123.1, 49.3]]

const cv = ref(null)
const reduce = typeof matchMedia !== 'undefined' && matchMedia('(prefers-reduced-motion: reduce)').matches
let ctx, W = 0, H = 0, dpr = 1, raf = 0, t0 = 0, last = 0, mo
let dark = true, R = 300, cx = 0, cy = 0
let mx = 0, my = 0, tx = 0, ty = 0, mouse = null, hover = -1
let land = null, dots = null, dotRnd = null, nDots = 0, stars = [], cityV = [], arcs = [], ripples = [], spawn = 0, shoot = null, shootT = 4
let hubs = [], packets = [], pulses = [], lit = [], pspawn = 0
let bx = null, by = null

const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v))
const ease = (x) => 1 - Math.pow(1 - x, 3)
const rad = (d) => d * Math.PI / 180
const hue = (i) => (i === 7 ? 160 : 215 + i * 14)
const small = () => W < 560

function decode() {
  const bin = atob(MASK), bits = new Uint8Array(NX * NY)
  for (let i = 0; i < NX * NY; i++) bits[i] = (bin.charCodeAt(i >> 3) >> (7 - (i & 7))) & 1
  land = bits
}
const isLand = (lat, lon) => land[clamp(Math.floor((90 - lat) / RES), 0, NY - 1) * NX + (Math.floor((lon + 180) / RES) % NX + NX) % NX] === 1
const vec = (lon, lat) => { const a = rad(lat), o = rad(lon); return [Math.cos(a) * Math.sin(o), Math.sin(a), Math.cos(a) * Math.cos(o)] }

function build() {
  // 斐波那契球面均匀取点，只保留落在陆地上的
  const N = Math.max(3000, Math.floor(4 * Math.PI * R * R / 56)), g = Math.PI * (3 - Math.sqrt(5)), arr = []
  for (let i = 0; i < N; i++) {
    const y = 1 - 2 * (i + 0.5) / N, r = Math.sqrt(1 - y * y), th = g * i
    const x = Math.cos(th) * r, z = Math.sin(th) * r
    const lat = Math.asin(y) * 180 / Math.PI, lon = Math.atan2(x, z) * 180 / Math.PI
    if (isLand(lat, lon)) arr.push(x, y, z)
  }
  dots = new Float32Array(arr); nDots = dots.length / 3
  dotRnd = new Float32Array(nDots); for (let i = 0; i < nDots; i++) dotRnd[i] = Math.random()
  bx = new Float32Array(nDots * 2 * 4); by = new Float32Array(nDots * 2 * 4)
}

function layout() {
  dpr = Math.min(window.devicePixelRatio || 1, 2)
  W = window.innerWidth; H = window.innerHeight
  cv.value.width = W * dpr; cv.value.height = H * dpr
  cv.value.style.width = W + 'px'; cv.value.style.height = H + 'px'
  ctx = cv.value.getContext('2d'); ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  R = Math.min(H * 0.45, W * 0.44); cx = W / 2; cy = W < 700 ? H * 0.4 : H * 0.47
  build()
  stars = Array.from({ length: Math.round(clamp(W * H / 9000, 60, 220)) }, () => ({ x: Math.random() * W, y: Math.random() * H, r: Math.random() * 1.3 + .3, p: Math.random() * 6.3, s: .5 + Math.random() * 1.6 }))
  const pad = Math.max(28, W * 0.06), base = H - 44, amp = Math.min(10, H * 0.014)
  hubs = STAGES.map((s, i) => ({ x: pad + (W - pad * 2) * i / 7, y: base + Math.sin(i * 0.9 + 0.4) * amp, n: s[0], d: s[1], k: i }))
}

// 世界坐标(单位球) -> 屏幕。返回 [sx, sy, z, hidden]
let CR = 1, SR = 0, CT = 1, ST = 0
function setView(rot, tilt) { CR = Math.cos(rot); SR = Math.sin(rot); CT = Math.cos(tilt); ST = Math.sin(tilt) }
function proj(x, y, z, r, out) {
  const x1 = x * CR + z * SR, z1 = -x * SR + z * CR
  const y2 = y * CT - z1 * ST, z2 = y * ST + z1 * CT
  out[0] = cx + x1 * r * R * scl; out[1] = cy - y2 * r * R * scl; out[2] = z2
  out[3] = z2 < 0 && Math.hypot(x1, y2) * r < 1 ? 1 : 0
}
let scl = 1

const ARC = [['#60a5fa', '#2563eb'], ['#a78bfa', '#7c3aed'], ['#34d399', '#059669'], ['#f472b6', '#db2777'], ['#fbbf24', '#d97706']]
function slerp(a, b, t, w) { const s = Math.sin(w), k1 = Math.sin((1 - t) * w) / s, k2 = Math.sin(t * w) / s; return [a[0] * k1 + b[0] * k2, a[1] * k1 + b[1] * k2, a[2] * k1 + b[2] * k2] }

function spawnArc(rot, tilt) {
  setView(rot, tilt); const o = [0, 0, 0, 0]
  const front = (i) => { proj(cityV[i][0], cityV[i][1], cityV[i][2], 1, o); return o[2] > -0.15 }
  for (let tries = 0; tries < 24; tries++) {
    const a = Math.random() < 0.4 ? 0 : Math.floor(Math.random() * CITIES.length), b = Math.floor(Math.random() * CITIES.length)
    if (a === b || !front(a) || !front(b)) continue
    const va = cityV[a], vb = cityV[b], w = Math.acos(clamp(va[0] * vb[0] + va[1] * vb[1] + va[2] * vb[2], -1, 1))
    if (w < 0.25) continue
    const h = 0.14 + 0.42 * w / Math.PI, pts = []
    for (let i = 0; i <= 56; i++) { const t = i / 56, p = slerp(va, vb, t, w), r = 1 + h * Math.sin(Math.PI * t); pts.push([p[0] * r, p[1] * r, p[2] * r]) }
    arcs.push({ pts, b, age: 0, c: Math.floor(Math.random() * ARC.length), dur: 1.5 + w * 0.5, hub: a === 0 })
    return
  }
}

function drawStars(t, fade) {
  for (const s of stars) {
    const a = (0.35 + 0.65 * Math.abs(Math.sin(t * s.s + s.p))) * fade
    ctx.fillStyle = dark ? `rgba(190,215,255,${a * 0.85})` : `rgba(70,110,230,${a * 0.22})`
    ctx.beginPath(); ctx.arc(s.x + mx * s.r * 6, s.y + my * s.r * 4, dark ? s.r : s.r * 1.6, 0, 6.3); ctx.fill()
  }
  if (dark && !reduce) {
    shootT -= 0.016; if (shootT <= 0 && !shoot) { shoot = { x: Math.random() * W * 0.8, y: Math.random() * H * 0.35, a: 0 }; shootT = 3 + Math.random() * 4 }
    if (shoot) {
      shoot.a += 0.016 * 1.6; const k = shoot.a, x = shoot.x + k * 520, y = shoot.y + k * 240
      const g = ctx.createLinearGradient(x - 120, y - 56, x, y); g.addColorStop(0, 'rgba(160,200,255,0)'); g.addColorStop(1, `rgba(220,235,255,${1 - k})`)
      ctx.strokeStyle = g; ctx.lineWidth = 1.6; ctx.beginPath(); ctx.moveTo(x - 120, y - 56); ctx.lineTo(x, y); ctx.stroke()
      if (k >= 1) shoot = null
    }
  }
}

function globe(t, rot, tilt, fade) {
  const r = R * scl
  // 大气光晕
  const gl = ctx.createRadialGradient(cx, cy, r * 0.96, cx, cy, r * 1.4)
  if (dark) { gl.addColorStop(0, `rgba(70,130,255,${0.42 * fade})`); gl.addColorStop(0.35, `rgba(90,100,255,${0.12 * fade})`); gl.addColorStop(1, 'rgba(60,80,255,0)') }
  else { gl.addColorStop(0, `rgba(80,140,255,${0.35 * fade})`); gl.addColorStop(0.4, `rgba(120,160,255,${0.12 * fade})`); gl.addColorStop(1, 'rgba(120,160,255,0)') }
  ctx.fillStyle = gl; ctx.beginPath(); ctx.arc(cx, cy, r * 1.4, 0, 6.3); ctx.fill()
  // 球体
  const bg = ctx.createRadialGradient(cx - r * 0.3, cy - r * 0.35, r * 0.1, cx, cy, r)
  if (dark) { bg.addColorStop(0, '#1a3b7c'); bg.addColorStop(0.55, '#0b1d4a'); bg.addColorStop(1, '#050d26') }
  else { bg.addColorStop(0, '#f4f8ff'); bg.addColorStop(0.55, '#d4e4ff'); bg.addColorStop(1, '#a9c5fb') }
  ctx.globalAlpha = fade; ctx.fillStyle = bg; ctx.beginPath(); ctx.arc(cx, cy, r, 0, 6.3); ctx.fill()
  // 边缘菲涅尔亮边
  const rim = ctx.createRadialGradient(cx, cy, r * 0.82, cx, cy, r)
  rim.addColorStop(0, 'rgba(80,140,255,0)'); rim.addColorStop(1, dark ? 'rgba(110,170,255,.55)' : 'rgba(70,120,240,.35)')
  ctx.fillStyle = rim; ctx.beginPath(); ctx.arc(cx, cy, r, 0, 6.3); ctx.fill()
  ctx.globalAlpha = 1

  // 经纬网
  setView(rot, tilt); const o = [0, 0, 0, 0]
  ctx.lineWidth = 1; ctx.strokeStyle = dark ? `rgba(120,170,255,${0.10 * fade})` : `rgba(60,100,220,${0.12 * fade})`
  for (let lo = -180; lo < 180; lo += 30) { ctx.beginPath(); let on = false; for (let la = -80; la <= 80; la += 5) { const v = vec(lo, la); proj(v[0], v[1], v[2], 1, o); if (o[2] > 0) { on ? ctx.lineTo(o[0], o[1]) : ctx.moveTo(o[0], o[1]); on = true } else on = false } ctx.stroke() }
  for (let la = -60; la <= 60; la += 30) { ctx.beginPath(); let on = false; for (let lo = -180; lo <= 180; lo += 5) { const v = vec(lo, la); proj(v[0], v[1], v[2], 1, o); if (o[2] > 0) { on ? ctx.lineTo(o[0], o[1]) : ctx.moveTo(o[0], o[1]); on = true } else on = false } ctx.stroke() }

  // 陆地点阵：按深度分 4 档，每档一次 fillStyle
  const cnt = [0, 0, 0, 0], reveal = reduce ? 1 : ease(clamp((t - 0.2) / 2.4))
  for (let i = 0; i < nDots; i++) {
    if (dotRnd[i] > reveal) continue
    const x = dots[i * 3], y = dots[i * 3 + 1], z = dots[i * 3 + 2]
    const x1 = x * CR + z * SR, z1 = -x * SR + z * CR, y2 = y * CT - z1 * ST, z2 = y * ST + z1 * CT
    if (z2 <= 0.02) continue
    const b = Math.min(3, Math.floor(z2 * 4)), k = (b * nDots * 2) + cnt[b] * 2
    bx[b * nDots * 2 + cnt[b]] = cx + x1 * r; by[b * nDots * 2 + cnt[b]] = cy - y2 * r; cnt[b]++
  }
  const sz = [1.5, 2, 2.5, 2.9], al = [0.3, 0.55, 0.85, 1]
  for (let b = 0; b < 4; b++) {
    ctx.fillStyle = dark ? `rgba(130,195,255,${al[b] * fade})` : `rgba(37,99,235,${al[b] * 0.85 * fade})`
    const off = b * nDots * 2
    for (let i = 0; i < cnt[b]; i++) ctx.fillRect(bx[off + i] - sz[b] / 2, by[off + i] - sz[b] / 2, sz[b], sz[b])
  }
  // 球面暗角（光从左上来）
  const sh = ctx.createRadialGradient(cx + r * 0.45, cy + r * 0.5, r * 0.2, cx + r * 0.2, cy + r * 0.2, r * 1.15)
  sh.addColorStop(0, dark ? 'rgba(2,6,20,.55)' : 'rgba(40,80,170,.16)'); sh.addColorStop(1, 'rgba(0,0,0,0)')
  ctx.save(); ctx.beginPath(); ctx.arc(cx, cy, r, 0, 6.3); ctx.clip(); ctx.fillStyle = sh; ctx.fillRect(cx - r, cy - r, r * 2, r * 2); ctx.restore()
}

function orbits(t, rot, fade) {
  // 两条倾斜的卫星轨道，球体后面的一半被遮住
  const defs = [{ inc: 1.05, rad: 1.3, sp: 0.35, ph: 0, rotY: 0.5 }, { inc: -0.62, rad: 1.52, sp: -0.22, ph: 2, rotY: 2.2 }]
  setView(rot * 0.3 + 0.4, 0.38); const o = [0, 0, 0, 0]
  for (const d of defs) {
    const ci = Math.cos(d.inc), si = Math.sin(d.inc), cr = Math.cos(d.rotY), sr = Math.sin(d.rotY)
    const pt = (a) => { let x = Math.cos(a) * d.rad, y = Math.sin(a) * d.rad * si, z = Math.sin(a) * d.rad * ci; const x2 = x * cr + z * sr, z2 = -x * sr + z * cr; proj(x2, y, z2, 1, o); return o }
    ctx.lineWidth = 1; ctx.setLineDash([2, 7])
    ctx.strokeStyle = dark ? `rgba(140,180,255,${0.35 * fade})` : `rgba(60,100,230,${0.35 * fade})`
    ctx.beginPath(); let on = false
    for (let a = 0; a <= 6.4; a += 0.06) { pt(a); if (!o[3]) { on ? ctx.lineTo(o[0], o[1]) : ctx.moveTo(o[0], o[1]); on = true } else on = false }
    ctx.stroke(); ctx.setLineDash([])
    const a = t * d.sp + d.ph; pt(a)
    if (!o[3]) { ctx.save(); ctx.shadowColor = dark ? '#7fb0ff' : '#2563eb'; ctx.shadowBlur = 14; ctx.fillStyle = dark ? '#fff' : '#2563eb'; ctx.beginPath(); ctx.arc(o[0], o[1], 3, 0, 6.3); ctx.fill(); ctx.restore() }
  }
}

function drawArcs(dt, rot, tilt) {
  setView(rot, tilt); const o = [0, 0, 0, 0]
  if (dark) ctx.globalCompositeOperation = 'lighter'
  for (const A of arcs) {
    A.age += dt
    const head = clamp(A.age / A.dur), tailK = A.age > A.dur ? clamp((A.age - A.dur) / 1.1) : 0
    const n = A.pts.length - 1, i1 = Math.floor(head * n), i0 = Math.floor(tailK * n)
    const col = ARC[A.c][dark ? 0 : 1], fadeAll = 1 - tailK
    if (A.age > A.dur && !A.rip) { A.rip = true; ripples.push({ b: A.b, age: 0, c: A.c }) }
    // 整条弧的淡底线
    ctx.strokeStyle = col; ctx.lineWidth = 1.2; ctx.globalAlpha = 0.3 * fadeAll; ctx.beginPath(); let on = false
    for (let i = i0; i <= i1; i++) { const p = A.pts[i]; proj(p[0], p[1], p[2], 1, o); if (!o[3]) { on ? ctx.lineTo(o[0], o[1]) : ctx.moveTo(o[0], o[1]); on = true } else on = false }
    ctx.stroke()
    // 彗星亮尾：最后 28% 的路径渐变加粗
    const s0 = Math.max(i0, Math.floor(i1 - n * 0.28))
    for (let i = s0; i < i1; i++) {
      const p = A.pts[i], q = A.pts[i + 1]; proj(p[0], p[1], p[2], 1, o); const ax = o[0], ay = o[1], ah = o[3]; proj(q[0], q[1], q[2], 1, o)
      if (ah || o[3]) continue
      const f = (i - s0) / Math.max(1, i1 - s0)
      ctx.globalAlpha = (0.15 + 0.85 * f) * fadeAll * 0.2; ctx.lineWidth = 5 + f * 6; ctx.beginPath(); ctx.moveTo(ax, ay); ctx.lineTo(o[0], o[1]); ctx.stroke()
      ctx.globalAlpha = (0.2 + 0.8 * f) * fadeAll; ctx.lineWidth = 1.4 + f * 2.4; ctx.beginPath(); ctx.moveTo(ax, ay); ctx.lineTo(o[0], o[1]); ctx.stroke()
    }
    if (head < 1) {
      const p = A.pts[i1]; proj(p[0], p[1], p[2], 1, o)
      if (!o[3]) { ctx.globalAlpha = 1; ctx.save(); ctx.shadowColor = col; ctx.shadowBlur = 16; ctx.fillStyle = dark ? '#fff' : col; ctx.beginPath(); ctx.arc(o[0], o[1], 2.8, 0, 6.3); ctx.fill(); ctx.restore() }
    }
  }
  ctx.globalAlpha = 1; ctx.globalCompositeOperation = 'source-over'
  arcs = arcs.filter((A) => A.age < A.dur + 1.15)
  // 落点涟漪：球面上的圆环
  for (const q of ripples) {
    q.age += dt; const k = q.age / 1.3, v = cityV[q.b], rr = k * 0.17
    const u = Math.abs(v[1]) > 0.9 ? [1, 0, 0] : [0, 1, 0]
    let e1 = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]; const l = Math.hypot(...e1); e1 = e1.map((x) => x / l)
    const e2 = [v[1] * e1[2] - v[2] * e1[1], v[2] * e1[0] - v[0] * e1[2], v[0] * e1[1] - v[1] * e1[0]]
    ctx.strokeStyle = ARC[q.c][dark ? 0 : 1]; ctx.globalAlpha = Math.max(0, 1 - k) * 0.9; ctx.lineWidth = 1.6; ctx.beginPath(); let on = false
    for (let a = 0; a <= 6.4; a += 0.4) {
      const c = Math.cos(a) * Math.sin(rr), s = Math.sin(a) * Math.sin(rr), m = Math.cos(rr)
      proj(v[0] * m + e1[0] * c + e2[0] * s, v[1] * m + e1[1] * c + e2[1] * s, v[2] * m + e1[2] * c + e2[2] * s, 1, o)
      if (o[2] > 0) { on ? ctx.lineTo(o[0], o[1]) : ctx.moveTo(o[0], o[1]); on = true } else on = false
    }
    ctx.stroke()
  }
  ctx.globalAlpha = 1; ripples = ripples.filter((q) => q.age < 1.3)
}

function cities(t, rot, tilt, fade) {
  setView(rot, tilt); const o = [0, 0, 0, 0]
  CITIES.forEach((c, i) => {
    proj(cityV[i][0], cityV[i][1], cityV[i][2], 1, o); if (o[2] <= 0.05) return
    const hub = i === 0, a = clamp(o[2] * 1.6) * fade
    ctx.save(); ctx.globalAlpha = a; ctx.shadowColor = hub ? '#fbbf24' : (dark ? '#7fb0ff' : '#2563eb'); ctx.shadowBlur = hub ? 20 : 9
    ctx.fillStyle = hub ? '#fbbf24' : (dark ? '#dbe8ff' : '#1d4ed8'); ctx.beginPath(); ctx.arc(o[0], o[1], hub ? 4.4 : 2.2, 0, 6.3); ctx.fill(); ctx.restore()
    if (hub) {
      const k = (t * 0.8) % 1; ctx.strokeStyle = `rgba(251,191,36,${(1 - k) * a})`; ctx.lineWidth = 1.6; ctx.beginPath(); ctx.arc(o[0], o[1], 6 + k * 24, 0, 6.3); ctx.stroke()
      ctx.globalAlpha = a; ctx.fillStyle = dark ? '#fde68a' : '#b45309'; ctx.font = '600 12px system-ui, sans-serif'; ctx.textAlign = 'left'; ctx.textBaseline = 'middle'
      ctx.fillText('澄链 · 呼和浩特', o[0] + 12, o[1] - 10); ctx.globalAlpha = 1
    }
  })
}

function bez(a, b, t) { const cx2 = (a.x + b.x) / 2, cy2 = (a.y + b.y) / 2 + (a.y < b.y ? -8 : 8), u = 1 - t; return [u * u * a.x + 2 * u * t * cx2 + t * t * b.x, u * u * a.y + 2 * u * t * cy2 + t * t * b.y] }
function col(i, a = 1, l = 66) { return `hsla(${hue(i)}, 92%, ${dark ? l : l - 18}%, ${a})` }

function chain(t, dt) {
  const p = reduce ? 1 : ease(clamp((t - 2.2) / 2.2))
  for (let i = 0; i < 7; i++) {
    const q = clamp(p * 7 - i); if (q <= 0) continue
    const a = hubs[i], b = hubs[i + 1]; ctx.beginPath(); ctx.moveTo(a.x, a.y)
    const N = Math.max(2, Math.round(20 * q)); for (let s = 1; s <= N; s++) { const [x, y] = bez(a, b, q * s / N); ctx.lineTo(x, y) }
    ctx.strokeStyle = dark ? 'rgba(160,190,255,.28)' : 'rgba(60,100,220,.25)'; ctx.lineWidth = 3; ctx.setLineDash([]); ctx.stroke()
    ctx.strokeStyle = col(i, .75); ctx.lineWidth = 1.4; ctx.setLineDash([3, 9]); ctx.lineDashOffset = reduce ? 0 : -t * 26; ctx.stroke()
  }
  ctx.setLineDash([])
  for (const h of hubs) if (lit[h.k] == null && (reduce || (t > 2.2 && p * 7 >= h.k - 0.001))) { lit[h.k] = reduce ? t - 10 : t; pulses.push({ k: h.k, r: 0 }) }
  if (!reduce && t > 4.6) { pspawn -= dt; if (pspawn <= 0) { packets.push({ s: 0, t: 0, v: 0.5 + Math.random() * 0.25, trail: [] }); pspawn = 1.1 } }
  for (const k of packets) {
    k.t += k.v * dt; if (k.t >= 1) { pulses.push({ k: k.s + 1, r: 0 }); k.s++; k.t = 0 }
    if (k.s >= 7) { k.dead = true; continue }
    const [x, y] = bez(hubs[k.s], hubs[k.s + 1], k.t); k.x = x; k.y = y; k.trail.push([x, y]); if (k.trail.length > 14) k.trail.shift()
  }
  packets = packets.filter((k) => !k.dead)
  for (const k of packets) {
    for (let j = 0; j < k.trail.length; j++) { const f = j / k.trail.length; ctx.fillStyle = col(k.s, f * 0.4); ctx.beginPath(); ctx.arc(k.trail[j][0], k.trail[j][1], 1 + f * 2.2, 0, 6.3); ctx.fill() }
    ctx.save(); ctx.translate(k.x, k.y); ctx.shadowColor = col(k.s, .9); ctx.shadowBlur = 14
    ctx.fillStyle = dark ? '#fff' : col(k.s, 1, 50); ctx.beginPath(); ctx.roundRect(-5, -4, 10, 8, 2.5); ctx.fill(); ctx.fillStyle = dark ? col(k.s, 1, 52) : '#fff'; ctx.fillRect(-3, -1, 6, 2); ctx.restore()
  }
  for (const q of pulses) q.r += dt * 1.5
  pulses = pulses.filter((q) => q.r < 1)
  for (const q of pulses) { const h = hubs[q.k]; if (!h) continue; ctx.strokeStyle = col(q.k, (1 - q.r) * .85); ctx.lineWidth = 2; ctx.beginPath(); ctx.arc(h.x, h.y, 10 + q.r * 26, 0, 6.3); ctx.stroke() }
  const R0 = small() ? 9 : 11
  for (const h of hubs) {
    if (lit[h.k] == null) continue
    const age = t - lit[h.k], pop = 1 + 0.6 * Math.exp(-age * 5) * Math.cos(age * 14), on = hover === h.k, flash = pulses.some((q) => q.k === h.k && q.r < 0.3), r = R0 * pop * (on ? 1.25 : 1)
    ctx.save(); ctx.shadowColor = col(h.k, .95); ctx.shadowBlur = on || flash ? 22 : 10
    ctx.fillStyle = flash ? col(h.k, 1, 55) : (dark ? '#12214a' : '#fff'); ctx.strokeStyle = col(h.k, 1); ctx.lineWidth = 2
    ctx.beginPath(); ctx.arc(h.x, h.y, r, 0, 6.3); ctx.fill(); ctx.stroke(); ctx.restore()
    ctx.fillStyle = flash ? '#fff' : (dark ? '#fff' : '#1e3a8a'); ctx.font = `600 ${small() ? 9 : 11}px system-ui, sans-serif`; ctx.textAlign = 'center'; ctx.textBaseline = 'middle'; ctx.fillText(h.k + 1, h.x, h.y + 0.5)
    if (!small() && H > 640) { ctx.globalAlpha = clamp(age * 2); ctx.fillStyle = on ? (dark ? '#fff' : '#0f1f4d') : (dark ? 'rgba(219,228,255,.85)' : 'rgba(15,31,77,.75)'); ctx.font = `${on ? 600 : 400} 12px system-ui, sans-serif`; ctx.fillText(h.n, h.x, h.y + R0 + 15); ctx.globalAlpha = 1 }
  }
  if (hover >= 0 && lit[hover] != null) {
    const h = hubs[hover], w = Math.max(160, ctx.measureText(h.d).width + 28), bx2 = clamp(h.x - w / 2, 8, W - w - 8), by2 = h.y - 76
    ctx.fillStyle = dark ? 'rgba(10,18,44,.94)' : 'rgba(255,255,255,.96)'; ctx.strokeStyle = dark ? 'rgba(127,176,255,.5)' : 'rgba(60,100,230,.35)'; ctx.lineWidth = 1
    ctx.beginPath(); ctx.roundRect(bx2, by2, w, 46, 10); ctx.fill(); ctx.stroke()
    ctx.textAlign = 'left'; ctx.fillStyle = dark ? '#fff' : '#0f1f4d'; ctx.font = '600 12.5px system-ui, sans-serif'; ctx.fillText(h.n, bx2 + 12, by2 + 15)
    ctx.fillStyle = dark ? 'rgba(219,228,255,.85)' : 'rgba(15,31,77,.75)'; ctx.font = '12px system-ui, sans-serif'; ctx.fillText(h.d, bx2 + 12, by2 + 33)
  }
}

function frame(now) {
  const t = reduce ? 99 : Math.max(0, (now - t0) / 1000), dt = Math.min(0.05, (now - last) / 1000 || 0.016); last = now
  mx += (tx - mx) * 0.05; my += (ty - my) * 0.05
  ctx.clearRect(0, 0, W, H)
  const fade = reduce ? 1 : ease(clamp(t / 1.2))
  scl = reduce ? 1 : 0.8 + 0.2 * ease(clamp(t / 2.4))
  // 开场快速旋转，逐渐减速到缓慢自转；最后让亚洲正对观众
  const spin = reduce ? 0 : Math.pow(1 - ease(clamp(t / 3.6)), 2) * 9
  const rot = -rad(55) + (reduce ? 0 : t * 0.04) + spin + mx * 0.05, tilt = 0.3 + my * 0.07
  cityV = CITIES.map((c) => vec(c[1], c[2]))
  drawStars(t, fade)
  const ox = cx, oy = cy; cx += mx * 14; cy += my * 8
  globe(t, rot, tilt, fade)
  orbits(t, rot, fade)
  if (!reduce) { spawn -= dt; if (t > 1.8 && spawn <= 0 && arcs.length < 22) { spawnArc(rot, tilt); spawn = 0.28 } }
  else if (!arcs.length) { for (let i = 0; i < 9; i++) { spawnArc(rot, tilt); const A = arcs[arcs.length - 1]; if (A) A.age = A.dur * 0.9 } }
  drawArcs(reduce ? 0 : dt, rot, tilt)
  cities(t, rot, tilt, fade)
  cx = ox; cy = oy
  chain(t, dt)
  if (!reduce) raf = requestAnimationFrame(frame)
}

function onMove(e) { tx = (e.clientX / W - 0.5) * 2; ty = (e.clientY / H - 0.5) * 2; mouse = [e.clientX, e.clientY]; hover = hubs.findIndex((h) => Math.hypot(h.x - e.clientX, h.y - e.clientY) < 22) }
function onLeave() { mouse = null; hover = -1 }
function onVis() { if (document.hidden) cancelAnimationFrame(raf); else if (!reduce) { last = performance.now(); raf = requestAnimationFrame(frame) } }
function onResize() { layout(); lit = lit.map(() => 0); if (reduce) { arcs = []; frame(performance.now()) } }
const readTheme = () => { dark = document.documentElement.classList.contains('dark') }

onMounted(() => {
  decode(); readTheme(); layout(); t0 = last = performance.now()
  mo = new MutationObserver(() => { readTheme(); if (reduce) frame(performance.now()) }); mo.observe(document.documentElement, { attributes: true, attributeFilter: ['class'] })
  window.addEventListener('mousemove', onMove); window.addEventListener('mouseleave', onLeave); window.addEventListener('resize', onResize); document.addEventListener('visibilitychange', onVis)
  raf = requestAnimationFrame(frame)
})
onBeforeUnmount(() => {
  cancelAnimationFrame(raf); mo?.disconnect()
  window.removeEventListener('mousemove', onMove); window.removeEventListener('mouseleave', onLeave); window.removeEventListener('resize', onResize); document.removeEventListener('visibilitychange', onVis)
})
</script>

<style scoped>.scene { position: fixed; inset: 0; z-index: 1; pointer-events: none; }</style>
