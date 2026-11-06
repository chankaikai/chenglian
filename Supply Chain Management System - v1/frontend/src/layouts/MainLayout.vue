<script setup lang="ts">
import { computed,onMounted,onBeforeUnmount,ref } from 'vue'
import { useRoute,useRouter,RouterView } from 'vue-router'
import { useAuth } from '../stores/auth'
import { api } from '../api/client'
import { ElMessage } from 'element-plus'
import BrandLogo from '../components/BrandLogo.vue'
import { House,ShoppingCart,Van,Stamp,Box,Goods,OfficeBuilding,Bell,DataAnalysis,UserFilled,SetUp,SwitchButton,Menu,ArrowDown,Edit,Lock,ChatDotRound,Message,Key,Cloudy,RefreshLeft } from '@element-plus/icons-vue'

const auth=useAuth(),route=useRoute(),router=useRouter(),collapsed=ref(false),unread=ref(0),chatUnread=ref(0),mailUnread=ref(0),pendingApprovals=ref(0),profileOpen=ref(false),profileLoading=ref(false),profile=ref<any>({}),profileFile=ref<HTMLInputElement>()
const nav=[{label:'运营工作台',path:'/dashboard',icon:House,permissions:['dashboard:view']},{label:'采购管理',path:'/purchase',icon:ShoppingCart,permissions:['purchase:view','purchase:create','purchase:edit','purchase:submit','purchase:cancel','purchase:delete','purchase:inbound','purchase:history']},{label:'销售管理',path:'/sales',icon:Van,permissions:['sale:view','sale:create','sale:edit','sale:submit','sale:cancel','sale:delete','sale:outbound','sale:history']},{label:'退货记录',path:'/purchase-returns',icon:RefreshLeft,permissions:['purchase:return']},{label:'审批中心',path:'/approvals',icon:Stamp,permissions:['approval:view','approval:approve','approval:reject']},{label:'库存中心',path:'/inventory',icon:Box,permissions:['inventory:view','inventory:movement','inventory:warning']},{label:'商品资料',path:'/products',icon:Goods,permissions:['product:view','product:create','product:edit','product:delete','product:enable','product:history']},{label:'合作伙伴',path:'/partners',icon:OfficeBuilding,permissions:['partner:view','partner:create','partner:edit','partner:delete','partner:enable']},{label:'仓库管理',path:'/warehouses',icon:SetUp,permissions:['warehouse:view','warehouse:create','warehouse:edit','warehouse:delete','warehouse:enable']},{label:'群组空间',path:'/chat',icon:ChatDotRound,permissions:['chat:view']},{label:'角色管理',path:'/roles',icon:Key,permissions:[],admin:true},{label:'云上云',path:'/cloud',icon:Cloudy,permissions:['cloud:view']},{label:'站内信',path:'/mail',icon:Message,permissions:['mail:view']},{label:'通知中心',path:'/notifications',icon:Bell,permissions:['notification:view','notification:read']},{label:'部门管理',path:'/departments',icon:OfficeBuilding,permissions:['department:view','department:create','department:edit','department:delete']},{label:'报表中心',path:'/reports',icon:DataAnalysis,permissions:['report:view','report:export']},{label:'用户管理',path:'/users',icon:UserFilled,permissions:['user:view','user:create','user:edit','user:disable','user:reset_pwd','user:assign_role','user:assign_perm']},{label:'资料审批',path:'/change-requests',icon:Stamp,permissions:[],always:true},{label:'操作日志',path:'/audit-logs',icon:DataAnalysis,permissions:[],admin:true}]
const visibleNav=computed(()=>nav.filter(x=>(x as any).always?true:x.admin?auth.user?.role==='ADMIN':auth.hasAnyPermission(x.permissions)))
const navGroups=[{key:'dash',label:'运营工作台',icon:House,paths:['/dashboard']},{key:'report',label:'报表中心',icon:DataAnalysis,paths:['/reports']},{key:'chat',label:'群组空间',icon:ChatDotRound,paths:['/chat']},{key:'biz',label:'业务管理',icon:ShoppingCart,paths:['/purchase','/sales','/purchase-returns','/inventory']},{key:'flow',label:'审批管理',icon:Stamp,paths:['/approvals','/change-requests']},{key:'base',label:'基础资料',icon:Goods,paths:['/products','/partners','/warehouses']},{key:'org',label:'组织与用户',icon:SetUp,paths:['/departments','/users','/roles']},{key:'cloud',label:'云上云',icon:Cloudy,paths:['/cloud']},{key:'mail',label:'站内信',icon:Message,paths:['/mail']},{key:'notice',label:'通知中心',icon:Bell,paths:['/notifications']},{key:'log',label:'操作日志',icon:DataAnalysis,paths:['/audit-logs']}]
function badgeOf(path:string):number{return path==='/chat'?chatUnread.value:path==='/mail'?mailUnread.value:path==='/notifications'?unread.value:path==='/approvals'?pendingApprovals.value:0}
function badgeText(n:number){return n>99?'99+':n>9?'9+':String(n)}
/** 一级菜单：把权限允许看到的二级项归组，空组不显示；只剩一项的组直接平铺。一级菜单的提示数是组内各项之和。 */
const menuGroups=computed(()=>navGroups.map(g=>{const items=visibleNav.value.filter(x=>g.paths.includes(x.path));return {key:g.key,label:g.label,icon:g.icon,items,badge:items.reduce((n,x)=>n+badgeOf(x.path),0),flat:items.length===1}}).filter(g=>g.items.length))
const openedGroups=ref<string[]>([])
function syncOpened(){const g=menuGroups.value.find(x=>!x.flat&&x.items.some(i=>i.path===route.path));if(g&&!openedGroups.value.includes(g.key))openedGroups.value=[...openedGroups.value,g.key]}
const title=computed(()=>String(route.meta.title||'澄链协同平台'))
async function loadUnread(){if(!auth.hasAnyPermission(['notification:view','notification:read'])){unread.value=0;return}try{const d:any=await api('get','/notifications');unread.value=d.unread||0}catch{}}
async function loadApprovalCount(){try{const d:any=await api('get','/approvals/count');pendingApprovals.value=Number(d.count)||0}catch{pendingApprovals.value=0}}
let badgeTimer:any=null,lastBadges:any=null
/** 统一的实时角标：8 秒一次，页面不可见或锁屏时暂停；数字变多时通知各页面自动刷新，不需要手动刷新。 */
async function pollBadges(){
  if(document.hidden||locked.value)return
  try{
    const d:any=await api('get','/badges',undefined,undefined,{'X-Silent':'1'})
    if(route.path!=='/chat')chatUnread.value=Number(d.chat)||0
    mailUnread.value=Number(d.mail)||0;pendingApprovals.value=Number(d.approvals)||0;unread.value=Number(d.notifications)||0
    const prev=lastBadges;lastBadges=d
    window.dispatchEvent(new CustomEvent('scm-badges',{detail:{...d,prev}}))
  }catch{}
}
function onMailUnread(e:Event){mailUnread.value=Number((e as CustomEvent).detail)||0}
function onChatUnread(e:Event){chatUnread.value=Number((e as CustomEvent).detail)||0}

