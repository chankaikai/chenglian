<template>
  <div class="shell">
    <div v-if="isMobile && mobileOpen" class="scrim" @click="mobileOpen = false"></div>
    <aside class="side glass" :class="{ collapsed: mini, mobile: isMobile, open: mobileOpen }">
      <div class="brand" :class="{ mini }" @click="$router.push('/')">
        <BrandLogo :size="mini ? 36 : 40" />
        <div v-if="!mini" class="bt"><b>{{ brand.name || '澄链' }}</b><small>SUPPLY·FLOW</small></div>
      </div>
      <el-menu :default-active="$route.path" router :collapse="mini" background-color="transparent" class="menu">
        <el-menu-item index="/dashboard"><el-icon><HomeFilled /></el-icon><span>{{ t('工作台') }}</span></el-menu-item>
        <el-sub-menu index="collab">
          <template #title><el-icon><ChatDotRound /></el-icon><span>{{ t('协同办公') }}</span><el-badge v-if="mailUnread + chatUnread > 0" :value="mailUnread + chatUnread" :max="99" class="todo-badge" /></template>
          <el-menu-item index="/cloud">{{ t('云上云') }}</el-menu-item>
          <el-menu-item index="/nexus">{{ t('Nexus 在线办公') }}</el-menu-item>
          <el-menu-item index="/mail">{{ t('站内信') }}<el-badge v-if="mailUnread > 0" :value="mailUnread" class="todo-badge" /></el-menu-item>
          <el-menu-item index="/chat">{{ t('群组空间') }}<el-badge v-if="chatUnread > 0" :value="chatUnread" class="todo-badge" /></el-menu-item>
          <el-menu-item index="/notice">{{ t('公告') }}</el-menu-item>
        </el-sub-menu>
        <el-menu-item index="/workflow/todo">
          <el-icon><Bell /></el-icon>
          <span>{{ t('审批中心') }}</span>
          <el-badge v-if="todoCount + actTotal > 0" :value="todoCount + actTotal" :max="99" class="todo-badge" />
        </el-menu-item>
        <el-sub-menu v-for="g in bizGroups" :key="g.key" :index="g.key">
          <template #title><el-icon><component :is="g.icon" /></el-icon><span>{{ t(g.title) }}</span><el-badge v-if="gs(g.items.map(i => i.path)) > 0" :value="gs(g.items.map(i => i.path))" :max="99" class="todo-badge" /></template>
          <el-menu-item v-for="i in g.items" :key="i.path" :index="i.path">{{ t(i.label) }}<el-badge v-if="bc(i.path) > 0" :value="bc(i.path)" :max="99" class="todo-badge" /></el-menu-item>
        </el-sub-menu>
        <el-sub-menu v-if="any(['/reports', '/data-center'])" index="data">
          <template #title><el-icon><Download /></el-icon><span>{{ t('数据中心') }}</span></template>
          <el-menu-item v-if="REPORTS_READY && auth.canItem('/reports', false)" index="/reports">{{ t('报表中心') }}</el-menu-item>
          <el-menu-item v-if="auth.canItem('/data-center', false)" index="/data-center">{{ t('数据管理') }}</el-menu-item>
        </el-sub-menu>
        <el-sub-menu index="settings">
          <template #title><el-icon><Tools /></el-icon><span>{{ t('系统设置') }}</span></template>
          <el-menu-item index="/settings/language">{{ t('语言与地区') }}</el-menu-item>
          <el-menu-item index="/settings/theme">{{ t('主题外观') }}</el-menu-item>
        </el-sub-menu>
        <el-sub-menu v-if="auth.hasRole('ADMIN') || auth.canSee('roles')" index="system">
          <template #title><el-icon><Setting /></el-icon><span>{{ t('系统管理') }}</span></template>
          <el-menu-item v-if="auth.hasRole('ADMIN')" index="/system/users">{{ t('用户管理') }}</el-menu-item>
          <el-menu-item v-if="auth.canSee('roles')" index="/system/depts">{{ t('部门管理') }}</el-menu-item>
          <el-menu-item v-if="auth.canSee('roles')" index="/system/roles">{{ t('角色管理') }}</el-menu-item>
          <el-menu-item v-if="auth.hasRole('ADMIN')" index="/system/logs">{{ t('日志审计') }}</el-menu-item>
          <el-menu-item v-if="auth.hasRole('ADMIN')" index="/system/ops">{{ t('运维与安全') }}</el-menu-item>
          <el-menu-item v-if="auth.hasRole('ADMIN')" index="/system/migration">{{ t('数据迁移中心') }}</el-menu-item>
        </el-sub-menu>
      </el-menu>
    </aside>

    <section class="main">
      <header class="top glass">
        <div class="left">
          <el-button text circle :aria-label="collapsed ? '展开菜单' : '收起菜单'" @click="toggleSide"><el-icon><Fold v-if="isMobile ? mobileOpen : !collapsed" /><Expand v-else /></el-icon></el-button>
          <span class="crumb"><template v-if="crumbGroup"><span class="crumb-g">{{ t(crumbGroup) }}</span><span class="crumb-sep" aria-hidden="true">/</span></template>{{ t($route.meta.title) }}</span>
        </div>
        <div class="right">
          <el-badge :value="unread" :hidden="unread === 0" :max="99" class="bell">
            <el-button text circle :aria-label="unread ? `站内信，${unread} 条未读` : '站内信'" @click="router.push('/messages')"><el-icon><Bell /></el-icon></el-button>
          </el-badge>
          <el-dropdown v-if="!isMobile" trigger="click" @command="onView">
            <el-button text circle aria-label="显示与打印"><el-icon><MoreFilled /></el-icon></el-button>
            <template #dropdown><el-dropdown-menu>
              <el-dropdown-item v-for="o in DENSITY_OPTS" :key="o[0]" :command="'d:' + o[0]" :disabled="density === o[0]">表格密度：{{ o[1] }}{{ density === o[0] ? ' ✓' : '' }}</el-dropdown-item>
              <el-dropdown-item command="lite" divided>{{ lite ? '关闭性能模式（恢复动画和模糊）' : '开启性能模式（关闭动画和模糊，电脑卡顿时用）' }}</el-dropdown-item>
              <el-dropdown-item command="print">打印当前页面（Ctrl+P）</el-dropdown-item>
            </el-dropdown-menu></template>
          </el-dropdown>
          <LangSelect v-if="!isMobile" />
          <el-dropdown v-if="isMobile" trigger="click" @command="c => c === 'lite' ? setLite(!lite) : setCards(!cards)">
            <el-button text circle aria-label="更多设置"><el-icon><MoreFilled /></el-icon></el-button>
            <template #dropdown><el-dropdown-menu><el-dropdown-item command="cards">{{ cards ? '表格：改为横向滑动' : '表格：改为卡片显示' }}</el-dropdown-item><el-dropdown-item command="lite">{{ lite ? '关闭性能模式' : '开启性能模式（更流畅）' }}</el-dropdown-item></el-dropdown-menu></template>
          </el-dropdown>
          <el-switch v-model="dark" inline-prompt :active-icon="Moon" :inactive-icon="Sunny" @change="applyTheme" />
          <el-dropdown @command="onCommand">
            <span class="user"><BlobAvatar :url="auth.user?.hasAvatar ? `/profile/avatar/${auth.user.id}` : ''" :text="(auth.user?.realName || '?').slice(0, 1)" :size="30" :version="auth.avatarVer" />
              <b v-if="!isMobile">{{ auth.user?.realName }}</b></span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">{{ t('个人信息') }}</el-dropdown-item>
                <el-dropdown-item command="profile-edit">{{ t('个人信息维护') }}</el-dropdown-item>
                <el-dropdown-item command="profile-edit">{{ t('修改个人ID') }}</el-dropdown-item>
                <el-dropdown-item command="pwd">{{ t('修改密码') }}</el-dropdown-item>
                <el-dropdown-item command="out" divided>{{ t('退出登录') }}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>
      <main class="content">
        <div class="print-head"><b>澄链 SUPPLY·FLOW · {{ t($route.meta.title) }}</b><span>打印人：{{ auth.user?.realName }}　打印时间：{{ printTime }}</span></div>
        <router-view v-slot="{ Component }">
          <transition name="page" mode="out-in"><component :is="Component" /></transition>
        </router-view>
      </main>
      <nav v-if="isMobile && showTabbar" class="tabbar glass">
        <router-link to="/dashboard" :class="{ on: route.path === '/dashboard' }"><el-icon><HomeFilled /></el-icon><span>工作台</span></router-link>
        <router-link to="/workflow/todo" :class="{ on: route.path.startsWith('/workflow') }"><el-icon><Finished /></el-icon><span>审批</span></router-link>
        <router-link to="/chat" :class="{ on: route.path === '/chat' }"><el-icon><ChatDotRound /></el-icon><span>聊天</span></router-link>
        <router-link to="/messages" :class="{ on: route.path === '/messages' }"><el-badge :value="unread" :hidden="unread === 0" :max="99"><el-icon><Bell /></el-icon></el-badge><span>通知</span></router-link>
        <a @click="mobileOpen = true"><el-icon><Menu /></el-icon><span>菜单</span></a>
      </nav>
    </section>

    <el-dialog v-model="infoVisible" title="首次登录：请完善个人信息" width="680px" append-to-body :close-on-click-modal="false" :close-on-press-escape="false" :show-close="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 14px" title="这些信息用于账号安全与联系，请如实填写；家庭住址等敏感信息之后只会打码显示，查看需要验证密码。" />
      <ProfileExtForm :model-value="infoForm" />
      <template #footer><el-button type="primary" :loading="infoSaving" @click="saveInfo">保存并进入系统</el-button></template>
    </el-dialog>

    <el-dialog :close-on-click-modal="false" v-model="pwdVisible" :title="t('修改密码')" width="400px" append-to-body>
      <el-form :model="pwd" label-position="top">
        <el-form-item :label="t('原密码')"><el-input v-model="pwd.oldPassword" type="password" show-password autocomplete="current-password" /></el-form-item>
        <el-form-item :label="t('新密码（至少 8 位）')"><el-input v-model="pwd.newPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdVisible = false">{{ t('取消') }}</el-button>
        <el-button type="primary" :loading="pwdLoading" @click="changePwd">{{ t('确认修改') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { reactive, ref, watch, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Moon, Sunny } from '@element-plus/icons-vue'
import { useAuth } from '../stores/auth'
import http from '../api/http'
import LangSelect from '../components/LangSelect.vue'
import BlobAvatar from '../components/chat/BlobAvatar.vue'
import ProfileExtForm from '../components/ProfileExtForm.vue'
import { t } from '../utils/i18n'
import BrandLogo from '../components/BrandLogo.vue'
import { brand } from '../stores/brand'
import { startRealtime, stopRealtime, subscribe } from '../utils/realtime'
import { home, loadHome } from '../utils/homeData'
import { lite, setLite } from '../utils/lite'
import { cards, setCards } from '../utils/mobileTable'
import { density, setDensity, OPTIONS as DENSITY_OPTS } from '../utils/density'
import { theme, PRESETS, setTheme, loadRemote } from '../utils/theme'
import { BIZ_MENU } from '../utils/navCatalog'

const auth = useAuth()
const router = useRouter()
const route = useRoute()
const collapsed = ref(window.innerWidth < 1100)
const isMobile = ref(window.innerWidth <= 760)
const mobileOpen = ref(false)
const showTabbar = computed(() => !/^\/nexus\/edit/.test(route.path))
const mini = computed(() => collapsed.value && !isMobile.value)
function toggleSide() { if (isMobile.value) mobileOpen.value = !mobileOpen.value; else collapsed.value = !collapsed.value }
function onResize() { isMobile.value = window.innerWidth <= 760; if (!isMobile.value) mobileOpen.value = false }
onMounted(() => window.addEventListener('resize', onResize))
onBeforeUnmount(() => window.removeEventListener('resize', onResize))
watch(() => route.path, () => { mobileOpen.value = false })
const dark = ref(theme.mode === 'dark')
const pwdVisible = ref(false)
// 首次登录：没填过个人信息就必须先填完
const infoVisible = ref(false), infoSaving = ref(false)
const infoForm = reactive({ countryCode: 'CN', countryName: '中国', province: '', city: '', county: '', address: '', nativePlace: '' })
async function saveInfo() {
  infoSaving.value = true
  try {
    await http.put('/profile/ext', infoForm)
    auth.user.profileDone = true
    localStorage.setItem('user', JSON.stringify(auth.user))
    infoVisible.value = false
    ElMessage.success('个人信息已保存')
  } finally { infoSaving.value = false }
}
const pwdLoading = ref(false)
const pwd = reactive({ oldPassword: '', newPassword: '' })

function applyTheme() { setTheme(dark.value ? PRESETS[1] : PRESETS[0]) }
watch(() => theme.mode, (m) => { dark.value = m === 'dark' })
const todoCount = ref(0)
const DOC_PATH = { ORDER: '/buyer/orders', RETURN: '/buyer/returns', STATEMENT: '/buyer/statements' }
const badges = ref({})
// 二级菜单显示自己的待办数，一级菜单显示其下所有二级菜单之和
const actBadges = ref({})
const actTotal = ref(0)
const bc = (p) => (badges.value[p] || 0) + (actBadges.value[p] || 0)
const any = (ps) => ps.some((p) => auth.canItem(p, bc(p) > 0))
const gs = (ps) => ps.reduce((a, p) => a + bc(p), 0)
const unread = ref(0)
// 业务菜单按角色分组，数据来自 navCatalog.BIZ_MENU；没有权限或没有可见子项的分组不显示
const REPORTS_READY = false
const bizGroups = computed(() => BIZ_MENU.map((g) => ({ ...g, items: g.items.filter((i) => auth.canItem(i.path, bc(i.path) > 0)) })).filter((g) => g.items.length))
const chatUnread = ref(0)
const mailUnread = ref(0)
let timer = null
async function loadTodo(force) {
  // 一个请求取完所有红点数据；后端每一项单独容错，某项失败（比如某岗位没有人事权限）为 null，不影响其他红点
  await loadHome(force === true)
  const cnt = home.todoCount, bd = home.todoBreakdown, acts = home.actions, un = home.unread, ch = home.chat, ml = home.mail
  if (cnt) todoCount.value = cnt.count || 0
  if (bd) { const bm = {}; for (const [k, n] of Object.entries(bd)) if (DOC_PATH[k]) bm[DOC_PATH[k]] = (bm[DOC_PATH[k]] || 0) + n; badges.value = bm }
  if (acts) {   // 「待我办理」：审批之外要本人动手的单据，也算进对应菜单的红点
    const am = {}; for (const r of acts) if (r.route) am[r.route] = (am[r.route] || 0) + 1
    actBadges.value = am; actTotal.value = acts.length
  }
  if (un != null) unread.value = un.count ?? un
  if (ch) chatUnread.value = ch.count ?? 0
  if (ml) mailUnread.value = ml.count ?? 0
}
const printTime = ref('')
function printPage() { window.print() }
function onView(c) { if (c === 'lite') setLite(!lite.value); else if (c === 'print') printPage(); else if (c.startsWith('d:')) setDensity(c.slice(2)) }
/** 面包屑的上一级：菜单里这个页面属于哪一组 */
const STATIC_GROUPS = [['/cloud', '协同办公'], ['/nexus', '协同办公'], ['/mail', '协同办公'], ['/chat', '协同办公'], ['/notice', '协同办公'], ['/reports', '数据中心'], ['/data-center', '数据中心'], ['/settings', '系统设置'], ['/system', '系统管理']]
const crumbGroup = computed(() => {
  const p = route.path
  for (const g of BIZ_MENU) if (g.items.some((i) => i.path === p)) return g.title
  return STATIC_GROUPS.find(([k]) => p === k || p.startsWith(k + '/'))?.[1] || ''
})
// 打印前：记录时间；若当前开着弹窗（单据详情等），只打印弹窗内容
function beforePrint() {
  printTime.value = new Date().toLocaleString('zh-CN', { hour12: false })
  const dlg = [...document.querySelectorAll('.el-overlay-dialog')].some((d) => d.offsetParent !== null && getComputedStyle(d).display !== 'none')
  document.documentElement.classList.toggle('print-dlg', dlg)
}
function afterPrint() { document.documentElement.classList.remove('print-dlg') }
function onChatUnread(e) { chatUnread.value = e.detail ?? 0 }
onMounted(() => {
  if (auth.user && auth.user.profileDone === false) infoVisible.value = true
  window.addEventListener('scm-chat-unread', onChatUnread)
  window.addEventListener('beforeprint', beforePrint); window.addEventListener('afterprint', afterPrint)
  window.addEventListener('scm-mail-refresh', () => loadTodo(true))
  loadRemote()
  loadTodo()
  timer = setInterval(() => { if (!document.hidden) loadTodo() }, 30000)
  startRealtime()
  unsubRt = subscribe(() => { clearTimeout(rtDebounce); rtDebounce = setTimeout(() => loadTodo(true), 500) })
})
let unsubRt = null, rtDebounce = null
onBeforeUnmount(() => { clearInterval(timer); clearTimeout(rtDebounce); if (unsubRt) unsubRt(); stopRealtime(); window.removeEventListener('scm-chat-unread', onChatUnread); window.removeEventListener('beforeprint', beforePrint); window.removeEventListener('afterprint', afterPrint); window.removeEventListener('scm-mail-refresh', loadTodo) })

async function onCommand(c) {
  if (c === 'profile') {
    router.push('/profile')
  } else if (c === 'profile-edit') {
    router.push({ path: '/profile', query: { tab: 'edit' } })
  } else if (c === 'pwd') {
    pwd.oldPassword = ''
    pwd.newPassword = ''
    pwdVisible.value = true
  } else if (c === 'out') {
    await ElMessageBox.confirm('确定退出登录吗？', '退出登录', { type: 'warning' })
    auth.logout()
    router.replace('/login')
  }
}

async function changePwd() {
  if (!pwd.oldPassword || !pwd.newPassword) return ElMessage.warning('请填写完整')
  pwdLoading.value = true
  try {
    await http.post('/auth/password', pwd)
    ElMessage.success('密码已修改，下次登录请使用新密码')
    pwdVisible.value = false
  } finally {
    pwdLoading.value = false
  }
}
</script>

<style scoped>
.shell { display: flex; height: 100%; padding: 14px; gap: 14px; }
.side { width: 220px; flex-shrink: 0; padding: 12px 8px; transition: width .3s var(--ease); overflow: hidden; display: flex; flex-direction: column; min-height: 0; }
.side.collapsed { width: 76px; }
.brand { flex-shrink: 0; display: flex; align-items: center; gap: 10px; padding: 8px 10px 16px; cursor: pointer; }
.brand.mini { justify-content: center; padding: 8px 0 16px; }
.bt { min-width: 0; line-height: 1.2; }
.bt b { display: block; font-size: 18px; font-weight: 700; letter-spacing: 2px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; color: var(--text); }
.bt small { font-size: 12px; letter-spacing: 3px; color: var(--text-2); }
.menu { border: none; flex: 1; min-height: 0; overflow-y: auto; overflow-x: hidden; scrollbar-width: thin; scrollbar-color: rgba(127, 127, 127, .35) transparent; }
.menu::-webkit-scrollbar { width: 6px; }
.menu::-webkit-scrollbar-thumb { background: rgba(127, 127, 127, .35); border-radius: 3px; }
.todo-badge { margin-left: 8px; display: inline-flex; align-items: center; vertical-align: middle; line-height: 1; }
/* 菜单里的角标没有包裹内容，默认的绝对定位会让它歪到右下角，这里改成与文字同一行的小圆标 */
.todo-badge :deep(.el-badge__content) { position: static; transform: none; height: 18px; line-height: 18px; min-width: 18px; padding: 0 5px; border: none; font-size: 12px; }
.menu :deep(.el-menu-item), .menu :deep(.el-sub-menu__title) { border-radius: 12px; margin: 2px 4px; height: 44px; }
/* 收起侧边栏时：文字被折叠，行内角标会被裁掉一半，改成贴在图标右上角的小圆标 */
.side.collapsed .menu :deep(.el-menu-item), .side.collapsed .menu :deep(.el-sub-menu__title) { position: relative; overflow: visible; }
.side.collapsed .todo-badge { position: absolute; top: 3px; right: 9px; margin: 0; z-index: 3; pointer-events: none; }
.side.collapsed .todo-badge :deep(.el-badge__content) { height: 16px; line-height: 16px; min-width: 16px; padding: 0 4px; font-size: 12px; box-shadow: 0 0 0 2px var(--el-bg-color, #fff); }
.menu :deep(.el-menu-item.is-active) { background: rgba(59, 130, 246, .16); color: var(--brand); font-weight: 600; }
.main { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 14px; }
.top { display: flex; justify-content: space-between; align-items: center; padding: 8px 18px; height: 56px; }
.left, .right { display: flex; align-items: center; gap: 12px; }
.crumb { font-weight: 600; }
.crumb-g { font-weight: 400; color: var(--text-2); }
.crumb-sep { margin: 0 8px; color: var(--text-2); font-weight: 400; }
.user { display: flex; align-items: center; gap: 8px; cursor: pointer; outline: none; }
.content { flex: 1; overflow: auto; padding: 4px 2px; }
@media (max-width: 760px) {
  .shell { padding: 6px; padding-top: max(6px, env(safe-area-inset-top)); padding-bottom: max(6px, env(safe-area-inset-bottom)); gap: 0; height: 100dvh; }
  .side.mobile { position: fixed; z-index: 3000; left: 0; top: 0; bottom: 0; width: 240px; border-radius: 0 16px 16px 0; transform: translateX(-105%); transition: transform .25s var(--ease); }
  .side.mobile.open { transform: none; }
  .scrim { position: fixed; inset: 0; z-index: 2999; background: rgba(0, 0, 0, .4); }
  .top { padding: 6px 10px; height: 50px; }
  .left, .right { gap: 6px; }
  .crumb { max-width: 36vw; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .main { gap: 8px; }
  .content { padding-bottom: 62px; }
  .tabbar { position: fixed; left: 8px; right: 8px; bottom: max(8px, env(safe-area-inset-bottom)); z-index: 2000; height: 54px; display: flex; justify-content: space-around; align-items: center; border-radius: 16px; }
  .tabbar a { flex: 1; display: flex; flex-direction: column; align-items: center; gap: 2px; font-size: 12px; color: var(--text, #666); text-decoration: none; cursor: pointer; }
  .tabbar a .el-icon { font-size: 20px; }
  .tabbar a.on { color: var(--brand); font-weight: 600; }
}
</style>
