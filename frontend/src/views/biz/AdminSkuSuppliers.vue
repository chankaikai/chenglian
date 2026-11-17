<template>
  <BizPage title="供货关系" subtitle="哪些供应商能供哪些 SKU：供应商商品编码、最小起订量、供货周期、协议价。" entity-name="供货关系" endpoint="/sc/admin/sku-supplier" crud keyword-hint="SKU / 商品 / 供应商"
           :columns="columns" :fields="fields" :filters="filters" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const filters = [{ prop: 'supplierId', label: '供应商', optionsKind: 'supplier' }, { prop: 'skuId', label: 'SKU', optionsKind: 'sku' }]
const columns = [{ prop: 'supplierName', label: '供应商', minWidth: 150 }, { prop: 'skuCode', label: 'SKU', width: 130 }, { prop: 'spuName', label: '商品', minWidth: 140 },
  { prop: 'skuSpec', label: '规格', width: 110 }, { prop: 'supplierSkuCode', label: '供应商编码', width: 120 }, { prop: 'moq', label: '最小起订量', width: 100 },
  { prop: 'leadDays', label: '供货周期(天)', width: 110 }, { prop: 'price', label: '协议价', width: 100, fmt: 'money' }]
const fields = [{ prop: 'skuId', label: 'SKU', type: 'select', optionsKind: 'sku', required: true, lockOnEdit: true }, { prop: 'supplierId', label: '供应商', type: 'select', optionsKind: 'supplier', required: true, lockOnEdit: true },
  { prop: 'supplierSkuCode', label: '供应商商品编码' }, { prop: 'moq', label: '最小起订量', type: 'number' }, { prop: 'leadDays', label: '供货周期（天）', type: 'number', precision: 0 }, { prop: 'price', label: '协议价', type: 'number', precision: 4 }]
</script>
