<script setup>
import { computed, markRaw, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  BadgeCheck,
  Building2,
  CalendarDays,
  ChevronRight,
  ClipboardCheck,
  ContactRound,
  House,
  KeyRound,
  Layers3,
  LayoutDashboard,
  LibraryBig,
  ListChecks,
  LogOut,
  Menu,
  PanelLeftClose,
  PanelLeftOpen,
  Settings2,
  ShieldCheck,
  SlidersHorizontal,
  Trophy,
  UserCog,
  UserRound,
  UsersRound,
  X,
} from '@lucide/vue'
import { useAuth } from '../../composables/useAuth'
import BrandMark from '../../components/ui/BrandMark.vue'

const router = useRouter()
const route = useRoute()
const { currentUser, logout } = useAuth()

const role = computed(() => currentUser.value?.role || 'admin')
const isOrganizer = computed(() => role.value === 'organizer')
const isUserMenuOpen = ref(false)
const isSidebarOpen = ref(false)
const isDesktopViewport = ref(true)
const isSidebarCollapsed = ref(false)
const collapsedSubmenu = ref(null)
const collapsedSubmenuPanel = ref(null)
const collapsedSubmenuAnchor = ref(null)
const collapsedSubmenuPosition = ref({ top: '0px', left: '82px' })
const adminMenu = ref(null)
const adminTrigger = ref(null)
let adminMenuCloseTimer = null
let desktopMediaQuery = null

const SIDEBAR_STORAGE_KEY = 'boyue_admin_sidebar_collapsed'

try {
  isSidebarCollapsed.value = localStorage.getItem(SIDEBAR_STORAGE_KEY) === 'true'
} catch {
  isSidebarCollapsed.value = false
}

const effectiveSidebarCollapsed = computed(() => isDesktopViewport.value && isSidebarCollapsed.value)

const icon = component => markRaw(component)

const adminGroups = reactive([
  {
    key: 'system', title: '赛事中枢', icon: icon(ShieldCheck), expanded: true,
    items: [
      { key: 'dashboard', label: '运营总览', icon: icon(LayoutDashboard), path: '/admin/dashboard' },
      { key: 'user', label: '用户管理', icon: icon(UsersRound), path: '/admin/user' },
      { key: 'unit', label: '单位管理', icon: icon(Building2), path: '/admin/unit' },
      { key: 'audit-event', label: '审核赛事', icon: icon(ClipboardCheck), path: '/admin/audit-event' },
      { key: 'event', label: '赛事管理', icon: icon(CalendarDays), path: '/admin/event' },
      { key: 'event-home', label: '赛事主页', icon: icon(House), path: '/admin/event-home' },
    ],
  },
  {
    key: 'catalog', title: '竞赛配置', icon: icon(SlidersHorizontal), expanded: true,
    items: [
      { key: 'group', label: '组别管理', icon: icon(Layers3), path: '/admin/group' },
      { key: 'level', label: '级别管理', icon: icon(ListChecks), path: '/admin/level' },
      { key: 'project-catalog', label: '项目管理', icon: icon(LibraryBig), path: '/admin/project-catalog' },
      { key: 'system-config', label: '系统配置', icon: icon(Settings2), path: '/admin/system-config' },
    ],
  },
  {
    key: 'signup', title: '报名与人员', icon: icon(BadgeCheck), expanded: true,
    items: [
      { key: 'single-signup', label: '参赛报名', icon: icon(Trophy), path: '/admin/single-signup' },
      { key: 'signup-audit', label: '报名审核', icon: icon(ClipboardCheck), path: '/admin/signup-audit' },
      { key: 'athlete', label: '运动员管理', icon: icon(ContactRound), path: '/admin/athlete' },
      { key: 'team', label: '队伍信息管理', icon: icon(UsersRound), path: '/admin/team' },
      { key: 'account', label: '账号管理', icon: icon(KeyRound), path: '/admin/account' },
      { key: 'personal-info', label: '个人信息', icon: icon(UserRound), path: '/admin/personal-info' },
    ],
  },
])

