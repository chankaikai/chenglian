<template>
  <div>
    <h2 class="page-title">审批中心</h2>
    <p class="page-sub">「待我审批」是需要你签字的单据，你自己提交的不会出现；「待我办理」是单据审批通过后轮到你动手的事，比如收货、检验、发料、出库、付款</p>
    <div class="glass tbl">
      <el-tabs v-model="tab" @tab-change="load">
        <el-tab-pane :label="`待我审批 (${todo.length})`" name="todo" />
        <el-tab-pane :label="`待我办理 (${acts.length})`" name="act" />
        <el-tab-pane label="我已处理" name="done" />
      </el-tabs>
      <template v-if="tab === 'todo'">
        <div v-for="g in groups" :key="g.key" class="grp">
          <div class="grp-title" :class="g.key"><span>{{ g.title }}</span><el-tag round size="small" :type="g.tag">{{ g.items.length }}</el-tag><span class="grp-sub">{{ g.sub }}</span></div>
          <el-table :data="g.items" stripe size="default">
            <el-table-column label="单据类型" width="120"><template #default="{ row }">{{ row.docName || DOC_TYPE[row.docType] || row.docType }}</template></el-table-column>
            <el-table-column prop="docNo" label="单据号" width="170" />
            <el-table-column prop="nodeName" label="审批节点" min-width="160" show-overflow-tooltip />
            <el-table-column prop="reason" label="触发条件" min-width="160" show-overflow-tooltip />
            <el-table-column prop="submitter" label="提交人" width="100" />
            <el-table-column label="已等待" width="110"><template #default="{ row }"><span :class="{ red: row.urgency === 'OVERDUE' }">{{ waitText(row.waitMinutes) }}</span></template></el-table-column>
            <el-table-column label="处理时限" width="150"><template #default="{ row }">{{ fmt(row.dueAt) }}</template></el-table-column>
            <el-table-column label="操作" width="230" fixed="right">
              <template #default="{ row }">
                <el-button type="success" text @click="quick(row)">同意</el-button>
                <el-button type="warning" text @click="openTransfer(row)">转交</el-button>
                <el-button type="primary" text @click="open(row)">去处理</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </template>
      <el-table v-else-if="tab === 'act'" v-loading="loading" :data="acts" stripe>
        <el-table-column prop="stage" label="环节" width="110" />
        <el-table-column prop="no" label="单据号" width="170" />
        <el-table-column label="要做什么" min-width="260"><template #default="{ row }"><b>{{ row.doWhat }}</b></template></el-table-column>
        <el-table-column prop="then" label="办完之后" min-width="260" show-overflow-tooltip />
        <el-table-column label="已等待" width="100"><template #default="{ row }">{{ waitText(row.wait) }}</template></el-table-column>
        <el-table-column label="操作" width="110" fixed="right"><template #default="{ row }"><el-button type="primary" text @click="$router.push(row.route)">去办理</el-button></template></el-table-column>
      </el-table>
      <el-table v-else v-loading="loading" :data="done" stripe>
        <el-table-column label="单据类型" width="120"><template #default="{ row }">{{ DOC_TYPE[row.docType] || row.docType }}</template></el-table-column>
        <el-table-column prop="docNo" label="单据号" width="170" />
        <el-table-column prop="nodeName" label="审批节点" min-width="180" show-overflow-tooltip />
        <el-table-column prop="reason" label="触发条件" min-width="180" show-overflow-tooltip />
        <el-table-column prop="submitter" label="提交人" width="110" />
        <template v-if="tab === 'done'">
          <el-table-column label="结果" width="90"><template #default="{ row }"><el-tag :type="tagType(STEP_STATUS, row.status)" round>{{ label(STEP_STATUS, row.status) }}</el-tag></template></el-table-column>
          <el-table-column label="处理时间" width="170"><template #default="{ row }">{{ fmt(row.actedAt) }}</template></el-table-column>
        </template>
        <el-table-column v-else label="提交时间" width="170"><template #default="{ row }">{{ fmt(row.createdAt) }}</template></el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }"><el-button type="primary" text @click="open(row)">{{ tab === 'todo' ? '去处理' : '查看' }}</el-button></template>
        </el-table-column>
      </el-table>
      <div v-if="!loading && !(tab === 'todo' ? todo : tab === 'act' ? acts : done).length" class="empty-box" v-loading="loading">
        <div style="font-size: 38px">🎉</div>
        <b>{{ tab === 'todo' ? '没有待办，今天很清爽' : tab === 'act' ? '眼下没有需要你动手办理的单据' : '暂时没有处理记录' }}</b>
      </div>
    </div>

    <el-dialog :close-on-click-modal="false" v-model="tfVisible" title="转交审批" width="440px" append-to-body>
      <p style="margin-top: 0">把「{{ tfRow?.docName }} {{ tfRow?.docNo }}」的节点「{{ tfRow?.nodeName }}」交给同岗位的同事处理（出差、请假、回避时使用）。</p>
      <el-select v-model="tfTo" placeholder="选择同事" style="width: 100%" :no-data-text="'没有其他同岗位的同事，请联系管理员'">
        <el-option v-for="c in tfList" :key="c.username" :label="c.username" :value="c.username" />
      </el-select>
      <el-input v-model="tfComment" placeholder="留言（可选）" style="margin-top: 10px" />
      <template #footer><el-button @click="tfVisible = false">取消</el-button><el-button type="primary" :disabled="!tfTo" @click="doTransfer">确认转交</el-button></template>
    </el-dialog>
    <el-drawer v-model="visible" :title="current ? `${DOC_TYPE[current.docType]} · ${current.docNo}` : ''" size="760px" append-to-body>
      <DocView v-if="current" :type="current.docType" :id="current.docId" />
      <template v-if="current && current.status === 'PENDING'" #footer>
        <div class="foot">
          <el-input v-model="comment" type="textarea" :rows="2" placeholder="审批意见（驳回时必填）" />
          <div class="btns">
            <el-button type="danger" plain :loading="acting" @click="act(false)">驳回</el-button>
            <el-button type="primary" :loading="acting" @click="act(true)">同意</el-button>
          </div>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { autoRefresh } from '../../utils/autoRefresh'
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../../api/http'
import DocView from '../../components/DocView.vue'
import { DOC_TYPE, STEP_STATUS, label, tagType, fmt } from '../../utils/dict'

