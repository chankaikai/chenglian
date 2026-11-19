// 付款支付机构（卡组织）。code 与后端 SettleService.PAY_ORGS 保持一致；
// logo 图片放在 src/assets/pay-orgs/<code>.(png|svg|jpg|webp)，没放时显示首字母圆标。
export const PAY_ORGS = [
  { code: 'visa', name: 'Visa', color: '#1a1f71' },
  { code: 'mastercard', name: 'Mastercard', color: '#eb001b' },
  { code: 'unionpay', name: '银联 UnionPay', color: '#c8102e' },
  { code: 'amex', name: '美国运通 American Express', color: '#006fcf' },
  { code: 'other', name: '其他方式 / 银行转账', color: '#64748b' }
]
export const PAY_ORG_NAME = Object.fromEntries(PAY_ORGS.map((b) => [b.code, b.name]))

const files = import.meta.glob('../assets/pay-orgs/*.{png,svg,jpg,jpeg,webp}', { eager: true, query: '?url', import: 'default' })
const LOGOS = {}
for (const [path, url] of Object.entries(files)) LOGOS[path.split('/').pop().replace(/\.[^.]+$/, '').toLowerCase()] = url
export const payOrgLogo = (code) => LOGOS[code] || null
