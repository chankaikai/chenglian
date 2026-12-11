<script setup lang="ts">
import { computed,nextTick,onBeforeUnmount,onMounted,ref,watch } from 'vue'
import { api,http } from '../api/client'
import { useAuth } from '../stores/auth.js'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Search,Paperclip,Star,StarFilled,MoreFilled,Setting,Bell,Location,Picture,Close } from '@element-plus/icons-vue'
import ChatImage from '../components/ChatImage.vue'
import BlobAvatar from '../components/chat/BlobAvatar.vue'
import FilePreview from '../components/chat/FilePreview.vue'
import MapDialog from '../components/chat/MapDialog.vue'
import ForwardDialog from '../components/chat/ForwardDialog.vue'
import GroupPanel from '../components/chat/GroupPanel.vue'
import CloudSaveDialog from '../components/chat/CloudSaveDialog.vue'
import StickerTile from '../components/chat/StickerTile.vue'
import { EMOJI_GROUPS,STICKER_PACKS } from '../utils/stickers'
import { extOf,fileBadge,previewKind } from '../utils/fileKind'

const auth=useAuth()
const canSend=computed(()=>true),canDownload=computed(()=>true),canFav=computed(()=>true),canCloud=computed(()=>true)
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
const convs=ref<any[]>([]),activeId=ref<number|null>(null),messages=ref<any[]>([]),hasMore=ref(false),readOnly=ref(false),members=ref<any[]>([]),info=ref<any>(null)
const text=ref(''),listEl=ref<HTMLElement>(),newCount=ref(0),dragging=ref(false),fileInput=ref<HTMLInputElement>(),inputEl=ref<any>()
const IMG_EXT=['jpg','jpeg','png','webp','gif'],FILE_EXT=['pdf','doc','docx','xls','xlsx','ppt','pptx','txt','md','zip','mp4','webm','mp3','wav','m4a','ogg']
const ACCEPT=[...IMG_EXT,...FILE_EXT].map(e=>'.'+e).join(',')
const active=computed(()=>convs.value.find(c=>c.id===activeId.value))
const displayName=(c:any)=>c?(c.remark||c.name):''
const muted=computed(()=>!!info.value?.muted)
const lastServerId=computed(()=>{let m=0;for(const x of messages.value)if(!x.localId&&x.id>m)m=x.id;return m})
const firstServerId=computed(()=>{for(const x of messages.value)if(!x.localId)return x.id as number;return 0})
let timer:any=null,busy=false,draftTimer:any=null,loadedDraftFor:number|null=null

function fmtTime(v:any){const s=String(v||'').replace('T',' ');return s.slice(11,16)}
function fmtFull(v:any){const d=String(v||'').replace('T',' ');const t=new Date(d.replace(/-/g,'/'));const today=new Date();const hm=d.slice(11,16);if(t.toDateString()===today.toDateString())return hm;return d.slice(5,10).replace('-','月')+'日 '+hm}
function fmtDate(v:any){return String(v||'').replace('T',' ').slice(0,16)}
function ts(v:any){return new Date(String(v||'').replace('T',' ').replace(/-/g,'/')).getTime()}
function showDivider(i:number){if(i===0)return true;return ts(messages.value[i].createdAt)-ts(messages.value[i-1].createdAt)>5*60*1000}
function size(n:any){const v=Number(n)||0;return v>1048576?(v/1048576).toFixed(1)+' MB':Math.max(1,Math.round(v/1024))+' KB'}
function uid(){return (globalThis.crypto&&'randomUUID' in globalThis.crypto)?globalThis.crypto.randomUUID().replace(/-/g,''):Date.now().toString(36)+Math.random().toString(36).slice(2,12)}
function atBottom(){const e=listEl.value;return !e||e.scrollHeight-e.scrollTop-e.clientHeight<60}
async function toBottom(){await nextTick();const e=listEl.value;if(e)e.scrollTop=e.scrollHeight;newCount.value=0}
function brief(m:any){return m.type==='TEXT'?String(m.content||'').slice(0,60):m.type==='IMAGE'?'[图片]':m.type==='STICKER'?'[表情包]':m.type==='FILE'?'[文件] '+(m.fileName||''):m.type==='LOCATION'?'[位置] '+(m.locationName||''):m.type==='RECORD'?'[聊天记录] '+(m.recordTitle||''):''}

