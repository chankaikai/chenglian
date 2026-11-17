<template>
  <div class="glass pad">
    <template v-if="isAdmin">
      <h3>公司标志与名称</h3>
      <div class="brandrow">
        <BrandLogo :size="64" />
        <div class="bf">
          <el-input v-model="bn" maxlength="30" show-word-limit placeholder="公司名称，显示在侧栏和登录页（不填则为「澄链」）" style="max-width: 360px" />
          <div>
            <el-upload :auto-upload="false" :show-file-list="false" accept="image/png,image/jpeg,image/webp,image/svg+xml" :on-change="pickLogo"><el-button>上传公司 Logo</el-button></el-upload>
            <el-button @click="clearLogo">恢复默认标志</el-button>
            <el-button type="primary" :loading="bsave" @click="saveBrand">保存</el-button>
          </div>
          <span class="tip" style="margin-left:0">支持 PNG / JPG / WEBP / SVG，不超过 600KB，建议使用正方形、透明背景的图片。</span>
        </div>
      </div>
    </template>

    <h3 :style="isAdmin ? 'margin-top: 26px' : ''">{{ t('预设主题') }}</h3>
    <div class="grid">
      <div v-for="p in PRESETS" :key="p.id" class="card" :class="{ on: !theme.custom && theme.id === p.id }" @click="setTheme(p)">
        <div class="pv" :style="{ background: `linear-gradient(135deg, ${p.bg[0]}, ${p.bg[1]}, ${p.bg[2]})` }">
          <i :style="{ background: `linear-gradient(135deg, ${p.brand}, ${p.brand2})` }" />
        </div>
        <b>{{ p.name }}</b>
      </div>
    </div>

    <h3 style="margin-top: 26px">{{ t('液态玻璃') }}</h3>
    <el-form label-position="left" label-width="120px" class="form">
      <el-form-item :label="t('液态玻璃效果')"><el-switch :model-value="lg.on" @change="(v) => setLg({ on: v })" /></el-form-item>
      <el-form-item :label="t('边缘折射')">
        <el-switch :model-value="lg.lens" :disabled="!lg.on || !lg.lensSupported" @change="(v) => setLg({ lens: v })" />
        <span class="tip">{{ lg.lensSupported ? '玻璃边缘会折射背后的内容，略耗性能；卡顿时可关闭' : '当前浏览器不支持（仅 Chrome / Edge 支持），已自动使用高光与通透质感' }}</span>
      </el-form-item>
    </el-form>

    <h3 style="margin-top: 26px">{{ t('自定义主题') }}</h3>
    <el-form label-position="left" label-width="120px" class="form">
      <el-form-item :label="t('主色')"><el-color-picker v-model="c.brand" /></el-form-item>
      <el-form-item :label="t('辅色')"><el-color-picker v-model="c.brand2" /></el-form-item>
      <el-form-item :label="t('背景起始色')"><el-color-picker v-model="c.from" /></el-form-item>
      <el-form-item :label="t('背景结束色')"><el-color-picker v-model="c.to" /></el-form-item>
      <el-form-item :label="t('深色模式')"><el-switch v-model="c.dark" /></el-form-item>
      <el-form-item>
        <el-button type="primary" @click="saveCustom">{{ t('保存为我的主题') }}</el-button>
        <el-button @click="setTheme(PRESETS[0])">{{ t('恢复默认') }}</el-button>
      </el-form-item>
    </el-form>
  </div>
</template>

<script setup>
import { reactive, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { PRESETS, theme, setTheme } from '../../utils/theme'
import { t } from '../../utils/i18n'
import { lg, setLg } from '../../utils/liquidGlass'
import BrandLogo from '../../components/BrandLogo.vue'
import { brand, loadBrand } from '../../stores/brand'
import { useAuth } from '../../stores/auth'
import http from '../../api/http'
import { computed, ref } from 'vue'

const auth = useAuth()
const isAdmin = computed(() => !!auth.user?.roles?.includes('ADMIN'))
const bn = ref(brand.name || ''), bsave = ref(false)
function pickLogo(f) {
  if (f.raw.size > 600 * 1024) return ElMessage.warning('图片不能超过 600KB')
  const r = new FileReader()
  r.onload = () => { brand.logo = r.result }
  r.readAsDataURL(f.raw)
}
function clearLogo() { brand.logo = null }
async function saveBrand() {
  bsave.value = true
  try { await http.put('/settings/brand', { logo: brand.logo || '', name: bn.value }); await loadBrand(); ElMessage.success('已保存') } finally { bsave.value = false }
}

const c = reactive({ brand: theme.brand, brand2: theme.brand2, from: theme.bg[0], to: theme.bg[2], dark: theme.mode === 'dark' })
watch(() => [theme.brand, theme.brand2, theme.mode], () => { c.brand = theme.brand; c.brand2 = theme.brand2; c.from = theme.bg[0]; c.to = theme.bg[2]; c.dark = theme.mode === 'dark' })
function saveCustom() {
  const mid = c.dark ? c.from : c.from
  setTheme({ id: 'custom', name: '自定义', custom: true, mode: c.dark ? 'dark' : 'light', brand: c.brand || '#3b82f6', brand2: c.brand2 || '#6366f1', bg: [c.from || '#e0ecff', mid, c.to || '#e6f7f4'] })
  theme.custom = true
  ElMessage.success(t('已保存'))
}
</script>

<style scoped>
.pad { padding: 22px; }
.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 14px; margin-top: 12px; }
.card { cursor: pointer; border-radius: 14px; padding: 10px; border: 1px solid var(--glass-border); background: var(--glass-bg); text-align: center; }
.card.on { border-color: var(--brand); box-shadow: 0 0 0 2px color-mix(in srgb, var(--brand) 25%, transparent); }
.card:hover { border-color: var(--brand); }
.pv { height: 70px; border-radius: 10px; position: relative; margin-bottom: 8px; }
.pv i { position: absolute; left: 12px; bottom: 12px; width: 44px; height: 14px; border-radius: 8px; }
.form { margin-top: 14px; max-width: 520px; }
.brandrow { display: flex; gap: 18px; align-items: center; margin-top: 12px; }
.bf { display: grid; gap: 10px; }
.tip { margin-left: 12px; font-size: 12px; color: var(--text-2); line-height: 1.5; }
</style>
