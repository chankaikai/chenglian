<script setup lang="ts">
import { computed,onMounted,ref } from 'vue'
import { api,http } from '../api/client'
import { useAuth } from '../stores/auth.js'
import { ElMessage,ElMessageBox } from 'element-plus'
import { Folder,Search,Upload,FolderAdd,Grid,List,CopyDocument,Rank,Delete } from '@element-plus/icons-vue'
import ShareDialog from '../components/cloud/ShareDialog.vue'
import RowActions from '../components/cloud/RowActions.vue'
import FilePreview from '../components/chat/FilePreview.vue'
import CloudSaveDialog from '../components/chat/CloudSaveDialog.vue'
import { extOf,fileBadge,previewKind } from '../utils/fileKind'

const auth=useAuth()
const isAdmin=computed(()=>auth.hasRole('ADMIN'))
const tab=ref<'mine'|'dept'|'admin'>('mine')
const space=computed(()=>tab.value==='dept'?'DEPT':'PERSONAL')
const deptName=ref('')
/** 所有云上云请求统一带上空间参数（个人空间 / 部门空间） */
function capi(method:string,url:string,data?:any,params?:any){return api(method,url,data,{...(params||{}),space:space.value})}
const folderId=ref<number|null>(null),crumbs=ref<any[]>([]),folders=ref<any[]>([]),files=ref<any[]>([]),total=ref(0),page=ref(1),keyword=ref(''),loading=ref(false)
const quota=ref(0),used=ref(0),available=ref(0),fileInput=ref<HTMLInputElement>(),picked=ref<Set<string>>(new Set()),uploading=ref(false),viewMode=ref<'grid'|'list'>((()=>{try{return localStorage.getItem('cloudView')==='list'?'list':'grid'}catch{return 'grid'}})())
const rows=computed(()=>[...folders.value.map(f=>({...f,isFolder:true,key:'d'+f.id})),...files.value.map(f=>({...f,isFolder:false,key:'f'+f.id}))])
function gb(n:number){const v=Number(n)||0;if(v>=1073741824)return (v/1073741824).toFixed(2)+' GB';if(v>=1048576)return (v/1048576).toFixed(1)+' MB';return Math.max(0,Math.round(v/1024))+' KB'}
const selection=computed(()=>rows.value.filter(r=>picked.value.has(r.key)))
function setView(v:any){try{localStorage.setItem('cloudView',v)}catch{}}
function toggle(r:any,on?:boolean){const n=new Set(picked.value);const want=on===undefined?!n.has(r.key):on;if(want)n.add(r.key);else n.delete(r.key);picked.value=n}
const allPicked=computed(()=>rows.value.length>0&&rows.value.every(r=>picked.value.has(r.key)))
function toggleAll(){picked.value=allPicked.value?new Set():new Set(rows.value.map(r=>r.key))}
const pct=computed(()=>quota.value?Math.min(100,Math.round(used.value*1000/quota.value)/10):0)
function fmtDate(v:any){return String(v||'').replace('T',' ').slice(0,16)}

async function load(){
  loading.value=true
  try{
    const d:any=await capi('get','/cloud/list',undefined,{folderId:folderId.value??undefined,keyword:keyword.value||undefined,page:page.value,size:50})
    crumbs.value=d.breadcrumb;folders.value=d.folders;files.value=d.items;total.value=d.total;quota.value=d.quota;used.value=d.used;available.value=d.available;picked.value=new Set();if(tab.value==='dept'&&!deptName.value){try{const o:any=await api('get','/cloud/overview',undefined,{space:'DEPT'});deptName.value=o.deptName||''}catch{}}
  }catch{}finally{loading.value=false}
}
function openFolder(id:number|null){folderId.value=id;keyword.value='';page.value=1;load()}
let kt:any=null
function onSearch(){if(kt)clearTimeout(kt);kt=setTimeout(()=>{page.value=1;load()},300)}

