<script setup lang="ts">
import { computed,onMounted,ref } from 'vue'
import { api } from '../api/client'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Plus,Refresh } from '@element-plus/icons-vue'

const rows=ref<any[]>([]),loading=ref(false)
const baseNames:Record<string,string>={ADMIN:'系统管理员模板',MANAGER:'运营经理模板',OPERATOR:'业务专员模板'}
const baseDesc:Record<string,string>={ADMIN:'拥有全部权限，层级等同管理员',MANAGER:'可管理自己负责的部门、复核审批，层级等同经理',OPERATOR:'日常业务操作，层级等同业务员'}
async function load(){loading.value=true;try{const d:any=await api('get','/roles');rows.value=d.items}finally{loading.value=false}}

const open=ref(false),editing=ref<any>(null),form=ref<any>({name:'',code:'',baseRole:'OPERATOR',remark:'',status:1}),saving=ref(false)
function create(){editing.value=null;form.value={name:'',code:'',baseRole:'OPERATOR',remark:'',status:1};open.value=true}
function edit(r:any){editing.value=r;form.value={name:r.name,code:r.code,baseRole:r.baseRole,remark:r.remark||'',status:Number(r.status)};open.value=true}
async function save(){
  if(String(form.value.name).trim().length<2){ElMessage.warning('角色名称至少 2 个字');return}
  saving.value=true
  try{
    if(editing.value)await api('put',`/roles/${editing.value.id}`,{name:form.value.name,remark:form.value.remark,status:form.value.status})
    else await api('post','/roles',{name:form.value.name,code:form.value.code,baseRole:form.value.baseRole,remark:form.value.remark})
    ElMessage.success('已保存');open.value=false;await load()
  }catch{}finally{saving.value=false}
}
async function remove(r:any){
  try{await ElMessageBox.confirm(`确定删除角色“${r.name}”？`,'删除角色',{type:'warning'})}catch{return}
  try{await api('delete',`/roles/${r.id}`);ElMessage.success('已删除');await load()}catch{}
}

// ---- 权限配置
const permOpen=ref(false),permRole=ref<any>(null),catalog=ref<any[]>([]),checked=ref<string[]>([]),permLoading=ref(false)
const modules=computed(()=>{const g=new Map<string,any[]>();for(const p of catalog.value){if(!g.has(p.module))g.set(p.module,[]);g.get(p.module)!.push(p)}return [...g.entries()].map(([name,items])=>({name,items}))})
async function openPerm(r:any){
  permRole.value=r;permOpen.value=true;permLoading.value=true
  try{if(!catalog.value.length)catalog.value=await api<any[]>('get','/permissions');const c:any=await api('get',`/permissions/roles/${r.code}`);checked.value=c.permissions||[]}finally{permLoading.value=false}
}
function toggleModule(m:any,on:boolean){const codes=m.items.map((x:any)=>x.code);checked.value=on?Array.from(new Set([...checked.value,...codes])):checked.value.filter(c=>!codes.includes(c))}
function moduleAll(m:any){return m.items.every((x:any)=>checked.value.includes(x.code))}
async function savePerm(){permLoading.value=true;try{await api('put',`/permissions/roles/${permRole.value.code}`,{permissions:checked.value});ElMessage.success('权限已保存，已分配该角色的用户立即生效');permOpen.value=false;await load()}catch{}finally{permLoading.value=false}}
onMounted(load)
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>角色管理</h2><p>新增、编辑角色并配置权限；新建角色时选择一个权限模板，之后创建用户时按角色自动获得对应权限</p></div>
      <div style="display:flex;gap:8px"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button><el-button type="primary" :icon="Plus" @click="create">新增角色</el-button></div></div>
    <div class="section-card">
      <el-table v-loading="loading" :data="rows" class="glass-table" empty-text="暂无角色">
        <el-table-column label="角色" min-width="170"><template #default="{row}"><b>{{row.name}}</b><el-tag v-if="row.builtin" size="small" effect="plain" style="margin-left:6px">内置</el-tag></template></el-table-column>
        <el-table-column prop="code" label="编码" width="140"/>
        <el-table-column label="权限模板" width="150"><template #default="{row}">{{baseNames[row.baseRole]}}</template></el-table-column>
        <el-table-column label="权限数" width="90"><template #default="{row}">{{row.baseRole==='ADMIN'?'全部':row.permissionCount}}</template></el-table-column>
        <el-table-column prop="userCount" label="用户数" width="90"/>
        <el-table-column label="状态" width="90"><template #default="{row}"><el-tag size="small" :type="Number(row.status)?'success':'info'">{{Number(row.status)?'启用':'停用'}}</el-tag></template></el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160"/>
        <el-table-column label="操作" width="230" fixed="right"><template #default="{row}"><el-button text type="primary" @click="edit(row)">编辑</el-button><el-button v-if="row.baseRole!=='ADMIN'" text type="primary" @click="openPerm(row)">配置权限</el-button><el-button v-if="!row.builtin" text type="danger" @click="remove(row)">删除</el-button></template></el-table-column>
      </el-table>
    </div>
    <el-dialog v-model="open" :title="editing?'编辑角色':'新增角色'" width="480px">
      <el-form label-position="top">
        <el-form-item label="角色名称"><el-input v-model="form.name" maxlength="30" placeholder="例如：仓库主管"/></el-form-item>
        <el-form-item v-if="!editing" label="角色编码（可不填，系统自动生成）"><el-input v-model="form.code" maxlength="30" placeholder="大写字母、数字、下划线，例如 WH_LEADER"/></el-form-item>
        <el-form-item v-if="!editing" label="权限模板"><el-radio-group v-model="form.baseRole" style="display:grid;gap:6px"><el-radio v-for="(n,k) in baseNames" :key="k" :value="k">{{n}}<span class="form-tip">　{{baseDesc[k]}}</span></el-radio></el-radio-group><div class="form-tip">模板决定该角色的层级，创建后不能更改；权限会按模板复制一份，之后可单独调整。</div></el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200"/></el-form-item>
        <el-form-item v-if="editing" label="状态"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" :disabled="!!editing.builtin" active-text="启用" inactive-text="停用"/></el-form-item>
      </el-form>
      <template #footer><el-button @click="open=false">取消</el-button><el-button type="primary" :loading="saving" @click="save">保存</el-button></template>
    </el-dialog>
    <el-dialog v-model="permOpen" :title="`配置权限 · ${permRole?.name||''}`" width="720px">
      <div v-loading="permLoading" style="max-height:60vh;overflow:auto">
        <div v-for="m in modules" :key="m.name" style="margin-bottom:14px"><el-checkbox :model-value="moduleAll(m)" @change="(v:any)=>toggleModule(m,!!v)"><b>{{m.name}}</b></el-checkbox><div style="display:flex;flex-wrap:wrap;gap:4px 18px;padding-left:24px"><el-checkbox-group v-model="checked" style="display:contents"><el-checkbox v-for="p in m.items" :key="p.code" :value="p.code">{{p.name}}</el-checkbox></el-checkbox-group></div></div>
      </div>
      <template #footer><el-button @click="permOpen=false">取消</el-button><el-button type="primary" :loading="permLoading" @click="savePerm">保存</el-button></template>
    </el-dialog>
  </div>
</template>
