<template>
  <div ref="root" class="login" @mousemove="onMouse">
    <ConsoleBox v-model="consoleOpen" />
    <div class="lang-corner">
      <button class="theme-btn" :title="isDark ? '切换到浅色' : '切换到深色'" @click="toggleTheme"><el-icon><component :is="isDark ? Sunny : Moon" /></el-icon></button>
      <LangSelect :remote="false" compact />
    </div>

    <div v-if="lg.on" class="bg"><i class="blob b1"></i><i class="blob b2"></i><i class="blob b3"></i><i class="vig"></i></div>
    <GlobeScene v-if="showGlobe && lg.on" />

    <!-- 地球两侧的装饰：只在宽屏显示，纯装饰，不影响登录 -->
    <!-- 全屏 HUD：四角取景框、边缘数据雨、顶部滚动信息条 -->
    <div v-if="lg.on" class="hud" aria-hidden="true">
      <i class="cn tl"></i><i class="cn tr"></i><i class="cn bl"></i><i class="cn br"></i>
      <div class="rain rl"><span v-for="(r, i) in RAIN" :key="'l' + i" :style="{ '--d': (i * 1.3) % 7 + 's', '--s': 9 + (i % 4) * 2 + 's' }">{{ r }}</span></div>
      <div class="rain rr"><span v-for="(r, i) in RAIN" :key="'r' + i" :style="{ '--d': (i * 1.7) % 7 + 's', '--s': 10 + (i % 3) * 2 + 's' }">{{ r }}</span></div>
      <div class="ticker"><div class="tt"><span v-for="n in 2" :key="n">需求发布 · 供应商报价 · 订单创建 · 接单确认 · 生产反馈 · 发货申请 · 仓储审核 · 物流跟踪 · 收货验收 · 退换货 · 对账结算 · 全链路可追溯 &nbsp;&nbsp;✦&nbsp;&nbsp;</span></div></div>
      <div class="grid-floor"></div>
    </div>
    <aside v-if="lg.on" class="side sl" aria-hidden="true">
      <div class="pn">
        <div class="pt"><i></i>LIVE · 链路吞吐</div>
        <div class="bars"><span v-for="n in 18" :key="n" :style="{ '--i': n, '--h': 22 + ((n * 37) % 61) + '%' }"></span></div>
        <div class="pk"><b>{{ tick.a }}</b><small>单据 / 小时</small></div>
      </div>
      <div class="pn">
        <div class="pt"><i></i>实时事件流</div>
        <ul class="log"><li v-for="(l, i) in LOGS" :key="i" :style="{ '--d': i * 0.9 + 's' }"><em>{{ l[0] }}</em>{{ l[1] }}</li></ul>
      </div>
      <div class="pn mini">
        <div class="pt"><i></i>三单匹配</div>
        <svg viewBox="0 0 200 40" class="spark"><path class="sp" d="M0 30 L20 24 L40 28 L60 14 L80 20 L100 8 L120 16 L140 6 L160 12 L180 4 L200 9" /></svg>
      </div>
      <div class="pn clocks">
        <div class="pt"><i></i>全球协同时区</div>
        <ul class="ck"><li v-for="z in ZONES" :key="z[0]"><span>{{ z[0] }}</span><b>{{ clock(z[1]) }}</b></li></ul>
      </div>
      <div class="pn tkr">
        <div class="pt"><i></i>链路吞吐</div>
        <div class="tk"><span v-for="n in 24" :key="n" :style="{ '--i': n }"></span></div>
        <div class="pk"><b>{{ tick.b }}</b><small>ms 平均响应</small></div>
      </div>
    </aside>
    <aside v-if="lg.on" class="side sr" aria-hidden="true">
      <div class="pn radar">
        <div class="pt"><i></i>全球节点雷达</div>
        <div class="rd"><span class="sw"></span><span class="rg r1"></span><span class="rg r2"></span><span class="rg r3"></span>
          <b v-for="d in DOTS" :key="d[0]" class="dt" :style="{ left: d[0] + '%', top: d[1] + '%', '--d': d[2] + 's' }"></b></div>
      </div>
      <div class="pn">
        <div class="pt"><i></i>系统状态</div>
        <ul class="stat"><li v-for="x in STATS" :key="x[0]"><span>{{ x[0] }}</span><div class="bar"><i :style="{ '--w': x[1] + '%' }"></i></div><b>{{ x[1] }}%</b></li></ul>
      </div>
      <div class="pn hexp">
        <div class="pt"><i></i>协同节点</div>
        <div class="hx"><span v-for="n in 14" :key="n" :style="{ '--d': (n * 0.23) % 2 + 's' }"></span></div>
      </div>
      <div class="pn gauges">
        <div class="pt"><i></i>单据流转</div>
        <div class="gg">
          <div v-for="g in GAUGES" :key="g[0]" class="g" :style="{ '--p': g[1], '--c': g[2] }"><svg viewBox="0 0 36 36"><circle cx="18" cy="18" r="15" class="gt" /><circle cx="18" cy="18" r="15" class="gv" pathLength="100" /></svg><b>{{ g[1] }}%</b><small>{{ g[0] }}</small></div>
        </div>
      </div>
      <div class="pn shield">
        <div class="pt"><i></i>安全态势</div>
        <div class="sh"><svg viewBox="0 0 60 70"><path class="shp" d="M30 4 L54 14 V34 C54 50 43 62 30 67 C17 62 6 50 6 34 V14 Z" /><path class="shk" d="M19 35 L27 43 L42 26" /></svg>
          <ul><li>登录审计 <b>开启</b></li><li>敏感字段 <b>加密</b></li><li>操作日志 <b>留痕</b></li></ul></div>
      </div>
    </aside>
    <main class="stage">
      <header class="head">
        <p class="kicker ch-in" style="--d: .55s"><BrandLogo :size="22" /> {{ brand.name || '澄链' }} · SUPPLY·FLOW 供应链协同管理系统</p>
        <h1>
          <span class="ln"><span v-for="(c, i) in L1" :key="'a' + i" class="ch" :style="{ '--i': i }">{{ c }}</span></span>
          <span class="ln"><span v-for="(c, i) in L2" :key="'b' + i" class="ch" :style="{ '--i': L1.length + i }">{{ c }}</span><em><span v-for="(c, i) in L3" :key="'c' + i" class="ch" :style="{ '--i': L1.length + L2.length + i }">{{ c }}</span></em></span>
        </h1>
        <p class="sub ch-in" style="--d: 1.3s">一张单据从需求计划走到收款入账，每一步谁负责、谁审批、卡在哪里，都看得见、查得到。</p>
      </header>

      <div class="tilt">
    <div class="card" :class="{ shake }">
      <div class="logo" @click="logoTap"><BrandLogo :size="34" /><div><b>{{ brand.name || '澄链' }}</b><small>SUPPLY·FLOW</small></div></div>

      <!-- 第一步：账号密码 -->
      <template v-if="step === 'pwd'">
        <p class="hello">{{ t('欢迎回来，登录后开始今天的工作') }}</p>
        <el-alert v-if="notice" :title="notice" type="warning" show-icon :closable="false" style="margin-bottom:14px" />
        <el-form @submit.prevent="submit">
          <el-form-item>
            <el-input v-model="form.username" size="large" :placeholder="t('个人ID、工号、手机号或身份证号')" :aria-label="t('账号')" autocomplete="username" clearable :prefix-icon="User" />
          </el-form-item>
          <el-form-item>
            <el-input v-model="form.password" size="large" type="password" show-password :placeholder="t('密码')" :aria-label="t('密码')" autocomplete="current-password"
                      :prefix-icon="Lock" @keyup.enter="submit" />
          </el-form-item>
          <div v-if="error" class="err">{{ error }}</div>
          <el-checkbox v-model="remember">{{ t('记住账号') }}</el-checkbox>
          <el-checkbox v-model="stay" :title="t('仅在自己的设备上勾选；管理员等高权限账号不适用')">{{ t('7 天内免登录') }}</el-checkbox>
          <el-button type="primary" size="large" class="btn" :loading="loading" @click="submit">{{ t('登 录') }}</el-button>
          <div class="forgot">{{ t('忘记密码？请联系系统管理员重置') }}</div>
        </el-form>

        <div v-if="demo.enabled && demo.accounts.length" class="demo">
          <a href="#" @click.prevent="showDemo = !showDemo">{{ showDemo ? t('收起演示账号') : t('使用演示账号体验') }}</a>
          <div v-if="showDemo" class="demo-list">
            <div class="tip">演示账号统一密码：<b>{{ demo.password }}</b>（点击即可填入）</div>
            <el-tag v-for="a in demo.accounts" :key="a.username" class="chip" effect="plain" @click="fillDemo(a)">{{ a.roleName }}</el-tag>
          </div>
        </div>
      </template>

      <!-- 离职手续已办结 -->
      <template v-else-if="step === 'left'">
        <div class="left">
          <div class="left-ic">{{ gone ? '✓' : '✦' }}</div>
          <p class="left-msg">{{ gone ? (isDismiss ? '您的账户已注销，所有权限已收回。' : '您的账户已注销，感谢这段同行的时光。愿您前程似锦，新程顺遂。') : (LEFT_MESSAGES[info?.type] || LEFT_MESSAGES.RESIGN) }}</p>
          <div v-if="!gone && info" class="left-info"><b>{{ info.realName }}</b><span>{{ info.deptName || '—' }} · 在职 {{ info.tenure }}</span></div>
          <div v-if="!gone" class="left-warn">
            <b>下载前请注意</b>
            <ul><li v-for="n in LEFT_NOTICES" :key="n">{{ n }}</li></ul>
            <el-checkbox v-model="ack">我已阅读并知晓上述内容</el-checkbox>
          </div>
          <el-button v-if="!gone" type="primary" size="large" class="btn" :loading="loading" :disabled="!ack" @click="downloadForm">下载{{ isDismiss ? '辞退表' : '离职纪念表' }}（Word）并注销账户</el-button>
          <el-button v-else size="large" class="btn" @click="gone = false; reset()">返回登录</el-button>
          <div v-if="error" class="err">{{ error }}</div>
        </div>
      </template>

      <!-- 2FA 绑定 -->
      <template v-else-if="step === 'setup'">
        <p class="hello">{{ otp.canSkip ? '建议绑定两步验证（2FA）让账号更安全，也可以先跳过，之后登录时仍会提示' : '你的账号需要开启两步验证（2FA），请先绑定验证器' }}</p>
        <ol class="how">
          <li>手机安装任意验证器 App（Microsoft Authenticator、Google Authenticator、阿里云/腾讯身份验证器等），验证过程完全离线。</li>
          <li>用 App 扫描下方二维码，或手动输入密钥。</li>
          <li>输入 App 显示的 6 位数字完成绑定。</li>
        </ol>
        <div class="qr"><img v-if="qr" :src="qr" alt="2FA 二维码" /></div>
        <div class="secret">密钥：<code>{{ otp.secret }}</code></div>
        <el-input v-model="code" size="large" maxlength="6" placeholder="6 位验证码" aria-label="6 位验证码" autocomplete="one-time-code" inputmode="numeric" class="otp" @keyup.enter="verify" />
        <div v-if="error" class="err">{{ error }}</div>
        <el-button type="primary" size="large" class="btn" :loading="loading" @click="verify">验证并登录</el-button>
        <el-button v-if="otp.canSkip" size="large" class="btn" :loading="loading" @click="skip">暂不绑定，直接进入系统</el-button>
        <a href="#" class="back" @click.prevent="reset">返回</a>
      </template>

      <!-- 2FA 验证 -->
      <template v-else>
        <p class="hello">请输入验证器 App 中显示的 6 位安全码；手机不在身边时，可输入一个备用恢复码（每个只能用一次）</p>
        <el-input v-model="code" size="large" maxlength="11" placeholder="6 位验证码 / 备用恢复码" class="otp" autofocus @keyup.enter="verify" />
        <div v-if="error" class="err">{{ error }}</div>
        <el-button type="primary" size="large" class="btn" :loading="loading" @click="verify">验证并登录</el-button>
        <a href="#" class="back" @click.prevent="reset">返回</a>
      </template>
    </div>

    <!-- 首次登录强制改密 -->
    <el-dialog v-model="pwdVisible" title="首次登录，请先修改初始密码" width="420px" :close-on-click-modal="false" :close-on-press-escape="false" :show-close="false" append-to-body>
      <el-form label-position="top">
        <el-form-item label="当前密码（初始密码）"><el-input v-model="pwd.oldPassword" type="password" show-password autocomplete="current-password" /></el-form-item>
        <el-form-item label="新密码（至少 8 位，含字母和数字）"><el-input v-model="pwd.newPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item label="确认新密码"><el-input v-model="pwd.confirm" type="password" show-password autocomplete="new-password" @keyup.enter="changePwd" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="cancelPwd">退出登录</el-button>
        <el-button type="primary" :loading="pwdLoading" @click="changePwd">修改并进入系统</el-button>
      </template>
    </el-dialog>
      </div>
      <ul v-if="lg.on" class="chips">
        <li v-for="(f, i) in FEATS" :key="f.t" class="chip-f" :style="{ '--d': 2.6 + i * .12 + 's' }" :title="f.d"><el-icon><component :is="f.i" /></el-icon>{{ f.t }}</li>
      </ul>
    </main>
    <div v-if="lg.on" class="curtain"></div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import QRCode from 'qrcode'
