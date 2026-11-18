<template>
  <div>
    <el-radio-group v-model="view" size="small" style="margin-bottom: 10px">
      <el-radio-button value="sum">按物料汇总</el-radio-button><el-radio-button value="batch">按批次明细</el-radio-button>
    </el-radio-group>
    <BizPage :key="view" title="库存管理" subtitle="汇总视图显示上下限预警（低于下限 / 高于上限）；批次明细视图按批次和库位查看现存数量。上下限在「库存上下限」里设置。" entity-name="库存" endpoint="/sc/wms/stock"
             :fixed-params="{ view }" keyword-hint="物料 / SKU / 规格" :columns="view === 'sum' ? sumCols : batchCols" :filters="view === 'sum' ? sumFilters : baseFilters" :ops-width="0" />
  </div>
</template>
<script setup>
import { ref } from 'vue'
import BizPage from '../../components/BizPage.vue'
const view = ref('sum')
const ST = { LOW: ['低于下限', 'danger'], HIGH: ['高于上限', 'warning'], OK: ['正常', 'success'] }
const baseFilters = [{ prop: 'warehouseId', label: '仓库', optionsKind: 'warehouse' }]
const sumFilters = [...baseFilters, { prop: 'state', label: '预警', options: [{ value: 'LOW', label: '低于下限' }, { value: 'HIGH', label: '高于上限' }] }]
const nm = (v, r) => v + (r.spec ? ' ' + r.spec : '')
const sumCols = [
  { prop: 'warehouseName', label: '仓库', width: 120 }, { prop: 'skuCode', label: 'SKU', width: 130 }, { prop: 'spuName', label: '物料', minWidth: 150, fmt: nm },
  { prop: 'qty', label: '现存', width: 110, fmt: (v, r) => `${Number(v)}${r.unit}` }, { prop: 'minQty', label: '下限', width: 90 }, { prop: 'maxQty', label: '上限', width: 90 },
  { prop: 'state', label: '状态', width: 110, map: ST }
]
const batchCols = [
  { prop: 'warehouseName', label: '仓库', width: 120 }, { prop: 'skuCode', label: 'SKU', width: 130 }, { prop: 'spuName', label: '物料', minWidth: 150, fmt: nm },
  { prop: 'batchNo', label: '批次', width: 130 }, { prop: 'locationCode', label: '库位', width: 100 }, { prop: 'qty', label: '数量', width: 110, fmt: (v, r) => `${Number(v)}${r.unit}` },
  { prop: 'updatedAt', label: '更新时间', width: 160, fmt: 'datetime' }
]
</script>
