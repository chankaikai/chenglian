<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../../api/http'
import { kindOf, loadBlob, saveBlob, download, fmtSize } from '../../utils/nexus'
import WordEditor from '../../components/nexus/WordEditor.vue'
import SheetEditor from '../../components/nexus/SheetEditor.vue'
import MarkdownEditor from '../../components/nexus/MarkdownEditor.vue'
import TextEditor from '../../components/nexus/TextEditor.vue'
import PptEditor from '../../components/nexus/PptEditor.vue'
import ImageEditor from '../../components/nexus/ImageEditor.vue'

const route = useRoute()
const router = useRouter()
const meta = ref(null)
const blob = ref(null)
const loading = ref(true)
const saving = ref(false)
const dirty = ref(false)
const ed = ref(null)
const viewUrl = ref('')
const odtText = ref('')

const kind = computed(() => (meta.value ? kindOf(meta.value.ext) : ''))
const editable = computed(() => ['word', 'sheet', 'markdown', 'text', 'image', 'ppt'].includes(kind.value))

onMounted(async () => {
  try {
    meta.value = await http.get(`/cloud/nexus/files/${route.params.id}`)
    const sh = await http.get(`/cloud/nexus/share/files/${route.params.id}`).catch(() => null)
    if (sh && sh.active) { router.replace(`/nexus/s/${sh.token}`); return }
    blob.value = await loadBlob(route.params.id)
    if (['pdf', 'svg'].includes(kind.value)) viewUrl.value = URL.createObjectURL(new Blob([blob.value], { type: kind.value === 'pdf' ? 'application/pdf' : 'image/svg+xml' }))
    if (kind.value === 'odt') {
      const JSZip = (await import('jszip')).default
      const z = await JSZip.loadAsync(blob.value)
      const xml = await z.file('content.xml').async('string')
      odtText.value = xml.replace(/<text:(p|h)[^>]*>/g, '\n').replace(/<text:tab\/>/g, '\t').replace(/<[^>]+>/g, '').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').trim()
    }
  } catch (e) { ElMessage.error(e?.message || '打开失败'); router.replace('/nexus') } finally { loading.value = false }
  window.addEventListener('keydown', onKey)
  window.addEventListener('beforeunload', onUnload)
})
onBeforeUnmount(() => { window.removeEventListener('keydown', onKey); window.removeEventListener('beforeunload', onUnload); if (viewUrl.value) URL.revokeObjectURL(viewUrl.value) })

function onKey(e) { if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's' && editable.value) { e.preventDefault(); doSave() } }
function onUnload(e) { if (dirty.value) { e.preventDefault(); e.returnValue = '' } }

async function persist(out) {
  saving.value = true
  try { await saveBlob(route.params.id, out, meta.value.name); dirty.value = false; ElMessage.success('已保存到云上云') } catch { /* 拦截器已提示 */ } finally { saving.value = false }
}
function doSave() { ed.value && ed.value.save() }
async function back() {
  if (dirty.value) { try { await ElMessageBox.confirm('有未保存的修改，确定离开吗？', '提示', { type: 'warning', confirmButtonText: '离开', cancelButtonText: '继续编辑' }) } catch { return } dirty.value = false }
  router.push('/nexus')
}
const shareable = computed(() => ['word', 'sheet', 'markdown', 'text'].includes(kind.value))
async function share(mode) {
  if (!ed.value) return
  try {
    if (dirty.value) { await ed.value.save() ; }
    const r = await http.post(`/cloud/nexus/share/files/${route.params.id}`, { mode, data: ed.value.getContent() })
    dirty.value = false
    router.push(`/nexus/s/${r.token}`)
  } catch { /* 拦截器已提示 */ }
}
const helpOpen = ref(false)
const SHEET_KEYS = [['复制 / 剪切 / 粘贴', 'Ctrl C / X / V'], ['撤销 / 重做', 'Ctrl Z / Y'], ['加粗 / 斜体 / 下划线', 'Ctrl B / I / U'], ['查找 / 替换', 'Ctrl F / H'], ['全选', 'Ctrl A'], ['编辑单元格', 'F2 或双击'], ['单元格内换行', 'Alt Enter'], ['向下 / 向右移动', 'Enter / Tab'], ['选中整列 / 整行', 'Ctrl Space / Shift Space'], ['跳到表头 / 末尾', 'Ctrl Home / End'], ['公式', '以 = 开头，如 =SUM(A1:A9)'], ['保存', 'Ctrl S']]
const PPT_KEYS = [['撤销 / 重做', 'Ctrl Z / Y'], ['复制 / 剪切 / 粘贴元素', 'Ctrl C / X / V'], ['复制选中元素', 'Ctrl D'], ['选中最上层元素', 'Ctrl A'], ['新建一页', 'Ctrl M'], ['上一页 / 下一页', 'PageUp / PageDown'], ['微移元素 / 大幅微移', '方向键 / Shift 方向键'], ['删除元素', 'Delete'], ['取消选中', 'Esc'], ['开始放映', 'F5'], ['放映中翻页 / 退出', '← → 空格 / Esc'], ['保存', 'Ctrl S']]
const helpKeys = computed(() => (kind.value === 'sheet' ? SHEET_KEYS : PPT_KEYS))
function showKeys() { if (ed.value && ed.value.showHelp) ed.value.showHelp(); else helpOpen.value = true }
async function saveDownload() { download(blob.value, meta.value.name) }
</script>

