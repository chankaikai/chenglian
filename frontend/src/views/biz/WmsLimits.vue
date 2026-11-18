<template>
  <BizPage title="库存上下限" subtitle="为仓库内的物料设置安全库存上下限。库存变动后低于下限或高于上限，会通知仓储物流管理员。" entity-name="上下限" endpoint="/sc/wms/limit" crud
           keyword-hint="物料 / 仓库" :columns="columns" :fields="fields" :filters="[{ prop: 'warehouseId', label: '仓库', optionsKind: 'warehouse' }]" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const columns = [
  { prop: 'warehouseName', label: '仓库', width: 140 }, { prop: 'spuName', label: '物料', minWidth: 200, fmt: (v, r) => (r.skuCode || '') + ' ' + v + (r.spec ? ' ' + r.spec : '') }, { prop: 'minQty', label: '库存下限', width: 110 }, { prop: 'maxQty', label: '库存上限', width: 110 },
  { prop: 'updatedAt', label: '更新时间', width: 160, fmt: 'datetime' }
]
const fields = [
  { prop: 'warehouseId', label: '仓库', type: 'select', optionsKind: 'warehouse', required: true, lockOnEdit: true }, { prop: 'skuId', label: '物料', type: 'select', optionsKind: 'sku', required: true, lockOnEdit: true },
  { prop: 'minQty', label: '库存下限', type: 'number' }, { prop: 'maxQty', label: '库存上限', type: 'number' }
]
</script>
