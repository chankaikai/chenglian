<template>
  <div class="glass wrap" v-loading="loading">
    <div class="top">
      <div class="av" @click="pick">
        <BlobAvatar :url="avatarUrl" :text="(p.realName || '?').slice(0, 1)" :size="76" :version="av" />
        <span class="cam">更换头像</span>
      </div>
      <input ref="file" type="file" accept="image/png,image/jpeg,image/webp,image/gif" hidden @change="onFile" />
      <div>
        <h3>{{ p.realName }}</h3>
        <div class="muted">{{ p.deptName || '—' }} · <el-tag v-for="n in p.roleNames" :key="n" size="small" style="margin-right: 4px">{{ n }}</el-tag></div>
      </div>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="个人信息" name="view">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="个人ID（用户名）">{{ p.username }}</el-descriptions-item>
          <el-descriptions-item label="姓名">{{ p.realName }}</el-descriptions-item>
          <el-descriptions-item label="性别">{{ p.gender === 'M' ? '男' : p.gender === 'F' ? '女' : '-' }}</el-descriptions-item>
          <el-descriptions-item label="工号">{{ p.empNo || '-' }}</el-descriptions-item>
          <el-descriptions-item label="身份证号"><Secret :text="show('idCard', p.idCard)" :on="revealed" @eye="toggle" /></el-descriptions-item>
          <el-descriptions-item label="手机号"><Secret :text="show('phone', p.phone)" :on="revealed" @eye="toggle" /></el-descriptions-item>
          <el-descriptions-item label="职位">{{ p.position || '-' }}</el-descriptions-item>
          <el-descriptions-item label="部门">{{ p.deptName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="国别">{{ e.countryCode ? countryName(e.countryCode, locale) : '-' }}</el-descriptions-item>
          <el-descriptions-item label="省 / 市 / 县">{{ [e.province, e.city, e.county].filter(Boolean).join(' / ') || '-' }}</el-descriptions-item>
          <el-descriptions-item label="家庭住址" :span="2"><Secret :text="show('address', e.address)" :on="revealed" @eye="toggle" /></el-descriptions-item>
          <el-descriptions-item label="籍贯">{{ e.nativePlace || '-' }}</el-descriptions-item>
          <el-descriptions-item label="两步验证（2FA）" :span="2">
            <el-tag v-if="p.twofaEnabled" type="success">已绑定</el-tag>
            <el-tag v-else-if="p.requires2fa && !p.demo" type="warning">未绑定（下次登录时可选择绑定或跳过）</el-tag>
            <el-tag v-else type="info">{{ p.demo ? '演示账号无需 2FA' : '当前角色无需 2FA' }}</el-tag>
          </el-descriptions-item>
        </el-descriptions>
        <p class="tip">敏感信息默认打码；点小眼睛输入当前账号密码即可查看（已开启 2FA 的账号还需输入验证码），查看后 2 分钟自动重新打码。工号、职位、部门、角色为只读，由经理或管理员在用户管理中修改。</p>
      </el-tab-pane>

      <el-tab-pane label="个人信息维护" name="edit">
        <h4 style="margin: 0 0 10px">基础信息</h4>
        <el-form :model="basic" label-width="90px" style="max-width: 520px">
          <el-form-item label="姓名"><el-input v-model="basic.realName" maxlength="50" /></el-form-item>
          <el-form-item label="性别"><el-radio-group v-model="basic.gender"><el-radio value="M">男</el-radio><el-radio value="F">女</el-radio></el-radio-group></el-form-item>
          <el-form-item label="身份证号"><el-input v-model="basic.idCard" maxlength="18" placeholder="18 位；带 * 的打码值表示不修改" /></el-form-item>
          <el-form-item label="手机号"><el-input v-model="basic.phone" maxlength="11" placeholder="11 位；带 * 的打码值表示不修改" /></el-form-item>
        </el-form>
        <h4 style="margin: 16px 0 10px">地区与住址</h4>
        <ProfileExtForm :model-value="form" />
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        <p v-if="e.address && form.address === e.address && revealed === false" class="tip">家庭住址当前是打码显示。如需修改，请先点上面「个人信息」里的小眼睛验证身份，再回来修改。</p>

        <h4 style="margin: 26px 0 10px">2FA 备用恢复码</h4>
        <p class="tip" style="margin-top: 0">手机丢失或验证器用不了时，可用恢复码代替 6 位验证码登录，每个码只能用一次。{{ p.twofaEnabled ? `当前还剩 ${p.recoveryLeft || 0} 个可用。` : '需要先绑定两步验证。' }}重新生成后，旧的恢复码全部作废。</p>
        <el-button :disabled="!p.twofaEnabled" @click="rc.open = true; rc.password = ''; rc.code = ''; rc.codes = []">生成新的恢复码</el-button>
        <el-dialog v-model="rc.open" title="2FA 备用恢复码" width="440px" :close-on-click-modal="false">
          <template v-if="!rc.codes.length">
            <el-input v-model="rc.password" type="password" show-password placeholder="当前账号密码" style="margin-bottom: 10px" />
            <el-input v-model="rc.code" maxlength="6" placeholder="验证器中的 6 位验证码" />
          </template>
          <template v-else>
            <p class="tip" style="margin-top: 0">请现在抄写或保存，关闭后不会再显示。</p>
            <div class="rcodes"><code v-for="c in rc.codes" :key="c">{{ c }}</code></div>
          </template>
          <template #footer>
            <el-button @click="rc.open = false">{{ rc.codes.length ? '我已保存' : '取消' }}</el-button>
            <el-button v-if="!rc.codes.length" type="primary" :loading="rc.loading" @click="makeCodes">生成</el-button>
          </template>
        </el-dialog>

        <h4 style="margin: 26px 0 10px">修改个人ID</h4>
        <p class="tip" style="margin-top: 0">个人ID 可用于登录，只能包含英文字母、数字和下划线（4-32 位），必须全系统唯一，每 30 天可修改一次。修改前请先点「检测」。</p>
        <div v-if="p.demo || p.username === 'admin'" class="tip">该账号的个人ID 不可修改。</div>
        <div v-else-if="!p.canChangeUsername" class="tip">本次修改已用完，下次可修改时间：{{ fmt(p.nextChangeAt) }}</div>
        <div v-else>
          <div style="display: flex; gap: 8px">
            <el-input v-model="nu" placeholder="输入新的个人ID" maxlength="32" style="max-width: 300px" @input="checked = false; msg = ''" />
            <el-button @click="check">检测</el-button>
            <el-button type="primary" :disabled="!checked" :loading="changing" @click="change">修改</el-button>
          </div>
          <div v-if="msg" :style="{ color: checked ? 'var(--el-color-success)' : 'var(--el-color-danger)', marginTop: '6px', fontSize: '13px' }">{{ msg }}</div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog :close-on-click-modal="false" v-model="vd.open" title="验证身份后查看" width="380px" append-to-body>
      <el-form label-position="top" @submit.prevent="verify">
        <el-form-item label="当前账号密码"><el-input v-model="vd.password" type="password" show-password @keyup.enter="verify" /></el-form-item>
        <el-form-item v-if="p.twofaEnabled" label="验证器中的 6 位验证码"><el-input v-model="vd.code" maxlength="6" @keyup.enter="verify" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="vd.open = false">取消</el-button><el-button type="primary" :loading="vd.loading" @click="verify">验证</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, h, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { View, Hide } from '@element-plus/icons-vue'
import http from '../../api/http'
import { useAuth } from '../../stores/auth'
import { fmt } from '../../utils/dict'
import { locale } from '../../utils/i18n'
import { countryName } from '../../utils/geo'
import BlobAvatar from '../../components/chat/BlobAvatar.vue'
import ProfileExtForm from '../../components/ProfileExtForm.vue'

const Secret = (props, { emit }) => h('span', { class: 'sec' }, [h('span', props.text || '-'), h('span', { class: 'eye', onClick: () => emit('eye') }, [h(props.on ? Hide : View, { style: 'width:16px;height:16px' })])])
Secret.props = ['text', 'on']
Secret.emits = ['eye']

const auth = useAuth()
const route = useRoute()
const p = reactive({ roleNames: [] })
const e = reactive({})
const form = reactive({ countryCode: '', countryName: '', province: '', city: '', county: '', address: '', nativePlace: '' })
const rc = reactive({ open: false, password: '', code: '', codes: [], loading: false })
async function makeCodes() {
  rc.loading = true
  try {
    const d = await http.post('/profile/recovery', { password: rc.password, code: rc.code })
    rc.codes = d.codes; rc.password = ''; rc.code = ''; load()
  } finally { rc.loading = false }
}
const basic = reactive({ realName: '', gender: '', idCard: '', phone: '' })
const loading = ref(false), saving = ref(false), changing = ref(false)
const tab = ref(route.query.tab === 'edit' ? 'edit' : 'view')
watch(() => route.query.tab, (v) => { tab.value = v === 'edit' ? 'edit' : 'view'; load() })
const nu = ref(''), checked = ref(false), msg = ref('')

// 小眼睛：验证通过后在内存里持有明文 2 分钟
const full = reactive({}), revealed = ref(false)
let timer = null
const show = (k, masked) => (revealed.value && full[k] != null ? full[k] : masked)
function hide() { revealed.value = false; Object.keys(full).forEach((k) => delete full[k]) }
const vd = reactive({ open: false, password: '', code: '', loading: false })
function toggle() { if (revealed.value) return hide(); Object.assign(vd, { open: true, password: '', code: '' }) }
async function verify() {
  vd.loading = true
  try {
    const d = await http.post('/profile/reveal', { password: vd.password, code: vd.code })
    Object.assign(full, d); revealed.value = true; vd.open = false
    clearTimeout(timer); timer = setTimeout(hide, (d.seconds || 120) * 1000)
  } finally { vd.loading = false }
}
onBeforeUnmount(() => { clearTimeout(timer); hide() })

const avatarUrl = computed(() => (e.hasAvatar || auth.user?.hasAvatar ? `/profile/avatar/${auth.user?.id}` : ''))
const av = ref(Date.now())
const file = ref(null)
function pick() { file.value?.click() }
async function onFile(ev) {
  const f = ev.target.files?.[0]; ev.target.value = ''
  if (!f) return
  const fd = new FormData(); fd.append('file', f)
  await http.post('/profile/avatar', fd, { headers: { 'Content-Type': 'multipart/form-data' } })
  e.hasAvatar = true; av.value = Date.now(); auth.user.hasAvatar = true; auth.avatarVer = av.value
  ElMessage.success('头像已更新')
}

async function load() {
  loading.value = true
  try {
    Object.assign(p, await http.get('/profile'))
    Object.assign(e, await http.get('/profile/ext'))
    Object.keys(form).forEach((k) => { form[k] = e[k] || '' })
    Object.assign(basic, { realName: p.realName || '', gender: p.gender || '', idCard: p.idCard || '', phone: p.phone || '' })
  } finally { loading.value = false }
}
async function save() {
  saving.value = true
  try {
    await http.put('/profile/basic', basic)
    Object.assign(e, await http.put('/profile/ext', form))
    auth.user.profileDone = true
    auth.setToken(auth.token, { realName: basic.realName })
    hide(); await load(); ElMessage.success('已保存')
  } finally { saving.value = false }
}
async function check() {
  if (!nu.value) return ElMessage.warning('请输入新的个人ID')
  const r = await http.post('/profile/username/check', { username: nu.value.trim() })
  checked.value = r.available; msg.value = r.message
}
async function change() {
  await ElMessageBox.confirm(`确定将个人ID 改为「${nu.value}」吗？修改后 30 天内不能再改，旧ID 将被冻结 90 天。`, '修改个人ID', { type: 'warning' })
  changing.value = true
  try {
    const r = await http.post('/profile/username', { username: nu.value.trim() })
    auth.setToken(r.token, { username: r.username })
    ElMessage.success('个人ID 已修改'); nu.value = ''; checked.value = false; msg.value = ''; load()
  } finally { changing.value = false }
}
onMounted(load)
</script>

<style scoped>
.rcodes { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; }
.rcodes code { padding: 6px 8px; background: var(--el-fill-color-light); border-radius: 6px; font-size: 15px; text-align: center; letter-spacing: 1px; }
.wrap { padding: 22px; max-width: 860px; }
.top { display: flex; gap: 18px; align-items: center; margin-bottom: 14px; }
.top h3 { margin: 0 0 6px; }
.muted { color: var(--text-2); font-size: 13px; }
.av { position: relative; cursor: pointer; border-radius: 50%; overflow: hidden; }
.cam { position: absolute; inset: auto 0 0 0; text-align: center; font-size: 12px; color: #fff; background: rgba(0, 0, 0, .45); padding: 3px 0; opacity: 0; transition: opacity .2s; }
.av:hover .cam { opacity: 1; }
.tip { font-size: 12px; opacity: .65; margin: 10px 0 0; line-height: 1.7; }
@media (max-width: 760px) { .wrap { padding: 12px; } .top { flex-wrap: wrap; gap: 12px; } }
:deep(.sec) { display: inline-flex; align-items: center; gap: 8px; }
:deep(.eye) { cursor: pointer; color: var(--brand); display: inline-flex; }
</style>
