<script setup lang="ts">
import { ref,watch,computed } from 'vue'
import { http } from '../api/client'
import { ElMessage } from 'element-plus'

/** 通用 Excel 导入对话框：下载模板 → 选择文件 → 整体校验 → 导入。 */
const props=defineProps<{modelValue:boolean,module:string,label:string}>()
const emit=defineEmits<{(e:'update:modelValue',v:boolean):void,(e:'imported'):void}>()
const file=ref<File|null>(null),result=ref<any>(null),busy=ref(false),input=ref<HTMLInputElement>()
watch(()=>props.modelValue,v=>{if(v){file.value=null;result.value=null}})
const step=computed(()=>result.value?3:file.value?2:1)
async function template(){try{const r=await http.get(`/master/${props.module}/import/template`,{responseType:'blob'});const u=URL.createObjectURL(r.data as Blob);const a=document.createElement('a');a.href=u;a.download=`${props.label}导入模板.xlsx`;a.click();URL.revokeObjectURL(u)}catch{}}
function pick(e:Event){const f=(e.target as HTMLInputElement).files?.[0];(e.target as HTMLInputElement).value='';if(f){file.value=f;result.value=null}}
async function run(){
  if(!file.value){ElMessage.warning('请先选择填写好的模板文件');return}
  const fd=new FormData();fd.append('file',file.value);busy.value=true
  try{const r=await http.post(`/master/${props.module}/import`,fd,{timeout:120000});result.value=r.data.data;if(result.value.success){ElMessage.success(`导入成功，共 ${result.value.imported} 条`);emit('imported')}}catch{}finally{busy.value=false}
}
</script>
<template>
  <el-dialog :model-value="modelValue" :title="`批量导入${label}`" width="720px" :close-on-click-modal="false" append-to-body @update:model-value="(v:boolean)=>emit('update:modelValue',v)">
    <el-steps :active="step" finish-status="success" simple style="margin-bottom:16px"><el-step title="下载模板"/><el-step title="选择文件"/><el-step title="校验并导入"/></el-steps>
    <p class="form-tip">请每次下载最新模板：「所属部门」下拉内容在下载时实时生成。有任何一行不合格，整份文件都不会导入。导入的资料只有所属部门（一级部门及其下级）的人能看到，管理员可以导入“公共”资料供所有部门使用。</p>
    <div style="display:flex;gap:10px;align-items:center;margin:12px 0;flex-wrap:wrap"><el-button type="primary" plain @click="template">下载最新模板</el-button><el-button @click="input?.click()">选择填写好的文件</el-button><span class="form-tip">{{file?file.name:'尚未选择文件'}}</span><input ref="input" type="file" accept=".xlsx" hidden @change="pick"/></div>
    <div v-if="result&&result.success" class="imp-ok">导入成功：共读取 {{result.total}} 行，成功导入 {{result.imported}} 条{{label}}资料。</div>
    <template v-if="result&&!result.success"><div class="imp-fail">校验未通过：共 {{result.total}} 行数据，发现 {{result.errorCount}} 处问题，本次没有导入任何数据。请按下表修改后重新选择文件。</div>
      <el-table :data="result.errors" size="small" border max-height="300"><el-table-column prop="row" label="行" width="70"/><el-table-column prop="column" label="列" width="170"/><el-table-column prop="message" label="问题"/></el-table></template>
    <template #footer><el-button @click="emit('update:modelValue',false)">关闭</el-button><el-button type="primary" :loading="busy" :disabled="!file||(result&&result.success)" @click="run">校验并导入</el-button></template>
  </el-dialog>
</template>
<style>
.imp-ok{padding:10px 14px;border-radius:10px;background:#eefaf1;color:#2a8a4a;font-size:13px}.imp-fail{padding:10px 14px;border-radius:10px;background:#fff3f3;color:#c0392b;font-size:13px;margin-bottom:10px}
</style>
