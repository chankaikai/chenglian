// 状态字典：中文名 + Element Plus 标签颜色
export const STEP_STATUS = {
  WAITING: ['未轮到', 'info'], PENDING: ['待审批', 'warning'], APPROVED: ['已同意', 'success'],
  REJECTED: ['已驳回', 'danger'], SKIPPED: ['已跳过', 'info']
}
export const DEMAND_STATUS = {
  PENDING_RESPONSE: ['待响应', 'warning'], QUOTED: ['已有报价', ''], CONFIRMED: ['已选定报价', 'success'],
  ORDERED: ['已下单', 'success'], WITHDRAWN: ['已撤回', 'info'], CLOSED: ['已关闭', 'info']
}
export const QUOTE_STATUS = {
  SUBMITTED: ['待采购方确认', 'warning'], SELECTED: ['已选定', 'success'], REJECTED: ['未选中', 'info'], WITHDRAWN: ['已撤回', 'info']
}
export const ORDER_STATUS = {
  PENDING_APPROVAL: ['审批中', 'warning'], APPROVAL_REJECTED: ['审批驳回', 'danger'], CREATED: ['待供应商接单', 'warning'],
  CONFIRMED: ['已接单', ''], SUPPLIER_REJECTED: ['供应商拒单', 'danger'], IN_PRODUCTION: ['生产中', ''],
  PARTIAL_SHIPPED: ['部分发货', ''], SHIPPED: ['已发货', ''], PARTIAL_RECEIVED: ['部分入库', ''],
  RECEIVED: ['已入库待验收', 'warning'], ACCEPTED: ['已验收', 'success'], CLOSED: ['已结算', 'success'], CANCELLED: ['已取消', 'info']
}
export const SHIP_STATUS = {
  PENDING_REVIEW: ['待仓储审核', 'warning'], REVIEW_REJECTED: ['审核未通过', 'danger'], REVIEWED: ['已审核待发运', ''],
  IN_TRANSIT: ['运输中', ''], ARRIVED: ['已到达待签收', 'warning'], SIGNED: ['已签收', 'success'], CANCELLED: ['已撤销', 'info']
}
export const TRACK_TYPE = { DISPATCH: '发车', TRANSIT: '中转', ARRIVE: '到达', DELAY: '延迟', SIGN: '签收' }
export const INBOUND_STATUS = { DONE: ['已入库', 'success'] }
export const ACCEPT_RESULT = { PASS: ['合格', 'success'], PARTIAL: ['部分合格', 'warning'], FAIL: ['不合格', 'danger'] }
export const RETURN_STATUS = {
  PENDING_APPROVAL: ['审批中', 'warning'], APPROVAL_REJECTED: ['审批驳回', 'danger'], APPLIED: ['待供应商确认', 'warning'],
  CONFIRMED: ['已确认待安排', ''], REISSUING: ['补发中', ''], REFUNDING: ['退款中', ''], DONE: ['已完成', 'success'], CANCELLED: ['已取消', 'info']
}
export const RETURN_TYPE = { RETURN: '退货', EXCHANGE: '换货' }
export const STMT_STATUS = {
  PENDING_BUYER: ['待采购方对账', 'warning'], PENDING_SUPPLIER: ['待供应商确认', 'warning'], DISPUTED: ['供应商有异议', 'danger'],
  SUPPLIER_CONFIRMED: ['待结算', ''], SETTLED: ['已结算', 'success']
}
export const EXC_TYPE = { INVENTORY_DIFF: '库存差异', LOGISTICS_DELAY: '物流延误', DAMAGE: '货物破损', QUALITY: '验收不合格', SUPPLIER_DELAY: '供应商延期', OTHER: '其他' }
export const EXC_STATUS = { OPEN: ['待处理', 'warning'], HANDLED: ['已处理', 'success'] }
export const COUNT_STATUS = { COUNTING: ['盘点中', 'warning'], DONE: ['已完成', 'success'] }
export const SPU_STATUS = { ENABLED: ['启用', 'success'], DISABLED: ['停用', 'info'], PENDING: ['待审核', 'warning'], OBSOLETE: ['已淘汰', 'danger'] }
export const QUAL_STATUS = { PENDING: ['待审核', 'warning'], APPROVED: ['已通过', 'success'], REJECTED: ['已驳回', 'danger'] }
export const COOP_STATUS = { ACTIVE: ['合作中', 'success'], SUSPENDED: ['暂停合作', 'warning'], TERMINATED: ['已终止', 'info'] }
export const SHIP_METHOD = { EXPRESS: '快递', LTL: '零担物流', FTL: '整车运输', SELF: '自提', OTHER: '其他' }
export const DOC_TYPE = { ORDER: '采购订单', RETURN: '退换货单', STATEMENT: '对账单' }
export const TXN_TYPE = { INBOUND: '入库', OUTBOUND: '出库', COUNT_ADJUST: '盘点调整' }
export const INOUT_TYPE = { PURCHASE: '采购入库', RETURN: '退货', OTHER: '其他' }
export const PRIORITY = { LOW: '低', NORMAL: '普通', HIGH: '高', URGENT: '紧急' }

export const label = (map, k) => (map[k] ? map[k][0] : k || '-')
export const tagType = (map, k) => (map[k] ? map[k][1] : 'info')

// 日期时间：后端返回 2026-11-07T03:57:00，页面展示时去掉 T
export const fmt = (v) => (v ? String(v).replace('T', ' ').slice(0, 19) : '-')
export const money = (v) => (v === null || v === undefined ? '-' : Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }))
export const num = (v) => (v === null || v === undefined ? '-' : Number(v))

/** 任意单据的状态码 → 中文。各模块的状态表合在一起查，找不到时原样显示（避免页面上出现英文代码）。 */
const ALL_STATUS = [STEP_STATUS, DEMAND_STATUS, QUOTE_STATUS, ORDER_STATUS, SHIP_STATUS, RETURN_STATUS, STMT_STATUS, EXC_STATUS, COUNT_STATUS, SPU_STATUS, QUAL_STATUS, COOP_STATUS, INBOUND_STATUS]
export function anyStatus(code) {
  if (!code) return '-'
  for (const m of ALL_STATUS) {
    const v = m && m[code]
    if (v) return Array.isArray(v) ? v[0] : v
  }
  return code
}
