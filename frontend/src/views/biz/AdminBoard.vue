<template>
  <div v-loading="loading" class="wrap">
    <div class="glass box"><b>订单与采购额（近 6 个月，不含取消/驳回）</b>
      <div v-for="m in d.monthly" :key="m.month" class="bar"><span class="l">{{ m.month }}</span><i :style="{ width: pct(m.amount, maxAmt) }"></i><span class="v">{{ m.cnt }} 单 / {{ money(m.amount) }}</span></div>
      <el-empty v-if="!d.monthly?.length" description="暂无订单" :image-size="60" />
    </div>
    <div class="two">
      <div class="glass box"><b>订单状态分布</b>
        <div v-for="s in d.byStatus" :key="s.status" class="bar"><span class="l">{{ ORDER_STATUS[s.status]?.[0] || s.status }}</span><i :style="{ width: pct(s.cnt, maxCnt) }"></i><span class="v">{{ s.cnt }}</span></div>
      </div>
      <div class="glass box"><b>供应商采购额排名（前 10）</b>
        <div v-for="s in d.suppliers" :key="s.name" class="bar"><span class="l">{{ s.name }}</span><i :style="{ width: pct(s.amount, maxSup) }"></i><span class="v">{{ s.cnt }} 单 / {{ money(s.amount) }}</span></div>
      </div>
    </div>
    <div class="glass box"><b>各仓库库存</b>
      <el-table :data="d.stock" size="small"><el-table-column prop="name" label="仓库" /><el-table-column prop="skus" label="物料种类" width="120" /><el-table-column label="库存总量（件）" width="160"><template #default="{ row }">{{ Number(row.qty) }}</template></el-table-column></el-table>
    </div>
  </div>
</template>
<script setup>
import { computed, onMounted, ref } from 'vue'
import http from '../../api/http'
import { ORDER_STATUS } from '../../utils/dict'
const loading = ref(false), d = ref({})
const money = (v) => '¥' + Number(v || 0).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
const mx = (l, k) => Math.max(1, ...(l || []).map((x) => Number(x[k])))
const maxAmt = computed(() => mx(d.value.monthly, 'amount')), maxCnt = computed(() => mx(d.value.byStatus, 'cnt')), maxSup = computed(() => mx(d.value.suppliers, 'amount'))
const pct = (v, m) => Math.max(2, Math.round(Number(v) * 100 / m)) + '%'
onMounted(async () => { loading.value = true; try { d.value = await http.get('/sc/admin/report') } finally { loading.value = false } })
</script>
<style scoped>
.wrap { display: flex; flex-direction: column; gap: 14px; }
.box { padding: 16px; }
.two { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
@media (max-width: 900px) { .two { grid-template-columns: 1fr; } }
.bar { display: flex; align-items: center; gap: 10px; margin-top: 10px; font-size: 13px; }
.bar .l { width: 110px; flex: none; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.bar i { display: block; height: 14px; border-radius: 7px; background: var(--el-color-primary); min-width: 4px; }
.bar .v { color: var(--text-2); white-space: nowrap; }
</style>
