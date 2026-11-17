// Nexus 公共工具：文件类型判断、读写云上云文件内容、空白文档模板、打印成 PDF
import * as XLSX from 'xlsx'
import http from '../api/http'

export const KIND = {
  word: ['docx'], sheet: ['xlsx', 'csv'], markdown: ['md', 'markdown'], text: ['txt', 'json', 'xml', 'html', 'htm'],
  image: ['png', 'jpg', 'jpeg'], ppt: ['pptx'], pdf: ['pdf'], svg: ['svg'], odt: ['odt']
}
export function kindOf(ext) {
  ext = String(ext || '').toLowerCase()
  for (const k of Object.keys(KIND)) if (KIND[k].includes(ext)) return k
  return 'other'
}
export const EDITABLE = ['word', 'sheet', 'markdown', 'text', 'image', 'ppt']

const auth = () => ({ Authorization: `Bearer ${localStorage.getItem('token')}` })

export async function loadBlob(fileId) {
  const r = await fetch(`/api/cloud/files/${fileId}/content`, { headers: auth() })
  if (!r.ok) { let m = '读取文件失败'; try { m = (await r.json()).message || m } catch { /* 非 JSON */ } throw new Error(m) }
  return r.blob()
}
export async function saveBlob(fileId, blob, name) {
  const fd = new FormData()
  fd.append('file', blob, name || 'file')
  return http.post(`/cloud/nexus/files/${fileId}/save`, fd, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 })
}
export async function createFile(folderId, name, blob) {
  const fd = new FormData()
  fd.append('file', blob, name)
  if (folderId != null) fd.append('folderId', folderId)
  return http.post('/cloud/upload', fd, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 })
}

export function sheetBlank() {
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, XLSX.utils.aoa_to_sheet([[]]), 'Sheet1')
  return new Blob([XLSX.write(wb, { type: 'array', bookType: 'xlsx' })], { type: 'application/octet-stream' })
}

export function docHtmlWrap(inner, title = '文档') {
  return `<!DOCTYPE html><html><head><meta charset="utf-8"><title>${title}</title><style>
body{font-family:'Microsoft YaHei','PingFang SC',sans-serif;font-size:14px;line-height:1.75;color:#222;max-width:820px;margin:24px auto;padding:0 20px}
table{border-collapse:collapse;width:100%}td,th{border:1px solid #999;padding:6px 8px;vertical-align:top}th{background:#f2f4f8}
img{max-width:100%}blockquote{border-left:4px solid #ccd;margin:8px 0;padding:2px 12px;color:#555}pre,code{background:#f4f5f7;border-radius:4px}pre{padding:10px;overflow:auto}
@media print{body{margin:0;max-width:none}}</style></head><body>${inner}</body></html>`
}
/** 打开打印窗口：在浏览器的打印对话框里选择「另存为 PDF」即可导出，中文不会乱码 */
export function printAsPdf(innerHtml, title) {
  const w = window.open('', '_blank')
  if (!w) { alert('浏览器拦截了弹出窗口，请允许本站弹出窗口后重试'); return }
  w.document.open(); w.document.write(docHtmlWrap(innerHtml, title)); w.document.close()
  w.focus(); setTimeout(() => w.print(), 400)
}
export function download(blob, name) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a'); a.href = url; a.download = name; a.click()
  setTimeout(() => URL.revokeObjectURL(url), 5000)
}
export function fmtSize(n) { n = Number(n || 0); return n < 1024 ? n + ' B' : n < 1048576 ? (n / 1024).toFixed(1) + ' KB' : n < 1073741824 ? (n / 1048576).toFixed(1) + ' MB' : (n / 1073741824).toFixed(2) + ' GB' }
