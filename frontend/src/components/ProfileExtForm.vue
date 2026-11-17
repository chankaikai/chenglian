<template>
  <el-form label-position="top" class="pf">
    <el-form-item label="国别（可输入搜索）" required>
      <el-select v-model="f.countryCode" filterable style="width: 100%" placeholder="选择国家或地区" @change="onCountry">
        <el-option v-for="c in countries" :key="c.code" :label="c.name" :value="c.code" />
      </el-select>
    </el-form-item>
    <div class="row">
      <template v-if="isCN">
        <el-form-item label="省 / 直辖市" required><el-select v-model="f.province" filterable placeholder="省" @change="f.city = ''; f.county = ''"><el-option v-for="p in CN_REGIONS" :key="p.value" :label="p.label" :value="p.label" /></el-select></el-form-item>
        <el-form-item label="市" required><el-select v-model="f.city" filterable placeholder="市" :disabled="!f.province" @change="f.county = ''"><el-option v-for="c in cities" :key="c.value" :label="c.label" :value="c.label" /></el-select></el-form-item>
        <el-form-item label="县 / 区（可不填）"><el-select v-model="f.county" filterable clearable placeholder="县/区" :disabled="!f.city"><el-option v-for="c in counties" :key="c.value" :label="c.label" :value="c.label" /></el-select></el-form-item>
      </template>
      <template v-else>
        <el-form-item label="省 / 州" required><el-input v-model="f.province" maxlength="80" /></el-form-item>
        <el-form-item label="市" required><el-input v-model="f.city" maxlength="80" /></el-form-item>
        <el-form-item label="县 / 区（可不填）"><el-input v-model="f.county" maxlength="80" /></el-form-item>
      </template>
    </div>
    <el-form-item label="家庭住址" required><el-input v-model="f.address" maxlength="200" placeholder="街道、门牌号、楼栋房号" /></el-form-item>
    <el-form-item label="籍贯"><el-input v-model="f.nativePlace" maxlength="100" placeholder="例如：浙江省杭州市" /></el-form-item>
    <div class="row2">
      <el-form-item label="银行类别（可输入搜索，没有的可直接输入）" required>
        <el-select v-model="f.bankName" filterable allow-create default-first-option style="width: 100%" placeholder="选择或输入银行"><el-option v-for="b in BANKS" :key="b" :label="b" :value="b" /></el-select>
      </el-form-item>
      <el-form-item label="银行卡号" required><el-input v-model="f.bankCard" maxlength="40" placeholder="8～30 位数字" /></el-form-item>
    </div>
  </el-form>
</template>

<script setup>
import { computed } from 'vue'
import { countryList, countryName, CN_REGIONS, BANKS } from '../utils/geo'
import { locale } from '../utils/i18n'

const props = defineProps({ modelValue: { type: Object, required: true } })
const f = props.modelValue
const countries = computed(() => countryList(locale.value))
const isCN = computed(() => f.countryCode === 'CN')
const cities = computed(() => CN_REGIONS.find((p) => p.label === f.province)?.children || [])
const counties = computed(() => cities.value.find((c) => c.label === f.city)?.children || [])
function onCountry(c) {
  f.countryName = countryName(c, 'zh-CN')
  f.province = ''; f.city = ''; f.county = ''
}
</script>

<style scoped>
.row { display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; }
.row2 { display: grid; grid-template-columns: 1.2fr 1fr; gap: 12px; }
.pf :deep(.el-select) { width: 100%; }
@media (max-width: 640px) { .row, .row2 { grid-template-columns: 1fr; } }
</style>
