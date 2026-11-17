<script setup lang="ts">
import { computed } from 'vue'
import { findSticker } from '../../utils/stickers'
const props = defineProps<{ id: string; size?: number }>()
const s = computed(() => findSticker(props.id))
const px = computed(() => props.size || 120)
</script>
<template>
  <div v-if="s" class="st-tile" :style="{ width: px + 'px', height: px + 'px', background: s.bg }">
    <span class="st-emoji" :style="{ fontSize: px * 0.5 + 'px' }">{{ s.emoji }}</span>
    <b class="st-text" :style="{ fontSize: Math.max(11, px * 0.115) + 'px' }">{{ s.text }}</b>
  </div>
  <span v-else class="form-tip">[表情包]</span>
</template>
<style>
.st-tile{display:flex;flex-direction:column;align-items:center;justify-content:center;gap:4px;border-radius:14px;border:1px solid rgba(255,255,255,.8);box-shadow:0 4px 14px rgba(70,90,160,.12);user-select:none}
.st-emoji{line-height:1.1}.st-text{color:#2a3558;letter-spacing:1px;text-align:center;padding:0 4px}
</style>
