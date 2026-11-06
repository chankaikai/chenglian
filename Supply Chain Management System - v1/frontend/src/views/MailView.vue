<script setup lang="ts">
import { computed,onBeforeUnmount,onMounted,ref } from 'vue'
import { api,http } from '../api/client'
import { useAuth } from '../stores/auth'
import { ElMessage } from 'element-plus'
import { Paperclip,EditPen,Refresh } from '@element-plus/icons-vue'

const auth=useAuth()
const canSend=computed(()=>auth.hasPermission('mail:send')),canReply=computed(()=>auth.hasPermission('mail:reply'))
const tab=ref<'inbox'|'sent'>('inbox'),rows=ref<any[]>([]),loading=ref(false),page=ref(1),size=ref(20),total=ref(0),unreadOnly=ref(false)
const EXT_OK=['jpg','jpeg','png','webp','gif','pdf','doc','docx','xls','xlsx','ppt','pptx','txt','zip']
function fmt(v:any){return String(v||'').replace('T',' ').slice(0,16)}
function sizeText(n:any){const v=Number(n)||0;return v>1048576?(v/1048576).toFixed(1)+' MB':Math.max(1,Math.round(v/1024))+' KB'}
async function refreshUnread(){try{const d:any=await api('get','/mail/unread');window.dispatchEvent(new CustomEvent('scm-mail-unread',{detail:d.count}))}catch{}}
async function load(){loading.value=true;try{const d:any=tab.value==='inbox'?await api('get','/mail/inbox',undefined,{unreadOnly:unreadOnly.value,page:page.value,size:size.value}):await api('get','/mail/sent',undefined,{page:page.value,size:size.value});rows.value=d.items;total.value=d.total;if(tab.value==='inbox')refreshUnread()}finally{loading.value=false}}
function reload(){page.value=1;load()}

// ---- 附件选择（写信和回复共用）
function pickFiles(list:FileList|null,target:File[]){
  for(const f of Array.from(list||[])){
    const ext=(f.name.split('.').pop()||'').toLowerCase(),img=['jpg','jpeg','png','webp','gif'].includes(ext)
    if(!EXT_OK.includes(ext)){ElMessage.warning(`「${f.name}」类型不支持，仅支持图片和 pdf、Word、Excel、PowerPoint、txt、zip`);continue}
    if(f.size>(img?10:30)*1024*1024){ElMessage.warning(`「${f.name}」超过大小限制（图片 10MB，其他 30MB）`);continue}
    if(target.length>=5){ElMessage.warning('一封信最多 5 个附件');break}
    target.push(f)
  }
}

// ---- 写信
const composeOpen=ref(false),sending=ref(false),opts=ref<any>({departments:[],users:[],isAdmin:false}),cFiles=ref<File[]>([]),cInput=ref<HTMLInputElement>()
const form=ref<any>({subject:'',body:'',scopeType:'ALL',deptIds:[],userIds:[]})
async function openCompose(){
  form.value={subject:'',body:'',scopeType:'USERS',deptIds:[],userIds:[]};cFiles.value=[]
  try{opts.value=await api('get','/mail/options')}catch{return}
  composeOpen.value=true
}
async function sendMail(){
  const f=form.value
  if(!String(f.subject).trim()){ElMessage.warning('请填写主题');return}
  if(!String(f.body).trim()){ElMessage.warning('请填写正文');return}
  if(f.scopeType==='DEPT'&&!f.deptIds.length){ElMessage.warning('请选择至少一个部门');return}
  if(f.scopeType==='USERS'&&!f.userIds.length){ElMessage.warning('请选择至少一位收件人');return}
  const fd=new FormData();fd.append('subject',f.subject);fd.append('body',f.body);fd.append('scopeType',f.scopeType);fd.append('deptIds',f.deptIds.join(','));fd.append('userIds',f.userIds.join(','))
  for(const x of cFiles.value)fd.append('files',x)
  sending.value=true
  try{const r=await http.post('/mail',fd,{timeout:120000});ElMessage.success(`已发送，共 ${r.data.data.recipients} 位收件人`);composeOpen.value=false;tab.value='sent';reload()}catch{}finally{sending.value=false}
}

