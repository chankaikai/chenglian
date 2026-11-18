<template>
  <BizPage title="退货出库" subtitle="供应商确认补发或退款后，由仓储办理退货出库（先进先出扣减库存，生成退货出库单）。" entity-name="退换货单" endpoint="/sc/wms/returns" doc-type="RETURN"
           keyword-hint="退换货单 / 验收单 / 订单 / 物料" :columns="columns" :row-actions="actions" :ops-width="90" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, num } from '../../utils/bizFmt'
import { RETURN_STATUS } from '../../utils/dict'
const columns = [
  { prop: 'no', label: '退换货单号', width: 150, link: true }, { prop: 'orderNo', label: '订单', width: 150 }, { prop: 'supplierName', label: '供应商', minWidth: 120 }, { prop: 'warehouseName', label: '仓库', width: 110 },
  { prop: 'spuName', label: '物料', minWidth: 130, fmt: matName }, { prop: 'qty', label: '数量', width: 80, fmt: num },
  { prop: 'status', label: '状态', width: 110, map: RETURN_STATUS }, { prop: 'outboundNo', label: '出库单', width: 140 }
]
const actions = [{ label: '退货出库', show: (r) => ['REISSUING', 'REFUNDING'].includes(r.status) && !r.outboundNo, confirm: (r) => `确认退货出库 ${r.no}？将扣减库存。`, url: (r) => `/sc/wms/returns/${r.id}/outbound` }]
</script>
