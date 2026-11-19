// 付款支付机构（卡组织）。code 与后端 SettleService.PAY_ORGS 保持一致；
// logo 图片放在 src/assets/pay-orgs/<code>.(png|svg|jpg|webp)，没放时显示首字母圆标。
export const PAY_ORGS = [
  { code: 'visa', name: 'Visa', color: '#1a1f71' },
  { code: 'mastercard', name: 'Mastercard', color: '#eb001b' },
  { code: 'unionpay', name: '银联 UnionPay', color: '#c8102e' },
  { code: 'amex', name: '美国运通 American Express', color: '#006fcf' },
  { code: 'jcb', name: 'JCB', color: '#0b4ea2' },
  { code: 'discover', name: 'Discover', color: '#f58220' },
  { code: 'diners', name: '大来卡 Diners Club', color: '#0079be' },
  { code: 'maestro', name: 'Maestro', color: '#0099df' },
  { code: 'rupay', name: 'RuPay', color: '#097a44' },
  { code: 'mir', name: 'Mir（俄罗斯）', color: '#4db45e' },
  { code: 'elo', name: 'Elo（巴西）', color: '#00a4e0' },
  { code: 'troy', name: 'Troy（土耳其）', color: '#1c75bc' },
  { code: 'other', name: '其他方式 / 银行转账', color: '#64748b' }
]
export const PAY_ORG_NAME = Object.fromEntries(PAY_ORGS.map((b) => [b.code, b.name]))

const files = import.meta.glob('../assets/pay-orgs/*.{png,svg,jpg,jpeg,webp}', { eager: true, query: '?url', import: 'default' })
const LOGOS = {}
for (const [path, url] of Object.entries(files)) LOGOS[path.split('/').pop().replace(/\.[^.]+$/, '').toLowerCase()] = url
export const payOrgLogo = (code) => LOGOS[code] || null