async function onUpload(e:Event){
  const list=Array.from((e.target as HTMLInputElement).files||[]);(e.target as HTMLInputElement).value=''
  if(!list.length)return
  uploading.value=true;let ok=0
  for(const f of list){
    if(f.size>100*1024*1024){ElMessage.warning(`「${f.name}」超过 100MB，已跳过`);continue}
    const fd=new FormData();fd.append('file',f);if(folderId.value!=null)fd.append('folderId',String(folderId.value))
    try{await http.post('/cloud/upload',fd,{timeout:120000,params:{space:space.value}});ok++}catch{break}
  }
  uploading.value=false;if(ok)ElMessage.success(`已上传 ${ok} 个文件`);await load()
}
async function newFolder(){
  let name:any
  try{name=await ElMessageBox.prompt('文件夹名称','新建文件夹',{inputPattern:/^.{1,100}$/,inputErrorMessage:'名称为 1～100 个字'})}catch{return}
  try{await capi('post','/cloud/folders',{parentId:folderId.value,name:name.value});await load()}catch{}
}
async function rename(r:any){
  let v:any
  try{v=await ElMessageBox.prompt('新名称','重命名',{inputValue:r.name,inputPattern:/^.{1,150}$/,inputErrorMessage:'名称为 1～150 个字'})}catch{return}
  try{await capi('put',r.isFolder?`/cloud/folders/${r.id}`:`/cloud/files/${r.id}`,{name:v.value});await load()}catch{}
}
function idsOf(list:any[]){return{fileIds:list.filter(x=>!x.isFolder).map(x=>x.id),folderIds:list.filter(x=>x.isFolder).map(x=>x.id)}}
async function remove(list:any[]){
  if(!list.length)return
  try{await ElMessageBox.confirm(`确定删除选中的 ${list.length} 项？文件夹会连同里面的文件一起删除，且不能恢复。`,'删除',{type:'warning',confirmButtonText:'删除'})}catch{return}
  try{await capi('post','/cloud/delete',idsOf(list));ElMessage.success('已删除');await load()}catch{}
}
const picker=ref<{open:boolean,mode:'move'|'copy',items:any[]}>({open:false,mode:'move',items:[]})
function openPicker(mode:'move'|'copy',items:any[]){if(!items.length)return;if(mode==='copy'&&items.some(x=>x.isFolder)){ElMessage.warning('暂不支持复制文件夹，请只选择文件');return}picker.value={open:true,mode,items}}
async function doPick(target:number|null){
  const p=picker.value
  try{
    if(p.mode==='move')await capi('post','/cloud/move',{...idsOf(p.items),targetFolderId:target})
    else await capi('post','/cloud/copy',{fileIds:idsOf(p.items).fileIds,targetFolderId:target})
    picker.value.open=false;ElMessage.success(p.mode==='move'?'已移动':'已复制');await load()
  }catch{}
}
const pv=ref({open:false,id:0,name:'',url:''})
function preview(r:any){
  if(previewKind(extOf(r.name))==='none'){download(r);return}
  pv.value={open:true,id:r.id,name:r.name,url:`/cloud/files/${r.id}/content?space=${space.value}`}
}
async function download(r:any){try{const res=await http.get(`/cloud/files/${r.id}/content`,{responseType:'blob',params:{space:space.value}});const u=URL.createObjectURL(res.data as Blob);const a=document.createElement('a');a.href=u;a.download=r.name;a.click();URL.revokeObjectURL(u)}catch{}}
const shareDlg=ref<any>(null)
function shareRow(r:any){if(tab.value==='dept'){ElMessage.info('部门空间里的文件已经是部门共享的，不需要再生成分享链接');return}shareDlg.value?.open({kind:r.isFolder?'FOLDER':'FILE',id:r.id,name:r.name})}
function openRow(r:any){if(r.isFolder)openFolder(r.id);else preview(r)}

