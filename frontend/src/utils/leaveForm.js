
const BLESS = '愿您前程似锦，新程顺遂，未来每一步都走得坚定而明亮。'
const esc = (s) => String(s ?? '—').replace(/[&<>]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' }[c]))
const uid = (u) => String(u || '').split('#')[0]
const FONT = "font-family:'Microsoft YaHei','PingFang SC',sans-serif"

// ---- 用画布画纪念徽章和纪念印，转成图片嵌进 Word ----
function medal(symbol, top, bottom, ribbon) {
  const c = document.createElement('canvas'); c.width = 240; c.height = 300
  const x = c.getContext('2d')
  // 绶带
  x.fillStyle = ribbon
  x.beginPath(); x.moveTo(70, 150); x.lineTo(40, 292); x.lineTo(88, 262); x.lineTo(110, 296); x.lineTo(124, 160); x.closePath(); x.fill()
  x.beginPath(); x.moveTo(170, 150); x.lineTo(200, 292); x.lineTo(152, 262); x.lineTo(130, 296); x.lineTo(116, 160); x.closePath(); x.fill()
  // 奖章本体
  const g = x.createRadialGradient(105, 80, 10, 120, 100, 100)
  g.addColorStop(0, top); g.addColorStop(1, bottom)
  x.beginPath(); x.arc(120, 105, 92, 0, Math.PI * 2); x.fillStyle = g; x.fill()
  x.lineWidth = 6; x.strokeStyle = '#8a5f12'; x.stroke()
  x.beginPath(); x.arc(120, 105, 72, 0, Math.PI * 2); x.lineWidth = 3; x.strokeStyle = 'rgba(255,255,255,.75)'; x.stroke()
  x.fillStyle = '#7a4f08'; x.font = 'bold 74px "Microsoft YaHei", sans-serif'; x.textAlign = 'center'; x.textBaseline = 'middle'
  x.fillText(symbol, 120, 108)
  return c.toDataURL('image/png')
}
function seal(text) {
  const c = document.createElement('canvas'); c.width = 200; c.height = 200
  const x = c.getContext('2d')
  x.strokeStyle = '#c0392b'; x.fillStyle = '#c0392b'; x.lineWidth = 8
  x.beginPath(); x.arc(100, 100, 88, 0, Math.PI * 2); x.stroke()
  x.lineWidth = 2; x.beginPath(); x.arc(100, 100, 76, 0, Math.PI * 2); x.stroke()
  x.textAlign = 'center'; x.textBaseline = 'middle'
  x.font = 'bold 34px "Microsoft YaHei", sans-serif'; x.fillText('澄链', 100, 72)
  x.font = 'bold 22px "Microsoft YaHei", sans-serif'; x.fillText(text, 100, 118)
  x.font = '14px sans-serif'; x.fillText('SUPPLY·FLOW', 100, 152)
  return c.toDataURL('image/png')
}

const MARGINS = { top: 900, bottom: 900, left: 1100, right: 1100 }

/** 离职纪念表（主动离职）：金边、徽章、纪念印，有纪念意义。 */
function resignHtml(i) {
  const tenureShort = (String(i.tenure || '').match(/^(\d+) 年/) || [])[1]
  const m1 = medal(tenureShort ? tenureShort : '★', '#fff1b8', '#e0a526', '#d64545')
  const m2 = medal('★', '#fff7d6', '#f0b429', '#2b6cb0')
  const m3 = medal('♥', '#ffe3e3', '#f08a8a', '#c0392b')
  const stamp = seal('留念')
  const cell = (k, v) => `<td style="width:16%;padding:9px 10px;color:#8a6d2b;font-size:10.5pt;border-bottom:1px solid #ecd9a6">${k}</td><td style="width:34%;padding:9px 10px;font-size:12pt;border-bottom:1px solid #ecd9a6">${esc(v)}</td>`
  const medalCell = (src, t1, t2) => `<td style="width:33%;text-align:center;padding:6px"><img src="${src}" width="96" height="120" /><div style="font-size:11pt;font-weight:bold;color:#8a5f12;margin-top:4px">${t1}</div><div style="font-size:9pt;color:#9ca3af">${t2}</div></td>`
  return `<!DOCTYPE html><html><head><meta charset="utf-8"></head><body style="${FONT};color:#1f2937">
  <table style="width:100%;border:4px double #b8892b;border-collapse:collapse"><tbody><tr><td style="padding:26px 30px;background:#fffdf5">
    <p style="text-align:center;letter-spacing:8px;color:#b8892b;font-size:11pt;margin:0">澄链 · SUPPLY·FLOW</p>
    <h1 style="text-align:center;font-size:30pt;margin:12px 0 2px;font-weight:600;color:#7a4f08">离职纪念表</h1>
    <p style="text-align:center;color:#b8892b;font-size:10pt;margin:0 0 6px;letter-spacing:3px">CERTIFICATE OF SERVICE</p>
    <p style="text-align:center;color:#d4a937;font-size:14pt;margin:0 0 10px">✦ ✦ ✦</p>
    <table style="width:100%;border-collapse:collapse;margin-bottom:8px"><tbody><tr>
      ${medalCell(m1, '同行徽章', `同行 ${esc(i.tenure)}`)}${medalCell(m2, '协作徽章', '感谢每一次并肩')}${medalCell(m3, '感谢徽章', '谢谢您的付出')}
    </tr></tbody></table>
    <p style="font-size:12pt;line-height:1.9;margin:10px 0 14px;text-align:center">感谢 <b style="font-size:14pt">${esc(i.realName)}</b> 在澄链度过的每一天。<br/>以下是这段同行时光的记录：</p>
    <table style="width:100%;border-collapse:collapse;margin-bottom:20px"><tbody>
      <tr>${cell('姓名', i.realName)}${cell('工号', i.empNo)}</tr>
      <tr>${cell('个人ID', uid(i.username))}${cell('性别', i.gender)}</tr>
      <tr>${cell('所在部门', i.deptName)}${cell('职位', i.position || (i.roles || []).join('、'))}</tr>
      <tr>${cell('入职日期', i.hireDate)}${cell('离职日期', i.leaveDate)}</tr>
      <tr>${cell('在职时长', i.tenure)}${cell('出具日期', i.printedAt)}</tr>
    </tbody></table>
    <p style="text-align:center;font-size:15pt;line-height:2;margin:22px 0 14px;color:#8a5f12">${BLESS}</p>
    <table style="width:100%;border-collapse:collapse"><tbody><tr>
      <td style="width:60%;font-size:9pt;color:#9ca3af;vertical-align:bottom">本表仅作留念。账户在下载本表后即被回收并注销，所有权限同步收回。</td>
      <td style="text-align:right"><img src="${stamp}" width="96" height="96" /></td>
    </tr></tbody></table>
  </td></tr></tbody></table></body></html>`
}

/** 辞退表（公司解除劳动合同/开除）：正式、克制，无纪念元素。 */
function dismissHtml(i) {
  const row = (k, v) => `<tr><td style="width:24%;padding:10px 14px;background:#f3f4f6;border:1px solid #d1d5db;font-size:11pt">${k}</td><td style="padding:10px 14px;border:1px solid #d1d5db;font-size:12pt">${esc(v)}</td></tr>`
  return `<!DOCTYPE html><html><head><meta charset="utf-8"></head><body style="${FONT};color:#111827">
  <p style="text-align:center;color:#6b7280;font-size:10.5pt;margin:0">澄链 · SUPPLY·FLOW</p>
  <h1 style="text-align:center;font-size:24pt;margin:10px 0 4px;font-weight:600">辞退表</h1>
  <p style="text-align:center;color:#9ca3af;font-size:10pt;margin:0 0 22px">解除劳动关系确认</p>
  <p style="font-size:12pt;line-height:1.9;margin:0 0 14px">兹确认 <b>${esc(i.realName)}</b> 与公司的劳动关系已于 ${esc(i.leaveDate)} 解除，相关信息如下：</p>
  <table style="width:100%;border-collapse:collapse;margin-bottom:20px"><tbody>
    ${row('姓名', i.realName)}${row('工号', i.empNo)}${row('个人ID', uid(i.username))}${row('所在部门', i.deptName)}
    ${row('职位', i.position || (i.roles || []).join('、'))}${row('入职日期', i.hireDate)}${row('解除日期', i.leaveDate)}${row('在职时长', i.tenure)}
    ${row('解除原因', i.reason || '—')}
  </tbody></table>
  <p style="font-size:11pt;line-height:1.9;margin:0 0 6px"><b>事项说明</b></p>
  <p style="font-size:11pt;line-height:1.9;margin:0 0 20px;color:#374151">1. 本人账户自下载本表后即被回收并注销，所有系统权限同步收回，不可再登录或操作。<br/>2. 请按公司规定完成资料、设备及工作事项的交接。<br/>3. 如对本表内容有异议，请在 3 个工作日内向人事部门反映。</p>
  <table style="width:100%;border-collapse:collapse;margin-top:30px"><tbody><tr>
    <td style="width:50%;font-size:11pt;padding:6px 0">员工签收：＿＿＿＿＿＿＿＿＿＿＿＿</td>
    <td style="font-size:11pt;padding:6px 0">人事部门：＿＿＿＿＿＿＿＿＿＿＿＿</td></tr>
    <tr><td style="font-size:11pt;padding:12px 0">日　　期：${esc(i.printedAt)}</td><td style="font-size:11pt;padding:12px 0">日　　期：${esc(i.printedAt)}</td></tr>
  </tbody></table></body></html>`
}

export function leaveDocName(i) {
  return `${i.type === 'DISMISS' ? '辞退表' : '离职纪念表'}-${i.realName}-${i.empNo || ''}.docx`
}
export async function buildLeaveDoc(i) {
  const { asBlob } = await import('html-docx-js-typescript') // 体积大，只在生成文档时才下载
  return asBlob(i.type === 'DISMISS' ? dismissHtml(i) : resignHtml(i), { margins: MARGINS })
}

/** 下载页提示，主动离职与被辞退通用。 */
export const LEFT_NOTICES = [
  '点击下载后，您的账户将立即被回收并注销，之后无法再登录，也无法进行任何操作。',
  '您在系统内的全部权限（角色、菜单、审批、云上云访问等）将同时收回。',
  '请务必保存好下载的文件。账户注销后，本表无法再次获取。',
  '您已加入的聊天群组将自动退出；手机号、证件号、工号等个人信息将被释放。',
  '您云上云中尚未交接的文件，将按公司规定交接或清理，之后无法自行取回。',
]
export const LEFT_MESSAGES = {
  RESIGN: '您的离职手续已办理完成。感谢您在这里度过的时光，愿您前程似锦，新程顺遂，未来每一步都走得坚定而明亮。',
  DISMISS: '您与公司的劳动关系已解除，相关手续已办理完成。请下载辞退表并妥善保存。',
}
export const LEFT_MESSAGE = LEFT_MESSAGES.RESIGN
