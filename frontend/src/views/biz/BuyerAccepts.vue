<template>
  <BizPage title="收货验收" subtitle="货物签收入库后在这里登记验收：实收数量、合格数量、验收结论和照片。部分合格或不合格的数量可以发起退换货；合格数量自动生成对账单。" entity-name="验收单" endpoint="/sc/buyer/accepts" doc-type="ACCEPT"
           keyword-hint="验收单 / 发货单 / 订单 / 物料" :columns="columns" :filters="filters" :toolbar="toolbar" :row-actions="actions" :ops-width="110" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { ACCEPT_RESULT } from '../../utils/dict'
const filters = [{ prop: 'result', label: '结论', options: Object.entries(ACCEPT_RESULT).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '验收单号', width: 150, link: true }, { prop: 'shipmentNo', label: '发货单', width: 150 }, { prop: 'orderNo', label: '订单', width: 150 }, { prop: 'supplierName', label: '供应商', minWidth: 120 },
  { prop: 'spuName', label: '物料', minWidth: 130, fmt: (v, r) => v + (r.spec ? ' ' + r.spec : '') }, { prop: 'recvQty', label: '实收', width: 80, fmt: (v) => Number(v) },
  { prop: 'acceptQty', label: '合格', width: 80, fmt: (v) => Number(v) }, { prop: 'rejectQty', label: '不合格', width: 80, fmt: (v) => Number(v) }, { prop: 'result', label: '结论', width: 100, map: ACCEPT_RESULT },
  { prop: 'createdAt', label: '验收时间', width: 160, fmt: 'datetime' }
]
const toolbar = [{
  label: '登记验收', url: '/sc/buyer/accepts', okMsg: '验收已登记，合格数量已生成对账单；可在列表里上传验收照片',
  form: { title: '登记验收', okText: '提交验收', fields: [
    { prop: 'shipmentId', label: '已签收发货单', type: 'select', optionsUrl: '/sc/buyer/acceptable-shipments', required: true, full: true },
    { prop: 'acceptQty', label: '合格数量', type: 'number', hint: '不填则视为全部合格；少于实收的部分按不合格处理' }, { prop: 'remark', label: '验收说明', type: 'textarea', full: true }] }
}]
const actions = [{ label: '照片', photos: { type: 'ACCEPT', editable: () => true } }]
</script>
