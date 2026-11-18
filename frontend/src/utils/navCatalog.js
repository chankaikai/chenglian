// 业务菜单：按角色分组，Layout 侧边栏与工作台「快捷入口」共用。
// mod 对应 menuAccess.MODULES；没有权限的页面不会出现。每个版本往对应分组里追加页面。
export const BIZ_MENU = [
  { key: 'buyer', title: '采购方', icon: 'ShoppingCart', mod: 'buyer', items: [
    { path: '/buyer/demands', label: '需求管理' }, { path: '/buyer/quotes', label: '报价查看' }, { path: '/buyer/orders', label: '订单管理' }, { path: '/buyer/shipments', label: '物流追踪' }, { path: '/buyer/accepts', label: '收货验收' }, { path: '/buyer/returns', label: '退换货' }, { path: '/buyer/statements', label: '对账结算' }, { path: '/buyer/qc-reports', label: '质检报告' }, { path: '/buyer/history', label: '历史查询' }
  ] },
  { key: 'supplier', title: '供应商', icon: 'Shop', mod: 'supplier', items: [
    { path: '/supplier/demands', label: '需求与报价' }, { path: '/supplier/quotes', label: '我的报价' }, { path: '/supplier/orders', label: '订单接收' }, { path: '/supplier/shipments', label: '发货管理' }, { path: '/supplier/qc-reports', label: '质检报告' }, { path: '/supplier/accepts', label: '验收结果' }, { path: '/supplier/returns', label: '退换货处理' }, { path: '/supplier/statements', label: '对账确认' }, { path: '/supplier/performance', label: '绩效查看' }
  ] },
  { key: 'wms', title: '仓储物流', icon: 'Van', mod: 'wms', items: [
    { path: '/wms/shipments', label: '发货与物流' }, { path: '/wms/inbounds', label: '入库管理' }, { path: '/wms/outbounds', label: '出库管理' }, { path: '/wms/stock', label: '库存管理' },
    { path: '/wms/txns', label: '库存流水' }, { path: '/wms/limits', label: '库存上下限' }, { path: '/wms/returns', label: '退货出库' }, { path: '/wms/counts', label: '库存盘点' }, { path: '/wms/exceptions', label: '异常处理' }
  ] },
  { key: 'admin', title: '业务管理', icon: 'Box', mod: 'admin', items: [
    { path: '/admin/suppliers', label: '供应商管理' }, { path: '/admin/quals', label: '资质审核' }, { path: '/admin/categories', label: '物料分类' },
    { path: '/admin/products', label: '商品管理（SPU）' }, { path: '/admin/skus', label: '商品 SKU' }, { path: '/admin/sku-suppliers', label: '供货关系' },
    { path: '/admin/warehouses', label: '仓库管理' }, { path: '/admin/locations', label: '库位管理' }, { path: '/admin/flow-rules', label: '流程配置' },
    { path: '/admin/notices', label: '公告管理' }, { path: '/admin/board', label: '数据看板' }
  ] }
]

const COLORS = ['#3b82f6', '#6366f1', '#10b981', '#f59e0b', '#ec4899', '#06b6d4', '#8b5cf6', '#ef4444']
const BIZ_ICON = { buyer: 'ShoppingCart', supplier: 'Shop', wms: 'Van', admin: 'Box' }

export const COMMON_CATALOG = [
  { path: '/workflow/todo', label: '审批中心', icon: 'Stamp', color: '#ef4444' },
  { path: '/mail', label: '站内信', icon: 'Message', color: '#7c3aed' },
  { path: '/notice', label: '公告', icon: 'Bell', color: '#0ea5e9' },
  { path: '/chat', label: '群组空间', icon: 'ChatDotRound', color: '#ec4899' },
  { path: '/cloud', label: '云上云', icon: 'Folder', color: '#f59e0b' },
  { path: '/system/users', label: '用户管理', mod: 'users', icon: 'UserFilled', color: '#64748b' },
  { path: '/system/roles', label: '角色权限', mod: 'roles', icon: 'Key', color: '#64748b' },
  { path: '/system/logs', label: '日志审计', mod: 'logs', icon: 'Memo', color: '#64748b' }
]

// 可加入工作台「快捷入口」的页面目录：业务页面由 BIZ_MENU 生成
export function buildCatalog() {
  const biz = []
  BIZ_MENU.forEach((g) => g.items.forEach((i, n) => biz.push({ path: i.path, label: i.label, mod: g.mod, icon: i.icon || BIZ_ICON[g.key], color: COLORS[n % COLORS.length] })))
  return [...biz, ...COMMON_CATALOG]
}
export const NAV_CATALOG = buildCatalog()

export const DEFAULT_LAYOUT = {
  widgets: [{ id: 'w-kpi', type: 'kpi' }, { id: 'w-biz', type: 'biz' }, { id: 'w-todo', type: 'todo' }, { id: 'w-quick', type: 'shortcuts' }, { id: 'w-board', type: 'board' }, { id: 'w-guide', type: 'guide' }, { id: 'w-counts', type: 'counts' }],
  shortcuts: []
}

// 供应链主流程的交接指引：谁做、做完交给谁
export const GUIDE = [
  { name: '需求发布', path: '/buyer/demands', roles: ['BUYER'], who: '采购方', next: '发布后供应商可见并报价' },
  { name: '报价反馈', path: '/supplier/demands', roles: ['SUPPLIER'], who: '供应商', next: '采购方比价后选定报价' },
  { name: '订单创建', path: '/buyer/orders', roles: ['BUYER'], who: '采购方', next: '按流程规则审批后发给供应商接单' },
  { name: '订单接收与生产', path: '/supplier/orders', roles: ['SUPPLIER'], who: '供应商', next: '接单 → 生产反馈 → 提交发货申请' },
  { name: '发货审核与物流', path: '/wms/shipments', roles: ['WH_ADMIN'], who: '仓储物流管理员', next: '审核发货申请 → 出入库/物流单 → 在途跟踪' },
  { name: '收货与验收', path: '/buyer/accepts', roles: ['BUYER'], who: '采购方', next: '验收完成后系统自动生成对账单' },
  { name: '对账结算', path: '/supplier/statements', roles: ['SUPPLIER', 'BUYER'], who: '供应商确认，采购方结算', next: '结算完成，流程结束' }
]

/** 通知里的单据 → 当前角色该去的页面；没有对应页面时返回 null */
export function docRoute(docType, roles = []) {
  const buyer = roles.includes('BUYER'), sup = roles.includes('SUPPLIER'), wms = roles.includes('WH_ADMIN')
  const t = { DEMAND: [buyer && '/buyer/demands', sup && '/supplier/demands'], ORDER: [buyer && '/buyer/orders', sup && '/supplier/orders'], ACCEPT: [buyer && '/buyer/accepts', sup && '/supplier/accepts'], RETURN: [buyer && '/buyer/returns', sup && '/supplier/returns', wms && '/wms/returns'], STATEMENT: [buyer && '/buyer/statements', sup && '/supplier/statements'], SHIPMENT: [buyer && '/buyer/shipments', sup && '/supplier/shipments', wms && '/wms/shipments'] }[docType]
  return (t && t.find(Boolean)) || null
}
