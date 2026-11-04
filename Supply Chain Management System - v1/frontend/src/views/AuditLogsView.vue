<script setup lang="ts">
import { computed,onMounted,ref,watch } from 'vue'
import { api,http } from '../api/client'
import { useAuth } from '../stores/auth'
import { Download,Refresh } from '@element-plus/icons-vue'
const auth=useAuth(),rows=ref<any[]>([]),loading=ref(false),page=ref(1),size=ref(20),total=ref(0),filters=ref<any>({username:'',module:'',action:'',keyword:'',range:[]})
const modules=[['ORDER','订单管理'],['USER','用户管理'],['product','商品资料'],['partner','合作伙伴'],['warehouse','仓库管理'],['department','部门管理'],['AUTH','登录认证'],['MASTER_CHANGE','资料审批'],['EXPORT','数据导出'],['CHAT','群组空间']]
const actions=[['CREATE','新增'],['UPDATE','修改'],['DELETE','删除'],['APPROVE','批准'],['REJECT','驳回'],['SUBMIT','提交'],['CANCEL','取消'],['RECEIVE','采购入库'],['SHIP','销售出库'],['LOGIN_SUCCESS','登录成功'],['LOGIN_LOCKED','登录锁定'],['LOGIN_UNLOCKED','登录解锁'],['MEMBER_ADD','增加人员'],['MEMBER_MOVE','调动人员'],['MEMBER_REMOVE','移出人员'],['EXPORT','导出'],['PUBLIC_ID_CHANGE','修改个人ID'],['BATCH_APPROVE','批量批准']]
const canExport=computed(()=>auth.hasPermission('log:export'))
function params(){return{username:filters.value.username||undefined,module:filters.value.module||undefined,action:filters.value.action||undefined,keyword:filters.value.keyword||undefined,from:filters.value.range?.[0],to:filters.value.range?.[1]}}
async function load(){loading.value=true;try{const d:any=await api('get','/audit-logs',undefined,{...params(),page:page.value,size:size.value});rows.value=d.items;total.value=d.total}finally{loading.value=false}}
function reload(){page.value=1;load()}
function clear(){filters.value={username:'',module:'',action:'',keyword:'',range:[]};reload()}
let timer:any=0;watch(()=>[filters.value.username,filters.value.keyword],()=>{clearTimeout(timer);timer=setTimeout(reload,300)})
async function exportLogs(){
  const response=await http.get('/audit-logs/export',{responseType:'blob',params:params()})
  const d=new Date(),p=(n:number)=>String(n).padStart(2,'0')
  const url=URL.createObjectURL(response.data);const link=document.createElement('a');link.href=url;link.download=`操作日志_${d.getFullYear()}${p(d.getMonth()+1)}${p(d.getDate())}_${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}.xlsx`;link.click();URL.revokeObjectURL(url)
}
onMounted(load)
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>操作日志</h2><p>管理员只读审计视图，记录审批、库存、用户、部门、登录和导出等操作</p></div><div class="log-actions"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button><el-button v-if="canExport" type="primary" @click="exportLogs"><el-icon><Download/></el-icon>导出 Excel</el-button></div></div>
    <section class="data-card">
      <div class="log-filters"><el-input v-model="filters.username" clearable placeholder="按操作人账号或姓名筛选"/><el-select v-model="filters.module" clearable placeholder="全部模块" @change="reload"><el-option v-for="x in modules" :key="x[0]" :label="x[1]" :value="x[0]"/></el-select><el-select v-model="filters.action" clearable filterable placeholder="全部动作" @change="reload"><el-option v-for="x in actions" :key="x[0]" :label="x[1]" :value="x[0]"/></el-select><el-input v-model="filters.keyword" clearable placeholder="搜索详情或关联编号"/><el-date-picker v-model="filters.range" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="开始日期" end-placeholder="结束日期" @change="reload"/><el-button @click="clear">清除</el-button></div>
      <el-table v-loading="loading" :data="rows" class="glass-table" style="width:100%" empty-text="暂无操作日志">
        <el-table-column prop="created_at" label="时间" width="170" align="center"><template #default="s">{{String(s.row.created_at||'').replace('T',' ').slice(0,19)}}</template></el-table-column>
        <el-table-column prop="operator_name" label="操作人" width="110" align="center"/>
        <el-table-column prop="role_label" label="角色" width="80" align="center"/>
        <el-table-column prop="module_label" label="模块" width="110" align="center"/>
        <el-table-column prop="action_label" label="动作" width="110" align="center"/>
        <el-table-column prop="object" label="对象" width="100" align="center"/>
        <el-table-column prop="detail" label="详情" min-width="320" align="left"><template #default="s"><span style="white-space:normal;word-break:break-all">{{s.row.detail}}</span></template></el-table-column>
        <el-table-column prop="ip" label="IP" width="130" align="center"/>
      </el-table>
      <el-pagination v-model:current-page="page" v-model:page-size="size" :total="total" :page-sizes="[20,50,100]" layout="total, sizes, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="load" @size-change="reload"/>
      <p class="log-note">日志为只读记录，不提供删除操作；单次最多导出 10000 条。</p>
    </section>
  </div>
</template>
<style scoped>.log-actions{display:flex;gap:8px}.log-filters{display:grid;grid-template-columns:1.2fr .8fr .8fr 1.2fr 1.4fr auto;gap:8px;margin:3px 0 14px}.log-note{margin:14px 2px 0;color:#9ca7bc;font-size:11px}@media(max-width:900px){.log-filters{grid-template-columns:1fr 1fr}}@media(max-width:600px){.log-actions{flex-wrap:wrap}.log-filters{grid-template-columns:1fr}}</style>