async function loadConvs(){try{const d:any=await api('get','/chat/conversations');convs.value=d.items;const total=d.items.reduce((s:number,c:any)=>s+(c.id===activeId.value?0:c.unread),0);window.dispatchEvent(new CustomEvent('scm-chat-unread',{detail:total}))}catch{}}
/** 群公告、禁言状态、成员、头像：进入会话时和收到系统消息时刷新。 */
async function loadInfo(id:number,popup=false){
  try{
    const [i,mm]:any[]=await Promise.all([api('get',`/chat/conversations/${id}/info`),api('get',`/chat/conversations/${id}/members`)])
    if(id!==activeId.value)return
    info.value=i;members.value=mm.items
    if(popup&&i.announcementUnseen){annPopup.value=true}
  }catch{}
}
const showList=ref(typeof window!=='undefined'&&window.innerWidth<=760)
async function selectConv(id:number){
  showList.value=false
  await flushDraft();exitSelect();quote.value=null
  activeId.value=id;messages.value=[];hasMore.value=false;newCount.value=0;info.value=null;members.value=[]
  try{
    const d:any=await api('get',`/chat/conversations/${id}/messages`,undefined,{limit:30});messages.value=d.items;hasMore.value=d.hasMore;readOnly.value=d.readOnly
    const dr:any=await api('get',`/chat/conversations/${id}/draft`);text.value=dr.content||'';loadedDraftFor=id
  }catch{activeId.value=null;return}
  loadInfo(id,true)
  await toBottom();await markRead()
}
async function markRead(){if(!activeId.value||!lastServerId.value)return;try{await api('post',`/chat/conversations/${activeId.value}/read`,{lastId:lastServerId.value});const c=active.value;if(c)c.unread=0;await loadConvs()}catch{}}
async function loadOlder(){
  if(!activeId.value||!hasMore.value)return;const e=listEl.value,h=e?e.scrollHeight:0
  const d:any=await api('get',`/chat/conversations/${activeId.value}/messages`,undefined,{beforeId:firstServerId.value,limit:30})
  messages.value=[...d.items,...messages.value];hasMore.value=d.hasMore
  await nextTick();if(e)e.scrollTop=e.scrollHeight-h
}
const canAtAll=computed(()=>{const me=members.value.find((x:any)=>x.id===auth.user?.id);if(!me||!members.value.length)return false;return members.value.every((x:any)=>(x.tier||0)<=(me.tier||0))})
function insertAt(name:string){text.value=(text.value&&!/\s$/.test(text.value)?text.value+' ':text.value)+'@'+name+' ';nextTick(()=>inputEl.value?.focus?.())}
// ---- 聊天记录搜索：跳转到消息位置、复制文件到其他聊天框
const flashId=ref<number|null>(null),jumped=ref(false)
async function jumpTo(messageId:number){
  if(!activeId.value)return;panelOpen.value=false
  const have=messages.value.some(x=>!x.localId&&x.id===messageId)
  if(!have){
    try{const d:any=await api('get',`/chat/conversations/${activeId.value}/messages`,undefined,{around:messageId});messages.value=d.items;hasMore.value=d.hasMore;jumped.value=true}catch{return}
  }
  await nextTick();await nextTick()
  const el=document.getElementById('msg-'+messageId)
  if(el){el.scrollIntoView({block:'center'});flashId.value=messageId;setTimeout(()=>{if(flashId.value===messageId)flashId.value=null},2200)}
  else ElMessage.warning('这条消息已不在当前可见范围')
}
async function reloadLatest(){
  if(!activeId.value)return;jumped.value=false
  try{const d:any=await api('get',`/chat/conversations/${activeId.value}/messages`,undefined,{limit:30});messages.value=d.items;hasMore.value=d.hasMore;await toBottom()}catch{}
}
const fileClip=ref<{id:number,name:string}|null>(null)
async function copyFileMsg(m:any){
  ctx.value=null;fileClip.value={id:m.id,name:m.fileName||'文件'}
  try{await navigator.clipboard?.writeText(m.fileName||'文件')}catch{}
  ElMessage.success('已复制，可在任意聊天框按 Ctrl+V 粘贴发送')
}
/** 唯一的轮询入口：3 秒一次，只在本页面存在且页面可见时运行；增量按最后一条消息编号取。 */
let tickN=0
async function tick(){
  if(busy||document.hidden)return;busy=true
  try{
    await loadConvs()
    // 备注、昵称、群公告、成员与禁言状态：每 9 秒同步一次，其他端的修改会自动出现
    if(activeId.value&&++tickN%3===0&&!panelOpen.value)loadInfo(activeId.value)
    if(activeId.value&&tab.value==='msg'){
      const id=activeId.value,stick=atBottom()
      const d:any=await api('get',`/chat/conversations/${id}/messages`,undefined,{afterId:lastServerId.value,from:firstServerId.value})
      if(id!==activeId.value)return
      readOnly.value=d.readOnly
      for(const c of d.changed||[]){const i=messages.value.findIndex(x=>!x.localId&&x.id===c.id);if(i>=0)messages.value[i]=c}
      const have=new Set(messages.value.map(x=>x.id))
      const fresh=d.items.filter((x:any)=>!have.has(x.id))
      if(fresh.length){
        messages.value=[...messages.value,...fresh]
        if(fresh.some((x:any)=>x.type==='SYSTEM'))loadInfo(id,true)
        if(stick){await toBottom();await markRead()}else newCount.value+=fresh.filter((x:any)=>!x.mine).length
      }
    }
  }catch{}finally{busy=false}
}

// ---- 发送
const quote=ref<any|null>(null)
async function sendText(){
  const t=text.value.trim();if(!t||!activeId.value||!canSend.value)return
  if(t.length>2000){ElMessage.warning('单条文字消息最多 2000 字');return}
  const q=quote.value;text.value='';quote.value=null;queueDraft()
  await submit({localId:uid(),type:'TEXT',content:t,mine:true,status:'SENDING',createdAt:new Date().toISOString(),senderName:auth.user?.realName||'',quoteId:q?.id,quote:q?{senderName:q.senderName,text:brief(q)}:undefined},activeId.value)
}
async function submit(m:any,convId:number){
  if(!messages.value.includes(m))messages.value.push(m)
  m.state='sending';await toBottom()
  try{
    let d:any
    if(m.file){const fd=new FormData();fd.append('clientMsgId',m.localId);fd.append('file',m.file);const r=await http.post(`/chat/conversations/${convId}/files`,fd,{timeout:120000});d=r.data.data}
    else if(m.kind==='sticker')d=await api('post',`/chat/conversations/${convId}/sticker`,{clientMsgId:m.localId,sticker:m.content})
    else if(m.kind==='location')d=await api('post',`/chat/conversations/${convId}/location`,{clientMsgId:m.localId,...m.payload})
    else d=await api('post',`/chat/conversations/${convId}/messages`,{clientMsgId:m.localId,content:m.content,quoteId:m.quoteId})
    const i=messages.value.indexOf(m);if(i>=0){if(messages.value.some(x=>!x.localId&&x.id===d.id))messages.value.splice(i,1);else messages.value[i]=d}
    if(jumped.value)await reloadLatest()
    await markRead()
  }catch{m.state='failed'}
}
function retry(m:any){if(activeId.value)submit(m,activeId.value)}
function queueFiles(files:FileList|File[]|null|undefined){
  if(!files||!activeId.value||!canSend.value||readOnly.value||muted.value)return
  for(const f of Array.from(files)){
    const ext=(f.name.split('.').pop()||'').toLowerCase(),img=IMG_EXT.includes(ext)
    if(!img&&!FILE_EXT.includes(ext)){ElMessage.warning(`「${f.name}」类型不支持，仅支持图片和 pdf、Word、Excel、PowerPoint、txt、md、zip、mp4、webm、mp3、wav、m4a、ogg`);continue}
    if(img&&f.size>10*1024*1024){ElMessage.warning(`图片「${f.name}」超过 10MB`);continue}
    if(!img&&f.size>30*1024*1024){ElMessage.warning(`文件「${f.name}」超过 30MB`);continue}
    submit({localId:uid(),type:img?'IMAGE':'FILE',file:f,fileName:f.name,fileSize:f.size,mine:true,createdAt:new Date().toISOString(),senderName:auth.user?.realName||'',preview:img?URL.createObjectURL(f):''},activeId.value)
  }
}
async function onPaste(e:ClipboardEvent){
  const fs=Array.from(e.clipboardData?.files||[]);if(fs.length){e.preventDefault();queueFiles(fs);return}
  const c=fileClip.value,t=(e.clipboardData?.getData('text/plain')||'').trim()
  if(c&&activeId.value&&canSend.value&&!readOnly.value&&!muted.value&&(!t||t===c.name)){
    e.preventDefault()
    try{await api('post','/chat/forward',{messageIds:[c.id],targets:[{convId:activeId.value}],merge:false});ElMessage.success('已发送「'+c.name+'」');await tick();await toBottom()}catch{}
  }
}
function onDrop(e:DragEvent){dragging.value=false;queueFiles(e.dataTransfer?.files)}
function onKey(e:KeyboardEvent){if(e.key==='Enter'&&!e.shiftKey&&!e.isComposing){e.preventDefault();sendText()}}

// ---- 表情
const emojiTab=ref(0),stickerTab=ref(STICKER_PACKS[0].key),pickerOpen=ref(false)
function sendSticker(id:string){
  if(!activeId.value||!canSend.value)return;pickerOpen.value=false
  submit({localId:uid(),type:'STICKER',kind:'sticker',content:id,mine:true,status:'SENDING',createdAt:new Date().toISOString(),senderName:auth.user?.realName||''},activeId.value)
}
function addEmoji(e:string){text.value+=e;nextTick(()=>inputEl.value?.focus?.())}

