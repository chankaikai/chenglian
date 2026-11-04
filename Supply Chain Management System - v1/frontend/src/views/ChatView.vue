<script setup lang="ts">
import { computed,nextTick,onBeforeUnmount,onMounted,ref,watch } from 'vue'
import { api,http } from '../api/client'
import { useAuth } from '../stores/auth'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Search,Paperclip,Star,StarFilled,Document } from '@element-plus/icons-vue'
import ChatImage from '../components/ChatImage.vue'

const auth=useAuth()
const canSend=computed(()=>auth.hasPermission('chat:send')),canDownload=computed(()=>auth.hasPermission('chat:download')),canFav=computed(()=>auth.hasPermission('chat:favorite'))
const tab=ref<'msg'|'contacts'|'fav'>('msg')
const SIDE_MIN=150,SIDE_MAX=420
function savedWidth(){try{const v=Number(localStorage.getItem('scm_chat_side'));return v>=SIDE_MIN&&v<=SIDE_MAX?v:290}catch{return 290}}
const sideW=ref(savedWidth())
/** 拖动分隔条调整会话列表宽度；最窄只显示头像和部门名称，最宽 420。 */
function startResize(e:PointerEvent){
  const startX=e.clientX,startW=sideW.value,el=e.currentTarget as HTMLElement
  el.setPointerCapture(e.pointerId)
  const move=(ev:PointerEvent)=>{sideW.value=Math.max(SIDE_MIN,Math.min(SIDE_MAX,startW+ev.clientX-startX))}
  const up=()=>{el.removeEventListener('pointermove',move);el.removeEventListener('pointerup',up);try{localStorage.setItem('scm_chat_side',String(sideW.value))}catch{}}
  el.addEventListener('pointermove',move);el.addEventListener('pointerup',up)
}
const convs=ref<any[]>([]),activeId=ref<number|null>(null),messages=ref<any[]>([]),hasMore=ref(false),readOnly=ref(false),members=ref<any[]>([])
const text=ref(''),listEl=ref<HTMLElement>(),newCount=ref(0),dragging=ref(false),fileInput=ref<HTMLInputElement>()
const IMG_EXT=['jpg','jpeg','png','webp','gif'],FILE_EXT=['pdf','doc','docx','xls','xlsx','ppt','pptx','txt','zip']
const active=computed(()=>convs.value.find(c=>c.id===activeId.value))
const lastServerId=computed(()=>{let m=0;for(const x of messages.value)if(!x.localId&&x.id>m)m=x.id;return m})
const firstServerId=computed(()=>{for(const x of messages.value)if(!x.localId)return x.id as number;return 0})
let timer:any=null,busy=false,draftTimer:any=null,loadedDraftFor:number|null=null

function fmtTime(v:any){const s=String(v||'').replace('T',' ');return s.slice(11,16)}
function fmtFull(v:any){const d=String(v||'').replace('T',' ');const t=new Date(d.replace(/-/g,'/'));const today=new Date();const hm=d.slice(11,16);if(t.toDateString()===today.toDateString())return hm;return d.slice(5,10).replace('-','月')+'日 '+hm}
function ts(v:any){return new Date(String(v||'').replace('T',' ').replace(/-/g,'/')).getTime()}
function showDivider(i:number){if(i===0)return true;return ts(messages.value[i].createdAt)-ts(messages.value[i-1].createdAt)>5*60*1000}
function size(n:any){const v=Number(n)||0;return v>1048576?(v/1048576).toFixed(1)+' MB':Math.max(1,Math.round(v/1024))+' KB'}
function uid(){return (globalThis.crypto&&'randomUUID' in globalThis.crypto)?globalThis.crypto.randomUUID().replace(/-/g,''):Date.now().toString(36)+Math.random().toString(36).slice(2,12)}
function atBottom(){const e=listEl.value;return !e||e.scrollHeight-e.scrollTop-e.clientHeight<60}
async function toBottom(){await nextTick();const e=listEl.value;if(e)e.scrollTop=e.scrollHeight;newCount.value=0}

