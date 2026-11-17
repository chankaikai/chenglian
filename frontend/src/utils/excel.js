import http from '../api/http'
import { ElMessage } from 'element-plus'

async function download(url, fallbackName) {
  const token = localStorage.getItem('token')
  const res = await fetch(url, { headers: { Authorization: `Bearer ${token}` } })
  if (!res.ok) {
    let msg = '下载失败，请稍后重试'
    try { msg = (await res.json()).message || msg } catch (e) { /* 不是 JSON */ }
    ElMessage.error(msg)
    return false
  }
  let name = fallbackName
  const cd = res.headers.get('Content-Disposition') || ''
  const m = cd.match(/filename\*=UTF-8''([^;]+)/)
  if (m) name = decodeURIComponent(m[1])
  const blobUrl = URL.createObjectURL(await res.blob())
  const a = document.createElement('a')
  a.href = blobUrl
  a.download = name
  a.click()
  URL.revokeObjectURL(blobUrl)
  return true
}

export function exportExcel(key, params = {}) {
  const q = new URLSearchParams()
  Object.entries(params).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== '') q.append(k, v) })
  return download(`/api/export/${key}?${q.toString()}`, `${key}.xlsx`)
}

export function downloadTemplate(key) {
  return download(`/api/import/${key}/template`, `${key}-template.xlsx`)
}

export function importExcel(key, file, dryRun) {
  const fd = new FormData()
  fd.append('file', file)
  return http.post(`/import/${key}`, fd, { params: { dryRun }, headers: { 'Content-Type': 'multipart/form-data' }, timeout: 120000 })
}

let cache = null
/** 当前用户可导出 / 可导入的清单（会话内缓存） */
export function exportable() {
  if (!cache) cache = http.get('/export/datasets').catch(() => { cache = null; return [] })
  return cache
}
let impCache = null
export function importable() {
  if (!impCache) impCache = http.get('/import/types').catch(() => { impCache = null; return [] })
  return impCache
}

/** 把校验错误导出为 CSV（带 BOM，Excel 直接打开不乱码） */
export function errorsToCsv(errors, name = '导入错误报告.csv') {
  const lines = ['位置,问题', ...errors.map((e) => `"${e.row}","${String(e.message).replace(/"/g, '""')}"`)]
  const blob = new Blob(['﻿' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = name
  a.click()
  URL.revokeObjectURL(a.href)
}
