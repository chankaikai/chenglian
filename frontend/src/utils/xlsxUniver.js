// xlsx <-> Univer 快照 互转（用 ExcelJS，能保留字体、颜色、边框、数字格式、合并单元格、列宽行高、冻结窗格）
import ExcelJS from 'exceljs/dist/exceljs.min.js'
import * as XLSX from 'xlsx'

const THEME = ['FFFFFF', '000000', 'E7E6E6', '44546A', '4472C4', 'ED7D31', 'A5A5A5', 'FFC000', '5B9BD5', '70AD47']
const BORDER = { thin: 1, hair: 2, dotted: 3, dashed: 4, dashDot: 5, dashDotDot: 6, double: 7, medium: 8, mediumDashed: 9, mediumDashDot: 10, mediumDashDotDot: 11, slantDashDot: 12, thick: 13 }
const BORDER_R = Object.fromEntries(Object.entries(BORDER).map(([k, v]) => [v, k]))
const H = { left: 1, center: 2, right: 3, justify: 4, fill: 1, centerContinuous: 2, distributed: 4 }
const H_R = { 1: 'left', 2: 'center', 3: 'right', 4: 'justify' }
const V = { top: 1, middle: 2, center: 2, bottom: 3 }
const V_R = { 1: 'top', 2: 'middle', 3: 'bottom' }

function mix(hex, t) {   // t>0 向白色靠拢，t<0 向黑色靠拢
  const n = parseInt(hex, 16), ch = [(n >> 16) & 255, (n >> 8) & 255, n & 255]
  return '#' + ch.map((c) => Math.round(t > 0 ? c + (255 - c) * t : c * (1 + t)).toString(16).padStart(2, '0')).join('')
}
function color(c) {
  if (!c) return null
  if (c.argb) return '#' + c.argb.slice(-6)
  if (c.theme !== undefined) { const base = THEME[c.theme] || '000000'; return c.tint ? mix(base, c.tint) : '#' + base }
  return null
}
const argb = (rgb) => 'FF' + String(rgb || '#000000').replace('#', '').slice(0, 6).toUpperCase()
const px2w = (px) => Math.max(1, (px - 5) / 7)    // 像素 -> Excel 字符宽
const w2px = (w) => Math.round(w * 7 + 5)

function toStyle(cell) {
  const s = {}
  const f = cell.font || {}
  if (f.name) s.ff = f.name
  if (f.size) s.fs = f.size
  if (f.bold) s.bl = 1
  if (f.italic) s.it = 1
  if (f.underline) s.ul = { s: 1 }
  if (f.strike) s.st = { s: 1 }
  const fc = color(f.color); if (fc) s.cl = { rgb: fc }
  const fill = cell.fill
  if (fill && fill.type === 'pattern' && fill.pattern === 'solid') { const bg = color(fill.fgColor); if (bg && bg.toLowerCase() !== '#ffffff') s.bg = { rgb: bg } }
  const a = cell.alignment || {}
  if (a.horizontal && H[a.horizontal]) s.ht = H[a.horizontal]
  if (a.vertical && V[a.vertical]) s.vt = V[a.vertical]
  if (a.wrapText) s.tb = 3
  if (cell.numFmt && cell.numFmt !== 'General') s.n = { pattern: cell.numFmt }
  const b = cell.border
  if (b) {
    const bd = {}
    for (const [k, side] of [['t', 'top'], ['b', 'bottom'], ['l', 'left'], ['r', 'right']]) {
      if (b[side] && b[side].style) bd[k] = { s: BORDER[b[side].style] || 1, cl: { rgb: color(b[side].color) || '#000000' } }
    }
    if (Object.keys(bd).length) s.bd = bd
  }
  return Object.keys(s).length ? s : null
}

function excelDateToSerial(d) { return d.getTime() / 86400000 + 25569 }

