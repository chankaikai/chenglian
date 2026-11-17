<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import http from '../api/http'

const props = defineProps({ modelValue: Boolean })
const emit = defineEmits(['update:modelValue'])

const lines = ref([])          // { text, cls }
const input = ref('')
const inputEl = ref(null)
const bodyEl = ref(null)
const stage = ref('name')      // name → idcard → empno → phone → shell | confirm
const token = ref('')
const busy = ref(false)
const pending = ref('')        // 等待 Y/N 确认的命令
const secret = ref('')         // 最近一次生成的随机密码，供复制
const history = ref([])
let hIdx = -1
const answers = { name: '', idCard: '', empNo: '', phone: '' }

const prompts = {
  name: '请输入当前管理员名称：',
  idcard: '请输入当前管理员身份证号码：',
  empno: '请输入当前管理员工号：',
  phone: '请输入当前管理员手机号：'
}
const label = computed(() => {
  if (stage.value === 'shell') return '$administrator：'
  if (stage.value === 'confirm') return '> '
  return '> '
})
const hidden = computed(() => stage.value === 'idcard')

function push(text, cls = '') { lines.value.push({ text, cls }) }
function scroll() { nextTick(() => { if (bodyEl.value) bodyEl.value.scrollTop = bodyEl.value.scrollHeight }) }
function focus() { nextTick(() => inputEl.value && inputEl.value.focus()) }

function reset() {
  lines.value = []
  stage.value = 'name'
  token.value = ''
  pending.value = ''
  secret.value = ''
  input.value = ''
  Object.keys(answers).forEach((k) => (answers[k] = ''))
  push('澄链 · 系统维护命令提示框', 'title')
  push('仅限系统管理员使用。请先完成身份验证，所有操作都会写入操作日志。', 'dim')
  push('')
  push(prompts.name, 'ask')
  focus()
}

watch(() => props.modelValue, (v) => { if (v) reset() })

function close() { emit('update:modelValue', false) }

async function verify() {
  busy.value = true
  try {
    const d = await http.post('/console/verify', answers)
    token.value = d.token
    push('')
    push(`验证成功。欢迎，${d.admin}。输入 help 查看可用命令。`, 'ok')
    stage.value = 'shell'
  } catch (e) {
    push(e?.message || '验证失败', 'err')
    push('')
    stage.value = 'name'
    Object.keys(answers).forEach((k) => (answers[k] = ''))
    push(prompts.name, 'ask')
  } finally { busy.value = false }
}

async function run(cmd, confirm) {
  busy.value = true
  try {
    const d = await http.post('/console/exec', { token: token.value, command: cmd, confirm })
    ;(d.lines || []).forEach((t) => push(t, t === secret.value ? 'secret' : ''))
    if (cmd.trim().toLowerCase() === 'reset-adminpassword' && confirm && d.lines && d.lines.length >= 3) {
      secret.value = d.lines[2]
      lines.value[lines.value.length - 2].cls = 'secret'
    }
    if (d.confirm) {
      pending.value = cmd
      push(d.confirm, 'warn')
      stage.value = 'confirm'
    } else {
      stage.value = 'shell'
      push('')
    }
  } catch (e) {
    push(e?.message || '命令执行失败', 'err')
    if (e?.code === 401) { push('会话已过期，请重新验证身份。', 'warn'); stage.value = 'name'; token.value = ''; push(prompts.name, 'ask') }
    else stage.value = 'shell'
  } finally { busy.value = false }
}

// 手机端快捷按钮：点一下就把命令填进去并执行
const QUICK = ['help', 'status', 'online', 'reset', 'demopwd', 'livekit', 'clear', 'exit']
function quick(c) { if (busy.value) return; input.value = c; enter() }

