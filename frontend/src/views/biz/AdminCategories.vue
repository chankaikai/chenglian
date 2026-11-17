<template>
  <BizPage title="物料分类" subtitle="商品分类及属性模板，属性模板用逗号分隔，新建商品时按模板填写属性。" entity-name="分类" endpoint="/sc/admin/category" crud keyword-hint="编码 / 名称"
           :columns="columns" :fields="fields" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const columns = [{ prop: 'code', label: '编码', width: 120 }, { prop: 'name', label: '分类名称', minWidth: 140 }, { prop: 'parentName', label: '上级分类', width: 130 },
  { prop: 'attrTemplate', label: '属性模板', minWidth: 180 }, { prop: 'sortNo', label: '排序', width: 70 }]
const fields = [{ prop: 'code', label: '分类编码', required: true, lockOnEdit: true }, { prop: 'name', label: '分类名称', required: true },
  { prop: 'parentId', label: '上级分类', type: 'select', optionsKind: 'category' }, { prop: 'sortNo', label: '排序', type: 'number', precision: 0 },
  { prop: 'attrTemplate', label: '属性模板', placeholder: '如：电压,功率,颜色', full: true }]
</script>
