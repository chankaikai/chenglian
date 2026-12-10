<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useEditor, EditorContent } from '@tiptap/vue-3'
import StarterKit from '@tiptap/starter-kit'
import Underline from '@tiptap/extension-underline'
import TextAlign from '@tiptap/extension-text-align'
import { Color } from '@tiptap/extension-color'
import TextStyle from '@tiptap/extension-text-style'
import Highlight from '@tiptap/extension-highlight'
import Table from '@tiptap/extension-table'
import TableRow from '@tiptap/extension-table-row'
import TableCell from '@tiptap/extension-table-cell'
import TableHeader from '@tiptap/extension-table-header'
import Image from '@tiptap/extension-image'
import Link from '@tiptap/extension-link'
import mammoth from 'mammoth/mammoth.browser.js'
import { asBlob } from 'html-docx-js-typescript'
import { docHtmlWrap, printAsPdf, download } from '../../utils/nexus'
import { FontStyle, BlockStyle, Subscript, Superscript, Search } from '../../utils/nexusExt'

const props = defineProps({ blob: Blob, name: String, initial: String, readonly: Boolean })
const emit = defineEmits(['save', 'dirty'])
const color = ref('#d93025')
const hl = ref('#fff3a3')

const FONTS = [['默认', ''], ['微软雅黑', 'Microsoft YaHei'], ['宋体', 'SimSun'], ['黑体', 'SimHei'], ['楷体', 'KaiTi'], ['仿宋', 'FangSong'], ['Arial', 'Arial'], ['Times New Roman', 'Times New Roman'], ['Georgia', 'Georgia'], ['Verdana', 'Verdana'], ['Courier New', 'Courier New'], ['Consolas', 'Consolas']]
const SIZES = [8, 9, 10, 10.5, 11, 12, 14, 16, 18, 20, 22, 24, 26, 28, 36, 48, 72]
const LINES = [1, 1.15, 1.5, 1.75, 2, 2.5, 3]
const MARGINS = { narrow: ['窄', 24, 720], normal: ['标准', 64, 1134], wide: ['宽', 96, 1701] }

const KEYS = [
  ['保存', 'Ctrl S'], ['撤销 / 重做', 'Ctrl Z / Ctrl Y'], ['加粗 / 斜体 / 下划线', 'Ctrl B / I / U'], ['删除线', 'Ctrl Shift S'], ['上标 / 下标', 'Ctrl . / Ctrl ,'],
  ['增大 / 减小字号', 'Ctrl Shift > / <'], ['左 / 中 / 右 / 两端对齐', 'Ctrl Shift L / E / R / J'], ['增加 / 减少缩进', 'Ctrl ] / ['], ['标题 1-3 / 正文', 'Ctrl Alt 1-3 / 0'],
  ['无序 / 有序列表', 'Ctrl Shift 8 / 7'], ['引用 / 代码块', 'Ctrl Shift B / Ctrl Alt C'], ['插入链接', 'Ctrl K'], ['查找 / 替换', 'Ctrl F / Ctrl H'],
  ['格式刷', 'Ctrl Shift C'], ['清除格式', 'Ctrl \\'], ['源码 / 可视化切换', 'Ctrl /'], ['换行（不分段）', 'Shift Enter']
]
const mode = ref('visual')            // visual 可视化 / source 源码（HTML）
const srcText = ref('')
const zoom = ref(100)
const margin = ref('normal')
const finder = reactive({ open: false, replace: false, q: '', r: '', cs: false, hit: 0, cur: 0 })
const painter = ref(null)             // 格式刷：记住的格式
const helpOpen = ref(false)
const stat = reactive({ words: 0, chars: 0, sel: 0 })

const editor = useEditor({
  extensions: [StarterKit, Underline, TextStyle, FontStyle, BlockStyle, Subscript, Superscript, Search, Color, Highlight.configure({ multicolor: true }),
    TextAlign.configure({ types: ['heading', 'paragraph'] }), Table.configure({ resizable: true }), TableRow, TableHeader, TableCell, Image, Link.configure({ openOnClick: false })],
  content: props.initial || '<p></p>',
  editable: !props.readonly,
  onUpdate: () => { emit('dirty'); count() },
  onSelectionUpdate: () => count(),
  onCreate: () => count()
})

