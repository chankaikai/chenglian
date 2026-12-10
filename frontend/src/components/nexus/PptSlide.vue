<script setup>
import { W, H, elStyle } from '../../utils/ppt'
defineProps({ slide: Object, scale: { type: Number, default: 1 } })
</script>
<template>
  <div class="ps-wrap" :style="{ width: W * scale + 'px', height: H * scale + 'px' }">
    <div class="ps-inner" :style="{ width: W + 'px', height: H + 'px', background: slide.bg, transform: `scale(${scale})` }">
      <template v-for="e in slide.els" :key="e.id">
        <img v-if="e.type === 'image'" :src="e.src" :style="elStyle(e)" draggable="false" alt="幻灯片图片" />
        <div v-else :style="elStyle(e)">{{ e.text }}</div>
      </template>
    </div>
  </div>
</template>
<style>
.ps-wrap { overflow: hidden; position: relative; }
.ps-inner { position: absolute; left: 0; top: 0; transform-origin: 0 0; overflow: hidden; }
</style>
