<script setup lang="ts">
import { computed,onMounted,ref } from 'vue'
import { api } from '../api/client'
import { useAuth } from '../stores/auth'
import { useSelection } from '../composables/useSelection'
import SelectBar from '../components/SelectBar.vue'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Plus,Refresh,Edit,Delete } from '@element-plus/icons-vue'

const auth=useAuth(),all=ref<any[]>([]),loading=ref(false),search=ref(''),statusFilter=ref(''),dialog=ref(false),editing=ref<any>(null),form=ref<any>({})
const canCreate=computed(()=>auth.hasPermission('department:create')),canEdit=computed(()=>auth.hasPermission('department:edit')),canDelete=computed(()=>auth.hasPermission('department:delete'))
const visibleRows=computed(()=>{const q=search.value.trim().toLowerCase();return all.value.filter(d=>(!q||[d.code,d.name].some(x=>String(x||'').toLowerCase().includes(q)))&&(!statusFilter.value||String(d.status)===statusFilter.value))})
const sel=useSelection(visibleRows)
function build(list:any[]){const nodes=new Map<number,any>();for(const d of list)nodes.set(d.id,{...d,children:[]});const roots:any[]=[];for(const d of list){const n=nodes.get(d.id),p=d.parent_id==null?null:nodes.get(d.parent_id);if(p)p.children.push(n);else roots.push(n)}return roots}
const tableData=computed(()=>build(visibleRows.value))
function descendants(id:number){const out=new Set<number>([id]);let grew=true;while(grew){grew=false;for(const d of all.value)if(d.parent_id!=null&&out.has(d.parent_id)&&!out.has(d.id)){out.add(d.id);grew=true}}return out}
const parentTree=computed(()=>{const banned=editing.value?descendants(editing.value.id):new Set<number>();const list=all.value.filter(d=>!banned.has(d.id)).map(d=>({id:d.id,parent_id:banned.has(d.parent_id)?null:d.parent_id,name:d.name}));const nodes=new Map<number,any>();for(const d of list)nodes.set(d.id,{value:d.id,label:d.name,children:[]});const roots:any[]=[];for(const d of list){const n=nodes.get(d.id),p=d.parent_id==null?null:nodes.get(d.parent_id);if(p)p.children.push(n);else roots.push(n)}return roots})
function notice(res:any,done:string){if(res&&res.pendingApproval){ElMessage.info(`已提交审批，等待${res.reviewerRole==='ADMIN'?'管理员':'经理'}复核（申请号 ${res.requestNo}），通过后才会生效`);return true}ElMessage.success(done);return false}
async function load(){loading.value=true;try{all.value=await api<any[]>('get','/departments')}finally{loading.value=false}}
function open(row?:any,parentId?:number){editing.value=row||null;form.value=row?{code:row.code,name:row.name,parentId:row.parent_id??null,sortNo:row.sort_no,remark:row.remark||'',status:Number(row.status)}:{code:'',name:'',parentId:parentId??null,sortNo:0,remark:'',status:1};dialog.value=true}
async function save(){if(!String(form.value.code||'').trim()||!String(form.value.name||'').trim()){ElMessage.warning('请填写部门编码和名称');return}try{const res=await api(editing.value?'put':'post',`/departments${editing.value?'/'+editing.value.id:''}`,form.value);notice(res,'部门已保存');dialog.value=false;await load()}catch{}}
async function remove(row:any){try{await ElMessageBox.confirm(`确定删除部门“${row.name}”？`,'删除确认',{type:'warning',confirmButtonText:'删除',cancelButtonText:'取消'})}catch{return}try{const res=await api('delete',`/departments/${row.id}`);notice(res,'部门已删除');await load()}catch{}}
onMounted(load)
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>部门管理</h2><p>维护多级部门树，用户可归属到任意层级；非管理员的变更需上一级审核</p></div><div style="display:flex;gap:9px"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button><el-button v-if="canCreate" type="primary" @click="open()"><el-icon><Plus/></el-icon>新增部门</el-button></div></div>
    <section class="data-card">
      <div class="dept-filters"><el-input v-model="search" clearable placeholder="搜索部门编码或名称"/><el-select v-model="statusFilter" clearable placeholder="全部状态"><el-option label="启用" value="1"/><el-option label="停用" value="0"/></el-select></div>
      <SelectBar :sel="sel" :rows="visibleRows" module="departments" title="部门管理"/>
      <el-table v-loading="loading" :data="tableData" row-key="id" default-expand-all class="glass-table" style="width:100%" empty-text="暂无部门">
        <el-table-column width="48"><template #header><el-checkbox :model-value="sel.allSelected" :indeterminate="sel.some" @change="sel.toggleAll()"/></template><template #default="s"><el-checkbox :model-value="sel.isSelected(s.row)" @change="(v:any)=>sel.toggle(s.row,!!v)"/></template></el-table-column>
        <el-table-column prop="name" label="部门名称" min-width="190"/>
        <el-table-column prop="code" label="部门编码" width="130"/>
        <el-table-column prop="sort_no" label="排序" width="70"/>
        <el-table-column prop="user_count" label="员工数" width="80"/>
        <el-table-column label="状态" width="90"><template #default="s"><el-tag effect="light" round class="record-status" :class="Number(s.row.status)?'record-status-active':'record-status-inactive'">{{Number(s.row.status)?'启用':'停用'}}</el-tag></template></el-table-column>
        <el-table-column prop="remark" label="备注" min-width="150"><template #default="s">{{s.row.remark||'—'}}</template></el-table-column>
        <el-table-column label="操作" width="230" fixed="right"><template #default="s"><div class="table-actions">
          <el-button v-if="canCreate" text type="primary" @click="open(undefined,s.row.id)"><el-icon><Plus/></el-icon>下级</el-button>
          <el-button v-if="canEdit" text type="primary" @click="open(s.row)"><el-icon><Edit/></el-icon>编辑</el-button>
          <el-button v-if="canDelete" text type="danger" @click="remove(s.row)"><el-icon><Delete/></el-icon>删除</el-button>
        </div></template></el-table-column>
      </el-table>
    </section>
    <el-dialog v-model="dialog" :title="editing?'编辑部门':'新增部门'" width="500px"><el-form label-position="top">
      <el-form-item label="部门编码" required><el-input v-model="form.code" maxlength="30" placeholder="例如：OPS"/></el-form-item>
      <el-form-item label="部门名称" required><el-input v-model="form.name" maxlength="60" placeholder="请输入部门名称"/></el-form-item>
      <el-form-item label="上级部门"><el-tree-select v-model="form.parentId" :data="parentTree" clearable check-strictly default-expand-all :render-after-expand="false" placeholder="不选则为顶级部门" style="width:100%"/></el-form-item>
      <el-form-item label="排序"><el-input-number v-model="form.sortNo" :min="0" :max="9999"/></el-form-item>
      <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" maxlength="200" show-word-limit/></el-form-item>
      <el-form-item label="状态"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用"/></el-form-item>
      <p v-if="auth.user?.role!=='ADMIN'" class="form-tip">提交后由上一级审核，通过后才会生效。</p>
    </el-form><template #footer><el-button @click="dialog=false">取消</el-button><el-button type="primary" @click="save">保存部门</el-button></template></el-dialog>
  </div>
</template>
<style scoped>.dept-filters{display:grid;grid-template-columns:minmax(220px,1fr) 160px;gap:8px;margin:4px 0 12px}</style>