function count() {
  const e = editor.value; if (!e) return
  const t = e.getText()
  const cjk = (t.match(/[一-鿿㐀-䶿]/g) || []).length
  const en = (t.replace(/[一-鿿㐀-䶿]/g, ' ').match(/[A-Za-z0-9_'-]+/g) || []).length
  stat.words = cjk + en; stat.chars = t.replace(/\s/g, '').length
  const { from, to } = e.state.selection
  stat.sel = from === to ? 0 : e.state.doc.textBetween(from, to, '\n').replace(/\s/g, '').length
}

onMounted(async () => {
  if (props.initial !== undefined || !props.blob || !props.blob.size) return
  try {
    const r = await mammoth.convertToHtml({ arrayBuffer: await props.blob.arrayBuffer() })
    editor.value?.commands.setContent(r.value || '<p></p>')
  } catch { ElMessage.error('这个 Word 文件无法解析，可能已损坏') }
})
onBeforeUnmount(() => editor.value?.destroy())

// ---------- 对外接口
async function save() {
  if (mode.value === 'source') applySource()
  const html = docHtmlWrap(editor.value.getHTML(), props.name)
  const m = MARGINS[margin.value][2]
  const out = await asBlob(html, { orientation: 'portrait', margins: { top: m, right: m, bottom: m, left: m } }, hfHtml(hdr.text, 'right'), hfHtml(ftr.text, 'center'))
  emit('save', out)
  return out
}
function getContent() { return editor.value.getHTML() }
function setContent(h) { editor.value.commands.setContent(h || '<p></p>', false) }
function pdf() { if (mode.value === 'source') applySource(); printAsPdf(withHF(editor.value.getHTML()), props.name) }
function html() { download(new Blob([docHtmlWrap(withHF(editor.value.getHTML()), props.name)], { type: 'text/html' }), (props.name || '文档').replace(/\.docx$/i, '') + '.html') }

// ---------- 页眉页脚（导出 docx / PDF / HTML 时生效；docx 页眉页脚在重新打开时无法读回，需要重新填写）
const hdr = reactive({ text: '' }), ftr = reactive({ text: '' }), hfOpen = ref(false)
const esc = (t) => String(t || '').replace(/[&<>]/g, ch => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' }[ch]))
const hfHtml = (t, al) => (t ? `<p style="text-align:${al};color:#666;font-size:9pt">${esc(t)}</p>` : '')
const withHF = (h) => (hdr.text ? `<p style="text-align:right;color:#666;font-size:9pt;border-bottom:1px solid #ccc">${esc(hdr.text)}</p>` : '') + h + (ftr.text ? `<p style="text-align:center;color:#666;font-size:9pt;border-top:1px solid #ccc">${esc(ftr.text)}</p>` : '')

// ---------- 目录：按标题 1-4 生成静态目录，修改标题后点「更新目录」再生成
const TOC_TAG = '目录'
function buildToc() {
  const items = []
  editor.value.state.doc.descendants((n) => {
    if (n.type.name === 'heading' && n.textContent.trim() && n.textContent.trim() !== TOC_TAG) items.push({ lv: n.attrs.level, t: n.textContent.trim() })
  })
  if (!items.length) { ElMessage.warning('文档里还没有标题，先用「段落样式」把章节设为标题 1~4'); return null }
  const pad = (lv) => '\u00a0\u00a0\u00a0\u00a0'.repeat(Math.max(0, lv - 1))
  const counters = [0, 0, 0, 0]
  const lines = items.map(({ lv, t }) => {
    counters[lv - 1]++; for (let i = lv; i < 4; i++) counters[i] = 0
    return `<p>${pad(lv)}${counters.slice(0, lv).join('.')}\u00a0\u00a0${esc(t)}</p>`
  })
  return `<h2>${TOC_TAG}</h2>${lines.join('')}`
}
function insertToc() {
  const h = buildToc(); if (!h) return
  c().insertContent(h).run(); emit('dirty')
}
function updateToc() {
  const h = buildToc(); if (!h) return
  // 找到「目录」标题到下一个标题之间的内容并替换
  const doc = editor.value.state.doc; let from = -1, to = -1, stop = false
  doc.forEach((n, off) => {
    if (stop) return
    if (from < 0 && n.type.name === 'heading' && n.textContent.trim() === TOC_TAG) { from = off; to = off + n.nodeSize; return }
    if (from >= 0) { if (n.type.name === 'heading') { stop = true; return } to = off + n.nodeSize }
  })
  if (from < 0) { insertToc(); return }
  editor.value.chain().focus().deleteRange({ from, to }).insertContentAt(from, h).run(); emit('dirty')
}

// ---------- 源码 / 可视化切换
const pretty = (h) => h.replace(/<\/(p|h[1-6]|li|ul|ol|blockquote|tr|table|pre)>/g, '</$1>\n').replace(/<(ul|ol|table|tbody|tr)([ >])/g, '\n<$1$2').replace(/\n{2,}/g, '\n').trim()
function toggleMode() {
  if (props.readonly) return
  if (mode.value === 'visual') { srcText.value = pretty(editor.value.getHTML()); mode.value = 'source' }
  else { applySource(); mode.value = 'visual' }
}
function applySource() { editor.value.commands.setContent(srcText.value || '<p></p>', false); emit('dirty'); count() }

// ---------- 工具栏动作
const c = () => editor.value.chain().focus()
const A = (n, a) => editor.value.isActive(n, a)
const curSize = computed(() => editor.value?.getAttributes('textStyle').fontSize || '')
const curFont = computed(() => editor.value?.getAttributes('textStyle').fontFamily || '')
function setSize(v) { v ? c().setFontSize(v + 'pt').run() : c().unsetFontSize().run() }
function stepSize(d) {
  const cur = parseFloat(curSize.value) || 11
  const i = SIZES.findIndex((s) => s >= cur)
  const next = d > 0 ? SIZES[Math.min(SIZES.length - 1, (SIZES[i] === cur ? i : i - 1) + 1)] : SIZES[Math.max(0, (i < 0 ? SIZES.length : i) - 1)]
  setSize(next)
}
function setFont(v) { v ? c().setFontFamily(v).run() : c().unsetFontFamily().run() }
function heading(v) { v === 'p' ? c().setParagraph().run() : c().toggleHeading({ level: +v }).run() }
const curStyle = computed(() => { for (const l of [1, 2, 3, 4]) if (A('heading', { level: l })) return String(l); return 'p' })
function clearFormat() { c().unsetAllMarks().clearNodes().run() }
function pickImage() {
  const i = document.createElement('input'); i.type = 'file'; i.accept = 'image/*'
  i.onchange = () => { const f = i.files[0]; if (!f) return; if (f.size > 5 * 1048576) return ElMessage.warning('文档内图片请控制在 5MB 以内')
    const r = new FileReader(); r.onload = () => c().setImage({ src: r.result }).run(); r.readAsDataURL(f) }
  i.click()
}
function link() {
  const u = window.prompt('链接地址（留空取消链接）', editor.value.getAttributes('link').href || 'https://')
  if (u === null) return
  if (!u) c().unsetLink().run(); else c().setLink({ href: u }).run()
}
function insTable() {
  const v = window.prompt('表格大小（行x列）', '3x4'); if (!v) return
  const m = v.toLowerCase().match(/^(\d{1,2})\s*[x*×,，]\s*(\d{1,2})$/)
  if (!m) return ElMessage.warning('格式如 3x4')
  c().insertTable({ rows: +m[1], cols: +m[2], withHeaderRow: true }).run()
}
function insDate() { c().insertContent(new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric' })).run() }
// 格式刷：先选中一段有格式的文字点一下，再选另一段文字，就把格式套上去
function startPainter() {
  const e = editor.value
  painter.value = { ts: e.getAttributes('textStyle'), marks: ['bold', 'italic', 'underline', 'strike', 'subscript', 'superscript'].filter((m) => e.isActive(m)), hl: e.getAttributes('highlight').color || null }
  ElMessage.info('已复制格式，请选择要套用的文字')
}
function applyPainter() {
  const p = painter.value, e = editor.value
  if (!p || e.state.selection.empty) return
  let ch = e.chain().focus().unsetAllMarks()
  const ts = {}; for (const k of ['color', 'fontSize', 'fontFamily']) if (p.ts[k]) ts[k] = p.ts[k]
  if (Object.keys(ts).length) ch = ch.setMark('textStyle', ts)
  for (const m of p.marks) ch = ch.setMark(m)
  if (p.hl) ch = ch.setHighlight({ color: p.hl })
  ch.run(); painter.value = null
}

// ---------- 查找替换
function openFind(rep = false) {
  finder.open = true; finder.replace = rep || finder.replace
  const s = editor.value.state.selection
  if (!s.empty) finder.q = editor.value.state.doc.textBetween(s.from, s.to, ' ').slice(0, 60)
  setTimeout(() => document.querySelector('.wd-find input')?.focus(), 30)
  runFind()
}
function runFind() {
  const e = editor.value; e.commands.find(finder.q, finder.cs)
  const s = e.storage.search; finder.hit = s.matches.length; finder.cur = s.cur + 1
}
function stepFind(d) { editor.value.commands.findStep(d); finder.cur = editor.value.storage.search.cur + 1 }
function doReplace() { const e = editor.value; e.commands.replaceCurrent(finder.r); runFind(); if (finder.hit) stepFind(0) }
function doReplaceAll() { const n = finder.hit; editor.value.commands.replaceAll(finder.r); finder.hit = 0; finder.cur = 0; ElMessage.success(`已替换 ${n} 处`) }
function closeFind() { finder.open = false; editor.value.commands.clearFind() }
watch(() => [finder.q, finder.cs], () => finder.open && runFind())

// ---------- 快捷键（编辑区内）
function onKey(e) {
  if (props.readonly || !editor.value) return
  const mod = e.ctrlKey || e.metaKey, k = e.key
  const hit = (fn) => { e.preventDefault(); e.stopPropagation(); fn() }
  if (mod && !e.shiftKey && k.toLowerCase() === 'f') return hit(() => openFind(false))
  if (mod && !e.shiftKey && k.toLowerCase() === 'h') return hit(() => openFind(true))
  if (mod && !e.shiftKey && k.toLowerCase() === 'k') return hit(link)
  if (mod && k === '/') return hit(toggleMode)
  if (mod && e.shiftKey && (k === '>' || k === '.')) return hit(() => stepSize(1))
  if (mod && e.shiftKey && (k === '<' || k === ',')) return hit(() => stepSize(-1))
  if (mod && k === ']') return hit(() => c().changeIndent(1).run())
  if (mod && k === '[') return hit(() => c().changeIndent(-1).run())
  if (mod && k === '\\') return hit(clearFormat)
  if (mod && e.shiftKey && k.toLowerCase() === 'c') return hit(startPainter)
  if (k === 'Escape' && finder.open) return hit(closeFind)
  if (k === 'Enter' && finder.open && e.target.closest?.('.wd-find')) return hit(() => stepFind(e.shiftKey ? -1 : 1))
}
function onUp() { if (painter.value) applyPainter() }

const pageStyle = computed(() => ({ zoom: zoom.value / 100, '--wd-px': MARGINS[margin.value][1] + 'px' }))
defineExpose({ save, pdf, html, getContent, setContent, toggleMode, openFind, showHelp: () => (helpOpen.value = true) })
</script>

<template>
  <div v-if="editor" class="wd" @keydown.capture="onKey">
    <div v-if="!readonly" class="wd-bar">
      <button title="撤销 Ctrl+Z" @click="c().undo().run()">↶</button><button title="重做 Ctrl+Y" @click="c().redo().run()">↷</button>
      <button :class="{ on: !!painter }" title="格式刷 Ctrl+Shift+C" @click="startPainter">🖌</button><button title="清除格式 Ctrl+\" @click="clearFormat">清除</button><i />
      <select :value="curStyle" title="段落样式" @change="e => heading(e.target.value)"><option value="p">正文</option><option v-for="n in 4" :key="n" :value="String(n)">标题 {{ n }}</option></select>
      <select :value="curFont" title="字体" @change="e => setFont(e.target.value)"><option v-for="f in FONTS" :key="f[0]" :value="f[1]">{{ f[0] }}</option></select>
      <button title="减小字号 Ctrl+Shift+<" @click="stepSize(-1)">A−</button>
      <select :value="parseFloat(curSize) || ''" title="字号（磅）" @change="e => setSize(e.target.value)"><option value="">字号</option><option v-for="s in SIZES" :key="s" :value="s">{{ s }}</option></select>
      <button title="增大字号 Ctrl+Shift+>" @click="stepSize(1)">A+</button><i />
      <button :class="{ on: A('bold') }" title="加粗 Ctrl+B" @click="c().toggleBold().run()"><b>B</b></button>
      <button :class="{ on: A('italic') }" title="斜体 Ctrl+I" @click="c().toggleItalic().run()"><em>I</em></button>
      <button :class="{ on: A('underline') }" title="下划线 Ctrl+U" @click="c().toggleUnderline().run()"><u>U</u></button>
      <button :class="{ on: A('strike') }" title="删除线 Ctrl+Shift+S" @click="c().toggleStrike().run()"><s>S</s></button>
      <button :class="{ on: A('subscript') }" title="下标 Ctrl+," @click="c().toggleSubscript().run()">X₂</button>
      <button :class="{ on: A('superscript') }" title="上标 Ctrl+." @click="c().toggleSuperscript().run()">X²</button>
      <button :class="{ on: A('code') }" title="行内代码 Ctrl+E" @click="c().toggleCode().run()">&lt;/&gt;</button><i />
      <label title="文字颜色">A<input v-model="color" type="color" @input="c().setColor(color).run()" /></label>
      <label title="高亮">▇<input v-model="hl" type="color" @input="c().toggleHighlight({ color: hl }).run()" /></label><i />
      <button :class="{ on: A({ textAlign: 'left' }) }" title="左对齐 Ctrl+Shift+L" @click="c().setTextAlign('left').run()">左</button>
      <button :class="{ on: A({ textAlign: 'center' }) }" title="居中 Ctrl+Shift+E" @click="c().setTextAlign('center').run()">中</button>
      <button :class="{ on: A({ textAlign: 'right' }) }" title="右对齐 Ctrl+Shift+R" @click="c().setTextAlign('right').run()">右</button>
      <button :class="{ on: A({ textAlign: 'justify' }) }" title="两端对齐 Ctrl+Shift+J" @click="c().setTextAlign('justify').run()">齐</button><i />
      <select title="行距" @change="e => { c().setLineHeight(e.target.value || null).run(); e.target.value = '' }"><option value="">行距</option><option v-for="l in LINES" :key="l" :value="l">{{ l }}</option></select>
      <button title="减少缩进 Ctrl+[" @click="c().changeIndent(-1).run()">⇤</button><button title="增加缩进 Ctrl+]" @click="c().changeIndent(1).run()">⇥</button>
      <button title="首行缩进两字" @click="c().toggleFirstLine().run()">首行</button><i />
      <button :class="{ on: A('bulletList') }" title="无序列表 Ctrl+Shift+8" @click="c().toggleBulletList().run()">• 列表</button>
      <button :class="{ on: A('orderedList') }" title="有序列表 Ctrl+Shift+7" @click="c().toggleOrderedList().run()">1. 列表</button>
      <button :class="{ on: A('blockquote') }" title="引用 Ctrl+Shift+B" @click="c().toggleBlockquote().run()">引用</button>
      <button :class="{ on: A('codeBlock') }" title="代码块 Ctrl+Alt+C" @click="c().toggleCodeBlock().run()">代码块</button><i />
      <button @click="insTable">表格</button>
      <template v-if="A('table')">
        <button @click="c().addRowBefore().run()">上插行</button><button @click="c().addRowAfter().run()">下插行</button><button @click="c().addColumnBefore().run()">左插列</button><button @click="c().addColumnAfter().run()">右插列</button>
        <button @click="c().deleteRow().run()">删行</button><button @click="c().deleteColumn().run()">删列</button><button @click="c().mergeCells().run()">合并</button><button @click="c().splitCell().run()">拆分</button>
        <button @click="c().toggleHeaderRow().run()">表头行</button><button @click="c().deleteTable().run()">删表</button>
      </template><i />
      <button @click="pickImage">图片</button><button title="链接 Ctrl+K" @click="link">链接</button><button @click="c().setHorizontalRule().run()">分隔线</button><button @click="insDate">日期</button>
      <button title="按标题 1~4 在光标处生成目录" @click="insertToc">目录</button><button title="重新生成已有的目录" @click="updateToc">更新目录</button>
      <button title="页眉页脚（导出时生效）" @click="hfOpen = true">页眉页脚</button><i />
      <button title="查找 Ctrl+F" @click="openFind(false)">🔍 查找</button><button title="替换 Ctrl+H" @click="openFind(true)">替换</button>
      <select v-model="margin" title="页边距"><option v-for="(m, k) in MARGINS" :key="k" :value="k">页边距·{{ m[0] }}</option></select>
      <select v-model.number="zoom" title="缩放"><option v-for="z in [50, 75, 90, 100, 125, 150, 200]" :key="z" :value="z">{{ z }}%</option></select><i />
      <button :class="{ on: mode === 'source' }" title="源码 / 可视化 Ctrl+/" @click="toggleMode">{{ mode === 'source' ? '切回可视化' : '</> 源码' }}</button>
      <button title="快捷键一览" @click="helpOpen = true">⌨</button>
    </div>

    <div v-if="finder.open" class="wd-find">
      <input v-model="finder.q" placeholder="查找内容" /><span class="cnt">{{ finder.hit ? `${finder.cur}/${finder.hit}` : '无结果' }}</span>
      <button @click="stepFind(-1)">↑</button><button @click="stepFind(1)">↓</button>
      <label><input v-model="finder.cs" type="checkbox" />区分大小写</label>
      <template v-if="finder.replace"><input v-model="finder.r" placeholder="替换为" /><button @click="doReplace">替换</button><button @click="doReplaceAll">全部替换</button></template>
      <button v-else @click="finder.replace = true">替换…</button>
      <button class="x" @click="closeFind">✕</button>
    </div>

    <div v-show="mode === 'visual'" class="wd-page" @mouseup="onUp"><div class="wd-zoom"><editor-content :editor="editor" class="wd-content" :style="pageStyle" /></div></div>
    <textarea v-if="mode === 'source'" v-model="srcText" class="wd-src" spellcheck="false" @input="emit('dirty')" />
    <div class="wd-stat"><span>字数 {{ stat.words }}</span><span>字符 {{ stat.chars }}</span><span v-if="stat.sel">已选 {{ stat.sel }}</span><span class="r">{{ mode === 'source' ? 'HTML 源码模式' : '可视化编辑' }}</span></div>

    <el-dialog :close-on-click-modal="false" v-model="hfOpen" title="页眉页脚" width="460px" append-to-body>
      <el-form label-width="60px"><el-form-item label="页眉"><el-input v-model="hdr.text" placeholder="例如：澄链供应链 · 内部资料" /></el-form-item><el-form-item label="页脚"><el-input v-model="ftr.text" placeholder="例如：公司名称 / 文件编号" /></el-form-item></el-form>
      <p class="form-tip">导出 Word、PDF、HTML 时会带上；暂不支持页码字段，也无法从已有 docx 读回页眉页脚。</p>
      <template #footer><el-button type="primary" @click="hfOpen = false; emit('dirty')">确定</el-button></template>
    </el-dialog>
    <el-dialog :close-on-click-modal="false" v-model="helpOpen" title="Word 快捷键" width="560px" append-to-body>
      <table class="wd-keys">
        <tr v-for="k in KEYS" :key="k[0]"><td>{{ k[0] }}</td><td><kbd v-for="x in k[1].split(' ')" :key="x">{{ x }}</kbd></td></tr>
      </table>
      <p class="form-tip">Mac 上 Ctrl 对应 ⌘ Command</p>
    </el-dialog>
  </div>
</template>

<style>
.wd { display: flex; flex-direction: column; height: 100%; min-height: 0; position: relative; }
.wd-bar { display: flex; flex-wrap: wrap; gap: 4px; align-items: center; padding: 8px; border-radius: 12px; background: rgba(255,255,255,.7); margin-bottom: 10px; }
.wd-bar button, .wd-bar select, .wd-bar label { border: 1px solid rgba(120,140,200,.3); background: #fff; border-radius: 8px; padding: 3px 9px; cursor: pointer; font-size: 13px; color: #1f2c54; }
.wd-bar button:hover { border-color: #6c7bff; }
.wd-bar button.on { background: #e3e9ff; border-color: #6c7bff; } .wd-bar i { width: 1px; height: 18px; background: rgba(120,140,200,.3); margin: 0 4px; }
.wd-bar label { display: inline-flex; align-items: center; gap: 4px; } .wd-bar input[type=color] { width: 22px; height: 18px; border: 0; padding: 0; background: none; }
.wd-find { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; padding: 6px 10px; margin-bottom: 8px; border-radius: 10px; background: #fffbe6; border: 1px solid #f1d98a; font-size: 13px; color: #333; }
.wd-find input[type=text], .wd-find input:not([type]) { border: 1px solid #d9c36e; border-radius: 6px; padding: 3px 8px; width: 150px; outline: none; }
.wd-find button { border: 1px solid #d9c36e; background: #fff; border-radius: 6px; padding: 2px 9px; cursor: pointer; } .wd-find .cnt { min-width: 50px; color: #8a6d00; } .wd-find .x { margin-left: auto; }
.wd-page { flex: 1; overflow: auto; background: rgba(120,140,200,.12); border-radius: 12px; padding: 18px; }
.wd-zoom { display: flex; justify-content: center; }
.wd-content { width: 100%; max-width: 820px; }
.wd-content .ProseMirror { background: #fff; min-height: 1000px; margin: 0 auto; box-shadow: 0 6px 24px rgba(40,60,140,.12); outline: none; line-height: 1.75; color: #222; font-size: 11pt; }
.wd-content .ProseMirror { padding: 56px var(--wd-px, 64px); }
.wd-content .ProseMirror table { border-collapse: collapse; width: 100%; } .wd-content .ProseMirror td, .wd-content .ProseMirror th { border: 1px solid #999; padding: 6px 8px; min-width: 40px; }
.wd-content .ProseMirror th { background: #f2f4f8; } .wd-content .ProseMirror img { max-width: 100%; } .wd-content .ProseMirror blockquote { border-left: 4px solid #ccd; margin: 8px 0; padding: 2px 12px; color: #555; }
.wd-content .ProseMirror pre { background: #f4f5f7; padding: 10px; border-radius: 8px; } .wd-content .ProseMirror .selectedCell { background: #dbe4ff; }
.wd-content .ProseMirror .srch { background: #ffe58a; border-radius: 2px; } .wd-content .ProseMirror .srch-cur { background: #ff9d2e; color: #fff; }
.wd-src { flex: 1; resize: none; border: 1px solid rgba(120,140,200,.3); border-radius: 12px; padding: 14px; font: 13px/1.6 'JetBrains Mono', Consolas, monospace; background: #0f172a; color: #d6e2ff; outline: none; min-height: 0; }
.wd-stat { display: flex; gap: 16px; padding: 4px 10px; font-size: 12px; color: #667; } .wd-stat .r { margin-left: auto; }
.wd-keys { width: 100%; border-collapse: collapse; } .wd-keys td { padding: 5px 6px; border-bottom: 1px solid rgba(120,140,200,.2); }
.wd-keys kbd { display: inline-block; margin-right: 3px; padding: 1px 7px; border: 1px solid #aab; border-bottom-width: 2px; border-radius: 5px; background: #f6f7fb; font: 12px Consolas, monospace; }
</style>
