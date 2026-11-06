<script setup lang="ts">
import { computed,ref,watch } from 'vue'
import { api } from '../../api/client'

/** 选择云上云里的目标文件夹（保存、复制、移动共用）。不选就是根目录「全部文件」。 */
const props=defineProps<{modelValue:boolean,title:string,confirmText?:string,excludeIds?:number[]}>()
const emit=defineEmits<{(e:'update:modelValue',v:boolean):void,(e:'confirm',folderId:number|null):void}>()
const flat=ref<any[]>([]),current=ref<number|null>(null),loading=ref(false)
async function load(){loading.value=true;try{const d:any=await api('get','/cloud/folders');flat.value=d.items}catch{}finally{loading.value=false}}
watch(()=>props.modelValue,v=>{if(v){current.value=null;load()}})
const excluded=computed(()=>{
  const ex=new Set<number>(props.excludeIds||[]),kids=new Map<number,number[]>()
  for(const f of flat.value)if(f.parentId!=null){const a=kids.get(f.parentId)||[];a.push(f.id);kids.set(f.parentId,a)}
  const q=[...ex];while(q.length){const c=q.pop() as number;for(const k of kids.get(c)||[])if(!ex.has(k)){ex.add(k);q.push(k)}}
  return ex
})
const tree=computed(()=>{
  const nodes=new Map<number,any>()
  for(const f of flat.value)if(!excluded.value.has(f.id))nodes.set(f.id,{id:f.id,label:f.name,children:[]})
  const roots:any[]=[]
  for(const f of flat.value){const n=nodes.get(f.id);if(!n)continue;const p=f.parentId==null?null:nodes.get(f.parentId);if(p)p.children.push(n);else if(f.parentId==null)roots.push(n)}
  return [{id:0,label:'全部文件（根目录）',children:roots}]
})
</script>
<template>
  <el-dialog :model-value="modelValue" :title="title" width="420px" append-to-body @update:model-value="(v:boolean)=>emit('update:modelValue',v)">
    <div v-loading="loading" class="cs-tree"><el-tree :data="tree" node-key="id" default-expand-all highlight-current :expand-on-click-node="false" @node-click="(d:any)=>current=d.id===0?null:d.id"/></div>
    <template #footer><el-button @click="emit('update:modelValue',false)">取消</el-button><el-button type="primary" @click="emit('confirm',current)">{{confirmText||'确定'}}</el-button></template>
  </el-dialog>
</template>
<style>.cs-tree{max-height:340px;overflow:auto;min-height:120px}</style>
