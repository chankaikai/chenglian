<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Folder, Document, Upload, Delete, FolderAdd, RefreshLeft, Box, Message, Download } from '@element-plus/icons-vue'
import { asBlob } from 'html-docx-js-typescript'
import http from '../../api/http'
import { pptBlank } from '../../utils/ppt'
import { kindOf, EDITABLE, createFile, sheetBlank, docHtmlWrap, fmtSize, loadBlob, download } from '../../utils/nexus'

const router = useRouter()
const tab = ref('files')
const overview = ref({ used: 0, quota: 1 })
const view = ref({ breadcrumb: [], folders: [], items: [], total: 0 })
const folderId = ref(null)
const keyword = ref('')
const sel = ref([])
const loading = ref(false)
const trash = ref([])
const trashSel = ref([])

const rows = computed(() => [
  ...(view.value.folders || []).map(f => ({ key: 'd' + f.id, id: f.id, name: f.name, folder: true, createdAt: f.createdAt })),
  ...(view.value.items || []).map(f => ({ key: 'f' + f.id, id: f.id, name: f.name, ext: f.ext, folder: false, size: f.size, createdAt: f.createdAt }))
])
const pct = computed(() => Math.min(100, Math.round((overview.value.used / Math.max(1, overview.value.quota)) * 100)))
function fmtTime(t) { return t ? String(t).replace('T', ' ').slice(0, 16) : '' }
function icon(r) { return r.folder ? '📁' : ({ word: '📘', sheet: '📗', markdown: '📝', text: '📄', image: '🖼️', pdf: '📕', ppt: '📙' }[kindOf(r.ext)] || '📎') }
function split(list) { return { folderIds: list.filter(r => r.folder).map(r => r.id), fileIds: list.filter(r => !r.folder).map(r => r.id) } }

async function load() {
  loading.value = true
  try {
    overview.value = await http.get('/cloud/overview')
    view.value = await http.get('/cloud/list', { params: { folderId: folderId.value, keyword: keyword.value, size: 200 } })
    sel.value = []
  } catch { /* 拦截器已提示 */ } finally { loading.value = false }
}
async function loadTrash() { try { trash.value = (await http.get('/cloud/nexus/trash')).items } catch { /* 同上 */ } }
function go(id) { folderId.value = id; keyword.value = ''; load() }
function openRow(r) {
  if (r.folder) return go(r.id)
  router.push(`/nexus/edit/${r.id}`)
}

// ---- 新建
async function newDoc(type) {
  let name
  try { name = (await ElMessageBox.prompt('文件名', { Word: '新建 Word 文档', Excel: '新建 Excel 表格', Markdown: '新建 Markdown', Text: '新建文本文件', PPT: '新建演示文稿' }[type], { inputValue: { Word: '未命名文档', Excel: '未命名表格', Markdown: '未命名笔记', Text: '未命名文本', PPT: '未命名演示文稿' }[type], confirmButtonText: '创建', cancelButtonText: '取消', inputValidator: v => !!(v && v.trim()) || '请输入文件名' })).value.trim() } catch { return }
  const ext = { Word: 'docx', Excel: 'xlsx', Markdown: 'md', Text: 'txt', PPT: 'pptx' }[type]
  if (!name.toLowerCase().endsWith('.' + ext)) name += '.' + ext
  let blob
  if (type === 'Word') blob = await asBlob(docHtmlWrap('<p></p>', name))
  else if (type === 'Excel') blob = sheetBlank()
  else if (type === 'PPT') blob = await pptBlank()
  else blob = new Blob([type === 'Markdown' ? '# ' + name.replace(/\.md$/, '') + '\n\n' : ' '], { type: 'text/plain' })
  try { await createFile(folderId.value, name, blob); await load(); ElMessage.success('已创建') } catch { /* 同上 */ }
}
async function newFolder() {
  let name
  try { name = (await ElMessageBox.prompt('文件夹名称', '新建文件夹', { inputValidator: v => !!(v && v.trim()) || '请输入名称' })).value.trim() } catch { return }
  try { await http.post('/cloud/folders', { parentId: folderId.value, name }); load() } catch { /* 同上 */ }
}
async function upload(opt) {
  try { await createFile(folderId.value, opt.file.name, opt.file); ElMessage.success('已上传：' + opt.file.name); load() } catch { /* 同上 */ }
}
async function rename(r) {
  let name
  try { name = (await ElMessageBox.prompt('新名称', '重命名', { inputValue: r.name, inputValidator: v => !!(v && v.trim()) || '请输入名称' })).value.trim() } catch { return }
  try { await http.put(`/cloud/${r.folder ? 'folders' : 'files'}/${r.id}`, { name }); load() } catch { /* 同上 */ }
}