/** xlsx(ArrayBuffer) -> Univer IWorkbookData */
export async function xlsxToSnapshot(buf, name = '工作簿') {
  const wb = new ExcelJS.Workbook()
  await wb.xlsx.load(buf)
  const styles = {}, styleIds = new Map()
  const sid = (st) => { if (!st) return undefined; const k = JSON.stringify(st); if (!styleIds.has(k)) { const id = 's' + (styleIds.size + 1); styleIds.set(k, id); styles[id] = st } return styleIds.get(k) }
  const sheets = {}, order = []
  wb.eachSheet((ws, i) => {
    const id = 'sheet-' + i
    const cellData = {}
    ws.eachRow({ includeEmpty: false }, (row, rn) => {
      row.eachCell({ includeEmpty: true }, (cell, cn) => {
        if (cell.isMerged && cell.master && cell.master.address !== cell.address) return
        const c = {}
        const v = cell.value
        if (v !== null && v !== undefined) {
          if (typeof v === 'number') { c.v = v; c.t = 2 }
          else if (typeof v === 'string') { c.v = v; c.t = 1 }
          else if (typeof v === 'boolean') { c.v = v ? 1 : 0; c.t = 3 }
          else if (v instanceof Date) { c.v = excelDateToSerial(v); c.t = 2 }
          else if (v.formula !== undefined || v.sharedFormula !== undefined) { c.f = '=' + (v.formula || cell.formula || ''); const r = v.result; c.v = r instanceof Date ? excelDateToSerial(r) : (r && r.error) ? String(r.error) : (r ?? '') }
          else if (v.richText) { c.v = v.richText.map((x) => x.text).join(''); c.t = 1 }
          else if (v.text !== undefined) { c.v = String(v.text && v.text.richText ? v.text.richText.map((x) => x.text).join('') : v.text); c.t = 1 }
          else if (v.error) { c.v = String(v.error); c.t = 1 }
        }
        const st = toStyle(cell)
        if (st && (cell.value instanceof Date) && !st.n) st.n = { pattern: 'yyyy-mm-dd' }
        else if (!st && cell.value instanceof Date) { const x = sid({ n: { pattern: 'yyyy-mm-dd' } }); if (x) c.s = x }
        const id2 = sid(st); if (id2) c.s = id2
        if (Object.keys(c).length) (cellData[rn - 1] ||= {})[cn - 1] = c
      })
    })
    const mergeData = []
    for (const m of ws.model.merges || []) {
      const x = /^([A-Z]+)(\d+):([A-Z]+)(\d+)$/.exec(m); if (!x) continue
      const col = (s) => s.split('').reduce((a, ch) => a * 26 + ch.charCodeAt(0) - 64, 0) - 1
      mergeData.push({ startRow: +x[2] - 1, endRow: +x[4] - 1, startColumn: col(x[1]), endColumn: col(x[3]) })
    }
    const columnData = {}
    for (let c = 1; c <= Math.max(ws.columnCount, 1); c++) { const w = ws.getColumn(c).width; if (w) columnData[c - 1] = { w: w2px(w) } }
    const rowData = {}
    ws.eachRow({ includeEmpty: false }, (row, rn) => { if (row.height) rowData[rn - 1] = { h: Math.round(row.height * 4 / 3) } })
    const sh = { id, name: ws.name, rowCount: Math.max(ws.rowCount + 50, 100), columnCount: Math.max(ws.columnCount + 10, 26), cellData, mergeData, columnData, rowData }
    const view = ws.views && ws.views[0]
    if (view && view.state === 'frozen') sh.freeze = { xSplit: view.xSplit || 0, ySplit: view.ySplit || 0, startRow: view.ySplit || 0, startColumn: view.xSplit || 0 }
    sheets[id] = sh; order.push(id)
  })
  if (!order.length) { sheets['sheet-1'] = { id: 'sheet-1', name: 'Sheet1', rowCount: 100, columnCount: 26, cellData: {} }; order.push('sheet-1') }
  return { id: 'wb-' + Date.now(), name, appVersion: '1.0.0', locale: 'zhCN', styles, sheetOrder: order, sheets }
}

const plain = (p) => (p && p.body && p.body.dataStream ? p.body.dataStream.replace(/\r\n$/, '').replace(/\r/g, '\n') : '')

