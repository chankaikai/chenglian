<script setup lang="ts">
import { computed,onMounted,ref } from 'vue'
import { useRoute,useRouter } from 'vue-router'
import { useAuth } from '../stores/auth'
import { ElMessage } from 'element-plus'
import { Lock,User,ArrowRight,ShoppingCart,Box,Van,OfficeBuilding,Avatar } from '@element-plus/icons-vue'
import BrandLogo from '../components/BrandLogo.vue'
import { api } from '../api/client'
const route=useRoute(),router=useRouter(),auth=useAuth(),loading=ref(false),username=ref(''),password=ref('')
const scene=ref<HTMLElement>()
const mode=ref<'DEPT'|'ADMIN'>('DEPT'),depts=ref<any[]>([]),deptId=ref<number|null>(null)
const demoAll=[{name:'管理员',user:'admin',pass:'Admin@123',tag:'全域管理',tone:'violet',mode:'ADMIN',dept:''},{name:'采购业务员',user:'cg_clerk',pass:'Purchase@123',tag:'采购部',tone:'blue',mode:'DEPT',dept:'采购部'},{name:'销售业务员',user:'xs_clerk',pass:'Sales@123',tag:'销售部',tone:'cyan',mode:'DEPT',dept:'销售部'},{name:'仓储业务员',user:'operator',pass:'Operator@123',tag:'仓储部',tone:'violet',mode:'DEPT',dept:'仓储部'},{name:'仓储经理',user:'manager',pass:'Manager@123',tag:'仓储部 · 经理',tone:'blue',mode:'DEPT',dept:'仓储部'}]
const demos=computed(()=>demoAll.filter(d=>d.mode===mode.value))
const bizIcons:any={PURCHASE:ShoppingCart,SALES:Van,WAREHOUSE:Box,GENERAL:OfficeBuilding},bizNames:any={PURCHASE:'采购',SALES:'销售',WAREHOUSE:'仓储',GENERAL:'综合'}
function switchMode(m:'DEPT'|'ADMIN'){if(mode.value===m)return;mode.value=m;username.value='';password.value=''}
onMounted(()=>{api<any[]>('get','/auth/departments').then(r=>{depts.value=r}).catch(()=>{});if(route.query.locked)ElMessage.warning({message:'系统处于锁定状态时页面被刷新，为了保护账号安全，请重新登录',duration:6000})})
function fill(d:any){username.value=d.user;password.value=d.pass;if(d.dept){const m=depts.value.find((x:any)=>x.name===d.dept);if(m)deptId.value=m.id}}
function moveScene(event:PointerEvent){if(!scene.value||window.matchMedia('(prefers-reduced-motion: reduce)').matches)return;const rect=scene.value.getBoundingClientRect(),x=(event.clientX-rect.left)/rect.width-.5,y=(event.clientY-rect.top)/rect.height-.5;scene.value.style.setProperty('--parallax-near-x',`${(x*7).toFixed(1)}px`);scene.value.style.setProperty('--parallax-near-y',`${(y*5).toFixed(1)}px`);scene.value.style.setProperty('--parallax-far-x',`${(x*-4).toFixed(1)}px`);scene.value.style.setProperty('--parallax-far-y',`${(y*-3).toFixed(1)}px`)}
function resetScene(){if(!scene.value)return;scene.value.style.setProperty('--parallax-near-x','0px');scene.value.style.setProperty('--parallax-near-y','0px');scene.value.style.setProperty('--parallax-far-x','0px');scene.value.style.setProperty('--parallax-far-y','0px')}
async function submit(){if(mode.value==='DEPT'&&!deptId.value){ElMessage.warning('请先选择你所在的部门');return}if(!username.value||!password.value){ElMessage.warning('请输入账号和密码');return}loading.value=true;try{await auth.login(username.value,password.value,mode.value,mode.value==='DEPT'?deptId.value:null);if(auth.user?.mustChangePassword){ElMessage.info('首次登录，请先修改密码');router.replace('/change-password')}else{ElMessage.success('欢迎回来，'+(auth.user?.realName||username.value));router.replace('/dashboard')}}finally{loading.value=false}}
</script>
<template>
  <main class="login-page">
    <div class="ambient ambient-one"></div><div class="ambient ambient-two"></div><div class="ambient ambient-three"></div><div class="orb orb-one"></div><div class="orb orb-two"></div>
    <div class="login-brand"><div class="brand-mark"><BrandLogo :size="30" light/></div><div><b>澄链</b><span>SUPPLY CHAIN COLLABORATION</span></div></div>
    <div class="login-layout">
      <section class="welcome-copy">
        <div class="welcome-kicker"><span></span> CONNECT · OPTIMIZE · GROW</div>
        <h1>让每一环<br/><em>清晰协同</em></h1>
        <p>从采购计划到销售交付，连接供应链每一个关键节点。</p>
        <div ref="scene" class="supply-scene" aria-hidden="true" @pointermove="moveScene" @pointerleave="resetScene">
          <svg class="supply-routes" viewBox="0 0 560 220" preserveAspectRatio="none">
            <defs><linearGradient id="supply-route-gradient" x1="0" x2="1"><stop offset="0" stop-color="#4F5FDB" stop-opacity=".12"/><stop offset=".5" stop-color="#5B80DF" stop-opacity=".55"/><stop offset="1" stop-color="#1B9AA8" stop-opacity=".24"/></linearGradient></defs>
            <path class="route-base" d="M138 110 C184 110 198 110 238 110 M322 108 C356 108 374 58 412 58 M322 112 C359 112 376 164 412 164"/>
            <path class="route-flow" d="M138 110 C184 110 198 110 238 110 M322 108 C356 108 374 58 412 58 M322 112 C359 112 376 164 412 164"/>
          </svg>
          <div class="scene-node scene-node-purchase"><span class="scene-node-icon"><el-icon><ShoppingCart/></el-icon></span><span><b>采购协同</b><small>计划 · 订单</small></span></div>
          <div class="scene-core"><div class="scene-core-orbit"></div><div class="scene-core-mark"><BrandLogo :size="40" light/></div><span>数据中枢</span></div>
          <div class="scene-node scene-node-stock"><span class="scene-node-icon scene-node-icon-cyan"><el-icon><Box/></el-icon></span><span><b>智能仓储</b><small>批次 · 库存</small></span></div>
          <div class="scene-node scene-node-delivery"><span class="scene-node-icon scene-node-icon-violet"><el-icon><Van/></el-icon></span><span><b>销售交付</b><small>订单 · 出库</small></span></div>
          <div class="scene-live"><i></i>链路实时同步</div>
        </div>
        <div class="welcome-stats"><div><b>01</b><span>统一业务视图</span></div><i></i><div><b>02</b><span>全程库存追溯</span></div><i></i><div><b>03</b><span>智能协同决策</span></div></div>
      </section>
      <section class="login-card glass-panel"><div class="login-card-glow"></div><div class="login-card-content" :class="'mode-'+mode.toLowerCase()"><div class="login-heading"><div class="login-icon"><BrandLogo :size="38"/></div><span class="login-kicker">{{mode==='ADMIN'?'ADMIN CONSOLE':'DEPARTMENT WORKSPACE'}}</span><h2>{{mode==='ADMIN'?'管理员登录':'部门登录'}}</h2><p>{{mode==='ADMIN'?'进入系统管理与全局配置':'选择你的部门，进入本部门业务空间'}}</p></div>
        <div class="mode-switch" :class="'on-'+mode.toLowerCase()" role="tablist"><span class="mode-thumb"></span><button type="button" role="tab" :aria-selected="mode==='DEPT'" @click="switchMode('DEPT')"><el-icon><OfficeBuilding/></el-icon>部门登录</button><button type="button" role="tab" :aria-selected="mode==='ADMIN'" @click="switchMode('ADMIN')"><el-icon><Avatar/></el-icon>管理员登录</button></div>
        <transition name="dept-fade"><div v-if="mode==='DEPT'" class="dept-picker"><label>所在部门</label><div class="dept-grid"><button v-for="(d,i) in depts" :key="d.id" type="button" class="dept-chip" :class="[{active:deptId===d.id},'biz-'+String(d.biz_type).toLowerCase()]" :style="{animationDelay:(i*60)+'ms'}" @click="deptId=d.id"><el-icon :size="20"><component :is="bizIcons[d.biz_type]||OfficeBuilding"/></el-icon><b>{{d.name}}</b><small>{{bizNames[d.biz_type]||'综合'}}</small></button><div v-if="!depts.length" class="dept-empty">正在加载部门…</div></div></div></transition>
        <el-form class="login-form" @submit.prevent="submit"><label>账号</label><el-input v-model="username" size="large" placeholder="用户名 / 手机号 / 个人 ID" autocomplete="username"><template #prefix><el-icon><User/></el-icon></template></el-input><label>密码</label><el-input v-model="password" size="large" type="password" show-password placeholder="请输入密码" autocomplete="current-password" @keyup.enter="submit"><template #prefix><el-icon><Lock/></el-icon></template></el-input><el-button class="login-submit" type="primary" size="large" :loading="loading" @click="submit">进入工作台 <el-icon><ArrowRight/></el-icon></el-button></el-form>
        <div class="demo-separator"><span></span>{{mode==='ADMIN'?'管理员演示账号':'部门演示账号（点击自动选部门）'}}<span></span></div><div class="demo-users"><button v-for="d in demos" :key="d.user" :class="'demo-'+d.tone" @click="fill(d)"><span class="demo-avatar">{{d.name.slice(0,1)}}</span><span><b>{{d.name}}</b><small>{{d.tag}}</small></span><el-icon><ArrowRight/></el-icon></button></div>
        <div class="login-foot"><el-icon><Lock/></el-icon>加密连接 · 权限按角色动态分配</div>
      </div></section>
    </div>
    <footer class="login-footer"><span>© 2026 澄链供应链协同平台</span><span>ASIA / SHANGHAI · UTC+8</span></footer>
  </main>
