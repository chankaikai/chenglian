<template>
  <img v-if="brand.logo" :src="brand.logo" :width="size" :height="size" class="bl-img" alt="logo" />
  <svg v-else :width="size" :height="size" viewBox="0 0 64 64" class="bl" aria-label="澄链">
    <defs>
      <linearGradient :id="gid" x1="8" y1="6" x2="58" y2="60" gradientUnits="userSpaceOnUse">
        <stop offset="0" stop-color="#4f8cff" /><stop offset="1" stop-color="#5b3df5" />
      </linearGradient>
    </defs>
    <rect x="2" y="2" width="60" height="60" rx="17" :fill="`url(#${gid})`" />
    <rect x="2.75" y="2.75" width="58.5" height="58.5" rx="16.3" fill="none" stroke="#fff" stroke-opacity=".35" stroke-width="1.5" />
    <!-- 两节相扣的链环：供应链；上方一滴水：澄（澄清） -->
    <rect x="13" y="30" width="23" height="15" rx="7.5" fill="none" stroke="#fff" stroke-width="4.2" />
    <rect x="28" y="30" width="23" height="15" rx="7.5" fill="none" stroke="#fff" stroke-opacity=".78" stroke-width="4.2" />
    <path d="M32 9c4.6 6 7.6 9.7 7.6 13.4a7.6 7.6 0 1 1-15.2 0C24.4 18.7 27.4 15 32 9z" fill="#fff" />
    <path d="M28.3 21.6c.2 2.2 1.4 3.6 3.2 4" fill="none" stroke="#5b3df5" stroke-opacity=".45" stroke-width="1.8" stroke-linecap="round" />
  </svg>
</template>
<script setup>
import { brand } from '../stores/brand'
defineProps({ size: { type: Number, default: 36 } })
const gid = 'bl' + Math.random().toString(36).slice(2, 8)
</script>
<style scoped>
.bl, .bl-img { flex-shrink: 0; display: block; }
.bl-img { object-fit: contain; border-radius: 10px; }
</style>
