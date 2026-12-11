<script setup lang="ts">
import { computed,ref,watch } from 'vue'
import { api,http } from '../../api/client'
import { ElMessage,ElMessageBox } from 'element-plus'
import BlobAvatar from './BlobAvatar.vue'
import { Mute,Microphone,MoreFilled,Search } from '@element-plus/icons-vue'

/** 「⋯」更多选项：成员、群公告、头像、备注、昵称、置顶、查找记录、清空记录、禁言。 */
const props=defineProps<{modelValue:boolean,conv:any,members:any[],info:any}>()
const emit=defineEmits<{(e:'update:modelValue',v:boolean):void,(e:'changed'):void,(e:'card',userId:number):void,(e:'cleared'):void,(e:'jump',id:number):void,(e:'copyfile',m:any):void}>()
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
async function mute(m:any,minutes=0){
  try{await api('post',`/chat/conversations/${props.conv.id}/mute`,{userId:m.id,on:!m.muted,minutes});m.muted=!m.muted;ElMessage.success(m.muted?`已禁言 ${m.name}`:`已解除 ${m.name} 的禁言`);emit('changed')}catch{}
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
const rctx=ref<any>(null),innerWidth=window.innerWidth,innerHeight=window.innerHeight
const allOpen=ref(false),memberKw=ref('')
function openAll(){memberKw.value='';allOpen.value=true}
const shownMembers=computed(()=>{const k=memberKw.value.trim().toLowerCase();return k?props.members.filter(m=>String(m.nickname||'').toLowerCase().includes(k)||String(m.name||'').toLowerCase().includes(k)):props.members})
function brief(m:any){return m.type==='TEXT'?m.content:m.type==='FILE'?'[文件] '+m.fileName:m.type==='LOCATION'?'[位置] '+m.locationName:''}
</script>
<template>
  <el-drawer :model-value="modelValue" title="聊天信息" size="360px" append-to-body @update:model-value="(v:boolean)=>emit('update:modelValue',v)">
    <template v-if="conv">
      <section v-if="isGroup" class="gp-sec">
        <div class="gp-row" style="margin-bottom:10px"><span class="gp-title" style="margin:0">群成员（{{members.length}}）</span><el-button text type="primary" size="small" @click="openAll">{{members.length>9?'全部成员':'成员管理'}} ›</el-button></div>
        <div class="gp-members">
          <div v-for="m in members.slice(0,9)" :key="m.id" class="gp-member" :class="{muted:m.muted}" @click="emit('card',m.id)">
            <div class="gp-av"><el-avatar :size="38" class="avatar-gradient">{{String(m.nickname||m.name||'?').slice(0,1)}}</el-avatar><span v-if="m.muted" class="gp-badge" title="禁言中"><el-icon><Mute/></el-icon></span><span v-else-if="m.leader" class="gp-badge gp-lead" title="负责人">长</span></div>
            <div class="gp-name">{{m.nickname||m.name}}</div>
          </div>
          <div v-if="members.length>9" class="gp-member gp-more" @click="openAll"><div class="gp-av"><span class="gp-more-dot"><el-icon><MoreFilled/></el-icon></span></div><div class="gp-name">更多 {{members.length-9}}</div></div>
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
  <el-dialog :close-on-click-modal="false" v-model="allOpen" :title="`全部成员（${members.length}）`" width="440px" append-to-body>
    <el-input v-model="memberKw" clearable placeholder="搜索成员" :prefix-icon="Search" style="margin-bottom:10px"/>
    <div class="gp-all">
      <div v-for="m in shownMembers" :key="m.id" class="gp-line" :class="{muted:m.muted}">
        <el-avatar :size="34" class="avatar-gradient" style="cursor:pointer" @click="emit('card',m.id)">{{String(m.nickname||m.name||'?').slice(0,1)}}</el-avatar>
        <div class="gp-line-name" @click="emit('card',m.id)">{{m.nickname||m.name}}<small v-if="m.nickname&&m.name!==m.nickname"> ({{m.name}})</small></div>
        <el-tag v-if="m.leader" size="small" type="warning" effect="light" round>负责人</el-tag><el-tag v-if="m.muted" size="small" type="danger" effect="light" round>禁言中{{m.muteUntil?'（至 '+String(m.muteUntil).replace('T',' ').slice(5,16)+'）':''}}</el-tag>
        <el-button v-if="m.canMute&&m.muted" type="success" plain round size="small" :icon="Microphone" @click="mute(m)">解除</el-button>
        <el-dropdown v-else-if="m.canMute" trigger="click" @command="(mins:number)=>mute(m,mins)"><el-button type="danger" plain round size="small" :icon="Mute">禁言</el-button><template #dropdown><el-dropdown-menu><el-dropdown-item :command="10">10 分钟</el-dropdown-item><el-dropdown-item :command="60">1 小时</el-dropdown-item><el-dropdown-item :command="1440">1 天</el-dropdown-item><el-dropdown-item :command="10080">7 天</el-dropdown-item><el-dropdown-item :command="0">永久（手动解除）</el-dropdown-item></el-dropdown-menu></template></el-dropdown>
      </div>
      <div v-if="!shownMembers.length" class="form-tip" style="text-align:center;padding:20px">没有匹配的成员</div>
    </div>
  </el-dialog>
  <el-dialog :close-on-click-modal="false" v-model="annOpen" title="编辑群公告" width="420px" append-to-body><el-input v-model="annText" type="textarea" :rows="6" maxlength="500" show-word-limit placeholder="留空并保存即可清除群公告"/><template #footer><el-button @click="annOpen=false">取消</el-button><el-button type="primary" @click="saveAnn">发布</el-button></template></el-dialog>
  <el-dialog :close-on-click-modal="false" v-model="searchOpen" title="查找聊天记录" width="480px" append-to-body>
    <el-input v-model="kw" clearable placeholder="输入关键字（文字内容或文件名）" @keyup.enter="search(1)"><template #append><el-button @click="search(1)">搜索</el-button></template></el-input>
    <div class="gp-results"><div v-for="m in results" :key="m.id" class="gp-result" title="单击跳转；右键更多" @click="emit('jump',m.id)" @contextmenu.prevent="rctx={x:$event.clientX,y:$event.clientY,m}"><b>{{m.senderName}}</b><span class="form-tip"> {{String(m.createdAt||'').replace('T',' ').slice(0,16)}}</span><div>{{brief(m)}}</div></div><div v-if="!results.length" class="form-tip" style="text-align:center;padding:24px">{{kw.trim()?'没有找到相关记录':'输入关键字后回车搜索'}}</div></div>
    <el-pagination v-if="total>20" :current-page="page" :page-size="20" :total="total" layout="prev, pager, next" small background style="margin-top:8px;justify-content:center" @current-change="search"/>
  </el-dialog>
  <Teleport to="body"><div v-if="rctx" class="gp-rmask" @click="rctx=null" @contextmenu.prevent="rctx=null"><div class="gp-rmenu" :style="{left:Math.min(rctx.x,innerWidth-170)+'px',top:Math.min(rctx.y,innerHeight-110)+'px'}" @click.stop><div class="gp-ritem" @click="emit('jump',rctx.m.id);rctx=null">📍 跳转到对应位置</div><div v-if="rctx.m.type==='FILE'||rctx.m.type==='IMAGE'" class="gp-ritem" @click="emit('copyfile',rctx.m);rctx=null">📋 复制文件</div></div></div></Teleport>
</template>
<style>
.gp-sec{padding:14px 0;border-bottom:1px solid rgba(124,145,194,.16)}.gp-title{font-size:13px;font-weight:700;margin-bottom:10px;display:block}
.gp-members{display:grid;grid-template-columns:repeat(5,1fr);gap:8px 4px}.gp-member{display:flex;flex-direction:column;align-items:center;gap:3px;padding:6px 2px;border-radius:10px;cursor:pointer;transition:background .15s}.gp-member:hover{background:rgba(83,109,254,.08)}.gp-av{position:relative;width:38px;height:38px}.gp-badge{position:absolute;right:-4px;bottom:-3px;width:16px;height:16px;border-radius:50%;background:#e5484d;color:#fff;font-size: 12px;display:grid;place-items:center;border:2px solid #fff;box-sizing:content-box}.gp-lead{background:#f0a020;font-size:9px;font-weight:700}.gp-more-dot{width:38px;height:38px;border-radius:50%;background:#eef1ff;color:#536dfe;display:grid;place-items:center;font-size:18px}.gp-more .gp-name{color:#536dfe}.gp-all{max-height:420px;overflow:auto}.gp-line{display:flex;align-items:center;gap:10px;padding:8px 6px;border-bottom:1px solid #eef1f8}.gp-line.muted{background:#fff7f7}.gp-line-name{flex:1;font-size:13px;cursor:pointer;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.gp-line-name small{color:#98a3bb}.gp-tags{display:flex;gap:4px;min-height:20px}.gp-mute-btn{padding:5px 14px!important;font-weight:600}.gp-name{font-size: 12px;max-width:58px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.gp-link{font-size: 12px;color:#dd6870;cursor:pointer}.gp-row{display:flex;align-items:center;justify-content:space-between;gap:10px}.gp-field{display:grid;gap:6px;margin-bottom:12px;font-size:13px}
.gp-rmask{position:fixed;inset:0;z-index:4000}.gp-rmenu{position:fixed;background:#fff;border-radius:10px;box-shadow:0 8px 28px rgba(30,40,90,.22);padding:6px;min-width:150px}.gp-ritem{padding:8px 12px;border-radius:6px;cursor:pointer;font-size:13px}.gp-ritem:hover{background:rgba(83,109,254,.1)}.gp-result{cursor:pointer}.gp-ann{margin-top:8px;white-space:pre-wrap;font-size:13px;line-height:1.7;color:#3b4763}.gp-results{max-height:360px;overflow:auto;margin-top:12px}.gp-result{padding:8px 4px;border-bottom:1px solid #eef1f8;font-size:13px;word-break:break-all}
</style>
