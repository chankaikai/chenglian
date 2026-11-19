// 付款方式：银行卡组织、电子钱包/第三方支付、银行转账等。code 与后端 SettleService.PAY_ORGS 保持一致；
// logo 图片放在 src/assets/pay-orgs/<code>.(png|svg|jpg|webp)，没放时显示首字母圆标。
export const PAY_ORGS = [
  { code: 'visa', name: 'Visa', color: '#1a1f71', group: '卡组织' },
  { code: 'mastercard', name: 'Mastercard', color: '#eb001b', group: '卡组织' },
  { code: 'unionpay', name: '银联 UnionPay', color: '#c8102e', group: '卡组织' },
  { code: 'amex', name: '美国运通 American Express', color: '#006fcf', group: '卡组织' },
  { code: 'jcb', name: 'JCB', color: '#0b4ea2', group: '卡组织' },
  { code: 'discover', name: 'Discover', color: '#f58220', group: '卡组织' },
  { code: 'diners', name: '大来卡 Diners Club', color: '#0079be', group: '卡组织' },
  { code: 'maestro', name: 'Maestro', color: '#0099df', group: '卡组织' },
  { code: 'rupay', name: 'RuPay', color: '#097a44', group: '卡组织' },
  { code: 'mir', name: 'Mir（俄罗斯）', color: '#4db45e', group: '卡组织' },
  { code: 'elo', name: 'Elo（巴西）', color: '#00a4e0', group: '卡组织' },
  { code: 'troy', name: 'Troy（土耳其）', color: '#1c75bc', group: '卡组织' },
  { code: 'wechat', name: '微信支付 WeChat Pay', color: '#07c160', group: '电子钱包 / 第三方支付' },
  { code: 'alipay', name: '支付宝 Alipay', color: '#1677ff', group: '电子钱包 / 第三方支付' },
  { code: 'cloudpay', name: '云闪付', color: '#d6001c', group: '电子钱包 / 第三方支付' },
  { code: 'paypal', name: 'PayPal', color: '#003087', group: '电子钱包 / 第三方支付' },
  { code: 'applepay', name: 'Apple Pay', color: '#111111', group: '电子钱包 / 第三方支付' },
  { code: 'googlepay', name: 'Google Pay', color: '#4285f4', group: '电子钱包 / 第三方支付' },
  { code: 'samsungpay', name: 'Samsung Pay', color: '#1428a0', group: '电子钱包 / 第三方支付' },
  { code: 'bank', name: '银行转账 / 电汇', color: '#475569', group: '其他' },
  { code: 'other', name: '其他方式', color: '#64748b', group: '其他' }
]
// 面板按分组展示
export const PAY_GROUPS = [...new Set(PAY_ORGS.map((o) => o.group))].map((g) => ({ title: g, items: PAY_ORGS.filter((o) => o.group === g) }))
export const PAY_ORG_NAME = Object.fromEntries(PAY_ORGS.map((b) => [b.code, b.name]))

const files = import.meta.glob('../assets/pay-orgs/*.{png,svg,jpg,jpeg,webp}', { eager: true, query: '?url', import: 'default' })
const LOGOS = {}
for (const [path, url] of Object.entries(files)) LOGOS[path.split('/').pop().replace(/\.[^.]+$/, '').toLowerCase()] = url
export const payOrgLogo = (code) => LOGOS[code] || null
