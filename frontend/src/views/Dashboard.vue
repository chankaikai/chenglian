<template>
  <div>
    <div class="top">
      <div>
        <h2 class="page-title">{{ greeting }}，{{ auth.user?.realName }}</h2>
        <p class="page-sub">{{ today }} · 工作台：今日待办、主链路看板和你常用的入口都在这里</p>
      </div>
      <el-button :icon="Setting" @click="drawer = true">自定义工作台</el-button>
    </div>

    <div class="grid">
      <template v-for="w in layout.widgets" :key="w.id">
        <!-- 数据概览：一排大数字 -->
        <section v-if="w.type === 'kpi'" class="w12 hero">
          <div class="ring glass">
            <svg viewBox="0 0 120 120" class="donut" role="img" :aria-label="`待处理事项共 ${totalOpen} 项：` + arcs.map((a) => `${a.n} ${a.v}`).join('、')">
              <circle cx="60" cy="60" r="46" class="trk" />
              <circle v-for="(a, i) in arcs" :key="i" cx="60" cy="60" r="46" class="seg" :stroke="a.c" :stroke-dasharray="a.d" :stroke-dashoffset="a.o" />
              <text x="60" y="58" text-anchor="middle" class="tn">{{ totalOpen }}</text>
              <text x="60" y="76" text-anchor="middle" class="tl">待处理事项</text>
            </svg>
            <ul class="lg">
              <li v-for="a in arcs" :key="a.n"><i :style="{ background: a.c }"></i>{{ a.n }}<b>{{ a.v }}</b></li>
            </ul>
          </div>
          <div class="kpis">
            <div v-for="k in kpis" :key="k.label" class="kpi glass glass-hover" :class="k.cls" role="link" tabindex="0" :aria-label="`${k.label}：${k.value}`" @click="$router.push(k.to)" @keydown.enter="$router.push(k.to)">
              <span class="ki"><el-icon><component :is="k.icon" /></el-icon></span>
              <div class="kv"><b>{{ k.value }}</b><small>{{ k.label }}</small></div>
              <svg class="wave" viewBox="0 0 100 30" preserveAspectRatio="none" aria-hidden="true"><path d="M0 22 C15 8 25 28 40 16 S70 4 100 14 V30 H0Z" /></svg>
            </div>
          </div>
        </section>

        <!-- 业务指标：按角色显示各环节待办数量 -->
        <section v-else-if="w.type === 'biz'" class="glass box w12">
          <div class="bh"><b>业务指标</b></div>
          <div class="bizk">
            <div v-for="k in bizKpis" :key="k.label" class="bk glass-hover" :class="{ hot: k.value > 0 && /待|异常|低于/.test(k.label) }" @click="$router.push(k.to)"><b>{{ k.value }}</b><small>{{ k.label }}</small></div>
            <span v-if="!bizKpis.length" class="empty">暂无业务指标</span>
          </div>
        </section>

        <!-- 今日待办 -->
        <section v-else-if="w.type === 'todo'" class="glass box w8">
          <div class="bh"><b>今日待办</b><span class="bh-r"><el-select v-model="pageRows" size="small" class="rows-sel" @change="saveRows"><el-option v-for="n in ROW_OPTS" :key="n" :label="`${n} 行`" :value="n" /></el-select><el-button text type="primary" @click="$router.push('/workflow/todo')">审批中心</el-button></span></div>
          <el-table :data="todo.slice(0, pageRows)" size="small" empty-text="没有待办，今天很清爽" @row-click="goDoc">
            <el-table-column label="单据类型" width="110"><template #default="{ row }">{{ row.docName || DOC_TYPE[row.docType] || row.docType }}</template></el-table-column>
            <el-table-column prop="docNo" label="单据号" min-width="150" />
            <el-table-column prop="nodeName" label="审批节点" min-width="140" show-overflow-tooltip />
            <el-table-column label="已等待" width="100"><template #default="{ row }"><span :class="{ red: row.urgency === 'OVERDUE' }">{{ waitText(row.waitMinutes) }}</span></template></el-table-column>
          </el-table>
        </section>

        <!-- 主链路看板 -->
        <section v-else-if="w.type === 'board'" class="box full"><Board /></section>

        <!-- 快捷入口 -->
        <section v-else-if="w.type === 'shortcuts'" class="glass box w4">
          <div class="bh"><b>快捷入口</b><el-button text type="primary" @click="drawer = true">添加</el-button></div>
          <div v-if="shownShortcuts.length" class="tiles">
            <div v-for="s in shownShortcuts" :key="s.path" class="tile" :style="{ '--c': s.color }" @click="$router.push(s.path)">
              <span class="ti"><el-icon><component :is="ico(s.icon)" /></el-icon></span>
              <span class="tl2">{{ s.label }}</span><el-badge v-if="badge(s.path)" :value="badge(s.path)" class="bd" />
            </div>
          </div>
          <div v-else class="empty">还没有可用的页面</div>
          <p v-if="!shortcuts.length && shownShortcuts.length" class="hint">以上是为你推荐的入口，点「添加」可以换成自己常用的页面</p>
        </section>

        <!-- 某一类单据的待审批 -->
        <section v-else-if="w.type === 'doc'" class="glass box w6">
          <div class="bh"><b>待审批 · {{ DOC_TYPE[w.docType] || w.docType }}</b><span class="bh-r"><el-select v-model="pageRows" size="small" class="rows-sel" @change="saveRows"><el-option v-for="n in ROW_OPTS" :key="n" :label="`${n} 行`" :value="n" /></el-select><el-tag round size="small">{{ byDoc(w.docType).length }}</el-tag></span></div>
          <el-table :data="byDoc(w.docType).slice(0, pageRows)" size="small" empty-text="没有待审批的单据" @row-click="goDoc">
            <el-table-column prop="docNo" label="单据号" min-width="150" />
            <el-table-column prop="nodeName" label="审批节点" min-width="140" show-overflow-tooltip />
            <el-table-column prop="submitter" label="提交人" width="90" />
            <el-table-column label="已等待" width="100"><template #default="{ row }">{{ waitText(row.waitMinutes) }}</template></el-table-column>
          </el-table>
        </section>

        <!-- 供应链协同流程指引 -->
        <section v-else-if="w.type === 'guide'" class="glass box w12">
          <div class="bh"><b>需求 → 结算 流程指引</b><span class="gsub">每一步做完后交给谁，一目了然；带「我」标记的是你的岗位</span></div>
          <div class="flow">
            <template v-for="(g, i) in GUIDE" :key="g.name">
              <div class="fn" :class="{ mine: mine(g) }" @click="router.push(g.path)">
                <div class="fname">{{ g.name }}<el-tag v-if="mine(g)" size="small" type="primary" effect="dark" round>我</el-tag></div>
                <div class="fwho">{{ g.who }}</div>
                <div class="fnext">{{ g.next }}</div>
              </div>
              <span v-if="i < GUIDE.length - 1" class="farrow">→</span>
            </template>
          </div>
        </section>

        <!-- 基础数据 -->
        <section v-else-if="w.type === 'counts'" class="box w12 cards">
          <div v-for="c in cards" :key="c.label" class="card glass glass-hover" :style="{ '--line': c.color }" @click="$router.push(c.to)">
            <span class="ci"><el-icon><component :is="ico(c.icon)" /></el-icon></span>
            <div><div class="num">{{ c.value }}</div><div class="label">{{ c.label }}</div></div>
          </div>
        </section>
      </template>
    </div>
    <div v-if="!layout.widgets.length" class="glass box empty">工作台是空的，点右上角「自定义工作台」添加组件</div>

    <el-drawer v-model="drawer" title="自定义工作台" size="460px" append-to-body>
      <h4 class="dh">已显示的组件（可上移/下移/删除）</h4>
      <div v-for="(w, i) in layout.widgets" :key="w.id" class="row">
        <span class="nm">{{ wName(w) }}</span>
        <el-button text :disabled="i === 0" @click="move(i, -1)">上移</el-button>
        <el-button text :disabled="i === layout.widgets.length - 1" @click="move(i, 1)">下移</el-button>
        <el-button text type="danger" @click="layout.widgets.splice(i, 1)">删除</el-button>
      </div>
      <h4 class="dh">添加组件</h4>
      <div class="adds">
        <el-button v-for="a in addable" :key="a.k" size="small" @click="add(a)">＋ {{ a.name }}</el-button>
      </div>
      <h4 class="dh">快捷入口里的页面（只列出你有权限的页面）</h4>
      <el-checkbox-group v-model="layout.shortcuts" class="chk">
        <el-checkbox v-for="n in nav" :key="n.path" :value="n.path">{{ n.label }}</el-checkbox>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="reset">恢复默认</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import * as EI from '@element-plus/icons-vue'
