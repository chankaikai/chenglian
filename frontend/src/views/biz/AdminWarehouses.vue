<template>
  <BizPage title="仓库管理" subtitle="仓库档案与负责人；库位在「库位管理」里维护。" entity-name="仓库" endpoint="/sc/admin/warehouse" crud keyword-hint="编码 / 名称 / 地址"
           :columns="columns" :fields="fields" :defaults="{ status: 'ENABLED' }" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { SPU_STATUS } from '../../utils/dict'
const columns = [{ prop: 'code', label: '编码', width: 110 }, { prop: 'name', label: '仓库名称', minWidth: 140 }, { prop: 'address', label: '地址', minWidth: 180 },
  { prop: 'managerName', label: '负责人', width: 100 }, { prop: 'locationCount', label: '库位数', width: 80 }, { prop: 'status', label: '状态', width: 90, map: SPU_STATUS }]
const fields = [{ prop: 'code', label: '仓库编码', required: true, lockOnEdit: true }, { prop: 'name', label: '仓库名称', required: true }, { prop: 'address', label: '地址', full: true },
  { prop: 'managerId', label: '负责人', type: 'select', optionsKind: 'whUser' }, { prop: 'status', label: '状态', type: 'select', options: [{ value: 'ENABLED', label: '启用' }, { value: 'DISABLED', label: '停用' }] },
  { prop: 'remark', label: '备注', type: 'textarea' }]
</script>
