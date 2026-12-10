<template>
  <div>
    <div class="head">
      <div>
        <h2 class="page-title">角色管理</h2>
        <p class="page-sub">内置角色决定后端的操作权限；系统管理员可以新增自定义角色（选一个内置角色作为权限模板），并调整每个角色看得到的业务模块和数据范围</p>
      </div>
      <el-button v-if="canEdit" type="primary" :icon="Plus" @click="openCreate">新增角色</el-button>
    </div>
    <div class="glass tbl">
      <el-table v-loading="loading" :data="rows" stripe class="clickable" v-row-keys="(i) => onRow(rows[i], null, null)" @row-click="onRow">
        <el-table-column prop="name" label="角色名称" width="160">
          <template #default="{ row }">{{ row.name }}<el-tag v-if="row.custom === 1" size="small" type="warning" style="margin-left: 6px">自定义</el-tag></template>
        </el-table-column>
        <el-table-column prop="code" label="角色代码" width="170" show-overflow-tooltip />
        <el-table-column label="权限模板" width="150"><template #default="{ row }">{{ row.baseCode ? nameOf(row.baseCode) : '—' }}</template></el-table-column>
        <el-table-column prop="description" label="职责说明" min-width="220" show-overflow-tooltip />
        <el-table-column label="可见模块" min-width="200">
          <template #default="{ row }">
            <span v-if="!row.perms" class="muted">按角色默认</span>
            <el-tag v-for="m in String(row.perms || '').split(',').filter(Boolean)" :key="m" size="small" round style="margin-right: 4px">{{ MOD[m] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="数据范围" width="100"><template #default="{ row }">{{ scope[row.dataScope] || row.dataScope }}</template></el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }"><el-tag :type="row.status === 1 ? 'success' : 'info'" round>{{ row.status === 1 ? '启用' : '停用' }}</el-tag></template>
        </el-table-column>
        <el-table-column v-if="canEdit" label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button text type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="row.custom === 1" text type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <RowDetail v-model="detailOn" title="角色信息" :no="detail.code" :status-text="detail.status === 1 ? '启用' : '停用'" :fields="detailFields" />

    <el-dialog :close-on-click-modal="false" v-model="visible" :title="form.id ? '编辑角色 · ' + form.name : '新增角色'" width="520px" append-to-body :before-close="guard.beforeClose">
      <el-form :model="form" label-position="top">
        <el-form-item v-if="!form.id || form.custom === 1" label="角色名称"><el-input v-model="form.name" maxlength="30" /></el-form-item>
        <el-form-item v-if="!form.id" label="权限模板（沿用哪个内置角色的操作权限）">
          <el-select v-model="form.baseCode" style="width: 100%" placeholder="请选择"><el-option v-for="r in bases" :key="r.code" :label="r.name" :value="r.code" /></el-select>
        </el-form-item>
        <el-form-item label="职责说明"><el-input v-model="form.description" type="textarea" :rows="2" /></el-form-item>
        <el-form-item v-if="!isTop(form)" label="可见业务模块（不勾选 = 按角色默认；勾选后只显示勾选的模块）">
          <el-checkbox-group v-model="form.permList"><el-checkbox v-for="(n, k) in MOD" :key="k" :value="k" :label="n">{{ n }}</el-checkbox></el-checkbox-group>
        </el-form-item>
        <el-form-item label="数据范围">
          <el-select v-model="form.dataScope" style="width: 100%"><el-option v-for="(v, k) in scope" :key="k" :label="v" :value="k" /></el-select>
        </el-form-item>
        <el-form-item v-if="form.id && !isTop(form)" label="启用"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" /></el-form-item>
        <p class="tip">说明：可见模块只能收窄入口，不能超出权限模板本身能做的操作；后端始终按权限模板校验。</p>
      </el-form>
      <template #footer>
        <el-button @click="guard.tryClose(() => (visible = false))">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { useAuth } from '../../stores/auth'
import http from '../../api/http'
import RowDetail from '../../components/RowDetail.vue'
import { createDirtyGuard } from '../../utils/dirtyGuard'
import { vRowKeys } from '../../utils/rowKeys'
import { isPlainRowClick } from '../../utils/rowClick'

const auth = useAuth()
const canEdit = auth.hasRole('ADMIN')
const scope = { SELF: '仅本人', DEPT: '本部门', COMPANY: '全公司', CUSTOM: '自定义' }
const MOD = { buyer: '采购方', supplier: '供应商', wms: '仓储物流', admin: '业务管理' }
const rows = ref([])
const detailOn = ref(false), detail = ref({})
const detailFields = computed(() => {
  const r = detail.value
  return [['角色名称', r.name], ['角色代码', r.code], ['权限模板', r.baseCode ? nameOf(r.baseCode) : ''], ['职责说明', r.description],
    ['可见模块', r.perms ? String(r.perms).split(',').filter(Boolean).map((m) => MOD[m] || m).join('、') : '按角色默认'],
    ['数据范围', scope[r.dataScope] || r.dataScope], ['类型', r.custom === 1 ? '自定义角色' : '内置角色'], ['状态', r.status === 1 ? '启用' : '停用']]
})
function onRow(row, column, event) {
  if (!isPlainRowClick(column, event)) return
  detail.value = row
  detailOn.value = true
}
const loading = ref(false)
const visible = ref(false)
const form = reactive({ permList: [] })
const guard = createDirtyGuard(() => form)
const bases = computed(() => rows.value.filter((r) => r.custom !== 1 && !['ADMIN'].includes(r.code) && r.status === 1))
const nameOf = (c) => rows.value.find((r) => r.code === c)?.name || c
const isTop = (r) => ['ADMIN'].includes(r.code)

async function load() {
  loading.value = true
  try { rows.value = await http.get('/system/roles') } finally { loading.value = false }
}
function reset(o) { Object.keys(form).forEach((k) => delete form[k]); Object.assign(form, o) }
function openCreate() { reset({ name: '', baseCode: '', description: '', dataScope: 'DEPT', permList: [], status: 1, custom: 1 }); guard.mark(); visible.value = true }
function openEdit(r) { reset({ ...r, permList: String(r.perms || '').split(',').filter(Boolean) }); guard.mark(); visible.value = true }
async function save() {
  const body = { name: form.name, baseCode: form.baseCode, description: form.description, dataScope: form.dataScope, status: form.status, perms: form.permList }
  if (form.id) await http.put(`/system/roles/${form.id}`, body)
  else await http.post('/system/roles', body)
  ElMessage.success('已保存，相关账号重新登录后生效')
  visible.value = false
  load()
}
async function remove(r) {
  await ElMessageBox.confirm(`删除自定义角色「${r.name}」？`, '删除角色', { type: 'warning' })
  await http.delete(`/system/roles/${r.id}`)
  ElMessage.success('已删除')
  load()
}
onMounted(load)
</script>

<style scoped>
.tbl { padding: 8px 12px 14px; }
.head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; }
.muted, .tip { color: var(--text-2); font-size: 12px; }
@media (max-width: 760px) { .head { flex-wrap: wrap; gap: 8px; } .tbl { padding: 6px 4px 10px; } }
</style>
