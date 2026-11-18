<template>
  <BizPage title="发货管理" subtitle="为已接单的订单提交发货申请（数量、物流方式、单号、照片），仓储物流管理员审核后安排发运。部分发货可以分多次提交。" entity-name="发货单" endpoint="/sc/supplier/shipments" doc-type="SHIPMENT"
           keyword-hint="发货单 / 订单 / 物流单号" :columns="columns" :filters="filters" :toolbar="toolbar" :row-actions="actions" :ops-width="190" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { SHIP_STATUS, SHIP_METHOD } from '../../utils/dict'
const methods = Object.entries(SHIP_METHOD).map(([value, label]) => ({ value, label }))
const filters = [{ prop: 'status', label: '状态', options: Object.entries(SHIP_STATUS).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '发货单号', width: 150, link: true }, { prop: 'orderNo', label: '订单号', width: 150 }, { prop: 'spuName', label: '物料', minWidth: 140, fmt: (v, r) => v + (r.spec ? ' ' + r.spec : '') },
  { prop: 'shipQty', label: '发货数量', width: 100, fmt: (v, r) => `${Number(v)}${r.unit}` }, { prop: 'shipMethod', label: '物流方式', width: 100, fmt: (v) => SHIP_METHOD[v] || v },
  { prop: 'trackingNo', label: '物流单号', width: 140 }, { prop: 'status', label: '状态', width: 120, map: SHIP_STATUS }, { prop: 'reviewComment', label: '审核意见', minWidth: 130 },
  { prop: 'createdAt', label: '提交时间', width: 160, fmt: 'datetime' }
]
const toolbar = [{
  label: '提交发货申请', url: '/sc/supplier/shipments', okMsg: '发货申请已提交，等待仓储物流管理员审核，可在列表里上传发货照片',
  form: { title: '发货申请', okText: '提交', initial: () => ({ shipMethod: 'EXPRESS' }), fields: [
    { prop: 'orderId', label: '订单', type: 'select', optionsUrl: '/sc/supplier/shippable-orders', required: true, full: true },
    { prop: 'qty', label: '发货数量', type: 'number', hint: '不填则发订单剩余的全部数量' }, { prop: 'shipDate', label: '发货日期', type: 'date' },
    { prop: 'shipMethod', label: '物流方式', type: 'select', options: methods, required: true }, { prop: 'carrierName', label: '承运商/快递公司' },
    { prop: 'trackingNo', label: '物流单号', hint: '快递、零担、整车必须填写' }, { prop: 'remark', label: '备注', type: 'textarea' }] }
}]
const actions = [
  { label: '照片', photos: { type: 'SHIPMENT', editable: (r) => ['PENDING_REVIEW', 'REVIEW_REJECTED', 'REVIEWED'].includes(r.status) } },
  { label: '撤销', danger: true, show: (r) => ['PENDING_REVIEW', 'REVIEW_REJECTED'].includes(r.status), confirm: (r) => `确定撤销发货单 ${r.no} 吗？`, url: (r) => `/sc/supplier/shipments/${r.id}/cancel` }
]
</script>