const organizerGroups = reactive([
  {
    key: 'workbench', title: '我的赛事', icon: icon(Trophy), expanded: true,
    items: [
      { key: 'org-dashboard', label: '运营总览', icon: icon(LayoutDashboard), path: '/admin/org-dashboard' },
      { key: 'org-event', label: '赛事管理', icon: icon(CalendarDays), path: '/admin/org-event' },
      { key: 'org-event-home', label: '赛事主页', icon: icon(House), path: '/admin/org-event-home' },
      { key: 'org-signup', label: '报名审核', icon: icon(ClipboardCheck), path: '/admin/org-signup' },
      { key: 'org-single-signup', label: '参赛报名', icon: icon(Trophy), path: '/admin/org-single-signup' },
      {
        key: 'org-config', label: '赛事配置', icon: icon(SlidersHorizontal), expanded: true,
        children: [
          { key: 'org-group', label: '组别管理', icon: icon(Layers3), path: '/admin/org-group' },
          { key: 'org-level', label: '级别管理', icon: icon(ListChecks), path: '/admin/org-level' },
        ],
      },
      { key: 'personal-info', label: '个人信息', icon: icon(UserRound), path: '/admin/personal-info' },
    ],
  },
])

const groups = computed(() => isOrganizer.value ? organizerGroups : adminGroups)

const activeItem = computed(() => {
  for (const group of groups.value) {
    for (const item of group.items) {
      if (item.path === route.path) return item.key
      const child = item.children?.find(sub => sub.path === route.path)
      if (child) return child.key
    }
  }
  return isOrganizer.value ? 'org-dashboard' : 'dashboard'
})

const activeLabel = computed(() => {
  for (const group of groups.value) {
    for (const item of group.items) {
      if (item.path === route.path) return item.label
      const child = item.children?.find(sub => sub.path === route.path)
      if (child) return child.label
    }
  }
  return isOrganizer.value ? '主办方工作台' : '管理后台'
})

function toggleGroup(groupKey) {
  const target = groups.value.find(group => group.key === groupKey)
  if (target) target.expanded = !target.expanded
}

function toggleSubmenu(itemKey) {
  for (const group of groups.value) {
    const target = group.items.find(item => item.key === itemKey && item.children)
    if (target) { target.expanded = !target.expanded; return }
  }
}

function isItemActive(item) {
  return activeItem.value === item.key || item.children?.some(child => child.key === activeItem.value)
}

function closeCollapsedSubmenu(restoreFocus = false) {
  const restoreTarget = collapsedSubmenuAnchor.value
  collapsedSubmenu.value = null
  collapsedSubmenuAnchor.value = null
  if (restoreFocus) requestAnimationFrame(() => restoreTarget?.focus())
}

async function openCollapsedSubmenu(item, trigger) {
  if (collapsedSubmenu.value?.key === item.key) {
    closeCollapsedSubmenu(true)
    return
  }

  const rect = trigger.getBoundingClientRect()
  const estimatedHeight = 54 + item.children.length * 42
  collapsedSubmenuPosition.value = {
    top: `${Math.max(12, Math.min(rect.top, window.innerHeight - estimatedHeight - 12))}px`,
    left: `${rect.right + 10}px`,
  }
  collapsedSubmenuAnchor.value = trigger
  collapsedSubmenu.value = item
  await nextTick()
  collapsedSubmenuPanel.value?.querySelector('[role="menuitem"]')?.focus()
}

function selectItem(item, event) {
  if (item.children?.length) {
    if (effectiveSidebarCollapsed.value) return openCollapsedSubmenu(item, event.currentTarget)
    return toggleSubmenu(item.key)
  }
  closeCollapsedSubmenu()
  router.push(item.path)
}

function selectCollapsedSubItem(item) {
  closeCollapsedSubmenu()
  router.push(item.path)
}

function handleCollapsedSubmenuKeydown(event) {
  const items = [...(collapsedSubmenuPanel.value?.querySelectorAll('[role="menuitem"]') || [])]
  if (!items.length) return
  const index = items.indexOf(document.activeElement)
  if (event.key === 'Escape') {
    event.preventDefault()
    closeCollapsedSubmenu(true)
  } else if (event.key === 'ArrowDown') {
    event.preventDefault()
    items[(index + 1) % items.length].focus()
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    items[(index - 1 + items.length) % items.length].focus()
  } else if (event.key === 'Home') {
    event.preventDefault()
    items[0].focus()
  } else if (event.key === 'End') {
    event.preventDefault()
    items.at(-1).focus()
  }
}

