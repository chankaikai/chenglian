<script setup>
// 在线表格（Univer）：保留字体/颜色/边框/数字格式/合并单元格/冻结窗格，支持公式、筛选、排序、查找替换、数据验证、条件格式、超链接
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { createUniver, LocaleType, mergeLocales } from '@univerjs/presets'
import { UniverSheetsCorePreset } from '@univerjs/preset-sheets-core'
import coreZh from '@univerjs/preset-sheets-core/locales/zh-CN'
import { UniverSheetsFilterPreset } from '@univerjs/preset-sheets-filter'
import filterZh from '@univerjs/preset-sheets-filter/locales/zh-CN'
import { UniverSheetsSortPreset } from '@univerjs/preset-sheets-sort'
import sortZh from '@univerjs/preset-sheets-sort/locales/zh-CN'
import { UniverSheetsFindReplacePreset } from '@univerjs/preset-sheets-find-replace'
import findZh from '@univerjs/preset-sheets-find-replace/locales/zh-CN'
import { UniverSheetsDataValidationPreset } from '@univerjs/preset-sheets-data-validation'
import dvZh from '@univerjs/preset-sheets-data-validation/locales/zh-CN'
import { UniverSheetsConditionalFormattingPreset } from '@univerjs/preset-sheets-conditional-formatting'
import cfZh from '@univerjs/preset-sheets-conditional-formatting/locales/zh-CN'
import { UniverSheetsHyperLinkPreset } from '@univerjs/preset-sheets-hyper-link'
import linkZh from '@univerjs/preset-sheets-hyper-link/locales/zh-CN'
import '@univerjs/preset-sheets-core/lib/index.css'
import '@univerjs/preset-sheets-filter/lib/index.css'
import '@univerjs/preset-sheets-sort/lib/index.css'
import '@univerjs/preset-sheets-find-replace/lib/index.css'
import '@univerjs/preset-sheets-data-validation/lib/index.css'
import '@univerjs/preset-sheets-conditional-formatting/lib/index.css'
import '@univerjs/preset-sheets-hyper-link/lib/index.css'
import { xlsxToSnapshot, snapshotToXlsx, csvToSnapshot, legacyToSnapshot, cellText } from '../../utils/xlsxUniver'
import { download, printAsPdf } from '../../utils/nexus'

const props = defineProps({ blob: Blob, name: String, ext: String, initial: String, readonly: Boolean })
const emit = defineEmits(['save', 'dirty', 'patch'])
const host = ref(null)
let univer = null, api = null, ready = false

function dispose() { try { univer && univer.dispose() } catch { /* 忽略 */ } univer = null; api = null; ready = false; if (host.value) host.value.innerHTML = '' }

function mount(data) {
  dispose()
  const created = createUniver({
    locale: LocaleType.ZH_CN,
    locales: { [LocaleType.ZH_CN]: mergeLocales(coreZh, filterZh, sortZh, findZh, dvZh, cfZh, linkZh) },
    presets: [UniverSheetsCorePreset({ container: host.value }), UniverSheetsFilterPreset(), UniverSheetsSortPreset(), UniverSheetsFindReplacePreset(),
      UniverSheetsDataValidationPreset(), UniverSheetsConditionalFormattingPreset(), UniverSheetsHyperLinkPreset()]
  })
  univer = created.univer; api = created.univerAPI
  const wb = api.createWorkbook(data)
  if (props.readonly) { try { wb.setEditable(false) } catch { /* 旧版本没有该方法 */ } }
  // 有修改（任何写入类命令）就标记未保存；刚载入的 0.8 秒内不算
  try { api.addEvent(api.Event.CommandExecuted, (p) => { if (ready && String((p && p.id) || '').startsWith('sheet.mutation.')) emit('dirty') }) } catch { /* 忽略 */ }
  setTimeout(() => { ready = true }, 800)
}

function parseInitial(str) {
  const d = JSON.parse(str)
  return Array.isArray(d) ? legacyToSnapshot(d) : d   // 数组 = 旧版表格编辑器存的共享数据
}

