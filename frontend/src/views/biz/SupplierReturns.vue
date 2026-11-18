<template>
  <BizPage title="退换货处理" subtitle="采购方对不合格货物提出的退换货。选择补发（订单数量重新开放发货）或退款（订单数量与金额相应减少）；仓储办理退货出库后，在这里办结。" entity-name="退换货单" endpoint="/sc/supplier/returns" doc-type="RETURN"
           keyword-hint="退换货单 / 验收单 / 订单 / 物料" :columns="columns" :filters="filters" :row-actions="actions" :ops-width="120" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, num } from '../../utils/bizFmt'
import { RETURN_STATUS, RETURN_TYPE } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(RETURN_STATUS).filter(([k]) => !['PENDING_APPROVAL', 'APPROVAL_REJECTED'].includes(k)).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '退换货单号', width: 150, link: true }, { prop: 'orderNo', label: '订单', width: 150 }, { prop: 'spuName', label: '物料', minWidth: 130, fmt: matName },
  { prop: 'returnType', label: '类型', width: 80, fmt: (v) => RETURN_TYPE[v] || v }, { prop: 'qty', label: '数量', width: 80, fmt: num }, { prop: 'reason', label: '原因', minWidth: 140 },
  { prop: 'status', label: '状态', width: 120, map: RETURN_STATUS }, { prop: 'outboundNo', label: '退货出库单', width: 140 }
]
const actions = [
  { label: '处理', show: (r) => r.status === 'APPLIED', url: (r) => `/sc/supplier/returns/${r.id}/handle`,
    form: { title: '选择处理方式', okText: '确认', initial: () => ({ way: 'REISSUE' }), fields: [
      { prop: 'way', label: '处理方式', type: 'select', options: [{ value: 'REISSUE', label: '补发' }, { value: 'REFUND', label: '退款' }], required: true }, { prop: 'note', label: '说明', type: 'textarea', full: true }] } },
  { label: '办结', show: (r) => ['REISSUING', 'REFUNDING'].includes(r.status) && !!r.outboundNo, url: (r) => `/sc/supplier/returns/${r.id}/done`,
    form: { title: '办结', okText: '办结', fields: [{ prop: 'note', label: '补发单号 / 退款说明', type: 'textarea', full: true }] } }
]
</script>
