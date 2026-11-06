<script setup lang="ts">
import { computed,onMounted,onBeforeUnmount,ref } from 'vue'
import * as echarts from 'echarts'
import { api } from '../api/client'
import { ElMessage } from 'element-plus'
import { useAuth } from '../stores/auth'
import { useRouter } from 'vue-router'
import { ShoppingCart,Van,Box,Warning,Stamp,Plus,ArrowRight,ArrowUp as ArrowUpRight,ArrowDown as ArrowDownRight,Refresh } from '@element-plus/icons-vue'
const auth=useAuth(),router=useRouter(),metrics=ref<any>({}),trend=ref<any[]>([]),activities=ref<any[]>([]),low=ref<any[]>([]),loading=ref(true),chartEl=ref<HTMLElement>(),chart=ref<echarts.ECharts>()
const greeting=computed(()=>{const hour=new Date().getHours();return hour<5?'夜深了':hour<11?'早上好':hour<14?'中午好':hour<18?'下午好':'晚上好'})
const cards=computed(()=>[{label:'待审批采购',value:metrics.value.purchasePending??0,foot:'采购申请等待决策',icon:ShoppingCart,color:'#7180ff',path:'/purchase',query:{view:'pending'},permission:'purchase:view'},{label:'待审批销售',value:metrics.value.salePending??0,foot:'销售订单等待决策',icon:Van,color:'#29b9c7',path:'/sales',query:{view:'pending'},permission:'sale:view'},{label:'库存 SKU',value:metrics.value.inventorySku??0,foot:'当前有库存的商品种类',icon:Box,color:'#a078f4',path:'/inventory',permission:'inventory:view'},{label:'库存资产估值',value:'¥ '+Number(metrics.value.inventoryValue||0).toLocaleString('zh-CN',{maximumFractionDigits:0}),foot:`${metrics.value.lowStock||0} 项商品低于安全库存`,icon:Warning,color:'#f0a94e',path:'/inventory',permission:'inventory:view'}])
const shortcuts=computed(()=>{const actions:any[]=[];if(auth.hasPermission('purchase:create'))actions.push({label:'新建采购',description:'创建采购草稿',icon:ShoppingCart,path:'/purchase',query:{view:'draft',action:'create'}});if(auth.hasAnyPermission(['approval:view','approval:approve','approval:reject']))actions.push({label:'审批待办',description:'处理待审批订单',icon:Stamp,path:'/approvals'});if(auth.hasPermission('purchase:inbound'))actions.push({label:'采购入库',description:'登记到货并生成批次',icon:Box,path:'/purchase',query:{view:'inbound'}});if(auth.hasPermission('sale:create'))actions.push({label:'新建销售',description:'创建销售订单草稿',icon:Plus,path:'/sales',query:{view:'draft',action:'create'}});if(auth.hasPermission('sale:outbound'))actions.push({label:'FIFO 出库',description:'按批次顺序完成出库',icon:Van,path:'/sales',query:{view:'inbound'}});if(auth.hasAnyPermission(['inventory:view','inventory:movement']))actions.push({label:'库存中心',description:'查看余额、批次与流水',icon:Box,path:'/inventory'});return actions})
function openCard(card:any){if(auth.hasPermission(card.permission))router.push({path:card.path,query:card.query})}
function openShortcut(action:any){router.push({path:action.path,query:action.query})}
async function load(){loading.value=true;try{const d:any=await api('get','/dashboard');metrics.value=d.metrics;trend.value=d.trend||[];activities.value=d.activities||[];low.value=d.lowStockItems||[];render()}finally{loading.value=false}}
function render(){if(!chartEl.value)return;chart.value?.dispose();chart.value=echarts.init(chartEl.value);chart.value.setOption({grid:{left:34,right:18,top:20,bottom:26},tooltip:{trigger:'axis',backgroundColor:'rgba(255,255,255,0.97)',borderColor:'#DDE4F0',textStyle:{color:'#26334F'},extraCssText:'backdrop-filter:blur(20px);border-radius:12px;box-shadow:0 12px 36px rgba(42,62,112,.16)'},legend:{top:0,right:0,itemWidth:8,itemHeight:8,textStyle:{fontSize:10,color:'#64718B'}},xAxis:{type:'category',data:trend.value.map(x=>x.movement_day),axisLine:{show:false},axisTick:{show:false},axisLabel:{color:'#77839A',fontSize:10}},yAxis:{type:'value',splitLine:{lineStyle:{color:'#E5EAF3',type:'dashed'}},axisLabel:{color:'#77839A',fontSize:10}},series:[{name:'入库',type:'line',smooth:true,data:trend.value.map(x=>x.inbound),symbolSize:6,lineStyle:{width:3,color:'#667cff'},itemStyle:{color:'#667cff'},areaStyle:{color:new echarts.graphic.LinearGradient(0,0,0,1,[{offset:0,color:'#788dff35'},{offset:1,color:'#788dff00'}])}},{name:'出库',type:'line',smooth:true,data:trend.value.map(x=>x.outbound),symbolSize:6,lineStyle:{width:3,color:'#2dbfc6'},itemStyle:{color:'#2dbfc6'}}]})}