import { Setting, Tickets, Bell, Timer, Message, ChatDotRound } from '@element-plus/icons-vue'
import { useRouter } from 'vue-router'
import { useAuth } from '../stores/auth'
import http from '../api/http'
import Board from '../components/ChainBoard.vue'
import { home, loadHome } from '../utils/homeData'
import { DOC_TYPE } from '../utils/dict'
import { NAV_CATALOG, DEFAULT_LAYOUT, GUIDE } from '../utils/navCatalog'

const DOC_PATH = { ORDER: '/buyer/orders', RETURN: '/buyer/returns', STATEMENT: '/buyer/statements' }
const auth = useAuth()
const h = new Date().getHours()
const greeting = h < 6 ? '夜深了' : h < 12 ? '早上好' : h < 18 ? '下午好' : '晚上好'
const today = new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric', weekday: 'long' })

const clone = (o) => JSON.parse(JSON.stringify(o))
const layout = reactive(clone(DEFAULT_LAYOUT))
const drawer = ref(false), saving = ref(false)
const acts = ref([]), bizKpis = ref([])
const todo = ref([]), mailUnread = ref(0), chatUnread = ref(0)
const counts = reactive({ spus: '-', suppliers: '-', warehouses: '-', users: '-' })
let timer = null

const nav = computed(() => NAV_CATALOG.filter((n) => (!n.mod || auth.canSee(n.mod)) && auth.canItem(n.path)))
const navMap = computed(() => Object.fromEntries(nav.value.map((n) => [n.path, n])))
const shortcuts = computed(() => layout.shortcuts.map((p) => navMap.value[p]).filter(Boolean))
const shownShortcuts = computed(() => shortcuts.value.length ? shortcuts.value : nav.value.filter((n) => !['/workflow/todo'].includes(n.path)).slice(0, 10))
const kpis = computed(() => [
  { label: '待我审批', value: todo.value.length, to: '/workflow/todo', icon: Bell, cls: 'k1' },
  { label: '待我办理', value: acts.value.length, to: '/workflow/todo?tab=act', icon: Tickets, cls: 'k6' },
  { label: '已超时', value: overdue.value, to: '/workflow/todo', icon: Timer, cls: overdue.value ? 'k2 hot' : 'k2' },
  { label: '未读邮件', value: mailUnread.value, to: '/mail', icon: Message, cls: 'k4' },
  { label: '未读聊天', value: chatUnread.value, to: '/chat', icon: ChatDotRound, cls: 'k5' }
])
const ico = (n) => EI[n] || EI.Document
// 列表显示行数（5/10/20/50 行），记在浏览器里
const ROW_OPTS = [5, 10, 20, 50]
const pageRows = ref((() => { try { const v = Number(localStorage.getItem('dash.rows')); return ROW_OPTS.includes(v) ? v : 10 } catch { return 10 } })())
const saveRows = () => { try { localStorage.setItem('dash.rows', String(pageRows.value)) } catch { /* 忽略 */ } }
const CIRC = 2 * Math.PI * 46
const totalOpen = computed(() => todo.value.length + acts.value.length + mailUnread.value + chatUnread.value)
const arcs = computed(() => {
  const parts = [
    { n: '待我审批', v: todo.value.length - overdue.value, c: '#3b82f6' }, { n: '已超时', v: overdue.value, c: '#f97316' },
    { n: '待我办理', v: acts.value.length, c: '#0ea5e9' },
    { n: '未读消息', v: mailUnread.value + chatUnread.value, c: '#ec4899' }
  ]
  const sum = parts.reduce((a, b) => a + b.v, 0) || 1
  let off = 0
  return parts.map((p) => { const len = CIRC * p.v / sum; const o = { ...p, d: `${len} ${CIRC - len}`, o: -off }; off += len; return o })
})
const overdue = computed(() => todo.value.filter((x) => x.urgency === 'OVERDUE').length)
const cards = computed(() => [
  { label: '商品 SPU', value: counts.spus, color: '#3b82f6', icon: 'Files', to: '/admin/products' },
  { label: '供应商', value: counts.suppliers, color: '#6366f1', icon: 'OfficeBuilding', to: '/admin/suppliers' },
  { label: '仓库', value: counts.warehouses, color: '#f59e0b', icon: 'Odometer', to: '/admin/warehouses' },
  { label: '用户', value: counts.users, color: '#10b981', icon: 'UserFilled', to: '/system/users' }
])
const mine = (g) => (auth.user?.roles || []).some((r) => g.roles.includes(r))
const byDoc = (t) => todo.value.filter((x) => x.docType === t)
const badgeMap = computed(() => {
  const m = {}
  for (const x of todo.value) { const p = DOC_PATH[x.docType]; if (p) m[p] = (m[p] || 0) + 1 }
  return m
})
const badge = (p) => badgeMap.value[p] || 0
function waitText(m) {
  m = Number(m || 0)
  if (m < 60) return `${m} 分钟`
  if (m < 1440) return `${Math.floor(m / 60)} 小时`
  return `${Math.floor(m / 1440)} 天`
}
const router = useRouter()
function goDoc() { router.push('/workflow/todo') } // 统一进审批中心处理，避免在工作台里误操作

