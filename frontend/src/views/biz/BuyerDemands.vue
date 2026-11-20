<template>
  <BizPage doc-type="DEMAND" title="需求管理" subtitle="发布采购需求，供应商在线报价；没有供应商响应前可以撤回，订单验收完成后可以关闭。" entity-name="需求" endpoint="/sc/buyer/demands" keyword-hint="需求号 / 物料"
           :columns="columns" :filters="filters" :toolbar="toolbar" :row-actions="actions" :ops-width="220" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, qtyUnit } from '../../utils/bizFmt'
import { DEMAND_STATUS, label } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(DEMAND_STATUS).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '需求号', width: 150, link: true }, { prop: 'spuName', label: '物料', minWidth: 150, fmt: matName },
  { prop: 'qty', label: '数量', width: 100, fmt: qtyUnit }, { prop: 'expectDate', label: '期望交期', width: 110, fmt: 'date' },
  { prop: 'warehouseName', label: '收货仓库', width: 110 }, { prop: 'quoteCount', label: '报价数', width: 80 }, { prop: 'minPrice', label: '最低报价', width: 100, fmt: 'money' },
  { prop: 'status', label: '状态', width: 120, map: DEMAND_STATUS }, { prop: 'orderNo', label: '订单号', width: 150 }, { prop: 'createdAt', label: '发布时间', width: 160, fmt: 'datetime' }
]
const toolbar = [{
  label: '发布需求', url: '/sc/buyer/demands', okMsg: '需求已发布，相关供应商已收到通知',
  form: { title: '发布采购需求', okText: '发布', initial: () => ({}), fields: [
    { prop: 'skuId', label: '物料（SKU）', type: 'select', optionsKind: 'sku', required: true, full: true },
    { prop: 'qty', label: '数量', type: 'number', required: true }, { prop: 'expectDate', label: '期望交期', type: 'date', future: true, required: true },
    { prop: 'warehouseId', label: '收货仓库', type: 'select', optionsKind: 'warehouse', required: true, full: true },
    { prop: 'remark', label: '备注', type: 'textarea' }] }
}]
const actions = [
  { label: '查看报价', show: (r) => r.quoteCount > 0, to: (r) => ({ path: '/buyer/quotes', query: { demandId: r.id } }) },
  { label: '去下单', show: (r) => r.status === 'CONFIRMED', to: () => ({ path: '/buyer/orders' }) },
  { label: '撤回', danger: true, show: (r) => r.status === 'PENDING_RESPONSE', confirm: (r) => `确定撤回需求 ${r.no} 吗？`, url: (r) => `/sc/buyer/demands/${r.id}/withdraw` },
  { label: '关闭', show: (r) => r.status === 'ORDERED', confirm: (r) => `确定关闭需求 ${r.no} 吗？只有订单已验收或已结算的需求才能关闭。`, url: (r) => `/sc/buyer/demands/${r.id}/close` }
]
</script>
