<template>
  <div v-loading="loading">
    <template v-if="doc">
      <div class="head">
        <div>
          <span class="no">{{ doc.head.no }}</span>
          <el-tag :type="doc.head.tagType || 'info'" round style="margin-left: 8px">{{ doc.head.statusName || doc.head.status }}</el-tag>
        </div>
        <div class="acts">
          <slot name="actions" :head="doc.head" :items="doc.items" />
          <el-button @click="print">打印</el-button>
        </div>
      </div>
      <div v-if="pending" class="pending-bar" :class="{ over: pending.overdue }">
        <span>当前状态：<b>待{{ pending.nodeName }}</b></span>
        <span>待处理人：<b>{{ pending.assignees.length ? pending.assignees.join('、') : '暂无人拥有该角色' }}</b>（{{ pending.roleName }}）</span>
        <el-button v-if="pending.submitter && pending.submitter === auth.user?.username" size="small" type="warning" plain @click="withdraw">撤回</el-button>
        <span>已等待：<b>{{ waitText(pending.waitMinutes) }}</b><el-tag v-if="pending.overdue" type="danger" size="small" round style="margin-left: 6px">已超时</el-tag></span>
      </div>
      <div v-if="doc.flow" class="flow">
        <el-steps :active="doc.flow.state === 'done' ? doc.flow.steps.length : doc.flow.current" finish-status="success"
                  :process-status="doc.flow.state === 'fail' ? 'error' : 'process'" align-center>
          <el-step v-for="s in doc.flow.steps" :key="s" :title="s" />
        </el-steps>
      </div>
      <div v-if="doc.owner" class="owner-bar">
        <span>当前该找：<b>{{ doc.owner.who }}</b>（{{ doc.owner.role }}）</span>
        <span v-if="doc.owner.contact">联系方式：<b>{{ doc.owner.contact }}</b></span>
        <span class="tip">{{ doc.owner.tip }}</span>
      </div>
      <el-descriptions :column="3" border size="small" class="desc">
        <el-descriptions-item v-for="f in doc.head.fields" :key="f[0]" :label="f[0]">{{ f[1] ?? '-' }}</el-descriptions-item>
      </el-descriptions>

      <template v-if="doc.columns && doc.columns.length">
        <h4>明细</h4>
        <el-table :data="doc.items" size="small" border>
          <el-table-column type="index" label="#" width="50" />
          <el-table-column v-for="c in doc.columns" :key="c.prop" :label="c.label" :min-width="c.minWidth || 90" show-overflow-tooltip>
            <template #default="{ row }">{{ row[c.prop] ?? '-' }}</template>
          </el-table-column>
        </el-table>
      </template>

      <template v-if="doc.photos">
        <h4>照片</h4>
        <PhotoWall :type="doc.photos.type" :biz-id="Number(doc.photos.id)" />
      </template>

      <template v-for="x in doc.extra || []" :key="x.title">
        <template v-if="x.rows && x.rows.length">
          <h4>{{ x.title }}</h4>
          <el-table :data="x.rows" size="small" border>
            <el-table-column v-for="c in x.columns" :key="c.prop" :label="c.label" :min-width="c.minWidth || 90" show-overflow-tooltip>
              <template #default="{ row }">{{ c.prop.endsWith('At') ? fmt(row[c.prop]) : (row[c.prop] ?? '-') }}</template>
            </el-table-column>
          </el-table>
        </template>
      </template>

      <h4 v-if="doc.approvals && doc.approvals.length">审批记录</h4>
      <ApprovalTimeline v-if="doc.approvals && doc.approvals.length" :steps="doc.approvals" />
    </template>
  </div>
</template>

<script setup>
import { ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuth } from '../stores/auth'
import http from '../api/http'
import ApprovalTimeline from './ApprovalTimeline.vue'
import PhotoWall from './PhotoWall.vue'
import { printDoc } from '../utils/print'
import { STEP_STATUS, label, fmt } from '../utils/dict'

