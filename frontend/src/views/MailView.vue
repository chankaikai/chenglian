<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Edit, Search, Star, StarFilled, Paperclip, Delete } from '@element-plus/icons-vue'
import { useRoute } from 'vue-router'
import http from '../api/http'
import { useAuth } from '../stores/auth'

const auth = useAuth()
const route = useRoute()
const box = ref('inbox')
const keyword = ref('')
const list = ref({ items: [], total: 0 })
const page = ref(1)
const loading = ref(false)
const cur = ref(null)           // 当前打开的会话
const batch = ref(null)         // 已发送：某一批详情
const isAdmin = computed(() => (auth.user?.roles || []).includes('ADMIN'))
const IMG = ['jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp']
let timer = null

function fmtSize(n) { n = Number(n || 0); return n < 1024 ? n + ' B' : n < 1048576 ? (n / 1024).toFixed(1) + ' KB' : (n / 1048576).toFixed(1) + ' MB' }
function fmtTime(t) { return t ? String(t).replace('T', ' ').slice(0, 16) : '' }

async function load() {
  loading.value = true
  try { list.value = await http.get('/mail/list', { params: { box: box.value, keyword: keyword.value, page: page.value, size: 30 } }) } catch { /* 拦截器已提示 */ } finally { loading.value = false }
}
function setBox(b) { box.value = b; page.value = 1; cur.value = null; batch.value = null; load() }
async function open(row) {
  try { cur.value = await http.get(`/mail/threads/${row.id}`); batch.value = null; row.unread = 0; window.dispatchEvent(new CustomEvent('scm-mail-refresh')) } catch { /* 同上 */ }
}
async function openBatch(row) {
  try { batch.value = { ...(await http.get(`/mail/batches/${row.batchId}`)), batchId: row.batchId }; cur.value = null } catch { /* 同上 */ }
}
async function toggleStar() {
  const on = !cur.value.star
  await http.post(`/mail/threads/${cur.value.id}/star`, { on })
  cur.value.star = on; load()
}
async function removeThread(row) {
  try { await ElMessageBox.confirm('删除后只对你自己生效，对方仍可看到。确定删除吗？', '删除邮件', { type: 'warning' }) } catch { return }
  await http.post('/mail/delete', { ids: [row.id] })
  if (cur.value && cur.value.id === row.id) cur.value = null
  load(); window.dispatchEvent(new CustomEvent('scm-mail-refresh'))
}
async function removeBatch(row) {
  try { await ElMessageBox.confirm('删除这封已发送邮件吗？收件人那边不受影响。', '删除已发送', { type: 'warning' }) } catch { return }
  await http.delete(`/mail/batches/${row.batchId}`)
  batch.value = null; load()
}

async function fetchBlob(att) {
  const r = await fetch(`/api/mail/attachments/${att.id}/content`, { headers: { Authorization: `Bearer ${localStorage.getItem('token')}` } })
  if (!r.ok) { try { ElMessage.error((await r.json()).message || '下载失败') } catch { ElMessage.error('下载失败') } return null }
  return r.blob()
}
async function openAtt(att) {
  const b = await fetchBlob(att); if (!b) return
  const url = URL.createObjectURL(b)
  if (IMG.includes(att.ext)) { window.open(url, '_blank'); return }
  const a = document.createElement('a'); a.href = url; a.download = att.name; a.click(); setTimeout(() => URL.revokeObjectURL(url), 5000)
}

// ---------------- 写信 / 回复
const composeOpen = ref(false)
const form = reactive({ scope: 'USERS', userIds: [], deptIds: [], subject: '', body: '' })
const atts = ref([])
const uploading = ref(0)
const sending = ref(false)
const userOpts = ref([])
const depts = ref([])
const reply = reactive({ body: '' })
const replyAtts = ref([])

