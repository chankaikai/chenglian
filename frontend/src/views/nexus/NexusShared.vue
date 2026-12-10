<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../../api/http'
import { saveBlob } from '../../utils/nexus'
import WordEditor from '../../components/nexus/WordEditor.vue'
import SheetEditor from '../../components/nexus/SheetEditor.vue'
import MarkdownEditor from '../../components/nexus/MarkdownEditor.vue'
import TextEditor from '../../components/nexus/TextEditor.vue'

const route = useRoute()
const router = useRouter()
const token = route.params.token
const info = ref(null)
const loading = ref(true)
const ed = ref(null)
const version = ref(0)
const updatedBy = ref('')
const status = ref('已连接')
const localDirty = ref(false)
const fileSaved = ref(true)
const mailDlg = ref(false)
const users = ref([])
const picked = ref([])
const sending = ref(false)
let poll = null, pushTimer = null, autoTimer = null, busy = false
const mine = new Set()   // 自己提交产生的版本号，轮询时跳过，避免回显

const isSheet = computed(() => info.value?.kind === 'SHEET')
const readonly = computed(() => info.value?.mode !== 'EDIT')
const wordLike = computed(() => ['docx'].includes(info.value?.ext))
const mdLike = computed(() => ['md', 'markdown'].includes(info.value?.ext))
const link = computed(() => `${location.origin}/nexus/s/${token}`)

onMounted(async () => {
  try {
    info.value = await http.get(`/cloud/nexus/share/${token}`)
    version.value = info.value.version; updatedBy.value = info.value.updatedBy
  } catch (e) { router.replace('/nexus'); return } finally { loading.value = false }
  poll = setInterval(tick, 2500)
  if (info.value.isOwner) autoTimer = setInterval(autoSave, 30000)
  window.addEventListener('beforeunload', onUnload)
})
onBeforeUnmount(() => { clearInterval(poll); clearInterval(autoTimer); clearTimeout(pushTimer); window.removeEventListener('beforeunload', onUnload) })
function onUnload(e) { if (localDirty.value) { e.preventDefault(); e.returnValue = '' } }

async function tick() {
  if (busy || !ed.value) return
  busy = true
  try {
    const c = await http.get(`/cloud/nexus/share/${token}/changes`, { params: { since: version.value }, silent: true })
    status.value = '已连接'
    if (c.mode !== info.value.mode) { info.value.mode = c.mode }
    if (c.version > version.value) {
      if (isSheet.value) {
        if (c.reload) await reloadAll()
        else {
          for (const p of c.patches) {
            if (!mine.has(p.version)) ed.value.applyPatches(JSON.parse(p.patch))
            mine.delete(p.version)
          }
          version.value = c.version; updatedBy.value = c.updatedBy; fileSaved.value = false
        }
      } else if (!localDirty.value) { await reloadAll() }
      else { status.value = `${c.updatedBy} 已更新文档，保存时需要选择处理方式` }
    }
  } catch (e) {
    if (e?.response?.status === 404 || e?.code === 404 || /不存在|已取消|失效/.test(e?.response?.data?.message || e?.message || '')) { clearInterval(poll); ElMessage.warning('共享已被取消'); router.replace('/nexus'); }
    else status.value = '连接中断，重试中…'
  } finally { busy = false }
}
async function reloadAll() {
  const d = await http.get(`/cloud/nexus/share/${token}`)
  ed.value.setContent(d.data); version.value = d.version; updatedBy.value = d.updatedBy; localDirty.value = false; fileSaved.value = false
}

// 表格：单元格级同步
async function onPatch(cells) {
  try {
    const r = await http.post(`/cloud/nexus/share/${token}/patch`, { cells })
    mine.add(r.version); if (r.version === version.value + 1) { version.value = r.version; mine.delete(r.version) }
    fileSaved.value = false
  } catch { status.value = '同步失败，稍后会重试' ; await reloadAll() }
}
// 文档：整篇提交，带版本号检测冲突
function onDocDirty() {
  if (readonly.value || isSheet.value) return
  localDirty.value = true; clearTimeout(pushTimer); pushTimer = setTimeout(() => pushDoc(false), 1500)
}
async function pushDoc(force) {
  if (!localDirty.value && !force) return
  try {
    const r = await http.post(`/cloud/nexus/share/${token}/doc`, { content: ed.value.getContent(), baseVersion: version.value, force })
    if (r.conflict) {
      try {
        await ElMessageBox.confirm(`${r.updatedBy} 在你编辑期间也修改了这份文档。`, '内容冲突', { distinguishCancelAction: true, confirmButtonText: '用我的覆盖', cancelButtonText: '加载对方的版本（放弃我的修改）', type: 'warning' })
        return pushDoc(true)
      } catch (a) { if (a === 'cancel') await reloadAll(); return }
    }
    version.value = r.version; localDirty.value = false; fileSaved.value = false
  } catch { /* 拦截器已提示 */ }
}