// ---- 删除到回收站 / 回收站操作
async function toTrash(list) {
  const s = split(list || sel.value)
  if (!s.fileIds.length && !s.folderIds.length) return ElMessage.warning('请先选择文件')
  try { await http.post('/cloud/nexus/trash', s); ElMessage.success('已移到回收站（仍占用云空间，彻底删除后才会释放）'); load() } catch { /* 同上 */ }
}
async function restore(list) {
  const ids = (list || trashSel.value).map(t => t.id)
  if (!ids.length) return ElMessage.warning('请先选择要还原的项目')
  try { const d = await http.post('/cloud/nexus/trash/restore', { ids }); ElMessage.success(`已还原 ${d.restored} 项`); loadTrash(); load() } catch { /* 同上 */ }
}
async function purge(list) {
  const ids = (list || trashSel.value).map(t => t.id)
  if (!ids.length) return ElMessage.warning('请先选择要彻底删除的项目')
  try { await ElMessageBox.confirm('彻底删除后无法恢复，空间会被释放。确定吗？', '彻底删除', { type: 'warning', confirmButtonText: '彻底删除' }) } catch { return }
  try { await http.post('/cloud/nexus/trash/purge', { ids }); ElMessage.success('已彻底删除'); loadTrash(); load() } catch { /* 同上 */ }
}
async function emptyTrash() {
  try { await ElMessageBox.confirm('清空回收站？所有项目将被彻底删除且无法恢复。', '清空回收站', { type: 'warning', confirmButtonText: '清空' }) } catch { return }
  try { await http.post('/cloud/nexus/trash/empty', {}); ElMessage.success('回收站已清空'); loadTrash(); load() } catch { /* 同上 */ }
}

// ---- 打包 / 发送
async function pack(thenMail) {
  const s = split(sel.value)
  if (!s.fileIds.length && !s.folderIds.length) return ElMessage.warning('请先勾选要打包的文件或文件夹')
  let name
  try { name = (await ElMessageBox.prompt('压缩包名称', '打包成 zip', { inputValue: '打包文件', inputValidator: v => !!(v && v.trim()) || '请输入名称' })).value.trim() } catch { return }
  try {
    const z = await http.post('/cloud/nexus/pack', { ...s, name, folderId: folderId.value })
    ElMessage.success(`已生成 ${z.name}（${fmtSize(z.size)}）`)
    if (thenMail) { await http.post('/cloud/nexus/to-mail', { fileIds: [z.id] }); router.push({ path: '/mail', query: { compose: '1' } }) } else load()
  } catch { /* 同上 */ }
}
async function sendMail() {
  const s = split(sel.value)
  if (s.folderIds.length) return ElMessage.warning('文件夹不能直接作为附件，请用「打包并发送」')
  if (!s.fileIds.length) return ElMessage.warning('请先勾选要发送的文件')
  try { await http.post('/cloud/nexus/to-mail', { fileIds: s.fileIds }); router.push({ path: '/mail', query: { compose: '1' } }) } catch { /* 同上 */ }
}
async function dl(r) { try { download(await loadBlob(r.id), r.name) } catch (e) { ElMessage.error(e.message) } }

onMounted(() => { load(); loadTrash() })
</script>