async function enter() {
  if (busy.value) return
  const v = input.value
  input.value = ''
  if (stage.value === 'name') { push(prompts.name + v, 'echo'); answers.name = v.trim(); stage.value = 'idcard'; push(prompts.idcard, 'ask') }
  else if (stage.value === 'idcard') { push(prompts.idcard, 'echo'); answers.idCard = v.trim(); stage.value = 'empno'; push(prompts.empno, 'ask') }
  else if (stage.value === 'empno') { push(prompts.empno + v, 'echo'); answers.empNo = v.trim(); stage.value = 'phone'; push(prompts.phone, 'ask') }
  else if (stage.value === 'phone') { push(prompts.phone + v, 'echo'); answers.phone = v.trim(); await verify() }
  else if (stage.value === 'confirm') {
    const a = v.trim().toLowerCase()
    push('> ' + v, 'echo')
    if (a === 'y') { const c = pending.value; pending.value = ''; await run(c, true) }
    else if (a === 'n') { pending.value = ''; push('已取消操作。', 'dim'); push(''); stage.value = 'shell' }
    else push('请输入 Y/y 确认，或 N/n 取消：', 'warn')
  } else {
    push('$administrator：' + v, 'echo')
    const c = v.trim()
    if (!c) { scroll(); return }
    history.value.unshift(c); hIdx = -1
    if (c.toLowerCase() === 'clear') { lines.value = []; return }
    if (c.toLowerCase() === 'exit') { close(); return }
    await run(c, false)
  }
  scroll(); focus()
}

function onKey(e) {
  if (e.key === 'Escape') close()
  else if (stage.value === 'shell' && e.key === 'ArrowUp') { e.preventDefault(); if (hIdx < history.value.length - 1) input.value = history.value[++hIdx] }
  else if (stage.value === 'shell' && e.key === 'ArrowDown') { e.preventDefault(); input.value = hIdx > 0 ? history.value[--hIdx] : ((hIdx = -1), '') }
}

async function copySecret() {
  try { await navigator.clipboard.writeText(secret.value); ElMessage.success('密码已复制') }
  catch { ElMessage.warning('浏览器不允许自动复制，请手动选中密码复制') }
}
</script>

<template>
  <teleport to="body">
    <div v-if="modelValue" class="cbx-mask" @click.self="close" @keydown="onKey">
      <div class="cbx" @click="focus">
        <div class="cbx-bar">
          <span class="cbx-dots"><i /><i /><i /></span>
          <b>澄链 · 命令提示框</b>
          <span class="cbx-tip">Esc 关闭</span>
          <button class="cbx-x" @click.stop="close">✕</button>
        </div>
        <div ref="bodyEl" class="cbx-body">
          <div v-for="(l, i) in lines" :key="i" class="cbx-line" :class="l.cls">{{ l.text || ' ' }}</div>
          <div class="cbx-row">
            <span class="cbx-label" :class="{ ask: stage !== 'shell' && stage !== 'confirm' }">{{ stage === 'shell' || stage === 'confirm' ? label : '' }}</span>
            <input ref="inputEl" v-model="input" class="cbx-input" :class="{ hid: hidden }" :type="hidden ? 'password' : 'text'"
                   autocomplete="off" spellcheck="false" :disabled="busy" @keydown.enter.prevent="enter" @keydown="onKey" />
          </div>
        </div>
        <div v-if="stage === 'shell' || stage === 'confirm'" class="cbx-quick">
          <template v-if="stage === 'confirm'">
            <button @click.stop="quick('y')">Y 确认</button><button @click.stop="quick('n')">N 取消</button>
          </template>
          <template v-else>
            <button v-for="c in QUICK" :key="c" @click.stop="quick(c)">{{ c }}</button>
          </template>
        </div>
        <div v-if="secret" class="cbx-foot"><button class="cbx-copy" @click.stop="copySecret">复制新密码</button></div>
      </div>
    </div>
  </teleport>
</template>

<style>
.cbx-mask { position: fixed; inset: 0; z-index: 3000; display: grid; place-items: center; padding: 16px;
  background: radial-gradient(ellipse at 20% 15%, rgba(122,167,255,.35), transparent 50%), radial-gradient(ellipse at 85% 85%, rgba(150,230,215,.35), transparent 50%), rgba(214,224,248,.55);
  backdrop-filter: blur(10px); -webkit-backdrop-filter: blur(10px); }