// ---- 协作提醒（来自统一的角标接口）
const badges=ref<any>({chat:0,mail:0,approvals:0,notifications:0})
const collab=computed(()=>[
  {label:'未读群消息',value:badges.value.chat,path:'/chat',color:'#536dfe',show:auth.hasPermission('chat:view')},
  {label:'未读站内信',value:badges.value.mail,path:'/mail',color:'#20b8cd',show:auth.hasPermission('mail:view')},
  {label:'待处理审批',value:badges.value.approvals,path:'/approvals',color:'#f0a23b',show:auth.hasAnyPermission(['approval:view','approval:approve','approval:reject'])},
  {label:'未读通知',value:badges.value.notifications,path:'/notifications',color:'#8668f7',show:auth.hasAnyPermission(['notification:view','notification:read'])}].filter(x=>x.show))
async function loadBadges(){try{badges.value=await api('get','/badges')}catch{}}
function onBadges(e:Event){badges.value={...badges.value,...(e as CustomEvent).detail}}

// ---- 我的快捷方式
const catalog=[
  {label:'采购管理',path:'/purchase',perms:['purchase:view','purchase:create']},{label:'销售管理',path:'/sales',perms:['sale:view','sale:create']},{label:'库存中心',path:'/inventory',perms:['inventory:view']},
  {label:'审批中心',path:'/approvals',perms:['approval:view','approval:approve']},{label:'资料审批',path:'/change-requests',perms:[],always:true},{label:'商品资料',path:'/products',perms:['product:view']},
  {label:'合作伙伴',path:'/partners',perms:['partner:view']},{label:'仓库管理',path:'/warehouses',perms:['warehouse:view']},{label:'报表中心',path:'/reports',perms:['report:view','report:export']},
  {label:'群组空间',path:'/chat',perms:['chat:view']},{label:'站内信',path:'/mail',perms:['mail:view']},{label:'通知中心',path:'/notifications',perms:['notification:view','notification:read']},
  {label:'部门管理',path:'/departments',perms:['department:view']},{label:'用户管理',path:'/users',perms:['user:view']},{label:'角色管理',path:'/roles',perms:[],admin:true},{label:'操作日志',path:'/audit-logs',perms:[],admin:true}]