// ---- 管理员：容量管理
const au=ref<any[]>([]),aTotal=ref(0),aPage=ref(1),aKeyword=ref(''),defaultQuota=ref(0),qDialog=ref(false),qUser=ref<any>({}),qGb=ref(20)
async function loadAdmin(){try{const d:any=await api('get','/cloud/admin/users',undefined,{keyword:aKeyword.value||undefined,page:aPage.value,size:20});au.value=d.items;aTotal.value=d.total;defaultQuota.value=d.defaultQuota}catch{}}
let at:any=null
function onAdminSearch(){if(at)clearTimeout(at);at=setTimeout(()=>{aPage.value=1;loadAdmin()},300)}
function editQuota(u:any){qUser.value=u;qGb.value=Math.round(Number(u.quota)/1073741824*100)/100;qDialog.value=true}
async function saveQuota(){try{await api('put','/cloud/admin/quota',{userId:qUser.value.id,quotaGb:qGb.value});qDialog.value=false;ElMessage.success('已调整');await loadAdmin()}catch{}}
async function release(u:any){
  try{await ElMessageBox.confirm(`释放「${u.realName||u.username}」的云上云空间？其全部文件和文件夹会被永久删除。`,'释放空间',{type:'warning',confirmButtonText:'释放'})}catch{return}
  try{const d:any=await api('delete',`/cloud/admin/users/${u.id}/space`);ElMessage.success(`已释放，共 ${d.released} 个文件`);await loadAdmin()}catch{}
}
function switchTab(t:any){if(t==='admin')loadAdmin();else{folderId.value=null;keyword.value='';page.value=1;load()}}
onMounted(load)
</script>
<template>
  <div class="page">
    <div class="page-head"><div><h2>云上云</h2><p v-if="tab==='dept'">{{deptName}} 的共享空间：本部门成员都能查看、上传、新建文件夹；删除、移动、重命名需要主管及以上</p><p v-else>你的个人网盘：容量只是上限，随使用逐步占用；可以把群聊里的文件直接存进来</p></div>
      <el-radio-group v-model="tab" @change="switchTab"><el-radio-button value="mine">我的云盘</el-radio-button><el-radio-button value="dept">部门空间</el-radio-button><el-radio-button v-if="isAdmin" value="admin">空间管理</el-radio-button></el-radio-group></div>

    <template v-if="tab!=='admin'">
      <div class="section-card cloud-quota">
        <div class="cloud-quota-text"><b>{{gb(used)}}</b> / {{gb(quota)}}<span class="form-tip">　可用 {{gb(available)}}</span></div>
        <el-progress :percentage="pct" :stroke-width="10" :status="pct>=90?'exception':undefined" :show-text="false"/>
      </div>
      <div class="section-card">
        <div class="cloud-bar">
          <div class="cloud-crumb"><a @click="openFolder(null)">全部文件</a><template v-for="c in crumbs" :key="c.id"><span>/</span><a @click="openFolder(c.id)">{{c.name}}</a></template></div>
          <span style="flex:1"></span>
          <el-input v-model="keyword" clearable placeholder="搜索文件或文件夹" :prefix-icon="Search" style="width:220px" @input="onSearch"/>
          <el-radio-group v-model="viewMode" size="default" @change="setView"><el-radio-button value="grid"><el-icon><Grid/></el-icon></el-radio-button><el-radio-button value="list"><el-icon><List/></el-icon></el-radio-button></el-radio-group>
          <el-button type="primary" :icon="Upload" :loading="uploading" @click="fileInput?.click()">上传文件</el-button>
          <el-button :icon="FolderAdd" @click="newFolder">新建文件夹</el-button>
          <el-button v-if="tab==='mine'" @click="shareDlg?.open(null)">我的分享</el-button>
          <input ref="fileInput" type="file" multiple hidden @change="onUpload"/>
        </div>
        <ShareDialog ref="shareDlg"/>
        <div v-if="selection.length" class="cloud-batch"><span>已选 {{selection.length}} 项</span><el-button size="small" round :icon="CopyDocument" @click="openPicker('copy',selection)">复制到</el-button><el-button size="small" round :icon="Rank" @click="openPicker('move',selection)">移动到</el-button><el-button size="small" round type="danger" plain :icon="Delete" @click="remove(selection)">删除</el-button><el-button size="small" round text @click="picked=new Set()">取消选择</el-button></div>
        <div v-if="viewMode==='grid'" v-loading="loading" class="cloud-grid">
          <div v-for="row in rows" :key="row.key" class="cloud-card" :class="{picked:picked.has(row.key)}" @click="openRow(row)">
            <el-checkbox class="cc-check" :model-value="picked.has(row.key)" @click.stop @change="(v:any)=>toggle(row,!!v)"/>
            <div class="cc-icon"><el-icon v-if="row.isFolder" :size="46" color="#f0b429"><Folder/></el-icon><span v-else class="file-badge cc-badge" :style="{background:fileBadge(row.ext||'').color}">{{fileBadge(row.ext||'').label}}</span></div>
            <div class="cc-name" :title="row.name">{{row.name}}</div>
            <div class="cc-meta">{{row.isFolder?(row.fileCount!=null?row.fileCount+' 个文件':'文件夹'):gb(row.size)}}<template v-if="row.sourceConvId"> · 来自聊天</template></div>
            <RowActions class="cc-actions" :is-folder="row.isFolder" :can-preview="!row.isFolder&&previewKind(extOf(row.name))!=='none'" @preview="preview(row)" @download="download(row)" @rename="rename(row)" @copy="openPicker('copy',[row])" @move="openPicker('move',[row])" @share="shareRow(row)" @remove="remove([row])"/>
          </div>
          <div v-if="!rows.length&&!loading" class="cloud-empty">这里还没有文件</div>
        </div>
        <el-table v-else v-loading="loading" :data="rows" row-key="key" class="glass-table" empty-text="这里还没有文件" @row-dblclick="openRow">
          <el-table-column width="44"><template #header><el-checkbox :model-value="allPicked" @change="toggleAll"/></template><template #default="{row}"><el-checkbox :model-value="picked.has(row.key)" @change="(v:any)=>toggle(row,!!v)"/></template></el-table-column>
          <el-table-column label="名称" min-width="260"><template #default="{row}">
            <div class="cloud-name" @click="openRow(row)"><el-icon v-if="row.isFolder" :size="26" color="#f0b429"><Folder/></el-icon><span v-else class="file-badge" :style="{background:fileBadge(row.ext||'').color}">{{fileBadge(row.ext||'').label}}</span><span>{{row.name}}</span><el-tag v-if="row.sourceConvId" size="small" effect="plain" type="info">来自聊天</el-tag></div></template></el-table-column>
          <el-table-column label="大小" width="110"><template #default="{row}">{{row.isFolder?(row.fileCount!=null?row.fileCount+' 个文件':'—'):gb(row.size)}}</template></el-table-column>
          <el-table-column label="时间" width="150"><template #default="{row}">{{fmtDate(row.createdAt)}}</template></el-table-column>
          <el-table-column label="操作" width="230"><template #default="{row}">
            <RowActions :is-folder="row.isFolder" :can-preview="!row.isFolder&&previewKind(extOf(row.name))!=='none'" @preview="preview(row)" @download="download(row)" @rename="rename(row)" @copy="openPicker('copy',[row])" @move="openPicker('move',[row])" @share="shareRow(row)" @remove="remove([row])"/></template></el-table-column>
        </el-table>
        <el-pagination v-model:current-page="page" :page-size="50" :total="total" layout="total, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="load"/>
      </div>
    </template>

    <div v-else class="section-card">
      <div style="display:flex;gap:10px;margin-bottom:14px;align-items:center;flex-wrap:wrap"><el-input v-model="aKeyword" clearable placeholder="按账号或姓名搜索" :prefix-icon="Search" style="width:260px" @input="onAdminSearch"/><span class="form-tip">默认容量 {{gb(defaultQuota)}}；容量只是上限，不会预先占用磁盘</span></div>
      <el-table :data="au" class="glass-table" empty-text="没有用户">
        <el-table-column prop="username" label="账号" width="140"/><el-table-column prop="realName" label="姓名" width="120"/>
        <el-table-column label="状态" width="90"><template #default="{row}"><el-tag :type="row.status===1?'success':'info'" size="small">{{row.status===1?'启用':'已停用'}}</el-tag></template></el-table-column>
        <el-table-column label="已用 / 容量" min-width="220"><template #default="{row}"><div>{{gb(row.used)}} / {{gb(row.quota)}}<span class="form-tip">　{{row.fileCount}} 个文件</span></div><el-progress :percentage="Math.min(100,Math.round(row.used*100/row.quota))" :stroke-width="6" :show-text="false"/></template></el-table-column>
        <el-table-column label="操作" width="200"><template #default="{row}"><el-button text type="primary" size="small" @click="editQuota(row)">调整容量</el-button><el-button v-if="row.status!==1" text type="danger" size="small" @click="release(row)">释放空间</el-button></template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="aPage" :page-size="20" :total="aTotal" layout="total, prev, pager, next" background style="margin-top:14px;justify-content:flex-end" @current-change="loadAdmin"/>
    </div>

    <FilePreview v-model="pv.open" :message-id="pv.id" :name="pv.name" :url="pv.url" :can-download="true" @download="download({id:pv.id,name:pv.name})"/>
    <CloudSaveDialog v-model="picker.open" :fixed-space="space" :title="picker.mode==='move'?'移动到':'复制到'" confirm-text="选择此位置" :exclude-ids="picker.items.filter(x=>x.isFolder).map(x=>x.id)" @confirm="doPick"/>
    <el-dialog :close-on-click-modal="false" append-to-body v-model="qDialog" title="调整云上云容量" width="380px"><p style="margin-top:0">{{qUser.realName||qUser.username}}　已用 {{gb(qUser.used)}}</p><el-input-number v-model="qGb" :min="0.1" :max="1024" :step="1" :precision="2"/> GB<template #footer><el-button @click="qDialog=false">取消</el-button><el-button type="primary" @click="saveQuota">保存</el-button></template></el-dialog>
  </div>
