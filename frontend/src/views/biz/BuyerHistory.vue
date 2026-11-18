<template>
  <BizPage title="历史查询" subtitle="已验收、已结算、已取消或被拒的历史订单，可按供应商和下单日期范围查询；点订单号看全过程。" entity-name="订单" endpoint="/sc/buyer/history" doc-type="ORDER"
           keyword-hint="订单号 / 供应商" :columns="columns" :filters="filters" :ops-width="0" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { ORDER_STATUS } from '../../utils/dict'
const filters = [{ prop: 'supplierId', label: '供应商', optionsKind: 'supplier' }, { prop: 'status', label: '状态', options: ['ACCEPTED', 'CLOSED', 'CANCELLED', 'SUPPLIER_REJECTED'].map((value) => ({ value, label: ORDER_STATUS[value][0] })) },
  { prop: 'from', label: '下单起', type: 'date' }, { prop: 'to', label: '下单止', type: 'date' }]
const columns = [
  { prop: 'no', label: '订单号', width: 150, link: true }, { prop: 'supplierName', label: '供应商', minWidth: 130 }, { prop: 'itemsText', label: '物料', minWidth: 200 }, { prop: 'totalAmount', label: '金额', width: 110, fmt: 'money' },
  { prop: 'status', label: '状态', width: 110, map: ORDER_STATUS }, { prop: 'createdAt', label: '下单时间', width: 160, fmt: 'datetime' }
]
</script>
