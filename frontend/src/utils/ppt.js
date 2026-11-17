// PPT 在线编辑：幻灯片数据模型 <-> .pptx
// 画布固定 960×540（16:9）。元素：{ id, type:'text'|'rect'|'ellipse'|'image', x,y,w,h, text, size, color, bold, italic, align, fill, line, src }
export const W = 960, H = 540
let seq = 1
export const uid = () => 'e' + Date.now().toString(36) + (seq++)

export function textBox(text = '双击编辑文字', o = {}) {
  return { id: uid(), type: 'text', x: 120, y: 200, w: 720, h: 80, text, size: 28, color: '#222222', bold: false, italic: false, align: 'left', fill: '', line: '', ...o }
}
export function blankSlide() { return { id: uid(), bg: '#ffffff', els: [] } }
export function blankModel() {
  return { slides: [{ id: uid(), bg: '#ffffff', els: [
    textBox('演示文稿标题', { x: 80, y: 180, w: 800, h: 100, size: 48, bold: true, align: 'center' }),
    textBox('副标题 / 汇报人', { x: 80, y: 300, w: 800, h: 60, size: 24, color: '#666666', align: 'center' })
  ] }] }
}
const hex = (c) => String(c || '').replace('#', '').toUpperCase()

/** 模型 -> .pptx Blob（13.33×7.5 英寸，1 画布像素 = 1pt） */
export async function toPptx(model) {
  const PptxGenJS = (await import('pptxgenjs')).default
  const pptx = new PptxGenJS()
  pptx.layout = 'LAYOUT_WIDE'
  const k = 1 / 72
  for (const sl of model.slides) {
    const s = pptx.addSlide()
    s.background = { color: hex(sl.bg) || 'FFFFFF' }
    for (const e of sl.els) {
      const pos = { x: e.x * k, y: e.y * k, w: Math.max(e.w, 4) * k, h: Math.max(e.h, 4) * k }
      if (e.type === 'image') { if (e.src) s.addImage({ data: e.src, ...pos }); continue }
      const opt = { ...pos, fontSize: e.size || 20, color: hex(e.color) || '222222', bold: !!e.bold, italic: !!e.italic, align: e.align || 'left', valign: e.type === 'text' ? 'top' : 'middle', fontFace: 'Microsoft YaHei', margin: 4 }
      if (e.fill) opt.fill = { color: hex(e.fill) }
      if (e.line) opt.line = { color: hex(e.line), width: 1.5 }
      if (e.type !== 'text') opt.shape = e.type === 'ellipse' ? pptx.ShapeType.ellipse : pptx.ShapeType.rect
      s.addText(e.text || '', opt)
    }
  }
  return pptx.write({ outputType: 'blob' })
}

const A = 'http://schemas.openxmlformats.org/drawingml/2006/main'
const P = 'http://schemas.openxmlformats.org/presentationml/2006/main'
const R = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships'
const kids = (n, ns, name) => Array.from(n.getElementsByTagNameNS(ns, name))
const first = (n, ns, name) => (n ? n.getElementsByTagNameNS(ns, name)[0] : null)
const mimeOf = (p) => ({ png: 'image/png', jpg: 'image/jpeg', jpeg: 'image/jpeg', gif: 'image/gif', svg: 'image/svg+xml', bmp: 'image/bmp', webp: 'image/webp' }[p.split('.').pop().toLowerCase()] || null)
const relsOf = async (zip, path) => {
  const dir = path.slice(0, path.lastIndexOf('/')), file = path.slice(path.lastIndexOf('/') + 1)
  const f = zip.file(`${dir}/_rels/${file}.rels`)
  const m = {}
  if (!f) return m
  const doc = new DOMParser().parseFromString(await f.async('string'), 'text/xml')
  Array.from(doc.getElementsByTagName('Relationship')).forEach((r) => { m[r.getAttribute('Id')] = r.getAttribute('Target') })
  return m
}
const norm = (dir, t) => {
  const parts = (t.startsWith('/') ? t.slice(1) : dir + '/' + t).split('/'), out = []
  parts.forEach((p) => { if (p === '..') out.pop(); else if (p && p !== '.') out.push(p) })
  return out.join('/')
}

