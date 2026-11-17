import { ref } from 'vue'

// 表格密度：紧凑（一屏多看约三分之一的行）/ 默认 / 宽松。全站表格统一生效，选择记在浏览器里。
const KEY = 'scm.density'
export const OPTIONS = [['compact', '紧凑'], ['normal', '默认'], ['loose', '宽松']]
export const density = ref('normal')

function apply() {
  const c = document.documentElement.classList
  c.toggle('d-compact', density.value === 'compact')
  c.toggle('d-loose', density.value === 'loose')
}
export function loadDensity() {
  let v = null
  try { v = localStorage.getItem(KEY) } catch { /* ignore */ }
  density.value = OPTIONS.some((o) => o[0] === v) ? v : 'normal'
  apply()
}
export function setDensity(v) {
  density.value = v
  try { localStorage.setItem(KEY, v) } catch { /* ignore */ }
  apply()
}
