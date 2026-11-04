<script setup lang="ts">
import { computed,onMounted,ref } from 'vue'
import { api } from '../api/client'
import { useAuth } from '../stores/auth'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'

const auth=useAuth(),tab=ref<'review'|'mine'>('review'),rows=ref<any[]>([]),loading=ref(false),resource=ref(''),page=ref(1),size=ref(20),total=ref(0)
const canReviewTab=computed(()=>auth.user?.role==='ADMIN'||auth.user?.role==='MANAGER')
const resourceNames:Record<string,string>={product:'商品',partner:'合作伙伴',warehouse:'仓库',user:'用户资料',department:'部门'}
const operationNames:Record<string,string>={CREATE:'新增',UPDATE:'修改',DELETE:'删除'}
const statusNames:Record<string,string>={PENDING:'待审批',APPROVED:'已通过',REJECTED:'已驳回'}
const fieldNames:Record<string,string>={code:'编码',name:'名称',category:'类别',unit:'单位',purchase_price:'采购价',sale_price:'销售价',safety_stock:'安全库存',status:'状态',type:'类型',contact:'联系人',phone:'电话',address:'地址',real_name:'姓名',employee_no:'工号',id_card:'证件号',role:'角色',username:'账号',dept_id:'所属部门',parent_id:'上级部门',manager_name:'负责人',sort_no:'排序',remark:'备注'}
function fieldName(k:string){return fieldNames[k]||k}
function show(v:any){if(v===null||v===undefined||v==='')return '（空）';return String(v)}
function diffs(row:any){
  const before=row.before_data||{},after=row.after_data||{},keys=Array.from(new Set([...Object.keys(before),...Object.keys(after)]))
  if(row.operation==='CREATE')return keys.map(k=>({k,from:'',to:after[k],changed:true}))
  if(row.operation==='DELETE')return keys.map(k=>({k,from:before[k],to:'',changed:true}))
  return keys.map(k=>({k,from:before[k],to:after[k],changed:String(before[k]??'')!==String(after[k]??'')})).filter(x=>x.changed)
}
function title(row:any){const a=row.after_data||{},b=row.before_data||{};return String(a.name||b.name||a.real_name||b.real_name||a.code||b.code||'')}
async function load(){loading.value=true;try{const d:any=await api('get','/master-data/changes',undefined,{scope:tab.value,resource:resource.value||undefined,page:page.value,size:size.value});rows.value=d.items;total.value=d.total}finally{loading.value=false}}
function reload(){page.value=1;load()}
async function approve(row:any){
  try{await ElMessageBox.confirm(`确认批准 ${row.request_no}？批准后变更立即生效。`,'批准变更',{type:'warning'})}catch{return}
  try{await api('post',`/master-data/changes/${row.id}/approve`,{comment:''});ElMessage.success('已批准，资料已更新');await load()}catch{await load()}
}
async function reject(row:any){
  let reason=''
  try{const r:any=await ElMessageBox.prompt('请填写驳回原因（必填）','驳回变更',{inputType:'textarea',inputValidator:(v:string)=>!!(v&&v.trim()),inputErrorMessage:'驳回原因不能为空'});reason=r.value}catch{return}
  try{await api('post',`/master-data/changes/${row.id}/reject`,{comment:reason});ElMessage.success('已驳回');await load()}catch{}
}
function switchTab(){reload()}
onMounted(()=>{if(!canReviewTab.value)tab.value='mine';load()})
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>资料审批</h2><p>基础资料、用户资料与部门信息的变更，需要上一级复核后才会生效</p></div><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button></div>
    <div class="section-card">
      <div style="display:flex;gap:12px;align-items:center;margin-bottom:14px;flex-wrap:wrap">
        <el-radio-group v-model="tab" @change="switchTab"><el-radio-button v-if="canReviewTab" value="review">待我审批</el-radio-button><el-radio-button value="mine">我的申请</el-radio-button></el-radio-group>
        <el-select v-model="resource" clearable placeholder="全部类型" style="width:150px" @change="reload"><el-option v-for="(n,k) in resourceNames" :key="k" :label="n" :value="k"/></el-select>
      </div>
      <el-table v-loading="loading" :data="rows" class="glass-table" row-key="id" empty-text="暂无记录">
        <el-table-column type="expand"><template #default="{row}"><div style="padding:6px 24px 14px"><el-table :data="diffs(row)" size="small" border><el-table-column label="字段" width="140"><template #default="{row:d}">{{fieldName(d.k)}}</template></el-table-column><el-table-column label="变更前"><template #default="{row:d}">{{row.operation==='CREATE'?'—':show(d.from)}}</template></el-table-column><el-table-column label="变更后"><template #default="{row:d}">{{row.operation==='DELETE'?'—':show(d.to)}}</template></el-table-column></el-table><p v-if="row.review_comment" class="form-tip">审批意见：{{row.review_comment}}</p></div></template></el-table-column>
        <el-table-column prop="request_no" label="申请号" min-width="200"/>
        <el-table-column label="对象" min-width="150"><template #default="{row}">{{resourceNames[row.resource_type]||row.resource_type}} · {{title(row)}}</template></el-table-column>
        <el-table-column label="操作" width="80"><template #default="{row}">{{operationNames[row.operation]||row.operation}}</template></el-table-column>
        <el-table-column prop="requester_name" label="申请人" width="110"/><el-table-column v-if="tab==='mine'" label="审批意见" min-width="180"><template #default="{row}"><span v-if="row.status==='REJECTED'" style="color:#dd6870">驳回原因：{{row.review_comment||'（未填写）'}}</span><span v-else-if="row.status==='APPROVED'">{{row.review_comment||'已通过'}}</span><span v-else class="form-tip">等待审批</span></template></el-table-column><el-table-column v-if="tab==='mine'" label="审批人 / 时间" min-width="150"><template #default="{row}"><template v-if="row.reviewer_name">{{row.reviewer_name}}<br><span class="form-tip">{{String(row.reviewed_at||'').replace('T',' ').slice(0,16)}}</span></template><span v-else>—</span></template></el-table-column>
        <el-table-column label="状态" width="100"><template #default="{row}"><el-tag class="status-tag" :class="'status-'+row.status" size="small">{{statusNames[row.status]||row.status}}</el-tag></template></el-table-column>
        <el-table-column label="提交时间" width="160"><template #default="{row}">{{String(row.created_at||'').replace('T',' ').slice(0,16)}}</template></el-table-column>
        <el-table-column label="处理" width="170" fixed="right"><template #default="{row}"><template v-if="row.can_review"><el-button v-if="auth.hasPermission('master_data:approve')" text type="primary" @click="approve(row)">批准</el-button><el-button text type="danger" @click="reject(row)">驳回</el-button></template><span v-else-if="row.reviewer_name" class="form-tip">{{row.reviewer_name}}</span></template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="page" v-model:page-size="size" :total="total" :page-sizes="[20,50,100]" layout="total, sizes, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="load" @size-change="reload"/>
    </div>
  </div>
</template>
