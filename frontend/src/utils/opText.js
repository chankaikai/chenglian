// 把「POST /api/purchase/requests/12/submit」翻译成当前界面语言的操作说明，供日志审计显示
// 每项 [中文, English]：中文用于简中界面，English 注入全局词典，其它语言先用词典、再由页面翻译器补充
import { t } from './i18n'
import { DICT } from './i18n-dict'

const RES = {
  purchase: ['采购', 'Purchase'], requests: ['采购申请', 'Purchase request'], orders: ['订单', 'Order'], rfqs: ['询价单', 'RFQ'], evals: ['供应商评估', 'Supplier evaluation'],
  supplier: ['供应商', 'Supplier'], suppliers: ['供应商', 'Supplier'], materials: ['物料', 'Material'], agents: ['代理商', 'Agent'], warehouses: ['仓库', 'Warehouse'],
  assembly: ['组装', 'Assembly'], boms: ['BOM', 'BOM'], picks: ['领料单', 'Pick order'], returns: ['退料/退货单', 'Return'], 'fg-receipts': ['成品入库单', 'FG receipt'], 'kit-board': ['齐套看板', 'Kit board'],
  sales: ['销售', 'Sales'], outbounds: ['出库单', 'Outbound'], credit: ['信用', 'Credit'], 'credit-adjusts': ['信用额度调整', 'Credit adjustment'], prices: ['价格政策', 'Price policy'],
  receivable: ['应收', 'Receivable'], finance: ['财务', 'Finance'], payables: ['应付', 'Payable'], 'pay-reqs': ['付款申请', 'Payment request'], payments: ['付款', 'Payment'], invoices: ['发票', 'Invoice'],
  plan: ['计划', 'Planning'], forecasts: ['需求预测', 'Forecast'], mrp: ['MRP', 'MRP'], warehouse: ['仓储', 'Warehouse'], receipts: ['收货单', 'Goods receipt'],
  quality: ['质量', 'Quality'], iqc: ['来料检验', 'Incoming inspection'], oqc: ['出货检验', 'Outgoing inspection'], ncr: ['不合格品处理', 'Nonconformance'], qc: ['质检', 'QC'],
  inventory: ['库存', 'Inventory'], counts: ['盘点单', 'Stock count'], stock: ['库存', 'Stock'], batches: ['批次', 'Batch'], transactions: ['库存流水', 'Transactions'], master: ['主数据', 'Master data'],
  system: ['系统', 'System'], users: ['用户', 'User'], roles: ['角色', 'Role'], logs: ['日志', 'Logs'], depts: ['部门', 'Department'], 'dept-admin': ['部门管理员', 'Department admin'],
  profile: ['个人信息', 'Profile'], ext: ['补充个人信息', 'Extra profile info'], avatar: ['头像', 'Avatar'], username: ['个人ID', 'Personal ID'], messages: ['系统通知', 'Notifications'],
  chat: ['群组空间', 'Group space'], conversations: ['会话', 'Conversation'], members: ['成员', 'Members'], mail: ['站内信', 'Mail'], cloud: ['云上云', 'Cloud'], nexus: ['Nexus 在线办公', 'Nexus Office'],
  share: ['分享', 'Share'], shared: ['共享', 'Shared'], files: ['文件', 'File'], file: ['文件', 'File'], folders: ['文件夹', 'Folder'], attachments: ['附件', 'Attachment'], trash: ['回收站', 'Recycle bin'],
  meetings: ['会议', 'Meeting'], minutes: ['会议纪要', 'Minutes'], workflow: ['审批', 'Approval'], todo: ['待办', 'To-do'], migration: ['数据迁移', 'Data migration'], import: ['导入', 'Import'], export: ['导出', 'Export'],
  datasets: ['数据集', 'Dataset'], auth: ['认证', 'Auth'], board: ['看板', 'Board'], console: ['控制台', 'Console'], handover: ['离职交接', 'Handover'], dept: ['部门文件', 'Department files'],
  hr: ['人事', 'HR'], cases: ['人事单据', 'HR case'], left: ['离职', 'Resignation'], settings: ['设置', 'Settings'], ui: ['界面设置', 'UI settings'], workbench: ['工作台布局', 'Workbench layout'],
  reports: ['报表', 'Reports'], draft: ['草稿', 'Draft'], candidates: ['候选人', 'Candidates'], contacts: ['联系人', 'Contacts'], favorites: ['收藏', 'Favorites'], threads: ['话题', 'Threads'],
  sticker: ['表情', 'Sticker'], info: ['资料', 'Info'], 'demo-accounts': ['演示账号', 'Demo accounts'], '2fa': ['两步验证', 'Two-factor auth'], password: ['密码', 'Password'], me: ['当前账号', 'Current account']
}
const ACT = {
  submit: ['提交', 'Submit'], approve: ['审批通过', 'Approve'], reject: ['驳回', 'Reject'], cancel: ['取消', 'Cancel'], confirm: ['确认', 'Confirm'], close: ['关闭', 'Close'], complete: ['完成', 'Complete'],
  start: ['开始', 'Start'], publish: ['发布', 'Publish'], release: ['释放', 'Release'], receive: ['收货', 'Receive'], issue: ['发料', 'Issue'], pay: ['付款', 'Pay'], mute: ['禁言', 'Mute'],
  recall: ['撤回', 'Recall'], send: ['发送', 'Send'], reply: ['回复', 'Reply'], upload: ['上传', 'Upload'], download: ['下载', 'Download'], move: ['移动', 'Move'], copy: ['复制', 'Copy'],
  delete: ['删除', 'Delete'], save: ['保存', 'Save'], check: ['检测', 'Check'], login: ['登录', 'Login'], logout: ['退出登录', 'Logout'], 'reset-password': ['重置密码', 'Reset password'],
  'reset-2fa': ['重置两步验证', 'Reset 2FA'], 'force-2fa': ['设置强制两步验证', 'Set forced 2FA'], enable: ['启用', 'Enable'], disable: ['停用', 'Disable'], transfer: ['转存/调岗', 'Transfer'],
  status: ['修改状态', 'Change status'], read: ['标为已读', 'Mark read'], 'read-all': ['全部已读', 'Mark all read'], star: ['加星标', 'Star'], restore: ['恢复', 'Restore'], purge: ['彻底删除', 'Purge'],
  'to-mail': ['作为附件发送', 'Send as attachment'], pack: ['打包', 'Pack'], announcement: ['发布群公告', 'Post announcement'], inspect: ['检验', 'Inspect'], count: ['盘点', 'Count'],
  recount: ['复盘', 'Recount'], adjust: ['调整', 'Adjust'], convert: ['转换', 'Convert'], award: ['定标', 'Award'], quote: ['报价', 'Quote'], run: ['运算', 'Run'], evaluate: ['评估', 'Evaluate'],
  review: ['复核', 'Review'], verify: ['验证', 'Verify'], reveal: ['查看敏感信息', 'Reveal sensitive info'], 'reveal-phone': ['查看手机号', 'Reveal phone'], resign: ['办理离职', 'Resign'],
  judge: ['判定', 'Judge'], activate: ['激活', 'Activate'], allocate: ['分货', 'Allocate'], ship: ['发运', 'Ship'], sign: ['签收', 'Sign'], pause: ['暂停', 'Pause'], resume: ['恢复', 'Resume'],
  unlock: ['解锁', 'Unlock'], forward: ['转发', 'Forward'], hide: ['隐藏', 'Hide'], favorite: ['收藏', 'Favorite'], clear: ['清空', 'Clear'], dismiss: ['忽略', 'Dismiss'], sync: ['同步', 'Sync'],
  'close-quoting': ['结束报价', 'Close quoting'], 'close-short': ['短交结案', 'Close short'], 'generate-pr': ['生成采购申请', 'Generate PR'], 'to-orders': ['转订单', 'Convert to orders'],
  'from-iqc': ['来自检验', 'From IQC'], 'complete-pick': ['完成领料', 'Complete pick'], 'start-pick': ['开始领料', 'Start pick'], recheck: ['复检', 'Recheck'], execute: ['执行', 'Execute'],
  exec: ['执行', 'Execute'], patch: ['修补', 'Patch'], 'save-from-chat': ['从聊天保存', 'Save from chat'], seen: ['已查看', 'Seen']
}
const M = { POST: ['新增/操作', 'Create/Operate'], PUT: ['修改', 'Update'], PATCH: ['修改', 'Update'], DELETE: ['删除', 'Delete'], GET: ['查询', 'Query'] }

