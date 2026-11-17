<template>
  <BizPage title="公告管理" subtitle="发布后会通过站内信通知目标角色；下线的公告不再显示。" entity-name="公告" endpoint="/sc/admin/notice" crud keyword-hint="标题 / 内容" :columns="columns" :fields="fields" :defaults="{ status: 'PUBLISHED', pinned: 0 }" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const ROLE = { ADMIN: '系统管理员', BUYER: '采购方', SUPPLIER: '供应商', WH_ADMIN: '仓储物流管理员' }
const columns = [{ prop: 'title', label: '标题', minWidth: 200 }, { prop: 'targetRole', label: '发布对象', width: 130, fmt: (v) => ROLE[v] || '全员' }, { prop: 'pinned', label: '置顶', width: 70, fmt: (v) => (v ? '是' : '否') },
  { prop: 'status', label: '状态', width: 90, fmt: (v) => (v === 'PUBLISHED' ? '已发布' : '已下线') }, { prop: 'createdBy', label: '发布人', width: 90 }, { prop: 'createdAt', label: '发布时间', width: 160, fmt: 'datetime' }]
const fields = [{ prop: 'title', label: '标题', required: true, full: true }, { prop: 'content', label: '内容', type: 'textarea', full: true },
  { prop: 'targetRole', label: '发布对象', type: 'select', options: Object.entries(ROLE).map(([value, label]) => ({ value, label })), hint: '不选表示全员' },
  { prop: 'pinned', label: '置顶', type: 'switch' }, { prop: 'status', label: '状态', type: 'select', options: [{ value: 'PUBLISHED', label: '已发布' }, { value: 'OFFLINE', label: '已下线' }] }]
</script>
