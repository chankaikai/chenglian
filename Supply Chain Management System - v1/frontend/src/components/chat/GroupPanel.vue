<script setup lang="ts">
import { computed,ref,watch } from 'vue'
import { api,http } from '../../api/client'
import { ElMessage,ElMessageBox } from 'element-plus'
import BlobAvatar from './BlobAvatar.vue'
import { Mute,Microphone } from '@element-plus/icons-vue'

/** 「⋯」更多选项：成员、群公告、头像、备注、昵称、置顶、查找记录、清空记录、禁言。 */
const props=defineProps<{modelValue:boolean,conv:any,members:any[],info:any}>()
const emit=defineEmits<{(e:'update:modelValue',v:boolean):void,(e:'changed'):void,(e:'card',userId:number):void,(e:'cleared'):void}>()
const isGroup=computed(()=>props.conv?.type==='GROUP')
const remark=ref(''),nickname=ref(''),annOpen=ref(false),annText=ref(''),searchOpen=ref(false),kw=ref(''),results=ref<any[]>([]),total=ref(0),page=ref(1),fileEl=ref<HTMLInputElement>(),avatarVer=ref(0)
watch(()=>[props.modelValue,props.info],()=>{if(props.info){remark.value=props.info.remark||'';nickname.value=props.info.nickname||''}},{immediate:true})
async function save(body:any){try{await api('put',`/chat/conversations/${props.conv.id}/settings`,body);emit('changed')}catch{}}
async function setPinned(v:any){await save({pinned:!!v})}
function openAnn(){annText.value=props.info?.announcement||'';annOpen.value=true}
async function saveAnn(){try{await api('put',`/chat/conversations/${props.conv.id}/announcement`,{content:annText.value});annOpen.value=false;emit('changed');ElMessage.success('群公告已更新')}catch{}}
async function onAvatar(e:Event){
  const f=(e.target as HTMLInputElement).files?.[0];(e.target as HTMLInputElement).value='';if(!f)return
  const fd=new FormData();fd.append('file',f)
  try{await http.post(`/chat/conversations/${props.conv.id}/avatar`,fd);avatarVer.value++;emit('changed');ElMessage.success('群头像已更新')}catch{}
}
async function mute(m:any){
  try{await api('post',`/chat/conversations/${props.conv.id}/mute`,{userId:m.id,on:!m.muted});m.muted=!m.muted;ElMessage.success(m.muted?`已禁言 ${m.name}`:`已解除 ${m.name} 的禁言`);emit('changed')}catch{}
}
async function search(p=1){
  if(!kw.value.trim()){results.value=[];total.value=0;return}
  try{const d:any=await api('get',`/chat/conversations/${props.conv.id}/search`,undefined,{keyword:kw.value.trim(),page:p,size:20});results.value=d.items;total.value=d.total;page.value=p}catch{}
}
async function clearAll(){
  let alsoCloud=false
  try{await ElMessageBox.confirm('清空后，你将看不到这个会话里现有的聊天记录（对方不受影响）。如果你之前把这个聊天里的文件存进了云上云，可以选择一并删除。','清空聊天记录',{type:'warning',distinguishCancelAndClose:true,confirmButtonText:'仅清空聊天记录',cancelButtonText:'同时删除云上云里来自该聊天的文件'})}
  catch(a:any){if(a==='cancel')alsoCloud=true;else return}
  try{const d:any=await api('post',`/chat/conversations/${props.conv.id}/clear`,{alsoCloud});ElMessage.success(alsoCloud?`已清空，并删除了云上云里的 ${d.cloudDeleted||0} 个文件`:'已清空');emit('cleared');emit('update:modelValue',false)}catch{}
}
function brief(m:any){return m.type==='TEXT'?m.content:m.type==='FILE'?'[文件] '+m.fileName:m.type==='LOCATION'?'[位置] '+m.locationName:''}
</script>
<template>
  <el-drawer :model-value="modelValue" title="聊天信息" size="360px" append-to-body @update:model-value="(v:boolean)=>emit('update:modelValue',v)">
    <template v-if="conv">
      <section v-if="isGroup" class="gp-sec">
        <div class="gp-title">群成员（{{members.length}}）</div>
        <div class="gp-members">
          <div v-for="m in members" :key="m.id" class="gp-member" :class="{muted:m.muted}">
            <div @click="emit('card',m.id)" style="cursor:pointer;text-align:center"><el-avatar :size="46" class="avatar-gradient">{{String(m.nickname||m.name||'?').slice(0,1)}}</el-avatar><div class="gp-name">{{m.nickname||m.name}}</div></div>
            <div class="gp-tags"><el-tag v-if="m.leader" size="small" type="warning" effect="light" round>负责人</el-tag><el-tag v-if="m.muted" size="small" type="danger" effect="dark" round>禁言中</el-tag></div>
            <el-button v-if="m.canMute" class="gp-mute-btn" :type="m.muted?'success':'danger'" :plain="!m.muted" round size="small" :icon="m.muted?Microphone:Mute" @click="mute(m)">{{m.muted?'解除禁言':'禁言'}}</el-button>
          </div>
        </div>
      </section>
      <section v-else class="gp-sec"><div class="gp-title">私聊对象</div><div class="gp-member" style="display:inline-flex;min-width:120px"><div @click="emit('card',conv.otherId)" style="cursor:pointer;text-align:center"><el-avatar :size="42" class="avatar-gradient">{{String(conv.name||'?').slice(0,1)}}</el-avatar><div class="gp-name">{{conv.name}}</div></div></div></section>

      <section v-if="isGroup" class="gp-sec">
        <div class="gp-row"><span class="gp-title" style="margin:0">群头像</span><span style="display:flex;align-items:center;gap:10px"><BlobAvatar :url="conv.avatarFileId?`/chat/conversations/${conv.id}/avatar`:''" :size="36" :text="String(conv.name||'?').slice(0,1)" :version="avatarVer+'-'+conv.avatarFileId"/><el-button v-if="info?.canManage" size="small" @click="fileEl?.click()">更换</el-button></span></div>
        <input ref="fileEl" type="file" hidden accept=".jpg,.jpeg,.png,.webp,.gif" @change="onAvatar"/>
        <div v-if="!info?.canManage" class="form-tip">只有管理员或经理可以更换群头像</div>
      </section>
      <section v-if="isGroup" class="gp-sec">
        <div class="gp-row"><span class="gp-title" style="margin:0">群公告</span><el-button v-if="info?.canManage" size="small" @click="openAnn">编辑</el-button></div>
        <div class="gp-ann">{{info?.announcement||'暂无群公告'}}</div><div v-if="info?.announcementBy" class="form-tip">{{info.announcementBy}} · {{String(info.announcementAt||'').replace('T',' ').slice(0,16)}}</div>
      </section>
      <section class="gp-sec">
        <div v-if="isGroup" class="gp-field"><span>群备注</span><el-input v-model="remark" maxlength="50" placeholder="仅自己可见，用来区分群" @change="save({remark})"/></div>
        <div v-if="isGroup" class="gp-field"><span>我在本群的昵称</span><el-input v-model="nickname" maxlength="30" placeholder="不填则显示姓名" @change="save({nickname})"/></div>
        <div class="gp-row"><span>置顶聊天</span><el-switch :model-value="!!info?.pinned" @change="setPinned"/></div>
      </section>
      <section class="gp-sec">
        <el-button style="width:100%" @click="searchOpen=true;kw='';results=[];total=0">查找聊天记录</el-button>
        <el-button type="danger" plain style="width:100%;margin:10px 0 0" @click="clearAll">清空聊天记录</el-button>
      </section>
    </template>
  </el-drawer>
  <el-dialog v-model="annOpen" title="编辑群公告" width="420px" append-to-body><el-input v-model="annText" type="textarea" :rows="6" maxlength="500" show-word-limit placeholder="留空并保存即可清除群公告"/><template #footer><el-button @click="annOpen=false">取消</el-button><el-button type="primary" @click="saveAnn">发布</el-button></template></el-dialog>
  <el-dialog v-model="searchOpen" title="查找聊天记录" width="480px" append-to-body>
    <el-input v-model="kw" clearable placeholder="输入关键字（文字内容或文件名）" @keyup.enter="search(1)"><template #append><el-button @click="search(1)">搜索</el-button></template></el-input>
    <div class="gp-results"><div v-for="m in results" :key="m.id" class="gp-result"><b>{{m.senderName}}</b><span class="form-tip"> {{String(m.createdAt||'').replace('T',' ').slice(0,16)}}</span><div>{{brief(m)}}</div></div><div v-if="!results.length" class="form-tip" style="text-align:center;padding:24px">{{kw.trim()?'没有找到相关记录':'输入关键字后回车搜索'}}</div></div>
    <el-pagination v-if="total>20" :current-page="page" :page-size="20" :total="total" layout="prev, pager, next" small background style="margin-top:8px;justify-content:center" @current-change="search"/>
  </el-dialog>