function handleCollapsedSubmenuFocusout() {
  requestAnimationFrame(() => {
    if (
      collapsedSubmenu.value
      && !collapsedSubmenuPanel.value?.contains(document.activeElement)
      && document.activeElement !== collapsedSubmenuAnchor.value
    ) closeCollapsedSubmenu()
  })
}

function toggleDesktopSidebar() {
  closeCollapsedSubmenu()
  isSidebarCollapsed.value = !isSidebarCollapsed.value
  try {
    localStorage.setItem(SIDEBAR_STORAGE_KEY, String(isSidebarCollapsed.value))
  } catch {
    // The layout still works when browser storage is unavailable.
  }
}

function syncDesktopViewport(event) {
  isDesktopViewport.value = event.matches
  if (!event.matches) closeCollapsedSubmenu()
}

function handleViewportChange() {
  closeCollapsedSubmenu()
}

function toggleAdminMenu() {
  cancelAdminMenuClose()
  isUserMenuOpen.value = !isUserMenuOpen.value
}

function openAdminMenu() {
  cancelAdminMenuClose()
  isUserMenuOpen.value = true
}

function scheduleAdminMenuClose() {
  cancelAdminMenuClose()
  adminMenuCloseTimer = setTimeout(() => closeAdminMenu(), 140)
}

function cancelAdminMenuClose() {
  if (adminMenuCloseTimer) {
    clearTimeout(adminMenuCloseTimer)
    adminMenuCloseTimer = null
  }
}

function closeAdminMenu(restoreFocus = false) {
  cancelAdminMenuClose()
  if (!isUserMenuOpen.value) return
  isUserMenuOpen.value = false
  if (restoreFocus) requestAnimationFrame(() => adminTrigger.value?.focus())
}

function handleDocumentPointerDown(event) {
  if (isUserMenuOpen.value && !adminMenu.value?.contains(event.target)) closeAdminMenu()
  if (
    collapsedSubmenu.value
    && !collapsedSubmenuPanel.value?.contains(event.target)
    && !collapsedSubmenuAnchor.value?.contains(event.target)
  ) closeCollapsedSubmenu()
}

function handleDocumentKeydown(event) {
  if (event.key !== 'Escape') return
  if (collapsedSubmenu.value) closeCollapsedSubmenu(true)
  else if (isUserMenuOpen.value) closeAdminMenu(true)
}

function handleLogout() {
  closeAdminMenu()
  logout()
  router.replace('/login')
}

function openProfile() {
  closeAdminMenu()
  router.push('/admin/personal-info')
}

onMounted(() => {
  desktopMediaQuery = window.matchMedia('(min-width: 981px)')
  isDesktopViewport.value = desktopMediaQuery.matches
  desktopMediaQuery.addEventListener('change', syncDesktopViewport)
  document.addEventListener('pointerdown', handleDocumentPointerDown)
  document.addEventListener('keydown', handleDocumentKeydown)
  window.addEventListener('resize', handleViewportChange)
  window.addEventListener('scroll', handleViewportChange, true)
})

onBeforeUnmount(() => {
  clearTimeout(adminMenuCloseTimer)
  desktopMediaQuery?.removeEventListener('change', syncDesktopViewport)
  document.removeEventListener('pointerdown', handleDocumentPointerDown)
  document.removeEventListener('keydown', handleDocumentKeydown)
  window.removeEventListener('resize', handleViewportChange)
  window.removeEventListener('scroll', handleViewportChange, true)
})

watch(() => route.fullPath, () => {
  isSidebarOpen.value = false
  closeCollapsedSubmenu()
  closeAdminMenu()
})
</script>

