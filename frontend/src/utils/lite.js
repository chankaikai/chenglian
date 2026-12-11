import { ref } from 'vue'

// 性能模式：关闭毛玻璃模糊和动画，配置低的电脑 / 投影仪 / 远程桌面上更流畅。
// 第一次使用时，如果系统要求减少动画或 CPU 核数 ≤ 2，会自动开启；用户手动切换后以用户选择为准。
const KEY = 'scm.lite'
export const lite = ref(false)

function auto() {
  try { return matchMedia('(prefers-reduced-motion: reduce)').matches || (navigator.hardwareConcurrency || 8) <= 2 } catch { return false }
}
function apply() { document.documentElement.classList.toggle('lite', lite.value) }

export function loadLite() {
  let v = null
  try { v = localStorage.getItem(KEY) } catch { /* ignore */ }
  lite.value = v === null ? auto() : v === '1'
  apply()
  // 用户没手动选过时，系统「减少动态效果」设置改了就跟着变
  try {
    matchMedia('(prefers-reduced-motion: reduce)').addEventListener('change', () => {
      let saved = null
      try { saved = localStorage.getItem(KEY) } catch { /* ignore */ }
      if (saved === null) { lite.value = auto(); apply() }
    })
  } catch { /* 旧浏览器没有 addEventListener，忽略 */ }
}
export function setLite(on) {
  lite.value = !!on
  try { localStorage.setItem(KEY, on ? '1' : '0') } catch { /* ignore */ }
  apply()
}
