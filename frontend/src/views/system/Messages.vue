<template>
  <div class="glass" style="padding:16px">
    <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px">
      <el-radio-group v-model="unreadOnly" @change="reload">
        <el-radio-button :value="false">全部</el-radio-button>
        <el-radio-button :value="true">未读</el-radio-button>
      </el-radio-group>
      <div>
        <el-button @click="readAll">全部已读</el-button>
        <el-button @click="clearRead">清除已读</el-button>
      </div>
    </div>
    <el-table :data="rows" v-loading="loading" row-key="id" @row-click="open">
      <el-table-column label="级别" width="90">
        <template #default="{ row }">
          <el-tag :type="row.level === 'URGENT' ? 'danger' : row.level === 'WARN' ? 'warning' : 'info'" size="small">
            {{ row.level === 'URGENT' ? '紧急' : row.level === 'WARN' ? '提醒' : '通知' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="标题" min-width="200">
        <template #default="{ row }"><span :style="{ fontWeight: row.readFlag ? 400 : 700 }">{{ row.title }}</span></template>
      </el-table-column>
      <el-table-column prop="content" label="内容" min-width="300" show-overflow-tooltip />
      <el-table-column prop="docNo" label="单号" width="170" />
      <el-table-column label="时间" width="170"><template #default="{ row }">{{ fmt(row.createdAt) }}</template></el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="{ row }"><el-tag v-if="!row.readFlag" type="danger" size="small" effect="dark">未读</el-tag><span v-else>已读</span></template>
      </el-table-column>
    </el-table>
    <el-pagination style="margin-top:12px;justify-content:flex-end" layout="total, sizes, prev, pager, next, jumper" :page-sizes="[10, 20, 50, 100, 200]" :total="total"
      v-model:current-page="current" v-model:page-size="pageSize" @change="load" />
  </div>
</template>
<script setup>
import { autoRefresh } from '../../utils/autoRefresh'
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import http from '../../api/http'
import { fmt } from '../../utils/dict'
import { useAuth } from '../../stores/auth'
import { docRoute } from '../../utils/navCatalog'
const router = useRouter()
const auth = useAuth()
const rows = ref([]); const total = ref(0); const current = ref(1); const pageSize = ref(10); const loading = ref(false); const unreadOnly = ref(false)
async function load() {
  loading.value = true
  try {
    const d = await http.get('/messages', { params: { current: current.value, size: pageSize.value, unreadOnly: unreadOnly.value } })
    rows.value = d.records; total.value = d.total
  } finally { loading.value = false }
}
function reload() { current.value = 1; load() }
async function open(row) {
  if (!row.readFlag) await http.post(`/messages/${row.id}/read`)
  if (row.title && row.title.startsWith('轮到你办理')) router.push('/workflow/todo?tab=act')
  else if (row.docType) router.push(docRoute(row.docType, auth.user?.roles || []) || '/workflow/todo')
  else load()
}
async function readAll() { await http.post('/messages/read-all'); ElMessage.success('已全部标记为已读'); load() }
async function clearRead() { await http.delete('/messages/read'); ElMessage.success('已清除'); load() }
onMounted(load)
autoRefresh(load, 20000, { all: true })
</script>
