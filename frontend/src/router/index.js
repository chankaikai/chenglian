import { routeStart, routeDone } from '../utils/routeBar'
import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/login', component: () => import('../views/Login.vue') },
  {
    path: '/',
    component: () => import('../views/Layout.vue'),
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', meta: { title: '工作台' }, component: () => import('../views/Dashboard.vue') },
      { path: 'system/depts', meta: { title: '部门管理' }, component: () => import('../views/system/Depts.vue') },
      { path: 'settings/language', meta: { title: '语言与地区' }, component: () => import('../views/system/SettingsLanguage.vue') },
      { path: 'settings/theme', meta: { title: '主题外观' }, component: () => import('../views/system/SettingsTheme.vue') },
      { path: 'profile', meta: { title: '个人信息' }, component: () => import('../views/system/Profile.vue') },
      { path: 'cloud', meta: { title: '云上云' }, component: () => import('../views/CloudView.vue') },
      { path: 'cloud/s/:token', meta: { title: '云上云分享' }, component: () => import('../views/CloudShare.vue') },
      { path: 'nexus', meta: { title: 'Nexus 在线办公' }, component: () => import('../views/nexus/NexusView.vue') },
      { path: 'nexus/s/:token', meta: { title: 'Nexus 共享协同' }, component: () => import('../views/nexus/NexusShared.vue') },
      { path: 'nexus/edit/:id', meta: { title: 'Nexus 编辑' }, component: () => import('../views/nexus/NexusEditor.vue') },
      { path: 'mail', meta: { title: '站内信' }, component: () => import('../views/MailView.vue') },
      { path: 'handover', meta: { title: '部门文件与交接' }, component: () => import('../views/HandoverView.vue') },
      { path: 'chat', meta: { title: '群组空间' }, component: () => import('../views/ChatView.vue') },
      { path: 'messages', meta: { title: '系统通知' }, component: () => import('../views/system/Messages.vue') },
      { path: 'workflow/todo', meta: { title: '审批中心' }, component: () => import('../views/workflow/Todo.vue') },
      { path: 'data-center', meta: { title: '数据管理' }, component: () => import('../views/data/DataCenter.vue') },
      { path: 'buyer/demands', meta: { title: '需求管理', roles: ['ADMIN', 'BUYER'] }, component: () => import('../views/biz/BuyerDemands.vue') },
      { path: 'buyer/quotes', meta: { title: '报价查看', roles: ['ADMIN', 'BUYER'] }, component: () => import('../views/biz/BuyerQuotes.vue') },
      { path: 'buyer/orders', meta: { title: '订单管理', roles: ['ADMIN', 'BUYER'] }, component: () => import('../views/biz/BuyerOrders.vue') },
      { path: 'supplier/demands', meta: { title: '需求与报价', roles: ['ADMIN', 'SUPPLIER'] }, component: () => import('../views/biz/SupplierDemands.vue') },
      { path: 'supplier/quotes', meta: { title: '我的报价', roles: ['ADMIN', 'SUPPLIER'] }, component: () => import('../views/biz/SupplierQuotes.vue') },
      { path: 'supplier/orders', meta: { title: '订单接收', roles: ['ADMIN', 'SUPPLIER'] }, component: () => import('../views/biz/SupplierOrders.vue') },
      { path: 'buyer/shipments', meta: { title: '物流追踪', roles: ['ADMIN', 'BUYER'] }, component: () => import('../views/biz/BuyerShipments.vue') },
      { path: 'supplier/shipments', meta: { title: '发货管理', roles: ['ADMIN', 'SUPPLIER'] }, component: () => import('../views/biz/SupplierShipments.vue') },
      { path: 'wms/shipments', meta: { title: '发货与物流', roles: ['ADMIN', 'WH_ADMIN'] }, component: () => import('../views/biz/WmsShipments.vue') },
      { path: 'wms/inbounds', meta: { title: '入库管理', roles: ['ADMIN', 'WH_ADMIN'] }, component: () => import('../views/biz/WmsInbounds.vue') },
      { path: 'wms/outbounds', meta: { title: '出库管理', roles: ['ADMIN', 'WH_ADMIN'] }, component: () => import('../views/biz/WmsOutbounds.vue') },
      { path: 'wms/stock', meta: { title: '库存管理', roles: ['ADMIN', 'WH_ADMIN'] }, component: () => import('../views/biz/WmsStock.vue') },
      { path: 'wms/txns', meta: { title: '库存流水', roles: ['ADMIN', 'WH_ADMIN'] }, component: () => import('../views/biz/WmsTxns.vue') },
      { path: 'wms/limits', meta: { title: '库存上下限', roles: ['ADMIN', 'WH_ADMIN'] }, component: () => import('../views/biz/WmsLimits.vue') },
      { path: 'wms/exceptions', meta: { title: '异常处理', roles: ['ADMIN', 'WH_ADMIN'] }, component: () => import('../views/biz/WmsExceptions.vue') },
      { path: 'notice', meta: { title: '公告' }, component: () => import('../views/biz/NoticeView.vue') },
      { path: 'admin/suppliers', meta: { title: '供应商管理', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminSuppliers.vue') },
      { path: 'admin/quals', meta: { title: '资质审核', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminQuals.vue') },
      { path: 'admin/categories', meta: { title: '物料分类', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminCategories.vue') },
      { path: 'admin/products', meta: { title: '商品管理', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminProducts.vue') },
      { path: 'admin/skus', meta: { title: '商品 SKU', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminSkus.vue') },
      { path: 'admin/sku-suppliers', meta: { title: '供货关系', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminSkuSuppliers.vue') },
      { path: 'admin/warehouses', meta: { title: '仓库管理', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminWarehouses.vue') },
      { path: 'admin/locations', meta: { title: '库位管理', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminLocations.vue') },
      { path: 'admin/flow-rules', meta: { title: '流程配置', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminFlowRules.vue') },
      { path: 'admin/notices', meta: { title: '公告管理', roles: ['ADMIN'] }, component: () => import('../views/biz/AdminNotices.vue') },
      { path: 'system/users', meta: { title: '用户管理', roles: ['ADMIN'] }, component: () => import('../views/system/Users.vue') },
      { path: 'system/roles', meta: { title: '角色管理', roles: ['ADMIN'] }, component: () => import('../views/system/Roles.vue') },
      { path: 'system/migration', meta: { title: '数据迁移中心', roles: ['ADMIN'] }, component: () => import('../views/system/Migration.vue') },
      { path: 'system/logs', meta: { title: '日志审计', roles: ['ADMIN'] }, component: () => import('../views/system/Logs.vue') }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach((to) => {
  routeStart()
  const token = localStorage.getItem('token')
  if (to.path !== '/login' && !token) return '/login'
  if (to.path === '/login' && token) return '/'
})

router.afterEach(routeDone)
router.onError(routeDone)

export default router