</template>
<style>
.login-icon{display:grid;place-items:center}
.login-card{animation:login-rise .7s cubic-bezier(.2,.8,.2,1) both}
@keyframes login-rise{from{opacity:0;transform:translateY(26px) scale(.97)}to{opacity:1;transform:none}}
.welcome-copy{animation:login-slide .8s cubic-bezier(.2,.8,.2,1) both}
@keyframes login-slide{from{opacity:0;transform:translateX(-28px)}to{opacity:1;transform:none}}
.mode-switch{position:relative;display:grid;grid-template-columns:1fr 1fr;padding:4px;margin:2px 0 16px;border-radius:14px;background:rgba(95,110,200,.09);border:1px solid rgba(95,110,200,.12)}
.mode-switch button{position:relative;z-index:1;display:flex;align-items:center;justify-content:center;gap:6px;padding:10px 6px;border:0;background:none;font:inherit;font-size:13px;font-weight:600;color:#7a86a6;cursor:pointer;transition:color .25s}
.mode-switch button[aria-selected=true]{color:#fff}
.mode-thumb{position:absolute;top:4px;bottom:4px;left:4px;width:calc(50% - 4px);border-radius:11px;background:linear-gradient(135deg,#5B6CF0,#3F8FE0);box-shadow:0 6px 16px rgba(80,100,230,.35);transition:transform .35s cubic-bezier(.3,1.2,.4,1),background .35s}
.mode-switch.on-admin .mode-thumb{transform:translateX(100%);background:linear-gradient(135deg,#8B5CF0,#B06BE8);box-shadow:0 6px 16px rgba(140,90,230,.35)}
.dept-picker label{display:block;margin:2px 0 8px;font-size:12px;color:#6b7694;font-weight:600}
.dept-grid{display:grid;grid-template-columns:repeat(2,1fr);gap:9px;margin-bottom:12px}
.dept-chip{display:grid;grid-template-columns:auto 1fr;grid-template-rows:auto auto;column-gap:10px;align-items:center;text-align:left;padding:10px 12px;border-radius:14px;border:1.5px solid #e3e8f6;background:#fff;cursor:pointer;font:inherit;transition:all .22s;opacity:0;animation:chip-in .45s ease forwards}
.dept-chip .el-icon{grid-row:1/3;width:36px;height:36px;border-radius:11px;display:grid;place-items:center;color:#5B6CF0;background:#eef1ff;transition:all .22s}
.dept-chip b{font-size:13px;color:#26334f}.dept-chip small{font-size:10px;color:#98a3bb;letter-spacing:.5px}
.dept-chip:hover{transform:translateY(-2px);box-shadow:0 8px 20px rgba(80,100,200,.14);border-color:#c9d3ff}
.dept-chip.active{border-color:#5B6CF0;background:linear-gradient(135deg,#f3f5ff,#eefaff);box-shadow:0 8px 22px rgba(80,100,230,.2)}
.dept-chip.active .el-icon{color:#fff;background:linear-gradient(135deg,#5B6CF0,#1FB8C4);transform:scale(1.06) rotate(-4deg)}
.dept-chip.biz-sales .el-icon{color:#1B9AA8;background:#e6f8fa}.dept-chip.biz-warehouse .el-icon{color:#9B7BF0;background:#f1ecfd}.dept-chip.biz-general .el-icon{color:#8792ab;background:#f0f2f7}
.dept-chip.active.biz-sales .el-icon,.dept-chip.active.biz-warehouse .el-icon,.dept-chip.active.biz-general .el-icon{color:#fff;background:linear-gradient(135deg,#5B6CF0,#1FB8C4)}
@keyframes chip-in{from{opacity:0;transform:translateY(10px) scale(.96)}to{opacity:1;transform:none}}
.dept-empty{grid-column:1/-1;text-align:center;font-size:12px;color:#98a3bb;padding:10px}
.dept-fade-enter-active,.dept-fade-leave-active{transition:all .3s ease;max-height:300px;overflow:hidden}
.dept-fade-enter-from,.dept-fade-leave-to{opacity:0;max-height:0;transform:translateY(-8px)}
.mode-admin .login-submit{background:linear-gradient(135deg,#8B5CF0,#B06BE8)!important;border-color:transparent!important}
.login-submit{position:relative;overflow:hidden}
.login-submit::after{content:"";position:absolute;top:0;left:-60%;width:40%;height:100%;background:linear-gradient(100deg,transparent,rgba(255,255,255,.45),transparent);transform:skewX(-20deg);animation:btn-shine 3.6s ease-in-out infinite}
@keyframes btn-shine{0%,60%{left:-60%}100%{left:140%}}
@media(prefers-reduced-motion:reduce){.login-card,.welcome-copy,.dept-chip,.login-submit::after{animation:none!important;opacity:1}}
</style>
