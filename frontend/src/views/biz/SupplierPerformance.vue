<template>
  <BizPage title="绩效查看" subtitle="交期达成率 = 按期到达的已签收发货单 ÷ 已签收发货单；验收合格率 = 合格数量 ÷ 实收数量；响应及时率 = 需求发布后 24 小时内报价 ÷ 全部报价。暂无数据显示「暂无」。" entity-name="绩效" endpoint="/sc/supplier/performance"
           :columns="columns" :ops-width="0" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const pct = (v) => (v == null ? '暂无' : v + '%')
const columns = [
  { prop: 'code', label: '编码', width: 120 }, { prop: 'name', label: '供应商', minWidth: 160 }, { prop: 'shipTotal', label: '已签收发货单', width: 120 }, { prop: 'deliveryRate', label: '交期达成率', width: 120, fmt: pct },
  { prop: 'recvTotal', label: '累计实收', width: 100 }, { prop: 'acceptRate', label: '验收合格率', width: 120, fmt: pct }, { prop: 'quoteTotal', label: '报价次数', width: 100 }, { prop: 'responseRate', label: '响应及时率', width: 120, fmt: pct }
]
</script>