const available=computed(()=>catalog.filter((c:any)=>c.always||(c.admin?auth.user?.role==='ADMIN':auth.hasAnyPermission(c.perms))))
const myShortcuts=ref<any[]>([]),scOpen=ref(false),scDraft=ref<any[]>([]),scSaving=ref(false)
const palette=['#536dfe','#20b8cd','#2eb67d','#f0a23b','#e5595f','#8668f7']
async function loadShortcuts(){try{const d:any=await api('get','/shortcuts');myShortcuts.value=d.items}catch{}}
function openShortcutEditor(){scDraft.value=myShortcuts.value.map(x=>({label:x.label,path:x.path,color:x.color||palette[0]}));scOpen.value=true}
function has(path:string){return scDraft.value.some(x=>x.path===path)}
function toggleShortcut(c:any){const i=scDraft.value.findIndex(x=>x.path===c.path);if(i>=0)scDraft.value.splice(i,1);else{if(scDraft.value.length>=12){ElMessage.warning('最多添加 12 个快捷方式');return}scDraft.value.push({label:c.label,path:c.path,color:palette[scDraft.value.length%palette.length]})}}
function moveShortcut(i:number,d:number){const j=i+d;if(j<0||j>=scDraft.value.length)return;const t=scDraft.value[i];scDraft.value[i]=scDraft.value[j];scDraft.value[j]=t}
async function saveShortcuts(){scSaving.value=true;try{const d:any=await api('put','/shortcuts',{items:scDraft.value});myShortcuts.value=d.items;scOpen.value=false;ElMessage.success('快捷方式已保存')}catch{}finally{scSaving.value=false}}
function resize(){chart.value?.resize()}
onMounted(()=>{load();loadBadges();loadShortcuts();window.addEventListener('resize',resize);window.addEventListener('scm-badges',onBadges)});onBeforeUnmount(()=>{window.removeEventListener('resize',resize);window.removeEventListener('scm-badges',onBadges);chart.value?.dispose()})
</script>
<template><div class="page" v-loading="loading"><div class="page-head"><div><h2>{{greeting}}，{{auth.user?.realName}} <span style="font-size:17px">✦</span></h2><p>供应链运转状态一览 · 今日关键指标与动态</p></div><el-button class="soft-button" @click="load"><el-icon><Refresh/></el-icon> 刷新数据</el-button></div>
  <div class="metric-grid"><div v-for="c in cards" :key="c.label" class="metric-card" :class="{'metric-clickable':auth.hasPermission(c.permission)}" :style="{'--accent':c.color}" :role="auth.hasPermission(c.permission)?'button':undefined" :tabindex="auth.hasPermission(c.permission)?0:undefined" @click="openCard(c)" @keydown.enter.space.prevent="openCard(c)"><div class="metric-top"><span>{{c.label}}</span><span class="metric-icon"><el-icon><component :is="c.icon"/></el-icon></span></div><div class="metric-value">{{c.value}}</div><div class="metric-foot">{{c.foot}}</div></div></div>
  <div v-if="collab.length" class="collab-row"><div v-for="c in collab" :key="c.label" class="collab-card" :style="{'--accent':c.color}" role="button" tabindex="0" @click="router.push(c.path)" @keydown.enter="router.push(c.path)"><span class="collab-num">{{c.value}}</span><span class="collab-label">{{c.label}}</span></div></div>
  <section class="section-card my-shortcuts"><div class="card-head"><div><h3>我的快捷方式</h3><span>把常用功能放在这里，一键进入，只有你自己能看到</span></div><el-button text type="primary" @click="openShortcutEditor">管理</el-button></div>
    <div v-if="myShortcuts.length" class="my-sc-grid"><button v-for="x in myShortcuts" :key="x.id" class="my-sc" @click="router.push(x.path)"><span class="my-sc-icon" :style="{background:x.color||'#536dfe'}">{{String(x.label).slice(0,1)}}</span><span class="my-sc-name">{{x.label}}</span></button></div>
    <div v-else class="form-tip" style="padding:6px 2px">还没有快捷方式，点右上角“管理”添加。</div></section>
  <el-dialog v-model="scOpen" title="管理我的快捷方式" width="640px">
    <div class="sc-edit"><div><div class="form-tip" style="margin-bottom:6px">可添加的功能（点击添加或移除）</div><div class="sc-pool"><el-check-tag v-for="c in available" :key="c.path" :checked="has(c.path)" @change="toggleShortcut(c)">{{c.label}}</el-check-tag></div></div>
      <div><div class="form-tip" style="margin:12px 0 6px">已添加（可改名称、颜色和顺序，最多 12 个）</div>
        <div v-for="(x,i) in scDraft" :key="x.path" class="sc-row"><span class="my-sc-icon" :style="{background:x.color}">{{String(x.label||'?').slice(0,1)}}</span><el-input v-model="x.label" maxlength="12" style="width:160px"/><span class="sc-swatches"><i v-for="c in palette" :key="c" :style="{background:c,outline:x.color===c?'2px solid #18233f':'none'}" @click="x.color=c"></i></span><el-button text :disabled="i===0" @click="moveShortcut(i,-1)">上移</el-button><el-button text :disabled="i===scDraft.length-1" @click="moveShortcut(i,1)">下移</el-button><el-button text type="danger" @click="scDraft.splice(i,1)">移除</el-button></div>
        <div v-if="!scDraft.length" class="form-tip">尚未添加</div></div></div>
    <template #footer><el-button @click="scOpen=false">取消</el-button><el-button type="primary" :loading="scSaving" @click="saveShortcuts">保存</el-button></template>
  </el-dialog>
  <section class="workflow-launch section-card"><div class="card-head"><div><h3>协同流程快捷入口</h3><span>沿着采购、审批、入库与销售出库流程快速继续</span></div><div class="workflow-route"><span>采购</span><i>→</i><span>审批</span><i>→</i><span>入库</span><i>→</i><span>FIFO 出库</span></div></div><div v-if="shortcuts.length" class="workflow-shortcuts"><button v-for="action in shortcuts" :key="action.label" type="button" class="workflow-shortcut" @click="openShortcut(action)"><span class="workflow-shortcut-icon"><el-icon><component :is="action.icon"/></el-icon></span><span class="workflow-shortcut-copy"><b>{{action.label}}</b><small>{{action.description}}</small></span><el-icon class="workflow-shortcut-arrow"><ArrowRight/></el-icon></button></div><div v-else class="workflow-empty">当前账号没有可用的业务操作权限。</div></section>
  <div class="dashboard-grid"><section class="section-card"><div class="card-head"><div><h3>库存流转趋势</h3><span>近 7 日入库与出库数量</span></div><span class="tag-pill">实时同步</span></div><div ref="chartEl" class="chart-box"></div></section>
  <section class="section-card"><div class="card-head"><div><h3>最近库存动态</h3><span>最近记录的业务流水</span></div><el-button text type="primary" @click="$router.push('/inventory')">查看全部 →</el-button></div><div v-if="activities.length" class="activity-list"><div class="activity-item" v-for="a in activities.slice(0,6)" :key="a.id"><div class="activity-icon"><el-icon><component :is="a.movement_type==='IN'?ArrowDownRight:ArrowUpRight"/></el-icon></div><div><b>{{a.movement_type==='IN'?'采购入库':'销售出库'}} · {{a.product_name}}</b><p>{{a.ref_order_no||'库存调整'}} · {{a.warehouse_name||'仓库'}} · {{String(a.created_at||'').replace('T',' ').slice(0,16)}}</p></div><strong :style="{marginLeft:'auto',fontSize:'11px',color:a.movement_type==='IN'?'#26a574':'#de6a76'}">{{a.quantity>0?'+':''}}{{a.quantity}}</strong></div></div><div v-else class="empty-state"><b>暂无库存动态</b><span>业务执行后，库存变化会展示在这里</span></div></section></div>
  <section v-if="auth.hasPermission('inventory:warning')" class="section-card" style="margin-top:15px"><div class="card-head"><div><h3>低库存预警</h3><span>当前库存低于商品安全库存</span></div><el-button text type="primary" @click="router.push('/inventory')">库存中心 →</el-button></div><el-table v-if="low.length" :data="low" class="glass-table" style="width:100%" @row-click="router.push('/inventory')"><el-table-column prop="code" label="商品编码" width="130"/><el-table-column prop="name" label="商品名称"/><el-table-column label="当前库存"><template #default="s"><span style="color:#ed8f62;font-weight:700">{{s.row.quantity}} {{s.row.unit}}</span></template></el-table-column><el-table-column label="安全库存"><template #default="s">{{s.row.safety_stock}} {{s.row.unit}}</template></el-table-column><el-table-column label="风险"><template #default><el-tag type="warning" effect="light" round>需要补货</el-tag></template></el-table-column></el-table><div v-else class="empty-state"><b>库存水平健康</b><span>目前没有低于安全库存的商品</span></div></section>
