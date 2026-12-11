<template>
  <BizPage :key="route.fullPath" title="报价查看" :subtitle="subtitle" entity-name="报价" endpoint="/sc/buyer/quotes" keyword-hint="需求号 / 物料 / 供应商" :columns="columns" :filters="filters"
           :fixed-params="fixed" :row-actions="actions" :ops-width="110" />
</template>
<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import BizPage from '../../components/BizPage.vue'
import { matName, qtyUnit } from '../../utils/bizFmt'
import { DEMAND_STATUS, QUOTE_STATUS } from '../../utils/dict'
const route = useRoute()
const fixed = computed(() => (route.query.demandId ? { demandId: route.query.demandId } : {}))
const subtitle = computed(() => (route.query.demandId ? '正在查看一条需求的全部报价，按单价从低到高排列。比较价格、交期和历史合作后选定一份。' : '所有需求收到的报价；比较价格、交期和历史合作（历史成交订单数）后选定一份，再到「订单管理」生成订单。'))
const filters = [{ prop: 'status', label: '报价状态', options: Object.entries(QUOTE_STATUS).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'demandNo', label: '需求号', width: 150 }, { prop: 'spuName', label: '物料', minWidth: 140, fmt: matName },
  { prop: 'supplierName', label: '供应商', minWidth: 150 }, { prop: 'price', label: '单价', width: 100, fmt: 'money' }, { prop: 'qty', label: '可供数量', width: 100, fmt: qtyUnit },
  { prop: 'earliestDate', label: '最早交期', width: 110, fmt: 'date' }, { prop: 'totalAmount', label: '预计金额', width: 110, fmt: 'money' },
  { prop: 'coopOrders', label: '历史成交(单)', width: 110 }, { prop: 'histAcceptRate', label: '历史验收合格率', width: 120, fmt: (v) => (v == null ? '暂无' : v + '%') }, { prop: 'histOntimeRate', label: '历史交期达成率', width: 120, fmt: (v) => (v == null ? '暂无' : v + '%') }, { prop: 'status', label: '报价状态', width: 120, map: QUOTE_STATUS },
  { prop: 'demandStatus', label: '需求状态', width: 110, map: DEMAND_STATUS }, { prop: 'remark', label: '供应商备注', minWidth: 140 }
]
const actions = [{ label: '选定', show: (r) => ['QUOTED', 'CONFIRMED'].includes(r.demandStatus) && r.status === 'SUBMITTED', confirm: (r) => `选定「${r.supplierName}」的报价（单价 ${r.price}）？选定后可到订单管理生成订单，也可以改选其他报价。` + (Number(r.qty) < Number(r.demandQty) ? `\n注意：该供应商最多只能供应 ${Number(r.qty)}，少于需求数量 ${Number(r.demandQty)}。下单只能按 ${Number(r.qty)} 下，剩余部分需要另外发布需求。` : ''), url: (r) => `/sc/buyer/quotes/${r.id}/select` }]
</script>