// ---- 位置
const pickOpen=ref(false),viewOpen=ref(false),viewLoc=ref<any>({})
function sendLocation(p:any){
  pickOpen.value=false;if(!activeId.value)return
  submit({localId:uid(),type:'LOCATION',kind:'location',payload:p,locationName:p.name,address:p.address,lat:p.lat,lng:p.lng,mine:true,createdAt:new Date().toISOString(),senderName:auth.user?.realName||''},activeId.value)
}
function viewLocation(x:any){viewLoc.value={name:x.locationName||x.title||x.name,address:x.address,lat:Number(x.lat),lng:Number(x.lng)};viewOpen.value=true}

// ---- 草稿
function queueDraft(){if(draftTimer)clearTimeout(draftTimer);draftTimer=setTimeout(flushDraft,800)}
async function flushDraft(){if(draftTimer){clearTimeout(draftTimer);draftTimer=null}if(loadedDraftFor==null)return;try{await api('put',`/chat/conversations/${loadedDraftFor}/draft`,{content:text.value})}catch{}}
watch(text,()=>{if(loadedDraftFor===activeId.value)queueDraft()})

// ---- 消息操作
async function recall(m:any){ctx.value=null;try{await api('post',`/chat/messages/${m.id}/recall`);await tick()}catch{}}
async function favorite(m:any){ctx.value=null;try{await api('post',`/chat/messages/${m.id}/favorite`);m.favoriteId=-1;ElMessage.success('已收藏')}catch{}}
async function saveBlob(url:string,params:any,name:string){const r=await http.get(url,{params,responseType:'blob'});const u=URL.createObjectURL(r.data as Blob);const a=document.createElement('a');a.href=u;a.download=name;a.click();URL.revokeObjectURL(u)}
async function download(m:any){ctx.value=null;if(!canDownload.value){ElMessage.warning('当前账号没有下载文件的权限');return}try{await saveBlob(`/chat/messages/${m.id}/file`,{download:true},m.fileName||m.title||'file')}catch{}}
const preview=ref(''),previewOpen=ref(false)
async function openImage(id:number){try{const r=await http.get(`/chat/messages/${id}/file`,{responseType:'blob'});if(preview.value)URL.revokeObjectURL(preview.value);preview.value=URL.createObjectURL(r.data as Blob);previewOpen.value=true}catch{}}
const pv=ref({open:false,id:0,name:''})
function openFile(m:any){
  if(selecting.value||m.localId)return
  const name=m.fileName||m.title||''
  if(previewKind(extOf(name))==='none'){download(m);return}
  pv.value={open:true,id:m.id||m.messageId,name}
}
const recordOpen=ref(false),recordData=ref<any>({title:'',items:[]})
function openRecord(m:any){if(selecting.value)return;recordData.value={title:m.recordTitle,items:m.record||[]};recordOpen.value=true}

// ---- 右键 / 长按菜单
const ctx=ref<{x:number,y:number,m:any}|null>(null)
let ctxAt=0,pressTimer:any=null,pressX=0,pressY=0
function openCtx(pt:{clientX:number,clientY:number},m:any){
  if(selecting.value||m.localId||m.status!=='NORMAL'||m.type==='SYSTEM')return
  ctx.value={x:Math.max(8,Math.min(pt.clientX,window.innerWidth-250)),y:Math.max(8,Math.min(pt.clientY,window.innerHeight-170)),m};ctxAt=Date.now()
}
function pressStart(e:TouchEvent|MouseEvent,m:any){
  if(!('touches' in e)&&e.button!==0)return
  const p='touches' in e?e.touches[0]:e;pressX=p.clientX;pressY=p.clientY
  pressCancel();const pt={clientX:p.clientX,clientY:p.clientY};pressTimer=setTimeout(()=>{pressTimer=null;openCtx(pt,m)},520)
}
function pressMove(e:TouchEvent|MouseEvent){const p='touches' in e?e.touches[0]:e;if(Math.abs(p.clientX-pressX)>8||Math.abs(p.clientY-pressY)>8)pressCancel()}
function pressCancel(){if(pressTimer){clearTimeout(pressTimer);pressTimer=null}}
function closeCtx(){if(Date.now()-ctxAt>350)ctx.value=null}
async function copyText(m:any){
  ctx.value=null;const t=String(m.content||'')
  try{await navigator.clipboard.writeText(t)}catch{const a=document.createElement('textarea');a.value=t;document.body.appendChild(a);a.select();try{document.execCommand('copy')}catch{}a.remove()}
  ElMessage.success('已复制')
}
function quoteMsg(m:any){ctx.value=null;quote.value=m;nextTick(()=>inputEl.value?.focus?.())}
function multiSelect(m:any){ctx.value=null;selecting.value=true;selected.value=new Set([m.id])}
async function hideMessages(ids:number[]){
  try{await ElMessageBox.confirm(`删除后只有你自己看不到这${ids.length>1?' '+ids.length+' 条':'条'}消息，对方仍然可以看到。确定删除？`,'删除消息',{type:'warning',confirmButtonText:'删除'})}catch{return}
  try{await api('post','/chat/messages/hide',{ids});const s=new Set(ids);messages.value=messages.value.filter(x=>x.localId||!s.has(x.id));exitSelect();await loadConvs()}catch{}
}
function delOne(m:any){ctx.value=null;hideMessages([m.id])}

// ---- 存到云上云
const cloudSave=ref<{open:boolean,messageId:number}>({open:false,messageId:0})
function toCloud(messageId:number){ctx.value=null;cloudSave.value={open:true,messageId}}
async function doCloudSave(folderId:number|null,space:string){
  try{
    const d:any=await api('post','/cloud/save-from-chat',{messageId:cloudSave.value.messageId,folderId},{space});cloudSave.value.open=false
    ElMessageBox.confirm(`文件「${d.name}」已保存到${space==='DEPT'?'部门空间':'我的云盘'}。`,'保存成功',{type:'success',confirmButtonText:'去云上云查看',cancelButtonText:'留在这里'}).then(()=>{location.href='/cloud'}).catch(()=>{})
  }catch{}
}

// ---- 多选、转发
const selecting=ref(false),selected=ref<Set<number>>(new Set())
function exitSelect(){selecting.value=false;selected.value=new Set()}
function toggleSel(m:any){if(!selecting.value||m.localId||m.type==='SYSTEM')return;const s=new Set(selected.value);if(s.has(m.id))s.delete(m.id);else s.add(m.id);selected.value=s}
const fwd=ref<{open:boolean,ids:number[],merge:boolean}>({open:false,ids:[],merge:false})
function openForward(ids:number[],merge:boolean){ctx.value=null;if(!ids.length){ElMessage.warning('请先选择消息');return}fwd.value={open:true,ids,merge}}
async function doForward(targets:any[]){
  try{
    await api('post','/chat/forward',{messageIds:fwd.value.ids,targets,merge:fwd.value.merge})
    fwd.value.open=false;exitSelect();ElMessage.success('已转发');await loadConvs();await tick()
  }catch{}
}
const selOk=computed(()=>selected.value.size>0)

