<template>
  <div class="pw">
    <div v-for="p in items" :key="p.id" class="ph">
      <el-image v-if="p.isImg" :src="p.url" fit="cover" :preview-src-list="urls" :initial-index="urls.indexOf(p.url)" preview-teleported class="img" />
      <div v-else class="doc" :title="p.att.fileName" @click="open(p)"><el-icon><Document /></el-icon><span>{{ p.att.fileName }}</span></div>
      <el-icon v-if="editable" class="del" @click="remove(p)"><CloseBold /></el-icon>
    </div>
    <label v-if="editable && items.length < 20" class="add" :class="{ busy }">
      <input type="file" :accept="docs ? DOC_ACCEPT : 'image/png,image/jpeg,image/webp'" multiple hidden @change="pick" />
      <el-icon><Camera /></el-icon><span>{{ busy ? '上传中' : docs ? '上传文件' : '拍照/选图' }}</span>
    </label>
    <div v-if="!editable && !items.length" class="none">{{ docs ? '没有文件' : '没有照片' }}</div>
  </div>
</template>
<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Camera, CloseBold, Document } from '@element-plus/icons-vue'
import { listFiles, uploadFile, removeFile, openFile } from '../utils/files'

const props = defineProps({ iqcId: { type: Number, default: null }, bizId: { type: Number, default: null }, type: { type: String, default: 'IQC' }, editable: Boolean, docs: Boolean })
const DOC_ACCEPT = 'image/png,image/jpeg,image/webp,application/pdf,.doc,.docx,.xls,.xlsx'
const IMG_RE = /\.(png|jpe?g|webp)$/i
const bid = computed(() => props.bizId ?? props.iqcId)
const emit = defineEmits(['count'])
const items = ref([]), busy = ref(false)
const urls = computed(() => items.value.filter((p) => p.isImg).map((p) => p.url))
const open = (p) => openFile(p.att)

function free() { items.value.forEach((p) => p.url && URL.revokeObjectURL(p.url)) }
async function load() {
  free()
  const list = await listFiles(props.type, bid.value)
  const out = []
  for (const a of list) {
    try {
      const r = await fetch(`/api/files/${a.id}/download`, { headers: { Authorization: `Bearer ${localStorage.getItem('token')}` } })
      if (r.ok) {
        const isImg = IMG_RE.test(a.fileName || '')
        out.push({ id: a.id, isImg, url: isImg ? URL.createObjectURL(await r.blob()) : '', att: a })
      }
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
.doc { width: 84px; height: 84px; border: 1px solid var(--el-border-color); border-radius: 8px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 4px; padding: 4px; cursor: pointer; font-size: 11px; box-sizing: border-box; }
.doc span { max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.none { color: var(--text-2); font-size: 12px; }
</style>
