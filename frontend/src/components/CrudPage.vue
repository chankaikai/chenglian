<template>
  <div>
    <h2 class="page-title">{{ title }}</h2>
    <p class="page-sub">{{ subtitle }}</p>

    <div class="glass bar">
      <el-input v-model="keyword" :placeholder="searchPlaceholder" clearable style="width: 280px"
                :prefix-icon="Search" @keyup.enter="reload" @clear="reload" />
      <el-button @click="reload">查询</el-button>
      <ExportButton v-if="exportKey" :dataset="exportKey" :params="{ keyword }" />
      <ImportDialog v-if="importKey" :type="importKey" :title="entityName" @done="reload" />
      <div class="grow" />
      <el-button v-if="canEdit" type="primary" :icon="Plus" @click="openCreate">新建{{ entityName }}</el-button>
    </div>

    <div class="glass tbl">
      <el-table v-loading="loading" :data="rows" stripe row-key="id" empty-text=" ">
        <el-table-column v-for="c in columns" :key="c.prop" :prop="c.prop" :label="c.label" :width="c.width"
                         :min-width="c.minWidth || 110" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tag v-if="c.tag" :type="c.tag(row[c.prop]) || 'info'" effect="light" round>{{ show(c, row) }}</el-tag>
            <span v-else>{{ show(c, row) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="canEdit" label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-tooltip content="编辑" placement="top"><el-button text circle :icon="Edit" @click="openEdit(row)" /></el-tooltip>
            <el-tooltip content="删除" placement="top"><el-button text circle type="danger" :icon="Delete" @click="remove(row)" /></el-tooltip>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!loading && rows.length === 0" class="empty-box">
        <div style="font-size: 38px">📭</div>
        <b>暂时还没有{{ entityName }}</b>
        <div>{{ canEdit ? '点击右上角「新建」添加第一条吧' : '当前没有可查看的数据' }}</div>
      </div>
      <el-pagination v-model:current-page="page.current" v-model:page-size="page.size" :total="page.total"
                     layout="total, sizes, prev, pager, next, jumper" :page-sizes="[10, 20, 50, 100, 200]" background
                     class="pager" @change="load" />
    </div>

    <el-dialog v-model="visible" :title="(form.id ? '编辑' : '新建') + entityName" width="620px" append-to-body
               :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="grid">
        <el-form-item v-for="f in fields" :key="f.prop" :label="f.label" :prop="f.prop" :class="{ full: f.type === 'textarea' }">
          <el-select v-if="f.type === 'select'" v-model="form[f.prop]" :disabled="lockedField(f)" style="width: 100%">
            <el-option v-for="o in f.options" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-input-number v-else-if="f.type === 'number'" v-model="form[f.prop]" :min="0" :precision="f.precision ?? 2"
                           controls-position="right" style="width: 100%" />
          <el-switch v-else-if="f.type === 'switch'" v-model="form[f.prop]" :active-value="1" :inactive-value="0" />
          <el-input v-else v-model="form[f.prop]" :type="f.type === 'textarea' ? 'textarea' : 'text'"
                    :disabled="lockedField(f)" :placeholder="f.placeholder" clearable />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import ExportButton from './ExportButton.vue'
import ImportDialog from './ImportDialog.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus, Edit, Delete } from '@element-plus/icons-vue'
import http from '../api/http'

const props = defineProps({
  title: String,
  subtitle: { type: String, default: '' },
  entityName: String,
  exportKey: String,
  importKey: String,
  endpoint: String,
  columns: Array,
  fields: Array,
  searchPlaceholder: { type: String, default: '输入编码或名称搜索' },
  canEdit: { type: Boolean, default: true },
  defaults: { type: Object, default: () => ({}) }
})

const rows = ref([])
const loading = ref(false)
const saving = ref(false)
const keyword = ref('')
const visible = ref(false)
const formRef = ref()
const form = reactive({})
const page = reactive({ current: 1, size: 10, total: 0 })

const rules = computed(() => {
  const r = {}
  props.fields.filter((f) => f.required).forEach((f) => {
    r[f.prop] = [{ required: true, message: `请填写${f.label}`, trigger: ['blur', 'change'] }]
  })
  return r
})

function show(c, row) {
  const v = row[c.prop]
  if (c.formatter) return c.formatter(v, row)
  return v === null || v === undefined || v === '' ? '-' : v
}
function lockedField(f) {
  return f.lockOnEdit && !!form.id
}

async function load() {
  loading.value = true
  try {
    const d = await http.get(props.endpoint, { params: { current: page.current, size: page.size, keyword: keyword.value || undefined } })
    rows.value = d.records
    page.total = d.total
  } finally {
    loading.value = false
  }
}
function reload() {
  page.current = 1
  load()
}

function resetForm(data) {
  Object.keys(form).forEach((k) => delete form[k])
  Object.assign(form, { ...props.defaults, ...data })
}
function openCreate() {
  resetForm({})
  visible.value = true
}
function openEdit(row) {
  resetForm(row)
  visible.value = true
}

async function save() {
  await formRef.value.validate()
  saving.value = true
  try {
    if (form.id) await http.put(`${props.endpoint}/${form.id}`, form)
    else await http.post(props.endpoint, form)
    ElMessage.success(`${props.entityName}已保存`)
    visible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function remove(row) {
  await ElMessageBox.confirm(`确定删除「${row.name || row.code}」吗？删除后列表中将不再显示，如需恢复请联系管理员。`,
    '删除确认', { type: 'warning', confirmButtonText: '确定删除', confirmButtonClass: 'el-button--danger' })
  await http.delete(`${props.endpoint}/${row.id}`)
  ElMessage.success('已删除')
  if (rows.value.length === 1 && page.current > 1) page.current--
  load()
}

onMounted(load)
</script>

<style scoped>
.bar { display: flex; gap: 10px; padding: 12px 16px; margin-bottom: 14px; align-items: center; }
.grow { flex: 1; }
.tbl { padding: 8px 12px 14px; }
.pager { justify-content: flex-end; margin-top: 12px; }
.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 16px; }
.grid .full { grid-column: 1 / -1; }
@media (max-width: 760px) {
  .bar { flex-wrap: wrap; padding: 10px 12px; gap: 8px; }
  .grid { grid-template-columns: minmax(0, 1fr); }
  .pager { justify-content: center; }
  .tbl { padding: 6px 4px 10px; }
}
</style>