<template>
  <div v-loading="loading" class="ne">
    <div v-if="meta" class="ne-head">
      <el-button text @click="back">← 返回 Nexus</el-button>
      <b class="ne-title">{{ meta.name }}</b><span class="form-tip">{{ fmtSize(meta.size) }}<template v-if="dirty"> · <em class="ne-dirty">未保存</em></template></span>
      <div class="ne-actions">
        <template v-if="editable">
          <el-button type="primary" :loading="saving" @click="doSave">保存（Ctrl+S）</el-button>
          <el-button @click="ed && ed.pdf()">导出 PDF</el-button>
          <el-dropdown v-if="shareable" @command="share">
            <el-button type="success" plain>共享协同 ▾</el-button>
            <template #dropdown><el-dropdown-menu><el-dropdown-item command="EDIT">共享（可编辑）</el-dropdown-item><el-dropdown-item command="VIEW">共享（仅查看）</el-dropdown-item></el-dropdown-menu></template>
          </el-dropdown>
          <el-button v-if="kind === 'ppt'" type="warning" plain @click="ed && ed.present()">▶ 放映</el-button>
          <el-button v-if="kind === 'sheet'" @click="ed && ed.exportCsv()">导出 CSV</el-button>
          <el-button v-if="kind === 'word'" @click="ed && ed.html()">导出 HTML</el-button>
          <el-button v-if="kind === 'word' || kind === 'markdown'" @click="ed && ed.toggleMode()">{{ kind === 'word' ? '源码 / 可视化' : '切换视图' }}（Ctrl+/）</el-button>
          <el-button @click="showKeys">⌨ 快捷键</el-button>
        </template>
        <el-button v-else @click="saveDownload">下载</el-button>
      </div>
    </div>
    <el-dialog :close-on-click-modal="false" v-model="helpOpen" :title="kind === 'sheet' ? '表格快捷键' : kind === 'ppt' ? '演示文稿快捷键' : '快捷键'" width="520px" append-to-body>
      <table class="wd-keys"><tr v-for="k in helpKeys" :key="k[0]"><td>{{ k[0] }}</td><td><kbd v-for="x in k[1].split(' ')" :key="x">{{ x }}</kbd></td></tr></table>
      <p class="form-tip">Mac 上 Ctrl 对应 ⌘ Command</p>
    </el-dialog>
    <div v-if="meta && blob" class="ne-body">
      <WordEditor v-if="kind === 'word'" ref="ed" :blob="blob" :name="meta.name" @save="persist" @dirty="dirty = true" />
      <SheetEditor v-else-if="kind === 'sheet'" ref="ed" :blob="blob" :name="meta.name" :ext="meta.ext" @save="persist" @dirty="dirty = true" />
      <MarkdownEditor v-else-if="kind === 'markdown'" ref="ed" :blob="blob" :name="meta.name" @save="persist" @dirty="dirty = true" />
      <TextEditor v-else-if="kind === 'text'" ref="ed" :blob="blob" :name="meta.name" :ext="meta.ext" @save="persist" @dirty="dirty = true" />
      <ImageEditor v-else-if="kind === 'image'" ref="ed" :blob="blob" :name="meta.name" :ext="meta.ext" @save="persist" @dirty="dirty = true" />
      <PptEditor v-else-if="kind === 'ppt'" ref="ed" :blob="blob" :name="meta.name" @save="persist" @dirty="dirty = true" />
      <iframe v-else-if="kind === 'pdf'" :src="viewUrl" class="ne-frame" />
      <div v-else-if="kind === 'svg'" class="ne-center"><img :src="viewUrl" alt="SVG 预览" style="max-width:100%;max-height:100%" /></div>
      <pre v-else-if="kind === 'odt'" class="ne-odt">{{ odtText || '（没有读取到文字内容）' }}</pre>
      <div v-else class="empty-state"><b>暂不支持在线预览 .{{ meta.ext }}</b><span>请下载后用本地软件打开</span><el-button type="primary" @click="saveDownload">下载文件</el-button></div>
    </div>
  </div>
</template>

<style>
.ne { display: flex; flex-direction: column; height: calc(100vh - 100px); min-height: 480px; gap: 10px; }
.ne-head { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; padding: 6px 10px; border-radius: 14px; background: rgba(255,255,255,.6); }
.ne-title { font-size: 16px; } .ne-actions { margin-left: auto; display: flex; gap: 6px; flex-wrap: wrap; } .ne-dirty { color: #c2410c; font-style: normal; font-weight: 600; }
.ne-body { flex: 1; min-height: 0; }
.ne-frame { width: 100%; height: 100%; border: 0; border-radius: 12px; background: #fff; }
.ne-center { height: 100%; display: grid; place-items: center; background: #fff; border-radius: 12px; }
.ne-odt { height: 100%; overflow: auto; margin: 0; padding: 20px; background: #fff; border-radius: 12px; white-space: pre-wrap; line-height: 1.8; }
</style>