async function loadConvs(){try{const d:any=await api('get','/chat/conversations');convs.value=d.items;const total=d.items.reduce((s:number,c:any)=>s+(c.id===activeId.value?0:c.unread),0);window.dispatchEvent(new CustomEvent('scm-chat-unread',{detail:total}))}catch{}}
async function selectConv(id:number){
  await flushDraft()
  activeId.value=id;messages.value=[];hasMore.value=false;newCount.value=0
  try{
    const d:any=await api('get',`/chat/conversations/${id}/messages`,undefined,{limit:30});messages.value=d.items;hasMore.value=d.hasMore;readOnly.value=d.readOnly
    const dr:any=await api('get',`/chat/conversations/${id}/draft`);text.value=dr.content||'';loadedDraftFor=id
    const mm:any=await api('get',`/chat/conversations/${id}/members`);members.value=mm.items
  }catch{activeId.value=null;return}
  await toBottom();await markRead()
}
async function markRead(){if(!activeId.value||!lastServerId.value)return;try{await api('post',`/chat/conversations/${activeId.value}/read`,{lastId:lastServerId.value});const c=active.value;if(c)c.unread=0;await loadConvs()}catch{}}
async function loadOlder(){
  if(!activeId.value||!hasMore.value)return;const e=listEl.value,h=e?e.scrollHeight:0
  const d:any=await api('get',`/chat/conversations/${activeId.value}/messages`,undefined,{beforeId:firstServerId.value,limit:30})
  messages.value=[...d.items,...messages.value];hasMore.value=d.hasMore
  await nextTick();if(e)e.scrollTop=e.scrollHeight-h
}
/** 唯一的轮询入口：3 秒一次，只在本页面存在且页面可见时运行；增量按最后一条消息编号取。 */
async function tick(){
  if(busy||document.hidden)return;busy=true
  try{
    await loadConvs()
    if(activeId.value&&tab.value==='msg'){
      const id=activeId.value,stick=atBottom()
      const d:any=await api('get',`/chat/conversations/${id}/messages`,undefined,{afterId:lastServerId.value,from:firstServerId.value})
      if(id!==activeId.value)return
      readOnly.value=d.readOnly
      for(const c of d.changed||[]){const i=messages.value.findIndex(x=>!x.localId&&x.id===c.id);if(i>=0)messages.value[i]=c}
      const have=new Set(messages.value.map(x=>x.id))
      const fresh=d.items.filter((x:any)=>!have.has(x.id))
      if(fresh.length){
        // 自己刚发出的消息已经以“发送中”的形式在列表里，这里按 clientMsgId 去重由服务端保证，只需追加别人的
        messages.value=[...messages.value,...fresh]
        if(stick){await toBottom();await markRead()}else newCount.value+=fresh.filter((x:any)=>!x.mine).length
      }
    }
  }catch{}finally{busy=false}
}

