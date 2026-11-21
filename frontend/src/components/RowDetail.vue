<template>
  <el-drawer :model-value="modelValue" :title="title" size="480px" append-to-body @update:model-value="(v) => emit('update:modelValue', v)">
    <el-descriptions :column="1" border>
      <el-descriptions-item v-for="([k, v], i) in shown" :key="i" :label="k">{{ v }}</el-descriptions-item>
    </el-descriptions>
    <slot />
    <template #footer>
      <el-button :icon="Printer" @click="print">打印</el-button>
      <el-button type="primary" @click="emit('update:modelValue', false)">关闭</el-button>
    </template>
  </el-drawer>
</template>

<script setup>
import { computed } from 'vue'
import { Printer } from '@element-plus/icons-vue'
import { printDoc } from '../utils/print'

/** 通用行详情：fields 为 [[标签, 值]]，空值显示「—」；点打印按同样内容生成打印页 */
const props = defineProps({
  modelValue: Boolean, title: { type: String, default: '详情' }, no: String, statusText: String,
  fields: { type: Array, default: () => [] }
})
const emit = defineEmits(['update:modelValue'])
const shown = computed(() => props.fields.map(([k, v]) => [k, v === null || v === undefined || v === '' ? '—' : v]))
function print() {
  printDoc({ title: props.title, no: props.no || '-', statusText: props.statusText || '-', fields: shown.value })
}
</script>
