import { ElMessageBox } from 'element-plus'

/**
 * 表单未保存提醒：打开表单后调用 mark() 记下初始内容；
 * 之后按 Esc、点叉、点取消时，如果内容有改动，先问一句「放弃修改？」，避免一次手滑丢掉已经填好的内容。
 * 用法：dialog 加 :before-close="guard.beforeClose"，取消按钮用 guard.tryClose(() => (visible = false))。
 */
export function createDirtyGuard(getState) {
  let snap = ''
  const isDirty = () => JSON.stringify(getState()) !== snap
  const confirmDiscard = () => ElMessageBox.confirm('已经填写的内容还没有提交，现在关闭会丢失。', '放弃修改？', {
    type: 'warning', confirmButtonText: '放弃修改', cancelButtonText: '继续编辑', distinguishCancelAndClose: true
  })
  return {
    mark() { snap = JSON.stringify(getState()) },
    isDirty,
    beforeClose(done) { if (!isDirty()) return done(); confirmDiscard().then(() => done()).catch(() => {}) },
    tryClose(close) { if (!isDirty()) return close(); confirmDiscard().then(() => close()).catch(() => {}) }
  }
}
