<template>
  <BizPage :key="countId" title="盘点明细" subtitle="录入每个批次的实盘数量，系统自动算出盈亏（实盘 − 账面）。" entity-name="明细" endpoint="/sc/wms/count-items" :fixed-params="{ countId }"
           keyword-hint="物料 / SKU / 批次" :columns="columns" :filters="filters" :row-actions="actions" :ops-width="90" />
</template>
<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import BizPage from '../../components/BizPage.vue'
import { matName, num } from '../../utils/bizFmt'
const route = useRoute()
const countId = computed(() => route.query.countId)
const filters = [{ prop: 'todo', label: '录入情况', options: [{ value: '1', label: '未录入' }] }, { prop: 'onlyDiff', label: '差异', options: [{ value: '1', label: '仅有差异' }] }]
const columns = [
  { prop: 'countNo', label: '盘点单', width: 150 }, { prop: 'skuCode', label: 'SKU', width: 120 }, { prop: 'spuName', label: '物料', minWidth: 140, fmt: matName },
  { prop: 'batchNo', label: '批次', width: 120 }, { prop: 'locationCode', label: '库位', width: 90 }, { prop: 'bookQty', label: '账面', width: 90, fmt: num },
  { prop: 'actualQty', label: '实盘', width: 90, fmt: (v) => (v == null ? '-' : Number(v)) }, { prop: 'diffQty', label: '盈亏', width: 90, fmt: (v) => (v == null ? '-' : (Number(v) > 0 ? '+' : '') + Number(v)) },
  { prop: 'note', label: '备注', minWidth: 120 }
]
const actions = [{ label: '录入实盘', show: (r) => r.countStatus === 'COUNTING', url: (r) => `/sc/wms/count-items/${r.id}/actual`,
  form: { title: '录入实盘数量', okText: '保存', initial: (r) => ({ actualQty: r.actualQty == null ? Number(r.bookQty) : Number(r.actualQty), note: r.note }), fields: [{ prop: 'actualQty', label: '实盘数量', type: 'number', required: true, allowZero: true }, { prop: 'note', label: '备注' }] } }]
</script>