const deptTree = computed(() => {
  const m = new Map(depts.value.map(d => [d.id, { value: d.id, label: d.name, children: [] }]))
  const roots = []
  for (const d of depts.value) { const n = m.get(d.id), p = m.get(d.parentId); if (p) p.children.push(n); else roots.push(n) }
  return roots
})
async function searchUsers(q) {
  try { userOpts.value = (await http.get('/mail/users', { params: { keyword: q } })).items } catch { /* 同上 */ }
}
async function openCompose(prefill) {
  Object.assign(form, { scope: 'USERS', userIds: [], deptIds: [], subject: '', body: '' })
  try { atts.value = (await http.get('/mail/attachments/pending')).items } catch { atts.value = [] }   // 之前上传/从 Nexus 带来的未发附件
  await searchUsers('')
  if (isAdmin.value && !depts.value.length) { try { depts.value = (await http.get('/mail/depts')).items } catch { /* 同上 */ } }
  if (prefill) { form.userIds = [prefill.id]; if (!userOpts.value.find(u => u.id === prefill.id)) userOpts.value.push(prefill) }
  composeOpen.value = true
}

const OK_MEDIA = ['jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp', 'mp4', 'mov', 'avi', 'mkv', 'webm']
const OK_DOC = ['pdf', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'txt', 'zip']
function checkFile(f, target) {
  const ext = (f.name.split('.').pop() || '').toLowerCase()
  if (target.length + uploading.value >= 9) { ElMessage.warning('每封邮件最多 9 个附件'); return false }
  if (OK_MEDIA.includes(ext)) { if (f.size > 50 * 1048576) { ElMessage.warning('图片和视频不能超过 50MB'); return false } }
  else if (OK_DOC.includes(ext)) { if (f.size > 100 * 1048576) { ElMessage.warning('文档类附件不能超过 100MB'); return false } }
  else { ElMessage.warning('仅支持图片、视频、pdf、Word、Excel、PowerPoint、txt、zip'); return false }
  return true
}
async function doUpload(opt, target) {
  uploading.value++
  try {
    const fd = new FormData(); fd.append('file', opt.file)
    const d = await http.post('/mail/attachments', fd, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 0 })
    target.push(d)
  } catch { /* 拦截器已提示 */ } finally { uploading.value-- }
}
async function dropAtt(target, a) {
  try { await http.delete(`/mail/attachments/${a.id}`) } catch { /* 忽略 */ }
  target.splice(target.indexOf(a), 1)
}

async function send() {
  if (uploading.value) return ElMessage.warning('附件还在上传，请稍候')
  sending.value = true
  try {
    const d = await http.post('/mail/send', { ...form, attachmentIds: atts.value.map(a => a.id) })
    ElMessage.success(`已发送给 ${d.recipients} 人`)
    composeOpen.value = false; atts.value = []
    if (box.value === 'sent') load()
  } catch { /* 同上 */ } finally { sending.value = false }
}
async function sendReply() {
  if (uploading.value) return ElMessage.warning('附件还在上传，请稍候')
  if (!reply.body.trim()) return ElMessage.warning('请输入回复内容')
  try {
    await http.post(`/mail/threads/${cur.value.id}/reply`, { body: reply.body, attachmentIds: replyAtts.value.map(a => a.id) })
    reply.body = ''; replyAtts.value = []
    cur.value = await http.get(`/mail/threads/${cur.value.id}`); load()
  } catch { /* 同上 */ }
}

onMounted(async () => {
  load(); timer = setInterval(() => { if (!document.hidden) load() }, 30000)
  if (route.query.compose) {   // 从 Nexus 带着附件过来写信
    await openCompose()
  }
})
onBeforeUnmount(() => clearInterval(timer))
</script>

