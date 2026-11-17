<template>
  <BizPage title="商品 SKU" subtitle="SKU 是可下单的最小单位：规格、计量与包装换算（如 1 箱 = 24 件）、参考价。" entity-name="SKU" endpoint="/sc/admin/sku" crud
           keyword-hint="SKU / 商品 / 规格" :columns="columns" :fields="fields" :filters="filters" :defaults="{ status: 'ENABLED', unit: '件' }" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { SPU_STATUS } from '../../utils/dict'
const st = Object.entries(SPU_STATUS).map(([value, v]) => ({ value, label: v[0] }))
const filters = [{ prop: 'spuId', label: '所属商品', optionsKind: 'spu' }, { prop: 'status', label: '业务状态', options: st }]
const columns = [{ prop: 'code', label: 'SKU 编码', width: 130 }, { prop: 'spuName', label: '商品', minWidth: 150 }, { prop: 'spec', label: '规格', minWidth: 120 },
  { prop: 'unit', label: '计量单位', width: 90 }, { prop: 'packUnit', label: '包装', width: 140, fmt: (v, r) => (v ? `1${v} = ${r.packRatio}${r.unit}` : '-') },
  { prop: 'refPrice', label: '参考价', width: 100, fmt: 'money' }, { prop: 'status', label: '业务状态', width: 100, map: SPU_STATUS }]
const fields = [{ prop: 'code', label: 'SKU 编码', required: true, lockOnEdit: true }, { prop: 'spuId', label: '所属商品', type: 'select', optionsKind: 'spu', required: true, lockOnEdit: true },
  { prop: 'spec', label: '规格' }, { prop: 'unit', label: '计量单位', required: true }, { prop: 'packUnit', label: '包装单位', placeholder: '如 箱' },
  { prop: 'packRatio', label: '包装换算', type: 'number', precision: 0, hint: '1 个包装单位等于多少计量单位' }, { prop: 'refPrice', label: '参考价', type: 'number', precision: 4 },
  { prop: 'status', label: '业务状态', type: 'select', options: st }]
</script>
