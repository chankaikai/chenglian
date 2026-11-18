// 付款银行列表。code 与后端 SettleService.BANKS 保持一致；logo 图片放在 src/assets/banks/<code>.(png|svg|jpg|webp)
export const BANKS = [
  { code: 'icbc', name: '工商银行', color: '#c7000b' }, { code: 'abc', name: '农业银行', color: '#00875a' }, { code: 'boc', name: '中国银行', color: '#a6192e' },
  { code: 'ccb', name: '建设银行', color: '#0057b8' }, { code: 'bocom', name: '交通银行', color: '#003a8c' }, { code: 'psbc', name: '邮储银行', color: '#00753b' },
  { code: 'cmb', name: '招商银行', color: '#d6001c' }, { code: 'citic', name: '中信银行', color: '#c8102e' }, { code: 'ceb', name: '光大银行', color: '#6b2c91' },
  { code: 'cmbc', name: '民生银行', color: '#00704a' }, { code: 'spdb', name: '浦发银行', color: '#00479d' }, { code: 'cib', name: '兴业银行', color: '#0b3d91' },
  { code: 'pab', name: '平安银行', color: '#f26522' }, { code: 'hxb', name: '华夏银行', color: '#c8102e' }, { code: 'gdb', name: '广发银行', color: '#c8102e' },
  { code: 'other', name: '其他银行 / 转账', color: '#64748b' }
]
export const BANK_NAME = Object.fromEntries(BANKS.map((b) => [b.code, b.name]))

const files = import.meta.glob('../assets/banks/*.{png,svg,jpg,jpeg,webp}', { eager: true, query: '?url', import: 'default' })
const LOGOS = {}
for (const [path, url] of Object.entries(files)) LOGOS[path.split('/').pop().replace(/\.[^.]+$/, '').toLowerCase()] = url
export const bankLogo = (code) => LOGOS[code] || null