import { User, Lock, Sunny, Moon } from '@element-plus/icons-vue'
import http from '../api/http'
import ConsoleBox from '../components/ConsoleBox.vue'
import LangSelect from '../components/LangSelect.vue'
import { t } from '../utils/i18n'
import BrandLogo from '../components/BrandLogo.vue'
import { defineAsyncComponent } from 'vue'
const GlobeScene = defineAsyncComponent(() => import('../components/GlobeScene.vue'))
const showGlobe = window.innerWidth > 760
import { theme, PRESETS, setTheme } from '../utils/theme'
import { brand } from '../stores/brand'
import { lg } from '../utils/liquidGlass'
import { Connection, Stamp, DataBoard, ChatDotRound } from '@element-plus/icons-vue'
import { buildLeaveDoc, leaveDocName, LEFT_MESSAGES, LEFT_NOTICES } from '../utils/leaveForm'
import { useAuth } from '../stores/auth'

const router = useRouter()
const auth = useAuth()
const form = reactive({ username: localStorage.getItem('remember_user') || '', password: '' })
const remember = ref(!!localStorage.getItem('remember_user'))
const stay = ref(localStorage.getItem('stay_login') === '1')
const loading = ref(false)
const error = ref('')
const shake = ref(false)
const step = ref('pwd')
const otp = reactive({ ticket: '', secret: '', canSkip: false })
const qr = ref('')
const code = ref('')
const notice = ref('')
const demo = reactive({ enabled: false, password: '', accounts: [] })
const showDemo = ref(false)
const pwdVisible = ref(false)
const pwdLoading = ref(false)
const pwd = reactive({ oldPassword: '', newPassword: '', confirm: '' })

