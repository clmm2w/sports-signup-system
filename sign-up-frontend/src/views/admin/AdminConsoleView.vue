<script setup>
import { computed, reactive, ref, watch, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuth } from '../../composables/useAuth'
import { userApi, unitApi, eventApi } from '../../utils/api'

const router = useRouter()
const route = useRoute()
const { currentUser, logout } = useAuth()

const role = computed(() => currentUser.value?.role || 'admin')
const isOrganizer = computed(() => role.value === 'organizer')

const adminGroups = reactive([
  {
    key: 'system',
    title: '系统管理',
    icon: '▦',
    expanded: true,
    items: [
      { key: 'dashboard', label: '总览台', icon: '📊', path: '/admin/dashboard' },
      { key: 'user', label: '用户管理', icon: '◌', path: '/admin/user' },
      { key: 'unit', label: '单位管理', icon: '⚑', path: '/admin/unit' },
      { key: 'audit-event', label: '审核赛事', icon: '✓', path: '/admin/audit-event' },
      { key: 'event', label: '赛事管理', icon: '☰', path: '/admin/event' },
      { key: 'event-home', label: '赛事主页', icon: '⌂', path: '/admin/event-home' },
      { key: 'group', label: '组别管理', icon: '✎', path: '/admin/group' },
      { key: 'level', label: '级别管理', icon: '✎', path: '/admin/level' },
      { key: 'account', label: '账号管理', icon: '✎', path: '/admin/account' },
      { key: 'system-config', label: '系统配置', icon: '⚙', path: '/admin/system-config' },
    ],
  },
  {
    key: 'signup',
    title: '报名管理',
    icon: '✎',
    expanded: true,
    items: [{ key: 'single-signup', label: '参赛报名', icon: '◌', path: '/admin/single-signup' }, { key: 'signup-audit', label: '报名审核', icon: '◌', path: '/admin/signup-audit' }],
  },
  {
    key: 'people',
    title: '人员管理',
    icon: '◌',
    expanded: true,
    items: [
      { key: 'personal-info', label: '个人信息', icon: '◎', path: '/admin/personal-info' },
      { key: 'athlete', label: '运动员管理', icon: '◌', path: '/admin/athlete' },
      { key: 'team', label: '队伍信息管理', icon: '⚑', path: '/admin/team' },
    ],
  },
])

const organizerGroups = reactive([
  {
    key: 'workbench',
    title: '主办方工作台',
    icon: '▣',
    expanded: true,
    items: [
      { key: 'org-dashboard', label: '工作台', icon: '⌂', path: '/admin/org-dashboard' },
      { key: 'org-event', label: '我的赛事', icon: '☰', path: '/admin/org-event' },
      { key: 'org-event-home', label: '赛事主页', icon: '⌂', path: '/admin/org-event-home' },
      { key: 'org-signup', label: '报名审核', icon: '◌', path: '/admin/org-signup' },
      { key: 'org-single-signup', label: '参赛报名', icon: '◌', path: '/admin/org-single-signup' },
      {
        key: 'org-config',
        label: '赛事配置',
        icon: '⚙',
        expanded: true,
        children: [
          { key: 'org-group', label: '组别管理', icon: '✎', path: '/admin/org-group' },
          { key: 'org-level', label: '级别管理', icon: '✎', path: '/admin/org-level' },
        ],
      },
      { key: 'org-notice', label: '通知公告', icon: '✉', path: '/admin/org-notice' },
      { key: 'personal-info', label: '个人信息', icon: '◎', path: '/admin/personal-info' },
    ],
  },
])

const groups = computed(() => (isOrganizer.value ? organizerGroups : adminGroups))

const activeItem = computed(() => {
  const path = route.path
  for (const group of groups.value) {
    for (const item of group.items) {
      if (item.path === path) return item.key
      if (item.children?.length) {
        const child = item.children.find(sub => sub.path === path)
        if (child) return child.key
      }
    }
  }
  return isOrganizer.value ? 'org-dashboard' : 'event-home'
})

const activeLabel = computed(() => {
  const path = route.path
  for (const group of groups.value) {
    for (const item of group.items) {
      if (item.path === path) return item.label
      if (item.children?.length) {
        const child = item.children.find(sub => sub.path === path)
        if (child) return child.label
      }
    }
  }
  return isOrganizer.value ? '主办方工作台' : '请选择菜单'
})

