<template>
  <div>
    <h2 class="page-title">用户管理</h2>
    <p class="page-sub">创建账号、分配角色、重置密码。新用户使用系统初始密码，首次登录必须修改。离职或开除的人员可「删除」，释放账号和证件信息</p>
    <div class="glass bar">
      <el-input v-model="keyword" placeholder="输入账号或姓名" clearable style="width: 260px" @keyup.enter="reload" @clear="reload" />
      <el-button @click="reload">查询</el-button>
      <ExportButton dataset="users" :params="{ keyword }" />
      <ImportDialog type="users" title="用户" @done="reload" />
      <div style="flex: 1" />
      <el-dropdown @command="batch2fa">
        <el-button>强制 2FA<el-icon class="el-icon--right"><ArrowDown /></el-icon></el-button>
        <template #dropdown><el-dropdown-menu>
          <el-dropdown-item command="on">对勾选账号强制</el-dropdown-item>
          <el-dropdown-item command="off">对勾选账号取消强制</el-dropdown-item>
          <el-dropdown-item command="all" divided>对所有账号强制</el-dropdown-item>
        </el-dropdown-menu></template>
      </el-dropdown>
      <el-button type="primary" :icon="Plus" @click="openCreate">新建用户</el-button>
    </div>
    <div class="glass tbl">
      <el-table v-loading="loading" :data="rows" stripe class="clickable" v-row-keys="(i) => onRow(rows[i], null, null)" @selection-change="(v) => (sel = v)" @row-click="onRow">
        <el-table-column type="selection" width="44" />
        <el-table-column prop="username" label="个人ID" min-width="190" show-overflow-tooltip />
        <el-table-column prop="empNo" label="工号" width="150" />
        <el-table-column prop="realName" label="姓名" width="150" show-overflow-tooltip />
        <el-table-column label="角色" min-width="170">
          <template #default="{ row }"><el-tag v-for="n in row.roleNames" :key="n" round style="margin-right: 4px">{{ n }}</el-tag></template>
        </el-table-column>
        <el-table-column prop="phone" label="电话" width="140" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }"><el-tag :type="row.status === 1 ? 'success' : 'info'" round>{{ row.status === 1 ? '启用' : '停用' }}</el-tag></template>
        </el-table-column>
        <el-table-column label="最近登录" width="185" class-name="nw"><template #default="{ row }">{{ String(row.lastLoginAt || '').replace('T', ' ').slice(0, 19) }}</template></el-table-column>
        <el-table-column label="强制2FA" width="100" align="center" fixed="right">
          <template #default="{ row }"><el-switch :model-value="row.force2fa === 1" size="small" @change="(v) => setForce([row.id], v)" /></template>
        </el-table-column>
        <el-table-column label="操作" width="360" fixed="right">
          <template #default="{ row }">
            <el-button text type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button text @click="reset(row)">重置密码</el-button>
            <el-button v-if="isLocked(row)" text type="warning" @click="unlock(row)">解除锁定</el-button>
            <el-button v-if="row.twofaEnabled" text @click="reset2fa(row)">重置2FA</el-button>
            <el-button v-if="row.username !== 'admin' && row.id !== auth.user?.id" text type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!loading && !rows.length" class="empty-box"><div style="font-size: 38px">👥</div><b>暂时没有用户</b></div>
      <el-pagination v-model:current-page="page.current" v-model:page-size="page.size" :total="page.total"
                     layout="total, sizes, prev, pager, next, jumper" :page-sizes="[10, 20, 50, 100, 200]" background class="pager" @change="load" />
    </div>

    <RowDetail v-model="detailOn" title="用户信息" :no="detail.username" :status-text="detail.status === 1 ? '启用' : '停用'" :fields="detailFields" />

    <el-dialog v-model="visible" :title="form.id ? '编辑用户' : '新建用户'" width="520px" append-to-body :close-on-click-modal="false" :before-close="guard.beforeClose">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item v-if="form.id" label="个人ID（由用户本人修改）"><el-input v-model="form.username" disabled /></el-form-item>
        <el-alert v-else type="info" :closable="false" show-icon style="margin-bottom:12px"
          title="个人ID 由系统自动分配（CL + 16 位十六进制），用户之后可自行修改；新用户首次登录必须修改初始密码（默认 Chenglian@123）" />
        <el-form-item label="姓名" prop="realName"><el-input v-model="form.realName" /></el-form-item>
        <el-form-item label="性别">
          <el-radio-group v-model="form.gender"><el-radio value="M">男</el-radio><el-radio value="F">女</el-radio></el-radio-group>
        </el-form-item>
        <el-form-item label="工号（可用于登录）"><el-input :model-value="form.empNo || '保存后由系统自动生成：字母+入职日期+4位编号'" disabled /></el-form-item>
        <el-form-item label="身份证号（可用于登录）"><el-input v-model="form.idCard" maxlength="18" placeholder="18 位，编辑时已脱敏，不改请保持原样" /></el-form-item>
        <el-form-item label="手机号（可用于登录）"><el-input v-model="form.phone" maxlength="11" /></el-form-item>
        <el-form-item label="职位"><el-input v-model="form.position" maxlength="64" /></el-form-item>
        <el-form-item label="部门">
          <el-select v-model="form.deptId" clearable style="width: 100%"><el-option v-for="d in depts" :key="d.id" :label="d.name" :value="d.id" /></el-select>
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple style="width: 100%"><el-option v-for="r in roles" :key="r.id" :label="r.name" :value="r.id" /></el-select>
        </el-form-item>
        <el-form-item label="启用"><el-switch v-model="form.status" :active-value="1" :inactive-value="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="guard.tryClose(() => (visible = false))">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { autoRefresh } from '../../utils/autoRefresh'
