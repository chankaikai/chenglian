<template>
  <div class="glass pad">
    <h3>{{ t('选择界面语言') }}</h3>
    <p class="tip">整个系统的界面文字都会随语言切换（菜单、按钮、表格、弹窗等）；你自己输入的内容、聊天内容和在线文档保持原文。</p>
    <el-alert v-if="locale !== 'zh-CN'" :type="mtStatus === 'ready' ? 'success' : 'info'" :closable="false" show-icon style="margin-bottom: 16px">
      <template #title>
        <span v-if="mtStatus === 'ready'">页面翻译已就绪：内置词典 + 浏览器离线翻译，文字不会发送到任何服务器。</span>
        <span v-else-if="mtStatus === 'downloading'">正在下载语言包… {{ mtProgress }}%</span>
        <span v-else-if="mtStatus === 'needs-click'">需要你点击一次来下载该语言的离线翻译包（约几十 MB，仅首次）。 <el-button size="small" type="primary" @click="enableMachineTranslation">下载并启用</el-button></span>
        <span v-else-if="mtStatus === 'unsupported'">当前浏览器不支持离线翻译（需要较新的 Chrome / Edge 桌面版）：只会翻译内置词典里的常用文字，其余保持中文。</span>
        <span v-else>正在准备页面翻译…</span>
      </template>
    </el-alert>
    <div class="grid">
      <div v-for="l in LANGS" :key="l.code" class="item" :class="{ on: l.code === locale }" @click="pick(l.code)">
        <span :class="['fi', 'fi-' + l.flag, 'flag']" />
        <div><b>{{ l.name }}</b><small>{{ l.code }}</small></div>
        <el-icon v-if="l.code === locale" class="ok"><Check /></el-icon>
      </div>
    </div>
  </div>
</template>

<script setup>
import { LANGS, locale, setLocale, t } from '../../utils/i18n'
import { saveRemote } from '../../utils/theme'
import { mtStatus, mtProgress, enableMachineTranslation } from '../../utils/domI18n'
function pick(c) { setLocale(c); saveRemote() }
</script>

<style scoped>
.pad { padding: 22px; }
.tip { color: var(--text-2); font-size: 13px; margin: 4px 0 16px; }
.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(210px, 1fr)); gap: 12px; }
.item { display: flex; align-items: center; gap: 12px; padding: 12px 14px; border-radius: 14px; cursor: pointer; border: 1px solid var(--glass-border); background: var(--glass-bg); position: relative; }
.item:hover { border-color: var(--brand); }
.item.on { border-color: var(--brand); box-shadow: 0 0 0 2px color-mix(in srgb, var(--brand) 25%, transparent); }
.item small { display: block; color: var(--text-2); }
.flag { width: 30px; height: 22px; border-radius: 4px; background-size: cover; box-shadow: 0 1px 4px rgba(0, 0, 0, .25); }
.ok { position: absolute; right: 12px; color: var(--brand); }
</style>