<template>
  <div class="admin-console" :class="{ 'is-organizer': isOrganizer, 'sidebar-open': isSidebarOpen, 'sidebar-collapsed': effectiveSidebarCollapsed }">
    <Transition name="sidebar-scrim">
      <button v-if="isSidebarOpen" class="sidebar-scrim" type="button" aria-label="关闭导航" @click="isSidebarOpen = false"></button>
    </Transition>

    <aside class="sidebar" :aria-label="isOrganizer ? '主办方导航' : '管理员导航'">
      <div class="sidebar-brand">
        <BrandMark :compact="effectiveSidebarCollapsed" />
        <button class="sidebar-close" type="button" aria-label="关闭导航" @click="isSidebarOpen = false"><X :size="20" /></button>
      </div>

      <div class="console-identity">
        <span class="identity-signal"></span>
        <div>
          <p>{{ isOrganizer ? 'ORGANIZER ACCESS' : 'SYSTEM ACCESS' }}</p>
          <strong>{{ isOrganizer ? '主办方工作台' : '赛事运营中枢' }}</strong>
        </div>
      </div>

      <nav class="sidebar-nav">
        <section v-for="group in groups" :key="group.key" class="nav-group">
          <button v-show="!effectiveSidebarCollapsed" type="button" class="nav-group-title" :aria-expanded="group.expanded" @click="toggleGroup(group.key)">
            <component :is="group.icon" :size="17" aria-hidden="true" />
            <span>{{ group.title }}</span>
            <ChevronRight class="expand-icon" :class="{ expanded: group.expanded }" :size="16" aria-hidden="true" />
          </button>

          <div v-show="effectiveSidebarCollapsed || group.expanded" class="nav-items">
            <template v-for="item in group.items" :key="item.key">
              <button
                type="button"
                class="nav-item"
                :class="{ active: isItemActive(item) }"
                :title="effectiveSidebarCollapsed ? item.label : undefined"
                :aria-label="effectiveSidebarCollapsed ? item.label : undefined"
                :aria-current="activeItem === item.key ? 'page' : undefined"
                :aria-haspopup="effectiveSidebarCollapsed && item.children?.length ? 'menu' : undefined"
                :aria-expanded="item.children?.length ? (effectiveSidebarCollapsed ? collapsedSubmenu?.key === item.key : item.expanded) : undefined"
                @click="selectItem(item, $event)"
              >
                <component :is="item.icon" :size="19" aria-hidden="true" />
                <span>{{ item.label }}</span>
                <ChevronRight v-if="item.children?.length" class="sub-expand" :class="{ expanded: item.expanded }" :size="16" aria-hidden="true" />
              </button>

              <div v-if="item.children?.length && item.expanded && !effectiveSidebarCollapsed" class="sub-items">
                <button
                  v-for="sub in item.children"
                  :key="sub.key"
                  type="button"
                  class="sub-item"
                  :class="{ active: activeItem === sub.key }"
                  :aria-current="activeItem === sub.key ? 'page' : undefined"
                  @click="selectItem(sub)"
                >
                  <component :is="sub.icon" :size="17" aria-hidden="true" />
                  <span>{{ sub.label }}</span>
                </button>
              </div>
            </template>
          </div>
        </section>
      </nav>

      <div class="sidebar-foot">
        <div class="credential-chip"><span>ACCESS</span><strong>{{ isOrganizer ? 'ORGANIZER' : 'ADMIN' }}</strong></div>
        <p>博樾赛事 · 安全工作区</p>
      </div>
    </aside>

    <main class="workspace">
      <header class="workspace-header">
        <div class="workspace-title">
          <button class="mobile-menu" type="button" aria-label="打开导航" @click="isSidebarOpen = true"><Menu :size="21" /></button>
          <button
            class="desktop-sidebar-toggle"
            type="button"
            :aria-label="effectiveSidebarCollapsed ? '展开导航' : '收起导航'"
            :aria-expanded="!effectiveSidebarCollapsed"
            :title="effectiveSidebarCollapsed ? '展开导航' : '收起导航'"
            @click="toggleDesktopSidebar"
          >
            <PanelLeftOpen v-if="effectiveSidebarCollapsed" :size="20" aria-hidden="true" />
            <PanelLeftClose v-else :size="20" aria-hidden="true" />
          </button>
          <div>
            <p class="workspace-kicker">{{ isOrganizer ? '主办方工作台' : '系统控制台' }}</p>
            <h1>{{ activeLabel }}</h1>
          </div>
        </div>

        <div
          ref="adminMenu"
          class="admin-menu"
          :class="{ open: isUserMenuOpen }"
          @mouseenter="openAdminMenu"
          @mouseleave="scheduleAdminMenuClose"
        >
          <button ref="adminTrigger" type="button" class="admin-trigger" aria-haspopup="menu" :aria-expanded="isUserMenuOpen" @click="toggleAdminMenu">
            <span class="avatar-icon">
              <img v-if="currentUser?.avatarUrl" :src="currentUser.avatarUrl" alt="" />
              <UserRound v-else :size="18" aria-hidden="true" />
            </span>
            <span class="admin-name">{{ currentUser?.nickname || currentUser?.username || '管理员' }}</span>
            <ChevronRight class="admin-chevron" :size="15" aria-hidden="true" />
          </button>
          <div v-if="isUserMenuOpen" class="admin-dropdown" role="menu">
            <button type="button" role="menuitem" @click="openProfile"><UserCog :size="17" />个人信息</button>
            <button type="button" role="menuitem" @click="handleLogout"><LogOut :size="17" />退出登录</button>
          </div>
        </div>
      </header>

      <div class="workspace-content">
        <router-view />
      </div>
    </main>

    <Teleport to="body">
      <Transition name="collapsed-submenu">
        <div
          v-if="collapsedSubmenu"
          ref="collapsedSubmenuPanel"
          class="collapsed-submenu-popover"
          :style="collapsedSubmenuPosition"
          role="menu"
          :aria-label="collapsedSubmenu.label"
          @keydown="handleCollapsedSubmenuKeydown"
          @focusout="handleCollapsedSubmenuFocusout"
        >
          <p>{{ collapsedSubmenu.label }}</p>
          <button
            v-for="sub in collapsedSubmenu.children"
            :key="sub.key"
            type="button"
            role="menuitem"
            :class="{ active: activeItem === sub.key }"
            @click="selectCollapsedSubItem(sub)"
          >
            <component :is="sub.icon" :size="17" aria-hidden="true" />
            <span>{{ sub.label }}</span>
          </button>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<style scoped>