// ---- 群公告、更多选项
const annPopup=ref(false),annBannerClosed=ref<Set<number>>(new Set()),panelOpen=ref(false)
async function annSeen(){annPopup.value=false;if(activeId.value&&info.value?.announcementUnseen){try{await api('post',`/chat/conversations/${activeId.value}/announcement/seen`);info.value.announcementUnseen=false}catch{}}}
function closeBanner(){if(activeId.value)annBannerClosed.value=new Set(annBannerClosed.value).add(activeId.value)}
const showBanner=computed(()=>!!info.value?.announcement&&activeId.value!=null&&!annBannerClosed.value.has(activeId.value))
async function panelChanged(){if(activeId.value)await loadInfo(activeId.value);await loadConvs()}
async function afterClear(){if(!activeId.value)return;const id=activeId.value;activeId.value=null;await selectConv(id)}

// ---- 联系人与名片
const contacts=ref<any[]>([]),cKeyword=ref(''),cTotal=ref(0),cPage=ref(1),profileOpen=ref(false),profile=ref<any>({}),fullPhone=ref('')
let cTimer:any=null
async function loadContacts(){const d:any=await api('get','/chat/contacts',undefined,{keyword:cKeyword.value||undefined,page:cPage.value,size:48});contacts.value=d.items;cTotal.value=d.total}
function onContactSearch(){if(cTimer)clearTimeout(cTimer);cTimer=setTimeout(()=>{cPage.value=1;loadContacts()},300)}
async function openCard(id:number){try{fullPhone.value='';profile.value=await api('get',`/chat/contacts/${id}`);profileOpen.value=true}catch{}}
async function revealPhone(){try{const d:any=await api('post',`/chat/contacts/${profile.value.id}/reveal-phone`);fullPhone.value=d.phone||'（未填写）'}catch{}}
async function chatWith(id:number){try{const d:any=await api('post','/chat/direct',{userId:id});profileOpen.value=false;tab.value='msg';await loadConvs();await selectConv(d.id)}catch{}}
const roleText:Record<string,string>={ADMIN:'系统管理员',DIRECTOR:'经理',MANAGER:'主管',OPERATOR:'员工'}

// ---- 收藏
const favs=ref<any[]>([]),fType=ref('ALL'),fKeyword=ref(''),fPage=ref(1),fTotal=ref(0)
let fTimer:any=null
async function loadFavs(){const d:any=await api('get','/chat/favorites',undefined,{type:fType.value,keyword:fKeyword.value||undefined,page:fPage.value,size:24});favs.value=d.items;fTotal.value=d.total}
function onFavSearch(){if(fTimer)clearTimeout(fTimer);fTimer=setTimeout(()=>{fPage.value=1;loadFavs()},300)}
async function unfav(f:any){try{await ElMessageBox.confirm('确定取消收藏？','取消收藏',{type:'warning'})}catch{return}try{await api('delete',`/chat/favorites/${f.id}`);await loadFavs()}catch{}}
async function downloadFav(f:any){if(!canDownload.value){ElMessage.warning('当前账号没有下载文件的权限');return}try{await saveBlob(`/chat/messages/${f.messageId}/file`,{download:true},f.fileName||f.title||'file')}catch{}}
function openFav(f:any){
  if(f.type==='IMAGE')openImage(f.messageId)
  else if(f.type==='FILE'){if(previewKind(f.ext||'')==='none')downloadFav(f);else pv.value={open:true,id:f.messageId,name:f.fileName||f.title}}
  else if(f.type==='LOCATION')viewLocation(f)
}
const favTypes:Record<string,string>={ALL:'全部',TEXT:'文字',IMAGE:'图片',FILE:'文件',LOCATION:'位置',RECORD:'聊天记录'}

