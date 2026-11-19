<template>
  <BizPage title="对账确认" subtitle="采购方核对并录入发票后，这里确认对账单（确认后生成应付账单）；金额有出入可以提出异议并写明原因，采购方会重新核对。" entity-name="对账单" endpoint="/sc/supplier/statements" doc-type="STATEMENT"
           keyword-hint="对账单 / 订单 / 发票号" :columns="columns" :filters="filters" :row-actions="actions" :ops-width="120" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { matName, num } from '../../utils/bizFmt'
import { STMT_STATUS } from '../../utils/dict'
import { PAY_ORG_NAME } from '../../utils/payOrgs'
const filters = [{ prop: 'status', label: '状态', options: Object.entries(STMT_STATUS).filter(([k]) => k !== 'PENDING_BUYER').map(([value, v]) => ({ value, label: v[0] })) }]
const columns = [
  { prop: 'no', label: '对账单号', width: 150, link: true }, { prop: 'orderNo', label: '订单', width: 150 }, { prop: 'spuName', label: '物料', minWidth: 120, fmt: matName },
  { prop: 'qty', label: '数量', width: 80, fmt: num }, { prop: 'amount', label: '金额', width: 110, fmt: 'money' }, { prop: 'invoiceNo', label: '发票号', width: 130 },
  { prop: 'status', label: '状态', width: 130, map: STMT_STATUS }, { prop: 'payStatus', label: '应付', width: 80, fmt: (v) => (v === 'PAID' ? '已付' : v === 'UNPAID' ? '未付' : '-') }, { prop: 'payBank', label: '付款方式', width: 110, fmt: (v) => PAY_ORG_NAME[v] || '-' }, { prop: 'payRef', label: '付款流水号', width: 140 }
]
const actions = [
  { label: '确认', show: (r) => r.status === 'PENDING_SUPPLIER', confirm: (r) => `确认对账单 ${r.no}（${r.amount} 元）无误？`, url: (r) => `/sc/supplier/statements/${r.id}/confirm` },
  { label: '异议', danger: true, show: (r) => r.status === 'PENDING_SUPPLIER', url: (r) => `/sc/supplier/statements/${r.id}/dispute`,
    form: { title: '提出异议', okText: '提交', fields: [{ prop: 'reason', label: '异议原因', type: 'textarea', required: true, full: true }] } }
]
</script>
