import { ref } from 'vue'

// 手机端表格：默认把每一行显示成一张卡片（左侧字段名、右侧内容），也可以切回横向滑动。
const KEY = 'scm.mcards'
export const cards = ref(true)
const mq = () => window.innerWidth <= 760
let timer = 0

function label() {
  if (!mq() || !cards.value) return
  document.querySelectorAll('.el-table').forEach((tb) => {
    const ths = [...tb.querySelectorAll('.el-table__header-wrapper thead tr:last-child th')]
    if (!ths.length) return
    const names = ths.map((th) => (th.querySelector('.cell')?.textContent || '').trim())
    tb.querySelectorAll('.el-table__body tr.el-table__row').forEach((tr) => {
      const tds = tr.children
      for (let i = 0; i < tds.length; i++) {
        const v = names[i] || ''
        if (tds[i].getAttribute('data-label') !== v) tds[i].setAttribute('data-label', v)
      }
    })
  })
}
function apply() {
  document.documentElement.classList.toggle('m-cards', mq() && cards.value)
  label()
}
export function loadMobileTable() {
  try { cards.value = localStorage.getItem(KEY) !== '0' } catch { /* ignore */ }
  apply()
  new MutationObserver(() => {
    if (timer) return
    timer = requestAnimationFrame(() => { timer = 0; label() })
  }).observe(document.body, { childList: true, subtree: true })
  window.addEventListener('resize', apply)
}
export function setCards(v) {
  cards.value = v
  try { localStorage.setItem(KEY, v ? '1' : '0') } catch { /* ignore */ }
  apply()
}
