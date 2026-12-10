<template>
  <BizPage title="资质审核" subtitle="登记供应商资质证书并审核；驳回必须写原因。" entity-name="资质" endpoint="/sc/admin/supplier-qual" crud keyword-hint="资质 / 供应商"
           :columns="columns" :fields="fields" :filters="filters" :row-actions="actions" :ops-width="230" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { QUAL_STATUS } from '../../utils/dict'
const filters = [{ prop: 'status', label: '审核状态', options: Object.entries(QUAL_STATUS).map(([value, v]) => ({ value, label: v[0] })) }, { prop: 'supplierId', label: '供应商', optionsKind: 'supplier' }]
const columns = [
  { prop: 'supplierName', label: '供应商', minWidth: 150 }, { prop: 'qualName', label: '资质名称', minWidth: 130 }, { prop: 'qualNo', label: '证书编号', width: 130 },
  { prop: 'validTo', label: '有效期至', width: 110, fmt: 'date' }, { prop: 'status', label: '审核状态', width: 100, map: QUAL_STATUS },
  { prop: 'reviewComment', label: '审核意见', minWidth: 140 }, { prop: 'reviewer', label: '审核人', width: 90 }
]
const fields = [
  { prop: 'supplierId', label: '供应商', type: 'select', optionsKind: 'supplier', required: true, lockOnEdit: true }, { prop: 'qualName', label: '资质名称', required: true },
  { prop: 'qualNo', label: '证书编号' }, { prop: 'validTo', label: '有效期至', type: 'date' }, { prop: 'remark', label: '备注', type: 'textarea' }
]
const actions = [
  { label: '通过审核', show: (r) => r.status === 'PENDING', confirm: '确认该资质审核通过？', url: (r) => `/sc/admin/supplier-qual/${r.id}/review`, body: () => ({ pass: true }) },
  { label: '驳回申请', danger: true, show: (r) => r.status === 'PENDING', url: (r) => `/sc/admin/supplier-qual/${r.id}/review`, body: (r, f) => ({ pass: false, comment: f.comment }),
    form: { title: '驳回资质', fields: [{ prop: 'comment', label: '驳回原因', type: 'textarea', required: true, full: true }], okText: '确认驳回' } }
]
</script>
