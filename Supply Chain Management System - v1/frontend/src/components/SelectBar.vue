<script setup lang="ts">
import { ref } from 'vue'
import { Download } from '@element-plus/icons-vue'
import { downloadExport } from '../api/client'
import { ElMessage } from 'element-plus'

const props = defineProps<{ sel: any; rows: any[]; module?: string; title?: string; canExport?: boolean }>()
const busy = ref(false)
async function doExport() {
  if (!props.module) return
  const ids = props.sel.count > 0 ? props.sel.ids : props.rows.map(r => r.id)
  if (!ids.length) { ElMessage.warning('当前没有可导出的记录'); return }
  busy.value = true
  try { await downloadExport(props.module, ids, props.title || '导出'); ElMessage.success(`已导出 ${ids.length} 条记录`) } catch { /* 错误已由请求拦截器提示 */ } finally { busy.value = false }
}
</script>
<template>
  <div class="select-bar">
    <el-button :disabled="!rows.length" @click="sel.toggleAll()">{{ sel.allSelected ? '取消全选' : '全选' }}</el-button>
    <span class="select-count">{{ sel.count ? `已选 ${sel.count} 项` : `共 ${rows.length} 项` }}</span>
    <el-button v-if="sel.count" text type="info" @click="sel.clear()">清除选择</el-button>
    <el-button v-if="module && canExport !== false" :loading="busy" :disabled="!rows.length" @click="doExport"><el-icon><Download /></el-icon>{{ sel.count ? `导出所选（${sel.count}）` : '导出当前列表' }}</el-button>
    <slot />
  </div>
</template>
<style scoped>.select-bar{display:flex;align-items:center;gap:10px;flex-wrap:wrap;margin:2px 0 12px}.select-count{font-size:12px;color:#77829e}</style>