function toggleGroup(groupKey) {
  const target = groups.value.find(group => group.key === groupKey)
  if (!target) return
  target.expanded = !target.expanded
}

function toggleSubmenu(itemKey) {
  for (const group of groups.value) {
    const target = group.items.find(item => item.key === itemKey && item.children)
    if (target) {
      target.expanded = !target.expanded
      return
    }
  }
}

function selectItem(item) {
  if (item.children?.length) {
    toggleSubmenu(item.key)
    return
  }
  router.push(item.path)
}

function handleLogout() {
  logout()
  router.replace('/login')
}

function openProfile() {
  router.push('/admin/personal-info')
}
</script>

<template>
  <div class="admin-console" :class="{ 'is-organizer': isOrganizer }">
    <aside class="sidebar">
      <div class="sidebar-top">
        <p class="sidebar-kicker">{{ isOrganizer ? 'Organizer Console' : 'Admin Console' }}</p>
        <h2>{{ isOrganizer ? '主办方后台' : '管理后台' }}</h2>
        <p class="sidebar-note">
          {{ isOrganizer ? '仅展示你负责的赛事范围与运营模块。' : '展示平台全量功能与系统管理模块。' }}
        </p>
      </div>

      <nav class="sidebar-nav">
        <div v-for="group in groups" :key="group.key" class="nav-group">
          <button type="button" class="nav-group-title" @click="toggleGroup(group.key)">
            <span class="group-icon">{{ group.icon }}</span>
            <span>{{ group.title }}</span>
            <span class="expand-icon" :class="{ collapsed: !group.expanded }">›</span>
          </button>

          <div v-show="group.expanded" class="nav-items">
            <template v-for="item in group.items" :key="item.key">
              <button
                type="button"
                class="nav-item"
                :class="{ active: activeItem === item.key }"
                @click="selectItem(item)"
              >
                <span class="item-icon">{{ item.icon }}</span>
                <span>{{ item.label }}</span>
                <span v-if="item.children?.length" class="sub-expand" :class="{ collapsed: !item.expanded }">›</span>
              </button>

              <div v-if="item.children?.length && item.expanded" class="sub-items">
                <button
                  v-for="sub in item.children"
                  :key="sub.key"
                  type="button"
                  class="sub-item"
                  :class="{ active: activeItem === sub.key }"
                  @click="selectItem(sub)"
                >
                  <span class="item-icon">{{ sub.icon }}</span>
                  <span>{{ sub.label }}</span>
                </button>
              </div>
            </template>
          </div>
        </div>
      </nav>
    </aside>

    <main class="workspace">
      <header class="workspace-header">
        <div>
          <p class="workspace-kicker">{{ isOrganizer ? '主办方工作台' : '系统控制台' }}</p>
          <h1>{{ activeLabel }}</h1>
        </div>
        <div class="admin-menu">
          <button type="button" class="admin-trigger" aria-haspopup="menu">
            <span class="avatar-icon">
              <img v-if="currentUser?.avatarUrl" :src="currentUser.avatarUrl" alt="" />
              <span v-else>👤</span>
            </span>
            <span>{{ currentUser?.nickname || currentUser?.username || 'admin' }}</span>
          </button>
          <div class="admin-dropdown">
            <button type="button" @click="openProfile">个人信息</button>
            <button type="button" @click="handleLogout">退出登录</button>
          </div>
        </div>
      </header>

      <div class="workspace-content">
        <router-view />
      </div>
    </main>
  </div>
</template>

<style scoped>
.admin-console {
  display: flex;
  min-height: 100vh;
  background: #f1f5f9;
}

.sidebar {
  width: 260px;
  background: #fff;
  border-right: 1px solid rgba(148, 163, 184, 0.24);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
}

.sidebar-top {
  padding: 1.2rem 1rem 0.6rem;
  border-bottom: 1px solid rgba(148, 163, 184, 0.14);
}

.sidebar-kicker,
.workspace-kicker {
  margin: 0;
  color: #64748b;
  font-size: 0.78rem;
  letter-spacing: 0.12em;
  text-transform: uppercase;
}

.sidebar-top h2 {
  margin: 0.25rem 0 0;
  font-size: 1.3rem;
}

.sidebar-note {
  margin: 0.45rem 0 0;
  color: #64748b;
  font-size: 0.88rem;
  line-height: 1.6;
}

.sidebar-nav {
  flex: 1;
  overflow-y: auto;
  padding: 0.8rem 0;
}

