// 服务器固定使用北京时间（Asia/Shanghai），数据库里存的是北京时间的"墙上时间"字符串。
// 浏览器可能在别的时区（出差、海外），所以涉及"现在/已结束/未开始"的判断和展示，要先在北京时间与浏览器本地时间之间换算。
const SERVER_TZ = 'Asia/Shanghai'

/** 服务器返回的时间字符串（北京时间）→ Date */
export function fromServer(v) {
  if (!v) return new Date(NaN)
  const s = String(v).replace(' ', 'T')
  return new Date(/[zZ]|[+-]\d\d:?\d\d$/.test(s) ? s : s + '+08:00')
}

/** Date → 发给服务器的北京时间字符串 YYYY-MM-DDTHH:mm:ss */
export function toServerStr(d) {
  const p = Object.fromEntries(new Intl.DateTimeFormat('en-CA', {
    timeZone: SERVER_TZ, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit'
  }).formatToParts(d).map((x) => [x.type, x.value]))
  return `${p.year}-${p.month}-${p.day}T${p.hour}:${p.minute}:${p.second}`
}

const two = (n) => String(n).padStart(2, '0')
/** 服务器时间 → 浏览器本地时间显示，part: 'dt' 日期+时间 / 't' 仅时间 */
export function fmtLocal(v, part = 'dt') {
  const d = fromServer(v)
  if (isNaN(d)) return '-'
  const t = `${two(d.getHours())}:${two(d.getMinutes())}`
  return part === 't' ? t : `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())} ${t}`
}

/** 浏览器与服务器的时差提示：同为北京时间返回空串 */
export function tzNote() {
  const off = -new Date().getTimezoneOffset() // 分钟，东为正
  if (off === 480) return ''
  const h = off / 60
  return `你的电脑当前时区为 UTC${h >= 0 ? '+' : ''}${h}，会议时间已按你电脑的本地时间显示和选择，系统会自动换算`
}
