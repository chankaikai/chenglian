<template>
  <el-dropdown trigger="click" @command="pick">
    <span v-if="compact" class="lang-round" :title="cur.name"><span :class="['fi', 'fis', 'fi-' + cur.flag]" /></span>
    <span v-else class="lang-btn"><span :class="['fi', 'fi-' + cur.flag]" /><b>{{ cur.short }}</b></span>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-for="l in LANGS" :key="l.code" :command="l.code" :class="{ on: l.code === locale }">
          <span :class="['fi', 'fi-' + l.flag]" style="margin-right: 10px" />{{ l.name }}
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script setup>
import { computed } from 'vue'
import { LANGS, locale, setLocale } from '../utils/i18n'
import { saveRemote } from '../utils/theme'

const props = defineProps({ remote: { type: Boolean, default: true }, compact: { type: Boolean, default: false } })
const cur = computed(() => LANGS.find((l) => l.code === locale.value) || LANGS[0])
function pick(c) { setLocale(c); if (props.remote) saveRemote() }
</script>

<style scoped>
.lang-round { width: 36px; height: 36px; border-radius: 50%; overflow: hidden; display: block; cursor: pointer; box-shadow: 0 2px 10px rgba(0, 0, 0, .22); border: 2px solid rgba(255, 255, 255, .85); }
.lang-round .fi { width: 100%; height: 100%; line-height: 1; background-size: cover; display: block; }
.lang-round:hover { transform: scale(1.06); }
.lang-btn { display: inline-flex; align-items: center; gap: 8px; cursor: pointer; padding: 4px 10px; border-radius: 999px; background: var(--glass-bg); border: 1px solid var(--glass-border); font-size: 13px; }
.lang-btn:hover { border-color: var(--brand); }
:deep(.on) { color: var(--brand); font-weight: 600; }
</style>