// 创建者：写回云上云文件
async function toFile(quiet) {
  const b = await ed.value.save()
  await saveBlob(info.value.fileId, b, info.value.name)
  fileSaved.value = true
  if (!quiet) ElMessage.success('已保存到云上云文件')
}
async function autoSave() { if (!fileSaved.value && !localDirty.value) { try { await toFile(true) } catch { /* 下次再试 */ } } }
async function copyLink() { try { await navigator.clipboard.writeText(link.value); ElMessage.success('链接已复制') } catch { ElMessageBox.alert(link.value, '共享链接') } }
async function setMode(m) {
  // 切换权限：删除旧共享后重建会丢失链接，这里直接重建并保持同一份内容
  try { await ElMessageBox.confirm('切换权限需要重新生成共享链接，旧链接将失效，继续吗？', '提示') } catch { return }
  const data = ed.value.getContent(); await toFile(true)
  await http.delete(`/cloud/nexus/share/files/${info.value.fileId}`)
  const r = await http.post(`/cloud/nexus/share/files/${info.value.fileId}`, { mode: m, data })
  router.replace(`/nexus/s/${r.token}`).then(() => location.reload())
}
async function openMail() {
  mailDlg.value = true
  if (!users.value.length) users.value = (await http.get('/mail/users')).items || []
}
async function sendMail() {
  if (!picked.value.length) return ElMessage.warning('请选择收件人')
  sending.value = true
  try {
    await http.post('/mail/send', { scope: 'USERS', userIds: picked.value, subject: `共享${readonly.value ? '（仅查看）' : '协同编辑'}：${info.value.name}`,
      body: `${info.value.ownerName} 邀请你${info.value.mode === 'EDIT' ? '一起编辑' : '查看'}「${info.value.name}」，打开链接（需登录）：\n${link.value}` })
    ElMessage.success('已发送'); mailDlg.value = false; picked.value = []
  } catch { /* 已提示 */ } finally { sending.value = false }
}
async function stop() {
  try { await ElMessageBox.confirm('取消后其他人将无法再通过链接访问，最终内容会写回云上云文件。', '取消共享', { type: 'warning' }) } catch { return }
  clearInterval(poll); clearInterval(autoTimer); clearTimeout(pushTimer)
  const fin = await http.delete(`/cloud/nexus/share/files/${info.value.fileId}`)
  try { if (fin?.data) { ed.value.setContent(fin.data); await new Promise((r) => setTimeout(r, 100)) } await toFile(true); ElMessage.success('已取消共享，内容已保存到文件') } catch { ElMessage.warning('已取消共享，但写回文件失败，请到编辑页手动保存') }
  localDirty.value = false
  router.replace(`/nexus/edit/${info.value.fileId}`)
}
async function leave() {
  if (localDirty.value) await pushDoc(false)
  router.push(info.value?.isOwner ? '/nexus' : '/dashboard')
}
</script>

<template>
  <div v-loading="loading" class="ne">
    <div v-if="info" class="ne-head">
      <el-button text @click="leave">← {{ info.isOwner ? '返回 Nexus' : '离开' }}</el-button>
      <b class="ne-title">{{ info.name }}</b>
      <el-tag size="small" :type="readonly ? 'info' : 'success'">{{ readonly ? '仅查看' : '协同编辑' }}</el-tag>
      <span class="form-tip">所有者 {{ info.ownerName }} · v{{ version }} · 最近修改 {{ updatedBy }} · {{ status }}<template v-if="localDirty"> · <em class="ne-dirty">同步中</em></template></span>
      <div class="ne-actions">
        <template v-if="info.isOwner">
          <el-button type="primary" @click="toFile(false)">保存到文件</el-button>
          <el-button @click="copyLink">复制链接</el-button>
          <el-button @click="openMail">发送给…</el-button>
          <el-button @click="setMode(info.mode === 'EDIT' ? 'VIEW' : 'EDIT')">改为{{ info.mode === 'EDIT' ? '仅查看' : '可编辑' }}</el-button>
          <el-button type="danger" plain @click="stop">取消共享</el-button>
        </template>
        <el-button v-else @click="copyLink">复制链接</el-button>
      </div>
    </div>
    <div v-if="info" class="ne-body">
      <SheetEditor v-if="isSheet" ref="ed" :initial="info.data" :readonly="readonly" :name="info.name" :ext="info.ext" @patch="onPatch" />
      <WordEditor v-else-if="wordLike" ref="ed" :initial="info.data" :readonly="readonly" :name="info.name" @dirty="onDocDirty" />
      <MarkdownEditor v-else-if="mdLike" ref="ed" :initial="info.data" :readonly="readonly" :name="info.name" @dirty="onDocDirty" />
      <TextEditor v-else ref="ed" :initial="info.data" :readonly="readonly" :name="info.name" :ext="info.ext" @dirty="onDocDirty" />
    </div>
    <el-dialog :close-on-click-modal="false" append-to-body v-model="mailDlg" title="通过站内信发送共享链接" width="460px">
      <el-select v-model="picked" multiple filterable placeholder="选择收件人" style="width:100%">
        <el-option v-for="u in users" :key="u.id || u.userId" :label="(u.realName || u.name) + (u.deptName ? '（' + u.deptName + '）' : '')" :value="u.id || u.userId" />
      </el-select>
      <template #footer><el-button @click="mailDlg = false">取消</el-button><el-button type="primary" :loading="sending" @click="sendMail">发送</el-button></template>
    </el-dialog>
  </div>
</template>