// ---- 发送
async function sendText(){
  const t=text.value.trim();if(!t||!activeId.value||!canSend.value)return
  if(t.length>2000){ElMessage.warning('单条文字消息最多 2000 字');return}
  text.value='';queueDraft()
  await submit({localId:uid(),type:'TEXT',content:t,mine:true,status:'SENDING',createdAt:new Date().toISOString(),senderName:auth.user?.realName||''},activeId.value)
}
async function submit(m:any,convId:number){
  if(!messages.value.includes(m))messages.value.push(m)
  m.state='sending';await toBottom()
  try{
    let d:any
    if(m.file){const fd=new FormData();fd.append('clientMsgId',m.localId);fd.append('file',m.file);const r=await http.post(`/chat/conversations/${convId}/files`,fd,{timeout:120000});d=r.data.data}
    else d=await api('post',`/chat/conversations/${convId}/messages`,{clientMsgId:m.localId,content:m.content})
    const i=messages.value.indexOf(m);if(i>=0){if(messages.value.some(x=>!x.localId&&x.id===d.id))messages.value.splice(i,1);else messages.value[i]=d}
    await markRead()
  }catch{m.state='failed'}
}
function retry(m:any){if(activeId.value)submit(m,activeId.value)}
function queueFiles(files:FileList|File[]|null|undefined){
  if(!files||!activeId.value||!canSend.value||readOnly.value)return
  for(const f of Array.from(files)){
    const ext=(f.name.split('.').pop()||'').toLowerCase(),img=IMG_EXT.includes(ext)
    if(!img&&!FILE_EXT.includes(ext)){ElMessage.warning(`「${f.name}」类型不支持，仅支持图片和 pdf、Word、Excel、PowerPoint、txt、zip`);continue}
    if(img&&f.size>10*1024*1024){ElMessage.warning(`图片「${f.name}」超过 10MB`);continue}
    if(!img&&f.size>30*1024*1024){ElMessage.warning(`文件「${f.name}」超过 30MB`);continue}
    submit({localId:uid(),type:img?'IMAGE':'FILE',file:f,fileName:f.name,fileSize:f.size,mine:true,createdAt:new Date().toISOString(),senderName:auth.user?.realName||'',preview:img?URL.createObjectURL(f):''},activeId.value)
  }
}
function onPaste(e:ClipboardEvent){const fs=Array.from(e.clipboardData?.files||[]);if(fs.length){e.preventDefault();queueFiles(fs)}}
function onDrop(e:DragEvent){dragging.value=false;queueFiles(e.dataTransfer?.files)}
function onKey(e:KeyboardEvent){if(e.key==='Enter'&&!e.shiftKey&&!e.isComposing){e.preventDefault();sendText()}}

// ---- 草稿
function queueDraft(){if(draftTimer)clearTimeout(draftTimer);draftTimer=setTimeout(flushDraft,800)}
async function flushDraft(){if(draftTimer){clearTimeout(draftTimer);draftTimer=null}if(loadedDraftFor==null)return;try{await api('put',`/chat/conversations/${loadedDraftFor}/draft`,{content:text.value})}catch{}}
watch(text,()=>{if(loadedDraftFor===activeId.value)queueDraft()})

// ---- 消息操作
async function recall(m:any){try{await api('post',`/chat/messages/${m.id}/recall`);await tick()}catch{}}
async function favorite(m:any){try{await api('post',`/chat/messages/${m.id}/favorite`);m.favoriteId=-1;ElMessage.success('已收藏')}catch{}}
async function saveBlob(url:string,params:any,name:string){const r=await http.get(url,{params,responseType:'blob'});const u=URL.createObjectURL(r.data as Blob);const a=document.createElement('a');a.href=u;a.download=name;a.click();URL.revokeObjectURL(u)}
async function download(m:any){if(!canDownload.value){ElMessage.warning('当前账号没有下载文件的权限');return}try{await saveBlob(`/chat/messages/${m.id}/file`,{download:true},m.fileName||'file')}catch{}}
const preview=ref(''),previewOpen=ref(false)
async function openImage(id:number){try{const r=await http.get(`/chat/messages/${id}/file`,{responseType:'blob'});if(preview.value)URL.revokeObjectURL(preview.value);preview.value=URL.createObjectURL(r.data as Blob);previewOpen.value=true}catch{}}

// ---- 联系人
const contacts=ref<any[]>([]),cKeyword=ref(''),cTotal=ref(0),cPage=ref(1),profileOpen=ref(false),profile=ref<any>({}),fullPhone=ref('')
let cTimer:any=null
async function loadContacts(){const d:any=await api('get','/chat/contacts',undefined,{keyword:cKeyword.value||undefined,page:cPage.value,size:50});contacts.value=d.items;cTotal.value=d.total}
function onContactSearch(){if(cTimer)clearTimeout(cTimer);cTimer=setTimeout(()=>{cPage.value=1;loadContacts()},300)}
async function openContact(c:any){fullPhone.value='';profile.value=await api('get',`/chat/contacts/${c.id}`);profileOpen.value=true}
async function revealPhone(){try{const d:any=await api('post',`/chat/contacts/${profile.value.id}/reveal-phone`);fullPhone.value=d.phone||'（未填写）'}catch{}}
async function chatWith(id:number){try{const d:any=await api('post','/chat/direct',{userId:id});profileOpen.value=false;tab.value='msg';await loadConvs();await selectConv(d.id)}catch{}}

