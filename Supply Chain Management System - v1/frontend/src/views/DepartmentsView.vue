<script setup lang="ts">
import { computed,onMounted,ref,watch } from 'vue'
import { api } from '../api/client'
import { useAuth } from '../stores/auth'
import { useSelection } from '../composables/useSelection'
import SelectBar from '../components/SelectBar.vue'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Plus,Refresh,Edit,Delete,User } from '@element-plus/icons-vue'

const bizNames:Record<string,string>={PURCHASE:'采购部',SALES:'销售部',WAREHOUSE:'仓储部',GENERAL:'综合/行政'}
const auth=useAuth(),all=ref<any[]>([]),loading=ref(false),search=ref(''),statusFilter=ref(''),dialog=ref(false),editing=ref<any>(null),form=ref<any>({}),candidates=ref<any[]>([])
const isAdmin=computed(()=>auth.user?.role==='ADMIN')
const canCreate=computed(()=>auth.hasPermission('department:create')),canEdit=computed(()=>auth.hasPermission('department:edit')),canDelete=computed(()=>auth.hasPermission('department:delete'))
const levelNames:any={1:'一级部门',2:'二级部门',3:'三级小组'}
let timer:any=0
const q=ref('');watch(search,v=>{clearTimeout(timer);timer=setTimeout(()=>q.value=v,300)})
const visibleRows=computed(()=>{const k=q.value.trim().toLowerCase();return all.value.filter(d=>(!k||[d.code,d.name].some(x=>String(x||'').toLowerCase().includes(k)))&&(!statusFilter.value||String(d.status)===statusFilter.value))})
const sel=useSelection(visibleRows)
function build(list:any[]){const nodes=new Map<number,any>();for(const d of list)nodes.set(d.id,{...d,children:[]});const roots:any[]=[];for(const d of list){const n=nodes.get(d.id),p=d.parent_id==null?null:nodes.get(d.parent_id);if(p)p.children.push(n);else roots.push(n)}return roots}
const tableData=computed(()=>build(visibleRows.value))
function notice(res:any,done:string){ElMessage.success(done)}
async function load(){loading.value=true;try{all.value=await api<any[]>('get','/departments')}finally{loading.value=false}}
async function loadCandidates(){try{candidates.value=await api<any[]>('get','/departments/leader-candidates')}catch{candidates.value=[]}}
async function open(row?:any,parentRow?:any){await loadCandidates();editing.value=row||null;const lead=row?row.manager_id:(parentRow&&candidates.value.find(c=>c.id===auth.user?.id)?auth.user?.id:candidates.value[0]?.id)
  form.value=row?{code:row.code,name:row.name,parentId:row.parent_id??null,managerId:row.manager_id,sortNo:row.sort_no,remark:row.remark||'',status:Number(row.status),bizType:row.biz_type||'GENERAL'}:{code:'',name:'',parentId:parentRow?parentRow.id:null,managerId:lead??null,sortNo:0,remark:'',status:1,bizType:parentRow?parentRow.biz_type:'GENERAL'};dialog.value=true}
async function save(){if(!String(form.value.code||'').trim()||!String(form.value.name||'').trim()){ElMessage.warning('请填写部门编码和名称');return}if(!form.value.managerId){ElMessage.warning('请选择部门负责人');return}try{await api(editing.value?'put':'post',`/departments${editing.value?'/'+editing.value.id:''}`,form.value);ElMessage.success('部门已保存');dialog.value=false;await load()}catch{}}
async function remove(row:any){try{await ElMessageBox.confirm(`确定删除“${row.name}”及其全部下级部门？`,'删除确认',{type:'warning',confirmButtonText:'删除',cancelButtonText:'取消'})}catch{return}try{await api('delete',`/departments/${row.id}`);ElMessage.success('部门已删除');await load()}catch{}}

