import { reactive } from 'vue'
import http from '../api/http'

/**
 * 侧栏红点和工作台共用的首页数据，一次请求取完（后端 /home/summary）。
 * 同一时刻多处调用只会发一次请求；1.5 秒内重复调用直接用刚取到的结果。
 */
export const home = reactive({ todoCount: null, todoBreakdown: null, todo: null, actions: null, unread: null, chat: null, mail: null })
let inflight = null, last = 0

export function loadHome(force = false) {
  if (inflight) return inflight
  if (!force && Date.now() - last < 1500) return Promise.resolve()
  inflight = http.get('/home/summary', { silent: true })
    .then((d) => { if (d) Object.assign(home, d); last = Date.now() })
    .catch(() => { /* 失败时保持上次的数据 */ })
    .finally(() => { inflight = null })
  return inflight
}
