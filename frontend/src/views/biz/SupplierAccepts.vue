<template>
  <BizPage title="验收结果" subtitle="采购方对你发货的验收结果。不合格的数量会进入退换货流程。" entity-name="验收单" endpoint="/sc/supplier/accepts" doc-type="ACCEPT"
           keyword-hint="验收单 / 发货单 / 订单 / 物料" :columns="columns" :ops-width="0" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { ACCEPT_RESULT } from '../../utils/dict'
const columns = [
  { prop: 'no', label: '验收单号', width: 150, link: true }, { prop: 'shipmentNo', label: '发货单', width: 150 }, { prop: 'orderNo', label: '订单', width: 150 },
  { prop: 'spuName', label: '物料', minWidth: 130, fmt: (v, r) => v + (r.spec ? ' ' + r.spec : '') }, { prop: 'recvQty', label: '实收', width: 80, fmt: (v) => Number(v) },
  { prop: 'acceptQty', label: '合格', width: 80, fmt: (v) => Number(v) }, { prop: 'rejectQty', label: '不合格', width: 80, fmt: (v) => Number(v) }, { prop: 'result', label: '结论', width: 100, map: ACCEPT_RESULT },
  { prop: 'remark', label: '验收说明', minWidth: 140 }, { prop: 'createdAt', label: '验收时间', width: 160, fmt: 'datetime' }
]
</script>
