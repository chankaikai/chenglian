const esc = (v) => String(v ?? '-').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')

/**
 * 打开独立打印窗口并调起浏览器打印（可另存为 PDF）。
 * opts: { title, no, statusText, fields:[[label,value]], columns:[label], rows:[[value]], approvals:[{node,status,who,time,comment}], footer }
 */
export function printDoc(opts) {
  const w = window.open('', '_blank')
  if (!w) { alert('浏览器拦截了打印窗口，请允许弹出窗口后重试'); return }
  const now = new Date().toLocaleString('zh-CN', { hour12: false })
  const fields = (opts.fields || []).map(([k, v]) => `<tr><th>${esc(k)}</th><td>${esc(v)}</td></tr>`).join('')
  let table = ''
  if (opts.columns && opts.rows) {
    table = `<h3>明细</h3><table class="grid"><thead><tr><th>#</th>${opts.columns.map((c) => `<th>${esc(c)}</th>`).join('')}</tr></thead><tbody>` +
      opts.rows.map((r, i) => `<tr><td>${i + 1}</td>${r.map((c) => `<td>${esc(c)}</td>`).join('')}</tr>`).join('') + '</tbody></table>'
  }
  let appr = ''
  if (opts.approvals && opts.approvals.length) {
    appr = `<h3>审批记录</h3><table class="grid"><thead><tr><th>节点</th><th>状态</th><th>审批人</th><th>意见</th><th>时间</th></tr></thead><tbody>` +
      opts.approvals.map((a) => `<tr><td>${esc(a.node)}</td><td>${esc(a.status)}</td><td>${esc(a.who)}</td><td>${esc(a.comment)}</td><td>${esc(a.time)}</td></tr>`).join('') + '</tbody></table>'
  }
  w.document.write(`<!doctype html><html><head><meta charset="utf-8"><title>${esc(opts.title)} ${esc(opts.no)}</title><style>
    body{font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;color:#111;margin:28px;font-size:13px}
    h1{font-size:20px;margin:0 0 4px} h3{font-size:14px;margin:18px 0 6px}
    .sub{color:#555;margin-bottom:12px;display:flex;justify-content:space-between}
    table{border-collapse:collapse;width:100%} th,td{border:1px solid #999;padding:5px 8px;text-align:left;vertical-align:top}
    th{background:#f2f2f2;font-weight:600;white-space:nowrap} .info th{width:16%} .info td{width:34%}
    .sign{display:flex;gap:40px;margin-top:36px} .sign div{flex:1;border-top:1px solid #333;padding-top:6px;color:#555}
    .foot{margin-top:18px;color:#777;font-size:11px}
    @page{size:A4;margin:10mm}@media print{body{margin:0}.noprint{display:none}thead{display:table-header-group}tr{break-inside:avoid}.sign{break-inside:avoid}}
  </style></head><body>
  <h1>澄链 SUPPLY·FLOW　${esc(opts.title)}</h1>
  <div class="sub"><span>单号：<b>${esc(opts.no)}</b>　状态：${esc(opts.statusText)}</span><span>打印时间：${esc(now)}</span></div>
  <table class="info">${pairRows(opts.fields || [])}</table>
  ${table}${appr}
  <div class="sign"><div>制单人</div><div>审核人</div><div>经办人 / 签收</div></div>
  <div class="foot">${esc(opts.footer || '本单据由澄链系统生成，打印件仅供内部使用。')}</div>
  <script>window.onload=function(){setTimeout(function(){window.print()},250)}<\/script></body></html>`)
  w.document.close()
}

function pairRows(fields) {
  let out = ''
  for (let i = 0; i < fields.length; i += 2) {
    const a = fields[i], b = fields[i + 1]
    out += `<tr><th>${esc(a[0])}</th><td>${esc(a[1])}</td>${b ? `<th>${esc(b[0])}</th><td>${esc(b[1])}</td>` : '<th></th><td></td>'}</tr>`
  }
  return out
}
