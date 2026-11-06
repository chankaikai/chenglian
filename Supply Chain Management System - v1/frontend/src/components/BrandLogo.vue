<script setup lang="ts">
/** 澄链标识：六边形仓储单元 + 三个节点首尾相连的闭环（采购→仓储→销售），线条上有流动的光点。 */
defineProps<{size?:number|string,light?:boolean,animated?:boolean}>()
const uid=Math.random().toString(36).slice(2,8)
</script>
<template>
  <svg class="brand-logo" :class="{animated:animated!==false}" :width="size||32" :height="size||32" viewBox="0 0 48 48" fill="none" aria-label="澄链">
    <defs>
      <linearGradient :id="'bl-'+uid" x1="6" y1="4" x2="42" y2="44" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#6C7BFF"/><stop offset="1" stop-color="#1FB8C4"/></linearGradient>
    </defs>
    <path class="bl-hex" d="M24 3.5 41.5 13.75v20.5L24 44.5 6.5 34.25v-20.5Z" :stroke="light?'rgba(255,255,255,.55)':`url(#bl-${uid})`" stroke-width="2.4" stroke-linejoin="round"/>
    <path class="bl-loop" d="M24 14.5 33.2 30 14.8 30Z" :stroke="light?'#fff':`url(#bl-${uid})`" stroke-width="2.6" stroke-linejoin="round" stroke-linecap="round"/>
    <path class="bl-flow" d="M24 14.5 33.2 30 14.8 30Z" stroke="#fff" stroke-width="2.6" stroke-linejoin="round" stroke-linecap="round" pathLength="100" :opacity="light?0.95:0.9"/>
    <circle class="bl-node n1" cx="24" cy="14.5" r="3.6" :fill="light?'#fff':'#5B6CF0'"/>
    <circle class="bl-node n2" cx="33.2" cy="30" r="3.6" :fill="light?'#fff':'#1FB8C4'"/>
    <circle class="bl-node n3" cx="14.8" cy="30" r="3.6" :fill="light?'#fff':'#9B7BF0'"/>
  </svg>
</template>
<style scoped>
.brand-logo{display:block;overflow:visible}
.bl-flow{stroke-dasharray:10 90;stroke-dashoffset:0;mix-blend-mode:normal}
.animated .bl-flow{animation:bl-run 2.8s linear infinite}
.animated .bl-hex{stroke-dasharray:140;animation:bl-draw 1.6s ease-out both}
.animated .bl-node{transform-box:fill-box;transform-origin:center;animation:bl-pulse 2.8s ease-in-out infinite}
.animated .n2{animation-delay:.93s}.animated .n3{animation-delay:1.86s}
@keyframes bl-run{to{stroke-dashoffset:-100}}
@keyframes bl-draw{from{stroke-dashoffset:140}to{stroke-dashoffset:0}}
@keyframes bl-pulse{0%,100%{transform:scale(1)}50%{transform:scale(1.28)}}
@media(prefers-reduced-motion:reduce){.animated .bl-flow,.animated .bl-hex,.animated .bl-node{animation:none}}
</style>