watch(tab,t=>{if(t==='contacts')loadContacts();if(t==='fav')loadFavs()})
onMounted(async()=>{window.addEventListener('click',closeCtx);window.addEventListener('scroll',closeCtx,true);await loadConvs();if(convs.value.length)await selectConv(convs.value[0].id);timer=setInterval(tick,3000)})
onBeforeUnmount(()=>{if(timer)clearInterval(timer);flushDraft();if(preview.value)URL.revokeObjectURL(preview.value);window.removeEventListener('click',closeCtx);window.removeEventListener('scroll',closeCtx,true)})
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>群组空间</h2><p>部门群随人员调动自动入群、退群；退出部门后看不到该群的消息和文件</p></div>
      <el-radio-group v-model="tab"><el-radio-button value="msg">消息</el-radio-button><el-radio-button value="contacts">联系人</el-radio-button><el-radio-button v-if="canFav" value="fav">收藏</el-radio-button></el-radio-group></div>

    <div v-show="tab==='msg'" class="section-card chat-shell" :class="{compact:sideW<235,'m-list':showList}" :style="{'--side-w':sideW+'px'}" @dragover.prevent="dragging=true" @dragleave.prevent="dragging=false" @drop.prevent="onDrop">
      <aside class="chat-side">
        <div v-if="!convs.length" class="empty-state"><b>还没有会话</b><span>加入部门后会自动进入部门群，也可以去联系人里发起私聊</span></div>
        <div v-for="c in convs" :key="c.id" class="chat-conv" :class="{on:c.id===activeId,pinned:c.pinned}" @click="selectConv(c.id)">
          <BlobAvatar :url="c.avatarFileId?`/chat/conversations/${c.id}/avatar`:''" :size="38" :text="String(displayName(c)||'?').slice(0,1)" :version="c.avatarFileId"/>
          <div class="chat-conv-main"><div class="chat-conv-top"><b>{{displayName(c)}}</b><span class="form-tip">{{c.lastAt?fmtFull(c.lastAt):''}}</span></div><div class="chat-conv-last form-tip">{{c.lastText||'暂无消息'}}</div></div>
          <span v-if="c.unread&&c.id!==activeId" class="nav-count">{{c.unread>99?'99+':c.unread}}</span>
        </div>
      </aside>
      <div class="chat-resizer" title="拖动调整宽度" @pointerdown.prevent="startResize"></div>
      <section class="chat-main">
        <template v-if="active">
          <header class="chat-head"><el-button class="chat-back" text size="small" @click="showList=true">‹ 会话</el-button><b>{{displayName(active)}}</b><span v-if="active.type==='GROUP'" class="form-tip">（{{active.memberCount}} 人）</span><span style="flex:1"></span>
            <el-button v-if="active.type==='GROUP'&&info?.announcement" class="chat-pill" round size="small" :icon="Bell" @click="annPopup=true">群公告</el-button>
            <el-button class="chat-pill primary" round size="small" :icon="Setting" @click="panelOpen=true">聊天信息</el-button>
            </header>
          <div v-if="showBanner" class="chat-ann" @click="annPopup=true"><span>📢 {{info.announcement}}</span><el-icon @click.stop="closeBanner"><Close/></el-icon></div>
          <div v-if="readOnly" class="chat-readonly">该会话当前是只读状态，可以查看历史消息，不能发送。</div>
          <div ref="listEl" class="chat-list" @scroll="atBottom()&&(newCount=0)">
            <div v-if="hasMore" style="text-align:center"><el-button text type="primary" size="small" @click="loadOlder">查看更早的消息</el-button></div>
            <template v-for="(m,i) in messages" :key="m.localId||m.id">
              <div v-if="showDivider(i)" class="chat-time">{{fmtFull(m.createdAt)}}</div>
              <div v-if="m.type==='SYSTEM'" class="chat-sys">{{m.content}}</div>
              <div v-else class="chat-row" :id="'msg-'+m.id" :class="{mine:m.mine,selecting:selecting,picked:selected.has(m.id),flash:flashId===m.id}" @click="toggleSel(m)">
                <el-checkbox v-if="selecting&&!m.localId" :model-value="selected.has(m.id)" class="chat-check" @click.stop="toggleSel(m)"/>
                <el-avatar :size="34" class="avatar-gradient chat-avatar" @click.stop="m.senderId&&!selecting&&openCard(m.senderId)">{{String(m.senderName||'?').slice(0,1)}}</el-avatar>
                <div class="chat-body">
                  <div v-if="!m.mine" class="chat-name">{{m.senderName}}</div>
                  <div class="chat-bubble" :class="{mine:m.mine,gray:m.status==='RECALLED'||m.status==='UNAVAILABLE'}"
                       @contextmenu.prevent="openCtx($event,m)" @touchstart.passive="pressStart($event,m)" @touchmove.passive="pressMove" @touchend="pressCancel" @touchcancel="pressCancel" @mousedown="pressStart($event,m)" @mousemove="pressMove" @mouseup="pressCancel" @mouseleave="pressCancel">
                    <template v-if="m.status==='RECALLED'||m.status==='UNAVAILABLE'"><span class="form-tip">{{m.content}}</span></template>
                    <template v-else>
                      <div v-if="m.quote" class="chat-quote"><b>{{m.quote.senderName}}</b>：{{m.quote.text}}</div>
                      <span v-if="m.type==='TEXT'" class="chat-text">{{m.content}}</span>
                      <StickerTile v-else-if="m.type==='STICKER'" :id="m.content" :size="120"/>
                      <template v-else-if="m.type==='IMAGE'"><img v-if="m.localId" :src="m.preview" class="chat-img" alt="图片消息"/><ChatImage v-else :message-id="m.id" thumb :name="m.fileName" @open="id=>!selecting&&openImage(id)"/></template>
                      <div v-else-if="m.type==='FILE'" class="chat-file" @click="openFile(m)"><span class="file-badge" :style="{background:fileBadge(extOf(m.fileName)).color}">{{fileBadge(extOf(m.fileName)).label}}</span><div><div class="chat-file-name">{{m.fileName}}</div><div class="form-tip">{{size(m.fileSize)}}<template v-if="!m.localId&&previewKind(extOf(m.fileName))!=='none'"> · 点击预览</template><template v-else-if="!m.localId&&!canDownload"> · 无下载权限</template></div></div></div>
                      <div v-else-if="m.type==='LOCATION'" class="chat-loc" @click="!m.localId&&!selecting&&viewLocation(m)"><div class="chat-loc-map"><el-icon :size="26" color="#e5484d"><Location/></el-icon></div><div><div class="chat-file-name">{{m.locationName}}</div><div class="form-tip">{{m.address||'点击查看地图'}}</div></div></div>
                      <div v-else-if="m.type==='RECORD'" class="chat-record" @click="openRecord(m)"><b>{{m.recordTitle}}</b><div v-for="(r,k) in (m.record||[]).slice(0,3)" :key="k" class="form-tip chat-record-line">{{r.name}}：{{r.text}}</div><div class="form-tip" style="margin-top:4px">聊天记录 · 共 {{(m.record||[]).length}} 条</div></div>
                    </template>
                  </div>
                  <div class="chat-meta form-tip">
                    <template v-if="m.localId"><span v-if="m.state==='failed'" style="color:#b4232c">发送失败 <a @click="retry(m)" style="cursor:pointer;color:#3f51d6">重试</a></span><span v-else>发送中…</span></template>
                    <template v-else><span>{{fmtTime(m.createdAt)}}</span><span v-if="m.favoriteId" title="已收藏"><el-icon><StarFilled/></el-icon></span></template>
                  </div>
                </div>
              </div>
            </template>
          </div>
          <div v-if="newCount" class="chat-new" @click="toBottom">{{newCount}} 条新消息</div>
          <footer v-if="selecting" class="chat-select-bar">
            <span>已选 {{selected.size}} 条</span><span style="flex:1"></span>
            <el-button :disabled="!selOk||!canSend" @click="openForward(Array.from(selected),true)">合并转发</el-button>
            <el-button :disabled="!selOk||!canSend" @click="openForward(Array.from(selected),false)">逐条转发</el-button>
            <el-button type="danger" plain :disabled="!selOk" @click="hideMessages(Array.from(selected))">删除</el-button>
            <el-button text @click="exitSelect">取消</el-button>
          </footer>
          <footer v-else-if="canSend&&!readOnly&&!muted" class="chat-input">
            <div v-if="quote" class="chat-quote-bar"><span>引用 <b>{{quote.senderName}}</b>：{{brief(quote)}}</span><el-icon style="cursor:pointer" @click="quote=null"><Close/></el-icon></div>
            <div class="chat-tools">
              <el-popover v-model:visible="pickerOpen" trigger="click" :width="340" placement="top-start"><template #reference><el-button text title="表情 / 表情包">😀 表情</el-button></template>
                <el-tabs class="pick-tabs"><el-tab-pane label="表情"><div class="emoji-cats"><span v-for="(g,gi) in EMOJI_GROUPS" :key="g.name" :class="{on:emojiTab===gi}" :title="g.name" @click="emojiTab=gi">{{g.icon}}</span></div><div class="emoji-grid emoji-scroll"><span v-for="e in EMOJI_GROUPS[emojiTab].list" :key="e" @click="addEmoji(e)">{{e}}</span></div></el-tab-pane>
                <el-tab-pane label="表情包"><div class="emoji-cats"><span v-for="p in STICKER_PACKS" :key="p.key" :class="{on:stickerTab===p.key}" :title="p.name" @click="stickerTab=p.key">{{p.icon}}</span></div><div class="sticker-grid"><div v-for="st in STICKER_PACKS.find(x=>x.key===stickerTab)!.items" :key="st.id" class="sticker-cell" @click="sendSticker(st.id)"><StickerTile :id="st.id" :size="72"/></div></div></el-tab-pane></el-tabs></el-popover>
              <el-button text :icon="Paperclip" @click="fileInput?.click()">图片 / 文件</el-button>
              <el-button text :icon="Location" @click="pickOpen=true">位置</el-button>
              <span class="form-tip">Enter 发送，Shift+Enter 换行；可粘贴或拖入文件。图片 ≤10MB，文件 ≤30MB</span>
            </div>
            <input ref="fileInput" type="file" multiple hidden :accept="ACCEPT" @change="(e:any)=>{queueFiles(e.target.files);e.target.value=''}"/>
            <div class="chat-box"><el-input ref="inputEl" v-model="text" type="textarea" :rows="2" maxlength="2000" show-word-limit resize="none" placeholder="输入消息" @keydown="onKey" @paste="onPaste"/><el-popover v-if="active&&active.type==='GROUP'" placement="top-start" :width="200" trigger="click" teleported><template #reference><el-button title="@成员">@</el-button></template><div class="at-list"><div v-if="canAtAll" class="at-item" @click="insertAt('所有人')">@所有人</div><div v-for="mm in members.filter(x=>x.id!==auth.user?.id)" :key="mm.id" class="at-item" @click="insertAt(mm.nickname||mm.name)">{{mm.nickname||mm.name}}</div></div></el-popover><el-button type="primary" :disabled="!text.trim()" @click="sendText">发送</el-button></div>
          </footer>
          <footer v-else-if="!canSend" class="chat-readonly">当前账号没有发送消息的权限。</footer>
          <footer v-else-if="muted" class="chat-readonly">你已被禁言，暂时不能在本群发言。</footer>
        </template>
        <div v-else class="empty-state" style="margin:auto"><b>选择一个会话</b><span>从左侧选择部门群或私聊</span></div>
        <div v-if="dragging&&canSend" class="chat-drop">松开鼠标发送文件</div>
      </section>
    </div>

    <div v-if="tab==='contacts'" class="section-card">
      <el-input v-model="cKeyword" clearable placeholder="按姓名或账号搜索" :prefix-icon="Search" style="max-width:320px;margin-bottom:14px" @input="onContactSearch"/>
      <div class="card-grid">
        <div v-for="c in contacts" :key="c.id" class="person-card" @click="openCard(c.id)">
          <el-avatar :size="52" class="avatar-gradient">{{String(c.name||'?').slice(0,1)}}</el-avatar>
          <b>{{c.name}}</b><el-tag size="small" effect="plain">{{roleText[c.role]||c.role}}</el-tag>
          <span class="form-tip">{{c.job_title||'未填写职位'}}</span><span class="form-tip person-dept">{{c.dept_name||'—'}}</span>
          <el-button v-if="canSend" size="small" type="primary" plain @click.stop="chatWith(c.id)">发消息</el-button>
        </div>
        <div v-if="!contacts.length" class="form-tip" style="padding:30px">暂无联系人</div>
      </div>
      <el-pagination v-model:current-page="cPage" :page-size="48" :total="cTotal" layout="total, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="loadContacts"/>
    </div>

    <div v-if="tab==='fav'" class="section-card">
      <div style="display:flex;gap:10px;margin-bottom:14px;flex-wrap:wrap"><el-radio-group v-model="fType" @change="()=>{fPage=1;loadFavs()}"><el-radio-button v-for="(n,k) in favTypes" :key="k" :value="k">{{n}}</el-radio-button></el-radio-group><el-input v-model="fKeyword" clearable placeholder="按标题搜索" :prefix-icon="Search" style="width:240px" @input="onFavSearch"/></div>
      <div class="card-grid fav-grid">
        <div v-for="f in favs" :key="f.id" class="fav-card">
          <div class="fav-thumb" @click="openFav(f)">
            <ChatImage v-if="f.type==='IMAGE'" :message-id="f.messageId" thumb :name="f.fileName" @open="()=>openFav(f)"/>
            <span v-else-if="f.type==='FILE'" class="file-badge big" :style="{background:fileBadge(f.ext||'').color}">{{fileBadge(f.ext||'').label}}</span>
            <el-icon v-else-if="f.type==='LOCATION'" :size="40" color="#e5484d"><Location/></el-icon>
            <el-icon v-else-if="f.type==='RECORD'" :size="40" color="#3f51d6"><Picture/></el-icon>
            <div v-else class="fav-text">{{f.content}}</div>
          </div>
          <div class="fav-info">
            <b class="fav-title">{{f.type==='TEXT'?'文字消息':(f.fileName||f.title)}}</b>
            <span class="form-tip">{{f.type==='FILE'?size(f.fileSize)+' · ':''}}{{favTypes[f.type]||f.type}}</span>
            <span class="form-tip">{{f.source}}</span><span class="form-tip">{{fmtDate(f.createdAt)}}</span>
          </div>
          <div class="fav-actions"><el-button v-if="f.type!=='TEXT'&&f.type!=='RECORD'" text type="primary" size="small" @click="openFav(f)">{{f.type==='FILE'&&previewKind(f.ext||'')==='none'?'下载':'查看'}}</el-button><el-button v-if="f.type==='FILE'||f.type==='IMAGE'" text type="primary" size="small" @click="downloadFav(f)">下载</el-button><el-button v-if="(f.type==='FILE'||f.type==='IMAGE')&&canCloud" text type="primary" size="small" @click="toCloud(f.messageId)">存云盘</el-button><el-button text type="danger" size="small" @click="unfav(f)">取消收藏</el-button></div>
        </div>
        <div v-if="!favs.length" class="form-tip" style="padding:30px">还没有收藏</div>
      </div>
      <el-pagination v-model:current-page="fPage" :page-size="24" :total="fTotal" layout="total, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="loadFavs"/>
    </div>

    <Teleport to="body">
      <div v-if="ctx" class="ctx-menu" :style="{left:ctx.x+'px',top:ctx.y+'px'}" @click.stop @contextmenu.prevent>
        <div v-if="ctx.m.type==='TEXT'" class="ctx-item" @click="copyText(ctx.m)"><span>📋</span>复制</div>
        <div v-if="ctx.m.type==='FILE'||ctx.m.type==='IMAGE'" class="ctx-item" @click="copyFileMsg(ctx.m)"><span>📋</span>复制</div>
        <div v-if="canSend" class="ctx-item" @click="openForward([ctx.m.id],false)"><span>↪️</span>转发</div>
        <div v-if="canFav&&!ctx.m.favoriteId" class="ctx-item" @click="favorite(ctx.m)"><span>⭐</span>收藏</div>
        <div v-if="canSend&&!readOnly&&!muted" class="ctx-item" @click="quoteMsg(ctx.m)"><span>💬</span>引用</div>
        <div v-if="(ctx.m.type==='FILE'||ctx.m.type==='IMAGE')&&canDownload" class="ctx-item" @click="download(ctx.m)"><span>⬇️</span>下载</div>
        <div v-if="(ctx.m.type==='FILE'||ctx.m.type==='IMAGE')&&canCloud" class="ctx-item" @click="toCloud(ctx.m.id)"><span>☁️</span>云盘</div>
        <div class="ctx-item" @click="multiSelect(ctx.m)"><span>☑️</span>多选</div>
        <div v-if="ctx.m.canRecall" class="ctx-item" @click="recall(ctx.m)"><span>↩️</span>撤回</div>
        <div class="ctx-item danger" @click="delOne(ctx.m)"><span>🗑️</span>删除</div>
      </div>
    </Teleport>

    <el-dialog :close-on-click-modal="false" v-model="profileOpen" title="名片" width="400px" append-to-body>
      <div class="card-head"><el-avatar :size="64" class="avatar-gradient">{{String(profile.name||'?').slice(0,1)}}</el-avatar><div><b style="font-size:18px">{{profile.name}}</b><div class="form-tip">{{profile.jobTitle||'未填写职位'}}</div></div></div>
      <el-descriptions :column="1" border>
        <el-descriptions-item label="个人 ID">{{profile.publicId||'—'}}</el-descriptions-item>
        <el-descriptions-item label="部门"><el-tag v-for="d in profile.departments" :key="d.id" size="small" effect="plain" style="margin-right:4px">{{d.name}}</el-tag><span v-if="!profile.departments||!profile.departments.length">—</span></el-descriptions-item>
        <el-descriptions-item label="手机号">{{fullPhone||profile.phoneMasked||'—'}} <el-button v-if="profile.hasPhone&&!fullPhone" text type="primary" @click="revealPhone">查看完整手机号</el-button></el-descriptions-item>
      </el-descriptions>
      <p v-if="profile.hasPhone&&!fullPhone" class="form-tip">查看完整手机号会留下操作记录。</p>
      <template #footer><el-button v-if="canSend&&profile.id!==auth.user?.id" type="primary" @click="chatWith(profile.id)">发消息</el-button></template>
    </el-dialog>
    <el-dialog v-model="previewOpen" width="min(92vw,900px)" title="图片预览" append-to-body><div style="text-align:center"><img :src="preview" style="max-width:100%;max-height:70vh"/></div></el-dialog>
    <el-dialog :close-on-click-modal="false" v-model="annPopup" title="群公告" width="420px" append-to-body><div style="white-space:pre-wrap;line-height:1.8">{{info?.announcement}}</div><div v-if="info?.announcementBy" class="form-tip" style="margin-top:10px">{{info.announcementBy}} · {{fmtDate(info.announcementAt)}}</div><template #footer><el-button type="primary" @click="annSeen">我知道了</el-button></template></el-dialog>
    <el-dialog :close-on-click-modal="false" v-model="recordOpen" :title="recordData.title" width="460px" append-to-body><div class="record-list"><div v-for="(r,k) in recordData.items" :key="k" class="record-item"><b>{{r.name}}</b><span class="form-tip"> {{r.time}}</span><div style="white-space:pre-wrap">{{r.text}}</div></div></div></el-dialog>
    <FilePreview v-model="pv.open" :message-id="pv.id" :name="pv.name" :can-download="canDownload" @download="download({id:pv.id,fileName:pv.name})"/>
    <MapDialog v-model="pickOpen" mode="pick" @confirm="sendLocation"/>
    <MapDialog v-model="viewOpen" mode="view" :lat="viewLoc.lat" :lng="viewLoc.lng" :name="viewLoc.name" :address="viewLoc.address"/>
    <CloudSaveDialog v-model="cloudSave.open" title="保存到云上云" confirm-text="保存到此处" @confirm="doCloudSave"/>
    <ForwardDialog v-model="fwd.open" :convs="convs" :count="fwd.ids.length" :merge="fwd.merge" @confirm="doForward"/>
    <GroupPanel v-model="panelOpen" :conv="active" :members="members" :info="info" @changed="panelChanged" @card="openCard" @cleared="afterClear" @jump="jumpTo" @copyfile="copyFileMsg"/>
  </div>