// 通用单据详情：后端 GET /sc/common/doc/{type}/{id} 返回 head（含展示字段）、columns、items、approvals
const props = defineProps({ type: String, id: [Number, String] })
const emit = defineEmits(['loaded'])
const loading = ref(false)
const doc = ref(null)
const pending = ref(null)
const auth = useAuth()
function waitText(m) {
  m = Number(m || 0)
  if (m < 60) return `${m} 分钟`
  if (m < 1440) return `${Math.floor(m / 60)} 小时`
  return `${Math.floor(m / 1440)} 天`
}
async function withdraw() {
  await ElMessageBox.confirm('撤回后单据回到「审批驳回」状态，你可以修改后重新提交。只有还没人审批时才能撤回，确定撤回吗？', '撤回审批', { type: 'warning' })
  await http.post('/workflow/withdraw', { docType: props.type, docId: props.id })
  ElMessage.success('已撤回，可以修改后重新提交')
  load()
}
async function load() {
  if (!props.id) return
  loading.value = true
  try {
    doc.value = await http.get(`/sc/common/doc/${props.type}/${props.id}`)
    pending.value = null
    try { pending.value = await http.get('/workflow/pending-info', { params: { docType: props.type, docId: props.id } }) } catch (e) { /* 提示条取不到不影响单据 */ }
    emit('loaded', doc.value)
  } finally {
    loading.value = false
  }
}
watch(() => [props.type, props.id], load, { immediate: true })

function print() {
  const d = doc.value
  if (!d) return
  const cols = d.columns || []
  printDoc({
    title: d.head.title || '单据',
    no: d.head.no,
    statusText: d.head.statusName || d.head.status,
    fields: [...(d.head.fields || []), ...(d.flow ? [['流程进度', d.flow.steps.map((x, i) => (i < (d.flow.state === 'done' ? d.flow.steps.length : d.flow.current) ? '✓' : i === d.flow.current ? (d.flow.state === 'fail' ? '✗' : '▶') : '○') + x).join(' → ')]] : []),
      ...(d.owner ? [['当前该找', `${d.owner.who}（${d.owner.role}）${d.owner.contact ? ' ' + d.owner.contact : ''}`]] : [])],
    columns: cols.length ? cols.map((x) => x.label) : null,
    rows: cols.length ? d.items.map((r) => cols.map((x) => r[x.prop] ?? '-')) : null,
    approvals: (d.approvals || []).map((a) => ({
      node: (d.approvals.some((z) => z.roundNo > 1) ? `第${a.roundNo}轮 ` : '') + a.nodeName,
      status: label(STEP_STATUS, a.status), who: a.approverName || '', comment: a.comment || '', time: a.actedAt ? fmt(a.actedAt) : ''
    }))
  })
}
defineExpose({ reload: load, print })
</script>

<style scoped>
.pending-bar { display: flex; gap: 22px; flex-wrap: wrap; padding: 10px 14px; margin-bottom: 10px; border-radius: 8px; border-left: 3px solid var(--el-color-warning); background: rgba(245, 158, 11, .12); font-size: 13px; }
.pending-bar.over { background: rgba(239, 68, 68, .12); border-left-color: var(--el-color-danger); }
.flow { margin: 4px 0 12px; padding: 12px 8px 4px; border-radius: 8px; background: rgba(120, 130, 150, .08); }
.owner-bar { display: flex; gap: 22px; flex-wrap: wrap; padding: 10px 14px; margin-bottom: 12px; border-radius: 8px; border-left: 3px solid var(--brand-strong, var(--el-color-primary)); background: color-mix(in srgb, var(--brand-strong, #3b82f6) 10%, transparent); font-size: 13px; }
.owner-bar .tip { color: var(--text-2); }
.head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; gap: 8px; flex-wrap: wrap; }
.acts { display: flex; gap: 8px; flex-wrap: wrap; }
.no { font-size: 18px; font-weight: 600; }
h4 { margin: 18px 0 8px; }
</style>
