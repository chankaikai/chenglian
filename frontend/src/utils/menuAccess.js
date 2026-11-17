// 侧边栏模块可见性：没有权限的功能直接隐藏。后端有最终校验，这里只负责「不让人看到用不了的入口」。
// 四个角色各有自己的业务菜单；系统管理员只看到管理类菜单（后端仍允许管理员访问全部接口，便于排查问题）。
export const MODULES = {
  buyer: ['BUYER'],
  supplier: ['SUPPLIER'],
  wms: ['WH_ADMIN'],
  admin: ['ADMIN'],
  roles: ['ADMIN'],
  users: ['ADMIN'],
  logs: ['ADMIN'],
  migration: ['ADMIN']
}

export function canSee(user, mod) {
  const roles = (user && user.roles) || []
  const allow = MODULES[mod]
  if (!allow) return true
  const rp = (user && user.rolePerms) || {}
  // 角色被限定了可见模块时，只有列表里的模块才显示（自定义角色和被调整过的内置角色）
  return roles.some((r) => allow.includes(r) && (!rp[r] || rp[r].includes(mod)))
}

// 二级菜单的访问规则：没写的页面跟随所属模块；写了的只有列出的角色能看到。
export const ITEM_ROLES = {
  '/data-center': ['ADMIN', 'BUYER', 'WH_ADMIN', 'SUPPLIER'],
  '/reports': ['ADMIN', 'BUYER', 'WH_ADMIN']
}
const MOD_OF = [['/buyer', 'buyer'], ['/supplier', 'supplier'], ['/wms', 'wms'], ['/admin', 'admin']]
/** 某个菜单页面对当前用户是否可见；hasWork 为 true（该页有待办）时一律可见 */
export function canItem(user, path, hasWork = false) {
  if (hasWork) return true
  const roles = (user && user.roles) || []
  const m = MOD_OF.find(([pre]) => path.startsWith(pre))
  if (m) return canSee(user, m[1])
  const rule = ITEM_ROLES[path]
  if (!rule) return true
  return roles.some((r) => rule.includes(r))
}
