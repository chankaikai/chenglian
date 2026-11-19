<template>
  <div class="orgs">
    <button v-for="b in PAY_ORGS" :key="b.code" type="button" class="bk" :class="{ on: modelValue === b.code }" @click="$emit('update:modelValue', b.code)">
      <img v-if="payOrgLogo(b.code)" :src="payOrgLogo(b.code)" :alt="b.name" />
      <i v-else :style="{ background: b.color }">{{ b.name.slice(0, 1).toUpperCase() }}</i>
      <span>{{ b.name }}</span>
    </button>
  </div>
</template>
<script setup>
import { PAY_ORGS, payOrgLogo } from '../utils/payOrgs'
defineProps({ modelValue: { type: String, default: '' } })
defineEmits(['update:modelValue'])
</script>
<style scoped>
.orgs { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; width: 100%; }
.bk { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 10px 4px; border: 1px solid var(--el-border-color); border-radius: 10px; background: transparent; cursor: pointer; color: inherit; font-size: 12px; }
.bk:hover { border-color: var(--el-color-primary-light-5); }
.bk.on { border-color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.bk img { width: 56px; height: 32px; object-fit: contain; }
.bk i { width: 32px; height: 32px; border-radius: 50%; display: grid; place-items: center; color: #fff; font-style: normal; font-weight: 700; }
@media (max-width: 560px) { .orgs { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
</style>
