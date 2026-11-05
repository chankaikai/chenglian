<script setup lang="ts">
import { onBeforeUnmount,onMounted,ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api/client'
import { useAuth } from '../stores/auth'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Bell,Check,CircleCheck as CheckCheck,Message as Inbox,Delete,Refresh } from '@element-plus/icons-vue'
const router=useRouter(),auth=useAuth(),rows=ref<any[]>([]),unread=ref(0),loading=ref(false)
const emit=defineEmits<{(e:'refresh-notifications'):void}>()
async function load(){loading.value=true;try{const d:any=await api('get','/notifications');rows.value=d.items;unread.value=d.unread;emit('refresh-notifications')}finally{loading.value=false}}
async function read(row:any){await api('post',`/notifications/${row.id}/read`);row.is_read=1;unread.value=Math.max(0,unread.value-1);emit('refresh-notifications')}
async function markUnread(row:any){if(row.is_read)await api('post',`/notifications/${row.id}/unread`);row.is_read=0;unread.value+=1;emit('refresh-notifications')}
async function readAll(){await api('post','/notifications/read-all');rows.value.forEach(x=>x.is_read=1);unread.value=0;emit('refresh-notifications');ElMessage.success('全部通知已标记为已读')}
async function clearOne(row:any){try{await ElMessageBox.confirm('确认清除这条通知？','清除通知',{type:'warning'});await api('delete',`/notifications/${row.id}`);rows.value=rows.value.filter(x=>x.id!==row.id);if(!row.is_read)unread.value=Math.max(0,unread.value-1);emit('refresh-notifications')}catch{}}
async function clearAll(){try{await ElMessageBox.confirm('确认清除全部通知？此操作不可恢复。','清除通知',{type:'warning'});await api('delete','/notifications');rows.value=[];unread.value=0;emit('refresh-notifications');ElMessage.success('通知已清除')}catch{}}
async function openNotification(row:any){if(!row.is_read&&auth.hasPermission('notification:read'))await read(row);if(row.type==='APPROVAL'){router.push('/approvals');return}if(row.type==='MASTER_CHANGE'){router.push('/change-requests');return}if(row.ref_id){try{const order:any=await api('get',`/orders/${row.ref_id}`);router.push(order.order_type==='PURCHASE'?'/purchase':'/sales');return}catch{}}router.push('/notifications')}
function onBadges(e:Event){const d=(e as CustomEvent).detail;if(d.prev&&d.notifications>d.prev.notifications)load()}
onMounted(()=>{load();window.addEventListener('scm-badges',onBadges)});onBeforeUnmount(()=>window.removeEventListener('scm-badges',onBadges))
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>通知中心</h2><p>{{unread?'您有 '+unread+' 条未读通知':'所有通知均已读'}}</p></div><div class="notification-tools"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button><el-button :disabled="!unread||!auth.hasPermission('notification:read')" @click="readAll"><el-icon><CheckCheck/></el-icon>全部已读</el-button><el-button v-if="rows.length&&auth.hasPermission('notification:read')" type="danger" plain @click="clearAll"><el-icon><Delete/></el-icon>清除全部</el-button></div></div>
    <div v-loading="loading" class="notification-stack">
      <article v-for="n in rows" :key="n.id" class="notification-card section-card" :class="{unread:!n.is_read}" @click="openNotification(n)">
        <div class="notification-icon"><el-icon><Bell/></el-icon></div>
        <div class="notification-body"><div class="notification-title"><b>{{n.title}}</b><el-tag v-if="!n.is_read" size="small" type="primary" effect="light" round>未读</el-tag><span>{{String(n.created_at||'').replace('T',' ').slice(0,16)}}</span></div><p>{{n.content}}</p><div class="notification-type">{{n.type==='APPROVAL'?'审批提醒':n.type==='ORDER'?'订单动态':'系统通知'}}</div></div>
        <div v-if="auth.hasPermission('notification:read')" class="notification-actions">
          <el-button v-if="!n.is_read" text type="primary" @click.stop="read(n)"><el-icon><Check/></el-icon>标记已读</el-button>
          <el-button v-else text type="info" @click.stop="markUnread(n)">标记未读</el-button>
          <el-button text type="danger" @click.stop="clearOne(n)"><el-icon><Delete/></el-icon>清除</el-button>
        </div>
      </article>
      <div v-if="!rows.length&&!loading" class="section-card empty-state"><el-icon style="font-size:32px"><Inbox/></el-icon><b>收件箱很安静</b><span>订单提交和审批结果会通过通知提醒您</span></div>
    </div>
  </div>
</template>
<style scoped>.notification-stack{display:grid;gap:11px}.notification-tools,.notification-actions{display:flex;align-items:center;gap:4px;flex-wrap:wrap}.notification-card{display:flex;align-items:flex-start;gap:14px;padding:18px 20px;border-radius:18px}.notification-card.unread{background:rgba(255,255,255,.82);border-color:#dfe5ff}.notification-icon{width:37px;height:37px;border-radius:13px;background:#eef0ff;color:#7281f8;display:grid;place-items:center;flex:none}.notification-body{flex:1;min-width:0}.notification-title{display:flex;align-items:center;gap:9px}.notification-title b{font-size:13px}.notification-title span{margin-left:auto;color:#a1abc0;font-size:10px}.notification-body p{margin:7px 0;color:#77829d;font-size:12px}.notification-type{font-size:10px;color:#9ba6bd}@media(max-width:700px){.notification-tools{flex-wrap:wrap}.notification-card{padding:13px;gap:9px;flex-wrap:wrap}.notification-actions{width:100%;padding-left:46px}.notification-title{flex-wrap:wrap}.notification-title span{width:100%;margin:0}}</style>
