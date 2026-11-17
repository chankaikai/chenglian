<template>
  <BizPage title="我的报价" subtitle="报价历史；待采购方确认的报价可以撤回。" entity-name="报价" endpoint="/sc/supplier/quotes" keyword-hint="需求号 / 物料" :columns="columns" :filters="filters" :row-actions="actions" :ops-width="90" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { QUOTE_STATUS } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(QUOTE_STATUS).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [{ prop: 'demandNo', label: '需求号', width: 150 }, { prop: 'spuName', label: '物料', minWidth: 150, fmt: (v, r) => v + (r.spec ? ' ' + r.spec : '') },
  { prop: 'price', label: '单价', width: 100, fmt: 'money' }, { prop: 'qty', label: '可供数量', width: 100, fmt: (v, r) => `${Number(v)}${r.unit}` },
  { prop: 'earliestDate', label: '最早交期', width: 110, fmt: 'date' }, { prop: 'status', label: '状态', width: 120, map: QUOTE_STATUS }, { prop: 'createdAt', label: '报价时间', width: 160, fmt: 'datetime' }]
const actions = [{ label: '撤回', danger: true, show: (r) => r.status === 'SUBMITTED', confirm: '确定撤回这份报价吗？', url: (r) => `/sc/supplier/quotes/${r.id}/withdraw` }]
</script>
