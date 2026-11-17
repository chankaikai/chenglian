<template>
  <div>
    <h2 class="page-title">数据管理</h2>
    <p class="page-sub">按你的权限导出业务数据为 Excel，或用模板批量导入主数据与用户。每次导出都会记入操作日志</p>

    <div class="glass pane">
      <el-tabs v-model="tab">
        <el-tab-pane label="数据导出" name="export">
          <div class="filters">
            <el-input v-model="keyword" placeholder="关键字（单号、编码、名称等）" clearable style="width: 260px" />
            <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD" range-separator="至" start-placeholder="创建日期起" end-placeholder="创建日期止" style="width: 280px" />
            <span class="hint">筛选条件会应用到下面点击的导出。库存汇总类只支持关键字；单次最多导出 5 万行</span>
          </div>
          <div v-if="!groups.length" class="empty-box"><div style="font-size: 38px">🗂️</div><b>你的角色暂时没有可导出的数据</b></div>
          <div v-for="g in groups" :key="g.name" class="grp">
            <h4>{{ g.name }}</h4>
            <div class="chips">
              <el-button v-for="d in g.items" :key="d.key" :loading="busyKey === d.key" @click="go(d)">
                <el-icon style="margin-right: 4px"><Download /></el-icon>{{ d.title }}
              </el-button>
            </div>
          </div>
        </el-tab-pane>
        <el-tab-pane label="数据导入" name="import">
          <p class="hint" style="margin-bottom: 12px">导入流程：下载模板 → 填写 → 试运行校验 → 确认导入。校验不通过时整批都不会写入。</p>
          <div v-if="!imports.length" class="empty-box"><div style="font-size: 38px">📥</div><b>你的角色暂时没有可导入的数据类型</b></div>
          <div class="chips"><ImportDialog v-for="t in imports" :key="t.key" :type="t.key" :title="t.title" :label="`导入${t.title}`" /></div>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { Download } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import ImportDialog from '../../components/ImportDialog.vue'
import { exportable, importable, exportExcel } from '../../utils/excel'

const tab = ref('export')
const list = ref([]), imports = ref([])
const keyword = ref(''), range = ref(null), busyKey = ref('')
const groups = computed(() => {
  const m = new Map()
  list.value.forEach((d) => { if (!m.has(d.group)) m.set(d.group, []); m.get(d.group).push(d) })
  return [...m].map(([name, items]) => ({ name, items }))
})
async function go(d) {
  busyKey.value = d.key
  try {
    if (await exportExcel(d.key, { keyword: keyword.value, from: range.value?.[0], to: range.value?.[1] })) ElMessage.success(`已导出「${d.title}」`)
  } finally { busyKey.value = '' }
}
onMounted(async () => { list.value = await exportable(); imports.value = await importable() })
</script>

<style scoped>
.pane { padding: 16px 20px; }
.filters { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; margin-bottom: 16px; }
.hint { color: var(--text-2); font-size: 12px; }
.grp { margin-bottom: 14px; }
.grp h4 { margin: 0 0 8px; }
.chips { display: flex; gap: 8px; flex-wrap: wrap; }
</style>
