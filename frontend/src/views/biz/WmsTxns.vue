<template>
  <BizPage title="库存流水" subtitle="每一次入库、出库、盘点调整都会留下一条流水，含变动数量和变动后结存，用于追溯库存来源。" entity-name="流水" endpoint="/sc/wms/stock-txns"
           keyword-hint="物料 / SKU / 单号 / 批次" :columns="columns" :filters="filters" :ops-width="0" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName } from '../../utils/bizFmt'
import { TXN_TYPE } from '../../utils/dict'
const filters = [{ prop: 'warehouseId', label: '仓库', optionsKind: 'warehouse' }, { prop: 'txnType', label: '类型', options: Object.entries(TXN_TYPE).map(([value, label]) => ({ value, label })) }]
const columns = [
  { prop: 'createdAt', label: '时间', width: 160, fmt: 'datetime' }, { prop: 'warehouseName', label: '仓库', width: 110 }, { prop: 'skuCode', label: 'SKU', width: 120 },
  { prop: 'spuName', label: '物料', minWidth: 130, fmt: matName }, { prop: 'batchNo', label: '批次', width: 110 },
  { prop: 'txnType', label: '类型', width: 90, fmt: (v) => TXN_TYPE[v] || v }, { prop: 'qty', label: '变动', width: 90 }, { prop: 'balance', label: '结存', width: 90 },
  { prop: 'refNo', label: '单号', width: 140 }, { prop: 'remark', label: '备注', minWidth: 130 }, { prop: 'createdBy', label: '操作人', width: 90 }
]
</script>
