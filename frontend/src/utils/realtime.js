// 秒级实时：向服务器发长轮询（最多挂 25 秒），一有人保存/审批/收发货，服务器立刻返回，所有订阅者马上刷新。
// 轮询失败时每 3 秒重试；退出登录后自动停止。页面里原有的 20 秒定时刷新作为兜底保留。
const subs = new Set()
let running = false, stopFlag = false

// 订阅者分两类：默认（侧栏红点等）任何写操作都通知；opts.biz=true（业务列表页）只在业务单据有变化时通知，
// 聊天、邮件、在线办公等写操作不会触发它们刷新。
export function subscribe(fn, opts = {}) { const s = { fn, biz: !!opts.biz }; subs.add(s); return () => subs.delete(s) }

export function startRealtime() {
  if (running) return
  running = true; stopFlag = false
  loop()
}
export function stopRealtime() { stopFlag = true; running = false }

async function loop() {
  let since = null, sinceBiz = null
  while (!stopFlag) {
    const token = localStorage.getItem('token')
    if (!token) break
    try {
      const url = '/api/events/poll' + (since === null ? '' : `?since=${since}`)
      const r = await fetch(url, { headers: { Authorization: `Bearer ${token}` } })
      if (r.status === 401 || r.status === 403) break
      const j = await r.json()
      const v = j?.data?.version
      if (typeof v === 'number') {
        const b = typeof j.data.biz === 'number' ? j.data.biz : v
        if (since !== null && v > since) {
          // 任何人一次保存都会通知所有在线页面；随机错开 0~2.5 秒再刷新，避免上百个页面同一瞬间一起打接口把小服务器压垮
          const jitter = Math.random() * 2500
          const bizChanged = sinceBiz === null || b > sinceBiz
          subs.forEach((s) => { if (s.biz && !bizChanged) return; setTimeout(() => { try { s.fn() } catch { /* 单个订阅者出错不影响其它 */ } }, jitter) })
        }
        since = v; sinceBiz = b
      }
    } catch {
      await new Promise((res) => setTimeout(res, 3000))
    }
  }
  running = false
}
