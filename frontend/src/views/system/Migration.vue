<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'
import http from '../../api/http'
import { download, fmtSize } from '../../utils/nexus'

const router = useRouter()
const info = ref(null)
const exporting = ref('')
const picked = ref(null)       // 选中的 File
const manifest = ref(null)
const confirm = ref('')
const importing = ref(false)
const progress = ref(0)
const result = ref(null)

async function load() { try { info.value = await http.get('/migration/info') } catch { /* 拦截器已提示 */ } }
onMounted(load)

async function doExport(files) {
  exporting.value = files ? 'full' : 'data'
  try {
    const r = await fetch(`/api/migration/export?files=${files}`, { headers: { Authorization: `Bearer ${localStorage.getItem('token')}` } })
    if (!r.ok) { let m = '导出失败'; try { m = (await r.json()).message || m } catch { /* 非 JSON */ } return ElMessage.error(m) }
    const cd = r.headers.get('Content-Disposition') || ''
    const m = /filename\*=UTF-8''([^;]+)/i.exec(cd)
    download(await r.blob(), m ? decodeURIComponent(m[1]) : 'chenglian-migration.zip')
    ElMessage.success('迁移包已生成，请妥善保管（包含全部业务数据和账号信息）')
  } catch { ElMessage.error('导出失败，请稍后再试') } finally { exporting.value = '' }
}

async function choose(f) {
  picked.value = f.raw; manifest.value = null; result.value = null; confirm.value = ''
  const fd = new FormData(); fd.append('file', f.raw)
  try { manifest.value = await http.post('/migration/inspect', fd, { timeout: 0 }) } catch { picked.value = null }
}
async function doImport() {
  try { await ElMessageBox.confirm('导入会清空当前系统的全部业务数据，再用迁移包里的数据替换。系统会先自动备份一份当前数据。确定继续吗？', '覆盖导入', { type: 'warning', confirmButtonText: '开始导入' }) } catch { return }
  importing.value = true; progress.value = 0
  const fd = new FormData(); fd.append('file', picked.value); fd.append('confirm', confirm.value)
  try {
    result.value = await http.post('/migration/import', fd, { timeout: 0, onUploadProgress: (e) => { if (e.total) progress.value = Math.round(e.loaded * 100 / e.total) } })
    manifest.value = null; picked.value = null
  } catch { /* 拦截器已提示 */ } finally { importing.value = false }
}
function relogin() { localStorage.removeItem('token'); router.replace('/login'); setTimeout(() => location.reload(), 50) }
const fmtTime = (t) => (t ? String(t).replace('T', ' ').slice(0, 19) : '')
</script>

<template>
  <div class="page">
    <div class="page-head"><div><h2>数据迁移中心</h2><p>把整个系统的数据导出成一个文件，换到新系统后上传，所有功能的数据就会自动填好。仅系统管理员可用。</p></div></div>

    <div class="section-card">
      <div class="card-head"><b>① 导出当前系统</b></div>
      <div v-if="info" class="form-tip" style="margin-bottom:10px">
        当前共 {{ info.totalRows }} 条记录（{{ info.tables.length }} 张有数据的表），上传文件 {{ info.fileCount }} 个 / {{ fmtSize(info.fileBytes) }}。
      </div>
      <el-button type="primary" :loading="exporting === 'full'" :disabled="!!exporting" @click="doExport(true)">导出完整迁移包（数据 + 文件）</el-button>
      <el-button :loading="exporting === 'data'" :disabled="!!exporting" @click="doExport(false)">只导出数据（不含文件，体积小）</el-button>
      <p class="form-tip" style="margin-top:8px">迁移包包含账号（含密码哈希）、聊天、邮件、云上云文件等全部内容，请当作机密保管。系统开关（服务启停、演示数据开关）不随包迁移。</p>
      <el-collapse v-if="info && info.tables.length" style="margin-top:8px"><el-collapse-item title="各表记录数">
        <el-tag v-for="t in info.tables" :key="t.table" size="small" style="margin:2px">{{ t.table }}：{{ t.rows }}</el-tag>
      </el-collapse-item></el-collapse>
    </div>

    <div class="section-card" style="margin-top:14px">
      <div class="card-head"><b>② 导入到当前系统</b></div>
      <el-alert type="warning" :closable="false" show-icon title="导入会覆盖当前系统的全部业务数据。建议在全新部署的系统上操作；导入前系统会自动备份当前数据到服务器的 migration-backups 目录。" />
      <div style="margin-top:12px"><el-upload :show-file-list="false" accept=".zip" :auto-upload="false" :on-change="choose" :disabled="importing"><el-button>选择迁移包（.zip）</el-button></el-upload></div>
      <template v-if="manifest">
        <el-descriptions :column="2" border size="small" style="margin-top:12px">
          <el-descriptions-item label="文件">{{ picked.name }}（{{ fmtSize(picked.size) }}）</el-descriptions-item>
          <el-descriptions-item label="导出时间">{{ fmtTime(manifest.exportedAt) }}</el-descriptions-item>
          <el-descriptions-item label="导出人">{{ manifest.exportedBy }}</el-descriptions-item>
          <el-descriptions-item label="内容">{{ manifest.totalRows }} 条记录 · {{ manifest.fileCount }} 个文件{{ manifest.withFiles ? '' : '（本包不含文件）' }}</el-descriptions-item>
        </el-descriptions>
        <div style="margin-top:12px">输入 <b>确认覆盖</b> 后才能导入：
          <el-input v-model="confirm" placeholder="确认覆盖" style="width:160px" :disabled="importing" />
          <el-button type="danger" :disabled="confirm !== '确认覆盖'" :loading="importing" style="margin-left:10px" @click="doImport">开始导入</el-button>
        </div>
        <el-progress v-if="importing" :percentage="progress" style="margin-top:10px" :format="(p) => p < 100 ? '上传 ' + p + '%' : '服务器正在还原，请耐心等待…'" />
      </template>
      <template v-if="result">
        <el-result icon="success" title="导入完成" :sub-title="`还原 ${result.tables} 张表、${result.rows} 条记录、${result.files} 个文件。导入后账号以迁移包为准，请重新登录。`">
          <template #extra><el-button type="primary" @click="relogin">重新登录</el-button></template>
        </el-result>
        <div class="form-tip">导入前的数据备份：{{ result.backup }}</div>
        <ul v-if="result.warnings && result.warnings.length" class="form-tip"><li v-for="(w, i) in result.warnings.slice(0, 30)" :key="i">{{ w }}</li></ul>
      </template>
    </div>
  </div>
</template>