</template>
<style>
.cloud-quota{margin-bottom:14px}.cloud-quota-text{margin-bottom:8px;font-size:14px}
.cloud-bar{display:flex;gap:10px;align-items:center;flex-wrap:wrap;margin-bottom:12px}.cloud-crumb{display:flex;gap:6px;align-items:center;font-size:14px}.cloud-crumb a{cursor:pointer;color:#536dfe}.cloud-crumb span{color:#a0a9bd}
.cloud-batch{display:flex;gap:8px;align-items:center;margin-bottom:10px;padding:8px 12px;background:#eef1ff;border-radius:10px;font-size:13px}
.cloud-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(168px,1fr));gap:14px;min-height:120px}
.cloud-card{position:relative;border:1px solid #e8ecf5;border-radius:14px;padding:16px 12px 12px;background:#fff;text-align:center;cursor:pointer;transition:all .15s}
.cloud-card:hover{box-shadow:0 8px 22px rgba(70,90,160,.14);transform:translateY(-2px);border-color:#d3dbf6}.cloud-card.picked{border-color:#536dfe;background:#f4f6ff}
.cc-check{position:absolute;left:10px;top:6px;opacity:0;transition:opacity .15s}.cloud-card:hover .cc-check,.cloud-card.picked .cc-check{opacity:1}
.cc-icon{height:56px;display:flex;align-items:center;justify-content:center;margin-bottom:8px}.cc-badge{width:40px;height:46px;font-size: 12px;border-radius:8px}
.cc-name{font-size:13px;font-weight:600;color:#2a3553;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.cc-meta{font-size: 12px;color:#98a3bb;margin:3px 0 10px}
.cc-actions{opacity:0;transition:opacity .15s;justify-content:center;flex-wrap:wrap}.cloud-card:hover .cc-actions{opacity:1}
@media(hover:none){.cc-actions,.cc-check{opacity:1}}
@media(max-width:760px){.cloud-grid{grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}.cloud-card{padding:12px 8px 10px}.cloud-bar{gap:6px}.cloud-batch{flex-wrap:wrap}}
.cloud-empty{grid-column:1/-1;text-align:center;color:#98a3bb;padding:40px 0}
.file-badge{border-radius:6px;color:#fff;font-weight:700;display:grid;place-items:center;flex:none}
.cloud-name{display:flex;gap:10px;align-items:center;cursor:pointer}.cloud-name .file-badge{width:28px;height:32px;font-size:9px}
</style>
