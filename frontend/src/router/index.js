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
