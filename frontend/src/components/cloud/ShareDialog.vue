<script setup>
import { ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import http from '../../api/http'

const visible = ref(false)
const target = ref(null)
const form = ref({ days: 7, usePwd: true, pwd: '' })
const created = ref(null)
const list = ref([])
const busy = ref(false)

const link = (t) => `${location.origin}/cloud/s/${t}`
function rnd() { const c = 'abcdefghjkmnpqrstuvwxyz23456789'; let s = ''; for (let i = 0; i < 4; i++) s += c[Math.floor(Math.random() * c.length)]; return s }
async function loadList() { try { list.value = (await http.get('/cloud/share/mine')).items || [] } catch { /* 已提示 */ } }
function open(t) {
  target.value = t; created.value = null
  form.value = { days: 7, usePwd: true, pwd: rnd() }
  visible.value = true; loadList()
}
async function create() {
  busy.value = true
  try {
    created.value = await http.post('/cloud/share', { kind: target.value.kind, targetId: target.value.id, days: form.value.days, pwd: form.value.usePwd ? form.value.pwd : '' })
    loadList()
  } catch { /* 已提示 */ } finally { busy.value = false }
}
function text(t, pwd) { return `${link(t)}${pwd ? '\n提取码：' + pwd : ''}` }
async function copy(t, pwd) {
  try { await navigator.clipboard.writeText(text(t, pwd)); ElMessage.success('链接已复制') } catch { ElMessageBox.alert(text(t, pwd), '分享链接') }
}
async function cancel(r) {
  try { await ElMessageBox.confirm('取消后链接立即失效，确定吗？', '取消分享', { type: 'warning' }) } catch { return }
  try { await http.delete(`/cloud/share/${r.id}`); loadList() } catch { /* 已提示 */ }
}
defineExpose({ open })
</script>

<template>
  <el-dialog :close-on-click-modal="false" append-to-body v-model="visible" :title="target ? '分享「' + target.name + '」' : '我的分享'" width="640px">
    <template v-if="target">
      <div v-if="!created">
        <el-form label-width="90px">
          <el-form-item label="有效期"><el-select v-model="form.days" style="width:160px"><el-option :value="1" label="1 天" /><el-option :value="7" label="7 天" /><el-option :value="30" label="30 天" /><el-option :value="0" label="永久" /></el-select></el-form-item>
          <el-form-item label="提取码"><el-switch v-model="form.usePwd" /><el-input v-if="form.usePwd" v-model="form.pwd" maxlength="8" style="width:140px;margin-left:12px" /><span v-if="form.usePwd" class="form-tip" style="margin-left:8px">4~8 位字母或数字</span></el-form-item>
        </el-form>
        <div class="form-tip">收到链接的同事需登录系统后才能打开，可下载或保存到自己的云上云。</div>
        <div style="text-align:right;margin-top:10px"><el-button type="primary" :loading="busy" @click="create">生成链接</el-button></div>
      </div>
      <div v-else>
        <el-alert type="success" :closable="false" title="分享已创建" />
        <el-input :model-value="link(created.token)" readonly style="margin-top:10px" />
        <div v-if="created.pwd" style="margin-top:6px">提取码：<b>{{ created.pwd }}</b></div>
        <div style="margin-top:10px"><el-button type="primary" @click="copy(created.token, created.pwd)">复制链接{{ created.pwd ? '和提取码' : '' }}</el-button></div>
      </div>
      <el-divider />
    </template>
    <div class="form-tip" style="margin-bottom:6px">我的全部分享</div>
    <el-table :data="list" size="small" max-height="260" empty-text="还没有分享">
      <el-table-column label="名称" min-width="140"><template #default="{ row }">{{ row.kind === 'FOLDER' ? '📁' : '📄' }} {{ row.name }}</template></el-table-column>
      <el-table-column label="有效期" width="110"><template #default="{ row }"><el-tag v-if="row.expired" type="danger" size="small">已过期</el-tag><span v-else>{{ row.expireAt ? String(row.expireAt).replace('T', ' ').slice(0, 10) : '永久' }}</span></template></el-table-column>
      <el-table-column label="提取码" width="70" prop="pwd" />
      <el-table-column label="访问/保存" width="90"><template #default="{ row }">{{ row.views }}/{{ row.saves }}</template></el-table-column>
      <el-table-column label="" width="120"><template #default="{ row }"><el-button link type="primary" @click="copy(row.token, row.pwd)">复制</el-button><el-button link type="danger" @click="cancel(row)">取消</el-button></template></el-table-column>
    </el-table>
  </el-dialog>
</template>