// ---- 详情与回复
const detailOpen=ref(false),thread=ref<any[]>([]),replyText=ref(''),rFiles=ref<File[]>([]),rInput=ref<HTMLInputElement>(),detailLoading=ref(false)
const replyTarget=computed(()=>{for(let i=thread.value.length-1;i>=0;i--)if(thread.value[i].canReply)return thread.value[i];return null})
async function open(row:any){
  detailOpen.value=true;detailLoading.value=true;replyText.value='';rFiles.value=[];thread.value=[]
  try{const d:any=await api('get',`/mail/${row.id}`);thread.value=d.items}catch{detailOpen.value=false}finally{detailLoading.value=false}
  if(tab.value==='inbox'){row.isRead=true;refreshUnread()}
}
async function sendReply(){
  const t=replyTarget.value;if(!t)return
  if(!replyText.value.trim()){ElMessage.warning('请填写回复内容');return}
  const fd=new FormData();fd.append('body',replyText.value)
  for(const x of rFiles.value)fd.append('files',x)
  sending.value=true
  try{await http.post(`/mail/${t.id}/reply`,fd,{timeout:120000});ElMessage.success('已回复');const d:any=await api('get',`/mail/${t.id}`);thread.value=d.items;replyText.value='';rFiles.value=[]}catch{}finally{sending.value=false}
}
async function download(a:any){
  try{const r=await http.get(`/mail/attachments/${a.id}`,{responseType:'blob'});const u=URL.createObjectURL(r.data as Blob);const l=document.createElement('a');l.href=u;l.download=a.name;l.click();URL.revokeObjectURL(u)}catch{}
}
function onBadges(e:Event){const d=(e as CustomEvent).detail;if(d.prev&&d.mail>d.prev.mail&&tab.value==='inbox'&&page.value===1&&!detailOpen.value&&!composeOpen.value)load()}
onMounted(()=>{load();window.addEventListener('scm-badges',onBadges)});onBeforeUnmount(()=>window.removeEventListener('scm-badges',onBadges))
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>站内信</h2><p>管理员、经理向下级发送通知和资料，收件人可以回复；支持图片、文档和压缩包附件</p></div>
      <div style="display:flex;gap:8px"><el-button @click="load"><el-icon><Refresh/></el-icon>刷新</el-button><el-button v-if="canSend" type="primary" :icon="EditPen" @click="openCompose">写信</el-button></div></div>
    <div class="section-card">
      <div style="display:flex;gap:12px;align-items:center;margin-bottom:14px;flex-wrap:wrap">
        <el-radio-group v-model="tab" @change="reload"><el-radio-button value="inbox">收件箱</el-radio-button><el-radio-button v-if="canSend" value="sent">已发送</el-radio-button></el-radio-group>
        <el-checkbox v-if="tab==='inbox'" v-model="unreadOnly" @change="reload">只看未读</el-checkbox>
      </div>
      <el-table v-loading="loading" :data="rows" class="glass-table" empty-text="暂无站内信" style="cursor:pointer" @row-click="open">
        <el-table-column v-if="tab==='inbox'" width="26"><template #default="{row}"><span v-if="!row.isRead" class="mail-dot"></span></template></el-table-column>
        <el-table-column :label="tab==='inbox'?'发件人':'收件人'" width="170"><template #default="{row}">{{tab==='inbox'?row.senderName:(row.recipientNames||'—')}}<span v-if="tab==='sent'&&row.recipientCount>1" class="form-tip">（共 {{row.recipientCount}} 人）</span></template></el-table-column>
        <el-table-column label="主题" min-width="300"><template #default="{row}"><b :style="{fontWeight:tab==='inbox'&&!row.isRead?700:500}">{{row.subject}}</b><el-icon v-if="row.hasAttachment" style="margin-left:6px;color:#8a95ad"><Paperclip/></el-icon><div class="form-tip mail-preview">{{row.preview}}</div></template></el-table-column>
        <el-table-column v-if="tab==='sent'" label="已读" width="110"><template #default="{row}">{{row.readCount}} / {{row.recipientCount}}</template></el-table-column>
        <el-table-column label="时间" width="150"><template #default="{row}">{{fmt(row.createdAt)}}</template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="page" v-model:page-size="size" :total="total" :page-sizes="[20,50]" layout="total, sizes, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="load" @size-change="reload"/>
    </div>

    <el-dialog v-model="composeOpen" title="写信" width="640px" :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="发送范围">
          <el-radio-group v-model="form.scopeType"><el-radio-button value="USERS">指定人员</el-radio-button><el-radio-button value="DEPT">指定部门（含下级部门）</el-radio-button><el-radio-button value="ALL">{{opts.isAdmin?'全系统':'全部可发送对象'}}</el-radio-button></el-radio-group>
          <div class="form-tip" style="width:100%">{{opts.isAdmin?'管理员可发给全系统（含其他管理员）、任意部门或指定人员。':'经理可以发给同级（其他经理）和自己负责部门里的业务员，不能发给管理员。'}}可选范围共 {{opts.poolSize}} 人。</div>
        </el-form-item>
        <el-form-item v-if="form.scopeType==='DEPT'" label="选择部门"><el-select v-model="form.deptIds" multiple filterable collapse-tags collapse-tags-tooltip placeholder="选择一个或多个部门" style="width:100%"><el-option v-for="d in opts.departments" :key="d.id" :label="d.name" :value="d.id"/></el-select></el-form-item>
        <el-form-item v-if="form.scopeType==='USERS'" label="收件人"><el-select v-model="form.userIds" multiple filterable collapse-tags collapse-tags-tooltip :max-collapse-tags="4" placeholder="按姓名搜索并选择" style="width:100%"><el-option v-for="u in opts.users" :key="u.id" :label="u.name+(u.dept_name?'（'+u.dept_name+'）':'')" :value="u.id"/></el-select></el-form-item>
        <el-form-item label="主题"><el-input v-model="form.subject" maxlength="100" show-word-limit/></el-form-item>
        <el-form-item label="正文"><el-input v-model="form.body" type="textarea" :rows="7" maxlength="5000" show-word-limit/></el-form-item>
        <el-form-item label="附件">
          <div style="width:100%"><el-button :icon="Paperclip" @click="cInput?.click()">添加附件</el-button><span class="form-tip" style="margin-left:8px">最多 5 个；图片 ≤10MB，pdf、Word、Excel、PowerPoint、txt、zip ≤30MB</span>
            <input ref="cInput" type="file" multiple hidden @change="(e:any)=>{pickFiles(e.target.files,cFiles);e.target.value=''}"/>
            <div v-for="(f,i) in cFiles" :key="i" class="mail-file">{{f.name}} <span class="form-tip">{{sizeText(f.size)}}</span> <a @click="cFiles.splice(i,1)">移除</a></div></div>
        </el-form-item>
      </el-form>
      <template #footer><el-button @click="composeOpen=false">取消</el-button><el-button type="primary" :loading="sending" @click="sendMail">发送</el-button></template>
    </el-dialog>

    <el-dialog v-model="detailOpen" :title="thread.length?thread[0].subject:'站内信'" width="680px">
      <div v-loading="detailLoading" style="min-height:120px">
        <div v-for="m in thread" :key="m.id" class="mail-msg" :class="{mine:m.mine}">
          <div class="mail-msg-head"><b>{{m.mine?'我':m.senderName}}</b><span class="form-tip">{{fmt(m.createdAt)}}</span></div>
          <div v-if="m.mine&&m.recipients" class="form-tip">收件人：{{m.recipients.map((r:any)=>r.name+(r.isRead?'（已读）':'（未读）')).join('、')}}<template v-if="m.recipientTotal>m.recipients.length">…等 {{m.recipientTotal}} 人</template></div>
          <div class="mail-body">{{m.body}}</div>
          <div v-for="a in m.attachments" :key="a.id" class="mail-file"><el-icon><Paperclip/></el-icon> <a @click="download(a)">{{a.name}}</a> <span class="form-tip">{{sizeText(a.size)}}</span></div>
        </div>
        <div v-if="replyTarget&&canReply" class="mail-reply">
          <div class="form-tip" style="margin-bottom:6px">回复给 {{replyTarget.senderName}}</div>
          <el-input v-model="replyText" type="textarea" :rows="4" maxlength="5000" show-word-limit placeholder="输入回复内容"/>
          <div style="margin-top:8px;display:flex;gap:10px;align-items:center;flex-wrap:wrap"><el-button :icon="Paperclip" @click="rInput?.click()">添加附件</el-button>
            <input ref="rInput" type="file" multiple hidden @change="(e:any)=>{pickFiles(e.target.files,rFiles);e.target.value=''}"/>
            <span v-for="(f,i) in rFiles" :key="i" class="mail-file" style="margin:0">{{f.name}} <a @click="rFiles.splice(i,1)">移除</a></span>
            <el-button type="primary" style="margin-left:auto" :loading="sending" @click="sendReply">发送回复</el-button></div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>
<style>
.mail-dot{display:inline-block;width:8px;height:8px;border-radius:50%;background:#fa737d}
.mail-preview{white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:520px}
.mail-msg{border:1px solid rgba(124,145,194,.2);border-radius:12px;padding:12px 14px;margin-bottom:12px;background:#fff}
.mail-msg.mine{background:#F2F3F5}
.mail-msg-head{display:flex;justify-content:space-between;margin-bottom:6px}
.mail-body{white-space:pre-wrap;word-break:break-word;line-height:1.7;font-size:14px;margin:6px 0}
.mail-file{font-size:12px;margin:4px 0;display:flex;align-items:center;gap:6px}
.mail-file a{color:#536dfe;cursor:pointer}
.mail-reply{border-top:1px dashed rgba(124,145,194,.35);padding-top:12px;margin-top:6px}
</style>
