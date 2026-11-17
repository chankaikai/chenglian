<template>
  <div class="pw">
    <div v-for="(p, i) in items" :key="p.id" class="ph">
      <el-image :src="p.url" fit="cover" :preview-src-list="urls" :initial-index="i" preview-teleported class="img" />
      <el-icon v-if="editable" class="del" @click="remove(p)"><CloseBold /></el-icon>
    </div>
    <label v-if="editable && items.length < 20" class="add" :class="{ busy }">
      <input type="file" accept="image/png,image/jpeg,image/webp" multiple hidden @change="pick" />
      <el-icon><Camera /></el-icon><span>{{ busy ? '上传中' : '拍照/选图' }}</span>
    </label>
    <div v-if="!editable && !items.length" class="none">没有照片</div>
  </div>
</template>
<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Camera, CloseBold } from '@element-plus/icons-vue'
import { listFiles, uploadFile, removeFile } from '../utils/files'

const props = defineProps({ iqcId: { type: Number, default: null }, bizId: { type: Number, default: null }, type: { type: String, default: 'IQC' }, editable: Boolean })
const bid = computed(() => props.bizId ?? props.iqcId)
const emit = defineEmits(['count'])
const items = ref([]), busy = ref(false)
const urls = computed(() => items.value.map((p) => p.url))

function free() { items.value.forEach((p) => URL.revokeObjectURL(p.url)) }
async function load() {
  free()
  const list = await listFiles(props.type, bid.value)
  const out = []
  for (const a of list) {
    try {
      const r = await fetch(`/api/files/${a.id}/download`, { headers: { Authorization: `Bearer ${localStorage.getItem('token')}` } })
      if (r.ok) out.push({ id: a.id, url: URL.createObjectURL(await r.blob()), att: a })
    } catch { /* 单张失败不影响其它 */ }
  }
  items.value = out
  emit('count', out.length)
}
async function pick(e) {
  const files = [...e.target.files]; e.target.value = ''
  busy.value = true
  try {
    for (const f of files) {
      if (f.size > 10 * 1024 * 1024) { ElMessage.warning(`${f.name} 超过 10MB，已跳过`); continue }
      await uploadFile(props.type, bid.value, f)
    }
    await load()
  } finally { busy.value = false }
}
async function remove(p) { await removeFile(p.att); await load() }
watch(bid, load, { immediate: true })
onBeforeUnmount(free)
</script>
<style scoped>
.pw { display: flex; flex-wrap: wrap; gap: 8px; }
.ph { position: relative; width: 84px; height: 84px; }
.img { width: 84px; height: 84px; border-radius: 8px; }
.del { position: absolute; top: 2px; right: 2px; background: rgba(0,0,0,.55); color: #fff; border-radius: 50%; padding: 3px; cursor: pointer; font-size: 12px; }
.add { width: 84px; height: 84px; border: 1px dashed var(--el-border-color); border-radius: 8px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 4px; cursor: pointer; font-size: 12px; color: var(--text-2); }
.add.busy { opacity: .5; pointer-events: none; }
.none { color: var(--text-2); font-size: 12px; }
</style>
