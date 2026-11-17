<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Folder, Document, Download, Delete } from '@element-plus/icons-vue'
import http from '../api/http'
import CloudSaveDialog from '../components/chat/CloudSaveDialog.vue'

const tab = ref('dept')
const pending = ref([])
const days = ref(7)

// ---- 通用浏览状态
const dept = ref({ breadcrumb: [], folders: [], items: [], deptName: '', canManage: false })
const deptSel = ref([])
const cur = ref(null)           // 正在接管的离职用户
const view = ref({ breadcrumb: [], folders: [], items: [] })
const sel = ref([])
const pickMe = ref(false)

function fmtSize(n) { n = Number(n || 0); return n < 1024 ? n + ' B' : n < 1048576 ? (n / 1024).toFixed(1) + ' KB' : n < 1073741824 ? (n / 1048576).toFixed(1) + ' MB' : (n / 1073741824).toFixed(2) + ' GB' }
function fmtTime(t) { return t ? String(t).replace('T', ' ').slice(0, 16) : '' }
function rows(v) {
  return [...(v.folders || []).map(f => ({ key: 'd' + f.id, id: f.id, name: f.name, folder: true, createdAt: f.createdAt })),
          ...(v.items || []).map(f => ({ key: 'f' + f.id, id: f.id, name: f.name, folder: false, size: f.size, createdAt: f.createdAt }))]
}
const deptRows = computed(() => rows(dept.value))
const curRows = computed(() => rows(view.value))
function split(selection) { return { folderIds: selection.filter(r => r.folder).map(r => r.id), fileIds: selection.filter(r => !r.folder).map(r => r.id) } }

// ---- 下属云空间（只读）
const subs = ref([])
const subCur = ref(null)
const subView = ref({ breadcrumb: [], folders: [], items: [] })
const subRows = computed(() => rows(subView.value))
async function loadSubs() { try { subs.value = (await http.get('/cloud/supervised')).items } catch { /* 拦截器已提示 */ } }
async function openSub(u) { subCur.value = u; await loadSubView(null) }
async function loadSubView(folderId) { try { subView.value = await http.get(`/cloud/supervised/${subCur.value.id}/list`, { params: { folderId } }) } catch { /* 同上 */ } }
async function loadPending() {
  try { const d = await http.get('/cloud/handover'); pending.value = d.items; days.value = d.days } catch { /* 提示由拦截器给出 */ }
}
async function loadDept(folderId) {
  try { dept.value = await http.get('/cloud/dept/list', { params: { folderId } }); deptSel.value = [] } catch { dept.value = { breadcrumb: [], folders: [], items: [], deptName: '', canManage: false } }
}
async function openUser(u) { cur.value = u; await loadView(null) }
async function loadView(folderId) {
  try { view.value = await http.get(`/cloud/handover/${cur.value.userId}/list`, { params: { folderId } }); sel.value = [] } catch { /* 同上 */ }
}

async function download(row) {
  const r = await fetch(`/api/cloud/shared/files/${row.id}/content`, { headers: { Authorization: `Bearer ${localStorage.getItem('token')}` } })
  if (!r.ok) { try { ElMessage.error((await r.json()).message || '下载失败') } catch { ElMessage.error('下载失败') } return }
  const url = URL.createObjectURL(await r.blob())
  const a = document.createElement('a'); a.href = url; a.download = row.name; a.click(); URL.revokeObjectURL(url)
}

async function transfer(target, folderId) {
  const s = split(sel.value)
  if (!s.fileIds.length && !s.folderIds.length) return ElMessage.warning('请先勾选要转存的文件或文件夹')
  try {
    const d = await http.post(`/cloud/handover/${cur.value.userId}/transfer`, { ...s, target, folderId })
    ElMessage.success(`已转存 ${d.files} 个文件到${target === 'DEPT' ? '部门文件' : '你的云上云'}，放在文件夹「${d.folderName}」里`)
    sel.value = []
    if (target === 'DEPT') loadDept(null)
  } catch { /* 同上 */ }
}
async function transferAll(target, folderId) {
  const all = curRows.value
  sel.value = all
  await transfer(target, folderId)
}

async function release() {
  try {
    await ElMessageBox.confirm(`彻底删除「${cur.value.realName}」的云上云空间吗？里面的 ${cur.value.fileCount} 个文件将无法恢复。请确认需要保留的文件已经转存。`, '释放离职用户空间', { type: 'warning', confirmButtonText: '彻底删除', cancelButtonText: '再想想' })
  } catch { return }
  try { const d = await http.delete(`/cloud/handover/${cur.value.userId}/space`); ElMessage.success(`已释放，共删除 ${d.released} 个文件`); cur.value = null; loadPending() } catch { /* 同上 */ }
}

