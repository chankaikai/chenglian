import http from '../api/http'
import { ElMessage } from 'element-plus'

export async function listFiles(type, id) {
  return http.get('/files', { params: { type, id } })
}

export async function uploadFile(type, id, file) {
  const fd = new FormData()
  fd.append('file', file)
  return http.post('/files/upload', fd, { params: { type, id }, headers: { 'Content-Type': 'multipart/form-data' }, timeout: 60000 })
}

/** 带登录凭证下载/预览附件（直接用 a 标签打开会缺少 Authorization 头） */
export async function openFile(att) {
  const token = localStorage.getItem('token')
  const res = await fetch(`/api/files/${att.id}/download`, { headers: { Authorization: `Bearer ${token}` } })
  if (!res.ok) { ElMessage.error('文件打开失败'); return }
  const url = URL.createObjectURL(await res.blob())
  window.open(url, '_blank')
  setTimeout(() => URL.revokeObjectURL(url), 60000)
}

export async function removeFile(att) {
  return http.delete(`/files/${att.id}`)
}