// ---- 收藏
const favs=ref<any[]>([]),fType=ref('ALL'),fKeyword=ref(''),fPage=ref(1),fTotal=ref(0)
let fTimer:any=null
async function loadFavs(){const d:any=await api('get','/chat/favorites',undefined,{type:fType.value,keyword:fKeyword.value||undefined,page:fPage.value,size:20});favs.value=d.items;fTotal.value=d.total}
function onFavSearch(){if(fTimer)clearTimeout(fTimer);fTimer=setTimeout(()=>{fPage.value=1;loadFavs()},300)}
async function unfav(f:any){try{await ElMessageBox.confirm('确定取消收藏？','取消收藏',{type:'warning'})}catch{return}try{await api('delete',`/chat/favorites/${f.id}`);await loadFavs()}catch{}}
async function downloadFav(f:any){if(!canDownload.value){ElMessage.warning('当前账号没有下载文件的权限');return}try{await saveBlob(`/chat/messages/${f.messageId}/file`,{download:true},f.title||'file')}catch{}}
async function viewFavImage(f:any){await openImage(f.messageId)}
const favTypes:Record<string,string>={ALL:'全部',TEXT:'文字',IMAGE:'图片',FILE:'文件',LOCATION:'位置'}

watch(tab,t=>{if(t==='contacts')loadContacts();if(t==='fav')loadFavs()})
onMounted(async()=>{await loadConvs();if(convs.value.length)await selectConv(convs.value[0].id);timer=setInterval(tick,3000)})
onBeforeUnmount(()=>{if(timer)clearInterval(timer);flushDraft();if(preview.value)URL.revokeObjectURL(preview.value)})
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>群组空间</h2><p>部门群随人员调动自动入群、退群；退出部门后看不到该群的消息和文件</p></div>
      <el-radio-group v-model="tab"><el-radio-button value="msg">消息</el-radio-button><el-radio-button value="contacts">联系人</el-radio-button><el-radio-button v-if="canFav" value="fav">收藏</el-radio-button></el-radio-group></div>

    <div v-show="tab==='msg'" class="section-card chat-shell" :class="{compact:sideW<235}" :style="{'--side-w':sideW+'px'}" @dragover.prevent="dragging=true" @dragleave.prevent="dragging=false" @drop.prevent="onDrop">
      <aside class="chat-side">
        <div v-if="!convs.length" class="empty-state"><b>还没有会话</b><span>加入部门后会自动进入部门群，也可以去联系人里发起私聊</span></div>
        <div v-for="c in convs" :key="c.id" class="chat-conv" :class="{on:c.id===activeId}" @click="selectConv(c.id)">
          <el-avatar :size="38" class="avatar-gradient">{{String(c.name||'?').slice(0,1)}}</el-avatar>
          <div class="chat-conv-main"><div class="chat-conv-top"><b>{{c.name}}</b><span class="form-tip">{{c.lastAt?fmtFull(c.lastAt):''}}</span></div><div class="chat-conv-last form-tip">{{c.lastText||'暂无消息'}}</div></div>
          <span v-if="c.unread&&c.id!==activeId" class="nav-count">{{c.unread>99?'99+':c.unread}}</span>
        </div>
      </aside>
      <div class="chat-resizer" title="拖动调整宽度" @pointerdown.prevent="startResize"></div>
      <section class="chat-main">
        <template v-if="active">
          <header class="chat-head"><b>{{active.name}}</b><span v-if="active.type==='GROUP'" class="form-tip">（{{active.memberCount}} 人）</span>
            <el-popover v-if="active.type==='GROUP'" trigger="click" :width="260"><template #reference><el-button text type="primary" size="small">群成员</el-button></template><div v-for="m in members" :key="m.id" style="padding:3px 0;font-size:13px">{{m.name}}<el-tag v-if="m.leader" size="small" style="margin-left:6px">负责人</el-tag><span class="form-tip"> {{m.job_title||''}}</span></div></el-popover></header>
          <div v-if="readOnly" class="chat-readonly">该会话当前是只读状态，可以查看历史消息，不能发送。</div>
          <div ref="listEl" class="chat-list" @scroll="atBottom()&&(newCount=0)">
            <div v-if="hasMore" style="text-align:center"><el-button text type="primary" size="small" @click="loadOlder">查看更早的消息</el-button></div>
            <template v-for="(m,i) in messages" :key="m.localId||m.id">
              <div v-if="showDivider(i)" class="chat-time">{{fmtFull(m.createdAt)}}</div>
              <div v-if="m.type==='SYSTEM'" class="chat-sys">{{m.content}}</div>
              <div v-else class="chat-row" :class="{mine:m.mine}">
                <el-avatar :size="34" class="avatar-gradient">{{String(m.senderName||'?').slice(0,1)}}</el-avatar>
                <div class="chat-body">
                  <div v-if="!m.mine" class="chat-name">{{m.senderName}}</div>
                  <div class="chat-bubble" :class="{mine:m.mine,gray:m.status==='RECALLED'||m.status==='UNAVAILABLE'}">
                    <template v-if="m.status==='RECALLED'||m.status==='UNAVAILABLE'"><span class="form-tip">{{m.content}}</span></template>
                    <template v-else-if="m.type==='TEXT'"><span class="chat-text">{{m.content}}</span></template>
                    <template v-else-if="m.type==='IMAGE'"><img v-if="m.localId" :src="m.preview" class="chat-img"/><ChatImage v-else :message-id="m.id" thumb :name="m.fileName" @open="openImage"/></template>
                    <template v-else-if="m.type==='FILE'"><div class="chat-file" @click="!m.localId&&download(m)"><el-icon :size="26"><Document/></el-icon><div><div class="chat-file-name">{{m.fileName}}</div><div class="form-tip">{{size(m.fileSize)}}<template v-if="!m.localId&&!canDownload"> · 无下载权限</template></div></div></div></template>
                    <template v-else-if="m.type==='LOCATION'"><div class="chat-file"><div><div class="chat-file-name">📍 {{m.locationName}}</div><div class="form-tip">{{m.address}}</div></div></div></template>
                  </div>
                  <div class="chat-meta form-tip">
                    <template v-if="m.localId"><span v-if="m.state==='failed'" style="color:#dd6870">发送失败 <a @click="retry(m)" style="cursor:pointer;color:#536dfe">重试</a></span><span v-else>发送中…</span></template>
                    <template v-else><span>{{fmtTime(m.createdAt)}}</span>
                      <a v-if="m.canRecall" @click="recall(m)">撤回</a>
                      <a v-if="canFav&&m.status==='NORMAL'&&m.type!=='SYSTEM'&&!m.favoriteId" @click="favorite(m)"><el-icon><Star/></el-icon>收藏</a>
                      <span v-else-if="m.favoriteId"><el-icon><StarFilled/></el-icon>已收藏</span></template>
                  </div>
                </div>
              </div>
            </template>
          </div>
          <div v-if="newCount" class="chat-new" @click="toBottom">{{newCount}} 条新消息</div>
          <footer v-if="canSend&&!readOnly" class="chat-input">
            <div class="chat-tools"><el-button text :icon="Paperclip" @click="fileInput?.click()">图片 / 文件</el-button><span class="form-tip">Enter 发送，Shift+Enter 换行；可粘贴或拖入文件。图片 ≤10MB，文件 ≤30MB</span></div>
            <input ref="fileInput" type="file" multiple hidden accept=".jpg,.jpeg,.png,.webp,.gif,.pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.txt,.zip" @change="(e:any)=>{queueFiles(e.target.files);e.target.value=''}"/>
            <div class="chat-box"><el-input v-model="text" type="textarea" :rows="2" maxlength="2000" show-word-limit resize="none" placeholder="输入消息" @keydown="onKey" @paste="onPaste"/><el-button type="primary" :disabled="!text.trim()" @click="sendText">发送</el-button></div>
          </footer>
          <footer v-else-if="!canSend" class="chat-readonly">当前账号没有发送消息的权限。</footer>
        </template>
        <div v-else class="empty-state" style="margin:auto"><b>选择一个会话</b><span>从左侧选择部门群或私聊</span></div>
        <div v-if="dragging&&canSend" class="chat-drop">松开鼠标发送文件</div>
      </section>
    </div>

    <div v-if="tab==='contacts'" class="section-card">
      <el-input v-model="cKeyword" clearable placeholder="按姓名或账号搜索" :prefix-icon="Search" style="max-width:320px;margin-bottom:14px" @input="onContactSearch"/>
      <el-table :data="contacts" class="glass-table" empty-text="暂无联系人" @row-click="openContact" style="cursor:pointer">
        <el-table-column prop="name" label="姓名" width="140"/><el-table-column prop="job_title" label="职位" width="160"/><el-table-column prop="dept_name" label="部门" min-width="200"/>
      </el-table>
      <el-pagination v-model:current-page="cPage" :page-size="50" :total="cTotal" layout="total, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="loadContacts"/>
    </div>

    <div v-if="tab==='fav'" class="section-card">
      <div style="display:flex;gap:10px;margin-bottom:14px;flex-wrap:wrap"><el-radio-group v-model="fType" @change="()=>{fPage=1;loadFavs()}"><el-radio-button v-for="(n,k) in favTypes" :key="k" :value="k">{{n}}</el-radio-button></el-radio-group><el-input v-model="fKeyword" clearable placeholder="按标题搜索" :prefix-icon="Search" style="width:240px" @input="onFavSearch"/></div>
      <el-table :data="favs" class="glass-table" empty-text="还没有收藏">
        <el-table-column label="类型" width="80"><template #default="{row}">{{favTypes[row.type]||row.type}}</template></el-table-column>
        <el-table-column label="内容" min-width="260"><template #default="{row}"><span style="white-space:pre-wrap">{{row.type==='TEXT'?row.content:row.title}}</span></template></el-table-column>
        <el-table-column prop="source" label="来源" min-width="160"/>
        <el-table-column label="收藏时间" width="150"><template #default="{row}">{{String(row.createdAt||'').replace('T',' ').slice(0,16)}}</template></el-table-column>
        <el-table-column label="操作" width="190"><template #default="{row}"><el-button v-if="row.type==='IMAGE'" text type="primary" @click="viewFavImage(row)">查看</el-button><el-button v-if="row.hasFile" text type="primary" @click="downloadFav(row)">下载</el-button><el-button text type="danger" @click="unfav(row)">取消收藏</el-button></template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="fPage" :page-size="20" :total="fTotal" layout="total, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="loadFavs"/>
    </div>

    <el-dialog v-model="profileOpen" title="联系人资料" width="420px">
      <el-descriptions :column="1" border>
        <el-descriptions-item label="姓名">{{profile.name}}</el-descriptions-item>
        <el-descriptions-item label="个人 ID">{{profile.publicId||'—'}}</el-descriptions-item>
        <el-descriptions-item label="职位">{{profile.jobTitle||'—'}}</el-descriptions-item>
        <el-descriptions-item label="部门"><el-tag v-for="d in profile.departments" :key="d.id" size="small" effect="plain" style="margin-right:4px">{{d.name}}</el-tag><span v-if="!profile.departments||!profile.departments.length">—</span></el-descriptions-item>
        <el-descriptions-item label="手机号">{{fullPhone||profile.phoneMasked||'—'}} <el-button v-if="profile.hasPhone&&!fullPhone" text type="primary" @click="revealPhone">查看完整手机号</el-button></el-descriptions-item>
      </el-descriptions>
      <p v-if="profile.hasPhone&&!fullPhone" class="form-tip">查看完整手机号会留下操作记录。</p>
      <template #footer><el-button v-if="canSend" type="primary" @click="chatWith(profile.id)">发消息</el-button></template>
    </el-dialog>
    <el-dialog v-model="previewOpen" width="min(92vw,900px)" title="图片预览"><div style="text-align:center"><img :src="preview" style="max-width:100%;max-height:70vh"/></div></el-dialog>
  </div>