// 可添加的组件：固定几种 + 你当前有待审批的每一种单据
const addable = computed(() => {
  const l = [
    { k: 'todo', name: '今日待办', w: { type: 'todo' } },
    { k: 'kpi', name: '数据概览', w: { type: 'kpi' } },
    { k: 'biz', name: '业务指标', w: { type: 'biz' } },
    { k: 'board', name: '主链路看板', w: { type: 'board' } },
    { k: 'shortcuts', name: '快捷入口', w: { type: 'shortcuts' } },
    { k: 'guide', name: '供应链协同流程指引', w: { type: 'guide' } }
  ]
  if (auth.canSee('admin')) l.push({ k: 'counts', name: '基础数据统计', w: { type: 'counts' } })
  for (const [t, n] of Object.entries(DOC_TYPE)) l.push({ k: 'doc:' + t, name: '待审批 · ' + n, w: { type: 'doc', docType: t } })
  return l
})
const wName = (w) => w.type === 'doc' ? '待审批 · ' + (DOC_TYPE[w.docType] || w.docType)
  : { kpi: '数据概览', biz: '业务指标', todo: '今日待办', board: '主链路看板', shortcuts: '快捷入口', guide: '供应链协同流程指引', counts: '基础数据统计' }[w.type] || w.type
function add(a) { layout.widgets.push({ id: 'w' + Date.now() + Math.random().toString(36).slice(2, 5), ...a.w }) }
function move(i, d) { const a = layout.widgets; const [x] = a.splice(i, 1); a.splice(i + d, 0, x) }
function reset() { Object.assign(layout, clone(DEFAULT_LAYOUT)) }
async function save() {
  saving.value = true
  try {
    await http.put('/settings/workbench', { layout: JSON.stringify(layout) })
    ElMessage.success('已保存'); drawer.value = false
  } finally { saving.value = false }
}

