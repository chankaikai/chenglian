<template>
  <el-button v-if="allowed" :icon="Upload" @click="open">{{ label }}</el-button>
  <el-dialog v-model="visible" width="760px" append-to-body :close-on-click-modal="false" class="imp-dlg">
    <template #header>
      <div class="imp-head"><span class="imp-ic"><el-icon><Upload /></el-icon></span><div><b>导入{{ title }}</b><small>下载模板 → 填写 → 试运行校验 → 确认导入</small></div></div>
    </template>

    <div class="steps">
      <div v-for="(n, i) in ['下载模板', '选择文件并校验', '确认导入']" :key="n" class="st" :class="{ on: step === i, done: step > i }">
        <i>{{ step > i ? '✓' : i + 1 }}</i><span>{{ n }}</span>
      </div>
    </div>

    <section class="card">
      <div class="ct"><i>1</i><b>下载模板</b></div>
      <p class="hint">模板含表头（带 * 为必填）、一行示例和「填写说明」页，所有列居中对齐并带筛选。编码已存在的数据会被更新，受控字段（成本、信用额度、绩效等级）不会被覆盖。</p>
      <el-button round @click="tpl"><el-icon><Download /></el-icon>下载 {{ title }} 模板</el-button>
    </section>

    <section class="card">
      <div class="ct"><i>2</i><b>选择填好的文件，先试运行</b></div>
      <p class="hint">试运行只检查数据，不会写入。任何一行有问题，整批都不会导入，改完再来。</p>
      <el-upload drag :auto-upload="false" :show-file-list="true" :limit="1" accept=".xlsx" :on-change="onFile" :on-remove="onRemove" :on-exceed="onExceed" ref="upRef" class="up">
        <el-icon class="up-ic"><UploadFilled /></el-icon>
        <div class="up-t">把 .xlsx 文件拖到这里，或 <em>点击选择</em></div>
      </el-upload>
      <el-button type="primary" round :disabled="!file" :loading="busy" @click="check">试运行校验</el-button>
    </section>

    <section v-if="report" class="card">
      <div class="ct"><i>3</i><b>校验结果</b></div>
      <div class="stats">
        <div class="stat"><b>{{ report.total }}</b><span>总行数</span></div>
        <div class="stat ok"><b>{{ report.created }}</b><span>新增</span></div>
        <div class="stat up2"><b>{{ report.updated }}</b><span>更新</span></div>
        <div class="stat" :class="report.errors.length ? 'bad' : 'ok'"><b>{{ report.errors.length }}</b><span>问题</span></div>
      </div>
      <template v-if="report.errors.length">
        <div class="ftool">
          <el-input v-model="kw" clearable placeholder="筛选：输入行号或问题关键字" :prefix-icon="Search" style="max-width: 280px" />
          <span class="hint">显示 {{ shown.length }} / {{ report.errors.length }}</span>
          <el-button text type="primary" @click="errorsToCsv(report.errors)">下载错误报告</el-button>
        </div>
        <el-table :data="shown" size="small" max-height="240" border>
          <el-table-column prop="row" label="位置" width="110" align="center" /><el-table-column prop="message" label="问题" />
        </el-table>
      </template>
      <el-alert v-else-if="!report.committed" type="success" :closable="false" show-icon title="校验通过，可以导入" />
      <el-alert v-if="report.committed" type="success" :closable="false" show-icon :title="`导入完成：新增 ${report.created} 条，更新 ${report.updated} 条`" />
    </section>

    <template #footer>
      <el-button round @click="visible = false">关闭</el-button>
      <el-button type="primary" round :disabled="!canCommit" :loading="busy" @click="commit">确认导入</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { Upload, UploadFilled, Download, Search } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { downloadTemplate, importExcel, importable, errorsToCsv } from '../utils/excel'

