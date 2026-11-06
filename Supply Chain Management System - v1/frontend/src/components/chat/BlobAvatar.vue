<script setup lang="ts">
import { onBeforeUnmount,ref,watch } from 'vue'
import { http } from '../../api/client'
/** 通过带登录凭证的请求加载群头像（图片接口需要鉴权，不能直接用 img src）。 */
const props=defineProps<{url:string,size:number,text:string,version?:any}>()
const src=ref('')
async function load(){
  if(src.value){URL.revokeObjectURL(src.value);src.value=''}
  if(!props.url)return
  try{const r=await http.get(props.url,{responseType:'blob'});src.value=URL.createObjectURL(r.data as Blob)}catch{src.value=''}
}
watch(()=>[props.url,props.version],load,{immediate:true})
onBeforeUnmount(()=>{if(src.value)URL.revokeObjectURL(src.value)})
</script>
<template><el-avatar :size="size" :src="src||undefined" class="avatar-gradient">{{text}}</el-avatar></template>
