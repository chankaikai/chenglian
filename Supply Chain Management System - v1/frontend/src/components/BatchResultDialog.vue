<script setup lang="ts">
defineProps<{ modelValue: boolean; result: any }>()
defineEmits<{ (e: 'update:modelValue', v: boolean): void }>()
</script>
<template>
  <el-dialog :model-value="modelValue" title="批量批准结果" width="560px" @update:model-value="$emit('update:modelValue', $event)">
    <div v-if="result">
      <p>本次共处理 <b>{{ result.total }}</b> 条：成功 <b style="color:#26a574">{{ result.success }}</b> 条，失败 <b style="color:#dd6870">{{ result.failedCount }}</b> 条。</p>
      <el-table v-if="result.failed && result.failed.length" :data="result.failed" size="small" border>
        <el-table-column prop="no" label="单号" width="200" />
        <el-table-column prop="reason" label="失败原因" />
      </el-table>
    </div>
    <template #footer><el-button type="primary" @click="$emit('update:modelValue', false)">知道了</el-button></template>
  </el-dialog>
</template>
