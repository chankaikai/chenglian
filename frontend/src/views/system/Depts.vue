<template>
  <div>
    <div class="head">
      <div>
        <h2 class="page-title">部门管理</h2>
        <p class="page-sub">部门可以分级、分组；系统预置的部门不能删除、移动或停用。人员调动支持批量，由系统管理员直接办理。</p>
      </div>
      <el-button type="primary" :icon="Plus" @click="openCreate(null)">新增部门</el-button>
    </div>
    <div class="glass tbl">
      <el-table v-loading="loading" :data="tree" row-key="id" default-expand-all stripe>
        <el-table-column label="部门" min-width="240">
          <template #default="{ row }">{{ row.name }}<el-tag v-if="row.isDefault" size="small" type="info" style="margin-left: 6px">默认</el-tag><el-tag v-if="row.status === 0" size="small" type="warning" style="margin-left: 6px">已停用</el-tag></template>
        </el-table-column>
        <el-table-column prop="memberCount" label="成员数" width="90" />
        <el-table-column label="操作" width="380" fixed="right">
          <template #default="{ row }">
            <el-button text type="primary" @click="openMembers(row)">成员 / 调动</el-button>
            <el-button text @click="openCreate(row)">新增子部门</el-button>
            <el-button text @click="openRename(row)">重命名</el-button>
            <el-button v-if="!row.isDefault" text @click="openMove(row)">移动</el-button>
            <el-button v-if="!row.isDefault" text @click="toggle(row)">{{ row.status === 1 ? '停用' : '启用' }}</el-button>
            <el-button v-if="!row.isDefault" text type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog :close-on-click-modal="false" v-model="nameDlg.open" :title="nameDlg.title" width="400px" append-to-body>
      <el-form label-position="top"><el-form-item label="部门名称"><el-input v-model="nameDlg.name" maxlength="30" @keyup.enter="saveName" /></el-form-item></el-form>
      <template #footer><el-button @click="nameDlg.open = false">取消</el-button><el-button type="primary" @click="saveName">保存</el-button></template>
    </el-dialog>

    <el-dialog :close-on-click-modal="false" v-model="moveDlg.open" :title="'移动部门 · ' + moveDlg.name" width="400px" append-to-body>
      <el-form label-position="top"><el-form-item label="新的上级部门">
        <el-select v-model="moveDlg.parentId" style="width: 100%"><el-option :value="0" label="（顶级）" /><el-option v-for="d in moveTargets" :key="d.id" :label="d.name" :value="d.id" /></el-select>
      </el-form-item></el-form>
      <template #footer><el-button @click="moveDlg.open = false">取消</el-button><el-button type="primary" @click="saveMove">移动</el-button></template>
    </el-dialog>

    <el-dialog :close-on-click-modal="false" v-model="memDlg.open" :title="'成员 · ' + memDlg.name" width="640px" append-to-body>
      <div class="bar">
        <span class="muted">勾选成员后选择新部门：</span>
        <el-select v-model="memDlg.to" placeholder="目标部门" style="width: 200px" filterable><el-option v-for="d in flat.filter((x) => x.status === 1 && x.id !== memDlg.id)" :key="d.id" :label="d.name" :value="d.id" /></el-select>
        <el-button type="primary" :disabled="!memDlg.sel.length || !memDlg.to" @click="doTransfer">发起调动（{{ memDlg.sel.length }}）</el-button>
      </div>
      <el-table :data="memDlg.rows" max-height="360" @selection-change="(v) => (memDlg.sel = v.map((x) => x.id))">
        <el-table-column type="selection" width="44" />
        <el-table-column prop="empNo" label="工号" width="150" />
        <el-table-column prop="realName" label="姓名" width="130" />
        <el-table-column prop="position" label="职位" />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import http from '../../api/http'

const flat = ref([])
const loading = ref(false)
const tree = computed(() => {
  const by = new Map(flat.value.map((d) => [d.id, { ...d, children: [] }]))
  const roots = []
  for (const d of by.values()) { const p = by.get(d.parentId); if (p) p.children.push(d); else roots.push(d) }
  return roots
})
async function load() { loading.value = true; try { flat.value = await http.get('/system/dept-admin') } finally { loading.value = false } }

const nameDlg = reactive({ open: false, title: '', name: '', id: null, parentId: 1 })
function openCreate(p) { Object.assign(nameDlg, { open: true, title: p ? `新增子部门 · ${p.name}` : '新增部门', name: '', id: null, parentId: p ? p.id : 1 }) }
function openRename(r) { Object.assign(nameDlg, { open: true, title: '重命名部门', name: r.name, id: r.id }) }
async function saveName() {
  if (nameDlg.id) await http.put(`/system/dept-admin/${nameDlg.id}`, { name: nameDlg.name })
  else await http.post('/system/dept-admin', { name: nameDlg.name, parentId: nameDlg.parentId })
  ElMessage.success('已保存'); nameDlg.open = false; load()
}

const moveDlg = reactive({ open: false, id: null, name: '', parentId: 0 })
const moveTargets = computed(() => {
  // 不能移到自己或自己的下级里
  const bad = new Set([moveDlg.id])
  let grow = true
  while (grow) { grow = false; for (const d of flat.value) if (!bad.has(d.id) && bad.has(d.parentId)) { bad.add(d.id); grow = true } }
  return flat.value.filter((d) => !bad.has(d.id))
})
function openMove(r) { Object.assign(moveDlg, { open: true, id: r.id, name: r.name, parentId: r.parentId }) }
async function saveMove() { await http.put(`/system/dept-admin/${moveDlg.id}`, { parentId: moveDlg.parentId }); ElMessage.success('已移动'); moveDlg.open = false; load() }

async function toggle(r) { await http.put(`/system/dept-admin/${r.id}`, { status: r.status === 1 ? 0 : 1 }); load() }
async function remove(r) {
  await ElMessageBox.confirm(`删除部门「${r.name}」？`, '删除部门', { type: 'warning' })
  await http.delete(`/system/dept-admin/${r.id}`); ElMessage.success('已删除'); load()
}

const memDlg = reactive({ open: false, id: null, name: '', rows: [], sel: [], to: null })
async function openMembers(r) {
  Object.assign(memDlg, { open: true, id: r.id, name: r.name, rows: [], sel: [], to: null })
  memDlg.rows = await http.get(`/system/dept-admin/${r.id}/members`)
}
async function doTransfer() {
  const d = await http.post('/system/dept-admin/transfer', { userIds: memDlg.sel, deptId: memDlg.to })
  ElMessage.success(`已调动 ${d.count} 人`)
  memDlg.rows = await http.get(`/system/dept-admin/${memDlg.id}/members`)
  memDlg.sel = []
}
onMounted(load)
</script>

<style scoped>
.tbl { padding: 8px 12px 14px; }
.head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; }
.bar { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; flex-wrap: wrap; }
.muted { color: var(--text-2); font-size: 13px; }
</style>
