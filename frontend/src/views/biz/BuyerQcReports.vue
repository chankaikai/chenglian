<template>
  <BizPage title="质检报告" subtitle="供应商为你的订单上传的质检报告，验收前可以先查看。" entity-name="质检报告" endpoint="/sc/buyer/qc-reports"
           keyword-hint="报告号 / 订单 / 供应商" :columns="columns" :row-actions="actions" :ops-width="80" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const C = { PASS: ['合格', 'success'], FAIL: ['不合格', 'danger'] }
const columns = [
  { prop: 'no', label: '报告号', width: 150 }, { prop: 'orderNo', label: '订单', width: 150 }, { prop: 'supplierName', label: '供应商', minWidth: 120 }, { prop: 'shipmentNo', label: '发货单', width: 150 },
  { prop: 'conclusion', label: '结论', width: 90, map: C }, { prop: 'remark', label: '说明', minWidth: 160 }, { prop: 'createdAt', label: '上传时间', width: 160, fmt: 'datetime' }
]
const actions = [{ label: '质检报告文件', photos: { type: 'QC', docs: true, editable: () => false } }]
</script>
