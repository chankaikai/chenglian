<template>
  <div>
    <div v-if="!steps.length" class="empty-tip">尚未提交审批</div>
    <template v-for="r in rounds" :key="r.round">
      <div v-if="rounds.length > 1" class="round">第 {{ r.round }} 轮审批</div>
      <el-timeline>
        <el-timeline-item v-for="s in r.steps" :key="s.id" :type="color(s.status)" :hollow="s.status === 'WAITING'"
                          :timestamp="s.actedAt ? fmt(s.actedAt) : ''">
          <div class="node">
            <b>{{ s.nodeName }}</b>
            <el-tag size="small" :type="tagType(STEP_STATUS, s.status)" round>{{ label(STEP_STATUS, s.status) }}</el-tag>
          </div>
          <div v-if="s.reason" class="reason">触发条件：{{ s.reason }}</div>
          <div v-if="s.approverName" class="who">{{ s.approverName }}<span v-if="s.comment">：{{ s.comment }}</span></div>
        </el-timeline-item>
      </el-timeline>
    </template>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { STEP_STATUS, label, tagType, fmt } from '../utils/dict'

const props = defineProps({ steps: { type: Array, default: () => [] } })
const rounds = computed(() => {
  const m = new Map()
  props.steps.forEach((s) => {
    if (!m.has(s.roundNo)) m.set(s.roundNo, [])
    m.get(s.roundNo).push(s)
  })
  return [...m.entries()].map(([round, steps]) => ({ round, steps }))
})
const color = (s) => ({ APPROVED: 'success', REJECTED: 'danger', PENDING: 'warning' }[s] || 'info')
</script>

<style scoped>
.empty-tip { color: var(--text-2); padding: 8px 0; }
.round { font-size: 12px; color: var(--text-2); margin: 8px 0; }
.node { display: flex; gap: 8px; align-items: center; }
.reason { font-size: 12px; color: var(--el-color-warning); margin-top: 2px; }
.who { color: var(--text-2); margin-top: 2px; }
</style>
