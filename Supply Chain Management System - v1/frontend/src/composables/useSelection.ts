import { computed, reactive, ref } from 'vue'

/**
 * 列表勾选状态。勾选以记录编号保存，所有统计都只针对「当前显示的行」，
 * 因此搜索或筛选之后，全选 / 取消全选只作用于筛选结果；清空筛选后，之前勾选的记录仍然保留。
 */
export function useSelection(rows: { value: any[] }, key = 'id') {
  const picked = ref<Set<any>>(new Set())
  const count = computed(() => rows.value.filter(r => picked.value.has(r[key])).length)
  const allSelected = computed(() => rows.value.length > 0 && count.value === rows.value.length)
  const some = computed(() => count.value > 0 && !allSelected.value)
  const ids = computed(() => rows.value.filter(r => picked.value.has(r[key])).map(r => r[key]))
  function isSelected(row: any) { return picked.value.has(row[key]) }
  function toggle(row: any, on?: boolean) {
    const next = new Set(picked.value)
    const want = on === undefined ? !next.has(row[key]) : on
    if (want) next.add(row[key]); else next.delete(row[key])
    picked.value = next
  }
  /** 当前显示的行全部选中时执行取消全选，否则执行全选。 */
  function toggleAll() {
    const next = new Set(picked.value)
    if (allSelected.value) rows.value.forEach(r => next.delete(r[key]))
    else rows.value.forEach(r => next.add(r[key]))
    picked.value = next
  }
  function clear() { picked.value = new Set() }
  return reactive({ count, allSelected, some, ids, isSelected, toggle, toggleAll, clear })
}