const route = useRoute()
const tab = ref(route.query.tab === 'act' ? 'act' : 'todo')
const todo = ref([]), done = ref([]), acts = ref([])
const loading = ref(false), acting = ref(false), visible = ref(false)
const current = ref(null)
const comment = ref('')

async function load() {
  loading.value = true
  try {
    if (tab.value === 'todo') todo.value = await http.get('/workflow/todo')
    else if (tab.value === 'act') acts.value = await http.get('/workflow/actions')
    else done.value = await http.get('/workflow/done')
    if (tab.value !== 'act') http.get('/workflow/actions', { silent: true }).then((r) => { acts.value = r || [] }).catch(() => {})
  } finally { loading.value = false }
}
const GROUPS = [
  { key: 'OVERDUE', title: '已超时', tag: 'danger', sub: '超过处理时限，请优先处理' },
  { key: 'TODAY', title: '今日需处理', tag: 'warning', sub: '处理时限在今天' },
  { key: 'SOON', title: '即将超时', tag: 'warning', sub: '4 小时内到时限' },
  { key: 'NORMAL', title: '普通', tag: 'info', sub: '' }
]
const groups = computed(() => GROUPS.map((g) => ({ ...g, items: todo.value.filter((t) => t.urgency === g.key) })).filter((g) => g.items.length))
function waitText(min) {
  const m = Number(min) || 0
  if (m < 60) return `${m} 分钟`
  const h = Math.floor(m / 60)
  return h < 24 ? `${h} 小时` : `${Math.floor(h / 24)} 天 ${h % 24} 小时`
}
async function quick(row) {
  await ElMessageBox.confirm(`直接同意「${row.docName || ''} ${row.docNo}」？想看明细请点「去处理」`, '快捷审批', { type: 'warning' })
  await http.post(`/workflow/${row.id}/approve`, { comment: '' })
  ElMessage.success('已同意')
  load()
}
const tfVisible = ref(false), tfRow = ref(null), tfTo = ref(''), tfComment = ref(''), tfList = ref([])
async function openTransfer(row) {
  tfRow.value = row; tfTo.value = ''; tfComment.value = ''
  tfList.value = await http.get(`/workflow/${row.id}/transfer-candidates`)
  tfVisible.value = true
}
async function doTransfer() {
  await http.post(`/workflow/${tfRow.value.id}/transfer`, { to: tfTo.value, comment: tfComment.value })
  ElMessage.success('已转交，对方会收到通知')
  tfVisible.value = false
  load()
}
function open(row) { current.value = row; comment.value = ''; visible.value = true }

async function act(approve) {
  if (!approve && !comment.value.trim()) return ElMessage.warning('请填写驳回原因，方便对方修改')
  acting.value = true
  try {
    await http.post(`/workflow/${current.value.id}/${approve ? 'approve' : 'reject'}`, { comment: comment.value })
    ElMessage.success(approve ? '已同意' : '已驳回，申请人将收到修改提示')
    visible.value = false
    tab.value = 'todo'
    load()
  } finally { acting.value = false }
}
onMounted(load)
autoRefresh(load)
</script>

<style scoped>
.tbl { padding: 8px 16px 14px; }
.grp { margin-bottom: 18px; }
.grp-title { display: flex; align-items: center; gap: 8px; font-weight: 600; margin: 6px 0; }
.grp-title.OVERDUE { color: var(--el-color-danger); }
.grp-sub { font-weight: normal; font-size: 12px; color: var(--text-2); }
.red { color: var(--el-color-danger); font-weight: 600; }
.foot { display: flex; flex-direction: column; gap: 10px; }
.btns { display: flex; justify-content: flex-end; gap: 10px; flex-wrap: wrap; }
@media (max-width: 760px) { .tbl { padding: 6px 4px 10px; } .grp-title { flex-wrap: wrap; } }
</style>