</template>
<style>
.gp-sec{padding:14px 0;border-bottom:1px solid rgba(124,145,194,.16)}.gp-title{font-size:13px;font-weight:700;margin-bottom:10px;display:block}
.gp-members{display:grid;grid-template-columns:repeat(2,1fr);gap:10px}.gp-member{display:flex;flex-direction:column;align-items:center;gap:6px;padding:12px 6px;border-radius:14px;background:rgba(244,246,255,.8);border:1px solid rgba(124,145,194,.16)}.gp-member.muted{background:#fff3f3;border-color:#f3c3c3}.gp-tags{display:flex;gap:4px;min-height:20px}.gp-mute-btn{padding:5px 14px!important;font-weight:600}.gp-name{font-size:12px;margin-top:3px;max-width:110px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.gp-link{font-size:11px;color:#dd6870;cursor:pointer}.gp-row{display:flex;align-items:center;justify-content:space-between;gap:10px}.gp-field{display:grid;gap:6px;margin-bottom:12px;font-size:13px}
.gp-ann{margin-top:8px;white-space:pre-wrap;font-size:13px;line-height:1.7;color:#3b4763}.gp-results{max-height:360px;overflow:auto;margin-top:12px}.gp-result{padding:8px 4px;border-bottom:1px solid #eef1f8;font-size:13px;word-break:break-all}
</style>
