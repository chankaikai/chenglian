<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Lock } from '@element-plus/icons-vue'
import { api } from '../api/client'
import { useAuth } from '../stores/auth'

const router=useRouter(),auth=useAuth(),oldPassword=ref(''),newPassword=ref(''),confirmPassword=ref(''),loading=ref(false)
async function save(){
  if(newPassword.value.length<8){ElMessage.warning('新密码至少需要 8 位');return}
  if(newPassword.value!==confirmPassword.value){ElMessage.warning('两次输入的新密码不一致');return}
  loading.value=true
  try{await api('post','/auth/change-password',{oldPassword:oldPassword.value,newPassword:newPassword.value});await auth.load();ElMessage.success('密码已更新');router.replace('/dashboard')}
  finally{loading.value=false}
}
</script>
<template><main class="login-page"><div class="ambient ambient-one"></div><div class="ambient ambient-two"></div><section class="change-card glass-panel"><div class="login-icon"><el-icon><Lock/></el-icon></div><h2>请先修改密码</h2><p>首次登录需要设置新的登录密码，至少 8 位。</p><el-form label-position="top" @submit.prevent="save"><el-form-item label="当前密码"><el-input v-model="oldPassword" type="password" show-password autocomplete="current-password"/></el-form-item><el-form-item label="新密码"><el-input v-model="newPassword" type="password" show-password autocomplete="new-password"/></el-form-item><el-form-item label="确认新密码"><el-input v-model="confirmPassword" type="password" show-password autocomplete="new-password" @keyup.enter="save"/></el-form-item><el-button type="primary" :loading="loading" class="login-submit" @click="save">保存并进入系统</el-button></el-form></section></main></template>
<style scoped>.change-card{width:min(440px,calc(100vw - 36px));margin:auto;padding:32px;border-radius:24px}.change-card h2{text-align:center;margin:9px 0}.change-card p{text-align:center;color:#8792ab;font-size:12px;margin:0 0 22px}.login-icon{display:grid;place-items:center}</style>