onMounted(async () => {
  let data = { id: 'wb-' + Date.now(), name: '工作簿', appVersion: '1.0.0', locale: 'zhCN', styles: {}, sheetOrder: ['sheet-1'], sheets: { 'sheet-1': { id: 'sheet-1', name: 'Sheet1', rowCount: 100, columnCount: 26, cellData: {} } } }
  if (props.initial) {
    try { data = parseInitial(props.initial) } catch { ElMessage.error('共享表格数据无法解析') }
  } else if (props.blob && props.blob.size) {
    try {
      const buf = await props.blob.arrayBuffer()
      data = props.ext === 'csv' ? csvToSnapshot(new TextDecoder('utf-8').decode(buf).replace(/^﻿/, '')) : await xlsxToSnapshot(buf, props.name)
    } catch (e) { console.error(e); ElMessage.error('这个表格文件无法解析，可能已损坏') }
  }
  mount(data)
})
onBeforeUnmount(dispose)

const snapshot = () => { const wb = api && api.getActiveWorkbook(); if (!wb) throw new Error('表格还没有加载完'); return wb.save ? wb.save() : wb.getSnapshot() }
function getContent() { return JSON.stringify(snapshot()) }
function setContent(str) { mount(parseInitial(str)) }
function applyPatches() { /* 共享模式按整张表同步，不做单元格级补丁 */ }

function firstSheetRows() {
  const snap = snapshot(), sh = snap.sheets[snap.sheetOrder[0]]
  const rows = [], maxR = Math.max(-1, ...Object.keys(sh.cellData || {}).map(Number))
  for (let r = 0; r <= maxR; r++) { const row = [], cols = (sh.cellData || {})[r] || {}, maxC = Math.max(-1, ...Object.keys(cols).map(Number)); for (let c = 0; c <= maxC; c++) row.push(cellText(cols[c])); rows.push(row) }
  return rows
}
const csvOf = (rows) => rows.map((r) => r.map((v) => (/[",\n]/.test(v) ? '"' + v.replace(/"/g, '""') + '"' : v)).join(',')).join('\r\n')

async function toBlob() {
  if (props.ext === 'csv') return new Blob(['﻿' + csvOf(firstSheetRows())], { type: 'text/csv' })
  return new Blob([await snapshotToXlsx(snapshot())], { type: 'application/octet-stream' })
}
async function save() { const b = await toBlob(); emit('save', b); return b }
function exportCsv() { download(new Blob(['﻿' + csvOf(firstSheetRows())], { type: 'text/csv' }), (props.name || '表格').replace(/\.\w+$/, '') + '.csv') }
function pdf() {
  const snap = snapshot(), esc = (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;')
  const html = snap.sheetOrder.map((id) => {
    const sh = snap.sheets[id], cd = sh.cellData || {}, maxR = Math.max(-1, ...Object.keys(cd).map(Number))
    let body = ''
    for (let r = 0; r <= maxR; r++) {
      const cols = cd[r] || {}, maxC = Math.max(-1, ...Object.keys(cols).map(Number)); let tds = ''
      for (let c = 0; c <= maxC; c++) {
        const x = cols[c], st = x ? (typeof x.s === 'string' ? (snap.styles || {})[x.s] : x.s) || {} : {}
        const css = [st.bl ? 'font-weight:bold' : '', st.it ? 'font-style:italic' : '', st.cl ? `color:${st.cl.rgb}` : '', st.bg ? `background:${st.bg.rgb}` : '', st.ht ? `text-align:${{ 1: 'left', 2: 'center', 3: 'right' }[st.ht] || 'left'}` : ''].filter(Boolean).join(';')
        tds += `<td style="border:1px solid #999;padding:3px 6px;${css}">${esc(cellText(x))}</td>`
      }
      body += `<tr>${tds}</tr>`
    }
    return `<h3>${esc(sh.name)}</h3><table style="border-collapse:collapse;font-size:12px">${body}</table>`
  }).join('')
  printAsPdf(html, props.name)
}
defineExpose({ save, pdf, exportCsv, applyPatches, getContent, setContent })
</script>

<template><div ref="host" class="univer-host" /></template>

<style>
.univer-host { height: 100%; min-height: 520px; background: #fff; border-radius: 12px; overflow: hidden; position: relative; }
</style>