<template>
  <div class="nx">
    <div class="nx-side section-card">
      <div class="nx-logo">Nexus<span>在线办公</span></div>
      <div class="nx-nav" :class="{ on: tab === 'files' }" @click="tab = 'files'">📂 我的文件</div>
      <div class="nx-nav" :class="{ on: tab === 'trash' }" @click="tab = 'trash'; loadTrash()">🗑️ 回收站<el-badge v-if="trash.length" :value="trash.length" class="nx-badge" /></div>
      <div class="nx-quota"><div class="form-tip">云上云空间（含回收站）</div>
        <el-progress :percentage="pct" :stroke-width="8" :show-text="false" />
        <div class="form-tip">{{ fmtSize(overview.used) }} / {{ fmtSize(overview.quota) }}</div></div>
    </div>

    <div class="nx-main section-card">
      <template v-if="tab === 'files'">
        <div class="nx-tools">
          <el-dropdown trigger="click" @command="newDoc">
            <el-button type="primary">＋ 新建</el-button>
            <template #dropdown><el-dropdown-menu>
              <el-dropdown-item command="Word">📘 Word 文档</el-dropdown-item><el-dropdown-item command="Excel">📗 Excel 表格</el-dropdown-item><el-dropdown-item command="PPT">📙 演示文稿</el-dropdown-item>
              <el-dropdown-item command="Markdown">📝 Markdown</el-dropdown-item><el-dropdown-item command="Text">📄 文本文件</el-dropdown-item>
            </el-dropdown-menu></template>
          </el-dropdown>
          <el-button :icon="FolderAdd" @click="newFolder">文件夹</el-button>
          <el-upload :show-file-list="false" multiple :http-request="upload"><el-button :icon="Upload">上传</el-button></el-upload>
          <el-divider direction="vertical" />
          <el-button :icon="Box" @click="pack(false)">打包 zip</el-button>
          <el-button :icon="Message" @click="pack(true)">打包并发送</el-button>
          <el-button @click="sendMail">发送选中文件</el-button>
          <el-button :icon="Delete" type="danger" plain @click="toTrash()">删除</el-button>
          <el-input v-model="keyword" placeholder="搜索文件名" clearable style="width:180px;margin-left:auto" @keyup.enter="load" @clear="load" />
        </div>
        <el-breadcrumb separator="/" class="nx-crumb">
          <el-breadcrumb-item><a @click="go(null)">全部文件</a></el-breadcrumb-item>
          <el-breadcrumb-item v-for="b in view.breadcrumb" :key="b.id"><a @click="go(b.id)">{{ b.name }}</a></el-breadcrumb-item>
        </el-breadcrumb>
        <el-table v-loading="loading" :data="rows" row-key="key" height="calc(100vh - 290px)" empty-text="这里还没有文件，点「新建」开始写作" @selection-change="v => sel = v" @row-dblclick="openRow">
          <el-table-column type="selection" width="42" />
          <el-table-column label="名称" min-width="240"><template #default="{ row }"><a class="nx-name" @click="openRow(row)">{{ icon(row) }} {{ row.name }}</a></template></el-table-column>
          <el-table-column label="大小" width="100"><template #default="{ row }">{{ row.folder ? '—' : fmtSize(row.size) }}</template></el-table-column>
          <el-table-column label="修改时间" width="150"><template #default="{ row }">{{ fmtTime(row.createdAt) }}</template></el-table-column>
          <el-table-column label="操作" width="250"><template #default="{ row }">
            <el-button v-if="!row.folder" text type="primary" @click="openRow(row)">{{ EDITABLE.includes(kindOf(row.ext)) ? '编辑' : '打开' }}</el-button>
            <el-button v-if="!row.folder" text @click="dl(row)">下载</el-button>
            <el-button text @click="rename(row)">重命名</el-button>
            <el-button text type="danger" @click="toTrash([row])">删除</el-button>
          </template></el-table-column>
        </el-table>
      </template>

      <template v-else>
        <div class="nx-tools">
          <el-button :icon="RefreshLeft" @click="restore()">还原选中</el-button>
          <el-button type="danger" plain @click="purge()">彻底删除选中</el-button>
          <el-button type="danger" @click="emptyTrash">清空回收站</el-button>
          <span class="form-tip" style="margin-left:auto">回收站里的文件仍占用云空间，彻底删除后才释放</span>
        </div>
        <el-table :data="trash" row-key="id" height="calc(100vh - 250px)" empty-text="回收站是空的" @selection-change="v => trashSel = v">
          <el-table-column type="selection" width="42" />
          <el-table-column label="名称" min-width="240"><template #default="{ row }">{{ row.kind === 'D' ? '📁' : '📄' }} {{ row.name }}</template></el-table-column>
          <el-table-column label="大小" width="100"><template #default="{ row }">{{ fmtSize(row.size) }}</template></el-table-column>
          <el-table-column label="删除时间" width="150"><template #default="{ row }">{{ fmtTime(row.deletedAt) }}</template></el-table-column>
          <el-table-column label="操作" width="170"><template #default="{ row }"><el-button text type="primary" @click="restore([row])">还原</el-button><el-button text type="danger" @click="purge([row])">彻底删除</el-button></template></el-table-column>
        </el-table>
      </template>
    </div>
  </div>
</template>

<style>
.nx { display: grid; grid-template-columns: 200px 1fr; gap: 12px; }
.nx-logo { font-size: 20px; font-weight: 700; margin-bottom: 14px; background: linear-gradient(90deg, #5b7cfa, #38b6c7); -webkit-background-clip: text; background-clip: text; color: transparent; }
.nx-logo span { font-size: 12px; margin-left: 6px; opacity: .8; }
.nx-nav { padding: 9px 12px; border-radius: 10px; cursor: pointer; margin-bottom: 4px; } .nx-nav:hover { background: rgba(99,120,255,.08); } .nx-nav.on { background: rgba(99,120,255,.16); font-weight: 600; }
.nx-badge { margin-left: 8px; } .nx-quota { margin-top: 20px; }
.nx-tools { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 10px; }
.nx-crumb { margin-bottom: 8px; } .nx-crumb a, .nx-name { cursor: pointer; } .nx-name:hover { color: var(--brand); }
@media (max-width: 900px) { .nx { grid-template-columns: 1fr; } }
@media (max-width: 760px) {
  .nx-logo { margin-bottom: 8px; }
  .nx-quota { margin-top: 10px; }
  .nx-tools .el-input, .nx-tools .el-select { width: 100% !important; }
}
</style>
