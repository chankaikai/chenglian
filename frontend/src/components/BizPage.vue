<template>
  <div>
    <h2 class="page-title">{{ title }}</h2>
    <p class="page-sub">{{ subtitle }}</p>

    <div class="glass bar">
      <el-input v-if="keywordHint" v-model="keyword" :placeholder="keywordHint" clearable style="width: 240px" :prefix-icon="Search"
                @keyup.enter="reload" @clear="reload" />
      <template v-for="f in filters" :key="f.prop">
        <el-select v-if="f.type !== 'date'" v-model="query[f.prop]" :placeholder="f.label" clearable filterable style="width: 160px" @change="reload">
          <el-option v-for="o in optsOf(f)" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <el-date-picker v-else v-model="query[f.prop]" type="date" value-format="YYYY-MM-DD" :placeholder="f.label" clearable style="width: 150px" @change="reload" />
      </template>
      <el-button @click="reload">查询</el-button>
      <ExportButton v-if="exportKey" :dataset="exportKey" :params="{ keyword, ...query }" />
      <el-button :icon="Printer" @click="printList">打印列表</el-button>
      <div class="grow" />
      <slot name="toolbar" />
      <el-button v-for="(b, bi) in toolbar" :key="b.label" :type="b.type || (bi === 0 && !(crud && canCreate) ? 'primary' : 'default')" :icon="b.icon || (/^(新|添加|发布|创建)/.test(b.label) ? Plus : undefined)" @click="runAction(b, null)">{{ b.label }}</el-button>
      <el-button v-if="crud && canCreate" type="primary" :icon="Plus" @click="openForm({ title: '新建' + entityName, fields, method: 'post', url: () => endpoint, initial: () => ({ ...defaults }) }, null)">新建{{ entityName }}</el-button>
    </div>

    <div class="glass tbl">
      <el-table v-loading="loading" :data="rows" stripe row-key="id" empty-text=" " @sort-change="onSort" :row-class-name="() => (detail ? 'clickable' : '')" v-row-keys="(i) => onRow(rows[i], { label: '' })" @row-click="onRow">
        <el-table-column v-for="c in columns" :key="c.prop" :prop="c.prop" :label="c.label" :width="c.width" :min-width="c.minWidth || 100" :align="c.align || numAlign(c)" :sortable="sortable(c) ? 'custom' : false" show-overflow-tooltip>
          <template #default="{ row }">
            <template v-if="c.map">
              <!-- 状态：普通状态用「圆点 + 文字」，只有危险（驳回、逾期、失败）才用带底色的标签，一眼能看出哪些要立刻处理 -->
              <el-tag v-if="tagType(c.map, row[c.prop]) === 'danger'" type="danger" effect="light" round>{{ label(c.map, row[c.prop]) }}</el-tag>
              <span v-else class="st" :class="'st-' + (tagType(c.map, row[c.prop]) || 'primary')"><i />{{ label(c.map, row[c.prop]) }}</span>
            </template>
            <el-link v-else-if="c.link && docType" type="primary" @click="openDoc(row)">{{ show(c, row) }}</el-link>
            <span v-else>{{ show(c, row) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="hasOps" label="操作" :width="opsWidth" fixed="right">
          <template #default="{ row }">
            <template v-for="a in actionsOf(row).main" :key="a.label">
              <el-button link :type="a.danger ? 'danger' : 'primary'" @click="a.run()">{{ a.label }}</el-button>
            </template>
            <el-dropdown v-if="actionsOf(row).more.length" trigger="click" @command="(a) => a.run()">
              <el-button link type="primary" aria-label="更多操作">更多 ▾</el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item v-for="a in actionsOf(row).more" :key="a.label" :command="a" :class="{ 'more-danger': a.danger }">{{ a.label }}</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!loading && rows.length === 0" class="empty-box">
        <svg class="empty-ico" viewBox="0 0 48 48" width="44" height="44" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 28l6-16h24l6 16v8a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2v-8z" /><path d="M6 28h11l2 4h10l2-4h11" /></svg>
        <b>{{ filtered ? '没有符合条件的' + entityName : '还没有' + entityName }}</b>
        <div>{{ filtered ? '换个关键词或筛选条件试试' : emptyHint }}</div>
        <el-button v-if="filtered" size="small" @click="clearFilters">清除筛选</el-button>
      </div>
      <el-pagination v-model:current-page="page.current" v-model:page-size="page.size" :total="page.total" layout="total, sizes, prev, pager, next, jumper"
                     :page-sizes="[10, 20, 50, 100]" background class="pager" @change="load" />
    </div>

    <el-dialog v-model="visible" :title="dlg.title" width="620px" append-to-body :close-on-click-modal="false" :before-close="guard.beforeClose">
      <p v-if="dlg.tip" class="tip">{{ dlg.tip }}</p>
      <p v-if="dlg.fields.some((f) => f.required)" class="req-tip"><span>*</span> 为必填项</p>
      <el-form ref="formRef" :model="form" label-position="top" class="grid">
        <el-form-item v-for="f in dlg.fields" :key="f.prop" :label="f.label + (f.unit ? '（' + f.unit + '）' : '')" :prop="f.prop" :class="{ full: f.type === 'textarea' || f.type === 'payorg' || f.full }"
                      :rules="rulesOf(f)">
          <el-select v-if="f.type === 'select' || f.type === 'multiselect'" v-model="form[f.prop]" :multiple="f.type === 'multiselect'" filterable clearable
                     :disabled="locked(f)" style="width: 100%">
            <el-option v-for="o in optsOf(f)" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <PayOrgPicker v-else-if="f.type === 'payorg'" v-model="form[f.prop]" />
          <el-input-number v-else-if="f.type === 'number'" v-model="form[f.prop]" :min="f.min ?? 0" :max="f.max ?? 9999999999" :precision="f.precision ?? 2" controls-position="right" style="width: 100%" />
          <el-date-picker v-else-if="f.type === 'date'" v-model="form[f.prop]" type="date" value-format="YYYY-MM-DD" :disabled-date="f.future ? futureOnly : undefined" style="width: 100%" />
          <el-switch v-else-if="f.type === 'switch'" v-model="form[f.prop]" :active-value="1" :inactive-value="0" />
          <el-input v-else v-model="form[f.prop]" :type="f.type === 'textarea' ? 'textarea' : 'text'" @keyup.enter="f.type !== 'textarea' && !saving && submit()" :rows="3" :disabled="locked(f)" :placeholder="f.placeholder" :maxlength="f.maxlength || (f.type === 'textarea' ? 300 : 100)" :show-word-limit="f.type === 'textarea'" clearable />
          <div v-if="f.hint" class="hint">{{ f.hint }}</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="guard.tryClose(() => (visible = false))">{{ guard.isDirty() ? '放弃' : '取消' }}</el-button>
        <el-button type="primary" :loading="saving" @click="submit">{{ dlg.okText || curAction?.label || '提交' }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="photoVisible" :title="photoCfg.title || '照片'" width="520px" append-to-body>
      <PhotoWall v-if="photoVisible" :type="photoCfg.type" :biz-id="Number(photoRow.id)" :editable="photoCfg.editable ? photoCfg.editable(photoRow) : false" :docs="!!photoCfg.docs" />
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="detailTitle" size="min(560px, 96vw)" append-to-body>
      <template v-if="detailRow">
        <div class="d-head"><span class="d-tip">点击表格行可查看全部字段</span><el-button :icon="Printer" @click="printDetail">打印</el-button></div>
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item v-for="c in columns" :key="c.prop" :label="c.label">{{ cellText(c, detailRow) }}</el-descriptions-item>
        </el-descriptions>
      </template>
    </el-drawer>

    <el-drawer v-model="docVisible" :title="docTitle" size="min(820px, 96vw)" append-to-body>
      <DocView v-if="docVisible" :type="docType" :id="docId" />
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus, Printer } from '@element-plus/icons-vue'
import { useRouter } from 'vue-router'
import http from '../api/http'
import ExportButton from './ExportButton.vue'
import DocView from './DocView.vue'
import PhotoWall from './PhotoWall.vue'
import PayOrgPicker from './PayOrgPicker.vue'
import { label, tagType, fmt, money } from '../utils/dict'
import { vRowKeys } from '../utils/rowKeys'
import { createDirtyGuard } from '../utils/dirtyGuard'
import { printDoc } from '../utils/print'

/**
 * 配置驱动的业务列表页：查询条件 + 表格 + 新建/编辑/删除 + 行内动作（弹表单、确认或直接调用）。
 * columns: { prop, label, width, map(状态字典), fmt('date'|'money'|函数), link(点击打开单据详情) }
 * filters: { prop, label, options | optionsKind }
 * fields : { prop, label, type(text/textarea/number/select/multiselect/date/switch), required, options | optionsKind, lockOnEdit, hint }
 * rowActions / toolbar: { label, show(row), confirm, form:{title,fields,tip,initial(row)}, url(row), method, body(row,form), done }
 */
const props = defineProps({
  title: String, subtitle: { type: String, default: '' }, entityName: { type: String, default: '记录' },
  endpoint: { type: String, required: true },
  columns: { type: Array, required: true },
  filters: { type: Array, default: () => [] },
  keywordHint: { type: String, default: '' },
  crud: Boolean, fields: { type: Array, default: () => [] }, defaults: { type: Object, default: () => ({}) },
  canCreate: { type: Boolean, default: true }, canEdit: { type: Boolean, default: true }, canDelete: { type: Boolean, default: true },
  rowActions: { type: Array, default: () => [] }, toolbar: { type: Array, default: () => [] },
  docType: String, exportKey: String, opsWidth: { type: Number, default: 200 }, emptyHint: { type: String, default: '当前没有可查看的数据' },
  fixedParams: { type: Object, default: () => ({}) },
  detail: { type: Boolean, default: true }   // 点击表格行查看详情（有单据类型的页面打开单据详情，其余显示全部列）
})

const router = useRouter()
const rows = ref([]), loading = ref(false), saving = ref(false), keyword = ref('')
const query = reactive({}), page = reactive({ current: 1, size: 10, total: 0 })
const visible = ref(false), formRef = ref(), form = reactive({})
const guard = createDirtyGuard(() => form)
const dlg = ref({ fields: [] }), curRow = ref(null), curAction = ref(null)
const optCache = reactive({})
const photoVisible = ref(false), photoCfg = ref({}), photoRow = ref({})
const docVisible = ref(false), docId = ref(null), docTitle = ref('')

const hasOps = computed(() => props.crud || props.rowActions.length > 0)

function optKey(f) { return f.optionsUrl || (f.optionsKind ? '/sc/common/options?kind=' + f.optionsKind : null) }
function optsOf(f) {
  if (f.options) return f.options
  const k = optKey(f)
  return (k && optCache[k]) || []
}
// 下拉选项统一在页面加载、打开表单时拉取，渲染时只读缓存
function loadOpts(fs, force) {
  for (const f of fs) {
    const k = optKey(f)
    if (!k || f.options || (!force && optCache[k])) continue
    http.get(f.optionsUrl || '/sc/common/options', { params: f.optionsKind ? { kind: f.optionsKind } : undefined, silent: true }).then((d) => { optCache[k] = d }).catch(() => {})
  }
}
function show(c, row) {
  const v = row[c.prop]
  if (c.fmt === 'date') return v ? String(v).slice(0, 10) : '-'
  if (c.fmt === 'datetime') return fmt(v)
  if (c.fmt === 'money') return money(v)
  if (typeof c.fmt === 'function') return c.fmt(v, row)
  return v === null || v === undefined || v === '' ? '-' : v
}
function locked(f) { return f.lockOnEdit && !!form.id }

async function load() {
  loading.value = true
  try {
    const d = await http.get(props.endpoint, { params: { current: page.current, size: page.size, keyword: keyword.value || undefined, sortBy: sort.prop || undefined, sortDir: sort.order === 'descending' ? 'desc' : undefined, ...props.fixedParams, ...query } })
    rows.value = Array.isArray(d) ? d : d.records
    page.total = Array.isArray(d) ? d.length : d.total
  } finally { loading.value = false }
}
function reload() { page.current = 1; load() }

/** 表单校验规则：必填的给出「请填写 / 请选择」，数量类必须大于 0，和后端 Biz.dec 保持一致 */
/** 行内操作：不超过 3 个直接显示；更多时前 2 个显示，其余收进「更多」菜单，避免操作列被挤爆 */
function actionsOf(row) {
  const list = []
  for (const a of props.rowActions) if (!a.show || a.show(row)) list.push({ label: a.label, danger: a.danger, run: () => runAction(a, row) })
  if (props.crud) {
    if (props.canEdit) list.push({ label: '编辑', run: () => openForm({ title: '编辑' + props.entityName, fields: props.fields, method: 'put', url: (r) => props.endpoint + '/' + r.id, initial: (r) => ({ ...r }) }, row) })
    if (props.canDelete) list.push({ label: '删除', danger: true, run: () => remove(row) })
  }
  return list.length > 3 ? { main: list.slice(0, 2), more: list.slice(2) } : { main: list, more: [] }
}

function rulesOf(f) {
  if (!f.required) return []
  const pick = f.type === 'select' || f.type === 'multiselect' || f.type === 'date' || f.type === 'payorg'
  const msg = (pick ? '请选择' : '请填写') + f.label
  // 不用 async-validator 自带的 required+whitespace：它按字符串比较，选了数字 ID（商品、仓库）或数字（数量）后仍会报"请选择"
  const empty = (v) => v === null || v === undefined || v === '' || (Array.isArray(v) ? v.length === 0 : typeof v === 'string' && v.trim() === '')
  const rules = [{ validator: (r, v, cb) => (empty(v) ? cb(new Error(msg)) : cb()), trigger: ['blur', 'change'] }]
  if (f.type === 'number' && !f.allowZero) {
    rules.push({ validator: (r, v, cb) => (!empty(v) && Number(v) <= 0 ? cb(new Error(f.label + '必须大于 0')) : cb()), trigger: ['blur', 'change'] })
  }
  return rules
}

function openForm(a, row) {
  curAction.value = a; curRow.value = row
  dlg.value = { title: a.form?.title || a.title || a.label, fields: a.form?.fields || a.fields || [], tip: a.form?.tip, okText: a.form?.okText }
  Object.keys(form).forEach((k) => delete form[k])
  const init = (a.form?.initial || a.initial)
  Object.assign(form, init ? init(row) : {})
  detailVisible.value = false; docVisible.value = false     // 一次只显示一层：先收起详情抽屉，再打开表单
  guard.mark()
  Promise.resolve(loadOpts(dlg.value.fields, true)).finally(() => guard.mark())   // 选项加载完、默认值写入后再记初始状态
  visible.value = true
}
async function call(a, row, body) {
  const url = typeof a.url === 'function' ? a.url(row) : a.url
  const method = a.method || 'post'
  await http[method](url, body)
}
async function runAction(a, row) {
  if (a.to) { router.push(a.to(row)); return }
  if (a.photos) { photoCfg.value = { title: a.label, ...a.photos }; photoRow.value = row; photoVisible.value = true; return }
  if (a.view) {
    await ElMessageBox.alert(a.view(row).content || '（无内容）', a.view(row).title || a.label, { confirmButtonText: '知道了', customStyle: { whiteSpace: 'pre-wrap' } })
    return
  }
  if (a.form) return openForm(a, row)
  if (a.confirm) await ElMessageBox.confirm(typeof a.confirm === 'function' ? a.confirm(row) : a.confirm, a.label, { type: a.danger ? 'warning' : 'info' })
  await call(a, row, a.body ? a.body(row, {}) : {})
  ElMessage.success(a.okMsg || '操作成功')
  a.done ? a.done(row) : null
  load()
}
/** 只能选今天到三年内的日期，和后端 Biz.dateAhead 一致 */
function futureOnly(d) {
  const t = new Date(); t.setHours(0, 0, 0, 0)
  const m = new Date(t); m.setFullYear(m.getFullYear() + 3)
  return d < t || d > m
}

async function submit() {
  await formRef.value.validate()
  saving.value = true
  try {
    const a = curAction.value
    const body = a.body ? a.body(curRow.value, { ...form }) : { ...form }
    await call(a, curRow.value, body)
    ElMessage.success(a.okMsg || '已保存')
    visible.value = false
    load()
  } finally { saving.value = false }
}
async function remove(row) {
  await ElMessageBox.confirm(`确定删除「${row.name || row.code || row.id}」吗？`, '删除确认', { type: 'warning', confirmButtonText: '确定删除', confirmButtonClass: 'el-button--danger' })
  await http.delete(`${props.endpoint}/${row.id}`)
  ElMessage.success('已删除')
  if (rows.value.length === 1 && page.current > 1) page.current--
  load()
}
const detailVisible = ref(false), detailRow = ref(null)
const rowNo = (r) => r.no || r.code || r.name || (r.id ? '#' + r.id : '')
const detailTitle = computed(() => (detailRow.value ? `${props.entityName}详情 · ${rowNo(detailRow.value)}` : ''))
// 表格里怎么显示，详情和打印里就怎么显示
function cellText(c, row) {
  return c.map ? label(c.map, row[c.prop]) : String(show(c, row))
}
function onRow(row, column) {
  if (!props.detail || column?.label === '操作') return
  if (props.docType && row.id) { openDoc(row); return }
  detailRow.value = row
  detailVisible.value = true
}
/** 数量、单价、金额类的列默认右对齐，方便上下比较大小 */
const sort = reactive({ prop: null, order: null })
/** 列表为空时，区分「本来就没有数据」和「筛选后没有结果」，后者给一个清除筛选的按钮 */
const filtered = computed(() => !!keyword.value || Object.values(query).some((v) => v !== '' && v !== null && v !== undefined))
function clearFilters() { keyword.value = ''; for (const k of Object.keys(query)) query[k] = undefined; reload() }
/** 数字、金额、日期列可以点表头排序（服务端排序，整张表排，不只是当前页） */
function sortable(c) { return c.sortable !== false && !c.map && !c.fmt?.call && (numAlign(c) === 'right' || ['date', 'datetime'].includes(c.fmt)) }
function onSort({ prop, order }) { sort.prop = order ? prop : null; sort.order = order; page.current = 1; load() }
function numAlign(c) { return !c.map && /(qty|price|amount|total|sum|cost|fee|stock)$/i.test(c.prop || '') ? 'right' : undefined }
function statusColumn() { return props.columns.find((c) => c.map && /status|状态/i.test(c.prop + c.label)) }
function printDetail() {
  const r = detailRow.value
  if (!r) return
  const sc = statusColumn()
  printDoc({
    title: props.entityName, no: rowNo(r), statusText: sc ? cellText(sc, r) : '',
    fields: props.columns.map((c) => [c.label, cellText(c, r)])
  })
}
function printList() {
  printDoc({
    title: props.title || props.entityName, no: '', statusText: `共 ${page.total} 条，本页 ${rows.value.length} 条`,
    fields: [], columns: props.columns.map((c) => c.label), rows: rows.value.map((r) => props.columns.map((c) => cellText(c, r))),
    footer: '列表打印件仅含当前页数据，仅供内部使用。'
  })
}
function openDoc(row) {
  docId.value = row.id
  docTitle.value = row.no || row.code || '单据详情'
  docVisible.value = true
}

defineExpose({ reload: load })
onMounted(() => { loadOpts(props.filters, false); load() })
</script>

<style scoped>
.bar { display: flex; gap: 10px; padding: 12px 16px; margin-bottom: 14px; align-items: center; flex-wrap: wrap; }
.grow { flex: 1; }
.tbl { padding: 8px 12px 14px; }
.pager { justify-content: flex-end; margin-top: 12px; }
.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 16px; }
.grid .full { grid-column: 1 / -1; }
.st { display: inline-flex; align-items: center; gap: 6px; white-space: nowrap; }
.st i { width: 7px; height: 7px; border-radius: 50%; background: var(--el-color-primary); flex-shrink: 0; }
.st-success i { background: var(--el-color-success); }
.st-warning i { background: var(--el-color-warning); }
.st-info i { background: #9ca3af; }
.empty-ico { color: var(--text-2); opacity: .7; }
.empty-box b { display: block; margin: 6px 0 2px; color: var(--text); font-weight: 600; }
.empty-box .el-button { margin-top: 10px; }
.tip { margin: 0 0 12px; color: var(--el-text-color-secondary); font-size: 13px; }
.req-tip { margin: -6px 0 12px; font-size: 12px; color: var(--el-text-color-secondary); }
.req-tip span { color: var(--el-color-danger); }
.hint { font-size: 12px; color: var(--el-text-color-secondary); line-height: 1.4; margin-top: 2px; }
@media (max-width: 760px) {
  .bar { padding: 10px 12px; gap: 8px; }
  .grid { grid-template-columns: minmax(0, 1fr); }
  .pager { justify-content: center; }
  .tbl { padding: 6px 4px 10px; }
}
:deep(.clickable) { cursor: pointer; }
.d-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; }
.d-tip { color: var(--el-text-color-secondary); font-size: 12px; }
.more-danger { color: var(--el-color-danger); }
</style>