.cbx { width: min(860px, 100%); height: min(560px, 86vh); display: flex; flex-direction: column; border-radius: 18px; overflow: hidden;
  background: linear-gradient(160deg, rgba(255,255,255,.92), rgba(236,243,255,.9)); border: 1px solid rgba(255,255,255,.9);
  box-shadow: 0 24px 70px rgba(40,60,140,.28); color: #1f2c54; font-family: 'JetBrains Mono', 'Cascadia Mono', Consolas, 'Noto Sans Mono CJK SC', monospace; }
.cbx-bar { display: flex; align-items: center; gap: 10px; padding: 10px 14px; background: linear-gradient(90deg, #5b7cfa, #6c63ff 55%, #38b6c7); color: #fff; font-size: 13px; }
.cbx-bar b { font-weight: 600; letter-spacing: .5px; }
.cbx-dots { display: inline-flex; gap: 6px; } .cbx-dots i { width: 10px; height: 10px; border-radius: 50%; background: rgba(255,255,255,.75); }
.cbx-tip { margin-left: auto; opacity: .85; font-size: 12px; }
.cbx-x { border: 0; background: rgba(255,255,255,.2); color: #fff; width: 24px; height: 24px; border-radius: 8px; cursor: pointer; }
.cbx-x:hover { background: rgba(255,255,255,.35); }
.cbx-body { flex: 1; overflow: auto; padding: 14px 18px; font-size: 14px; line-height: 1.7; }
.cbx-line { white-space: pre-wrap; word-break: break-all; }
.cbx-line.title { font-weight: 700; color: #3a4fd6; font-size: 16px; }
.cbx-line.dim { color: #6b789c; }
.cbx-line.ask { color: #2f3f86; font-weight: 600; }
.cbx-line.echo { color: #44517d; }
.cbx-line.ok { color: #138a5c; font-weight: 600; }
.cbx-line.err { color: #c43a4e; font-weight: 600; }
.cbx-line.warn { color: #b26a00; font-weight: 600; }
.cbx-line.secret { color: #3a4fd6; font-weight: 700; background: rgba(91,124,250,.12); border-radius: 6px; padding: 2px 8px; user-select: all; width: fit-content; }
.cbx-row { display: flex; align-items: center; gap: 4px; }
.cbx-label { color: #3a4fd6; font-weight: 700; white-space: nowrap; }
.cbx-input { flex: 1; min-width: 40px; border: 0; outline: 0; background: transparent; color: #1f2c54; font: inherit; caret-color: #3a4fd6; }
.cbx-input.hid { color: transparent; caret-color: #3a4fd6; text-shadow: none; }
.cbx-foot { padding: 8px 14px; border-top: 1px solid rgba(124,145,194,.2); text-align: right; background: rgba(255,255,255,.6); }
.cbx-copy { border: 0; border-radius: 10px; padding: 6px 14px; background: linear-gradient(90deg, #5b7cfa, #38b6c7); color: #fff; cursor: pointer; font: inherit; font-size: 13px; }
.cbx-quick { display: none; }
@media (max-width: 760px) {
  .cbx-mask { padding: 0; place-items: stretch; }
  .cbx { width: 100%; height: 100dvh; border-radius: 0; }
  .cbx-body { padding: 10px 12px; font-size: 13px; line-height: 1.6; }
  .cbx-input { font-size: 16px; }
  .cbx-tip { display: none; }
  .cbx-x { margin-left: auto; width: 32px; height: 32px; }
  .cbx-quick { display: flex; flex-wrap: wrap; gap: 6px; padding: 8px 10px calc(8px + env(safe-area-inset-bottom)); border-top: 1px solid rgba(124,145,194,.2); background: rgba(255,255,255,.7); }
  .cbx-quick button { border: 1px solid rgba(91,124,250,.35); background: rgba(91,124,250,.1); color: #3a4fd6; border-radius: 10px; padding: 7px 12px; font: inherit; font-size: 13px; cursor: pointer; }
}
</style>
