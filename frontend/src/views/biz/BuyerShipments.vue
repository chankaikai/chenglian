<template>
  <BizPage title="物流追踪" subtitle="供应商发货并通过仓储审核后的货物，点开发货单号可以看在途节点和延迟原因；货物签收入库后到「收货验收」登记验收结果。" entity-name="发货单" endpoint="/sc/buyer/shipments" doc-type="SHIPMENT"
           keyword-hint="发货单 / 订单 / 供应商 / 物流单" :columns="columns" :filters="filters" :ops-width="0" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { SHIP_STATUS } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(SHIP_STATUS).filter(([k]) => !['PENDING_REVIEW', 'REVIEW_REJECTED', 'CANCELLED'].includes(k)).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '发货单号', width: 150, link: true }, { prop: 'orderNo', label: '订单号', width: 150 }, { prop: 'supplierName', label: '供应商', minWidth: 130 },
  { prop: 'spuName', label: '物料', minWidth: 130, fmt: (v, r) => v + (r.spec ? ' ' + r.spec : '') }, { prop: 'shipQty', label: '发货数量', width: 100, fmt: (v, r) => `${Number(v)}${r.unit}` },
  { prop: 'carrier', label: '承运商', width: 110 }, { prop: 'planArriveDate', label: '预计到达', width: 110, fmt: 'date' }, { prop: 'status', label: '状态', width: 120, map: SHIP_STATUS },
  { prop: 'delayReason', label: '延迟原因', minWidth: 130 }
]
</script>