</template>
<style>
.chat-shell{display:grid;grid-template-columns:var(--side-w,290px) minmax(0,1fr);grid-template-rows:minmax(0,1fr);gap:0;padding:0!important;height:calc(100dvh - 230px);min-height:480px;overflow:hidden;position:relative}
.chat-resizer{position:absolute;top:0;bottom:0;left:calc(var(--side-w,290px) - 3px);width:6px;cursor:col-resize;z-index:5;touch-action:none}.chat-resizer:hover,.chat-resizer:active{background:rgba(83,109,254,.28)}
.chat-shell.compact .chat-conv{padding:12px 10px;gap:8px}.chat-shell.compact .chat-conv-last,.chat-shell.compact .chat-conv-top span{display:none}
.chat-side{border-right:1px solid rgba(124,145,194,.16);overflow:auto;min-height:0}
.chat-conv{display:flex;gap:10px;align-items:center;padding:12px 14px;cursor:pointer;position:relative}
.chat-conv:hover,.chat-conv.on{background:rgba(99,119,255,.08)}
.chat-conv-main{min-width:0;flex:1}.chat-conv-top{display:flex;justify-content:space-between;gap:6px}.chat-conv-top b{font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.chat-conv-last{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.chat-main{display:flex;flex-direction:column;min-width:0;min-height:0;height:100%;position:relative;overflow:hidden}
.chat-head,.chat-readonly{flex:none}.chat-head{padding:12px 18px;border-bottom:1px solid rgba(124,145,194,.16);display:flex;align-items:center;gap:6px}
.chat-readonly{padding:8px 18px;background:#fff4df;color:#a8691a;font-size:12px}
.chat-list{flex:1 1 0;min-height:60px;overflow:auto;padding:14px 18px}
.chat-time{text-align:center;color:#a0a9bd;font-size:11px;margin:12px 0 8px}.chat-sys{text-align:center;color:#a0a9bd;font-size:11px;margin:8px 0}
.chat-row{display:flex;gap:8px;margin:10px 0;align-items:flex-start}.chat-row.mine{flex-direction:row-reverse}
.chat-body{max-width:68%;display:flex;flex-direction:column}.chat-row.mine .chat-body{align-items:flex-end}
.chat-name{font-size:11px;color:#8a95ad;margin-bottom:3px}
.chat-bubble{background:#D6EBFF;border-radius:10px;padding:8px 12px;font-size:14px;line-height:1.6;word-break:break-word;color:#18233f}
.chat-bubble.mine{background:#F2F3F5}.chat-bubble.gray{background:transparent;padding:4px 0}
.chat-text{white-space:pre-wrap}
.chat-img{max-width:240px;max-height:200px;border-radius:6px;display:block;cursor:zoom-in}.chat-img-ph{width:160px;height:100px;background:#e9edf7;color:#9aa5bf;display:grid;place-items:center;font-size:12px;cursor:default}
.chat-file{display:flex;gap:10px;align-items:center;cursor:pointer;min-width:180px}.chat-file-name{font-size:13px;font-weight:600;word-break:break-all}
.chat-meta{display:flex;gap:10px;margin-top:3px;align-items:center}.chat-meta a{cursor:pointer;color:#536dfe;display:inline-flex;align-items:center;gap:2px}
.chat-new{position:absolute;right:24px;bottom:150px;background:#536dfe;color:#fff;border-radius:16px;padding:5px 12px;font-size:12px;cursor:pointer;box-shadow:0 6px 16px #536dfe44}
.chat-input{flex:none;background:rgba(255,255,255,.92);border-top:1px solid rgba(124,145,194,.16);padding:8px 14px 12px}.chat-tools{display:flex;align-items:center;gap:10px;margin-bottom:4px;flex-wrap:wrap}
.chat-box{display:flex;gap:10px;align-items:flex-end}.chat-box .el-textarea{flex:1}
.chat-drop{position:absolute;inset:0;background:rgba(83,109,254,.12);border:2px dashed #536dfe;display:grid;place-items:center;font-size:16px;color:#536dfe;pointer-events:none}
@media(max-width:800px){.chat-resizer{display:none}.chat-shell{grid-template-columns:110px minmax(0,1fr)!important}.chat-conv-last,.chat-conv-top span{display:none}}
</style>
