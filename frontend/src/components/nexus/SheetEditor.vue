<script setup>
// 表格编辑器入口：默认用 Univer（保留样式的新版）；地址里带 classic=1 时退回旧版（x-data-spreadsheet），万一新版有问题可以临时用
import { defineAsyncComponent, ref } from 'vue'
const SheetEditorClassic = defineAsyncComponent(() => import('./SheetEditorClassic.vue'))
const Univer = defineAsyncComponent(() => import('./UniverSheet.vue'))
defineProps({ blob: Blob, name: String, ext: String, initial: String, readonly: Boolean })
const emit = defineEmits(['save', 'dirty', 'patch'])
const classic = typeof location !== 'undefined' && /[?&#]classic=1/.test(location.href)
const inner = ref(null)
const call = (n) => (...a) => inner.value && inner.value[n] && inner.value[n](...a)
defineExpose({ save: call('save'), pdf: call('pdf'), exportCsv: call('exportCsv'), applyPatches: call('applyPatches'), getContent: call('getContent'), setContent: call('setContent') })
</script>

<template>
  <SheetEditorClassic v-if="classic" ref="inner" v-bind="$props" @save="emit('save', $event)" @dirty="emit('dirty')" @patch="emit('patch', $event)" />
  <Univer v-else ref="inner" v-bind="$props" @save="emit('save', $event)" @dirty="emit('dirty')" @patch="emit('patch', $event)" />
</template>
