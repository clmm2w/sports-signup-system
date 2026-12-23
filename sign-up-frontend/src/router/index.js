import { aiEventBuilderEnabled, aiEventBuilderV2Enabled } from '../utils/eventBuilder'
import { getBackofficeSelectedEvent } from '../composables/useBackofficeEventContext'
import { createRouter, createWebHistory } from 'vue-router'

import { useAuth } from '../composables/useAuth'
import {
  getRoleHomePath,
  isAllowedWebUser,
  isBackofficeUser,
  isOrganizerRoute,
  isRegistrationRoute,
  isUnitAdminUser,
} from '../utils/authNavigation'

const HomeView = () => import('../views/user/HomeView.vue')
const LoginView = () => import('../views/user/LoginView.vue')
const EventDetailView = () => import('../views/user/EventDetailView.vue')
const ProfileView = () => import('../views/user/ProfileView.vue')
const UnitDetailView = () => import('../views/user/UnitDetailView.vue')
const BadgeVerifyView = () => import('../views/user/BadgeVerifyView.vue')
const AdminConsoleView = () => import('../views/admin/AdminConsoleView.vue')

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'home', component: HomeView },
    { path: '/login', name: 'login', component: LoginView },
    { path: '/events/:eventId', name: 'event-detail', component: EventDetailView },
    { path: '/badge-verify', name: 'badge-verify', component: BadgeVerifyView },
    { path: '/profile', name: 'profile', component: ProfileView, meta: { requiresAuth: true } },
    ...(aiEventBuilderV2Enabled ? [{ path: '/admin/event-builder-v2', name: 'event-builder-v2', component: () => import('../views/admin/builder/EventBuilderV2.vue'), meta: { requiresAuth: true, requiresBackoffice: true } }] : []),
    ...(aiEventBuilderEnabled ? [{ path: '/admin/event-builder', name: 'event-builder', component: () => import('../views/admin/builder/EventBuilder.vue'), meta: { requiresAuth: true, requiresBackoffice: true } }] : []),
    { path: '/events/:eventId/sports-meet', name: 'unit-sports-meet', component: () => import('../views/admin/sports/SportsMeet.vue'), meta: { requiresAuth: true, requiresUnitAdmin: true } },
    { path: '/unit-detail', name: 'unit-detail', component: UnitDetailView, meta: { requiresAuth: true, requiresUnitAdmin: true } },
    {
      path: '/admin',
      component: AdminConsoleView,
      meta: { requiresAuth: true, requiresBackoffice: true },
      children: [
        { path: 'sports-meet/:eventId', name: 'sports-meet', component: () => import('../views/admin/sports/SportsMeet.vue') },
        { path: '', redirect: '/admin/dashboard' },
        { path: 'dashboard', name: 'admin-dashboard', component: () => import('../views/admin/modules/AdminDashboard.vue') },
        { path: 'user', name: 'admin-user', component: () => import('../views/admin/modules/UserManagement.vue') },
        { path: 'unit', name: 'admin-unit', component: () => import('../views/admin/modules/UnitManagement.vue') },
        { path: 'audit-event', name: 'admin-audit-event', component: () => import('../views/admin/modules/AuditEvent.vue') },
        { path: 'event', name: 'admin-event', component: () => import('../views/admin/modules/EventManagement.vue') },
        { path: 'event-home', name: 'admin-event-home', component: () => import('../views/admin/modules/EventHome.vue') },
        { path: 'arrangement', name: 'admin-arrangement', component: () => import('../views/admin/modules/EventArrangement.vue') },
        { path: 'group', name: 'admin-group', component: () => import('../views/admin/modules/GroupManagement.vue') },
        { path: 'level', name: 'admin-level', component: () => import('../views/admin/modules/LevelManagement.vue') },
        { path: 'project-catalog', name: 'admin-project-catalog', component: () => import('../views/admin/modules/ProjectCatalogManagement.vue') },
        { path: 'system-config', name: 'admin-system-config', component: () => import('../views/admin/modules/SystemConfig.vue') },
        { path: 'single-signup', name: 'admin-signup', component: () => import('../views/admin/modules/SingleSignup.vue') },
        { path: 'signup-audit', name: 'admin-signup-audit', component: () => import('../views/admin/modules/SignupAudit.vue') },
        { path: 'personal-info', name: 'admin-personal-info', component: () => import('../views/admin/modules/PersonalInfo.vue') },
        { path: 'athlete', name: 'admin-athlete', component: () => import('../views/admin/modules/AthleteManagement.vue') },
        { path: 'org-dashboard', name: 'organizer-dashboard', component: () => import('../views/admin/organizer/OrganizerDashboard.vue'), meta: { role: 'organizer' } },
        { path: 'org-event', name: 'organizer-event', component: () => import('../views/admin/modules/EventManagement.vue'), meta: { role: 'organizer' } },
        { path: 'org-event-home', name: 'organizer-event-home', component: () => import('../views/admin/organizer/OrganizerEventHome.vue'), meta: { role: 'organizer' } },
        { path: 'org-arrangement', name: 'organizer-arrangement', component: () => import('../views/admin/modules/EventArrangement.vue'), meta: { role: 'organizer' } },
        { path: 'org-signup', name: 'organizer-signup', component: () => import('../views/admin/organizer/OrganizerSignupManagement.vue'), meta: { role: 'organizer' } },
        { path: 'org-single-signup', name: 'organizer-single-signup', component: () => import('../views/admin/organizer/OrganizerSingleSignup.vue'), meta: { role: 'organizer' } },
        { path: 'org-config', name: 'organizer-config', component: () => import('../views/admin/organizer/OrganizerEventConfig.vue'), meta: { role: 'organizer' } },
        { path: 'org-group', name: 'organizer-group', component: () => import('../views/admin/modules/GroupManagement.vue'), meta: { role: 'organizer' } },
        { path: 'org-level', name: 'organizer-level', component: () => import('../views/admin/modules/LevelManagement.vue'), meta: { role: 'organizer' } },
        { path: 'org-notice', redirect: '/admin/org-event', meta: { role: 'organizer' } },
      ]
    },
  ],
})

