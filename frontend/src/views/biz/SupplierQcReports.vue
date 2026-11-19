<template>
  <BizPage title="质检报告" subtitle="为订单上传质检报告：登记结论和说明后，在列表里上传质检报告文件（支持 PDF、Word、Excel 和 PNG/JPG/WebP 图片，单个不超过 10MB）。采购方可在验收时查看。" entity-name="质检报告" endpoint="/sc/supplier/qc-reports"
           keyword-hint="报告号 / 订单" :columns="columns" :toolbar="toolbar" :row-actions="actions" :ops-width="80" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const C = { PASS: ['合格', 'success'], FAIL: ['不合格', 'danger'] }
const columns = [
  { prop: 'no', label: '报告号', width: 150 }, { prop: 'orderNo', label: '订单', width: 150 }, { prop: 'shipmentNo', label: '发货单', width: 150 },
  { prop: 'conclusion', label: '结论', width: 90, map: C }, { prop: 'remark', label: '说明', minWidth: 160 }, { prop: 'createdAt', label: '上传时间', width: 160, fmt: 'datetime' }
]
const toolbar = [{
  label: '新增质检报告', url: '/sc/supplier/qc-reports', okMsg: '已登记，请在列表里上传质检报告文件',
  form: { title: '新增质检报告', okText: '保存', initial: () => ({ conclusion: 'PASS' }), fields: [
    { prop: 'orderId', label: '订单', type: 'select', optionsUrl: '/sc/supplier/my-orders', required: true, full: true },
    { prop: 'conclusion', label: '质检结论', type: 'select', options: [{ value: 'PASS', label: '合格' }, { value: 'FAIL', label: '不合格' }], required: true },
    { prop: 'remark', label: '说明', type: 'textarea', full: true }] }
}]
const actions = [{ label: '质检报告文件', photos: { type: 'QC', docs: true, editable: () => true } }]
</script>
