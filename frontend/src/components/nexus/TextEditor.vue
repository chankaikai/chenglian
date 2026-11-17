<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({ blob: Blob, name: String, ext: String, initial: String, readonly: Boolean })
const emit = defineEmits(['save', 'dirty'])
const text = ref('')
const preview = ref(false)
onMounted(async () => { if (props.initial !== undefined) { text.value = props.initial; return } if (props.blob && props.blob.size) text.value = await props.blob.text() })
const isHtml = computed(() => ['html', 'htm'].includes(props.ext))
function format() {
  try { text.value = JSON.stringify(JSON.parse(text.value), null, 2); emit('dirty') } catch (e) { ElMessage.error('JSON 格式有误：' + e.message) }
}
function save() {
  if (props.ext === 'json') { try { JSON.parse(text.value) } catch (e) { ElMessage.warning('提示：当前内容不是合法 JSON（' + e.message + '），仍已保存') } }
  const b = new Blob([text.value], { type: 'text/plain' }); emit('save', b); return b
}
function getContent() { return text.value }
function setContent(t) { text.value = t || '' }
function pdf() { import('../../utils/nexus').then((m) => m.printAsPdf(isHtml.value ? text.value : '<pre style="white-space:pre-wrap">' + text.value.replace(/[&<>]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' })[c]) + '</pre>', props.name)) }
defineExpose({ save, pdf, getContent, setContent })
</script>

<template>
  <div class="tx">
    <div class="wd-bar">
      <button v-if="ext === 'json' && !readonly" @click="format">格式化 JSON</button>
      <button v-if="isHtml" :class="{ on: preview }" @click="preview = !preview">{{ preview ? '返回编辑' : '预览' }}</button>
      <span class="form-tip">{{ text.length }} 字符</span>
    </div>
    <iframe v-if="preview" class="tx-frame" sandbox="" :srcdoc="text" />
    <textarea v-else v-model="text" :readonly="readonly" class="tx-area" spellcheck="false" @input="emit('dirty')" />
  </div>
</template>

<style>
.tx { display: flex; flex-direction: column; height: 100%; min-height: 0; }
.tx-area, .tx-frame { flex: 1; border: 1px solid rgba(120,140,200,.3); border-radius: 12px; padding: 14px; font: 14px/1.7 'JetBrains Mono', Consolas, monospace; background: #fff; color: #1f2c54; outline: none; resize: none; }
</style>