</div></template>
<style scoped>
.collab-row{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:12px;margin-top:15px}
.collab-card{display:flex;align-items:baseline;gap:10px;padding:14px 18px;border-radius:16px;background:rgba(255,255,255,.7);border:1px solid rgba(131,148,184,.16);cursor:pointer;transition:transform .16s,box-shadow .16s}
.collab-card:hover{transform:translateY(-2px);box-shadow:0 10px 24px rgba(61,80,136,.09)}
.collab-num{font-size:26px;font-weight:700;color:var(--accent)}.collab-label{font-size:12px;color:#6f7b95}
.my-shortcuts{margin-top:15px;padding:18px 20px}
.my-sc-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(130px,1fr));gap:10px}
.my-sc{display:flex;align-items:center;gap:10px;padding:10px 12px;border-radius:14px;border:1px solid rgba(131,148,184,.16);background:rgba(255,255,255,.7);cursor:pointer;text-align:left}
.my-sc:hover{background:#fff;box-shadow:0 8px 20px rgba(61,80,136,.09)}
.my-sc-icon{width:32px;height:32px;border-radius:10px;display:grid;place-items:center;color:#fff;font-weight:700;flex:none}
.my-sc-name{font-size:12px;color:#26334f;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.sc-pool{display:flex;flex-wrap:wrap;gap:8px}
.sc-row{display:flex;align-items:center;gap:8px;margin:6px 0;flex-wrap:wrap}
.sc-swatches{display:inline-flex;gap:6px}.sc-swatches i{width:18px;height:18px;border-radius:50%;cursor:pointer;outline-offset:2px}

.workflow-launch{margin-top:15px;padding:18px 20px}
.workflow-launch .card-head{margin-bottom:13px}
.workflow-launch .card-head h3{color:#24314d}
.workflow-route{display:flex;align-items:center;gap:8px;color:#65718c;font-size:10px;white-space:nowrap}
.workflow-route i{color:#9da9c0;font-style:normal}
.workflow-shortcuts{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:9px}
.workflow-shortcut{min-width:0;display:flex;align-items:center;gap:10px;padding:11px 12px;border:1px solid rgba(131,148,184,.16);border-radius:15px;background:rgba(255,255,255,.66);text-align:left;cursor:pointer;transition:transform .16s ease,background .16s ease,border-color .16s ease,box-shadow .16s ease}
.workflow-shortcut:hover{transform:translateY(-2px);background:rgba(255,255,255,.96);border-color:rgba(79,95,219,.24);box-shadow:0 10px 24px rgba(61,80,136,.09)}
.workflow-shortcut:focus-visible{outline:3px solid rgba(79,95,219,.35);outline-offset:2px}
.workflow-shortcut-icon{width:34px;height:34px;flex:none;display:grid;place-items:center;border-radius:11px;background:#eef0ff;color:#5267d7;font-size:16px}
.workflow-shortcut-copy{min-width:0;flex:1}
.workflow-shortcut-copy b,.workflow-shortcut-copy small{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.workflow-shortcut-copy b{color:#26334f;font-size:11px}
.workflow-shortcut-copy small{margin-top:4px;color:#78849d;font-size:9px}
.workflow-shortcut-arrow{flex:none;color:#9aa6bd;font-size:12px;transition:transform .16s ease}
.workflow-shortcut:hover .workflow-shortcut-arrow{transform:translateX(2px);color:#5368d8}
.workflow-empty{padding:15px 4px;color:#69758e;font-size:11px}
@media(max-width:960px){.workflow-shortcuts{grid-template-columns:repeat(2,minmax(0,1fr))}.workflow-route{gap:5px;font-size:9px}}
@media(max-width:650px){.workflow-launch{padding:15px}.workflow-launch .card-head{align-items:flex-start;gap:9px;flex-direction:column}.workflow-route{white-space:normal}}
@media(max-width:420px){.workflow-shortcuts{grid-template-columns:1fr}}
</style>