<template>
  <div class="mail">
    <aside class="mail-side section-card">
      <el-button type="primary" size="large" :icon="Edit" class="mail-new" @click="openCompose()">写信</el-button>
      <div class="mail-nav" :class="{ on: box === 'inbox' }" @click="setBox('inbox')">收件箱</div>
      <div class="mail-nav" :class="{ on: box === 'sent' }" @click="setBox('sent')">已发送</div>
      <div class="mail-nav" :class="{ on: box === 'star' }" @click="setBox('star')">星标邮件</div>
      <p class="form-tip" style="margin-top:14px">同一封信和对方的回复会合并成一个会话。</p>
    </aside>

    <section class="mail-list section-card">
      <el-input v-model="keyword" placeholder="搜索主题 / 联系人" :prefix-icon="Search" clearable @keyup.enter="page = 1; load()" @clear="page = 1; load()" />
      <div v-loading="loading" class="mail-rows">
        <template v-if="box !== 'sent'">
          <div v-for="r in list.items" :key="r.id" class="mail-row" :class="{ unread: r.unread > 0, sel: cur && cur.id === r.id }" @click="open(r)">
            <div class="mr-top"><b>{{ r.peerName }}</b><span>{{ fmtTime(r.lastAt) }}</span></div>
            <div class="mr-sub"><el-tag v-if="r.kind === 'BROADCAST'" size="small" type="warning" effect="plain">通知</el-tag> {{ r.subject }}
              <el-icon v-if="r.attachCount > 0"><Paperclip /></el-icon><el-badge v-if="r.unread > 0" :value="r.unread" class="mr-badge" /></div>
            <div class="mr-snip">{{ r.snippet }}</div>
          </div>
        </template>
        <template v-else>
          <div v-for="r in list.items" :key="r.batchId" class="mail-row" :class="{ sel: batch && batch.batchId === r.batchId, unread: r.unread > 0 }" @click="openBatch(r)">
            <div class="mr-top"><b>{{ r.recipientCount > 1 ? r.names + ' 等 ' + r.recipientCount + ' 人' : r.names }}</b><span>{{ fmtTime(r.createdAt) }}</span></div>
            <div class="mr-sub"><el-tag v-if="r.kind === 'BROADCAST'" size="small" type="warning" effect="plain">群发</el-tag> {{ r.subject }}</div>
            <div class="mr-snip">已读 {{ r.readCount }}/{{ r.recipientCount }} · 回复 {{ r.repliedCount }}</div>
          </div>
        </template>
        <div v-if="!list.items.length && !loading" class="empty-state"><b>这里还没有邮件</b></div>
      </div>
      <el-pagination v-if="list.total > 30" v-model:current-page="page" :page-size="30" :total="list.total" layout="prev, pager, next" small @current-change="load" />
    </section>

    <section class="mail-view section-card">
      <template v-if="cur">
        <div class="mv-head">
          <div><h3>{{ cur.subject }}</h3><p class="form-tip">与 {{ cur.peerName }}<span v-if="cur.peerDept">（{{ cur.peerDept }}）</span>的会话</p></div>
          <div>
            <el-button text :icon="cur.star ? StarFilled : Star" @click="toggleStar">{{ cur.star ? '取消星标' : '星标' }}</el-button>
            <el-button text type="danger" :icon="Delete" @click="removeThread(cur)">删除</el-button>
          </div>
        </div>
        <div class="mv-msgs">
          <div v-for="m in cur.messages" :key="m.id" class="mv-msg" :class="{ mine: m.mine }">
            <div class="mv-who"><b>{{ m.mine ? '我' : m.senderName }}</b><span>{{ fmtTime(m.createdAt) }}</span></div>
            <div class="mv-body">{{ m.body }}</div>
            <div v-if="m.attachments.length" class="mv-atts"><a v-for="a in m.attachments" :key="a.id" class="mv-att" @click="openAtt(a)"><el-icon><Paperclip /></el-icon> {{ a.name }} <i>{{ fmtSize(a.size) }}</i></a></div>
          </div>
        </div>
        <div v-if="cur.peerActive" class="mv-reply">
          <el-input v-model="reply.body" type="textarea" :rows="3" maxlength="20000" placeholder="回复…" />
          <div class="mv-atts"><span v-for="a in replyAtts" :key="a.id" class="mv-att">{{ a.name }} <i>{{ fmtSize(a.size) }}</i> <b @click="dropAtt(replyAtts, a)">×</b></span></div>
          <div class="mv-actions">
            <el-upload :show-file-list="false" multiple :before-upload="f => checkFile(f, replyAtts)" :http-request="o => doUpload(o, replyAtts)"><el-button :icon="Paperclip" :loading="uploading > 0">添加附件</el-button></el-upload>
            <el-button type="primary" @click="sendReply">发送回复</el-button>
          </div>
        </div>
        <p v-else class="form-tip">对方账号已停用，无法继续回复。</p>
      </template>

      <template v-else-if="batch">
        <div class="mv-head"><div><h3>{{ batch.subject }}</h3><p class="form-tip">{{ fmtTime(batch.createdAt) }} 发出，共 {{ batch.recipients.length }} 位收件人</p></div>
          <el-button text type="danger" :icon="Delete" @click="removeBatch(batch)">删除</el-button></div>
        <div class="mv-body" style="margin-bottom:10px">{{ batch.body }}</div>
        <div v-if="batch.attachments.length" class="mv-atts"><a v-for="a in batch.attachments" :key="a.id" class="mv-att" @click="openAtt(a)"><el-icon><Paperclip /></el-icon> {{ a.name }} <i>{{ fmtSize(a.size) }}</i></a></div>
        <el-table :data="batch.recipients" size="small" max-height="360" style="margin-top:12px">
          <el-table-column prop="realName" label="收件人" width="110" /><el-table-column prop="deptName" label="部门" width="110" />
          <el-table-column label="状态" width="90"><template #default="{ row }"><el-tag size="small" :type="row.readFlag ? 'success' : 'info'" effect="plain">{{ row.readFlag ? '已读' : '未读' }}</el-tag></template></el-table-column>
          <el-table-column label="回复" width="70" prop="replies" />
          <el-table-column label="操作"><template #default="{ row }"><el-button v-if="row.replies > 0" text type="primary" @click="open({ id: row.threadId })">查看会话</el-button></template></el-table-column>
        </el-table>
      </template>
      <div v-else class="empty-state"><b>选择一封邮件查看</b><span>或点击左侧「写信」</span></div>
    </section>

    <el-dialog append-to-body v-model="composeOpen" title="写信" width="640px" :close-on-click-modal="false">
      <el-form label-width="70px">
        <el-form-item v-if="isAdmin" label="范围">
          <el-radio-group v-model="form.scope"><el-radio-button value="USERS">指定人员</el-radio-button><el-radio-button value="DEPT">指定部门（含下级）</el-radio-button><el-radio-button value="ALL">全系统</el-radio-button></el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.scope === 'USERS'" label="收件人">
          <el-select v-model="form.userIds" multiple filterable remote :remote-method="searchUsers" placeholder="输入姓名或工号搜索" style="width:100%">
            <el-option v-for="u in userOpts" :key="u.id" :value="u.id" :label="u.realName + (u.deptName ? '（' + u.deptName + '）' : '')" />
          </el-select>
        </el-form-item>
        <el-form-item v-else-if="form.scope === 'DEPT'" label="部门">
          <el-tree-select v-model="form.deptIds" :data="deptTree" multiple check-strictly show-checkbox default-expand-all style="width:100%" placeholder="选择部门，其下级部门自动包含" />
        </el-form-item>
        <el-alert v-else type="warning" :closable="false" show-icon title="将发送给系统内全部在职用户" style="margin-bottom:12px" />
        <el-form-item label="主题"><el-input v-model="form.subject" maxlength="200" placeholder="邮件主题" /></el-form-item>
        <el-form-item label="正文"><el-input v-model="form.body" type="textarea" :rows="7" maxlength="20000" show-word-limit /></el-form-item>
        <el-form-item label="附件">
          <div style="width:100%">
            <el-upload :show-file-list="false" multiple :before-upload="f => checkFile(f, atts)" :http-request="o => doUpload(o, atts)"><el-button :icon="Paperclip" :loading="uploading > 0">添加附件（{{ atts.length }}/9）</el-button></el-upload>
            <div class="mv-atts"><span v-for="a in atts" :key="a.id" class="mv-att">{{ a.name }} <i>{{ fmtSize(a.size) }}</i> <b @click="dropAtt(atts, a)">×</b></span></div>
            <p class="form-tip">图片/视频不超过 50MB；pdf、Word、Excel、PowerPoint、txt、zip 不超过 100MB；最多 9 个。</p>
          </div>
        </el-form-item>
      </el-form>
      <template #footer><el-button @click="composeOpen = false">取消</el-button><el-button type="primary" :loading="sending" @click="send">发送</el-button></template>
    </el-dialog>
  </div>
