// 页面切换进度条：点菜单后顶部出现一条细进度条，让人知道正在加载（懒加载的页面第一次打开要下载文件）。
let bar = null, timer = null, w = 0
function el() {
  if (!bar) { bar = document.createElement('div'); bar.id = 'route-bar'; document.body.appendChild(bar) }
  return bar
}
export function routeStart() {
  const b = el(); clearInterval(timer); w = 8
  b.style.transition = 'none'; b.style.opacity = '1'; b.style.width = w + '%'
  void b.offsetWidth
  b.style.transition = ''
  timer = setInterval(() => { w += (88 - w) * 0.12; b.style.width = w + '%' }, 200)
}
export function routeDone() {
  if (!bar) return
  clearInterval(timer); bar.style.width = '100%'
  setTimeout(() => { if (bar) bar.style.opacity = '0' }, 200)
}
