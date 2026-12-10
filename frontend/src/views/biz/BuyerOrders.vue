<template>
  <BizPage title="订单管理" subtitle="从已选定报价的需求创建订单，并跟踪订单进度。供应商确认接单之前可以取消；订单金额达到流程配置里的阈值时需要审批。" entity-name="订单" endpoint="/sc/buyer/orders" doc-type="ORDER"
           keyword-hint="订单号 / 供应商" :columns="columns" :filters="filters" :toolbar="toolbar" :row-actions="actions" :ops-width="200" export-key="orders" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { ORDER_STATUS } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(ORDER_STATUS).map(([value, v]) => ({ value, label: v[0] })) }, { prop: 'supplierId', label: '供应商', optionsKind: 'supplier' }]
const columns = [
  { prop: 'no', label: '订单号', width: 150, link: true }, { prop: 'supplierName', label: '供应商', minWidth: 140 }, { prop: 'itemsText', label: '物料明细', minWidth: 200 },
  { prop: 'totalAmount', label: '金额', width: 110, fmt: 'money' }, { prop: 'deliveryDate', label: '交期', width: 150, fmt: (v, r) => (v ? String(v).slice(0, 10) + (r.delayWarn ? '（预计延期）' : '') : '-') },
  { prop: 'status', label: '状态', width: 120, map: ORDER_STATUS }, { prop: 'reason', label: '原因说明', minWidth: 140 }, { prop: 'createdAt', label: '下单时间', width: 160, fmt: 'datetime' }
]
const toolbar = [{
  label: '创建订单', url: '/sc/buyer/orders', okMsg: '订单已创建',
  form: { title: '创建采购订单', tip: '只能选已经选定报价的需求。数量、交期、地址不填时，按需求和报价自动带出。', okText: '创建', initial: () => ({}), fields: [
    { prop: 'demandId', label: '需求', type: 'select', optionsUrl: '/sc/buyer/orderable-demands', required: true, full: true },
    { prop: 'qty', label: '订购数量', type: 'number', hint: '不填则取需求数量与可供数量中较小的' }, { prop: 'deliveryDate', label: '交期', type: 'date', future: true },
    { prop: 'address', label: '收货地址', full: true, placeholder: '不填则使用收货仓库地址' }, { prop: 'remark', label: '备注', type: 'textarea' }] }
}]
const actions = [
  { label: '取消订单', danger: true, show: (r) => ['PENDING_APPROVAL', 'APPROVAL_REJECTED', 'CREATED', 'SUPPLIER_REJECTED'].includes(r.status), url: (r) => `/sc/buyer/orders/${r.id}/cancel`,
    form: { title: '取消订单', tip: '取消后需求会回到「已有报价」，可以重新选定其他报价。', fields: [{ prop: 'reason', label: '取消原因', type: 'textarea', full: true }], okText: '确认取消' } },
  { label: '重新提交', show: (r) => r.status === 'APPROVAL_REJECTED', confirm: (r) => `订单 ${r.no} 审批被驳回（${r.reason || ''}），确定重新提交审批吗？`, url: (r) => `/sc/buyer/orders/${r.id}/resubmit` },
  { label: '重新排期', show: (r) => ['CONFIRMED', 'IN_PRODUCTION', 'PARTIAL_SHIPPED'].includes(r.status), url: (r) => `/sc/buyer/orders/${r.id}/reschedule`,
    form: { title: '重新排期', tip: '与供应商协商后调整交期，供应商会收到通知。', fields: [{ prop: 'deliveryDate', label: '新交期', type: 'date', future: true, required: true }], initial: (r) => ({ deliveryDate: r.deliveryDate }) } }
]
</script>
