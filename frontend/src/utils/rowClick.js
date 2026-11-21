/** 表格行点击是否应该打开详情：点在按钮、开关、链接、勾选框、操作列上时不打开 */
export function isPlainRowClick(column, event) {
  if (column?.type === 'selection' || column?.label === '操作') return false
  return !(event?.target?.closest && event.target.closest('button, a, .el-switch, .el-checkbox, .el-link, .el-dropdown, input'))
}