/** Univer IWorkbookData -> xlsx(ArrayBuffer) */
export async function snapshotToXlsx(snap) {
  const wb = new ExcelJS.Workbook()
  const styles = snap.styles || {}
  for (const sid of snap.sheetOrder || Object.keys(snap.sheets || {})) {
    const sh = snap.sheets[sid]; if (!sh) continue
    const ws = wb.addWorksheet(String(sh.name || sid).replace(/[\\/?*[\]:]/g, '_').slice(0, 31) || 'Sheet')
    Object.entries(sh.columnData || {}).forEach(([i, d]) => { if (d && d.w) ws.getColumn(+i + 1).width = px2w(d.w) })
    Object.entries(sh.rowData || {}).forEach(([i, d]) => { if (d && d.h) ws.getRow(+i + 1).height = Math.round(d.h * 3 / 4) })
    for (const [r, cols] of Object.entries(sh.cellData || {})) {
      for (const [c, cd] of Object.entries(cols)) {
        if (!cd) continue
        const cell = ws.getCell(+r + 1, +c + 1)
        const v = cd.v ?? (cd.p ? plain(cd.p) : undefined)
        if (cd.f) cell.value = { formula: String(cd.f).replace(/^=/, ''), result: v }
        else if (v === undefined || v === null || v === '') { /* 只有样式 */ }
        else if (cd.t === 3) cell.value = !!Number(v)
        else if (typeof v === 'number' && cd.t !== 4 && cd.t !== 1) cell.value = v
        else if (cd.t === 2 && !isNaN(Number(v))) cell.value = Number(v)
        else cell.value = String(v)
        const st = typeof cd.s === 'string' ? styles[cd.s] : cd.s
        if (!st) continue
        const font = {}
        if (st.ff) font.name = st.ff
        if (st.fs) font.size = st.fs
        if (st.bl) font.bold = true
        if (st.it) font.italic = true
        if (st.ul && st.ul.s) font.underline = true
        if (st.st && st.st.s) font.strike = true
        if (st.cl && st.cl.rgb) font.color = { argb: argb(st.cl.rgb) }
        if (Object.keys(font).length) cell.font = font
        if (st.bg && st.bg.rgb) cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: argb(st.bg.rgb) } }
        const al = {}
        if (st.ht && H_R[st.ht]) al.horizontal = H_R[st.ht]
        if (st.vt && V_R[st.vt]) al.vertical = V_R[st.vt]
        if (st.tb === 3) al.wrapText = true
        if (Object.keys(al).length) cell.alignment = al
        if (st.n && st.n.pattern) cell.numFmt = st.n.pattern
        if (st.bd) {
          const b = {}
          for (const [k, side] of [['t', 'top'], ['b', 'bottom'], ['l', 'left'], ['r', 'right']]) {
            const x = st.bd[k]; if (x && x.s) b[side] = { style: BORDER_R[x.s] || 'thin', color: { argb: argb(x.cl && x.cl.rgb) } }
          }
          if (Object.keys(b).length) cell.border = b
        }
      }
    }
    for (const m of sh.mergeData || []) { try { ws.mergeCells(m.startRow + 1, m.startColumn + 1, m.endRow + 1, m.endColumn + 1) } catch { /* 重叠的合并区域忽略 */ } }
    if (sh.freeze && (sh.freeze.xSplit > 0 || sh.freeze.ySplit > 0)) ws.views = [{ state: 'frozen', xSplit: sh.freeze.xSplit || 0, ySplit: sh.freeze.ySplit || 0 }]
  }
  return wb.xlsx.writeBuffer()
}

/** csv / 老格式 -> 快照（只有值） */
export function aoaToSnapshot(aoa, name = 'Sheet1') {
  const cellData = {}
  aoa.forEach((row, r) => row.forEach((v, c) => {
    if (v === '' || v === null || v === undefined) return
    const s = String(v)
    ;(cellData[r] ||= {})[c] = s.startsWith('=') ? { f: s, v: '' } : (s.trim() !== '' && !isNaN(Number(s)) && !/^0\d/.test(s.trim())) ? { v: Number(s), t: 2 } : { v: s, t: 1 }
  }))
  return { id: 'wb-' + Date.now(), name, appVersion: '1.0.0', locale: 'zhCN', styles: {}, sheetOrder: ['sheet-1'],
    sheets: { 'sheet-1': { id: 'sheet-1', name, rowCount: Math.max(aoa.length + 50, 100), columnCount: Math.max(...aoa.map((r) => r.length), 0) + 10 > 26 ? Math.max(...aoa.map((r) => r.length), 0) + 10 : 26, cellData } } }
}
export function csvToSnapshot(text) {
  const wb = XLSX.read(text, { type: 'string' })
  const aoa = XLSX.utils.sheet_to_json(wb.Sheets[wb.SheetNames[0]], { header: 1, raw: false, defval: '' })
  return aoaToSnapshot(aoa)
}
/** x-data-spreadsheet 旧格式（共享文档里存过）-> 快照 */
export function legacyToSnapshot(arr) {
  const sheets = {}, order = []
  arr.forEach((sh, i) => {
    const aoa = []
    Object.keys(sh.rows || {}).forEach((rk) => { if (rk === 'len') return; const row = []; const cells = sh.rows[rk].cells || {}; Object.keys(cells).forEach((ck) => { row[+ck] = cells[ck].text }); aoa[+rk] = row })
    for (let r = 0; r < aoa.length; r++) aoa[r] = aoa[r] || []
    const one = aoaToSnapshot(aoa, sh.name || 'Sheet' + (i + 1)); const id = 'sheet-' + (i + 1)
    sheets[id] = { ...one.sheets['sheet-1'], id }; order.push(id)
  })
  return { id: 'wb-' + Date.now(), name: '工作簿', appVersion: '1.0.0', locale: 'zhCN', styles: {}, sheetOrder: order, sheets }
}
/** 快照里取一个单元格的显示值（导出 csv / pdf 用） */
export function cellText(cd) { if (!cd) return ''; const v = cd.v ?? (cd.p ? plain(cd.p) : ''); return v === null || v === undefined ? '' : String(v) }
