import { createRouter, createWebHistory } from 'vue-router'
import { useAuth } from '../stores/auth'
import LoginView from '../views/LoginView.vue'
import ChangePasswordView from '../views/ChangePasswordView.vue'
import MainLayout from '../layouts/MainLayout.vue'
import DashboardView from '../views/DashboardView.vue'
import OrdersView from '../views/OrdersView.vue'
import ResourceView from '../views/ResourceView.vue'
import ApprovalsView from '../views/ApprovalsView.vue'
import InventoryView from '../views/InventoryView.vue'
import NotificationsView from '../views/NotificationsView.vue'
import ReportsView from '../views/ReportsView.vue'
import UsersView from '../views/UsersView.vue'
import ForbiddenView from '../views/ForbiddenView.vue'
import AuditLogsView from '../views/AuditLogsView.vue'
import DepartmentsView from '../views/DepartmentsView.vue'
import ChangeRequestsView from '../views/ChangeRequestsView.vue'
import ChatView from '../views/ChatView.vue'
import MailView from '../views/MailView.vue'
import CloudView from '../views/CloudView.vue'
import RolesView from '../views/RolesView.vue'

declare module 'vue-router' {
  interface RouteMeta { title?: string; type?: 'PURCHASE'|'SALE'; resource?: string; permission?: string; permissions?: string[]; adminOnly?: boolean }
}
const router=createRouter({history:createWebHistory(),routes:[
  {path:'/login',component:LoginView},
  {path:'/change-password',component:ChangePasswordView},
  {path:'/',component:MainLayout,children:[
    {path:'',redirect:'/dashboard'},
    {path:'dashboard',component:DashboardView,meta:{title:'运营工作台',permission:'dashboard:view'}},
    {path:'purchase-returns',component:()=>import('../views/ReturnsView.vue'),meta:{title:'退货记录',permissions:['purchase:return']}},
    {path:'purchase',component:OrdersView,meta:{title:'采购管理',type:'PURCHASE',permissions:['purchase:view','purchase:create','purchase:edit','purchase:submit','purchase:cancel','purchase:delete','purchase:inbound','purchase:history']}},
    {path:'sales',component:OrdersView,meta:{title:'销售管理',type:'SALE',permissions:['sale:view','sale:create','sale:edit','sale:submit','sale:cancel','sale:delete','sale:outbound','sale:history']}},
    {path:'approvals',component:ApprovalsView,meta:{title:'审批中心',permissions:['approval:view','approval:approve','approval:reject']}},
    {path:'inventory',component:InventoryView,meta:{title:'库存中心',permissions:['inventory:view','inventory:movement','inventory:warning']}},
    {path:'products',component:ResourceView,meta:{title:'商品资料',resource:'products',permissions:['product:view','product:create','product:edit','product:delete','product:enable','product:history']}},
    {path:'partners',component:ResourceView,meta:{title:'合作伙伴',resource:'partners',permissions:['partner:view','partner:create','partner:edit','partner:delete','partner:enable']}},
    {path:'warehouses',component:ResourceView,meta:{title:'仓库管理',resource:'warehouses',permissions:['warehouse:view','warehouse:create','warehouse:edit','warehouse:delete','warehouse:enable']}},
    {path:'notifications',component:NotificationsView,meta:{title:'通知中心',permissions:['notification:view','notification:read']}},
    {path:'reports',component:ReportsView,meta:{title:'报表中心',permissions:['report:view','report:export']}},
    {path:'users',component:UsersView,meta:{title:'用户管理',permissions:['user:view','user:create','user:edit','user:disable','user:reset_pwd','user:assign_role','user:assign_perm']}},
    {path:'departments',component:DepartmentsView,meta:{title:'部门管理',permissions:['department:view','department:create','department:edit','department:delete']}},
    {path:'cloud',component:CloudView,meta:{title:'云上云',permission:'cloud:view'}},
    {path:'mail',component:MailView,meta:{title:'站内信',permission:'mail:view'}},
    {path:'chat',component:ChatView,meta:{title:'群组空间',permission:'chat:view'}},
    {path:'change-requests',component:ChangeRequestsView,meta:{title:'资料审批'}},
    {path:'roles',component:RolesView,meta:{title:'角色管理',adminOnly:true}},
    {path:'audit-logs',component:AuditLogsView,meta:{title:'操作日志',adminOnly:true}},
    {path:'forbidden',component:ForbiddenView,meta:{title:'无权访问'}}
  ]},
  {path:'/:pathMatch(.*)*',redirect:'/dashboard'}
]})
function firstAccessiblePath(auth:ReturnType<typeof useAuth>){const paths=[['/dashboard',['dashboard:view']],['/purchase',['purchase:view','purchase:create','purchase:edit','purchase:submit','purchase:cancel','purchase:delete','purchase:inbound','purchase:history']],['/sales',['sale:view','sale:create','sale:edit','sale:submit','sale:cancel','sale:delete','sale:outbound','sale:history']],['/approvals',['approval:view','approval:approve','approval:reject']],['/inventory',['inventory:view','inventory:movement','inventory:warning']],['/products',['product:view','product:create','product:edit','product:delete','product:enable','product:history']],['/partners',['partner:view','partner:create','partner:edit','partner:delete','partner:enable']],['/warehouses',['warehouse:view','warehouse:create','warehouse:edit','warehouse:delete','warehouse:enable']],['/notifications',['notification:view','notification:read']],['/reports',['report:view','report:export']],['/users',['user:view','user:create','user:edit','user:disable','user:reset_pwd','user:assign_role','user:assign_perm']]] as [string,string[]][];return paths.find(([,permissions])=>auth.hasAnyPermission(permissions))?.[0]||(auth.user?.role==='ADMIN'?'/audit-logs':'/forbidden')}
router.beforeEach(async to=>{
  const auth=useAuth()
  // 锁屏期间被刷新或在新标签页打开：不允许直接进入，必须重新登录
  try{if(localStorage.getItem('scm_locked')==='1'){localStorage.removeItem('scm_locked');auth.logout();if(to.path!=='/login')return '/login?locked=1'}}catch{}
  if(auth.token&&!auth.user){try{await auth.load()}catch{auth.logout()}}
  if(to.path!=='/login'&&to.path!=='/change-password'&&!auth.token)return '/login'
  if(to.path==='/login'&&auth.token)return auth.user?.mustChangePassword?'/change-password':firstAccessiblePath(auth)
  if(to.path==='/dashboard'&&auth.user&&!auth.hasPermission('dashboard:view'))return firstAccessiblePath(auth)
  if(auth.user?.mustChangePassword&&to.path!=='/change-password')return '/change-password'
  if(to.path==='/change-password'&&!auth.token)return '/login'
  if(to.meta.adminOnly&&auth.user?.role!=='ADMIN')return '/forbidden'
  if(to.meta.permission&&auth.user&&!auth.hasPermission(String(to.meta.permission)))return '/forbidden'
  if(to.meta.permissions&&auth.user&&!auth.hasAnyPermission(to.meta.permissions))return '/forbidden'
  return true
})
export default router