</template>
<style>
.chat-shell{display:grid;grid-template-columns:var(--side-w,290px) minmax(0,1fr);grid-template-rows:minmax(0,1fr);gap:0;padding:0!important;height:calc(100dvh - 230px);min-height:480px;overflow:hidden;position:relative}
.chat-resizer{position:absolute;top:0;bottom:0;left:calc(var(--side-w,290px) - 3px);width:6px;cursor:col-resize;z-index:5;touch-action:none}.chat-resizer:hover,.chat-resizer:active{background:rgba(83,109,254,.28)}
.chat-shell.compact .chat-conv{padding:12px 10px;gap:8px}.chat-shell.compact .chat-conv-last,.chat-shell.compact .chat-conv-top span{display:none}
.chat-side{border-right:1px solid rgba(124,145,194,.16);overflow:auto;min-height:0}
.chat-conv{display:flex;gap:10px;align-items:center;padding:12px 14px;cursor:pointer;position:relative}
.chat-conv:hover,.chat-conv.on{background:rgba(99,119,255,.08)}.chat-conv.pinned{background:rgba(255,193,7,.07)}
.chat-conv-main{min-width:0;flex:1}.chat-conv-top{display:flex;justify-content:space-between;gap:6px}.chat-conv-top b{font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.chat-conv-last{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.chat-main{display:flex;flex-direction:column;min-width:0;min-height:0;height:100%;position:relative;overflow:hidden}
.chat-head,.chat-readonly{flex:none}.chat-head{padding:8px 12px 8px 18px;border-bottom:1px solid rgba(124,145,194,.16);display:flex;align-items:center;gap:6px}
.chat-pill{border:1px solid rgba(83,109,254,.35)!important;background:rgba(255,255,255,.85)!important;color:#3f51d6!important;font-weight:600;padding:6px 14px!important;box-shadow:0 2px 8px rgba(83,109,254,.12)}.chat-pill:hover{background:#eef1ff!important}.chat-pill.primary{background:linear-gradient(100deg,#6b7cff,#8f6bf5)!important;color:#fff!important;border-color:transparent!important}.chat-pill.primary:hover{filter:brightness(1.06)}
.chat-ann{flex:none;display:flex;justify-content:space-between;gap:10px;align-items:center;padding:6px 18px;background:#fff8e6;color:#8a5a12;font-size:12px;cursor:pointer}.chat-ann span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.chat-readonly{padding:8px 18px;background:#fff4df;color:#a8691a;font-size:12px}
.chat-list{flex:1 1 0;min-height:60px;overflow:auto;padding:14px 18px}
.chat-time{text-align:center;color:#6b7488;font-size: 12px;margin:12px 0 8px}.chat-sys{text-align:center;color:#6b7488;font-size: 12px;margin:8px 0}
.chat-row.flash{background:rgba(255,200,0,.28);border-radius:10px;transition:background .4s}.at-list{max-height:260px;overflow:auto}.at-item{padding:6px 10px;cursor:pointer;border-radius:6px;font-size:13px}.at-item:hover{background:rgba(83,109,254,.1)}.chat-row{display:flex;gap:8px;margin:10px 0;align-items:flex-start}.chat-row.mine{flex-direction:row-reverse}.chat-row.selecting{cursor:pointer}.chat-row.picked{background:rgba(83,109,254,.07);border-radius:10px}
.chat-check{align-self:center}.chat-avatar{cursor:pointer;flex:none}
.chat-body{max-width:68%;display:flex;flex-direction:column}.chat-row.mine .chat-body{align-items:flex-end}
.chat-name{font-size: 12px;color:#6b7488;margin-bottom:3px}
.chat-bubble{background:#D6EBFF;border-radius:10px;padding:8px 12px;font-size:14px;line-height:1.6;word-break:break-word;color:#18233f;user-select:text;-webkit-touch-callout:none}
.chat-bubble.mine{background:#F2F3F5}.chat-bubble.gray{background:transparent;padding:4px 0}
.chat-quote{border-left:3px solid #9aa9dd;background:rgba(255,255,255,.55);padding:3px 8px;margin-bottom:6px;border-radius:4px;font-size:12px;color:#6a7694;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:320px}
.chat-text{white-space:pre-wrap}
.chat-img{max-width:240px;max-height:200px;border-radius:6px;display:block;cursor:zoom-in}.chat-img-ph{width:160px;height:100px;background:#e9edf7;color:#9aa5bf;display:grid;place-items:center;font-size:12px;cursor:default}
.chat-file,.chat-loc{display:flex;gap:10px;align-items:center;cursor:pointer;min-width:190px}.chat-file-name{font-size:13px;font-weight:600;word-break:break-all}
.file-badge{width:36px;height:42px;border-radius:6px;color:#fff;font-size: 12px;font-weight:700;display:grid;place-items:center;flex:none}.file-badge.big{width:64px;height:76px;font-size:16px;border-radius:10px}
.chat-loc-map{width:46px;height:46px;border-radius:8px;background:linear-gradient(135deg,#dff3e4,#cfe3ff);display:grid;place-items:center;flex:none}
.chat-record{cursor:pointer;min-width:200px;max-width:280px}.chat-record-line{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.chat-meta{display:flex;gap:10px;margin-top:3px;align-items:center}.chat-meta a{cursor:pointer;color:#3f51d6;display:inline-flex;align-items:center;gap:2px}
.chat-new{position:absolute;right:24px;bottom:150px;background:#3f51d6;color:#fff;border-radius:16px;padding:5px 12px;font-size:12px;cursor:pointer;box-shadow:0 6px 16px #3f51d644}
.chat-input,.chat-select-bar{flex:none;background:rgba(255,255,255,.92);border-top:1px solid rgba(124,145,194,.16);padding:8px 14px 12px}.chat-select-bar{display:flex;align-items:center;gap:8px;padding:12px 18px}
.chat-tools{display:flex;align-items:center;gap:4px;margin-bottom:4px;flex-wrap:wrap}.chat-tools .form-tip{margin-left:6px}
.chat-quote-bar{display:flex;justify-content:space-between;gap:10px;background:#f1f4fb;border-radius:8px;padding:5px 10px;margin-bottom:6px;font-size:12px;color:#5a6785}.chat-quote-bar span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.chat-box{display:flex;gap:10px;align-items:flex-end}.chat-box .el-textarea{flex:1}
.chat-drop{position:absolute;inset:0;background:rgba(83,109,254,.12);border:2px dashed #3f51d6;display:grid;place-items:center;font-size:16px;color:#3f51d6;pointer-events:none}
.emoji-grid{display:grid;grid-template-columns:repeat(8,1fr);gap:4px;font-size:20px;text-align:center}.emoji-grid span{cursor:pointer;border-radius:6px;padding:2px}.emoji-grid span:hover{background:#eef1ff}.emoji-scroll{max-height:200px;overflow:auto}.emoji-cats{display:flex;gap:4px;margin-bottom:6px}.emoji-cats span{cursor:pointer;font-size:18px;padding:2px 7px;border-radius:8px}.emoji-cats span.on{background:#e6ebff}.sticker-grid{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;max-height:230px;overflow:auto}.sticker-cell{cursor:pointer;transition:transform .15s}.sticker-cell:hover{transform:scale(1.06)}.pick-tabs .el-tabs__header{margin-bottom:6px}
.ctx-menu{position:fixed;z-index:4000;background:#2b3248;color:#fff;border-radius:12px;padding:8px;display:grid;grid-template-columns:repeat(4,56px);gap:2px;box-shadow:0 14px 36px rgba(20,28,60,.35)}
.ctx-item{display:flex;flex-direction:column;align-items:center;gap:2px;font-size: 12px;padding:7px 0;border-radius:8px;cursor:pointer}.ctx-item span{font-size:17px}.ctx-item:hover{background:rgba(255,255,255,.14)}.ctx-item.danger{color:#ff9b9b}
.card-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(190px,1fr));gap:14px}.fav-grid{grid-template-columns:repeat(auto-fill,minmax(220px,1fr))}
.person-card{display:flex;flex-direction:column;align-items:center;gap:6px;padding:18px 12px;border-radius:18px;background:rgba(255,255,255,.7);border:1px solid rgba(124,145,194,.18);cursor:pointer;text-align:center;transition:.15s}.person-card:hover{transform:translateY(-2px);box-shadow:0 10px 26px rgba(83,109,254,.14)}.person-dept{max-width:100%;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.fav-card{display:flex;flex-direction:column;border-radius:16px;background:rgba(255,255,255,.75);border:1px solid rgba(124,145,194,.18);overflow:hidden}
.fav-thumb{height:130px;display:grid;place-items:center;background:linear-gradient(135deg,#f3f6ff,#eaf3ff);cursor:pointer;overflow:hidden}.fav-thumb .chat-img{width:100%;height:130px;max-width:none;max-height:none;object-fit:cover;border-radius:0}.fav-thumb .chat-img-ph{width:100%;height:130px}
.fav-text{padding:12px 14px;font-size:13px;line-height:1.6;display:-webkit-box;-webkit-line-clamp:5;-webkit-box-orient:vertical;overflow:hidden;white-space:pre-wrap;width:100%}
.fav-info{display:flex;flex-direction:column;gap:2px;padding:10px 12px 2px}.fav-title{font-size:13px;word-break:break-all;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}.fav-actions{padding:0 6px 8px;margin-top:auto}
.card-head{display:flex;gap:14px;align-items:center;margin-bottom:14px}.record-list{max-height:60vh;overflow:auto}.record-item{padding:8px 0;border-bottom:1px solid #eef1f8;font-size:13px}
.chat-back{display:none}
@media(max-width:760px){.chat-shell{grid-template-columns:minmax(0,1fr)!important;height:calc(100dvh - 290px);min-height:320px}.chat-resizer{display:none}.chat-side{border-right:0}.chat-shell:not(.m-list) .chat-side{display:none}.chat-shell.m-list .chat-main{display:none}.chat-back{display:inline-flex}.chat-conv-last,.chat-conv-top span{display:inline!important}.chat-box{padding-bottom:env(safe-area-inset-bottom)}.chat-tools .form-tip{display:none}.chat-tools .el-button{padding:4px 8px}.chat-box .el-textarea__inner{min-height:56px!important}}
@media(max-width:800px) and (min-width:761px){.chat-resizer{display:none}.chat-shell{grid-template-columns:110px minmax(0,1fr)!important}.chat-conv-last,.chat-conv-top span{display:none}}
</style>
