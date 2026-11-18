// 业务列表通用列格式化（BizPage 的 columns[].fmt）
export const matName = (v, r) => v + (r.spec ? ' ' + r.spec : '')   // 物料名 + 规格
export const qtyUnit = (v, r) => `${Number(v)}${r.unit}`            // 数量 + 单位
export const num = (v) => Number(v)                                 // 去掉小数尾零
