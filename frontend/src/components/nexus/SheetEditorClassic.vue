<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import Spreadsheet from 'x-data-spreadsheet'
import zhCN from 'x-data-spreadsheet/src/locale/zh-cn'
import 'x-data-spreadsheet/dist/xspreadsheet.css'
import * as XLSX from 'xlsx'
import { download } from '../../utils/nexus'

const props = defineProps({ blob: Blob, name: String, ext: String, initial: String, readonly: Boolean })
const emit = defineEmits(['save', 'dirty', 'patch'])
const host = ref(null)
let grid = null
let snap = new Map()   // 共享模式：上次同步的单元格文本 "s:r:c" -> text
let timer = null
Spreadsheet.locale('zh-cn', zhCN)

function stox(wb) {
  return wb.SheetNames.map((name) => {
    const ws = wb.Sheets[name]
    const rows = {}
    let maxR = 0
    if (ws['!ref']) {
      const range = XLSX.utils.decode_range(ws['!ref'])
      for (let R = range.s.r; R <= range.e.r; ++R) {
        const cells = {}
        for (let C = range.s.c; C <= range.e.c; ++C) {
          const c = ws[XLSX.utils.encode_cell({ r: R, c: C })]
          if (!c) continue
          cells[C] = { text: c.f ? '=' + c.f : (c.w ?? (c.v == null ? '' : String(c.v))) }
        }
        if (Object.keys(cells).length) { rows[R] = { cells }; maxR = Math.max(maxR, R) }
      }
    }
    rows.len = Math.max(100, maxR + 20)
    const out = { name, rows }
    // 合并单元格、列宽：保存再打开不丢
    if (ws['!merges'] && ws['!merges'].length) {
      out.merges = ws['!merges'].map((m) => XLSX.utils.encode_range(m))
      ws['!merges'].forEach((m) => { const r = rows[m.s.r] || (rows[m.s.r] = { cells: {} }); const cell = r.cells[m.s.c] || (r.cells[m.s.c] = { text: '' }); cell.merge = [m.e.r - m.s.r, m.e.c - m.s.c] })
    }
    if (ws['!cols']) {
      const cols = { len: 26 }
      ws['!cols'].forEach((c, i) => { const w = c && (c.wpx || (c.wch ? Math.round(c.wch * 7.2) : 0)); if (w) cols[i] = { width: w } })
      out.cols = cols
    }
    return out
  })
}
function xtos(data) {
  const wb = XLSX.utils.book_new()
  data.forEach((sh) => {
    const ws = {}
    let maxR = 0, maxC = 0
    Object.keys(sh.rows || {}).forEach((rk) => {
      if (rk === 'len') return
      const r = +rk
      Object.keys(sh.rows[rk].cells || {}).forEach((ck) => {
        const c = +ck, t = sh.rows[rk].cells[ck].text
        if (t === undefined || t === null || t === '') return
        const addr = XLSX.utils.encode_cell({ r, c })
        const s = String(t)
        if (s.startsWith('=')) ws[addr] = { t: 'n', f: s.slice(1) }
        else if (s.trim() !== '' && !isNaN(Number(s)) && !/^0\d/.test(s.trim())) ws[addr] = { t: 'n', v: Number(s) }
        else ws[addr] = { t: 's', v: s }
        maxR = Math.max(maxR, r); maxC = Math.max(maxC, c)
      })
    })
    ws['!ref'] = XLSX.utils.encode_range({ s: { r: 0, c: 0 }, e: { r: maxR, c: maxC } })
    if (Array.isArray(sh.merges) && sh.merges.length) ws['!merges'] = sh.merges.map((m) => XLSX.utils.decode_range(m))
    if (sh.cols) { const cs = []; Object.keys(sh.cols).forEach((k) => { if (k !== 'len' && sh.cols[k] && sh.cols[k].width) cs[+k] = { wpx: Math.round(sh.cols[k].width) } }); if (cs.length) ws['!cols'] = cs }
    XLSX.utils.book_append_sheet(wb, ws, (sh.name || 'Sheet').slice(0, 31))
  })
  return wb
}

