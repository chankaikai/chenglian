<template>
  <div v-loading="loading">
    <div class="glass head">
      <div>
        <b>需求 → 报价 → 订单 → 发货 → 验收 → 对账结算</b>
        <span class="sub">超过 {{ data.slaHours }} 小时未处理的进行中单据记为「卡点」，每 30 秒自动刷新</span>
      </div>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
    </div>

    <div class="chain">
      <template v-for="(s, i) in data.stages" :key="s.key">
        <div class="node glass" :class="{ warn: s.overdue > 0 }" @click="$router.push(s.route)">
          <div class="name">{{ s.name }}</div>
          <div class="big">{{ s.active }}</div>
          <div class="lbl">进行中</div>
          <div class="meta">
            <span>累计 {{ s.total }}</span>
            <span>今日新增 {{ s.today }}</span>
          </div>
          <el-tag v-if="s.overdue > 0" type="danger" size="small" effect="dark">卡点 {{ s.overdue }}</el-tag>
          <el-tag v-else type="success" size="small">畅通</el-tag>
        </div>
        <el-icon v-if="i < data.stages.length - 1" class="arrow"><Right /></el-icon>
      </template>
    </div>

    <div class="glass" style="padding:16px;margin-top:16px">
      <h4 style="margin:0 0 10px">卡点单据（按等待时长倒序，最多 15 条）</h4>
      <el-table :data="data.stuck" empty-text="当前没有卡点单据" @row-click="r => $router.push(r.route)">
        <el-table-column prop="stage" label="环节" width="120" />
        <el-table-column prop="docNo" label="单号" min-width="180" />
        <el-table-column label="状态" width="190"><template #default="{ row }">{{ anyStatus(row.status) }}</template></el-table-column>
        <el-table-column label="已等待" width="140">
          <template #default="{ row }"><el-tag type="danger" size="small">{{ wait(row.waitMinutes) }}</el-tag></template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>
<script setup>
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import http from '../api/http'
import { anyStatus } from '../utils/dict'
const loading = ref(false)
const data = reactive({ stages: [], stuck: [], slaHours: 24 })
let timer = null
function wait(m) {
  m = Number(m || 0)
  if (m < 60) return `${m} 分钟`
  if (m < 1440) return `${Math.floor(m / 60)} 小时`
  return `${Math.floor(m / 1440)} 天 ${Math.floor((m % 1440) / 60)} 小时`
}
async function load() {
  loading.value = true
  try { Object.assign(data, await http.get('/board/overview')) } finally { loading.value = false }
}
onMounted(() => { load(); timer = setInterval(() => { if (!document.hidden) load() }, 30000) })
onBeforeUnmount(() => clearInterval(timer))
</script>
<style scoped>
.head { padding: 14px 18px; display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.sub { margin-left: 12px; font-size: 12px; opacity: .65; }
.chain { display: flex; align-items: center; gap: 6px; overflow-x: auto; padding: 4px 2px 10px; }
.node { min-width: 130px; flex: 1; padding: 14px 12px; text-align: center; cursor: pointer; transition: transform .15s; }
.node:hover { transform: translateY(-3px); }
.node.warn { box-shadow: 0 0 0 2px var(--el-color-danger-light-5); }
.name { font-weight: 600; margin-bottom: 6px; }
.big { font-size: 32px; font-weight: 700; line-height: 1.1; }
.lbl { font-size: 12px; opacity: .6; margin-bottom: 6px; }
.meta { display: flex; flex-direction: column; font-size: 12px; opacity: .7; margin-bottom: 8px; }
.arrow { font-size: 20px; opacity: .5; flex-shrink: 0; }
@media (max-width: 760px) {
  .head { flex-wrap: wrap; gap: 6px; padding: 10px 12px; }
  .sub { display: block; margin: 4px 0 0; }
  .chain { flex-direction: column; align-items: stretch; overflow-x: visible; }
  .node { min-width: 0; flex: none; padding: 10px 12px; }
  .arrow { transform: rotate(90deg); align-self: center; }
  .big { font-size: 26px; }
}
</style>