const props = defineProps({ type: { type: String, required: true }, title: { type: String, required: true }, label: { type: String, default: '导入' } })
const emit = defineEmits(['done'])
const allowed = ref(false), visible = ref(false), busy = ref(false)
const file = ref(null), report = ref(null), upRef = ref(), kw = ref('')
const shown = computed(() => { const k = kw.value.trim(); return !k ? report.value.errors : report.value.errors.filter((e) => String(e.row).includes(k) || String(e.message).includes(k)) })
onMounted(async () => { allowed.value = (await importable()).some((d) => d.key === props.type) })

const step = computed(() => (report.value?.committed ? 3 : report.value ? 2 : file.value ? 1 : 0))
const canCommit = computed(() => report.value && !report.value.committed && report.value.errors.length === 0 && report.value.total > 0)

function open() { file.value = null; report.value = null; kw.value = ''; visible.value = true }
function onFile(f) { file.value = f.raw; report.value = null }
function onRemove() { file.value = null; report.value = null }
function onExceed(files) { upRef.value.clearFiles(); upRef.value.handleStart(files[0]) }
const tpl = () => downloadTemplate(props.type)

async function check() {
  busy.value = true
  try { report.value = await importExcel(props.type, file.value, true) } finally { busy.value = false }
}
async function commit() {
  await ElMessageBox.confirm(`将新增 ${report.value.created} 条、更新 ${report.value.updated} 条${props.title}数据，确认导入？`, '确认导入', { type: 'warning' })
  busy.value = true
  try {
    report.value = await importExcel(props.type, file.value, false)
    if (report.value.committed) { ElMessage.success('导入完成'); emit('done') }
  } finally { busy.value = false }
}
</script>

<style scoped>
.imp-head { display: flex; align-items: center; gap: 12px; }
.imp-head b { display: block; font-size: 17px; }
.imp-head small { color: var(--text-2); }
.imp-ic { width: 40px; height: 40px; border-radius: 12px; display: grid; place-items: center; font-size: 20px; color: #fff; background: linear-gradient(135deg, var(--brand), var(--brand-2)); }
.steps { display: flex; gap: 8px; margin-bottom: 14px; }
.st { flex: 1; display: flex; align-items: center; justify-content: center; gap: 8px; padding: 8px; border-radius: 12px; background: rgba(127, 127, 127, .08); color: var(--text-2); font-size: 13px; }
.st i { font-style: normal; width: 22px; height: 22px; border-radius: 50%; display: grid; place-items: center; font-size: 12px; background: rgba(127, 127, 127, .25); color: #fff; }
.st.on { background: color-mix(in srgb, var(--brand) 14%, transparent); color: var(--brand); font-weight: 600; }
.st.on i { background: var(--brand); }
.st.done i { background: var(--success); }
.card { border: 1px solid rgba(127, 127, 127, .18); border-radius: 14px; padding: 14px 16px; margin-bottom: 12px; background: rgba(255, 255, 255, .35); }
html.dark .card { background: rgba(255, 255, 255, .04); }
.ct { display: flex; align-items: center; gap: 8px; margin-bottom: 2px; }
.ct i { font-style: normal; width: 22px; height: 22px; border-radius: 7px; display: grid; place-items: center; font-size: 12px; color: #fff; background: var(--brand); }
.hint { color: var(--text-2); font-size: 12px; line-height: 1.7; margin: 4px 0 10px; }
.up { margin-bottom: 10px; }
.up-ic { font-size: 40px; color: var(--brand); margin-top: 6px; }
.up-t { color: var(--text-2); font-size: 13px; padding-bottom: 8px; }
.up-t em { color: var(--brand); font-style: normal; }
.stats { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; margin: 8px 0 12px; }
.stat { text-align: center; padding: 10px 6px; border-radius: 12px; background: rgba(127, 127, 127, .08); }
.stat b { display: block; font-size: 24px; line-height: 1.2; }
.stat span { font-size: 12px; color: var(--text-2); }
.stat.ok b { color: var(--el-color-success); } .stat.up2 b { color: var(--brand); } .stat.bad b { color: var(--el-color-danger); }
.ftool { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; }
</style>