onMounted(async () => {
  let data = [{ name: 'Sheet1', rows: { len: 100 } }]
  if (props.initial) {
    try { data = JSON.parse(props.initial) } catch { ElMessage.error('共享表格数据无法解析') }
  } else if (props.blob && props.blob.size) {
    try {
      const buf = await props.blob.arrayBuffer()
      const wb = props.ext === 'csv' ? XLSX.read(new TextDecoder('utf-8').decode(buf).replace(/^﻿/, ''), { type: 'string' }) : XLSX.read(buf, { type: 'array' })
      data = stox(wb)
    } catch { ElMessage.error('这个表格文件无法解析，可能已损坏') }
  }
  grid = new Spreadsheet(host.value, { mode: props.readonly ? 'read' : 'edit', showToolbar: true, showGrid: true, showContextmenu: true,
    view: { height: () => host.value.clientHeight, width: () => host.value.clientWidth } }).loadData(data)
  snap = flat(data)
  grid.change(() => { emit('dirty'); clearTimeout(timer); timer = setTimeout(diff, 250) })
})
function flat(data) {
  const m = new Map()
  ;(data || []).forEach((sh, si) => Object.keys(sh.rows || {}).forEach((rk) => {
    if (rk === 'len') return
    const cells = sh.rows[rk].cells || {}
    Object.keys(cells).forEach((ck) => { const t = cells[ck] && cells[ck].text; if (t !== undefined && t !== null && t !== '') m.set(`${si}:${rk}:${ck}`, String(t)) })
  }))
  return m
}
/** 把本地修改与上次同步结果比对，只上报变化的单元格 */
function diff() {
  if (!grid || props.readonly) return
  const now = flat(grid.getData()), cells = []
  now.forEach((t, k) => { if (snap.get(k) !== t) { const [s, r, c] = k.split(':').map(Number); cells.push({ s, r, c, t }) } })
  snap.forEach((_, k) => { if (!now.has(k)) { const [s, r, c] = k.split(':').map(Number); cells.push({ s, r, c, t: '' }) } })
  if (cells.length) { snap = now; emit('patch', cells) }
}
/** 应用别人的修改（不会再回传） */
function applyPatches(cells) {
  if (!grid) return
  cells.forEach(({ s, r, c, t }) => {
    try { grid.cellText(r, c, t || '', s) } catch { /* 工作表序号越界时忽略 */ }
    if (t) snap.set(`${s}:${r}:${c}`, t); else snap.delete(`${s}:${r}:${c}`)
  })
  try { grid.reRender() } catch { /* 忽略 */ }
}
function getContent() { return JSON.stringify(grid.getData()) }
function setContent(str) {
  const data = JSON.parse(str)
  grid.loadData(data); snap = flat(data)
}
onBeforeUnmount(() => { clearTimeout(timer); grid = null; if (host.value) host.value.innerHTML = '' })

function toBlob() {
  const wb = xtos(grid.getData())
  if (props.ext === 'csv') return new Blob(['﻿' + XLSX.utils.sheet_to_csv(wb.Sheets[wb.SheetNames[0]])], { type: 'text/csv' })
  return new Blob([XLSX.write(wb, { type: 'array', bookType: 'xlsx' })], { type: 'application/octet-stream' })
}
function save() { const b = toBlob(); emit('save', b); return b }
function exportCsv() {
  const wb = xtos(grid.getData())
  download(new Blob(['﻿' + XLSX.utils.sheet_to_csv(wb.Sheets[wb.SheetNames[0]])], { type: 'text/csv' }), (props.name || '表格').replace(/\.\w+$/, '') + '.csv')
}
function pdf() {
  const wb = xtos(grid.getData())
  const html = wb.SheetNames.map((n) => `<h3>${n}</h3>` + XLSX.utils.sheet_to_html(wb.Sheets[n], { header: '', footer: '' }).replace(/<\/?(html|body|head)[^>]*>/g, '')).join('')
  import('../../utils/nexus').then((m) => m.printAsPdf(html, props.name))
}
defineExpose({ save, pdf, exportCsv, applyPatches, getContent, setContent })
</script>

<template><div ref="host" class="sheet-host" /></template>

<style>
.sheet-host { height: 100%; min-height: 420px; background: #fff; border-radius: 12px; overflow: hidden; }
</style>
