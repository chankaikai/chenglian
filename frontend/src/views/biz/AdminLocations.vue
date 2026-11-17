<template>
  <BizPage title="库位管理" subtitle="仓库内的库位，入库时可指定库位。" entity-name="库位" endpoint="/sc/admin/location" crud keyword-hint="库位 / 仓库" :columns="columns" :fields="fields" :filters="filters" :defaults="{ status: 'ENABLED' }" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { SPU_STATUS } from '../../utils/dict'
const filters = [{ prop: 'warehouseId', label: '仓库', optionsKind: 'warehouse' }]
const columns = [{ prop: 'warehouseName', label: '仓库', minWidth: 140 }, { prop: 'code', label: '库位编码', width: 130 }, { prop: 'name', label: '库位名称', minWidth: 140 }, { prop: 'status', label: '状态', width: 90, map: SPU_STATUS }]
const fields = [{ prop: 'warehouseId', label: '所属仓库', type: 'select', optionsKind: 'warehouse', required: true, lockOnEdit: true }, { prop: 'code', label: '库位编码', required: true, lockOnEdit: true },
  { prop: 'name', label: '库位名称' }, { prop: 'status', label: '状态', type: 'select', options: [{ value: 'ENABLED', label: '启用' }, { value: 'DISABLED', label: '停用' }] }]
</script>
