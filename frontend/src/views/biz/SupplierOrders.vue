<template>
  <BizPage title="订单接收" subtitle="确认接单或说明原因拒单；接单后反馈生产进度，预计完成时间晚于交期时系统会向采购方发延期预警。" entity-name="订单" endpoint="/sc/supplier/orders" doc-type="ORDER" keyword-hint="订单号 / 采购方"
           :columns="columns" :filters="filters" :row-actions="actions" :ops-width="220" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { ORDER_STATUS } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(ORDER_STATUS).filter(([k]) => !['PENDING_APPROVAL', 'APPROVAL_REJECTED'].includes(k)).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '订单号', width: 150, link: true }, { prop: 'buyerName', label: '采购方', width: 100 }, { prop: 'itemsText', label: '物料明细', minWidth: 200 },
  { prop: 'totalAmount', label: '金额', width: 110, fmt: 'money' }, { prop: 'deliveryDate', label: '交期', width: 110, fmt: 'date' }, { prop: 'warehouseName', label: '收货仓库', width: 110 },
  { prop: 'status', label: '状态', width: 120, map: ORDER_STATUS }, { prop: 'reason', label: '原因说明', minWidth: 130 }, { prop: 'createdAt', label: '下单时间', width: 160, fmt: 'datetime' }
]
const STAGES = [{ value: 'PREPARING', label: '备料' }, { value: 'PRODUCING', label: '生产中' }, { value: 'QC', label: '质检中' }, { value: 'PACKING', label: '包装中' }, { value: 'READY', label: '待发货' }]
const actions = [
  { label: '接单', show: (r) => r.status === 'CREATED', confirm: (r) => `确认接单 ${r.no}？`, url: (r) => `/sc/supplier/orders/${r.id}/confirm` },
  { label: '拒单', danger: true, show: (r) => r.status === 'CREATED', url: (r) => `/sc/supplier/orders/${r.id}/reject`,
    form: { title: '拒绝接单', tip: '拒单后采购方会收到通知并改选其他供应商。', okText: '确认拒单', fields: [{ prop: 'reason', label: '拒单原因', type: 'textarea', required: true, full: true }] } },
  { label: '生产反馈', show: (r) => ['CONFIRMED', 'IN_PRODUCTION'].includes(r.status), url: (r) => `/sc/supplier/orders/${r.id}/feedback`,
    form: { title: '生产反馈', okText: '提交', initial: (r) => ({ expectFinish: r.deliveryDate }), fields: [
      { prop: 'stage', label: '当前阶段', type: 'select', options: STAGES, required: true }, { prop: 'expectFinish', label: '预计完成时间', type: 'date', future: true },
      { prop: 'exceptionNote', label: '异常说明', type: 'textarea', full: true, hint: '有异常（缺料、设备故障等）时填写，采购方会收到通知' }] } }
]
</script>