const consoleOpen = ref(false)
// 手机没有键盘：连续快速点击登录框上的 Logo 7 次（3 秒内）也能打开命令提示框
let taps = []
function logoTap() {
  const now = Date.now()
  taps = taps.filter((t) => now - t < 3000); taps.push(now)
  if (taps.length >= 7) { taps = []; consoleOpen.value = true }
}
function onHotkey(e) {
  // Ctrl+Shift+F10：管理员维护命令提示框（忘记管理员密码时的后门）
  if (e.ctrlKey && e.shiftKey && e.key === 'F10') { e.preventDefault(); consoleOpen.value = true }
}
onBeforeUnmount(() => window.removeEventListener('keydown', onHotkey))
onMounted(async () => {
  window.addEventListener('keydown', onHotkey)
  notice.value = sessionStorage.getItem('login_notice') || ''
  sessionStorage.removeItem('login_notice')
  try { Object.assign(demo, await http.get('/auth/demo-accounts')) } catch { /* 演示账号列表获取失败不影响登录 */ }
})

function errMsg(e) { return e?.response?.data?.message || e?.message || '登录失败，请检查网络后重试' }
function fail(msg) {
  error.value = msg
  shake.value = true
  setTimeout(() => (shake.value = false), 450)
}
function fillDemo(a) { form.username = a.username; form.password = demo.password }
function reset() { step.value = 'pwd'; code.value = ''; error.value = ''; form.password = '' }

async function done() {
  if (remember.value) localStorage.setItem('remember_user', form.username)
  else localStorage.removeItem('remember_user')
  if (auth.user?.mustChangePwd) { pwd.oldPassword = ''; pwd.newPassword = ''; pwd.confirm = ''; pwdVisible.value = true; return }
  router.replace('/')
}

async function submit() {
  error.value = ''
  if (!form.username) return fail('请填写个人ID / 工号 / 手机号 / 身份证号')
  if (!form.password) return fail('请填写密码')
  localStorage.setItem('stay_login', stay.value ? '1' : '0')   // 须在登录成功前写入，auth.accept 据此决定是否保存刷新令牌
  loading.value = true
  try {
    const d = await auth.login(form.username.trim(), form.password)
    if (d.step === 'OK') return await done()
    if (d.step === 'LEFT') return await showLeft(d.ticket)
    otp.ticket = d.ticket
    code.value = ''
    if (d.step === '2FA_SETUP') {
      otp.secret = d.secret
      otp.canSkip = !!d.canSkip
      qr.value = await QRCode.toDataURL(d.otpauth, { width: 200, margin: 1 })
      step.value = 'setup'
    } else step.value = 'otp'
  } catch (e) {
    fail(errMsg(e))
  } finally {
    loading.value = false
  }
}

async function skip() {
  error.value = ''
  loading.value = true
  try {
    const d = await auth.skip2fa(otp.ticket)
    if (d.step === 'LEFT') return await showLeft(d.ticket)
    await done()
  } catch (e) {
    const m = errMsg(e)
    fail(m)
    if (m.includes('重新输入密码')) reset()
  } finally {
    loading.value = false
  }
}

async function verify() {
  error.value = ''
  if (!/^\d{6}$/.test(code.value) && !/^[A-Za-z0-9]{5}-?[A-Za-z0-9]{5}$/.test(code.value.trim())) return fail('请输入 6 位验证码，或一个备用恢复码')
  loading.value = true
  try {
    const d = await auth.verify2fa(otp.ticket, code.value)
    if (d.step === 'LEFT') return await showLeft(d.ticket)
    await done()
  } catch (e) {
    const m = errMsg(e)
    fail(m)
    if (m.includes('重新输入密码')) reset()
  } finally {
    loading.value = false
  }
}