async function deptDelete() {
  const s = split(deptSel.value)
  if (!s.fileIds.length && !s.folderIds.length) return ElMessage.warning('请先勾选要删除的内容')
  try { await ElMessageBox.confirm('确定删除选中的部门文件吗？删除后无法恢复。', '删除部门文件', { type: 'warning' }) } catch { return }
  try { await http.post('/cloud/dept/delete', s); ElMessage.success('已删除'); loadDept(dept.value.breadcrumb.length ? dept.value.breadcrumb[dept.value.breadcrumb.length - 1].id : null) } catch { /* 同上 */ }
}

onMounted(() => { loadDept(null); loadPending() })
</script>

<template>
  <div class="page">
    <div class="page-head"><div><h2>部门文件与交接</h2><p>部门文件由主管维护、部门成员可查看下载；人员离职后，其云上云文件由负责人接管，超过 {{ days }} 天未处理将自动删除。</p></div></div>
    <div class="section-card">
      <el-tabs v-model="tab" @tab-change="(t) => t === 'subs' && loadSubs()">
        <el-tab-pane name="dept" label="部门文件">
          <div class="hv-bar">
            <el-breadcrumb separator="/">
              <el-breadcrumb-item><a @click="loadDept(null)">{{ dept.deptName || '部门' }}</a></el-breadcrumb-item>
              <el-breadcrumb-item v-for="b in dept.breadcrumb" :key="b.id"><a @click="loadDept(b.id)">{{ b.name }}</a></el-breadcrumb-item>
            </el-breadcrumb>
            <el-button v-if="dept.canManage" type="danger" plain :icon="Delete" size="small" @click="deptDelete">删除选中</el-button>
          </div>
          <el-table :data="deptRows" row-key="key" @selection-change="v => deptSel = v" empty-text="部门文件为空，主管可以把离职人员的文件转存到这里">
            <el-table-column v-if="dept.canManage" type="selection" width="42" />
            <el-table-column label="名称"><template #default="{ row }">
              <a v-if="row.folder" class="hv-link" @click="loadDept(row.id)"><el-icon><Folder /></el-icon> {{ row.name }}</a>
              <span v-else><el-icon><Document /></el-icon> {{ row.name }}</span>
            </template></el-table-column>
            <el-table-column label="大小" width="110"><template #default="{ row }">{{ row.folder ? '—' : fmtSize(row.size) }}</template></el-table-column>
            <el-table-column label="时间" width="150"><template #default="{ row }">{{ fmtTime(row.createdAt) }}</template></el-table-column>
            <el-table-column label="操作" width="90"><template #default="{ row }"><el-button v-if="!row.folder" text type="primary" :icon="Download" @click="download(row)">下载</el-button></template></el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane name="subs" label="下属云空间">
          <template v-if="!subCur">
            <p class="form-tip" style="margin-bottom:8px">你可以随时只读查看在职下属的云上云并下载文件；每次查看都会留下访问记录。</p>
            <el-table :data="subs" empty-text="没有你可以查看的下属">
              <el-table-column prop="realName" label="姓名" width="120" /><el-table-column prop="empNo" label="工号" width="110" />
              <el-table-column prop="deptName" label="部门" width="110" /><el-table-column prop="tier" label="职级" width="100" />
              <el-table-column label="文件"><template #default="{ row }">{{ row.fileCount }} 个 · {{ fmtSize(row.used) }}</template></el-table-column>
              <el-table-column label="操作" width="110"><template #default="{ row }"><el-button type="primary" size="small" @click="openSub(row)">查看</el-button></template></el-table-column>
            </el-table>
          </template>
          <template v-else>
            <div class="hv-bar"><div><el-button size="small" @click="subCur = null">← 返回列表</el-button>
              <b style="margin-left:10px">{{ subCur.realName }}（{{ subCur.empNo }}）的云上云（只读）</b>
              <el-breadcrumb separator="/" style="display:inline-flex;margin-left:12px">
                <el-breadcrumb-item><a @click="loadSubView(null)">全部文件</a></el-breadcrumb-item>
                <el-breadcrumb-item v-for="b in subView.breadcrumb" :key="b.id"><a @click="loadSubView(b.id)">{{ b.name }}</a></el-breadcrumb-item>
              </el-breadcrumb></div></div>
            <el-table :data="subRows" row-key="key" empty-text="这个人的云空间还是空的">
              <el-table-column label="名称"><template #default="{ row }">
                <a v-if="row.folder" class="hv-link" @click="loadSubView(row.id)"><el-icon><Folder /></el-icon> {{ row.name }}</a>
                <span v-else><el-icon><Document /></el-icon> {{ row.name }}</span>
              </template></el-table-column>
              <el-table-column label="大小" width="110"><template #default="{ row }">{{ row.folder ? '—' : fmtSize(row.size) }}</template></el-table-column>
              <el-table-column label="时间" width="150"><template #default="{ row }">{{ fmtTime(row.createdAt) }}</template></el-table-column>
              <el-table-column label="操作" width="90"><template #default="{ row }"><el-button v-if="!row.folder" text type="primary" :icon="Download" @click="download(row)">下载</el-button></template></el-table-column>
            </el-table>
          </template>
        </el-tab-pane>

        <el-tab-pane name="handover">
          <template #label>离职交接<el-badge v-if="pending.length" :value="pending.length" class="hv-badge" /></template>
          <template v-if="!cur">
            <el-table :data="pending" empty-text="暂时没有需要你接管的离职人员">
              <el-table-column prop="realName" label="离职人员" width="120" />
              <el-table-column prop="empNo" label="工号" width="110" />
              <el-table-column prop="deptName" label="部门" width="110" />
              <el-table-column prop="tierName" label="职级" width="100" />
              <el-table-column label="文件" width="150"><template #default="{ row }">{{ row.fileCount }} 个 · {{ fmtSize(row.usedBytes) }}</template></el-table-column>
              <el-table-column label="自动删除时间" width="160"><template #default="{ row }"><span class="hv-warn">{{ fmtTime(row.deadline) }}</span></template></el-table-column>
              <el-table-column label="我的角色" width="110"><template #default="{ row }"><el-tag size="small" :type="row.direct ? 'primary' : 'info'" effect="plain">{{ row.direct ? '直接负责人' : '有权处理' }}</el-tag></template></el-table-column>
              <el-table-column label="操作"><template #default="{ row }"><el-button type="primary" size="small" @click="openUser(row)">去接管</el-button></template></el-table-column>
            </el-table>
          </template>
          <template v-else>
            <div class="hv-bar">
              <div><el-button size="small" @click="cur = null">← 返回列表</el-button>
                <b style="margin-left:10px">{{ cur.realName }}（{{ cur.empNo }}）的云上云</b>
                <el-breadcrumb separator="/" style="display:inline-flex;margin-left:12px">
                  <el-breadcrumb-item><a @click="loadView(null)">全部文件</a></el-breadcrumb-item>
                  <el-breadcrumb-item v-for="b in view.breadcrumb" :key="b.id"><a @click="loadView(b.id)">{{ b.name }}</a></el-breadcrumb-item>
                </el-breadcrumb></div>
              <div class="hv-actions">
                <el-button size="small" type="primary" @click="pickMe = true">转存选中到我的云上云</el-button>
                <el-button size="small" type="primary" plain @click="transfer('DEPT', null)">转存选中到部门文件</el-button>
                <el-button size="small" @click="transferAll('ME', null)">全部转存到我的云上云</el-button>
                <el-button size="small" type="danger" @click="release">彻底释放空间</el-button>
              </div>
            </div>
            <el-table :data="curRows" row-key="key" @selection-change="v => sel = v" empty-text="该用户的云空间已经没有文件了">
              <el-table-column type="selection" width="42" />
              <el-table-column label="名称"><template #default="{ row }">
                <a v-if="row.folder" class="hv-link" @click="loadView(row.id)"><el-icon><Folder /></el-icon> {{ row.name }}</a>
                <span v-else><el-icon><Document /></el-icon> {{ row.name }}</span>
              </template></el-table-column>
              <el-table-column label="大小" width="110"><template #default="{ row }">{{ row.folder ? '—' : fmtSize(row.size) }}</template></el-table-column>
              <el-table-column label="时间" width="150"><template #default="{ row }">{{ fmtTime(row.createdAt) }}</template></el-table-column>
              <el-table-column label="操作" width="90"><template #default="{ row }"><el-button v-if="!row.folder" text type="primary" :icon="Download" @click="download(row)">下载</el-button></template></el-table-column>
            </el-table>
            <p class="form-tip" style="margin-top:8px">转存是复制：原文件保留到空间被释放为止；转存后请再点「彻底释放空间」，释放后无法恢复。</p>
          </template>
        </el-tab-pane>
      </el-tabs>
    </div>
    <CloudSaveDialog v-model="pickMe" title="转存到我的云上云" confirm-text="转存到此处" @confirm="f => { pickMe = false; transfer('ME', f) }" />
  </div>
</template>

<style>
.hv-bar { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin-bottom: 10px; }
.hv-actions { display: flex; gap: 6px; flex-wrap: wrap; }
.hv-link { cursor: pointer; color: var(--brand); }
.hv-warn { color: #c2410c; font-weight: 600; }
.hv-badge { margin-left: 6px; }
.el-breadcrumb a { cursor: pointer; }
</style>
