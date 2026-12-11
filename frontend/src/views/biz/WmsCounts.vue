<template>
  <BizPage doc-type="COUNT" title="库存盘点" subtitle="新建盘点单会按仓库当前库存生成账面快照；进入明细录入实盘数量，全部录完后「完成盘点」，盈亏自动调整库存并登记差异异常。" entity-name="盘点单" endpoint="/sc/wms/counts"
           keyword-hint="盘点单 / 仓库" :columns="columns" :filters="filters" :toolbar="toolbar" :row-actions="actions" :ops-width="230" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { COUNT_STATUS } from '../../utils/dict'
import { useRouter } from 'vue-router'
const router = useRouter()
const filters = [{ prop: 'warehouseId', label: '仓库', optionsKind: 'warehouse' }, { prop: 'status', label: '状态', options: Object.entries(COUNT_STATUS).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '盘点单号', width: 150, link: true }, { prop: 'warehouseName', label: '仓库', width: 130 }, { prop: 'status', label: '状态', width: 100, map: COUNT_STATUS },
  { prop: 'itemTotal', label: '明细数', width: 90 }, { prop: 'itemDone', label: '已录入', width: 90 }, { prop: 'itemDiff', label: '有差异', width: 90 },
  { prop: 'remark', label: '备注', minWidth: 140 }, { prop: 'createdAt', label: '创建时间', width: 160, fmt: 'datetime' }, { prop: 'finishedAt', label: '完成时间', width: 160, fmt: 'datetime' }
]
const toolbar = [{
  label: '新建盘点', url: '/sc/wms/counts', okMsg: '盘点单已创建，请进入明细录入实盘数量',
  form: { title: '新建盘点', okText: '创建', fields: [{ prop: 'warehouseId', label: '仓库', type: 'select', optionsKind: 'warehouse', required: true }, { prop: 'remark', label: '备注', type: 'textarea', full: true }] }
}]
const actions = [
  { label: '明细', to: (r) => ({ path: '/wms/count-items', query: { countId: r.id } }) },
  { label: '放弃盘点', danger: true, show: (r) => r.status === 'COUNTING', confirm: (r) => `确认放弃 ${r.no}？已录入的实盘数量作废，库存不会调整。`, url: (r) => `/sc/wms/counts/${r.id}/cancel` },
  { label: '完成盘点', show: (r) => r.status === 'COUNTING', confirm: (r) => `确认完成 ${r.no}？盈亏将立即调整库存，之后不能修改。`, url: (r) => `/sc/wms/counts/${r.id}/finish` }
]
</script>