// ---- 人员 ----
const memberTable=ref<any>(null),memberOpen=ref(false),memberDept=ref<any>(null),members=ref<any[]>([]),memberTotal=ref(0),memberPage=ref(1),memberSize=ref(20),includeChildren=ref(false),memberKeyword=ref(''),memberLoading=ref(false)
const canAdd=computed(()=>auth.hasPermission('department:member_add')),canMemberEdit=computed(()=>auth.hasPermission('department:member_edit')),canMove=computed(()=>auth.hasPermission('department:member_move')),canRemove=computed(()=>auth.hasPermission('department:member_remove'))
async function loadMembers(){if(!memberDept.value)return;memberLoading.value=true;try{const d:any=await api('get',`/departments/${memberDept.value.id}/members`,undefined,{includeChildren:includeChildren.value,page:memberPage.value,size:memberSize.value,keyword:memberKeyword.value||undefined});members.value=d.items;memberTotal.value=d.total}finally{memberLoading.value=false}}
function reloadMembers(){memberPage.value=1;loadMembers()}
let mt:any=0;watch(memberKeyword,()=>{clearTimeout(mt);mt=setTimeout(reloadMembers,300)})
function showMembers(row:any){memberDept.value=row;includeChildren.value=false;memberKeyword.value='';memberPage.value=1;memberOpen.value=true;loadMembers()}
const addOpen=ref(false),addKeyword=ref(''),addable=ref<any[]>([]),addUser=ref<number|null>(null)
async function searchAddable(){if(!memberDept.value)return;addable.value=await api<any[]>('get',`/departments/${memberDept.value.id}/addable-users`,undefined,{keyword:addKeyword.value||undefined})}
async function openAdd(){addUser.value=null;addKeyword.value='';addOpen.value=true;await searchAddable()}
async function doAdd(){if(!addUser.value){ElMessage.warning('请选择要加入的账号');return}try{await api('post',`/departments/${memberDept.value.id}/members`,{userId:addUser.value});ElMessage.success('已加入部门，并自动加入部门群');addOpen.value=false;await loadMembers();await load()}catch{}}
const editOpen=ref(false),editForm=ref<any>({})
function openEdit(m:any){editForm.value={userId:m.user_id,realName:m.real_name,jobTitle:m.job_title||'',phone:''};editOpen.value=true}
async function doEdit(){try{const body:any={realName:editForm.value.realName,jobTitle:editForm.value.jobTitle};if(editForm.value.phone)body.phone=editForm.value.phone;await api('put',`/departments/members/${editForm.value.userId}`,body);ElMessage.success('人员信息已更新');editOpen.value=false;await loadMembers()}catch{}}
async function doRemove(m:any){try{await ElMessageBox.confirm(`确认将“${m.real_name||m.username}”移出「${m.dept_name}」？\n\n该人员会立即退出原部门群，看不到移出前的群历史；其已发送的消息对其他成员显示为“该消息已不可用”。已有单聊不受影响。`,'移出人员',{type:'warning',confirmButtonText:'确认移出',cancelButtonText:'取消'})}catch{return}try{await api('delete',`/departments/${m.dept_id}/members/${m.user_id}`);ElMessage.success('已移出部门');await loadMembers();await load()}catch{}}
const moveOpen=ref(false),moveMember=ref<any>(null),batchSel=ref<any[]>([]),batchMode=ref(false),moveTo=ref<number|null>(null),options=ref<any[]>([])
const optionTree=computed(()=>{const nodes=new Map<number,any>();for(const d of options.value)nodes.set(d.id,{value:d.id,label:d.name,disabled:batchMode.value?batchSel.value.length>0&&batchSel.value.every((x:any)=>x.dept_id===d.id):(moveMember.value&&d.id===moveMember.value.dept_id),children:[]});const roots:any[]=[];for(const d of options.value){const n=nodes.get(d.id),p=d.parent_id==null?null:nodes.get(d.parent_id);if(p)p.children.push(n);else roots.push(n)}return roots})
async function openMove(m:any){batchMode.value=false;moveMember.value=m;moveTo.value=null;options.value=await api<any[]>('get','/departments/options');moveOpen.value=true}
async function openBatchMove(){if(!batchSel.value.length)return;batchMode.value=true;moveTo.value=null;options.value=await api<any[]>('get','/departments/options');moveOpen.value=true}
async function doBatchMove(){if(!moveTo.value){ElMessage.warning('请选择目标部门');return}try{await ElMessageBox.confirm(`确认将选中的 ${batchSel.value.length} 人调动到所选部门？\n\n他们会退出原部门群，并自动加入新部门群；负责人和已在目标部门的人会被跳过。`,'批量调动',{type:'warning',confirmButtonText:'确认调动',cancelButtonText:'取消'})}catch{return}try{const d:any=await api('post','/departments/members/move-batch',{toDeptId:moveTo.value,items:batchSel.value.map((x:any)=>({userId:x.user_id,fromDeptId:x.dept_id}))});moveOpen.value=false;if(d.failed?.length)ElMessageBox.alert(`成功 ${d.moved} 人，未调动 ${d.failed.length} 人：\n`+d.failed.map((f:any)=>`${f.name}：${f.reason}`).join('\n'),'批量调动结果',{type:'warning'});else ElMessage.success(`已调动 ${d.moved} 人`);await loadMembers();await load()}catch{}}
async function doMove(){if(batchMode.value){await doBatchMove();return}if(!moveTo.value){ElMessage.warning('请选择目标部门');return}try{await ElMessageBox.confirm(`确认将“${moveMember.value.real_name||moveMember.value.username}”从「${moveMember.value.dept_name}」调动到所选部门？\n\n该人员会退出原部门群（看不到原群历史），并自动加入新部门群。`,'调动人员',{type:'warning',confirmButtonText:'确认调动',cancelButtonText:'取消'})}catch{return}try{await api('post','/departments/members/move',{userId:moveMember.value.user_id,fromDeptId:moveMember.value.dept_id,toDeptId:moveTo.value});ElMessage.success('调动完成');moveOpen.value=false;await loadMembers();await load()}catch{}}
onMounted(load)
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>部门管理</h2><p>部门最多三级：一级部门、二级部门、三级小组；每个部门必须有一名负责人</p></div><div style="display:flex;gap:9px"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button><el-button v-if="canCreate&&isAdmin" type="primary" @click="open()"><el-icon><Plus/></el-icon>新增一级部门</el-button></div></div>
    <section class="data-card">
      <div class="dept-filters"><el-input v-model="search" clearable placeholder="搜索部门编码或名称"/><el-select v-model="statusFilter" clearable placeholder="全部状态"><el-option label="启用" value="1"/><el-option label="停用" value="0"/></el-select></div>
      <SelectBar :sel="sel" :rows="visibleRows" module="departments" title="部门管理"/>
      <el-table v-loading="loading" :data="tableData" row-key="id" default-expand-all class="glass-table" style="width:100%" empty-text="暂无可见部门">
        <el-table-column width="48"><template #header><el-checkbox :model-value="sel.allSelected" :indeterminate="sel.some" @change="sel.toggleAll()"/></template><template #default="s"><el-checkbox :model-value="sel.isSelected(s.row)" @change="(v:any)=>sel.toggle(s.row,!!v)"/></template></el-table-column>
        <el-table-column prop="name" label="部门名称" min-width="190"><template #default="s">{{s.row.name}} <el-tag size="small" effect="plain" round>{{levelNames[s.row.level]}}</el-tag></template></el-table-column>
        <el-table-column prop="code" label="编码" width="120"/>
        <el-table-column label="业务类型" width="100"><template #default="s"><el-tag :type="({PURCHASE:'warning',SALES:'success',WAREHOUSE:'primary',GENERAL:'info'} as any)[s.row.biz_type]||'info'" effect="light" round>{{bizNames[s.row.biz_type]||'综合/行政'}}</el-tag></template></el-table-column>
        <el-table-column prop="manager_name" label="负责人" width="110"><template #default="s">{{s.row.manager_name||'未知用户'}}</template></el-table-column>
        <el-table-column label="直属人数" width="95"><template #default="s"><el-tag :type="s.row.member_count?'primary':'info'" effect="light" round>{{s.row.member_count?s.row.member_count+' 人':'空部门'}}</el-tag></template></el-table-column>
        <el-table-column label="状态" width="85"><template #default="s"><el-tag effect="light" round class="record-status" :class="Number(s.row.status)?'record-status-active':'record-status-inactive'">{{Number(s.row.status)?'启用':'停用'}}</el-tag></template></el-table-column>
        <el-table-column label="操作" width="300" fixed="right"><template #default="s"><div class="table-actions">
          <el-button text type="primary" @click="showMembers(s.row)"><el-icon><User/></el-icon>查看人员</el-button>
          <el-button v-if="canCreate&&s.row.can_create_child" text type="primary" @click="open(undefined,s.row)"><el-icon><Plus/></el-icon>下级</el-button>
          <el-button v-if="canEdit&&s.row.can_manage" text type="primary" @click="open(s.row)"><el-icon><Edit/></el-icon>编辑</el-button>
          <el-button v-if="canDelete&&s.row.can_manage&&s.row.code!=='DEFAULT'" text type="danger" @click="remove(s.row)"><el-icon><Delete/></el-icon>删除</el-button>
        </div></template></el-table-column>
      </el-table>
    </section>

    <el-dialog v-model="dialog" :title="editing?'编辑部门':'新增部门'" width="500px"><el-form label-position="top">
      <el-form-item label="部门编码" required><el-input v-model="form.code" maxlength="30" placeholder="例如：CK"/></el-form-item>
      <el-form-item label="部门名称" required><el-input v-model="form.name" maxlength="60" placeholder="请输入部门名称"/></el-form-item>
      <el-form-item label="部门负责人" required><el-select v-model="form.managerId" style="width:100%" placeholder="请选择负责人（经理）"><el-option v-for="c in candidates" :key="c.id" :label="c.name+(c.role==='ADMIN'?'（管理员暂代）':'')" :value="c.id"/></el-select></el-form-item>
      <p v-if="editing" class="form-tip">更换负责人时，请先选好接任的经理再保存；负责人本人调走或停用前必须先完成交接。</p>
      <el-form-item label="业务类型"><el-select v-model="form.bizType" style="width:100%" :disabled="!!form.parentId||form.code==='DEFAULT'"><el-option v-for="(n,k) in bizNames" :key="k" :label="n" :value="k"/></el-select><div class="form-tip">决定本部门成员能使用的业务：采购部→采购管理，销售部→销售管理，仓储部→入库/出库/库存，综合/行政→无业务。下级部门自动继承上级。</div></el-form-item>
      <el-form-item label="排序"><el-input-number v-model="form.sortNo" :min="0" :max="9999"/></el-form-item>
      <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" maxlength="200" show-word-limit/></el-form-item>
      <el-form-item label="状态"><el-switch v-model="form.status" :disabled="form.code==='DEFAULT'" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用"/></el-form-item>
    </el-form><template #footer><el-button @click="dialog=false">取消</el-button><el-button type="primary" @click="save">保存部门</el-button></template></el-dialog>

    <el-drawer v-model="memberOpen" :title="`人员 · ${memberDept?.name||''}`" size="760px">
      <div class="member-tools"><el-input v-model="memberKeyword" clearable placeholder="搜索姓名、账号、工号"/><el-checkbox v-model="includeChildren" @change="reloadMembers">包含下级</el-checkbox><el-button v-if="canAdd&&memberDept?.can_manage" type="primary" @click="openAdd"><el-icon><Plus/></el-icon>增加人员</el-button></div>
      <div v-if="canMove&&batchSel.length" class="member-batch"><span>已选 {{batchSel.length}} 人</span><el-button size="small" round type="primary" @click="openBatchMove">批量调动到…</el-button><el-button size="small" round text @click="memberTable?.clearSelection()">取消选择</el-button></div>
      <el-table ref="memberTable" v-loading="memberLoading" :data="members" class="glass-table" empty-text="该范围内暂无人员" @selection-change="(v:any[])=>batchSel=v">
        <el-table-column v-if="canMove" type="selection" width="44" :selectable="(r:any)=>r.can_manage&&!r.is_leader"/>
        <el-table-column label="姓名" min-width="110"><template #default="s">{{s.row.real_name||s.row.username}} <el-tag v-if="s.row.is_leader" size="small" type="warning" effect="light" round>负责人</el-tag></template></el-table-column>
        <el-table-column prop="employee_no" label="工号" width="90"><template #default="s">{{s.row.employee_no||'—'}}</template></el-table-column>
        <el-table-column prop="job_title" label="职位" width="110"><template #default="s">{{s.row.job_title||'—'}}</template></el-table-column>
        <el-table-column prop="phone" label="手机号" width="125"><template #default="s">{{s.row.phone||'—'}}</template></el-table-column>
        <el-table-column v-if="includeChildren" prop="dept_name" label="所在部门" width="120"/>
        <el-table-column label="操作" width="200" fixed="right"><template #default="s"><div class="table-actions">
          <el-button v-if="canMemberEdit&&s.row.can_manage" text type="primary" @click="openEdit(s.row)">编辑</el-button>
          <el-button v-if="canMove&&s.row.can_manage&&!s.row.is_leader" text type="primary" @click="openMove(s.row)">调动</el-button>
          <el-button v-if="canRemove&&s.row.can_manage&&!s.row.is_leader" text type="danger" @click="doRemove(s.row)">移出</el-button>
        </div></template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="memberPage" v-model:page-size="memberSize" :total="memberTotal" :page-sizes="[20,50,100]" layout="total, sizes, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="loadMembers" @size-change="reloadMembers"/>
    </el-drawer>

    <el-dialog v-model="addOpen" title="增加人员" width="460px"><p class="form-tip">只能从已有账号中选择；新建账号请到“用户管理”。</p><el-select v-model="addUser" filterable remote :remote-method="(k:string)=>{addKeyword=k;searchAddable()}" placeholder="输入姓名、账号或工号搜索" style="width:100%"><el-option v-for="u in addable" :key="u.id" :label="`${u.name}（${u.username}${u.employee_no?' / '+u.employee_no:''}）`" :value="u.id"/></el-select><template #footer><el-button @click="addOpen=false">取消</el-button><el-button type="primary" @click="doAdd">加入部门</el-button></template></el-dialog>
    <el-dialog v-model="editOpen" title="编辑人员" width="440px"><el-form label-position="top"><el-form-item label="姓名"><el-input v-model="editForm.realName"/></el-form-item><el-form-item label="职位"><el-input v-model="editForm.jobTitle" maxlength="50"/></el-form-item><el-form-item label="手机号（留空表示不修改）"><el-input v-model="editForm.phone" placeholder="新的手机号"/></el-form-item></el-form><p class="form-tip">这里只能修改姓名、职位和手机号；部门变更请使用“调动”，角色变更请到用户管理。</p><template #footer><el-button @click="editOpen=false">取消</el-button><el-button type="primary" @click="doEdit">保存</el-button></template></el-dialog>
    <el-dialog v-model="moveOpen" title="调动人员" width="460px"><p class="form-tip">{{batchMode?`将选中的 ${batchSel.length} 人调往：`:`从「${moveMember?.dept_name}」调往：`}}</p><el-tree-select v-model="moveTo" :data="optionTree" check-strictly default-expand-all :render-after-expand="false" placeholder="选择目标部门" style="width:100%"/><template #footer><el-button @click="moveOpen=false">取消</el-button><el-button type="primary" @click="doMove">确认调动</el-button></template></el-dialog>
  </div>
</template>
<style scoped>.dept-filters{display:grid;grid-template-columns:minmax(220px,1fr) 160px;gap:8px;margin:4px 0 12px}.member-batch{display:flex;gap:8px;align-items:center;margin-bottom:10px;padding:8px 12px;background:#eef1ff;border-radius:10px;font-size:13px}.member-tools{display:flex;gap:12px;align-items:center;margin-bottom:12px}.member-tools .el-input{flex:1}</style>
