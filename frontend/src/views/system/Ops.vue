<template>
  <div class="glass box">
    <el-tabs v-model="tab" @tab-change="onTab">
      <el-tab-pane label="服务器监控" name="server">
        <div class="bar"><el-button :icon="Refresh" @click="loadServer">刷新</el-button><span class="sub">打开本页时每 10 秒自动刷新</span></div>
        <el-descriptions :column="3" border v-loading="loading">
          <el-descriptions-item label="运行时长">{{ uptime(s.uptimeSeconds) }}</el-descriptions-item>
          <el-descriptions-item label="系统 CPU">{{ pct(s.cpuPercent) }}</el-descriptions-item>
          <el-descriptions-item label="本服务 CPU">{{ pct(s.processCpuPercent) }}</el-descriptions-item>
          <el-descriptions-item label="JVM 内存">{{ s.jvmUsedMb }} / {{ s.jvmMaxMb }} MB</el-descriptions-item>
          <el-descriptions-item label="系统内存（空闲/总）">{{ s.memFreeMb ?? '-' }} / {{ s.memTotalMb ?? '-' }} MB</el-descriptions-item>
          <el-descriptions-item label="线程数">{{ s.threads }}（{{ s.processors }} 核）</el-descriptions-item>
          <el-descriptions-item label="磁盘（可用/总）">{{ s.diskFreeGb ?? '-' }} / {{ s.diskTotalGb ?? '-' }} GB</el-descriptions-item>
          <el-descriptions-item label="数据库"><el-tag :type="s.dbOk ? 'success' : 'danger'" size="small">{{ s.dbOk ? '正常' : '异常' }}</el-tag> {{ s.dbPingMs }} ms</el-descriptions-item>
          <el-descriptions-item label="数据库连接数">{{ s.dbThreadsconnected ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="数据库累计慢查询数">{{ s.dbSlowqueries ?? '-' }}（超过 1 秒的查询，明细见「接口监控」页底部）</el-descriptions-item>
        </el-descriptions>
        <h4>传输与跨域</h4>
        <el-descriptions :column="2" border>
          <el-descriptions-item label="当前连接">
            <el-tag :type="sec.https ? 'success' : 'warning'" size="small">{{ sec.https ? 'HTTPS' : 'HTTP（明文）' }}</el-tag>
            <span class="sub"> HTTPS 与 HTTP 跳转由前置 nginx 配置，本系统只报告状态</span>
          </el-descriptions-item>
          <el-descriptions-item label="你的 IP">{{ sec.clientIp }}</el-descriptions-item>
          <el-descriptions-item label="CORS 来源" :span="2">{{ sec.corsOrigins }}</el-descriptions-item>
        </el-descriptions>
      </el-tab-pane>

      <el-tab-pane label="接口监控" name="api">
        <div class="bar"><el-button :icon="Refresh" @click="loadApi">刷新</el-button><span class="sub">统计自 {{ a.since }}（进程重启后清零）；慢接口阈值 {{ a.slowMs }} ms，可在「系统配置」修改</span></div>
        <h4>接口调用统计（前 100）</h4>
        <el-table :data="a.apis" size="small" max-height="360" v-loading="loading">
          <el-table-column prop="api" label="接口" min-width="260" />
          <el-table-column prop="count" label="调用次数" width="100" sortable />
          <el-table-column prop="fail" label="失败(4xx/5xx)" width="120" sortable />
          <el-table-column prop="error" label="服务端错误" width="110" sortable />
          <el-table-column prop="avgMs" label="平均耗时(ms)" width="120" sortable />
          <el-table-column prop="maxMs" label="最大耗时(ms)" width="120" sortable />
        </el-table>
        <h4>最近慢请求（最多 50 条）</h4>
        <el-table :data="a.slow" size="small" empty-text="暂无慢请求" max-height="260">
          <el-table-column prop="at" label="时间" width="170" /><el-table-column prop="api" label="接口" min-width="260" />
          <el-table-column prop="ms" label="耗时(ms)" width="110" /><el-table-column prop="status" label="状态码" width="90" />
        </el-table>
        <h4>数据库慢查询明细（最近 100 条，超过 1 秒） <el-button size="small" :icon="Refresh" @click="loadSlowSql">刷新</el-button> <el-button size="small" type="danger" plain @click="clearSlowSql">清空</el-button></h4>
        <el-table :data="slowSql" size="small" empty-text="暂无慢查询" max-height="320">
          <el-table-column prop="at" label="时间" width="170" />
          <el-table-column prop="seconds" label="耗时(秒)" width="100" :formatter="(r) => Number(r.seconds).toFixed(2)" />
          <el-table-column prop="rowsExamined" label="扫描行数" width="100" /><el-table-column prop="rowsSent" label="返回行数" width="100" />
          <el-table-column prop="sqlText" label="SQL" min-width="360" show-overflow-tooltip />
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="数据备份" name="backup">
        <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
                  title="整库一致性快照备份，写完自动校验，保存在上传目录的 backups/ 下，并复制一份到异地目录；不包含上传的附件文件。配合 MySQL binlog 可做时间点恢复，步骤见 docs/PITR.md。每天 02:00 自动备份（可在「系统配置」关闭）。" />
        <div class="bar"><el-button type="primary" :loading="busy" @click="backupNow">立即备份</el-button><el-button :icon="Refresh" @click="loadBackups">刷新</el-button></div>
        <el-table :data="backups" size="small" v-loading="loading">
          <el-table-column prop="fileName" label="文件" min-width="240" />
          <el-table-column label="类型" width="110"><template #default="{ row }">{{ { AUTO: '自动', MANUAL: '手动', PRE_RESTORE: '恢复前' }[row.kind] || row.kind }}</template></el-table-column>
          <el-table-column label="大小" width="100"><template #default="{ row }">{{ (row.sizeBytes / 1024).toFixed(1) }} KB</template></el-table-column>
          <el-table-column prop="tableCount" label="表数" width="80" /><el-table-column prop="rowCount" label="行数" width="100" />
          <el-table-column prop="createdBy" label="操作人" width="100" /><el-table-column prop="createdAt" label="时间" width="170" />
          <el-table-column label="操作" width="200">
            <template #default="{ row }">
              <el-button link type="primary" @click="download(row)">下载</el-button>
              <el-button link type="warning" @click="restore(row)">恢复</el-button>
              <el-button link type="danger" @click="del(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="IP 白名单" name="wl">
        <el-alert type="warning" :closable="false" show-icon style="margin-bottom: 12px"
                  title="启用后只有名单内的 IP 能访问系统（本机回环地址始终放行）。启用前请先添加你自己当前的 IP，否则系统会拒绝启用。" />
        <div class="bar">
          <el-input v-model="rule.cidr" placeholder="IP 或网段，如 10.0.0.5 / 10.0.0.0/24" style="width: 280px" />
          <el-input v-model="rule.remark" placeholder="备注" style="width: 200px" />
          <el-button type="primary" @click="addRule">添加</el-button>
          <span class="sub">状态：<el-tag :type="cfg.ip_whitelist_enabled === '1' ? 'danger' : 'info'" size="small">{{ cfg.ip_whitelist_enabled === '1' ? '已启用' : '未启用' }}</el-tag>（在「系统配置」里开关）</span>
        </div>
        <el-table :data="rules" size="small" empty-text="还没有规则">
          <el-table-column prop="cidr" label="IP / 网段" width="220" /><el-table-column prop="remark" label="备注" min-width="160" />
          <el-table-column prop="createdBy" label="添加人" width="110" /><el-table-column prop="createdAt" label="时间" width="170" />
          <el-table-column label="操作" width="90"><template #default="{ row }"><el-button link type="danger" @click="delRule(row)">删除</el-button></template></el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="系统配置" name="cfg">
        <el-form label-width="190px" style="max-width: 640px" v-loading="loading">
          <el-form-item label="启用 IP 白名单"><el-switch v-model="form.ip_whitelist_enabled" active-value="1" inactive-value="0" /><div class="hint">只允许白名单内的 IP 访问；启用前须先在「IP 白名单」添加你的 IP</div></el-form-item>
          <el-form-item label="每天 02:00 自动备份"><el-switch v-model="form.backup_auto" active-value="1" inactive-value="0" /></el-form-item>
          <el-form-item label="自动备份保留份数"><el-input-number v-model="keep" :min="1" :max="60" /></el-form-item>
          <el-form-item label="慢接口阈值（毫秒）"><el-input-number v-model="slow" :min="100" :max="60000" :step="100" /></el-form-item>
          <el-form-item><el-button type="primary" @click="saveCfg">保存</el-button></el-form-item>
        </el-form>
        <p class="sub">登录 IP 审计和操作审计在「日志审计」；账号安全（多端登录互斥、两步验证、无操作退出）在登录与个人中心中。</p>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>
<script setup>
import { onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import http from '../../api/http'
const tab = ref('server'), loading = ref(false), busy = ref(false)
const slowSql = ref([])
const s = ref({}), sec = ref({}), a = ref({ apis: [], slow: [] }), backups = ref([]), rules = ref([])
const cfg = reactive({}), form = reactive({ ip_whitelist_enabled: '0', backup_auto: '1' }), keep = ref(7), slow = ref(1000)
const rule = reactive({ cidr: '', remark: '' })
let timer = null
const LONG = { timeout: 600000 }
const pct = (v) => (v == null || v < 0 ? '-' : v + '%')
function uptime(sec) { sec = Number(sec || 0); const d = Math.floor(sec / 86400), h = Math.floor((sec % 86400) / 3600), m = Math.floor((sec % 3600) / 60); return `${d} 天 ${h} 小时 ${m} 分` }
async function wrap(fn) { loading.value = true; try { await fn() } finally { loading.value = false } }
const loadServer = () => wrap(async () => { s.value = await http.get('/system/ops/monitor/server'); sec.value = await http.get('/system/ops/security') })
const loadApi = () => wrap(async () => { a.value = await http.get('/system/ops/monitor/api'); await loadSlowSql() })
async function loadSlowSql() { try { slowSql.value = await http.get('/system/ops/monitor/slow-sql') } catch { slowSql.value = [] } }
async function clearSlowSql() { await ElMessageBox.confirm('清空数据库慢查询记录？', '清空', { type: 'warning' }); await http.delete('/system/ops/monitor/slow-sql'); ElMessage.success('已清空'); loadSlowSql() }
const loadBackups = () => wrap(async () => { backups.value = await http.get('/system/ops/backups') })
const loadRules = () => wrap(async () => { rules.value = await http.get('/system/ops/whitelist'); await loadCfg(true) })
async function loadCfg(quiet) {
  const l = await http.get('/system/ops/config')
  for (const c of l) cfg[c.key] = c.value
  Object.assign(form, { ip_whitelist_enabled: cfg.ip_whitelist_enabled, backup_auto: cfg.backup_auto })
  keep.value = Number(cfg.backup_keep || 7); slow.value = Number(cfg.slow_ms || 1000)
  if (!quiet) loading.value = false
}
function onTab(n) {
  clearInterval(timer)
  if (n === 'server') { loadServer(); timer = setInterval(() => { if (!document.hidden) loadServer() }, 10000) }
  else if (n === 'api') loadApi()
  else if (n === 'backup') loadBackups()
  else if (n === 'wl') loadRules()
  else if (n === 'cfg') wrap(() => loadCfg(true))
}
async function backupNow() { busy.value = true; try { const r = await http.post('/system/ops/backups', {}, LONG); ElMessage.success(`备份完成：${r.tables} 张表，${r.rows} 行`); loadBackups() } finally { busy.value = false } }
async function download(row) {
  const res = await fetch(`/api/system/ops/backups/${row.id}/download`, { headers: { Authorization: `Bearer ${localStorage.getItem('token')}` } })
  if (!res.ok) { ElMessage.error('下载失败'); return }
  const url = URL.createObjectURL(await res.blob())
  const el = document.createElement('a'); el.href = url; el.download = row.fileName; el.click(); URL.revokeObjectURL(url)
}
async function restore(row) {
  const { value } = await ElMessageBox.prompt(`恢复会用「${row.fileName}」覆盖当前全部数据库数据（恢复前会自动再备份一份），恢复后所有人需要重新登录。请输入 RESTORE 确认：`, '恢复数据', { type: 'warning', inputPattern: /^RESTORE$/, inputErrorMessage: '请输入大写的 RESTORE' })
  busy.value = true
  try { const r = await http.post(`/system/ops/backups/${row.id}/restore`, { confirm: value }, LONG); ElMessage.success(`恢复完成：${r.tables} 张表，${r.rows} 行；恢复前备份 ${r.preRestoreBackup}`); if (r.untouchedTables?.length) ElMessageBox.alert(`以下表不在这份备份里，数据没有被改动，可能和恢复后的数据对不上：${r.untouchedTables.join('、')}`, '请注意', { type: 'warning' }); loadBackups() } finally { busy.value = false }
}
async function del(row) { await ElMessageBox.confirm(`删除备份 ${row.fileName}？`, '删除', { type: 'warning' }); await http.delete(`/system/ops/backups/${row.id}`); loadBackups() }
async function addRule() { await http.post('/system/ops/whitelist', { ...rule }); rule.cidr = ''; rule.remark = ''; ElMessage.success('已添加'); loadRules() }
async function delRule(row) { await ElMessageBox.confirm(`删除规则 ${row.cidr}？`, '删除', { type: 'warning' }); await http.delete(`/system/ops/whitelist/${row.id}`); loadRules() }
async function saveCfg() {
  await http.put('/system/ops/config', { ip_whitelist_enabled: form.ip_whitelist_enabled, backup_auto: form.backup_auto, backup_keep: String(keep.value), slow_ms: String(slow.value) })
  ElMessage.success('已保存'); await loadCfg(true)
}
onTab('server')
onBeforeUnmount(() => clearInterval(timer))
</script>
<style scoped>
.box { padding: 16px; }
.bar { display: flex; gap: 10px; align-items: center; margin-bottom: 12px; flex-wrap: wrap; }
.sub { color: var(--text-2); font-size: 12.5px; }
.hint { color: var(--text-2); font-size: 12px; line-height: 1.4; margin-top: 4px; }
h4 { margin: 18px 0 8px; }
</style>