/** .pptx Blob -> 模型。支持文字框、矩形/椭圆、图片、纯色背景；母版/版式里的内容、动画、图表等不会保留。 */
export async function fromPptx(blob) {
  const JSZip = (await import('jszip')).default
  const zip = await JSZip.loadAsync(blob)
  const parse = async (p) => new DOMParser().parseFromString(await zip.file(p).async('string'), 'text/xml')
  const pres = await parse('ppt/presentation.xml')
  const sz = first(pres, P, 'sldSz')
  const cx = sz ? +sz.getAttribute('cx') : 12192000
  const k = W / cx          // EMU -> 画布像素
  const pt = W / (cx / 12700) // 磅 -> 画布像素
  const rels = await relsOf(zip, 'ppt/presentation.xml')
  const slides = []
  for (const id of kids(pres, P, 'sldId')) {
    const target = rels[id.getAttributeNS(R, 'id')]
    if (!target) continue
    const path = norm('ppt', target)
    if (!zip.file(path)) continue
    const doc = await parse(path), srels = await relsOf(zip, path), dir = path.slice(0, path.lastIndexOf('/'))
    const sl = { id: uid(), bg: '#ffffff', els: [] }
    const bg = first(first(doc, P, 'bg'), A, 'srgbClr')
    if (bg) sl.bg = '#' + bg.getAttribute('val')
    const tree = first(doc, P, 'spTree')
    for (const n of Array.from(tree ? tree.children : [])) {
      const ln = n.localName
      if (ln !== 'sp' && ln !== 'pic') continue
      const x = first(n, A, 'xfrm'), off = first(x, A, 'off'), ext = first(x, A, 'ext')
      const box = off && ext ? { x: Math.round(+off.getAttribute('x') * k), y: Math.round(+off.getAttribute('y') * k), w: Math.round(+ext.getAttribute('cx') * k), h: Math.round(+ext.getAttribute('cy') * k) } : { x: 80, y: 80 + sl.els.length * 70, w: 800, h: 60 }
      if (ln === 'pic') {
        const blip = first(n, A, 'blip'), rid = blip && blip.getAttributeNS(R, 'embed'), t = rid && srels[rid]
        const mp = t && norm(dir, t), mime = mp && mimeOf(mp)
        if (mp && mime && zip.file(mp)) sl.els.push({ id: uid(), type: 'image', ...box, src: `data:${mime};base64,` + (await zip.file(mp).async('base64')) })
        continue
      }
      const spPr = first(n, P, 'spPr')
      const geom = first(spPr, A, 'prstGeom'), prst = geom ? geom.getAttribute('prst') : ''
      const fillNode = spPr ? Array.from(spPr.children).find((c) => c.localName === 'solidFill') : null
      const lnNode = spPr ? Array.from(spPr.children).find((c) => c.localName === 'ln') : null
      const fill = first(fillNode, A, 'srgbClr'), line = lnNode ? first(lnNode, A, 'srgbClr') : null
      const paras = kids(n, A, 'p')
      const text = paras.map((p) => kids(p, A, 't').map((t) => t.textContent).join('')).join('\n').replace(/\n+$/, '')
      const rPr = first(n, A, 'rPr'), pPr = first(n, A, 'pPr')
      const col = first(first(rPr, A, 'solidFill'), A, 'srgbClr')
      const algn = pPr && pPr.getAttribute('algn')
      if (!text && !fill && !line) continue
      sl.els.push({
        id: uid(), type: prst === 'ellipse' ? 'ellipse' : (fill || line) ? 'rect' : 'text', ...box, text,
        size: rPr && rPr.getAttribute('sz') ? Math.round(+rPr.getAttribute('sz') / 100 * pt) : 24,
        color: col ? '#' + col.getAttribute('val') : '#222222', bold: !!rPr && rPr.getAttribute('b') === '1', italic: !!rPr && rPr.getAttribute('i') === '1',
        align: algn === 'ctr' ? 'center' : algn === 'r' ? 'right' : 'left', fill: fill ? '#' + fill.getAttribute('val') : '', line: line ? '#' + line.getAttribute('val') : ''
      })
    }
    slides.push(sl)
  }
  if (!slides.length) return blankModel()
  return { slides }
}

export async function pptBlank() { return toPptx(blankModel()) }

/** 元素在 960×540 画布里的样式（编辑区、缩略图、放映、导出 PDF 共用） */
export function elStyle(e) {
  const s = { position: 'absolute', left: e.x + 'px', top: e.y + 'px', width: e.w + 'px', height: e.h + 'px', boxSizing: 'border-box' }
  if (e.type === 'image') return s
  return { ...s, background: e.fill || 'transparent', border: e.line ? `2px solid ${e.line}` : 'none', borderRadius: e.type === 'ellipse' ? '50%' : '0',
    color: e.color, fontSize: (e.size || 20) + 'px', fontWeight: e.bold ? 700 : 400, fontStyle: e.italic ? 'italic' : 'normal', textAlign: e.align || 'left',
    display: e.type === 'text' ? 'block' : 'grid', alignContent: 'center', padding: '4px 8px', lineHeight: 1.3, whiteSpace: 'pre-wrap', overflow: 'hidden', wordBreak: 'break-word',
    fontFamily: "'Microsoft YaHei','PingFang SC',sans-serif" }
}
export const cssText = (o) => Object.keys(o).map((k) => k.replace(/[A-Z]/g, (m) => '-' + m.toLowerCase()) + ':' + o[k]).join(';')