.admin-console { display: flex; min-height: 100vh; background: var(--canvas); color: var(--ink); }
.sidebar { position: sticky; top: 0; z-index: var(--z-drawer); width: 264px; height: 100vh; border-right: 1px solid var(--line); display: flex; flex-direction: column; flex: 0 0 auto; background: rgba(255,255,255,.94); box-shadow: 8px 0 34px rgba(16,24,40,.04); backdrop-filter: blur(24px) saturate(150%); transition: width var(--duration-panel) var(--ease-out); }
.sidebar-brand { min-height: 76px; padding: .9rem 1rem; border-bottom: 1px solid var(--line-soft); display: flex; align-items: center; justify-content: space-between; }.sidebar-close { display: none; }
.console-identity { margin: .9rem .8rem .45rem; padding: .8rem; border: 1px solid #cbd8ef; border-radius: 14px; display: grid; grid-template-columns: 5px minmax(0,1fr); gap: .72rem; align-items: center; background: linear-gradient(135deg,#f5f8ff,#fff); }.identity-signal { width: 5px; height: 100%; min-height: 38px; border-radius: 99px; background: linear-gradient(var(--brand) 0 62%,var(--finish) 62%); }.console-identity p { margin: 0; color: var(--brand); font: 760 .61rem/1 var(--font-data); letter-spacing: .11em; }.console-identity strong { display: block; margin-top: .34rem; color: var(--ink); font-size: .88rem; }
.sidebar-nav { flex: 1; overflow-y: auto; padding: .3rem .65rem 1rem; scrollbar-width: thin; scrollbar-color: #c5ceda transparent; }.nav-group { margin-top: .68rem; }.nav-group-title { width: 100%; min-height: 34px; border: 0; padding: 0 .55rem; display: flex; align-items: center; gap: .45rem; background: transparent; color: #7b8798; font-size: .7rem; font-weight: 760; letter-spacing: .05em; cursor: pointer; }.nav-group-title span { text-transform: uppercase; }.expand-icon, .sub-expand { margin-left: auto; transition: transform 180ms var(--ease-in-out); }.expand-icon.expanded, .sub-expand.expanded { transform: rotate(90deg); }
.nav-items { margin-top: .28rem; display: grid; gap: .16rem; }.nav-item, .sub-item { position: relative; width: 100%; min-height: 44px; border: 1px solid transparent; border-radius: 11px; padding: 0 .72rem; display: flex; align-items: center; gap: .66rem; background: transparent; color: #536176; font-size: .88rem; font-weight: 640; text-align: left; cursor: pointer; transition: transform var(--duration-press) var(--ease-out), background var(--duration-fast) ease, color var(--duration-fast) ease, border-color var(--duration-fast) ease; }.nav-item:hover, .sub-item:hover { background: var(--surface-soft); color: var(--ink); }.nav-item.active, .sub-item.active { border-color: #c7d7f5; background: var(--brand-soft); color: var(--brand); font-weight: 740; }.nav-item.active::before, .sub-item.active::before { content: ''; position: absolute; left: -4px; top: 10px; bottom: 10px; width: 3px; border-radius: 99px; background: var(--brand); }.sub-items { margin: .18rem 0 .35rem 1.2rem; padding-left: .5rem; border-left: 1px dashed #c5ced9; display: grid; gap: .12rem; }.sub-item { min-height: 40px; font-size: .83rem; }
.sidebar-foot { margin-top: auto; padding: .8rem; border-top: 1px solid var(--line-soft); }.credential-chip { border: 1px dashed #bfc8d5; border-radius: 10px; padding: .65rem .72rem; display: flex; align-items: center; justify-content: space-between; background: #f8f9fb; }.credential-chip span { color: var(--text-muted); font: 680 .6rem/1 var(--font-data); letter-spacing: .1em; }.credential-chip strong { color: var(--brand); font: 760 .68rem/1 var(--font-data); }.sidebar-foot p { margin: .5rem 0 0; color: #98a2b3; font-size: .68rem; text-align: center; }
.workspace { min-width: 0; flex: 1; display: flex; flex-direction: column; }.workspace-header { position: sticky; top: 0; z-index: var(--z-header); min-height: 76px; padding: .8rem clamp(1rem,2vw,1.5rem); border-bottom: 1px solid rgba(215,220,228,.78); display: flex; align-items: center; justify-content: space-between; gap: 1rem; background: rgba(255,255,255,.78); backdrop-filter: blur(20px) saturate(160%); }.workspace-title { display: flex; align-items: center; gap: .75rem; }.workspace-kicker { margin: 0; color: var(--brand); font: 750 .64rem/1 var(--font-data); letter-spacing: .1em; }.workspace-header h1 { margin: .3rem 0 0; color: var(--ink); font-size: 1.24rem; line-height: 1; letter-spacing: -.025em; }.mobile-menu, .desktop-sidebar-toggle { width: 42px; height: 42px; border: 1px solid var(--line); border-radius: 12px; place-items: center; background: #fff; color: var(--ink); cursor: pointer; }.mobile-menu { display: none; }.desktop-sidebar-toggle { display: grid; }
.admin-menu { position: relative; }.admin-trigger { min-height: 44px; border: 1px solid var(--line); border-radius: 999px; padding: 0 .68rem 0 .38rem; display: flex; align-items: center; gap: .5rem; background: #fff; color: var(--ink); font-weight: 680; cursor: pointer; }.avatar-icon { width: 32px; height: 32px; border-radius: 50%; display: grid; place-items: center; overflow: hidden; background: var(--brand-soft); color: var(--brand); }.avatar-icon img { width: 100%; height: 100%; object-fit: cover; }.admin-chevron { color: var(--text-muted); transform: rotate(90deg); transition: transform 180ms var(--ease-in-out); }.admin-menu.open .admin-chevron { transform: rotate(-90deg); }.admin-dropdown { position: absolute; top: calc(100% + 8px); right: 0; min-width: 150px; padding: .4rem; border: 1px solid var(--line); border-radius: 14px; background: rgba(255,255,255,.97); box-shadow: var(--shadow-lift); backdrop-filter: blur(18px); transform-origin: top right; animation: admin-menu-materialize 180ms var(--ease-out) both; }.admin-dropdown::before { content: ''; position: absolute; left: 0; right: 0; top: -9px; height: 9px; }.admin-dropdown button { width: 100%; min-height: 40px; border: 0; border-radius: 10px; padding: 0 .65rem; display: flex; align-items: center; gap: .5rem; background: transparent; color: var(--text-secondary); cursor: pointer; }.admin-dropdown button:hover { background: var(--surface-soft); color: var(--ink); }
@keyframes admin-menu-materialize { from { opacity: 0; transform: translateY(-5px) scale(.98); } }
.workspace-content { min-width: 0; flex: 1; overflow: auto; padding: clamp(.75rem,2vw,1.25rem); }.sidebar-scrim { display: none; }
.sidebar-collapsed .sidebar { width: 72px; }
.sidebar-collapsed .sidebar-brand { justify-content: center; padding-inline: .5rem; }
.sidebar-collapsed .console-identity, .sidebar-collapsed .sidebar-foot { display: none; }
.sidebar-collapsed .sidebar-nav { padding: .55rem .5rem 1rem; }
.sidebar-collapsed .nav-group { margin-top: .3rem; }
.sidebar-collapsed .nav-group + .nav-group { padding-top: .45rem; border-top: 1px solid var(--line-soft); }
.sidebar-collapsed .nav-items { margin-top: 0; gap: .22rem; }
.sidebar-collapsed .nav-item { min-height: 46px; justify-content: center; padding: 0; }
.sidebar-collapsed .nav-item > span, .sidebar-collapsed .nav-item > .sub-expand { display: none; }
.sidebar-collapsed .nav-item.active::before { left: -5px; }
.collapsed-submenu-popover { position: fixed; z-index: var(--z-popover); min-width: 188px; padding: .45rem; border: 1px solid var(--line); border-radius: 14px; background: rgba(255,255,255,.98); box-shadow: var(--shadow-lift); backdrop-filter: blur(18px) saturate(150%); }
.collapsed-submenu-popover p { margin: 0; padding: .45rem .62rem .55rem; color: var(--text-muted); font-size: .72rem; font-weight: 760; letter-spacing: .06em; }
.collapsed-submenu-popover button { width: 100%; min-height: 42px; border: 0; border-radius: 10px; padding: 0 .68rem; display: flex; align-items: center; gap: .58rem; background: transparent; color: var(--text-secondary); font: inherit; font-size: .86rem; font-weight: 650; cursor: pointer; }
.collapsed-submenu-popover button:hover, .collapsed-submenu-popover button:focus-visible { background: var(--surface-soft); color: var(--ink); }
.collapsed-submenu-popover button.active { background: var(--brand-soft); color: var(--brand); }
.collapsed-submenu-enter-active, .collapsed-submenu-leave-active { transition: opacity var(--duration-fast) var(--ease-out), transform var(--duration-fast) var(--ease-out); }
.collapsed-submenu-enter-from, .collapsed-submenu-leave-to { opacity: 0; transform: translateX(-6px) scale(.98); }

@media (max-width: 980px) {
  .sidebar { position: fixed; left: 0; width: 264px; transform: translateX(-105%); transition: transform 260ms var(--ease-drawer); box-shadow: 20px 0 70px rgba(16,24,40,.2); }.sidebar-open .sidebar { transform: none; }.sidebar-close { width: 40px; height: 40px; border: 0; border-radius: 50%; display: grid; place-items: center; background: var(--surface-soft); color: var(--ink); }.sidebar-scrim { position: fixed; inset: 0; z-index: calc(var(--z-drawer) - 1); width: 100%; height: 100%; border: 0; display: block; background: rgba(9,16,29,.42); backdrop-filter: blur(5px); }.mobile-menu { display: grid; }.desktop-sidebar-toggle { display: none; }.workspace-header { min-height: 68px; }
}
.sidebar-scrim-enter-active { transition: opacity var(--duration-base) var(--ease-out); }
.sidebar-scrim-leave-active { transition: opacity var(--duration-fast) var(--ease-out); }
.sidebar-scrim-enter-from, .sidebar-scrim-leave-to { opacity: 0; }
@media (max-width: 560px) { .workspace-content { padding: .5rem; }.workspace-kicker { display: none; }.workspace-header h1 { margin: 0; font-size: 1.08rem; }.admin-name { display: none; }.admin-trigger { padding-right: .38rem; }.sidebar { width: min(86vw, 300px); } }
@media (prefers-reduced-motion: reduce) { .sidebar, .expand-icon, .sub-expand, .collapsed-submenu-enter-active, .collapsed-submenu-leave-active { transition: none; }.admin-dropdown { animation: admin-menu-fade 120ms var(--ease-out) both; }.sidebar-scrim-enter-active, .sidebar-scrim-leave-active { transition: opacity 120ms var(--ease-out); } @keyframes admin-menu-fade { from { opacity: 0; } } }
@media (prefers-reduced-transparency: reduce) { .sidebar, .workspace-header, .admin-dropdown, .collapsed-submenu-popover { background: #fff; backdrop-filter: none; }.sidebar-scrim { backdrop-filter: none; } }
</style>
