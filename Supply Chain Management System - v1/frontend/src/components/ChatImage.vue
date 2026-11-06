<script setup lang="ts">
import { onBeforeUnmount,ref,watch } from 'vue'
import { http } from '../api/client'
const props=defineProps<{messageId:number,thumb?:boolean,name?:string}>()
const emit=defineEmits<{(e:'open',id:number):void}>()
const src=ref(''),failed=ref(false)
async function load(){failed.value=false;try{const r=await http.get(`/chat/messages/${props.messageId}/file`,{params:{thumb:props.thumb?true:false},responseType:'blob'});if(src.value)URL.revokeObjectURL(src.value);src.value=URL.createObjectURL(r.data as Blob)}catch{failed.value=true}}
watch(()=>props.messageId,load,{immediate:true})
onBeforeUnmount(()=>{if(src.value)URL.revokeObjectURL(src.value)})
</script>
<template>
  <img v-if="src" :src="src" :alt="name||'图片'" class="chat-img" @click="emit('open',messageId)"/>
  <div v-else class="chat-img chat-img-ph">{{failed?'图片不可用':'加载中…'}}</div>
</template>
