<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import { useEditor, EditorContent } from '@tiptap/vue-3'
import StarterKit from '@tiptap/starter-kit'
import Link from '@tiptap/extension-link'
import Image from '@tiptap/extension-image'
import Table from '@tiptap/extension-table'
import TableRow from '@tiptap/extension-table-row'
import TableCell from '@tiptap/extension-table-cell'
import TableHeader from '@tiptap/extension-table-header'
import { printAsPdf } from '../../utils/nexus'
import { htmlToMd } from '../../utils/mdConv'

const props = defineProps({ blob: Blob, name: String, initial: String, readonly: Boolean })
const emit = defineEmits(['save', 'dirty'])
const text = ref('')
const mode = ref('split')           // source 源码 / split 分栏 / visual 可视化
const ta = ref(null), prev = ref(null)
const helpOpen = ref(false)
let vDirty = false

const toHtml = (md) => DOMPurify.sanitize(marked.parse(md || '', { breaks: true }))
const html = computed(() => toHtml(text.value))

const editor = useEditor({
  extensions: [StarterKit, Link.configure({ openOnClick: false }), Image, Table.configure({ resizable: true }), TableRow, TableHeader, TableCell],
  content: '<p></p>', editable: !props.readonly,
  onUpdate: () => { vDirty = true; emit('dirty') }
})

onMounted(async () => {
  if (props.initial !== undefined) { text.value = props.initial; return }
  if (props.blob && props.blob.size) text.value = await props.blob.text()
})
onBeforeUnmount(() => editor.value?.destroy())

// ---------- 模式切换：可视化里改过才把 HTML 转回 Markdown，没改就不动你的原文
function setMode(m) {
  if (m === mode.value) return
  if (mode.value === 'visual' && vDirty) { text.value = htmlToMd(editor.value.getHTML()); vDirty = false }
  if (m === 'visual') { editor.value.commands.setContent(html.value || '<p></p>', false); vDirty = false }
  mode.value = m
}
const cycle = () => setMode(mode.value === 'source' ? 'split' : mode.value === 'split' ? 'visual' : 'source')
const md = () => { if (mode.value === 'visual' && vDirty) { text.value = htmlToMd(editor.value.getHTML()); vDirty = false } return text.value }

