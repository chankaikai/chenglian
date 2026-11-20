<template>
  <BizPage doc-type="DEMAND" title="需求与报价" subtitle="这里是你供货范围内、正在报价的采购需求。报价后采购方会收到通知，选定前可以修改或在「我的报价」里撤回。" entity-name="需求" endpoint="/sc/supplier/demands" keyword-hint="需求号 / 物料"
           :columns="columns" :filters="filters" :row-actions="actions" :ops-width="110" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, qtyUnit } from '../../utils/bizFmt'
import { DEMAND_STATUS, QUOTE_STATUS } from '../../utils/dict'
const filters = [{ prop: 'unquoted', label: '报价情况', options: [{ value: '1', label: '我还没报价' }] }]
const columns = [
  { prop: 'no', label: '需求号', width: 150, link: true }, { prop: 'spuName', label: '物料', minWidth: 150, fmt: matName },
  { prop: 'qty', label: '数量', width: 100, fmt: qtyUnit }, { prop: 'expectDate', label: '期望交期', width: 110, fmt: 'date' },
  { prop: 'warehouseName', label: '收货仓库', width: 110 }, { prop: 'buyerName', label: '采购方', width: 100 }, { prop: 'remark', label: '需求备注', minWidth: 140 },
  { prop: 'myPrice', label: '我的报价', width: 100, fmt: (v) => (v ? Number(v) : '未报价') }, { prop: 'myStatus', label: '报价状态', width: 120, map: QUOTE_STATUS },
  { prop: 'status', label: '需求状态', width: 110, map: DEMAND_STATUS }
]
const actions = [{
  label: '报价', show: (r) => ['PENDING_RESPONSE', 'QUOTED'].includes(r.status) && r.myStatus !== 'SELECTED', url: (r) => `/sc/supplier/demands/${r.id}/quote`,
  form: { title: '报价反馈', okText: '提交报价', initial: (r) => ({ qty: r.qty }), fields: [
    { prop: 'price', label: '报价单价（元）', type: 'number', precision: 4, required: true }, { prop: 'qty', label: '可供数量', type: 'number', required: true },
    { prop: 'earliestDate', label: '最早交期', type: 'date', future: true, required: true }, { prop: 'remark', label: '备注', type: 'textarea' }] }
}]
</script>