// 英文词条并入全局词典：其它语言没有词条时先回退英文，再交给页面翻译器
const EN = (DICT.en = DICT.en || {})
for (const tbl of [RES, ACT, M]) for (const [zh, en] of Object.values(tbl)) if (!EN[zh]) EN[zh] = en
Object.assign(EN, { '成功': 'Success', '失败': 'Failed', '账号不存在': 'Account not found', '账号已禁用': 'Account disabled', '账号限制登录': 'Login restricted', '账号锁定中': 'Account locked', '密码错误': 'Wrong password', '系统维护中': 'Under maintenance', '登录成功': 'Login successful', '离职用户登录（仅查看离职提示）': 'Departed user login (exit notice only)' })
EN['其它操作'] = EN['其它操作'] || 'Other operation'

export function opText(method, uri) {
  const path = String(uri || '').replace(/^\/api\//, '').split('?')[0].split('/').filter(Boolean)
  const segs = path.filter((s) => !/^\d+$/.test(s) && !/^[0-9a-f]{16,}$/i.test(s))
  const m = M[method] ? t(M[method][0]) : method
  if (!segs.length) return m
  const last = segs[segs.length - 1]
  const act = ACT[last]
  const objs = segs.filter((s) => !ACT[s] && RES[s]).map((s) => RES[s][0])
  const obj = objs.length ? t(objs[objs.length - 1]) : ''
  if (act) return `${t(act[0])}${obj ? ' · ' + obj : ''}`
  if (obj) return `${m} · ${obj}`
  return `${m} · ${t('其它操作')}`
}
