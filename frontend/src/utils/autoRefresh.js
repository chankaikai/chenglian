import { onBeforeUnmount, onMounted } from 'vue'
import { subscribe } from './realtime'

// 列表页自动刷新：服务器有任何变更时秒级刷新（见 realtime.js），另有每 20 秒定时刷新兜底，回到标签页时立刻刷新一次。
// 页面上有对话框/抽屉打开、输入框正在输入、标签页在后台时都不刷新，避免打断操作。
function busy() {
  if (document.hidden) return true
  const ae = document.activeElement
  if (ae && /^(INPUT|TEXTAREA|SELECT)$/.test(ae.tagName) && ae.value !== '' && !ae.closest('.el-pagination')) return true
  return [...document.querySelectorAll('.el-overlay')].some((o) => o.style.display !== 'none' && o.offsetParent !== null)
}

export function autoRefresh(fn, ms = 20000, opts = {}) {   // opts.all=true：任何写操作（含聊天、站内信等）都刷新，默认只在业务单据变化时刷新
  let timer = null
  async function tick() {
    if (busy()) return
    document.body.classList.add('auto-refreshing')
    try { await fn() } catch { /* 静默刷新失败不打扰用户 */ } finally {
      setTimeout(() => document.body.classList.remove('auto-refreshing'), 300)
    }
  }
  const onVis = () => { if (!document.hidden) tick() }
  // 服务器推送：有变更时 0.4 秒内合并成一次刷新
  let debounce = null, unsub = null
  const onPush = () => { clearTimeout(debounce); debounce = setTimeout(tick, 400) }
  onMounted(() => { timer = setInterval(tick, ms); document.addEventListener('visibilitychange', onVis); unsub = subscribe(onPush, { biz: !opts.all }) })
  onBeforeUnmount(() => { clearInterval(timer); clearTimeout(debounce); if (unsub) unsub(); document.removeEventListener('visibilitychange', onVis) })
}
