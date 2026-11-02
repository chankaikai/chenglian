<script setup lang="ts">
import { onMounted,ref } from 'vue'
import { api,http } from '../api/client'
import { Download,Refresh } from '@element-plus/icons-vue'
const rows=ref<any[]>([]),loading=ref(false),filters=ref<any>({username:'',module:'',action:'',keyword:'',range:[]})
async function load(){loading.value=true;try{rows.value=await api<any[]>('get','/audit-logs',undefined,{username:filters.value.username||undefined,module:filters.value.module||undefined,action:filters.value.action||undefined,keyword:filters.value.keyword||undefined,from:filters.value.range?.[0],to:filters.value.range?.[1]})}finally{loading.value=false}}
function clear(){filters.value={username:'',module:'',action:'',keyword:'',range:[]};load()}
async function exportLogs(){const response=await http.get('/audit-logs/export',{responseType:'blob',params:{username:filters.value.username||undefined,module:filters.value.module||undefined,action:filters.value.action||undefined,keyword:filters.value.keyword||undefined,from:filters.value.range?.[0],to:filters.value.range?.[1]}});const url=URL.createObjectURL(response.data);const link=document.createElement('a');link.href=url;link.download='操作日志.xlsx';link.click();URL.revokeObjectURL(url)}
onMounted(load)
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>操作日志</h2><p>管理员只读审计视图，记录审批、库存、用户、权限和业务操作</p></div><div class="log-actions"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button><el-button type="primary" @click="exportLogs"><el-icon><Download/></el-icon>导出 Excel</el-button></div></div>
    <section class="data-card">
      <div class="log-filters"><el-input v-model="filters.username" clearable placeholder="按操作人账号或姓名筛选"/><el-select v-model="filters.module" clearable placeholder="全部模块"><el-option v-for="x in [{label:'订单',value:'ORDER'},{label:'用户',value:'USER'},{label:'角色',value:'ROLE'},{label:'商品',value:'product'},{label:'合作伙伴',value:'partner'},{label:'仓库',value:'warehouse'}]" :key="x.value" :label="x.label" :value="x.value"/></el-select><el-input v-model="filters.action" clearable placeholder="按动作筛选（如 APPROVE）"/><el-input v-model="filters.keyword" clearable placeholder="搜索详情或关联单据"/><el-date-picker v-model="filters.range" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期"/><el-button @click="load">筛选</el-button><el-button @click="clear">清除</el-button></div>
      <el-table v-loading="loading" :data="rows" class="glass-table" style="width:100%" empty-text="暂无操作日志"><el-table-column prop="operator_name" label="操作人" min-width="125"/><el-table-column prop="created_at" label="时间" min-width="160"/><el-table-column prop="module" label="模块" width="110"/><el-table-column prop="action" label="动作" width="130"/><el-table-column prop="resource_id" label="关联单据 ID" width="120"/><el-table-column prop="detail" label="详情" min-width="230" show-overflow-tooltip/><el-table-column prop="ip" label="IP" width="130"/></el-table>
      <div v-if="!rows.length&&!loading" class="empty-state"><b>暂无符合条件的日志</b><span>调整时间范围或筛选条件后重试</span></div>
      <p class="log-note">日志为只读记录，不提供删除操作。</p>
    </section>
  </div>
</template>
<style scoped>.log-actions{display:flex;gap:8px}.log-filters{display:grid;grid-template-columns:1.2fr .8fr 1fr 1.2fr 1.2fr auto auto;gap:8px;margin:3px 0 14px}.log-note{margin:14px 2px 0;color:#9ca7bc;font-size:11px}@media(max-width:900px){.log-filters{grid-template-columns:1fr 1fr}.log-filters .el-input:nth-of-type(4){grid-column:span 2}}@media(max-width:600px){.log-actions{flex-wrap:wrap}.log-filters{grid-template-columns:1fr}.log-filters .el-input:nth-of-type(4){grid-column:auto}}</style>