// ---------- 源码编辑动作（作用在 textarea 的选区上）
function edit(fn) {
  const el = ta.value; if (!el || props.readonly) return
  const s = el.selectionStart, e = el.selectionEnd, r = fn(text.value, s, e)
  text.value = r.text; emit('dirty')
  nextTick(() => { el.focus(); el.setSelectionRange(r.s, r.e ?? r.s) })
}
const wrap = (a, b = a, ph = '文字') => edit((t, s, e) => {
  const sel = t.slice(s, e) || ph
  if (t.slice(s - a.length, s) === a && t.slice(e, e + b.length) === b) return { text: t.slice(0, s - a.length) + sel + t.slice(e + b.length), s: s - a.length, e: s - a.length + sel.length } // 再按一次取消
  return { text: t.slice(0, s) + a + sel + b + t.slice(e), s: s + a.length, e: s + a.length + sel.length }
})
const lineRange = (t, s, e) => ({ a: t.lastIndexOf('\n', s - 1) + 1, b: (t.indexOf('\n', e) + 1 || t.length + 1) - 1 })
const lines = (fn) => edit((t, s, e) => {
  const { a, b } = lineRange(t, s, e), out = t.slice(a, b).split('\n').map(fn).join('\n')
  return { text: t.slice(0, a) + out + t.slice(b), s: a, e: a + out.length }
})
const head = (n) => lines((l) => '#'.repeat(n) + ' ' + l.replace(/^#{1,6}\s+/, ''))
const prefixToggle = (p, re) => lines((l) => (re.test(l) ? l.replace(re, '') : p + l))
const bullet = () => prefixToggle('- ', /^[-*+]\s(?!\[)/)
const ordered = () => { let i = 0; lines((l) => (/^\d+\.\s/.test(l) ? l.replace(/^\d+\.\s/, '') : `${++i}. ${l}`)) }
const task = () => prefixToggle('- [ ] ', /^[-*+]\s\[[ xX]\]\s/)
const quote = () => prefixToggle('> ', /^>\s?/)
const indent = (d) => lines((l) => (d > 0 ? '  ' + l : l.replace(/^( {1,2}|\t)/, '')))
const codeBlock = () => edit((t, s, e) => { const sel = t.slice(s, e) || '代码'; const ins = '\n```\n' + sel + '\n```\n'; return { text: t.slice(0, s) + ins + t.slice(e), s: s + 5, e: s + 5 + sel.length } })
const hr = () => edit((t, s, e) => ({ text: t.slice(0, s) + '\n\n---\n\n' + t.slice(e), s: s + 7 }))
const link = () => edit((t, s, e) => { const sel = t.slice(s, e) || '链接文字'; const ins = `[${sel}](https://)`; return { text: t.slice(0, s) + ins + t.slice(e), s: s + sel.length + 3, e: s + sel.length + 11 } })
function table() {
  const v = window.prompt('表格大小（行x列，含表头）', '3x3'); if (!v) return
  const m = v.toLowerCase().match(/^(\d{1,2})\s*[x*×,，]\s*(\d{1,2})$/); if (!m) return ElMessage.warning('格式如 3x3')
  const r = +m[1], c = +m[2], row = (x) => '| ' + Array.from({ length: c }, (_, i) => x(i)).join(' | ') + ' |'
  const t = [row((i) => `列${i + 1}`), row(() => '---'), ...Array.from({ length: Math.max(0, r - 1) }, () => row(() => '  '))].join('\n')
  edit((s0, s, e) => ({ text: s0.slice(0, s) + '\n' + t + '\n' + s0.slice(e), s: s + 3 }))
}
function pickImage() {
  const i = document.createElement('input'); i.type = 'file'; i.accept = 'image/*'
  i.onchange = () => { const f = i.files[0]; if (!f) return; if (f.size > 3 * 1048576) return ElMessage.warning('内嵌图片请控制在 3MB 以内（会以 base64 写进文档）')
    const r = new FileReader(); r.onload = () => { if (mode.value === 'visual') editor.value.chain().focus().setImage({ src: r.result }).run(); else edit((t, s, e) => { const ins = `![${f.name}](${r.result})`; return { text: t.slice(0, s) + ins + t.slice(e), s: s + ins.length } }) }; r.readAsDataURL(f) }
  i.click()
}

// 源码区按键：快捷键、Tab 缩进、回车延续列表
function onSrcKey(e) {
  const mod = e.ctrlKey || e.metaKey, k = e.key, K = k.toLowerCase()
  const hit = (fn) => { e.preventDefault(); fn() }
  if (mod && !e.shiftKey && !e.altKey) {
    if (K === 'b') return hit(() => wrap('**'))
    if (K === 'i') return hit(() => wrap('*'))
    if (K === 'e') return hit(() => wrap('`'))
    if (K === 'k') return hit(link)
    if (K === '/') return hit(cycle)
  }
  if (mod && e.shiftKey && !e.altKey) {
    if (K === 's') return hit(() => wrap('~~'))
    if (k === '8' || k === '*') return hit(bullet)
    if (k === '7' || k === '&') return hit(ordered)
    if (k === '9' || k === '(') return hit(task)
    if (K === 'k') return hit(codeBlock)
    if (k === '>' || k === '.') return hit(quote)
  }
  if (mod && e.altKey && /^[1-6]$/.test(k)) return hit(() => head(+k))
  if (mod && e.altKey && k === '0') return hit(() => lines((l) => l.replace(/^#{1,6}\s+/, '')))
  if (k === 'Tab') return hit(() => indent(e.shiftKey ? -1 : 1))
  if (k === 'Enter' && !mod && !e.shiftKey) {
    const el = ta.value, t = text.value, s = el.selectionStart
    const ls = t.lastIndexOf('\n', s - 1) + 1, line = t.slice(ls, s)
    const m = line.match(/^(\s*)([-*+]|\d+\.)\s(\[[ xX]\]\s)?(.*)$/)
    if (m && s === el.selectionEnd) {
      e.preventDefault()
      if (!m[4]) { text.value = t.slice(0, ls) + t.slice(s); nextTick(() => el.setSelectionRange(ls, ls)); emit('dirty'); return }   // 空列表项再回车 = 结束列表
      const next = /\d/.test(m[2]) ? `${parseInt(m[2]) + 1}.` : m[2]
      const ins = '\n' + m[1] + next + ' ' + (m[3] ? '[ ] ' : '')
      text.value = t.slice(0, s) + ins + t.slice(s); emit('dirty'); nextTick(() => el.setSelectionRange(s + ins.length, s + ins.length))
    }
  }
}
// 可视化区：Ctrl+/ 切换；其余快捷键由 tiptap 自带（Ctrl+B/I、Ctrl+Shift+7/8、Ctrl+Alt+1-3 等）
function onVisKey(e) { if ((e.ctrlKey || e.metaKey) && e.key === '/') { e.preventDefault(); cycle() } }
function syncScroll() { const a = ta.value, b = prev.value; if (!a || !b || mode.value !== 'split') return; b.scrollTop = (a.scrollTop / Math.max(1, a.scrollHeight - a.clientHeight)) * (b.scrollHeight - b.clientHeight) }

const vc = () => editor.value.chain().focus()
const stat = computed(() => { const t = text.value; return `${(t.match(/[一-鿿]/g) || []).length + (t.replace(/[一-鿿]/g, ' ').match(/[A-Za-z0-9_'-]+/g) || []).length} 字 · ${t.split('\n').length} 行` })

function save() { const b = new Blob([md()], { type: 'text/markdown' }); emit('save', b); return b }
function getContent() { return md() }
function setContent(t) { text.value = t || ''; if (mode.value === 'visual') editor.value.commands.setContent(html.value || '<p></p>', false) }
function pdf() { md(); printAsPdf(toHtml(text.value), props.name) }
const KEYS = [['加粗 / 斜体', 'Ctrl B / I'], ['删除线', 'Ctrl Shift S'], ['行内代码 / 代码块', 'Ctrl E / Ctrl Shift K'], ['插入链接', 'Ctrl K'], ['标题 1-6 / 正文', 'Ctrl Alt 1-6 / 0'],
  ['无序 / 有序 / 任务列表', 'Ctrl Shift 8 / 7 / 9'], ['引用', 'Ctrl Shift >'], ['增加 / 减少缩进', 'Tab / Shift Tab'], ['列表自动续行', 'Enter（空项再按一次结束）'], ['切换 源码→分栏→可视化', 'Ctrl /'], ['保存', 'Ctrl S']]
defineExpose({ save, pdf, getContent, setContent, toggleMode: cycle, showHelp: () => (helpOpen.value = true) })
</script>

<template>
  <div class="md">
    <div v-if="!readonly" class="wd-bar">
      <span class="md-seg">
        <button :class="{ on: mode === 'source' }" @click="setMode('source')">源码</button><button :class="{ on: mode === 'split' }" @click="setMode('split')">分栏</button><button :class="{ on: mode === 'visual' }" @click="setMode('visual')">可视化</button>
      </span><i />
      <template v-if="mode !== 'visual'">
        <button @click="head(1)">H1</button><button @click="head(2)">H2</button><button @click="head(3)">H3</button><button @click="head(4)">H4</button><i />
        <button title="Ctrl+B" @click="wrap('**')"><b>B</b></button><button title="Ctrl+I" @click="wrap('*')"><em>I</em></button><button title="Ctrl+Shift+S" @click="wrap('~~')"><s>S</s></button><button title="Ctrl+E" @click="wrap('`')">code</button><i />
        <button title="Ctrl+Shift+8" @click="bullet">列表</button><button title="Ctrl+Shift+7" @click="ordered">编号</button><button title="Ctrl+Shift+9" @click="task">任务</button><button title="Ctrl+Shift+>" @click="quote">引用</button><i />
        <button title="Ctrl+K" @click="link">链接</button><button @click="pickImage">图片</button><button title="Ctrl+Shift+K" @click="codeBlock">代码块</button><button @click="table">表格</button><button @click="hr">分隔线</button>
      </template>
      <template v-else>
        <button @click="vc().undo().run()">↶</button><button @click="vc().redo().run()">↷</button><i />
        <button v-for="n in 3" :key="n" :class="{ on: editor.isActive('heading', { level: n }) }" @click="vc().toggleHeading({ level: n }).run()">H{{ n }}</button><i />
        <button :class="{ on: editor.isActive('bold') }" @click="vc().toggleBold().run()"><b>B</b></button><button :class="{ on: editor.isActive('italic') }" @click="vc().toggleItalic().run()"><em>I</em></button>
        <button :class="{ on: editor.isActive('strike') }" @click="vc().toggleStrike().run()"><s>S</s></button><button :class="{ on: editor.isActive('code') }" @click="vc().toggleCode().run()">code</button><i />
        <button @click="vc().toggleBulletList().run()">列表</button><button @click="vc().toggleOrderedList().run()">编号</button><button @click="vc().toggleBlockquote().run()">引用</button><button @click="vc().toggleCodeBlock().run()">代码块</button><i />
        <button @click="vc().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run()">表格</button><button @click="pickImage">图片</button><button @click="vc().setHorizontalRule().run()">分隔线</button>
      </template>
      <i /><button title="快捷键一览" @click="helpOpen = true">⌨</button>
    </div>

    <div class="md-body" :class="mode">
      <textarea v-show="mode !== 'visual'" ref="ta" v-model="text" :readonly="readonly" spellcheck="false" placeholder="用 Markdown 写点什么…" @input="emit('dirty')" @keydown="onSrcKey" @scroll="syncScroll" />
      <div v-show="mode === 'split'" ref="prev" class="md-prev" v-html="html" />
      <div v-show="mode === 'visual'" class="md-vis" @keydown.capture="onVisKey"><editor-content :editor="editor" /></div>
    </div>
    <div class="wd-stat"><span>{{ stat }}</span><span class="r">{{ { source: '源码模式', split: '分栏预览', visual: '可视化编辑' }[mode] }}</span></div>

    <el-dialog :close-on-click-modal="false" v-model="helpOpen" title="Markdown 快捷键" width="560px" append-to-body>
      <table class="wd-keys"><tr v-for="k in KEYS" :key="k[0]"><td>{{ k[0] }}</td><td><kbd v-for="x in k[1].split(' ')" :key="x">{{ x }}</kbd></td></tr></table>
      <p class="form-tip">Mac 上 Ctrl 对应 ⌘ Command。可视化模式下改动后切回源码，会由系统重新生成 Markdown，个别写法（如任务列表勾选框）可能被规整。</p>
    </el-dialog>
  </div>
</template>

<style>
.md { display: flex; flex-direction: column; height: 100%; min-height: 0; }
.md-seg { display: inline-flex; } .md-seg button { border-radius: 0 !important; } .md-seg button:first-child { border-radius: 8px 0 0 8px !important; } .md-seg button:last-child { border-radius: 0 8px 8px 0 !important; }
.md-body { flex: 1; display: grid; gap: 10px; min-height: 0; grid-template-columns: 1fr; }
.md-body.split { grid-template-columns: 1fr 1fr; }
.md-body textarea { resize: none; border: 1px solid rgba(120,140,200,.3); border-radius: 12px; padding: 14px; font: 14px/1.7 'JetBrains Mono', Consolas, monospace; background: rgba(255,255,255,.85); color: #1f2c54; outline: none; tab-size: 2; min-height: 0; }
.md-prev, .md-vis { overflow: auto; background: #fff; border-radius: 12px; padding: 18px 24px; line-height: 1.75; color: #222; min-height: 0; }
.md-vis .ProseMirror { outline: none; min-height: 100%; }
.md-prev table, .md-vis table { border-collapse: collapse; } .md-prev td, .md-prev th, .md-vis td, .md-vis th { border: 1px solid #999; padding: 4px 8px; }
.md-prev pre, .md-vis pre { background: #f4f5f7; padding: 10px; border-radius: 8px; overflow: auto; } .md-prev img, .md-vis img { max-width: 100%; }
.md-prev blockquote, .md-vis blockquote { border-left: 4px solid #ccd; margin: 8px 0; padding: 2px 12px; color: #555; }
@media (max-width: 900px) { .md-body.split { grid-template-columns: 1fr; } }
</style>
