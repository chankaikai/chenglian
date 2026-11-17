// HTML → Markdown（给 Markdown 可视化模式切回源码时用，不依赖第三方库）
const esc = (t) => t.replace(/([\\`*_[\]])/g, '\\$1')
function inline(n) {
  let out = ''
  n.childNodes.forEach((c) => {
    if (c.nodeType === 3) { out += esc(c.nodeValue.replace(/\s+/g, ' ')); return }
    if (c.nodeType !== 1) return
    const t = c.tagName.toLowerCase(), inner = () => inline(c)
    if (t === 'strong' || t === 'b') out += `**${inner()}**`
    else if (t === 'em' || t === 'i') out += `*${inner()}*`
    else if (t === 's' || t === 'del' || t === 'strike') out += `~~${inner()}~~`
    else if (t === 'code') out += '`' + c.textContent + '`'
    else if (t === 'a') out += `[${inner()}](${c.getAttribute('href') || ''})`
    else if (t === 'img') out += `![${c.getAttribute('alt') || ''}](${c.getAttribute('src') || ''})`
    else if (t === 'br') out += '  \n'
    else out += inner()
  })
  return out
}
const pre = (s, p) => s.split('\n').map((l) => (l ? p + l : p.trimEnd())).join('\n')
function list(el, depth) {
  const ordered = el.tagName.toLowerCase() === 'ol'
  let i = Number(el.getAttribute('start') || 1), out = ''
  Array.from(el.children).forEach((li) => {
    if (li.tagName.toLowerCase() !== 'li') return
    const mark = ordered ? `${i++}. ` : '- '
    let head = '', rest = ''
    li.childNodes.forEach((c) => {
      const t = c.nodeType === 1 ? c.tagName.toLowerCase() : ''
      if (t === 'ul' || t === 'ol') rest += list(c, depth + 1)
      else if (t === 'p') head += (head ? ' ' : '') + inline(c).trim()
      else if (c.nodeType === 3 || t) head += c.nodeType === 3 ? esc(c.nodeValue.replace(/\s+/g, ' ')) : inline({ childNodes: [c] })
    })
    out += '  '.repeat(depth) + mark + head.trim() + '\n' + rest
  })
  return out
}
function table(el) {
  const rows = Array.from(el.querySelectorAll('tr')).map((tr) => Array.from(tr.children).map((c) => inline(c).trim().replace(/\|/g, '\\|').replace(/\n/g, ' ')))
  if (!rows.length) return ''
  const w = Math.max(...rows.map((r) => r.length))
  const pad = (r) => { while (r.length < w) r.push(''); return `| ${r.join(' | ')} |` }
  return [pad(rows[0]), `| ${Array(w).fill('---').join(' | ')} |`, ...rows.slice(1).map(pad)].join('\n') + '\n\n'
}
function blocks(n) {
  let out = ''
  n.childNodes.forEach((c) => {
    if (c.nodeType === 3) { if (c.nodeValue.trim()) out += esc(c.nodeValue.trim()) + '\n\n'; return }
    if (c.nodeType !== 1) return
    const t = c.tagName.toLowerCase()
    if (/^h[1-6]$/.test(t)) out += '#'.repeat(+t[1]) + ' ' + inline(c).trim() + '\n\n'
    else if (t === 'p') { const s = inline(c).trim(); if (s) out += s + '\n\n' }
    else if (t === 'ul' || t === 'ol') out += list(c, 0) + '\n'
    else if (t === 'blockquote') out += pre(blocks(c).trim(), '> ') + '\n\n'
    else if (t === 'pre') { const code = c.querySelector('code'); const lang = ((code && code.className) || '').replace(/.*language-(\S+).*/, '$1').replace(/^[^]*\s.*$/, ''); out += '```' + lang + '\n' + c.textContent.replace(/\n$/, '') + '\n```\n\n' }
    else if (t === 'hr') out += '---\n\n'
    else if (t === 'table') out += table(c)
    else out += blocks(c)
  })
  return out
}
export function htmlToMd(html) { return blocks(new DOMParser().parseFromString(html || '', 'text/html').body).replace(/\n{3,}/g, '\n\n').trim() + '\n' }