async function loadData() {
  await loadHome()   // 与侧栏共用同一次请求
  if (home.todo) todo.value = home.todo
  if (home.actions) acts.value = home.actions
  if (home.mail) mailUnread.value = home.mail.count || 0
  if (home.chat) chatUnread.value = home.chat.count || 0
}
onMounted(async () => {
  try {
    const r = await http.get('/settings/workbench', { silent: true })
    if (r && r.layout) {
      const o = JSON.parse(r.layout)
      if (Array.isArray(o.widgets)) { layout.widgets = o.widgets; layout.shortcuts = Array.isArray(o.shortcuts) ? o.shortcuts : [] }
    }
  } catch { /* 用默认布局 */ }
  const loadBiz = () => http.get('/sc/common/summary', { silent: true }).then((d) => { bizKpis.value = d || [] }).catch(() => {})
  loadBiz()
  loadData()
  timer = setInterval(() => { if (!document.hidden) { loadData(); loadBiz() } }, 30000)
  if (auth.canSee('admin')) {
    const urls = { spus: '/sc/admin/spu', suppliers: '/sc/admin/supplier', warehouses: '/sc/admin/warehouse', users: '/system/users' }
    await Promise.all(Object.keys(urls).map(async (k) => {
      try { counts[k] = (await http.get(urls[k], { params: { current: 1, size: 1 }, silent: true })).total } catch { /* 保持占位 */ }
    }))
  }
})
onBeforeUnmount(() => clearInterval(timer))
</script>

