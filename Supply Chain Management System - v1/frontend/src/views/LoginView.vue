<script setup lang="ts">
import { onMounted,ref } from 'vue'
import { useRoute,useRouter } from 'vue-router'
import { useAuth } from '../stores/auth'
import { ElMessage } from 'element-plus'
import { Lock,User,ArrowRight,Connection,ShoppingCart,Box,Van } from '@element-plus/icons-vue'
const route=useRoute(),router=useRouter(),auth=useAuth(),loading=ref(false),username=ref(''),password=ref('')
const scene=ref<HTMLElement>()
const demos=[{name:'管理员',user:'admin',pass:'Admin@123',tag:'全域管理',tone:'violet'},{name:'运营经理',user:'manager',pass:'Manager@123',tag:'审核决策',tone:'blue'},{name:'业务专员',user:'operator',pass:'Operator@123',tag:'业务执行',tone:'cyan'}]
onMounted(()=>{if(route.query.locked)ElMessage.warning({message:'系统处于锁定状态时页面被刷新，为了保护账号安全，请重新登录',duration:6000})})
function fill(d:any){username.value=d.user;password.value=d.pass}
function moveScene(event:PointerEvent){if(!scene.value||window.matchMedia('(prefers-reduced-motion: reduce)').matches)return;const rect=scene.value.getBoundingClientRect(),x=(event.clientX-rect.left)/rect.width-.5,y=(event.clientY-rect.top)/rect.height-.5;scene.value.style.setProperty('--parallax-near-x',`${(x*7).toFixed(1)}px`);scene.value.style.setProperty('--parallax-near-y',`${(y*5).toFixed(1)}px`);scene.value.style.setProperty('--parallax-far-x',`${(x*-4).toFixed(1)}px`);scene.value.style.setProperty('--parallax-far-y',`${(y*-3).toFixed(1)}px`)}
function resetScene(){if(!scene.value)return;scene.value.style.setProperty('--parallax-near-x','0px');scene.value.style.setProperty('--parallax-near-y','0px');scene.value.style.setProperty('--parallax-far-x','0px');scene.value.style.setProperty('--parallax-far-y','0px')}
async function submit(){if(!username.value||!password.value){ElMessage.warning('请输入账号和密码');return}loading.value=true;try{await auth.login(username.value,password.value);if(auth.user?.mustChangePassword){ElMessage.info('首次登录，请先修改密码');router.replace('/change-password')}else{ElMessage.success('欢迎回来，'+(auth.user?.realName||username.value));router.replace('/dashboard')}}finally{loading.value=false}}
</script>
<template>
  <main class="login-page">
    <div class="ambient ambient-one"></div><div class="ambient ambient-two"></div><div class="ambient ambient-three"></div><div class="orb orb-one"></div><div class="orb orb-two"></div>
    <div class="login-brand"><div class="brand-mark">澄</div><div><b>澄链</b><span>SUPPLY CHAIN COLLABORATION</span></div></div>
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
          <div class="scene-core"><div class="scene-core-orbit"></div><div class="scene-core-mark">澄</div><span>数据中枢</span></div>
          <div class="scene-node scene-node-stock"><span class="scene-node-icon scene-node-icon-cyan"><el-icon><Box/></el-icon></span><span><b>智能仓储</b><small>批次 · 库存</small></span></div>
          <div class="scene-node scene-node-delivery"><span class="scene-node-icon scene-node-icon-violet"><el-icon><Van/></el-icon></span><span><b>销售交付</b><small>订单 · 出库</small></span></div>
          <div class="scene-live"><i></i>链路实时同步</div>
        </div>
        <div class="welcome-stats"><div><b>01</b><span>统一业务视图</span></div><i></i><div><b>02</b><span>全程库存追溯</span></div><i></i><div><b>03</b><span>智能协同决策</span></div></div>
      </section>
      <section class="login-card glass-panel"><div class="login-card-glow"></div><div class="login-card-content"><div class="login-heading"><div class="login-icon"><el-icon><Connection/></el-icon></div><span class="login-kicker">SECURE WORKSPACE</span><h2>欢迎回来</h2><p>登录您的协同工作空间</p></div>
        <el-form class="login-form" @submit.prevent="submit"><label>账号</label><el-input v-model="username" size="large" placeholder="用户名 / 手机号 / 个人 ID" autocomplete="username"><template #prefix><el-icon><User/></el-icon></template></el-input><label>密码</label><el-input v-model="password" size="large" type="password" show-password placeholder="请输入密码" autocomplete="current-password" @keyup.enter="submit"><template #prefix><el-icon><Lock/></el-icon></template></el-input><el-button class="login-submit" type="primary" size="large" :loading="loading" @click="submit">进入工作台 <el-icon><ArrowRight/></el-icon></el-button></el-form>
        <div class="demo-separator"><span></span>演示账号快捷填充<span></span></div><div class="demo-users"><button v-for="d in demos" :key="d.user" :class="'demo-'+d.tone" @click="fill(d)"><span class="demo-avatar">{{d.name.slice(0,1)}}</span><span><b>{{d.name}}</b><small>{{d.tag}}</small></span><el-icon><ArrowRight/></el-icon></button></div>
        <div class="login-foot"><el-icon><Lock/></el-icon>加密连接 · 权限按角色动态分配</div>
      </div></section>
    </div>
    <footer class="login-footer"><span>© 2026 澄链供应链协同平台</span><span>ASIA / SHANGHAI · UTC+8</span></footer>
  </main>
</template>