import ExportButton from '../../components/ExportButton.vue'
import ImportDialog from '../../components/ImportDialog.vue'
import RowDetail from '../../components/RowDetail.vue'
import { createDirtyGuard } from '../../utils/dirtyGuard'
import { vRowKeys } from '../../utils/rowKeys'
import { isPlainRowClick } from '../../utils/rowClick'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown, Plus } from '@element-plus/icons-vue'
import http from '../../api/http'
import { useAuth } from '../../stores/auth'
const auth = useAuth()

const rows = ref([]), roles = ref([]), depts = ref([])
const detailOn = ref(false), detail = ref({})
const ts = (v) => String(v || '').replace('T', ' ').slice(0, 19)
const detailFields = computed(() => {
  const u = detail.value
  return [['个人ID', u.username], ['姓名', u.realName], ['工号', u.empNo], ['性别', u.gender === 'M' ? '男' : u.gender === 'F' ? '女' : ''],
    ['手机号', u.phone], ['身份证号（已脱敏）', u.idCard], ['邮箱', u.email], ['部门', depts.value.find((d) => d.id === u.deptId)?.name], ['职位', u.position],
    ['角色', (u.roleNames || []).join('、')], ['状态', u.status === 1 ? '启用' : '停用'], ['2FA', u.twofaEnabled ? '已绑定' : '未绑定'],
    ['强制 2FA', u.force2fa ? '是' : '否'], ['最近登录', ts(u.lastLoginAt)]]
})
function onRow(row, column, event) {
  if (!isPlainRowClick(column, event)) return
  detail.value = row
  detailOn.value = true
}
const loading = ref(false), saving = ref(false), visible = ref(false)
const keyword = ref('')
const formRef = ref()
const form = reactive({})
const guard = createDirtyGuard(() => form)
const page = reactive({ current: 1, size: 10, total: 0 })
const rules = {
  realName: [{ required: true, message: '请填写姓名', trigger: 'blur' }]
}

async function load() {
  loading.value = true
  try {
    const d = await http.get('/system/users', { params: { current: page.current, size: page.size, keyword: keyword.value || undefined } })
    rows.value = d.records
    page.total = d.total
  } finally { loading.value = false }
}
const isLocked = (r) => r.permLocked === 1 || (r.lockedUntil && new Date(r.lockedUntil) > new Date())
async function unlock(row) {
  await http.post(`/system/users/${row.id}/unlock`); ElMessage.success('已解除锁定'); load()
}
const sel = ref([])
async function setForce(ids, on, all = false) {
  const d = await http.post('/system/users/force-2fa', { ids, on, all })
  ElMessage.success(on ? `已对 ${d.count} 个账号强制 2FA，未绑定的将被要求下线重新登录并绑定` : `已取消 ${d.count} 个账号的强制`)
  load()
}
async function batch2fa(c) {
  if (c === 'all') {
    await ElMessageBox.confirm('对所有非演示账号强制启用 2FA？未绑定验证器的账号会立即下线，下次登录需先绑定。', '强制 2FA', { type: 'warning' })
    return setForce([], true, true)
  }
  if (!sel.value.length) return ElMessage.warning('请先勾选账号')
  return setForce(sel.value.map((r) => r.id), c === 'on')
}
async function remove(row) {
  await ElMessageBox.confirm(`彻底删除「${row.realName}（${row.username}）」？\n账号、手机号、证件号、工号会被释放，可以重新分配给别人；历史单据里仍显示他的账号，且不能恢复。\n只是暂时不用的话，请用「编辑」里的启用开关停用。`, '删除用户', { type: 'warning', confirmButtonText: '彻底删除', confirmButtonClass: 'el-button--danger' })
  await http.delete(`/system/users/${row.id}`); ElMessage.success('已删除'); load()
}
async function reset2fa(row) {
  await ElMessageBox.confirm(`清除「${row.realName}」的 2FA 绑定？对方下次登录需要重新绑定验证器。`, '重置 2FA', { type: 'warning' })
  await http.post(`/system/users/${row.id}/reset-2fa`); ElMessage.success('已重置'); load()
}
function reload() { page.current = 1; load() }
function setForm(d) { Object.keys(form).forEach((k) => delete form[k]); Object.assign(form, d) }
function openCreate() { setForm({ status: 1, roleIds: [] }); guard.mark(); visible.value = true }
function openEdit(row) { setForm({ ...row }); guard.mark(); visible.value = true }

async function save() {
  await formRef.value.validate()
  saving.value = true
  try {
    if (form.id) await http.put(`/system/users/${form.id}`, form)
    else await http.post('/system/users', form)
    ElMessage.success('用户已保存')
    visible.value = false
    load()
  } finally { saving.value = false }
}
async function reset(row) {
  await ElMessageBox.confirm(`确定将「${row.realName}」的密码重置为默认密码吗？`, '重置密码', { type: 'warning' })
  const pwd = await http.post(`/system/users/${row.id}/reset-password`)
  ElMessage.success(`密码已重置为 ${pwd}，请提醒对方登录后修改`)
}

autoRefresh(load)
onMounted(async () => {
  roles.value = await http.get('/system/roles')
  depts.value = await http.get('/system/depts')
  load()
})
</script>

<style scoped>
.bar { display: flex; gap: 10px; padding: 12px 16px; margin-bottom: 14px; align-items: center; }
.tbl { padding: 8px 12px 14px; }
.pager { justify-content: flex-end; margin-top: 12px; }
</style>
