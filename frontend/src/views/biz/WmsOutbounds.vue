<template>
  <BizPage doc-type="OUTBOUND" title="出库管理" subtitle="登记领用、报废、调拨等出库。不指定批次时按先进先出扣减；库存不足会直接提示补货或改选其他供应商。退货出库在 v1.4 退换货流程里自动生成。" entity-name="出库单" endpoint="/sc/wms/outbounds"
           keyword-hint="出库单 / 物料 / 关联单号" :columns="columns" :filters="filters" :toolbar="toolbar" :ops-width="0" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, qtyUnit } from '../../utils/bizFmt'
const T = { RETURN: '退货出库', OTHER: '其他出库' }
const filters = [{ prop: 'warehouseId', label: '仓库', optionsKind: 'warehouse' }, { prop: 'type', label: '类型', options: Object.entries(T).map(([value, label]) => ({ value, label })) }]
const columns = [
  { prop: 'no', label: '出库单号', width: 150, link: true }, { prop: 'type', label: '类型', width: 100, fmt: (v) => T[v] || v }, { prop: 'warehouseName', label: '仓库', width: 110 },
  { prop: 'spuName', label: '物料', minWidth: 140, fmt: matName }, { prop: 'qty', label: '数量', width: 100, fmt: qtyUnit },
  { prop: 'batchNo', label: '批次', width: 120 }, { prop: 'reason', label: '原因', minWidth: 140 }, { prop: 'refNo', label: '关联单号', width: 140 },
  { prop: 'createdBy', label: '操作人', width: 90 }, { prop: 'createdAt', label: '出库时间', width: 160, fmt: 'datetime' }
]
const toolbar = [{
  label: '其他出库', url: '/sc/wms/outbounds', okMsg: '出库完成，库存已扣减',
  form: { title: '其他出库', okText: '确认出库', fields: [
    { prop: 'warehouseId', label: '仓库', type: 'select', optionsKind: 'warehouse', required: true }, { prop: 'skuId', label: '物料', type: 'select', optionsKind: 'sku', required: true },
    { prop: 'qty', label: '数量', type: 'number', required: true }, { prop: 'batchNo', label: '指定批次', hint: '不填则先进先出' },
    { prop: 'reason', label: '出库原因', type: 'textarea', required: true, full: true }] }
}]
</script>
