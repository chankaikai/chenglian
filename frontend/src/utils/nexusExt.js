// Nexus 文档编辑器的自定义扩展：字号/字体、行距/缩进、上下标、查找替换（不引入新依赖）
import { Extension, Mark, mergeAttributes } from '@tiptap/core'
import { Plugin, PluginKey, TextSelection } from '@tiptap/pm/state'
import { Decoration, DecorationSet } from '@tiptap/pm/view'

export const FontStyle = Extension.create({
  name: 'fontStyle',
  addGlobalAttributes() {
    return [{ types: ['textStyle'], attributes: {
      fontSize: { default: null, parseHTML: (el) => el.style.fontSize || null, renderHTML: (a) => (a.fontSize ? { style: `font-size:${a.fontSize}` } : {}) },
      fontFamily: { default: null, parseHTML: (el) => (el.style.fontFamily || '').replace(/['"]/g, '') || null, renderHTML: (a) => (a.fontFamily ? { style: `font-family:${a.fontFamily}` } : {}) }
    } }]
  },
  addCommands() {
    return {
      setFontSize: (v) => ({ chain }) => chain().setMark('textStyle', { fontSize: v }).run(),
      unsetFontSize: () => ({ chain }) => chain().setMark('textStyle', { fontSize: null }).removeEmptyTextStyle().run(),
      setFontFamily: (v) => ({ chain }) => chain().setMark('textStyle', { fontFamily: v }).run(),
      unsetFontFamily: () => ({ chain }) => chain().setMark('textStyle', { fontFamily: null }).removeEmptyTextStyle().run()
    }
  }
})

const BLOCKS = ['paragraph', 'heading']
export const BlockStyle = Extension.create({
  name: 'blockStyle',
  addGlobalAttributes() {
    return [{ types: BLOCKS, attributes: {
      lineHeight: { default: null, parseHTML: (el) => el.style.lineHeight || null, renderHTML: (a) => (a.lineHeight ? { style: `line-height:${a.lineHeight}` } : {}) },
      indent: { default: 0, parseHTML: (el) => Math.round(parseFloat(el.style.marginLeft || 0) / 2) || 0, renderHTML: (a) => (a.indent ? { style: `margin-left:${a.indent * 2}em` } : {}) },
      firstLine: { default: false, parseHTML: (el) => !!el.style.textIndent, renderHTML: (a) => (a.firstLine ? { style: 'text-indent:2em' } : {}) }
    } }]
  },
  addCommands() {
    const each = (fn) => ({ state, tr, dispatch }) => {
      const { from, to } = state.selection
      state.doc.nodesBetween(from, to, (node, pos) => { if (BLOCKS.includes(node.type.name)) tr.setNodeMarkup(pos, undefined, fn({ ...node.attrs })) })
      if (dispatch) dispatch(tr)
      return true
    }
    return {
      setLineHeight: (v) => each((a) => ({ ...a, lineHeight: v })),
      changeIndent: (d) => each((a) => ({ ...a, indent: Math.max(0, Math.min(8, (a.indent || 0) + d)) })),
      toggleFirstLine: () => each((a) => ({ ...a, firstLine: !a.firstLine }))
    }
  }
})

const mk = (name, tag, key) => Mark.create({
  name,
  excludes: name === 'subscript' ? 'superscript' : 'subscript',
  parseHTML() { return [{ tag }] },
  renderHTML({ HTMLAttributes }) { return [tag, mergeAttributes(HTMLAttributes), 0] },
  addCommands() { return { [name === 'subscript' ? 'toggleSubscript' : 'toggleSuperscript']: () => ({ commands }) => commands.toggleMark(name) } },
  addKeyboardShortcuts() { return { [key]: () => this.editor.commands[name === 'subscript' ? 'toggleSubscript' : 'toggleSuperscript']() } }
})
export const Subscript = mk('subscript', 'sub', 'Mod-,')
export const Superscript = mk('superscript', 'sup', 'Mod-.')

// ---- 查找替换：每个文本块拼成一个字符串再搜，跨加粗/变色的文字也能找到
const key = new PluginKey('nexusSearch')
export const Search = Extension.create({
  name: 'search',
  addStorage() { return { q: '', cs: false, matches: [], cur: -1 } },
  addProseMirrorPlugins() {
    const ed = this.editor
    return [new Plugin({
      key,
      props: {
        decorations(state) {
          const s = ed.storage.search
          if (!s.matches.length) return DecorationSet.empty
          return DecorationSet.create(state.doc, s.matches.map((m, i) => Decoration.inline(m.from, m.to, { class: i === s.cur ? 'srch srch-cur' : 'srch' })))
        }
      }
    })]
  },
  addCommands() {
    const scan = (doc, q, cs) => {
      const out = []
      if (!q) return out
      const needle = cs ? q : q.toLowerCase()
      doc.descendants((node, pos) => {
        if (!node.isTextblock) return true
        let str = '', map = []
        node.forEach((c, off) => { if (c.isText) { for (let i = 0; i < c.text.length; i++) { str += c.text[i]; map.push(pos + 1 + off + i) } } else { str += '￼'; map.push(pos + 1 + off) } })
        const hay = cs ? str : str.toLowerCase()
        let i = hay.indexOf(needle)
        while (i >= 0) { out.push({ from: map[i], to: map[i + needle.length - 1] + 1 }); i = hay.indexOf(needle, i + needle.length) }
        return false
      })
      return out
    }
    return {
      find: (q, cs = false) => ({ editor, tr, dispatch, state }) => {
        const s = editor.storage.search
        s.q = q; s.cs = cs; s.matches = scan(state.doc, q, cs)
        s.cur = s.matches.length ? Math.max(0, s.matches.findIndex((m) => m.from >= state.selection.from)) : -1
        if (s.cur < 0 && s.matches.length) s.cur = 0
        if (dispatch) dispatch(tr.setMeta('search', 1))
        return true
      },
      findStep: (d) => ({ editor, tr, dispatch }) => {
        const s = editor.storage.search
        if (!s.matches.length) return false
        s.cur = (s.cur + d + s.matches.length) % s.matches.length
        const m = s.matches[s.cur]
        if (dispatch) dispatch(tr.setSelection(TextSelection.create(tr.doc, m.from, m.to)).scrollIntoView().setMeta('search', 1))
        return true
      },
      replaceCurrent: (rep) => ({ editor, tr, dispatch }) => {
        const s = editor.storage.search, m = s.matches[s.cur]
        if (!m) return false
        if (dispatch) dispatch(tr.insertText(rep, m.from, m.to))
        return true
      },
      replaceAll: (rep) => ({ editor, tr, dispatch }) => {
        const s = editor.storage.search
        if (!s.matches.length) return false
        for (const m of [...s.matches].reverse()) tr.insertText(rep, m.from, m.to)
        s.matches = []; s.cur = -1
        if (dispatch) dispatch(tr)
        return true
      },
      clearFind: () => ({ editor, tr, dispatch }) => {
        const s = editor.storage.search; s.q = ''; s.matches = []; s.cur = -1
        if (dispatch) dispatch(tr.setMeta('search', 1))
        return true
      }
    }
  }
})