<style scoped>
.top { display: flex; justify-content: space-between; align-items: flex-start; }
.grid { display: grid; grid-template-columns: repeat(12, minmax(0, 1fr)); gap: 14px; align-items: stretch; }
.full, .w12 { grid-column: span 12; }
.w8 { grid-column: span 8; } .w6 { grid-column: span 6; } .w4 { grid-column: span 4; }
.grid > section { min-width: 0; display: flex; flex-direction: column; }
@media (max-width: 1280px) { .w8, .w6, .w4 { grid-column: span 12; } }
.box { padding: 16px; }
.bh { display: flex; justify-content: space-between; align-items: center; gap: 4px 16px; flex-wrap: wrap; margin-bottom: 10px; }
.bh > b { white-space: nowrap; }
.sum { display: flex; gap: 10px; flex-wrap: wrap; margin-bottom: 12px; }
.hint { font-size: 12px; color: var(--text-2); margin: 10px 0 0; }
.hero { display: grid; grid-template-columns: 300px minmax(0, 1fr); gap: 14px; }
@media (max-width: 1100px) { .hero { grid-template-columns: 1fr; } }
.ring { display: flex; align-items: center; gap: 14px; padding: 16px; }
.donut { width: 130px; height: 130px; flex-shrink: 0; transform: rotate(-90deg); }
.donut text { transform: rotate(90deg); transform-origin: 60px 60px; fill: var(--text); }
.donut .tn { font-size: 26px; font-weight: 700; } .donut .tl { font-size: 8px; fill: var(--text-2); }
.donut circle { fill: none; stroke-width: 11; } .donut .trk { stroke: var(--el-fill-color); }
.donut .seg { stroke-linecap: butt; transition: stroke-dasharray .8s; }
.lg { list-style: none; margin: 0; padding: 0; font-size: 12.5px; flex: 1; }
.lg li { display: flex; align-items: center; gap: 6px; padding: 3px 0; color: var(--text-2); }
.lg i { width: 8px; height: 8px; border-radius: 50%; } .lg b { margin-left: auto; color: var(--text); }
.bizk { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: 12px; }
.bk { cursor: pointer; padding: 12px 14px; border-radius: 10px; background: var(--el-fill-color-light); }
.bk b { display: block; font-size: 26px; line-height: 1.2; }
.bk small { color: var(--text-2); }
.bk.hot b { color: var(--el-color-danger); }
.kpis { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
@media (max-width: 700px) { .kpis { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
.kpi { position: relative; overflow: hidden; }
.kpi .kv { position: relative; z-index: 1; }
.wave { position: absolute; left: 0; right: 0; bottom: 0; width: 100%; height: 46%; opacity: .12; fill: var(--el-color-primary); }
.k2 .wave { fill: #f97316 } .k3 .wave { fill: #10b981 } .k4 .wave { fill: #7c3aed } .k5 .wave { fill: #ec4899 } .k6 .wave { fill: #0ea5e9 }
.kpi { display: flex; align-items: center; gap: 14px; padding: 16px 18px; cursor: pointer; }
.kpi b { display: block; font-size: 30px; line-height: 1.1; font-weight: 700; }
.kpi small { color: var(--text-2); font-size: 12.5px; }
.ki { width: 56px; height: 56px; border-radius: 17px; display: grid; place-items: center; font-size: 30px; color: #fff; flex-shrink: 0; }
.k1 .ki { background: linear-gradient(135deg, #4f8cff, #3b6cf6); } .k2 .ki { background: linear-gradient(135deg, #fb923c, #f97316); }
.k3 .ki { background: linear-gradient(135deg, #34d399, #10b981); } .k4 .ki { background: linear-gradient(135deg, #a78bfa, #7c3aed); } .k6 .ki { background: linear-gradient(135deg, #38bdf8, #0ea5e9); } .k5 .ki { background: linear-gradient(135deg, #f472b6, #ec4899); }
.kpi.hot b { color: var(--el-color-danger); }
.s { flex: 1; min-width: 80px; padding: 8px 10px; border-radius: 10px; background: var(--el-fill-color-light); cursor: pointer; font-size: 12px; color: var(--text-2); }
.s .n { display: block; font-size: 24px; font-weight: 700; color: var(--el-text-color-primary); }
.red, .s.red .n { color: var(--el-color-danger); }
.tiles { display: grid; grid-template-columns: repeat(auto-fill, minmax(96px, 1fr)); gap: 14px 8px; }
.tile { position: relative; display: flex; flex-direction: column; align-items: center; gap: 7px; padding: 10px 4px; border-radius: 12px; cursor: pointer; transition: transform .2s, background .2s; }
.tile:hover { background: var(--el-fill-color-light); transform: translateY(-3px); }
.ti { width: 56px; height: 56px; border-radius: 18px; display: grid; place-items: center; font-size: 30px; color: #fff; background: linear-gradient(135deg, color-mix(in srgb, var(--c) 70%, #fff), var(--c)); box-shadow: 0 6px 14px color-mix(in srgb, var(--c) 40%, transparent); }
.tl2 { font-size: 12.5px; text-align: center; line-height: 1.2; }
.bd { position: absolute; top: -4px; right: -4px; }
.empty { padding: 18px; text-align: center; color: var(--text-2); }
.grid > section.cards { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; padding: 0; }
@media (max-width: 900px) { .grid > section.cards { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
.bh-r { display: inline-flex; align-items: center; gap: 8px; } .rows-sel { width: 84px; }
/* 图标放大：el-icon 默认字号偏小，这里强制 */
.ki :deep(.el-icon), .ti :deep(.el-icon), .ci :deep(.el-icon) { font-size: inherit; width: 1em; height: 1em; }
.ki :deep(svg), .ti :deep(svg), .ci :deep(svg) { width: 1em; height: 1em; }
.card { padding: 18px; cursor: pointer; display: flex; align-items: center; gap: 14px; }
.ci { width: 60px; height: 60px; border-radius: 18px; display: grid; place-items: center; font-size: 32px; color: #fff; flex-shrink: 0; background: linear-gradient(135deg, color-mix(in srgb, var(--line) 65%, #fff), var(--line)); box-shadow: 0 6px 14px color-mix(in srgb, var(--line) 38%, transparent); }
.num { font-size: 28px; font-weight: 700; }
.label { color: var(--text-2); }
.dh { margin: 14px 0 8px; }
.row { display: flex; align-items: center; }
.row .nm { flex: 1; }
.adds { display: flex; flex-wrap: wrap; gap: 8px; }
.chk { display: flex; flex-wrap: wrap; }
.chk .el-checkbox { width: 45%; }
.gsub { font-size: 12px; opacity: .65; flex: 1 1 260px; text-align: right; }
.flow { display: flex; align-items: stretch; gap: 6px; overflow-x: auto; padding-bottom: 6px; }
.fn { min-width: 150px; flex: 1; padding: 10px 12px; border-radius: 10px; background: var(--el-fill-color-light); cursor: pointer; }
.fn.mine { box-shadow: 0 0 0 2px var(--el-color-primary-light-5); }
.fname { font-weight: 600; display: flex; gap: 6px; align-items: center; }
.fwho { font-size: 12px; color: var(--text-2); margin: 4px 0; }
.fnext { font-size: 12px; }
.farrow { align-self: center; opacity: .5; }
</style>
