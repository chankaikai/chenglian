<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import http from '../api/http'
import { download, fmtSize } from '../utils/nexus'

const route = useRoute()
const router = useRouter()
const token = route.params.token
const loading = ref(true)
const needPwd = ref(false)
const pwd = ref('')
const d = ref(null)
const err = ref('')
const picked = ref([])
const dlg = ref(false)
const folders = ref([])
const dest = ref(null)
const saving = ref(false)
const saveIds = ref([])

async function load(folderId) {
  loading.value = true; err.value = ''
  try { d.value = await http.post(`/cloud/share/s/${token}/open`, { pwd: pwd.value, folderId: folderId ?? null }); needPwd.value = false; picked.value = [] }
  catch (e) {
    const m = e?.response?.data?.message || e?.message || ''
    if (/提取码/.test(m)) needPwd.value = true; else err.value = m || '无法打开该分享'
  } finally { loading.value = false }
}
onMounted(async () => {
  try {
    const b = await http.get(`/cloud/share/s/${token}/brief`)
    if (b.needPwd) { needPwd.value = true; d.value = { ownerName: b.ownerName, kind: b.kind }; loading.value = false; return }
  } catch (e) { err.value = e?.response?.data?.message || e?.message || '分享链接无效'; loading.value = false; return }
  load()
})
async function dl(f) {
  const r = await fetch(`/api/cloud/share/s/${token}/files/${f.id}?pwd=${encodeURIComponent(pwd.value)}`, { headers: { Authorization: `Bearer ${localStorage.getItem('token')}` } })
  if (!r.ok) { let m = '下载失败'; try { m = (await r.json()).message || m } catch { /* 非 JSON */ } return ElMessage.error(m) }
  download(await r.blob(), f.name)
}
async function openSave(ids) {
  saveIds.value = ids; dest.value = null
  try { folders.value = (await http.get('/cloud/folders')).items || [] } catch { folders.value = [] }
  dlg.value = true
}
async function doSave() {
  saving.value = true
  try {
    const r = await http.post(`/cloud/share/s/${token}/save`, { pwd: pwd.value, fileIds: saveIds.value, folderId: dest.value })
    ElMessage.success(`已保存 ${r.saved} 个文件到云上云`); dlg.value = false
  } catch { /* 已提示 */ } finally { saving.value = false }
}
</script>

<template>
  <div v-loading="loading" class="section-card" style="max-width:860px;margin:0 auto">
    <div v-if="err" class="empty-state"><b>{{ err }}</b><el-button @click="router.push('/cloud')">回到云上云</el-button></div>
    <template v-else>
      <div v-if="needPwd" style="text-align:center;padding:30px 0">
        <p><b>{{ d?.ownerName }}</b> 给你分享了{{ d?.kind === 'FOLDER' ? '一个文件夹' : '一个文件' }}，请输入提取码</p>
        <el-input v-model="pwd" maxlength="8" style="width:200px" @keyup.enter="load()" /> <el-button type="primary" @click="load()">打开</el-button>
      </div>
      <template v-else-if="d && d.files">
        <div class="card-head"><b>{{ d.kind === 'FOLDER' ? '📁' : '📄' }} {{ d.name }}</b><span class="form-tip">来自 {{ d.ownerName }}<template v-if="d.expireAt"> · 有效至 {{ String(d.expireAt).replace('T', ' ').slice(0, 16) }}</template></span>
          <el-button type="primary" style="margin-left:auto" @click="openSave(d.kind === 'FOLDER' && !picked.length ? [] : (d.kind === 'FILE' ? [] : picked))">{{ d.kind === 'FOLDER' && !picked.length ? '保存整个文件夹到云上云' : '保存到云上云' }}</el-button></div>
        <div v-if="d.crumbs" class="form-tip" style="margin:6px 0"><template v-for="(c, i) in d.crumbs" :key="c.id"><a style="cursor:pointer;color:#3f5bff" @click="load(c.id)">{{ c.name }}</a><span v-if="i < d.crumbs.length - 1"> / </span></template></div>
        <el-table :data="[...(d.folders || []).map((f) => ({ ...f, isFolder: true })), ...d.files]" @selection-change="(v) => picked = v.filter((x) => !x.isFolder).map((x) => x.id)" empty-text="空文件夹">
          <el-table-column v-if="d.kind === 'FOLDER'" type="selection" width="40" :selectable="(r) => !r.isFolder" />
          <el-table-column label="名称"><template #default="{ row }"><a v-if="row.isFolder" style="cursor:pointer" @click="load(row.id)">📁 {{ row.name }}</a><span v-else>{{ row.name }}</span></template></el-table-column>
          <el-table-column label="大小" width="100"><template #default="{ row }">{{ row.isFolder ? '' : fmtSize(row.size) }}</template></el-table-column>
          <el-table-column label="" width="150"><template #default="{ row }"><template v-if="!row.isFolder"><el-button link type="primary" @click="dl(row)">下载</el-button><el-button link @click="openSave([row.id])">保存</el-button></template></template></el-table-column>
        </el-table>
      </template>
    </template>
    <el-dialog :close-on-click-modal="false" append-to-body v-model="dlg" title="保存到我的云上云" width="420px">
      <el-select v-model="dest" clearable placeholder="全部文件（根目录）" style="width:100%"><el-option v-for="f in folders" :key="f.id" :label="f.name" :value="f.id" /></el-select>
      <template #footer><el-button @click="dlg = false">取消</el-button><el-button type="primary" :loading="saving" @click="doSave">保存</el-button></template>
    </el-dialog>
  </div>
</template>