.nav-group {
  margin-bottom: 0.3rem;
}

.nav-group-title {
  width: 100%;
  border: none;
  background: transparent;
  text-align: left;
  padding: 0.65rem 1.1rem;
  font-size: 0.9rem;
  color: #475569;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.nav-group-title:hover {
  background: rgba(148, 163, 184, 0.1);
}

.group-icon {
  width: 20px;
  text-align: center;
}

.expand-icon {
  margin-left: auto;
  transition: transform 0.2s;
}

.expand-icon:not(.collapsed) {
  transform: rotate(90deg);
}

.nav-items {
  padding: 0.2rem 0;
}

.nav-item {
  width: 100%;
  border: none;
  background: transparent;
  text-align: left;
  padding: 0.55rem 1.1rem 0.55rem 2.4rem;
  font-size: 0.88rem;
  color: #64748b;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.nav-item:hover {
  background: rgba(37, 99, 235, 0.08);
  color: #2563eb;
}

.nav-item.active {
  background: rgba(37, 99, 235, 0.12);
  color: #2563eb;
  font-weight: 600;
}

.item-icon {
  width: 20px;
  text-align: center;
}

.sub-expand {
  margin-left: auto;
  transition: transform 0.2s;
}

.sub-expand:not(.collapsed) {
  transform: rotate(90deg);
}

.sub-items {
  padding: 0.1rem 0 0.3rem;
}

.sub-item {
  width: 100%;
  border: none;
  background: transparent;
  text-align: left;
  padding: 0.45rem 1.1rem 0.45rem 3.2rem;
  font-size: 0.86rem;
  color: #64748b;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 0.45rem;
}

.sub-item:hover {
  background: rgba(37, 99, 235, 0.08);
  color: #2563eb;
}

.sub-item.active {
  background: rgba(37, 99, 235, 0.12);
  color: #2563eb;
  font-weight: 600;
}

.workspace {
  flex: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.workspace-header {
  background: #fff;
  border-bottom: 1px solid rgba(148, 163, 184, 0.24);
  padding: 1rem 1.25rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.workspace-header h1 {
  margin: 0.25rem 0 0;
  font-size: 1.4rem;
  color: #0f172a;
}

.admin-menu {
  position: relative;
  padding-bottom: 8px;
  margin-bottom: -8px;
}

.admin-trigger {
  border: 1px solid rgba(37, 99, 235, 0.26);
  background: #fff;
  color: #1e3a8a;
  border-radius: 999px;
  height: 38px;
  padding: 0 0.75rem;
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  cursor: pointer;
}

.avatar-icon {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: #dbeafe;
  display: grid;
  place-items: center;
  font-size: 0.82rem;
  overflow: hidden;
  flex: 0 0 auto;
}

.avatar-icon img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.admin-dropdown {
  position: absolute;
  right: 0;
  top: 100%;
  min-width: 130px;
  border: 1px solid rgba(37, 99, 235, 0.24);
  border-radius: 10px;
  background: #fff;
  box-shadow: 0 12px 28px rgba(15, 23, 42, 0.14);
  padding: 0.35rem;
  opacity: 0;
  pointer-events: none;
  transform: translateY(-2px);
  transition: all 0.16s ease;
  z-index: 20;
}

.admin-menu:hover .admin-dropdown,
.admin-dropdown:hover {
  opacity: 1;
  pointer-events: auto;
  transform: translateY(0);
}

.admin-dropdown button {
  width: 100%;
  border: none;
  background: transparent;
  text-align: left;
  padding: 0.55rem;
  border-radius: 8px;
  color: #334155;
  cursor: pointer;
}

.admin-dropdown button:hover {
  background: rgba(37, 99, 235, 0.1);
}

.workspace-content {
  flex: 1;
  overflow-y: auto;
  padding: 1.25rem;
}

.placeholder {
  padding: 1.2rem;
}

@media (max-width: 980px) {
  .admin-console {
    flex-direction: column;
  }

  .sidebar {
    width: 100%;
    border-right: none;
    border-bottom: 1px solid rgba(148, 163, 184, 0.24);
  }

  .stats-grid,
  .dashboard-panels {
    grid-template-columns: 1fr;
  }

  .module-head,
  .notice-card {
    flex-direction: column;
  }

  .module-table-row {
    grid-template-columns: 1.4fr 1fr 1fr 0.7fr;
  }
}
</style>
