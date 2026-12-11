<template>
  <BizPage doc-type="INBOUND" title="入库管理" subtitle="采购入库在「发货与物流」收货确认时自动生成；这里可以查询入库记录，也可以登记其他入库（如盘盈补录、退回入库）。" entity-name="入库单" endpoint="/sc/wms/inbounds"
           keyword-hint="入库单 / 物料 / 批次" :columns="columns" :filters="filters" :toolbar="toolbar" :ops-width="0" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, qtyUnit } from '../../utils/bizFmt'
import { INOUT_TYPE } from '../../utils/dict'
const filters = [{ prop: 'warehouseId', label: '仓库', optionsKind: 'warehouse' }, { prop: 'type', label: '类型', options: [{ value: 'PURCHASE', label: INOUT_TYPE.PURCHASE }, { value: 'OTHER', label: INOUT_TYPE.OTHER }] }]
const columns = [
  { prop: 'no', label: '入库单号', width: 150, link: true }, { prop: 'type', label: '类型', width: 90, fmt: (v) => INOUT_TYPE[v] || v }, { prop: 'warehouseName', label: '仓库', width: 110 },
  { prop: 'spuName', label: '物料', minWidth: 140, fmt: matName }, { prop: 'qty', label: '数量', width: 100, fmt: qtyUnit },
  { prop: 'batchNo', label: '批次', width: 120 }, { prop: 'locationCode', label: '库位', width: 90 }, { prop: 'supplierName', label: '供应商', minWidth: 120 },
  { prop: 'createdBy', label: '操作人', width: 90 }, { prop: 'createdAt', label: '入库时间', width: 160, fmt: 'datetime' }
]
const toolbar = [{
  label: '其他入库', url: '/sc/wms/inbounds', okMsg: '入库完成，库存已增加',
  form: { title: '其他入库', okText: '确认入库', fields: [
    { prop: 'warehouseId', label: '仓库', type: 'select', optionsKind: 'warehouse', required: true }, { prop: 'skuId', label: '物料', type: 'select', optionsKind: 'sku', required: true },
    { prop: 'qty', label: '数量', type: 'number', required: true }, { prop: 'batchNo', maxlength: 40, label: '批次号' }, { prop: 'locationId', label: '库位', type: 'select', optionsKind: 'location' },
    { prop: 'remark', label: '备注', type: 'textarea', full: true }] }
}]
</script>
