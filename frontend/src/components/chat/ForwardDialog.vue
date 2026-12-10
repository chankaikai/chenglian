<script setup lang="ts">
import { computed,ref,watch } from 'vue'
import { api } from '../../api/client'
import { ElMessage } from 'element-plus'
import { Check } from '@element-plus/icons-vue'

/** 选择转发对象：最近会话 / 群组 / 联系人，最多 9 个。 */
const props=defineProps<{modelValue:boolean,convs:any[],count:number,merge:boolean}>()
const emit=defineEmits<{(e:'update:modelValue',v:boolean):void,(e:'confirm',targets:any[]):void}>()
const tab=ref<'recent'|'group'|'contact'>('recent'),keyword=ref(''),contacts=ref<any[]>([]),picked=ref<Map<string,any>>(new Map())
let timer:any=null
const list=computed(()=>{
  const k=keyword.value.trim().toLowerCase()
  const base=tab.value==='group'?props.convs.filter(c=>c.type==='GROUP'):props.convs
  return base.filter(c=>!c.readOnly&&(!k||String(c.remark||c.name).toLowerCase().includes(k)))
})
async function loadContacts(){try{const d:any=await api('get','/chat/contacts',undefined,{keyword:keyword.value||undefined,page:1,size:50});contacts.value=d.items}catch{}}
watch(()=>props.modelValue,v=>{if(v){picked.value=new Map();keyword.value='';tab.value='recent'}})
watch(tab,t=>{if(t==='contact')loadContacts()})
watch(keyword,()=>{if(tab.value==='contact'){if(timer)clearTimeout(timer);timer=setTimeout(loadContacts,300)}})
function key(kind:string,id:number){return kind+id}
function toggle(kind:'convId'|'userId',id:number,name:string){
  const k=key(kind,id),m=new Map(picked.value)
  if(m.has(k))m.delete(k);else{if(m.size>=9){ElMessage.warning('一次最多转发给 9 个对象');return}m.set(k,{[kind]:id,name})}
  picked.value=m
}
function on(kind:string,id:number){return picked.value.has(key(kind,id))}
function ok(){if(!picked.value.size){ElMessage.warning('请选择转发对象');return}emit('confirm',Array.from(picked.value.values()).map(({name,...rest}:any)=>rest))}
</script>
<template>
  <el-dialog :close-on-click-modal="false" :model-value="modelValue" :title="merge?`合并转发（${count} 条）`:`转发（${count} 条）`" width="460px" append-to-body @update:model-value="(v:boolean)=>emit('update:modelValue',v)">
    <el-radio-group v-model="tab" size="small" style="margin-bottom:10px"><el-radio-button value="recent">最近</el-radio-button><el-radio-button value="group">群组</el-radio-button><el-radio-button value="contact">联系人</el-radio-button></el-radio-group>
    <el-input v-model="keyword" clearable placeholder="搜索" style="margin-bottom:10px"/>
    <div class="fw-list">
      <template v-if="tab!=='contact'">
        <div v-for="c in list" :key="c.id" class="fw-item" :class="{on:on('convId',c.id)}" @click="toggle('convId',c.id,c.remark||c.name)"><el-avatar :size="32" class="avatar-gradient">{{String(c.remark||c.name||'?').slice(0,1)}}</el-avatar><span>{{c.remark||c.name}}</span><el-icon v-if="on('convId',c.id)" color="#536dfe"><Check/></el-icon></div>
        <div v-if="!list.length" class="form-tip" style="padding:20px;text-align:center">没有可转发的会话</div>
      </template>
      <template v-else>
        <div v-for="c in contacts" :key="c.id" class="fw-item" :class="{on:on('userId',c.id)}" @click="toggle('userId',c.id,c.name)"><el-avatar :size="32" class="avatar-gradient">{{String(c.name||'?').slice(0,1)}}</el-avatar><span>{{c.name}}<small class="form-tip"> {{c.dept_name||''}}</small></span><el-icon v-if="on('userId',c.id)" color="#536dfe"><Check/></el-icon></div>
        <div v-if="!contacts.length" class="form-tip" style="padding:20px;text-align:center">没有联系人</div>
      </template>
    </div>
    <div v-if="picked.size" class="form-tip" style="margin-top:8px">已选 {{picked.size}} 个：{{Array.from(picked.values()).map((x:any)=>x.name).join('、')}}</div>
    <template #footer><el-button @click="emit('update:modelValue',false)">取消</el-button><el-button type="primary" @click="ok">发送</el-button></template>
  </el-dialog>
</template>
<style>
.fw-list{max-height:340px;overflow:auto}.fw-item{display:flex;align-items:center;gap:10px;padding:8px 10px;border-radius:10px;cursor:pointer}.fw-item span{flex:1}.fw-item:hover{background:#f2f4ff}.fw-item.on{background:#e8ecff}
</style>
