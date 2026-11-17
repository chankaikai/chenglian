<template>
  <BizPage title="商品管理（SPU）" subtitle="SPU 是商品的统一档案；具体规格、包装和价格在「商品 SKU」里维护。属性按所属分类的模板填写，如 电压=220V；功率=1kW。"
           entity-name="商品" endpoint="/sc/admin/spu" crud keyword-hint="编码 / 名称 / 品牌" :columns="columns" :fields="fields" :filters="filters" :defaults="{ status: 'ENABLED', baseUnit: '件' }" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
import { SPU_STATUS } from '../../utils/dict'
const st = Object.entries(SPU_STATUS).map(([value, v]) => ({ value, label: v[0] }))
const filters = [{ prop: 'categoryId', label: '分类', optionsKind: 'category' }, { prop: 'status', label: '业务状态', options: st }]
const columns = [{ prop: 'code', label: 'SPU 编码', width: 120 }, { prop: 'name', label: '商品名称', minWidth: 160 }, { prop: 'categoryName', label: '分类', width: 110 },
  { prop: 'brand', label: '品牌', width: 100 }, { prop: 'baseUnit', label: '基础单位', width: 90 }, { prop: 'skuCount', label: 'SKU 数', width: 80 },
  { prop: 'attrs', label: '属性', minWidth: 150 }, { prop: 'status', label: '业务状态', width: 100, map: SPU_STATUS }]
const fields = [{ prop: 'code', label: 'SPU 编码', required: true, lockOnEdit: true }, { prop: 'name', label: '商品名称', required: true },
  { prop: 'categoryId', label: '分类', type: 'select', optionsKind: 'category' }, { prop: 'brand', label: '品牌' }, { prop: 'baseUnit', label: '基础计量单位', required: true },
  { prop: 'status', label: '业务状态', type: 'select', options: st }, { prop: 'attrs', label: '属性', type: 'textarea', hint: '格式：属性名=值；属性名=值', full: true },
  { prop: 'description', label: '描述', type: 'textarea' }]
</script>
