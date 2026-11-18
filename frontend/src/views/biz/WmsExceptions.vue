<template>
  <BizPage title="异常处理" subtitle="收货数量差异、物流延误、货物破损等异常集中在这里登记和处理，处理后写明结果。" entity-name="异常单" endpoint="/sc/wms/exceptions"
           keyword-hint="异常单 / 说明 / 发货单 / 订单" :columns="columns" :filters="filters" :row-actions="actions" :ops-width="90" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { EXC_TYPE, EXC_STATUS } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: [{ value: 'OPEN', label: '待处理' }, { value: 'HANDLED', label: '已处理' }] }, { prop: 'excType', label: '类型', options: Object.entries(EXC_TYPE).map(([value, label]) => ({ value, label })) }]
const columns = [
  { prop: 'no', label: '异常单号', width: 150 }, { prop: 'excType', label: '类型', width: 100, fmt: (v) => EXC_TYPE[v] || v }, { prop: 'shipmentNo', label: '发货单', width: 150 }, { prop: 'orderNo', label: '订单', width: 150 },
  { prop: 'description', label: '异常说明', minWidth: 200 }, { prop: 'status', label: '状态', width: 90, map: EXC_STATUS }, { prop: 'handleNote', label: '处理结果', minWidth: 150 },
  { prop: 'createdAt', label: '登记时间', width: 160, fmt: 'datetime' }
]
const actions = [{ label: '处理', show: (r) => r.status === 'OPEN', url: (r) => `/sc/wms/exceptions/${r.id}/handle`,
  form: { title: '处理异常', okText: '标记已处理', fields: [{ prop: 'handleNote', label: '处理结果', type: 'textarea', required: true, full: true }] } }]
</script>
