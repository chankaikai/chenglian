<template>
  <el-button v-if="allowed" :icon="Download" :loading="busy" @click="go">{{ label }}</el-button>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { Download } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { exportExcel, exportable } from '../utils/excel'

const props = defineProps({
  dataset: { type: String, required: true },
  params: { type: Object, default: () => ({}) },
  label: { type: String, default: '导出 Excel' }
})
const allowed = ref(false), busy = ref(false)
onMounted(async () => { allowed.value = (await exportable()).some((d) => d.key === props.dataset) })
async function go() {
  busy.value = true
  try { if (await exportExcel(props.dataset, props.params)) ElMessage.success('已导出，文件在浏览器的下载位置') } finally { busy.value = false }
}
</script>
