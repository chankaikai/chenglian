<template>
  <BizPage title="公告" subtitle="系统管理员发布的公告。" entity-name="公告" endpoint="/sc/common/notices" :columns="columns" :row-actions="actions" :ops-width="80" empty-hint="暂时没有公告" />
</template>
<script setup>
import BizPage from '../../components/BizPage.vue'
const columns = [{ prop: 'title', label: '标题', minWidth: 240 }, { prop: 'pinned', label: '置顶', width: 70, fmt: (v) => (v ? '置顶' : '') }, { prop: 'createdBy', label: '发布人', width: 100 }, { prop: 'createdAt', label: '发布时间', width: 160, fmt: 'datetime' }]
const actions = [{ label: '查看', view: (r) => ({ title: r.title, content: r.content }) }]
</script>
