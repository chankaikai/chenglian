<script setup lang="ts">
import { View,Download,EditPen,CopyDocument,Rank,Delete,Share } from '@element-plus/icons-vue'
defineProps<{isFolder:boolean,canPreview:boolean}>()
const emit=defineEmits<{(e:'preview'):void,(e:'download'):void,(e:'rename'):void,(e:'copy'):void,(e:'move'):void,(e:'remove'):void,(e:'share'):void}>()
</script>
<template>
  <div class="row-actions" @click.stop @dblclick.stop>
    <el-tooltip v-if="!isFolder&&canPreview" content="预览" placement="top"><button class="ra-btn" @click="emit('preview')"><el-icon><View/></el-icon></button></el-tooltip>
    <el-tooltip v-if="!isFolder" content="下载" placement="top"><button class="ra-btn" @click="emit('download')"><el-icon><Download/></el-icon></button></el-tooltip>
    <el-tooltip content="重命名" placement="top"><button class="ra-btn" @click="emit('rename')"><el-icon><EditPen/></el-icon></button></el-tooltip>
    <el-tooltip v-if="!isFolder" content="复制到" placement="top"><button class="ra-btn" @click="emit('copy')"><el-icon><CopyDocument/></el-icon></button></el-tooltip>
    <el-tooltip content="分享" placement="top"><button class="ra-btn" @click="emit('share')"><el-icon><Share/></el-icon></button></el-tooltip>
    <el-tooltip content="移动到" placement="top"><button class="ra-btn" @click="emit('move')"><el-icon><Rank/></el-icon></button></el-tooltip>
    <el-tooltip content="删除" placement="top"><button class="ra-btn ra-danger" @click="emit('remove')"><el-icon><Delete/></el-icon></button></el-tooltip>
  </div>
</template>
<style scoped>
.row-actions{display:inline-flex;gap:6px;align-items:center}
.ra-btn{width:30px;height:30px;border-radius:50%;border:1px solid #e3e8f4;background:#fff;color:#5b6a8c;display:inline-flex;align-items:center;justify-content:center;cursor:pointer;transition:all .15s;padding:0;font-size:15px}
.ra-btn:hover{background:#eef1ff;color:#3f5bff;border-color:#c9d3ff;transform:translateY(-1px);box-shadow:0 3px 8px rgba(63,91,255,.15)}
.ra-danger:hover{background:#fff0f0;color:#e5484d;border-color:#ffd0d2;box-shadow:0 3px 8px rgba(229,72,77,.15)}
</style>