const gone = ref(false)
const L1 = [...'把采购、供应商、仓储、物流与对账'], L2 = [...'放进'], L3 = [...'同一条数据链']
const root = ref(null)
const isDark = computed(() => theme.mode === 'dark')
function toggleTheme() { setTheme(PRESETS[isDark.value ? 0 : 1], false) }
function onMouse(e) {
  const r = root.value; if (!r) return
  r.style.setProperty('--mx', ((e.clientX / window.innerWidth - 0.5) * 2).toFixed(3))
  r.style.setProperty('--my', ((e.clientY / window.innerHeight - 0.5) * 2).toFixed(3))
}
const LOGS = [['10:02', '采购需求已发布 → 供应商报价'], ['10:03', '采购订单已创建 → 供应商接单'], ['10:05', '生产反馈 → 发货申请'], ['10:08', '仓储审核通过 → 物流单已生成'], ['10:11', '货物到达 → 收货确认'], ['10:14', '采购方验收 合格 → 入库'], ['10:17', '对账单已生成 → 供应商确认']]
const DOTS = [[30, 36, 0.2], [62, 28, 1.1], [48, 58, 0.7], [72, 64, 1.6], [24, 68, 2.1], [56, 42, 0.4]]
const STATS = [['审批引擎', 98], ['库存同步', 94], ['物流跟踪', 99], ['消息通道', 96]]
const RAIN = ['0x7F3A 01 DEMAND→QUOTE', '10110 ORDER.CONFIRMED', 'SHIP ✓ 0xA1', 'TRACK 11010', 'ARRIVE→SIGN 0x9C', 'STMT 0110', 'ACCEPT 0xE2', 'SETTLED 1011']
const GAUGES = [['采购', 86, '#60a5fa'], ['仓储', 94, '#34d399'], ['物流', 72, '#f472b6']]
const ZONES = [['呼和浩特', 8], ['法兰克福', 1], ['纽约', -5], ['悉尼', 11]]
const nowT = ref(Date.now())
const clock = (z) => { const d = new Date(nowT.value + new Date().getTimezoneOffset() * 60000 + z * 3600000); return String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0') + ':' + String(d.getSeconds()).padStart(2, '0') }
const tick = reactive({ a: 1286, b: 42 })
let tk = null, ck = null
onMounted(() => { tk = setInterval(() => { tick.a = 1200 + Math.floor(Math.random() * 180); tick.b = 30 + Math.floor(Math.random() * 25) }, 2200); ck = setInterval(() => { nowT.value = Date.now() }, 1000) })
onBeforeUnmount(() => { clearInterval(tk); clearInterval(ck) })
const FEATS = [
  { i: Connection, t: '全链路协同', d: '数据一次录入，需求、报价、订单、发货、物流、验收、对账自动衔接。' },
  { i: Stamp, t: '审批与权限', d: '多级审批流、角色与部门权限、操作日志全程留痕，责任清楚。' },
  { i: DataBoard, t: '实时看板', d: '主链路看板和待办角标，卡点单据一目了然，变更秒级同步。' },
  { i: ChatDotRound, t: '协同办公', d: '站内信、群组聊天、云盘和在线文档，沟通办事不出系统。' }
]
const ack = ref(false)
const isDismiss = computed(() => info.value?.type === 'DISMISS')
const info = ref(null)
let leftTicket = ''
async function showLeft(ticket) {
  leftTicket = ticket
  info.value = await http.get('/auth/left/info', { params: { ticket } })
  gone.value = false; ack.value = false
  step.value = 'left'
}
async function downloadForm() {
  loading.value = true; error.value = ''
  try {
    const blob = await buildLeaveDoc(info.value)
    const a = document.createElement('a')
    a.href = URL.createObjectURL(blob)
    a.download = leaveDocName(info.value)
    document.body.appendChild(a); a.click(); a.remove()
    setTimeout(() => URL.revokeObjectURL(a.href), 4000)
    // 文件已交给浏览器下载，再注销账户
    await http.post('/auth/left/confirm', { ticket: leftTicket })
    gone.value = true
  } catch (e) { error.value = errMsg(e) } finally { loading.value = false }
}

async function changePwd() {
  if (!pwd.oldPassword || !pwd.newPassword) return ElMessage.warning('请填写完整')
  if (pwd.newPassword !== pwd.confirm) return ElMessage.warning('两次输入的新密码不一致')
  pwdLoading.value = true
  try {
    await http.post('/auth/password', { oldPassword: pwd.oldPassword, newPassword: pwd.newPassword })
    auth.setToken(auth.token, { mustChangePwd: false })
    pwdVisible.value = false
    ElMessage.success('密码已修改')
    router.replace('/')
  } finally { pwdLoading.value = false }
}
function cancelPwd() { pwdVisible.value = false; auth.logout(); reset() }
</script>

<style>
.left { text-align: center; padding: 6px 4px 2px; }
.left-ic { width: 56px; height: 56px; margin: 0 auto 14px; border-radius: 50%; display: grid; place-items: center; font-size: 26px; color: #fff; background: linear-gradient(135deg, var(--brand), var(--brand-2)); }
.left-msg { line-height: 1.9; color: var(--text-1); margin: 0 0 14px; }
.left-info { margin-bottom: 16px; }
.left-warn { text-align: left; background: var(--el-color-warning-light-9); border: 1px solid var(--el-color-warning-light-5); border-radius: 10px; padding: 12px 14px; margin-bottom: 16px; font-size: 13px; line-height: 1.7; }
.left-warn ul { margin: 6px 0 10px; padding-left: 18px; }
.left-info b { display: block; font-size: 18px; }
.left-info span { color: var(--text-2); font-size: 13px; }
.lang-corner { position: fixed; top: 16px; right: 20px; z-index: 10; }
</style>
<style scoped>
/* ===== 登录页：整屏是一个场景（地球 + 弧线 + 数据链），登录卡浮在场景中央；跟随站点深/浅主题 ===== */
.login { --mx: 0; --my: 0; --lg-title: #fff; --lg-sub: rgba(225, 233, 255, .78); --lg-curtain: #02050f;
  position: relative; height: 100%; overflow: auto; color: #e8edff; background: #050a1a; isolation: isolate; }
html:not(.dark) .login { --lg-title: #0f1f4d; --lg-sub: rgba(15, 31, 77, .68); --lg-curtain: #f3f7ff; color: #0f172a; background: #eaf2ff; }
.bg { position: fixed; inset: 0; z-index: 0; overflow: hidden; background: radial-gradient(120% 90% at 50% 100%, #0f1f4d 0%, #070e26 55%, #040815 100%); }
html:not(.dark) .bg { background: radial-gradient(120% 90% at 50% 0%, #ffffff 0%, #eaf2ff 48%, #d5e5ff 100%); }
.blob { position: absolute; border-radius: 50%; filter: blur(90px); opacity: .5; will-change: transform; }
.b1 { width: 46vw; height: 46vw; left: -10vw; top: -14vw; background: #2b5cff; animation: drift1 22s ease-in-out infinite alternate; }
.b2 { width: 40vw; height: 40vw; right: -8vw; top: 10vh; background: #7c3aed; opacity: .38; animation: drift2 26s ease-in-out infinite alternate; }
.b3 { width: 34vw; height: 34vw; left: 30vw; bottom: -16vw; background: #06b6d4; opacity: .28; animation: drift1 30s ease-in-out infinite alternate-reverse; }
html:not(.dark) .b1 { background: #8fb4ff; opacity: .5; } html:not(.dark) .b2 { background: #cdb4ff; opacity: .45; } html:not(.dark) .b3 { background: #9be7ff; opacity: .45; }
@keyframes drift1 { to { transform: translate(8vw, 6vh) scale(1.15); } }
@keyframes drift2 { to { transform: translate(-7vw, 8vh) scale(1.1); } }
.vig { position: absolute; inset: 0; background: radial-gradient(90% 80% at 50% 45%, transparent 40%, rgba(2, 5, 16, .72) 100%); }
html:not(.dark) .vig { background: radial-gradient(90% 80% at 50% 45%, transparent 55%, rgba(150, 185, 255, .35) 100%); }

.lang-corner { position: fixed; top: 16px; right: 20px; z-index: 20; display: flex; align-items: center; gap: 10px; }
.theme-btn { width: 38px; height: 38px; border-radius: 50%; border: 1px solid rgba(255, 255, 255, .18); background: rgba(255, 255, 255, .08); color: #e8edff; cursor: pointer; display: grid; place-items: center; font-size: 18px;
  -webkit-backdrop-filter: blur(10px); backdrop-filter: blur(10px); transition: transform .25s, background .25s; }
.theme-btn:hover { transform: rotate(25deg) scale(1.08); background: rgba(255, 255, 255, .16); }
html:not(.dark) .theme-btn { color: #1e3a8a; background: rgba(255, 255, 255, .7); border-color: rgba(37, 99, 235, .2); }

.stage { position: relative; z-index: 5; min-height: 100%; display: flex; flex-direction: column; align-items: center; justify-content: center; padding: 28px 20px min(120px, 14vh); }
.head { position: relative; text-align: center; margin-bottom: 22px; max-width: 1000px; }
/* 标题后面垫一层柔和的暗（浅色模式是亮）光晕，保证文字压在地球上也清楚 */
.head::before { content: ''; position: absolute; inset: -30px -90px -20px; z-index: -1; pointer-events: none; border-radius: 50%;
  background: radial-gradient(closest-side, rgba(4, 9, 26, .72), rgba(4, 9, 26, .35) 60%, transparent); }
html:not(.dark) .head::before { background: radial-gradient(closest-side, rgba(255, 255, 255, .82), rgba(255, 255, 255, .45) 60%, transparent); }
.kicker { display: inline-flex; align-items: center; gap: 8px; margin: 0 0 14px; padding: 6px 14px; font-size: 12.5px; letter-spacing: 2px; color: #b9ccff; border: 1px solid rgba(255, 255, 255, .14); border-radius: 999px; background: rgba(255, 255, 255, .05); -webkit-backdrop-filter: blur(10px); backdrop-filter: blur(10px); }
html:not(.dark) .kicker { color: #2a4aa6; border-color: rgba(37, 99, 235, .22); background: rgba(255, 255, 255, .6); }
h1 { font-size: clamp(24px, 3vw, 42px); line-height: 1.4; margin: 0 0 12px; font-weight: 700; color: var(--lg-title); letter-spacing: 1px; text-shadow: 0 4px 30px rgba(59, 130, 246, .45); }
html:not(.dark) h1 { text-shadow: 0 2px 22px rgba(255, 255, 255, .9); }
.ln { display: block; white-space: nowrap; }
@media (max-width: 760px) { .ln { white-space: normal; } }
.ch { display: inline-block; opacity: 0; transform: translateY(70%) rotateX(-70deg); filter: blur(8px); transform-origin: 50% 100%;
  animation: chIn .7s cubic-bezier(.2, .8, .2, 1) both; animation-delay: calc(.75s + var(--i) * .045s); }
@keyframes chIn { to { opacity: 1; transform: none; filter: blur(0); } }
h1 em { font-style: normal; }
h1 em .ch { background: linear-gradient(90deg, #7fb0ff, #b6a6ff, #5eead4, #7fb0ff); background-size: 300% 100%; -webkit-background-clip: text; background-clip: text; color: transparent; animation: chIn .7s cubic-bezier(.2, .8, .2, 1) both, shine 6s linear infinite; animation-delay: calc(.75s + var(--i) * .045s), 0s; }
html:not(.dark) h1 em .ch { background-image: linear-gradient(90deg, #2563eb, #7c3aed, #0891b2, #2563eb); background-size: 300% 100%; }
@keyframes shine { to { background-position: -300% 0; } }
.sub { margin: 0; font-size: 15px; line-height: 1.8; color: var(--lg-sub); }
.ch-in { opacity: 0; animation: chFade .8s ease both; animation-delay: var(--d, 0s); }
@keyframes chFade { from { opacity: 0; transform: translateY(14px); } to { opacity: 1; transform: none; } }

/* 卡片：磨砂玻璃，边框有光带环绕，从模糊中慢慢浮现 */
.tilt { transform: perspective(1000px) rotateY(calc(var(--mx) * 4deg)) rotateX(calc(var(--my) * -3deg)); transition: transform .25s ease-out; transform-style: preserve-3d; }
@property --ang { syntax: '<angle>'; initial-value: 0deg; inherits: false; }
.card { position: relative; width: 410px; max-width: calc(100vw - 32px); padding: 34px 32px 28px; border-radius: 24px;
  -webkit-backdrop-filter: blur(26px) saturate(170%); backdrop-filter: blur(26px) saturate(170%); animation: cardIn 1.6s cubic-bezier(.2, .8, .2, 1) both 2.1s; }
html.dark .card { --text: #fff; --text-1: #e8edff; --text-2: rgba(225, 233, 255, .66);
  --el-text-color-primary: #fff; --el-text-color-regular: #dbe4ff; --el-text-color-placeholder: rgba(225, 233, 255, .45);
  --el-fill-color-blank: rgba(255, 255, 255, .06); --el-input-bg-color: rgba(255, 255, 255, .07); --el-input-border-color: rgba(255, 255, 255, .16);
  --el-input-hover-border-color: rgba(127, 176, 255, .7); --el-border-color: rgba(255, 255, 255, .18); --el-border-color-lighter: rgba(255, 255, 255, .12);
  --el-disabled-bg-color: rgba(255, 255, 255, .05); color: #e8edff;
  background: linear-gradient(160deg, rgba(30, 44, 96, .6), rgba(12, 20, 50, .64)); border: 1px solid rgba(255, 255, 255, .13);
  box-shadow: 0 30px 80px -20px rgba(2, 8, 40, .8), 0 0 80px -20px rgba(59, 130, 246, .55), inset 0 1px 0 rgba(255, 255, 255, .22); }
html:not(.dark) .card { color: #0f172a; background: linear-gradient(160deg, rgba(255, 255, 255, .8), rgba(238, 245, 255, .68)); border: 1px solid rgba(255, 255, 255, .95);
  --el-input-bg-color: rgba(255, 255, 255, .75);
  box-shadow: 0 30px 80px -26px rgba(37, 80, 200, .38), 0 0 70px -24px rgba(59, 130, 246, .4), inset 0 1px 0 #fff; }
@keyframes cardIn { from { opacity: 0; transform: translateY(46px) scale(.88); filter: blur(18px); } to { opacity: 1; transform: none; filter: blur(0); } }
.card::before { content: ''; position: absolute; inset: -1px; border-radius: 25px; padding: 1.5px; pointer-events: none;
  background: conic-gradient(from var(--ang), transparent 0 55%, #3b82f6 74%, #a78bfa 88%, #5eead4 95%, transparent 100%); animation: spin 5s linear infinite;
  -webkit-mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0); -webkit-mask-composite: xor; mask-composite: exclude; }
@keyframes spin { to { --ang: 360deg; } }
.card::after { content: ''; position: absolute; inset: 0; border-radius: 24px; pointer-events: none; overflow: hidden;
  background: linear-gradient(115deg, transparent 35%, rgba(255, 255, 255, .16) 50%, transparent 65%); background-size: 250% 100%; background-position: 130% 0; animation: sweep 1.4s ease-out 3.4s both; }
@keyframes sweep { to { background-position: -30% 0; } }
html.dark .card :deep(.el-input__wrapper) { box-shadow: 0 0 0 1px var(--el-input-border-color) inset; backdrop-filter: blur(6px); }
.card :deep(.el-input__wrapper.is-focus) { box-shadow: 0 0 0 1.5px #60a5fa inset, 0 0 18px rgba(96, 165, 250, .35); }
html.dark .card :deep(.el-input__inner) { color: #fff; }
.card :deep(.el-button--primary) { border: 0; background: linear-gradient(135deg, #3b82f6, #7c5cff); box-shadow: 0 10px 26px -8px rgba(99, 102, 241, .85); letter-spacing: 6px; font-weight: 600; transition: transform .2s, box-shadow .2s, filter .2s; }
.card :deep(.el-button--primary:hover) { transform: translateY(-2px); filter: brightness(1.1); box-shadow: 0 16px 34px -8px rgba(99, 102, 241, .95); }
html.dark .card :deep(.el-checkbox__label) { color: rgba(225, 233, 255, .75); }
.card :deep(.left-warn) { color: #1f2937; }
.logo { display: flex; align-items: center; gap: 12px; margin-bottom: 4px; }
.logo b { display: block; font-size: 24px; letter-spacing: 3px; color: var(--text); }
.logo small { font-size: 12px; letter-spacing: 5px; color: var(--text-2); }

/* 卡片下方的四个特点：一行小标签，空间不够时整体隐藏，不会压到别的东西 */
.chips { list-style: none; display: none; gap: 10px; margin: 18px 0 0; padding: 0; flex-wrap: wrap; justify-content: center; }
.chip-f { display: inline-flex; align-items: center; gap: 6px; padding: 7px 14px; border-radius: 999px; font-size: 12.5px; opacity: 0; animation: chFade .8s ease both; animation-delay: var(--d); cursor: default;
  color: #cfdcff; background: rgba(255, 255, 255, .06); border: 1px solid rgba(255, 255, 255, .12); -webkit-backdrop-filter: blur(10px); backdrop-filter: blur(10px); }
html:not(.dark) .chip-f { color: #1e3a8a; background: rgba(255, 255, 255, .65); border-color: rgba(37, 99, 235, .18); }
@media (min-height: 900px) { .chips { display: flex; } }

/* 开场幕布：从卡片位置像光圈一样打开 */
@property --r { syntax: '<percentage>'; initial-value: 0%; inherits: false; }
.curtain { position: fixed; inset: 0; z-index: 40; pointer-events: none; background: var(--lg-curtain);
  -webkit-mask-image: radial-gradient(circle at 50% 50%, transparent var(--r), #000 calc(var(--r) + 14%)); mask-image: radial-gradient(circle at 50% 50%, transparent var(--r), #000 calc(var(--r) + 14%));
  animation: iris 1.6s cubic-bezier(.3, .6, .2, 1) .25s both, gone .01s 2s forwards; }
@keyframes iris { from { --r: 0%; } to { --r: 130%; } }
@keyframes gone { to { opacity: 0; visibility: hidden; } }

@media (max-height: 820px) { .sub { display: none; } .kicker { margin-bottom: 8px; } .head { margin-bottom: 16px; } }
@media (max-height: 680px) { .kicker { display: none; } }
@media (max-width: 560px) { .kicker { font-size: 12px; letter-spacing: 1px; } .card { padding: 28px 22px 22px; } }
@media (prefers-reduced-motion: reduce) {
  .ch, .ch-in, .card, .card::before, .card::after, .chip-f, .curtain, .blob, h1 em .ch { animation: none !important; opacity: 1; transform: none; filter: none; }
  .curtain { display: none; }
}
.hello { color: var(--text-2); margin: 14px 0 26px; }
.forgot { margin-top: 12px; text-align: center; font-size: 13px; color: var(--text-2); }
.err { color: var(--el-color-danger); font-size: 13px; margin: -6px 0 10px; }
.btn { width: 100%; margin-top: 18px; }
.demo { margin-top: 16px; font-size: 13px; text-align: center; }
.demo a { color: var(--el-color-primary); }
.demo-list { margin-top: 10px; text-align: left; }
.demo-list .tip { color: var(--text-2); margin-bottom: 8px; }
.chip { margin: 0 6px 6px 0; cursor: pointer; }
.how { color: var(--text-2); font-size: 13px; padding-left: 18px; line-height: 1.7; margin: 0 0 10px; }
.qr { text-align: center; min-height: 200px; }
.secret { text-align: center; font-size: 12px; margin: 6px 0 12px; word-break: break-all; }
.otp { margin-bottom: 4px; }
.back { display: block; text-align: center; margin-top: 14px; font-size: 13px; color: var(--text-2); }

/* ---- 两侧装饰面板 ---- */
.side { position: fixed; top: 50%; z-index: 3; width: 236px; display: flex; flex-direction: column; gap: 14px; transform: translateY(-50%); pointer-events: none; display: none;
  --pn-bg: rgba(10, 20, 50, .45); --pn-bd: rgba(120, 170, 255, .28); --pn-tx: rgba(225, 235, 255, .85); --pn-ac: #60a5fa; --pn-ac2: #a78bfa; }
html:not(.dark) .side { --pn-bg: rgba(255, 255, 255, .55); --pn-bd: rgba(59, 100, 220, .25); --pn-tx: rgba(15, 31, 77, .8); --pn-ac: #2563eb; --pn-ac2: #7c3aed; }
.sl { left: 3vw; } .sr { right: 3vw; }
@media (min-width: 1360px) { .side { display: flex; } }
.pn { position: relative; padding: 12px 14px; border-radius: 14px; background: var(--pn-bg); border: 1px solid var(--pn-bd); backdrop-filter: blur(10px); color: var(--pn-tx); font-size: 12px; overflow: hidden;
  opacity: 0; animation: pnIn 1s cubic-bezier(.2, .8, .2, 1) 3.2s forwards; }
.sr .pn { transform: translateX(30px); } .sl .pn { transform: translateX(-30px); }
.sl .pn:nth-child(2), .sr .pn:nth-child(2) { animation-delay: 3.5s; } .sl .pn:nth-child(3), .sr .pn:nth-child(3) { animation-delay: 3.8s; }
@keyframes pnIn { to { opacity: 1; transform: none; } }
.pn::before { content: ''; position: absolute; left: 0; right: 0; top: 0; height: 1px; background: linear-gradient(90deg, transparent, var(--pn-ac), transparent); }
.pt { display: flex; align-items: center; gap: 6px; font-size: 12px; letter-spacing: 1.5px; margin-bottom: 10px; opacity: .85; }
.pt i { width: 6px; height: 6px; border-radius: 50%; background: var(--pn-ac); box-shadow: 0 0 8px var(--pn-ac); animation: blink 1.4s infinite; }
@keyframes blink { 50% { opacity: .25; } }
.bars { display: flex; align-items: flex-end; gap: 3px; height: 54px; }
.bars span { flex: 1; height: var(--h); border-radius: 2px 2px 0 0; background: linear-gradient(to top, var(--pn-ac), var(--pn-ac2)); transform-origin: bottom; animation: bar 2.4s ease-in-out infinite; animation-delay: calc(var(--i) * -0.17s); opacity: .85; }
@keyframes bar { 0%, 100% { transform: scaleY(.45); } 50% { transform: scaleY(1); } }
.pk { margin-top: 8px; display: flex; align-items: baseline; gap: 6px; } .pk b { font-size: 24px; font-variant-numeric: tabular-nums; color: var(--pn-ac); } .pk small { opacity: .7; }
.log { list-style: none; margin: 0; padding: 0; } .log li { padding: 3px 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; opacity: 0; animation: lg 7s linear infinite; animation-delay: var(--d); }
.log em { font-style: normal; color: var(--pn-ac); margin-right: 6px; font-variant-numeric: tabular-nums; }
@keyframes lg { 0% { opacity: 0; transform: translateY(6px); } 8%, 70% { opacity: 1; transform: none; } 90%, 100% { opacity: .25; } }
.spark { width: 100%; height: 40px; } .sp { fill: none; stroke: var(--pn-ac); stroke-width: 2; stroke-dasharray: 260; stroke-dashoffset: 260; animation: dash 3s ease-out infinite; filter: drop-shadow(0 0 4px var(--pn-ac)); }
@keyframes dash { 0% { stroke-dashoffset: 260; } 60%, 100% { stroke-dashoffset: 0; } }
.rd { position: relative; width: 150px; height: 150px; margin: 0 auto; border-radius: 50%; border: 1px solid var(--pn-bd); background: radial-gradient(circle, transparent 58%, color-mix(in srgb, var(--pn-ac) 10%, transparent)); }
.rg { position: absolute; inset: 0; margin: auto; border-radius: 50%; border: 1px solid var(--pn-bd); } .r1 { width: 100px; height: 100px; } .r2 { width: 50px; height: 50px; } .r3 { width: 1px; height: 100%; border-radius: 0; border-width: 0 0 0 1px; }
.sw { position: absolute; inset: 0; border-radius: 50%; background: conic-gradient(from 0deg, transparent 0 300deg, color-mix(in srgb, var(--pn-ac) 55%, transparent) 360deg); animation: spin 4s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
.dt { position: absolute; width: 6px; height: 6px; margin: -3px; border-radius: 50%; background: var(--pn-ac2); box-shadow: 0 0 8px var(--pn-ac2); animation: blink 2s infinite; animation-delay: var(--d); }
.stat { list-style: none; margin: 0; padding: 0; } .stat li { display: grid; grid-template-columns: 56px 1fr 32px; align-items: center; gap: 8px; padding: 4px 0; }
.stat .bar { height: 5px; border-radius: 3px; background: color-mix(in srgb, var(--pn-ac) 16%, transparent); overflow: hidden; }
.stat .bar i { display: block; height: 100%; width: 0; border-radius: 3px; background: linear-gradient(90deg, var(--pn-ac), var(--pn-ac2)); animation: grow 1.6s ease-out 4s forwards; } @keyframes grow { to { width: var(--w); } }
.stat b { text-align: right; font-variant-numeric: tabular-nums; }
.hx { display: grid; grid-template-columns: repeat(7, 1fr); gap: 4px; }
.hx span { aspect-ratio: 1; clip-path: polygon(50% 0, 100% 25%, 100% 75%, 50% 100%, 0 75%, 0 25%); background: linear-gradient(135deg, var(--pn-ac), var(--pn-ac2)); opacity: .25; animation: hxp 2.2s ease-in-out infinite; animation-delay: var(--d); }
@keyframes hxp { 50% { opacity: .95; } }
@media (prefers-reduced-motion: reduce) { .pn { opacity: 1; transform: none !important; animation: none; } }

/* ---- v0.53 HUD 与新增面板 ---- */
.hud { position: fixed; inset: 0; z-index: 2; pointer-events: none; display: none; }
@media (min-width: 1100px) { .hud { display: block; } }
.cn { position: absolute; width: 38px; height: 38px; border: 2px solid var(--pn-ac, #60a5fa); opacity: 0; animation: pnIn 1s ease 2.6s forwards; filter: drop-shadow(0 0 6px var(--pn-ac, #60a5fa)); }
.hud { --pn-ac: #60a5fa; } html:not(.dark) .hud { --pn-ac: #2563eb; }
.cn.tl { left: 18px; top: 18px; border-width: 2px 0 0 2px; } .cn.tr { right: 18px; top: 18px; border-width: 2px 2px 0 0; }
.cn.bl { left: 18px; bottom: 18px; border-width: 0 0 2px 2px; } .cn.br { right: 18px; bottom: 18px; border-width: 0 2px 2px 0; }
.rain { position: absolute; top: 0; bottom: 0; width: 26px; overflow: hidden; display: none; opacity: .0; animation: pnIn 1.4s ease 3s forwards;
  -webkit-mask-image: linear-gradient(transparent, #000 20%, #000 80%, transparent); mask-image: linear-gradient(transparent, #000 20%, #000 80%, transparent); }
@media (min-width: 1360px) { .rain { display: block; } }
.rl { left: 1.1vw; } .rr { right: 1.1vw; }
.rain span { position: absolute; top: 0; writing-mode: vertical-rl; font: 11px/1.2 Consolas, monospace; letter-spacing: 2px; white-space: nowrap; color: var(--pn-ac); opacity: .55; animation: fall var(--s) linear infinite; animation-delay: calc(var(--d) * -1); }
.rain span:nth-child(odd) { left: 2px; } .rain span:nth-child(even) { left: 14px; opacity: .3; }
@keyframes fall { from { transform: translateY(-110%); } to { transform: translateY(110vh); } }
.ticker { position: absolute; left: 0; right: 0; top: 0; height: 24px; overflow: hidden; display: flex; align-items: center; font-size: 12px; letter-spacing: 3px; color: var(--pn-ac); opacity: .75;
  -webkit-mask-image: linear-gradient(90deg, transparent, #000 15%, #000 85%, transparent); mask-image: linear-gradient(90deg, transparent, #000 15%, #000 85%, transparent); }
.tt { display: flex; white-space: nowrap; animation: slide 40s linear infinite; } @keyframes slide { to { transform: translateX(-50%); } }
.grid-floor { position: absolute; left: 0; right: 0; bottom: 0; height: 30vh; opacity: .35;
  background: repeating-linear-gradient(90deg, color-mix(in srgb, var(--pn-ac) 28%, transparent) 0 1px, transparent 1px 60px), repeating-linear-gradient(0deg, color-mix(in srgb, var(--pn-ac) 22%, transparent) 0 1px, transparent 1px 40px);
  transform: perspective(300px) rotateX(58deg); transform-origin: bottom; -webkit-mask-image: linear-gradient(transparent, #000); mask-image: linear-gradient(transparent, #000); animation: floor 6s linear infinite; }
@keyframes floor { to { background-position: 0 40px, 60px 0; } }
.ck { list-style: none; margin: 0; padding: 0; } .ck li { display: flex; justify-content: space-between; padding: 3px 0; } .ck b { font: 600 13px Consolas, monospace; color: var(--pn-ac); font-variant-numeric: tabular-nums; }
.tk { display: flex; gap: 2px; height: 26px; align-items: center; } .tk span { flex: 1; height: 100%; background: var(--pn-ac); opacity: .15; animation: tkp 1.6s ease-in-out infinite; animation-delay: calc(var(--i) * 0.07s); } @keyframes tkp { 50% { opacity: .9; transform: scaleY(.5); } }
.gg { display: flex; justify-content: space-between; gap: 6px; }
.g { position: relative; width: 64px; text-align: center; } .g svg { width: 64px; height: 64px; transform: rotate(-90deg); } .g circle { fill: none; stroke-width: 3.5; }
.g .gt { stroke: color-mix(in srgb, var(--c) 18%, transparent); } .g .gv { stroke: var(--c); stroke-linecap: round; stroke-dasharray: 0 100; animation: gv 1.8s ease-out 4s forwards; filter: drop-shadow(0 0 3px var(--c)); }
@keyframes gv { to { stroke-dasharray: var(--p) 100; } }
.g b { position: absolute; left: 0; right: 0; top: 21px; font-size: 13px; } .g small { display: block; opacity: .7; margin-top: 2px; }
.sh { display: flex; align-items: center; gap: 10px; } .sh svg { width: 46px; flex-shrink: 0; } .shp { fill: color-mix(in srgb, var(--pn-ac) 14%, transparent); stroke: var(--pn-ac); stroke-width: 2.5; filter: drop-shadow(0 0 5px var(--pn-ac)); }
.shk { fill: none; stroke: var(--pn-ac2); stroke-width: 4; stroke-linecap: round; stroke-dasharray: 50; stroke-dashoffset: 50; animation: dash 2.6s ease-out infinite; }
.sh ul { list-style: none; margin: 0; padding: 0; font-size: 11.5px; flex: 1; } .sh li { display: flex; justify-content: space-between; padding: 2px 0; } .sh b { color: var(--pn-ac); font-weight: 600; }
@media (max-height: 880px) { .side .pn:nth-child(n+4) { display: none; } }
@media (prefers-reduced-motion: reduce) { .tt, .rain span, .grid-floor, .tk span, .g .gv, .shk { animation: none !important; } .g .gv { stroke-dasharray: var(--p) 100; } .cn, .rain { opacity: 1; animation: none; } }
</style>
