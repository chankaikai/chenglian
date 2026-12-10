/**
 * 让表格的行可以用键盘操作：Tab 聚焦到行，回车或空格打开详情。
 * 用法：<el-table v-row-keys="(index) => onRowByIndex(index)"> ，index 是该行在当前表格中的序号。
 * 行里的按钮、链接、开关、输入框自己处理回车，不会被拦截。
 */
function mark(el) {
  el.querySelectorAll('.el-table__body-wrapper tbody tr.el-table__row').forEach((tr) => { if (!tr.hasAttribute('tabindex')) tr.setAttribute('tabindex', '0') })
}

export const vRowKeys = {
  mounted(el, binding) {
    mark(el)
    el.__rowKeysObserver = new MutationObserver(() => mark(el))
    el.__rowKeysObserver.observe(el, { childList: true, subtree: true })
    el.__rowKeysHandler = (e) => {
      if (e.key !== 'Enter' && e.key !== ' ') return
      const tr = e.target
      if (!tr?.matches?.('tr.el-table__row')) return          // 焦点在行内的按钮、输入框上时不处理
      const rows = Array.from(tr.parentElement.children).filter((x) => x.matches('tr.el-table__row'))
      const i = rows.indexOf(tr)
      if (i < 0) return
      e.preventDefault()
      el.__rowKeysFn?.(i)
    }
    el.addEventListener('keydown', el.__rowKeysHandler)
    el.__rowKeysFn = binding.value
  },
  updated(el, binding) { el.__rowKeysFn = binding.value },
  unmounted(el) {
    el.__rowKeysObserver?.disconnect()
    el.removeEventListener('keydown', el.__rowKeysHandler)
  }
}