function clearAuthCache() {
  localStorage.removeItem('token')
  localStorage.removeItem('user')
  localStorage.removeItem('boyue_auth_user')
}

function shouldRefreshRegistrationUser(user, to) {
  if (!['event-detail', 'profile', 'unit-detail'].includes(to.name)) return false
  if (user?.role !== 'user') return false
  if (user.userType === 'unit_applicant') return true
  if (user.userType === 'unit_admin' || !user.userType) {
    return !user.unitId || !user.unit
  }
  return false
}

async function refreshRegistrationUserIfNeeded(user, to) {
  if (!shouldRefreshRegistrationUser(user, to)) return user

  const { refreshCurrentUser } = useAuth()
  const result = await refreshCurrentUser()
  return result.ok ? result.user : user
}

// 路由守卫
router.beforeEach(async (to) => {
  let user = null
  try {
    const raw = localStorage.getItem('boyue_auth_user')
    if (raw) user = JSON.parse(raw)
  } catch {
    user = null
  }

  if (!user) {
    if (!to.meta.requiresAuth && !to.meta.requiresBackoffice) {
      return true
    }
    return {
      path: '/login',
      query: { redirect: to.fullPath },
      replace: true,
    }
  }

  user = await refreshRegistrationUserIfNeeded(user, to)

  if (!isAllowedWebUser(user)) {
    clearAuthCache()
    if (!to.meta.requiresAuth && !to.meta.requiresBackoffice) {
      return true
    }
    return {
      path: '/login',
      query: { redirect: to.fullPath },
      replace: true,
    }
  }

  if (to.name === 'login') {
    return {
      path: getRoleHomePath(user),
      replace: true,
    }
  }

  if (isBackofficeUser(user) && isRegistrationRoute(to)) {
    return {
      path: getRoleHomePath(user),
      replace: true,
    }
  }

  if (!to.meta.requiresAuth && !to.meta.requiresBackoffice) {
    return true
  }

  if (to.meta.requiresAuth && !isAllowedWebUser(user)) {
    clearAuthCache()
    return {
      path: '/login',
      query: { redirect: to.fullPath },
      replace: true,
    }
  }

  if (to.meta.requiresBackoffice && user.role !== 'admin' && user.role !== 'organizer') {
    return {
      path: getRoleHomePath(user),
      replace: true,
    }
  }

  if (to.meta.requiresUnitAdmin && !isUnitAdminUser(user)) {
    return {
      path: getRoleHomePath(user),
      replace: true,
    }
  }

  if (to.meta.role === 'organizer' && user.role !== 'organizer') {
    return {
      path: getRoleHomePath(user),
      replace: true,
    }
  }

  if (to.path === '/admin' || to.path === '/admin/') {
    return {
      path: getRoleHomePath(user),
      replace: true,
    }
  }

  if (user.role === 'organizer' && to.path.startsWith('/admin') && !isOrganizerRoute(to)) {
    return {
      path: getRoleHomePath(user),
      replace: true,
    }
  }

  const meet = getBackofficeSelectedEvent(user)
  if (meet?.registrationMode === 'SPORTS_MEET' && ['admin-signup','org-single-signup','admin-group','admin-level','org-group','org-level','org-config'].includes(to.name)) {
    return { name: 'sports-meet', params: { eventId: meet.id }, replace: true }
  }
  return true
})

export default router
