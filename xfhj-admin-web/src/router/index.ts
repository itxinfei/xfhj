import { createRouter, createWebHashHistory, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { getToken } from '@/utils/auth'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/login/index.vue'),
    meta: { title: '登录' }
  },
  {
    path: '/',
    component: () => import('@/layouts/BasicLayout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: { title: '工作台' }
      },
      {
        path: 'platform/tenant',
        name: 'platform-tenant',
        component: () => import('@/views/platform/tenant/index.vue'),
        meta: { title: '租户后台' }
      },
      {
        path: 'calling/seat',
        name: 'calling-seat',
        component: () => import('@/views/calling/seat/index.vue'),
        meta: { title: '坐席管理' }
      },
      {
        path: 'calling/workbench',
        name: 'calling-workbench',
        component: () => import('@/views/calling/workbench/index.vue'),
        meta: { title: '坐席工作台' }
      },
      {
        path: 'calling/skill',
        name: 'calling-skill',
        component: () => import('@/views/calling/skill/index.vue'),
        meta: { title: '技能组' }
      },
      {
        path: 'calling/trunk',
        name: 'calling-trunk',
        component: () => import('@/views/calling/trunk/index.vue'),
        meta: { title: '线路管理' }
      },
      {
        path: 'calling/number',
        name: 'calling-number',
        component: () => import('@/views/calling/number/index.vue'),
        meta: { title: '号码管理' }
      },
      {
        path: 'calling/did',
        name: 'calling-did',
        component: () => import('@/views/calling/did/index.vue'),
        meta: { title: 'DID 归属' }
      },
      {
        path: 'calling/voice',
        name: 'calling-voice',
        component: () => import('@/views/calling/voice/index.vue'),
        meta: { title: '语音文件' }
      },
      {
        path: 'calling/schedule',
        name: 'calling-schedule',
        component: () => import('@/views/calling/schedule/index.vue'),
        meta: { title: '日程管理' }
      },
      {
        path: 'calling/route',
        name: 'calling-route',
        component: () => import('@/views/calling/route/index.vue'),
        meta: { title: '路由管理' }
      },
      {
        path: 'calling/cdr',
        name: 'calling-cdr',
        component: () => import('@/views/calling/cdr/index.vue'),
        meta: { title: '通话记录' }
      },
      {
        path: 'calling/monitor',
        name: 'calling-monitor',
        component: () => import('@/views/calling/monitor/index.vue'),
        meta: { title: '实时监控' }
      },
      {
        path: 'calling/outbound',
        name: 'calling-outbound',
        component: () => import('@/views/calling/outbound/index.vue'),
        meta: { title: '外呼任务' }
      },
      {
        path: 'calling/report',
        name: 'calling-report',
        component: () => import('@/views/calling/report/index.vue'),
        meta: { title: '通话报表' }
      },
      {
        path: 'calling/quality',
        name: 'calling-quality',
        component: () => import('@/views/calling/quality/index.vue'),
        meta: { title: '录音质检' }
      },
      {
        path: 'calling/eval',
        name: 'calling-eval',
        component: () => import('@/views/calling/eval/index.vue'),
        meta: { title: '服务评价' }
      },
      {
        path: 'calling/ticket',
        name: 'calling-ticket',
        component: () => import('@/views/calling/ticket/index.vue'),
        meta: { title: '工单' }
      },
      {
        path: 'calling/customer',
        name: 'calling-customer',
        component: () => import('@/views/calling/customer/index.vue'),
        meta: { title: '客户档案' }
      },
      {
        path: 'ivr/agent',
        name: 'ivr-agent',
        component: () => import('@/views/ivr/agent/index.vue'),
        meta: { title: '智能体管理' }
      },
      {
        path: 'ivr/flow',
        name: 'ivr-flow',
        component: () => import('@/views/ivr/flow/index.vue'),
        meta: { title: '流程管理' }
      },
      {
        path: 'ivr/skill',
        name: 'ivr-skill',
        component: () => import('@/views/ivr/skill/index.vue'),
        meta: { title: '智能体技能' }
      },
      {
        path: 'ivr/model',
        name: 'ivr-model',
        component: () => import('@/views/ivr/model/index.vue'),
        meta: { title: '模型配置' }
      },
      {
        path: 'ivr/knowledge',
        name: 'ivr-knowledge',
        component: () => import('@/views/ivr/knowledge/index.vue'),
        meta: { title: '知识库' }
      },
      {
        path: 'ivr/variable',
        name: 'ivr-variable',
        component: () => import('@/views/ivr/variable/index.vue'),
        meta: { title: '智能体变量' }
      },
      {
        path: 'ivr/profile',
        name: 'ivr-profile',
        component: () => import('@/views/ivr/profile/index.vue'),
        meta: { title: '用户画像' }
      },
      {
        path: 'system/user',
        name: 'system-user',
        component: () => import('@/views/system/user/index.vue'),
        meta: { title: '用户管理' }
      },
      {
        path: 'system/role',
        name: 'system-role',
        component: () => import('@/views/system/role/index.vue'),
        meta: { title: '角色管理' }
      },
      {
        path: 'system/menu',
        name: 'system-menu',
        component: () => import('@/views/system/menu/index.vue'),
        meta: { title: '菜单权限' }
      },
      {
        path: 'system/org',
        name: 'system-org',
        component: () => import('@/views/system/org/index.vue'),
        meta: { title: '组织机构' }
      },
      {
        path: 'system/dict',
        name: 'system-dict',
        component: () => import('@/views/system/dict/index.vue'),
        meta: { title: '字典管理' }
      },
      {
        path: 'system/log',
        name: 'system-log',
        component: () => import('@/views/system/log/index.vue'),
        meta: { title: '操作日志' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/error/404.vue'),
    meta: { title: '页面不存在' }
  }
]

const router = createRouter({
  // demo 构建走 hash 路由：静态托管（GitHub Pages）没有 SPA fallback，
  // history 模式深链刷新会 404；hash 路由刷新永远落在 index.html
  history:
    import.meta.env.VITE_DEMO === 'true'
      ? createWebHashHistory(import.meta.env.BASE_URL)
      : createWebHistory(import.meta.env.BASE_URL),
  routes
})

router.beforeEach((to) => {
  if (to.path === '/login') return true
  if (!getToken()) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  return true
})

export default router