// ---- 30 分钟无操作自动锁屏：输入密码解锁；锁定期间刷新页面会要求重新登录
const IDLE_MS=30*60*1000,locked=ref(false),unlockPwd=ref(''),unlocking=ref(false)
let idleTimer:any=null,lastMark=0
function markActive(){const now=Date.now();if(now-lastMark<1000)return;lastMark=now;try{localStorage.setItem('scm_last_active',String(now))}catch{}}
function lastActive(){try{return Number(localStorage.getItem('scm_last_active'))||Date.now()}catch{return Date.now()}}
function lockNow(){locked.value=true;unlockPwd.value='';try{localStorage.setItem('scm_locked','1')}catch{}}
function checkIdle(){if(locked.value)return;if(Date.now()-lastActive()>IDLE_MS)lockNow()}
async function doUnlock(){
  if(!unlockPwd.value){ElMessage.warning('请输入登录密码');return}
  unlocking.value=true
  try{await api('post','/auth/unlock',{password:unlockPwd.value});locked.value=false;unlockPwd.value='';try{localStorage.removeItem('scm_locked')}catch{};markActive();pollBadges()}catch{}finally{unlocking.value=false}
}
function leaveLocked(){try{localStorage.removeItem('scm_locked')}catch{};signOut()}
function responsive(){collapsed.value=window.innerWidth<950}
function signOut(){auth.logout();router.replace('/login')}
const overviewOpen=ref(false),overview=ref<any>({}),overviewLoading=ref(false),pidEditing=ref(false),pidValue=ref(''),pwdOpen=ref(false),pwd=ref<any>({oldPassword:'',newPassword:'',confirm:''}),pwdLoading=ref(false)
const roleNames:any={ADMIN:'系统管理员',MANAGER:'运营经理',OPERATOR:'业务专员'}
function handleMenu(command:string){if(command==='logout')signOut();if(command==='profile')openProfile();if(command==='overview')openOverview();if(command==='password'){pwd.value={oldPassword:'',newPassword:'',confirm:''};pwdOpen.value=true}}
async function openOverview(){overviewOpen.value=true;overviewLoading.value=true;pidEditing.value=false;try{overview.value=await api('get','/profile/overview')}finally{overviewLoading.value=false}}
async function savePublicId(){try{await api('put','/profile/public-id',{publicId:pidValue.value.trim()});ElMessage.success('个人 ID 已修改');pidEditing.value=false;overview.value=await api('get','/profile/overview')}catch{}}
async function savePassword(){const n=String(pwd.value.newPassword||'');if(n.length<8||!/[A-Za-z]/.test(n)||!/\d/.test(n)){ElMessage.warning('新密码至少 8 位，且必须同时包含字母和数字');return}if(n!==pwd.value.confirm){ElMessage.warning('两次输入的新密码不一致');return}if(n===pwd.value.oldPassword){ElMessage.warning('新密码不能与旧密码相同');return}pwdLoading.value=true;try{await api('post','/auth/change-password',{oldPassword:pwd.value.oldPassword,newPassword:n});ElMessage.success('密码已修改，其他浏览器的登录不受影响');pwdOpen.value=false}catch{}finally{pwdLoading.value=false}}
async function openProfile(){profileLoading.value=true;profileOpen.value=true;try{profile.value=await api('get','/profile')}finally{profileLoading.value=false}}
function chooseAvatar(){profileFile.value?.click()}
function onAvatarFile(event:Event){const file=(event.target as HTMLInputElement).files?.[0];if(!file)return;if(!['image/png','image/jpeg','image/gif','image/webp'].includes(file.type)||file.size>1024*1024){ElMessage.warning('请选择 1 MB 以内的 PNG、JPEG、GIF 或 WebP 图片');return}const reader=new FileReader();reader.onload=()=>profile.value.avatar_url=String(reader.result||'');reader.readAsDataURL(file)}
async function saveProfile(){profileLoading.value=true;try{const res:any=await api('put','/profile',{realName:profile.value.real_name,phone:profile.value.phone,avatarUrl:profile.value.avatar_url});await auth.load();profileOpen.value=false;if(res&&res.pendingApproval)ElMessage.info(`姓名、手机号的修改已提交审批，等待${res.reviewerRole==='ADMIN'?'管理员':'经理'}复核（申请号 ${res.requestNo}），头像已即时更新`);else ElMessage.success('个人信息已更新')}finally{profileLoading.value=false}}
const activityEvents=['mousemove','mousedown','keydown','touchstart','scroll','wheel']
onMounted(()=>{
  responsive();syncOpened();pollBadges()
  window.addEventListener('resize',responsive);window.addEventListener('scm-chat-unread',onChatUnread);window.addEventListener('scm-mail-unread',onMailUnread);window.addEventListener('scm-approval-refresh',pollBadges)
  markActive();for(const ev of activityEvents)window.addEventListener(ev,markActive,{passive:true})
  badgeTimer=setInterval(pollBadges,8000);idleTimer=setInterval(checkIdle,10000)
})
onBeforeUnmount(()=>{
  if(badgeTimer)clearInterval(badgeTimer);if(idleTimer)clearInterval(idleTimer)
  window.removeEventListener('scm-chat-unread',onChatUnread);window.removeEventListener('scm-mail-unread',onMailUnread);window.removeEventListener('resize',responsive);window.removeEventListener('scm-approval-refresh',pollBadges)
  for(const ev of activityEvents)window.removeEventListener(ev,markActive)
})
</script>
<template>
  <div class="app-shell">
    <aside class="sidebar glass-panel" :class="{compact:collapsed}">
      <div class="brand"><div class="brand-mark"><BrandLogo :size="26" light/></div><div v-if="!collapsed"><strong>澄链</strong><small>SUPPLY · FLOW</small></div><el-button text circle class="collapse-btn" @click="collapsed=!collapsed"><el-icon><Menu/></el-icon></el-button></div>
      <div class="nav-label" v-if="!collapsed">协同工作空间</div>
      <el-menu :default-active="route.path" :collapse="collapsed" :default-openeds="openedGroups" router class="side-menu">
        <template v-for="g in menuGroups" :key="g.key">
          <el-menu-item v-if="g.flat" :index="g.items[0].path"><el-icon><component :is="g.items[0].icon"/></el-icon><template #title><span class="nav-entry"><span class="nav-text">{{g.items[0].label}}</span><span v-if="g.badge" class="nav-count">{{badgeText(g.badge)}}</span></span></template></el-menu-item>
          <el-sub-menu v-else :index="'group-'+g.key" popper-class="side-popper" :show-timeout="80" :hide-timeout="120">
            <template #title><el-icon><component :is="g.icon"/></el-icon><span class="nav-entry"><span class="nav-text">{{g.label}}</span><span v-if="g.badge" class="nav-count">{{badgeText(g.badge)}}</span></span></template>
            <el-menu-item v-for="item in g.items" :key="item.path" :index="item.path"><template #title><span class="nav-entry"><span class="nav-text">{{item.label}}</span><span v-if="badgeOf(item.path)" class="nav-count">{{badgeText(badgeOf(item.path))}}</span></span></template></el-menu-item>
          </el-sub-menu>
        </template>
      </el-menu>
      <div class="sidebar-bottom" v-if="!collapsed"><div class="sync-dot"></div><span>数据实时同步</span><span class="version">v1.0</span></div>
    </aside>
    <main class="main-column">
      <header class="topbar glass-panel"><div class="top-left"><div class="eyebrow">SUPPLY CHAIN · MANAGEMENT</div><h1>{{title}}</h1></div><div class="top-actions"><el-button v-if="auth.hasAnyPermission(['notification:view','notification:read'])" circle class="icon-glass" @click="router.push('/notifications');loadUnread()"><el-badge :value="unread" :hidden="!unread" :max="99"><el-icon><Bell/></el-icon></el-badge></el-button><div class="user-chip"><el-avatar :size="36" class="avatar-gradient" :src="auth.user?.avatarUrl">{{(auth.user?.realName||'U').slice(0,1)}}</el-avatar><div class="user-caption"><b>{{auth.user?.realName}}</b><span>{{auth.user?.roleName||(auth.user?.role==='ADMIN'?'系统管理员':auth.user?.role==='MANAGER'?'运营经理':'业务专员')}}</span></div><el-dropdown @command="handleMenu"><span class="dropdown-trigger"><el-icon><ArrowDown/></el-icon></span><template #dropdown><el-dropdown-menu><el-dropdown-item command="overview"><el-icon><UserFilled/></el-icon>个人信息</el-dropdown-item><el-dropdown-item command="profile"><el-icon><Edit/></el-icon>修改个人信息</el-dropdown-item><el-dropdown-item command="password"><el-icon><Lock/></el-icon>修改密码</el-dropdown-item><el-dropdown-item command="logout"><el-icon><SwitchButton/></el-icon>退出登录</el-dropdown-item></el-dropdown-menu></template></el-dropdown></div></div></header>
      <section class="content-area"><RouterView v-slot="{Component}"><Transition name="page" mode="out-in"><component :is="Component" @refresh-notifications="loadUnread"/></Transition></RouterView></section>
    </main>
      <Teleport to="body"><div v-if="locked" class="lock-screen"><div class="lock-card"><el-icon :size="34" color="#536dfe"><Lock/></el-icon><h3>系统已锁定</h3><p>超过 30 分钟没有操作，为了保护账号安全，请输入密码继续使用。</p><el-input v-model="unlockPwd" type="password" show-password placeholder="登录密码" autocomplete="current-password" @keyup.enter="doUnlock"/><el-button type="primary" style="width:100%;margin-top:12px" :loading="unlocking" @click="doUnlock">解锁</el-button><el-button text style="margin-top:6px" @click="leaveLocked">退出登录</el-button></div></div></Teleport>
      <el-dialog v-model="profileOpen" title="修改个人信息" width="480px"><div v-loading="profileLoading" class="profile-form"><div class="profile-avatar"><el-avatar :size="72" :src="profile.avatar_url||auth.user?.avatarUrl">{{(profile.real_name||auth.user?.realName||'U').slice(0,1)}}</el-avatar><div><el-button @click="chooseAvatar">上传头像</el-button><input ref="profileFile" type="file" accept="image/*" hidden @change="onAvatarFile"><p>图片不超过 1 MB</p></div></div><el-form label-position="top"><el-form-item label="姓名"><el-input v-model="profile.real_name" maxlength="50"/></el-form-item><el-form-item label="手机号"><el-input v-model="profile.phone" maxlength="30"/></el-form-item><el-form-item label="登录账号"><el-input :model-value="profile.username" disabled/></el-form-item><el-form-item label="工号"><el-input :model-value="profile.employee_no||'（未填写）'" disabled/></el-form-item><el-form-item label="证件号"><el-input :model-value="profile.id_card?String(profile.id_card).replace(/^(.{3}).*(.{2})$/,'$1****$2'):'（未填写）'" disabled/></el-form-item><el-form-item label="职位"><el-input :model-value="profile.job_title||'（未填写）'" disabled/></el-form-item><el-form-item label="所属部门"><el-input :model-value="profile.dept_name||'（未加入部门）'" disabled/></el-form-item><el-form-item label="角色"><el-input :model-value="profile.role_name||roleNames[profile.role]||profile.role" disabled/></el-form-item></el-form><p class="form-tip">姓名、手机号和头像可以自己修改（姓名、手机号需上一级审核后生效）。工号、证件号、职位由经理或管理员在“用户管理”中修改，所属部门由负责人在“部门管理”中调动，角色和权限由管理员维护；个人 ID 在“个人信息”里修改。</p><p v-if="['admin','manager','operator'].includes(String(auth.user?.username))" class="form-tip" style="color:#d48a22">正式使用前请修改初始密码。</p></div><template #footer><el-button @click="profileOpen=false">取消</el-button><el-button type="primary" :loading="profileLoading" @click="saveProfile">保存</el-button></template></el-dialog>
      <el-dialog v-model="overviewOpen" title="个人信息" width="520px"><div v-loading="overviewLoading"><div class="profile-avatar"><el-avatar :size="72" :src="overview.avatar_url">{{(overview.real_name||'U').slice(0,1)}}</el-avatar><div><b>{{overview.real_name||overview.username}}</b><p>{{overview.role_name||roleNames[overview.role]||overview.role}}</p></div></div>
        <el-descriptions :column="1" border style="margin-top:14px"><el-descriptions-item label="个人 ID">{{overview.publicId||'—'}} <el-button v-if="!pidEditing&&overview.canChange" text type="primary" @click="pidEditing=true;pidValue=overview.publicId||''">修改</el-button><span v-else-if="!pidEditing" class="form-tip">下次可修改：{{overview.nextChangeAt}}</span></el-descriptions-item><el-descriptions-item label="工号">{{overview.employee_no||'—'}}</el-descriptions-item><el-descriptions-item label="部门"><template v-if="overview.departments&&overview.departments.length"><el-tag v-for="d in overview.departments" :key="d.id" size="small" effect="plain" style="margin:0 4px 2px 0">{{d.name}}</el-tag></template><span v-else>—</span></el-descriptions-item><el-descriptions-item label="职位">{{overview.job_title||'—'}}</el-descriptions-item><el-descriptions-item label="手机号">{{overview.phone||'—'}}</el-descriptions-item><el-descriptions-item label="账号状态">{{Number(overview.status)?'正常':'已停用'}}</el-descriptions-item></el-descriptions>
        <div v-if="pidEditing" style="margin-top:12px;display:flex;gap:8px"><el-input v-model="pidValue" maxlength="20" placeholder="6 到 20 位英文字母和数字，需同时含字母和数字"/><el-button type="primary" @click="savePublicId">保存</el-button><el-button @click="pidEditing=false">取消</el-button></div>
        <p class="form-tip">每 30 个自然日只能修改一次个人 ID；旧 ID 释放后冻结 30 天。个人 ID 可用于登录。</p></div></el-dialog>
      <el-dialog v-model="pwdOpen" title="修改密码" width="440px"><el-form label-position="top"><el-form-item label="当前密码"><el-input v-model="pwd.oldPassword" type="password" show-password autocomplete="current-password"/></el-form-item><el-form-item label="新密码"><el-input v-model="pwd.newPassword" type="password" show-password autocomplete="new-password" placeholder="至少 8 位，含字母和数字"/></el-form-item><el-form-item label="确认新密码"><el-input v-model="pwd.confirm" type="password" show-password autocomplete="new-password"/></el-form-item></el-form><template #footer><el-button @click="pwdOpen=false">取消</el-button><el-button type="primary" :loading="pwdLoading" @click="savePassword">确认修改</el-button></template></el-dialog>
  </div>
</template>