</template>

<style>
.mail { display: grid; grid-template-columns: 190px 340px 1fr; gap: 12px; height: calc(100vh - 110px); min-height: 480px; }
.mail > .section-card { overflow: auto; }
.mail-new { width: 100%; margin-bottom: 12px; }
.mail-nav { padding: 9px 12px; border-radius: 10px; cursor: pointer; margin-bottom: 4px; }
.mail-nav:hover { background: rgba(99, 120, 255, .08); } .mail-nav.on { background: rgba(99, 120, 255, .16); font-weight: 600; }
.mail-list { display: flex; flex-direction: column; gap: 8px; }
.mail-rows { flex: 1; overflow: auto; }
.mail-row { padding: 10px; border-radius: 12px; cursor: pointer; border: 1px solid transparent; }
.mail-row:hover { background: rgba(99, 120, 255, .06); } .mail-row.sel { background: rgba(99, 120, 255, .14); border-color: rgba(99, 120, 255, .3); }
.mail-row.unread .mr-top b, .mail-row.unread .mr-sub { font-weight: 700; }
.mr-top { display: flex; justify-content: space-between; gap: 8px; } .mr-top span { color: var(--text-2); font-size: 12px; white-space: nowrap; }
.mr-sub { margin: 2px 0; } .mr-badge { margin-left: 6px; }
.mr-snip { color: var(--text-2); font-size: 12px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.mv-head { display: flex; justify-content: space-between; gap: 12px; margin-bottom: 10px; } .mv-head h3 { margin: 0 0 4px; }
.mv-msg { padding: 12px; border-radius: 14px; background: rgba(255, 255, 255, .55); margin-bottom: 10px; }
.mv-msg.mine { background: rgba(99, 120, 255, .1); }
.mv-who { display: flex; justify-content: space-between; margin-bottom: 6px; } .mv-who span { color: var(--text-2); font-size: 12px; }
.mv-body { white-space: pre-wrap; word-break: break-word; line-height: 1.7; }
.mv-atts { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 8px; }
.mv-att { display: inline-flex; align-items: center; gap: 4px; padding: 4px 10px; border-radius: 999px; background: rgba(99, 120, 255, .12); cursor: pointer; font-size: 13px; }
.mv-att i { color: var(--text-2); font-style: normal; font-size: 12px; } .mv-att b { cursor: pointer; margin-left: 4px; }
.mv-reply { margin-top: 12px; } .mv-actions { display: flex; justify-content: space-between; margin-top: 8px; }
@media (max-width: 1000px) { .mail { grid-template-columns: 1fr; height: auto; } }
@media (max-width: 760px) {
  .mail-side { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; padding: 10px !important; }
  .mail-side .mail-new { width: auto; margin: 0 6px 0 0; }
  .mail-side .mail-nav { margin: 0; padding: 7px 12px; }
  .mail-side .form-tip { display: none; }
  .mail-rows { max-height: 46vh; }
  .mv-head, .mv-actions { flex-wrap: wrap; }
}
</style>
