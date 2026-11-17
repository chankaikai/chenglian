/** 文件类型：用于图标颜色和浏览器端在线预览的分类。 */
export type PreviewKind = 'image' | 'video' | 'audio' | 'pdf' | 'text' | 'md' | 'docx' | 'xlsx' | 'tiff' | 'epub' | 'none'

const IMAGE = ['jpg', 'jpeg', 'png', 'webp', 'gif']
const VIDEO = ['mp4', 'webm']
const AUDIO = ['mp3', 'wav', 'm4a', 'ogg']

export function extOf(name: string): string {
  const i = String(name || '').lastIndexOf('.')
  return i < 0 ? '' : String(name).slice(i + 1).toLowerCase()
}

export function previewKind(ext: string): PreviewKind {
  const e = ext.toLowerCase()
  if (IMAGE.includes(e)) return 'image'
  if (VIDEO.includes(e)) return 'video'
  if (AUDIO.includes(e)) return 'audio'
  if (e === 'pdf') return 'pdf'
  if (e === 'txt') return 'text'
  if (e === 'md') return 'md'
  if (e === 'docx') return 'docx'
  if (e === 'xlsx') return 'xlsx'
  if (e === 'tif' || e === 'tiff') return 'tiff'
  if (e === 'epub') return 'epub'
  return 'none'
}

export const MIME_BY_EXT: Record<string, string> = {
  mp4: 'video/mp4', webm: 'video/webm', mp3: 'audio/mpeg', wav: 'audio/wav', m4a: 'audio/mp4', ogg: 'audio/ogg', pdf: 'application/pdf',
}

/** 文件类型图标：简称 + 颜色。 */
export function fileBadge(ext: string): { label: string; color: string } {
  const e = ext.toLowerCase()
  if (e === 'pdf') return { label: 'PDF', color: '#e5484d' }
  if (e === 'doc' || e === 'docx') return { label: 'DOC', color: '#3b6fe0' }
  if (e === 'xls' || e === 'xlsx') return { label: 'XLS', color: '#2f9e6b' }
  if (e === 'ppt' || e === 'pptx') return { label: 'PPT', color: '#e8833a' }
  if (e === 'zip') return { label: 'ZIP', color: '#8e6bd8' }
  if (e === 'txt') return { label: 'TXT', color: '#6b7a99' }
  if (e === 'md') return { label: 'MD', color: '#4a5568' }
  if (VIDEO.includes(e)) return { label: 'VID', color: '#d6409f' }
  if (AUDIO.includes(e)) return { label: 'AUD', color: '#0fa3b1' }
  if (IMAGE.includes(e)) return { label: 'IMG', color: '#ef9f1c' }
  return { label: (e || 'FILE').slice(0, 4).toUpperCase(), color: '#7d88a6' }
}
