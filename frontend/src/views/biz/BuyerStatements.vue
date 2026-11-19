<template>
  <BizPage title="对账结算" subtitle="验收合格后系统自动生成对账单。核对数量、金额，填写发票号（发票金额须与对账金额一致）后提交供应商确认；供应商确认后生成应付账单，在这里办理结算。" entity-name="对账单" endpoint="/sc/buyer/statements" doc-type="STATEMENT"
           keyword-hint="对账单 / 订单 / 供应商 / 发票号" :columns="columns" :filters="filters" :row-actions="actions" :ops-width="110" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, num } from '../../utils/bizFmt'
import { STMT_STATUS } from '../../utils/dict'
import { PAY_ORG_NAME } from '../../utils/payOrgs'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(STMT_STATUS).map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '对账单号', width: 150, link: true }, { prop: 'orderNo', label: '订单', width: 150 }, { prop: 'supplierName', label: '供应商', minWidth: 120 },
  { prop: 'spuName', label: '物料', minWidth: 120, fmt: matName }, { prop: 'qty', label: '数量', width: 80, fmt: num }, { prop: 'amount', label: '金额', width: 110, fmt: 'money' },
  { prop: 'invoiceNo', label: '发票号', width: 130 }, { prop: 'status', label: '状态', width: 130, map: STMT_STATUS }, { prop: 'disputeReason', label: '异议原因', minWidth: 130 },
  { prop: 'payeeBank', label: '收款账户', width: 160, fmt: (v, r) => (v ? `${v} 尾号${r.payeeTail || '-'}` : '未维护') },
  { prop: 'payStatus', label: '应付', width: 80, fmt: (v) => (v === 'PAID' ? '已付' : v === 'UNPAID' ? '未付' : '-') }, { prop: 'payBank', label: '支付机构', width: 110, fmt: (v) => PAY_ORG_NAME[v] || '-' }, { prop: 'payRef', label: '付款流水号', width: 140 }
]
const actions = [
  { label: '核对', show: (r) => ['PENDING_BUYER', 'DISPUTED'].includes(r.status), url: (r) => `/sc/buyer/statements/${r.id}/verify`,
    form: { title: '核对对账单', tip: '请对照验收数量、订单单价核对对账金额，并录入发票信息。', okText: '提交供应商确认', initial: (r) => ({ invoiceAmount: Number(r.amount) }), fields: [
      { prop: 'invoiceNo', label: '发票号', required: true }, { prop: 'invoiceAmount', label: '发票金额', type: 'number', required: true }] } },
  { label: '付款结算', show: (r) => r.status === 'SUPPLIER_CONFIRMED', url: (r) => `/sc/buyer/statements/${r.id}/settle`,
    form: { title: '付款结算', tip: '选择本次付款使用的支付机构，可填写付款流水号方便对账。系统只记录付款信息，不会真正划转资金。', okText: '确认已付款', initial: () => ({ payBank: '' }), fields: [
      { prop: 'payBank', label: '支付机构', type: 'payorg', required: true }, { prop: 'payRef', label: '付款流水号', hint: '选填' }] } }
]
</script>
