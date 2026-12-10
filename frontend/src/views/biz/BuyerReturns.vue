<template>
  <BizPage title="退换货" subtitle="对验收不合格的数量申请退货或换货。是否需要审批由「流程配置」里的退换货规则决定；供应商选择补发或退款，仓储办理退货出库后办结。" entity-name="退换货单" endpoint="/sc/buyer/returns" doc-type="RETURN"
           keyword-hint="退换货单 / 验收单 / 订单 / 物料" :columns="columns" :filters="filters" :toolbar="toolbar" :row-actions="actions" :ops-width="80" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, num } from '../../utils/bizFmt'
import { RETURN_STATUS, RETURN_TYPE } from '../../utils/dict'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(RETURN_STATUS).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '退换货单号', width: 150, link: true }, { prop: 'acceptNo', label: '验收单', width: 150 }, { prop: 'supplierName', label: '供应商', minWidth: 120 },
  { prop: 'spuName', label: '物料', minWidth: 130, fmt: matName }, { prop: 'returnType', label: '类型', width: 80, fmt: (v) => RETURN_TYPE[v] || v },
  { prop: 'qty', label: '数量', width: 80, fmt: num }, { prop: 'reason', label: '原因', minWidth: 140 }, { prop: 'status', label: '状态', width: 120, map: RETURN_STATUS },
  { prop: 'handleNote', label: '处理说明', minWidth: 130 }
]
const toolbar = [{
  label: '申请退换货', url: '/sc/buyer/returns', okMsg: '退换货申请已提交',
  form: { title: '申请退换货', okText: '提交', initial: () => ({ returnType: 'RETURN' }), fields: [
    { prop: 'acceptId', label: '验收单', type: 'select', optionsUrl: '/sc/buyer/returnable-accepts', required: true, full: true },
    { prop: 'returnType', label: '类型', type: 'select', options: [{ value: 'RETURN', label: '退货（退款）' }, { value: 'EXCHANGE', label: '换货' }], required: true },
    { prop: 'qty', label: '数量', type: 'number', hint: '不填则按该验收单全部可退换数量' }, { prop: 'reason', label: '原因', type: 'textarea', required: true, full: true }] }
}]
const actions = [{ label: '取消退换货', danger: true, show: (r) => ['PENDING_APPROVAL', 'APPLIED', 'APPROVAL_REJECTED'].includes(r.status), confirm: (r) => `确定取消 ${r.no} 吗？`, url: (r) => `/sc/buyer/returns/${r.id}/cancel` }]
</script>
