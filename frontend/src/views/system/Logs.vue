<template>
  <div>
    <h2 class="page-title">日志审计</h2>
    <p class="page-sub">登录记录与所有写操作留痕，便于追溯</p>
    <div class="glass tbl">
      <div v-if="tab !== 'online'" style="float: right; position: relative; z-index: 2"><ExportButton :dataset="tab === 'login' ? 'login-logs' : 'op-logs'" label="导出当前日志" /></div>
      <el-tabs v-model="tab" @tab-change="reload">
        <el-tab-pane label="登录日志" name="login" />
        <el-tab-pane label="操作日志" name="operation" />
        <el-tab-pane :label="`在线用户${online.length ? '（' + online.length + '）' : ''}`" name="online" />
      </el-tabs>

      <template v-if="tab === 'online'">
        <p class="tip">2 分钟内有过操作或页面保持打开的账号视为在线，每 10 秒自动刷新。归属地由 IP 推算，只能到城市级别，使用 VPN/代理时可能与真实位置不符。</p>
        <el-table v-loading="loading" :data="online" stripe empty-text="当前没有在线用户">
          <el-table-column prop="username" label="账号" min-width="130" />
          <el-table-column prop="realName" label="姓名" width="110" />
          <el-table-column label="角色" min-width="140" show-overflow-tooltip><template #default="{ row }">{{ (row.roles || []).join('、') }}</template></el-table-column>
          <el-table-column prop="ip" label="IP" width="140" />
          <el-table-column label="归属地" min-width="170" show-overflow-tooltip><template #default="{ row }">{{ row.region || '查询中…' }}</template></el-table-column>
          <el-table-column label="上线时间" width="170"><template #default="{ row }">{{ String(row.since || '').replace('T', ' ').slice(0, 19) }}</template></el-table-column>
          <el-table-column label="最近活动" width="110"><template #default="{ row }">{{ row.idleSeconds < 60 ? row.idleSeconds + ' 秒前' : Math.floor(row.idleSeconds / 60) + ' 分钟前' }}</template></el-table-column>
          <el-table-column label="正在访问" min-width="180" show-overflow-tooltip><template #default="{ row }">{{ row.lastUri || '—' }}</template></el-table-column>
          <el-table-column v-if="auth.hasRole('ADMIN')" label="操作" width="100" fixed="right">
            <template #default="{ row }"><el-button v-if="row.userId !== auth.user?.id" text type="danger" @click="kick(row)">强制下线</el-button></template>
          </el-table-column>
        </el-table>
      </template>
      <template v-else>
      <el-table v-loading="loading" :data="rows" stripe class="clickable" v-row-keys="(i) => onRow(rows[i], null, null)" @row-click="onRow">
        <el-table-column prop="createdAt" label="时间" width="180" />
        <el-table-column prop="username" label="账号" width="130" />
        <template v-if="tab === 'login'">
          <el-table-column label="结果" width="90">
            <template #default="{ row }"><el-tag :type="row.success ? 'success' : 'danger'" round>{{ row.success ? t('成功') : t('失败') }}</el-tag></template>
          </el-table-column>
          <el-table-column label="说明"><template #default="{ row }">{{ t(row.message) }}</template></el-table-column>
        </template>
        <template v-else>
          <el-table-column label="操作" min-width="260" show-overflow-tooltip><template #default="{ row }"><span>{{ opText(row.httpMethod, row.uri) }}</span></template></el-table-column>
          <el-table-column label="结果" width="90">
            <template #default="{ row }"><el-tag :type="row.success ? 'success' : 'danger'" round>{{ row.success ? t('成功') : t('失败') }}</el-tag></template>
          </el-table-column>
          <el-table-column prop="costMs" label="耗时(ms)" width="100" />
        </template>
        <el-table-column prop="ip" label="IP" width="140" />
        <el-table-column label="归属地" min-width="170" show-overflow-tooltip><template #default="{ row }">{{ row.ipRegion || '—' }}</template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="page.current" v-model:page-size="page.size" :total="page.total"
                     layout="total, sizes, prev, pager, next, jumper" :page-sizes="[10, 20, 50, 100, 200]" background class="pager" @change="load" />
      </template>
    </div>
    <RowDetail v-model="detailOn" :title="tab === 'login' ? '登录记录' : '操作记录'" :no="detail.username" :status-text="detail.success ? '成功' : '失败'" :fields="detailFields" />
</div>
</template>

<script setup>
import { autoRefresh } from '../../utils/autoRefresh'
import ExportButton from '../../components/ExportButton.vue'
import RowDetail from '../../components/RowDetail.vue'
import { vRowKeys } from '../../utils/rowKeys'
import { isPlainRowClick } from '../../utils/rowClick'
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuth } from '../../stores/auth'
import http from '../../api/http'
import { opText } from '../../utils/opText'
import { t } from '../../utils/i18n'

const auth = useAuth()
const online = ref([])
const tab = ref('login')
const rows = ref([])
const detailOn = ref(false), detail = ref({})
const detailFields = computed(() => {
  const r = detail.value
  const base = [['时间', r.createdAt], ['账号', r.username], ['结果', r.success ? t('成功') : t('失败')]]
  const mid = tab.value === 'login' ? [['说明', t(r.message)]] : [['操作', opText(r.httpMethod, r.uri)], ['请求方式', r.httpMethod], ['请求地址', r.uri], ['耗时（毫秒）', r.costMs]]
  return [...base, ...mid, ['IP', r.ip], ['归属地', r.ipRegion]]
})
function onRow(row, column, event) {
  if (!isPlainRowClick(column, event)) return
  detail.value = row
  detailOn.value = true
}
const loading = ref(false)
const page = reactive({ current: 1, size: 15, total: 0 })

async function loadOnline() {
  try { online.value = await http.get('/system/online', { silent: true }) } catch { /* 无权限或暂时失败时保持原样 */ }
}
async function kick(row) {
  try { await ElMessageBox.confirm(`确定让「${row.realName || row.username}」下线吗？对方当前的登录会立即失效。`, '强制下线', { type: 'warning' }) } catch { return }
  await http.post(`/system/online/${row.userId}/kick`)
  ElMessage.success('已强制下线')
  loadOnline()
}
async function load() {
  if (tab.value === 'online') { loading.value = true; try { await loadOnline() } finally { loading.value = false }; return }
  loading.value = true
  try {
    const d = await http.get(`/system/logs/${tab.value}`, { params: { current: page.current, size: page.size } })
    rows.value = d.records
    page.total = d.total
  } finally { loading.value = false }
}
function reload() { page.current = 1; rows.value = []; load() }
let timer = null
onMounted(() => { load(); loadOnline(); timer = setInterval(() => { if (!document.hidden && tab.value === 'online') loadOnline() }, 10000) })
onBeforeUnmount(() => clearInterval(timer))
autoRefresh(() => { if (tab.value !== 'online') load() })
</script>

<style scoped>
.tip { margin: 0 0 10px; color: var(--text-2); font-size: 13px; }
.tbl { padding: 8px 16px 14px; }
.pager { justify-content: flex-end; margin-top: 12px; }
</style>
