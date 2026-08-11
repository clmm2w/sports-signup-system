<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Building2, ChevronLeft, ChevronRight, LogIn, LogOut, Search, UserRound } from '@lucide/vue'
import { useAuth } from '../../composables/useAuth'
import { eventApi } from '../../utils/api'
import AppButton from '../../components/ui/AppButton.vue'
import BrandMark from '../../components/ui/BrandMark.vue'
import EventPassCard from '../../components/ui/EventPassCard.vue'
import SkeletonBlock from '../../components/ui/SkeletonBlock.vue'
import { getThumbnailUrl } from '../../utils/imageUrl'

const router = useRouter()
const { currentUser, isAuthenticated, logout } = useAuth()

const events = ref([])
const loading = ref(false)
const keyword = ref('')
const isUserMenuOpen = ref(false)
const userMenu = ref(null)
const userTrigger = ref(null)
let userMenuCloseTimer = null
const current = new Date()
const selectedMonth = ref(new Date(current.getFullYear(), current.getMonth(), 1))

onMounted(async () => {
  document.addEventListener('pointerdown', handleDocumentPointerDown)
  document.addEventListener('keydown', handleDocumentKeydown)
  loading.value = true
  try {
    const response = await eventApi.getList()
    events.value = (response.data || []).map((event) => event && ({
      id: event.id,
      name: event.name,
      venue: event.location,
      signupStart: event.signupStart ? event.signupStart.split(' ')[0] : '时间待定',
      signupEnd: event.signupEnd ? event.signupEnd.split(' ')[0] : '时间待定',
      status: event.status,
      coverUrl: event.coverUrl || '',
    })).filter(Boolean)
  } catch (error) {
    console.error('获取赛事列表失败:', error)
  } finally {
    loading.value = false
  }
})

onBeforeUnmount(() => {
  clearTimeout(userMenuCloseTimer)
  document.removeEventListener('pointerdown', handleDocumentPointerDown)
  document.removeEventListener('keydown', handleDocumentKeydown)
})

function parseDate(value) {
  if (!value || value === '时间待定' || !value.includes('-')) return null
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year, month - 1, day)
}

function monthKey(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`
}

const monthLabel = computed(() => `${selectedMonth.value.getFullYear()}年${String(selectedMonth.value.getMonth() + 1).padStart(2, '0')}月`)

const filteredEvents = computed(() => {
  const targetMonth = monthKey(selectedMonth.value)
  const searchWord = keyword.value.trim().toLowerCase()
  return events.value.filter((item) => {
    const signupDate = parseDate(item.signupStart)
    const monthMatched = !signupDate || monthKey(signupDate) === targetMonth
    const keywordMatched = !searchWord || item.name.toLowerCase().includes(searchWord)
    return monthMatched && keywordMatched
  })
})

const openCount = computed(() => events.value.filter(item => item.status === 'open').length)

function switchMonth(offset) {
  const next = new Date(selectedMonth.value)
  next.setMonth(next.getMonth() + offset)
  selectedMonth.value = next
}

function goToLogin() { router.push('/login') }
function goToProfile() { closeUserMenu(); router.push('/profile') }

function toggleUserMenu() {
  cancelUserMenuClose()
  isUserMenuOpen.value = !isUserMenuOpen.value
}

function openUserMenu() {
  cancelUserMenuClose()
  isUserMenuOpen.value = true
}

function scheduleUserMenuClose() {
  cancelUserMenuClose()
  userMenuCloseTimer = setTimeout(() => closeUserMenu(), 140)
}

function cancelUserMenuClose() {
  if (userMenuCloseTimer) {
    clearTimeout(userMenuCloseTimer)
    userMenuCloseTimer = null
  }
}

function closeUserMenu(restoreFocus = false) {
  cancelUserMenuClose()
  if (!isUserMenuOpen.value) return
  isUserMenuOpen.value = false
  if (restoreFocus) requestAnimationFrame(() => userTrigger.value?.focus())
}

function handleDocumentPointerDown(event) {
  if (isUserMenuOpen.value && !userMenu.value?.contains(event.target)) closeUserMenu()
}

function handleDocumentKeydown(event) {
  if (event.key === 'Escape' && isUserMenuOpen.value) closeUserMenu(true)
}

function goToUnitManagement() {
  if (!isAuthenticated.value) return router.push('/login')
  router.push(currentUser.value?.unit ? '/unit-detail' : '/profile')
}

function handleLogout() {
  closeUserMenu()
  logout()
}
</script>

<template>
  <div class="home-page">
    <header class="public-header">
      <BrandMark />
      <nav class="public-actions" aria-label="用户操作">
        <AppButton variant="quiet" size="small" @click="goToUnitManagement">
          <template #icon><Building2 :size="18" /></template>
          单位管理
        </AppButton>

        <AppButton v-if="!isAuthenticated" variant="secondary" size="small" @click="goToLogin">
          <template #icon><LogIn :size="18" /></template>
          登录
        </AppButton>

        <div
          v-else
          ref="userMenu"
          class="user-menu"
          :class="{ open: isUserMenuOpen }"
          @mouseenter="openUserMenu"
          @mouseleave="scheduleUserMenuClose"
        >
          <button
            ref="userTrigger"
            type="button"
            class="user-trigger"
            aria-haspopup="menu"
            :aria-expanded="isUserMenuOpen"
            @click="toggleUserMenu"
          >
            <span class="user-avatar">
              <img v-if="currentUser?.avatarUrl" :src="getThumbnailUrl(currentUser.avatarUrl, { width: 96, height: 96 })" alt="" decoding="async" />
              <UserRound v-else :size="18" aria-hidden="true" />
            </span>
            <span>{{ currentUser?.nickname || '用户' }}</span>
          </button>
          <div v-if="isUserMenuOpen" class="user-dropdown" role="menu">
            <button type="button" role="menuitem" @click="goToProfile"><UserRound :size="17" />个人信息</button>
            <button type="button" role="menuitem" @click="handleLogout"><LogOut :size="17" />退出登录</button>
          </div>
        </div>
      </nav>
    </header>

    <main class="home-container">
      <section class="home-hero">
        <div class="hero-copy">
          <p class="hero-kicker"><span></span> SPORT REGISTRATION · CHECK-IN</p>
          <h1><span>从报名到上场，</span><em>每一步都清晰。</em></h1>
          <div class="hero-stats" aria-label="赛事概况">
            <div><strong>{{ events.length }}</strong><span>场赛事</span></div>
            <div><strong>{{ openCount }}</strong><span>正在报名</span></div>
          </div>
        </div>
      </section>

      <section class="event-browser" aria-labelledby="event-browser-title">
        <header class="browser-head">
          <div>
            <h2 id="event-browser-title">查找赛事</h2>
          </div>
          <p>按报名开始月份浏览，或直接搜索赛事名称。</p>
        </header>

        <div class="filters">
          <label class="search-box" for="event-search">
            <Search :size="19" aria-hidden="true" />
            <input id="event-search" v-model="keyword" type="search" aria-label="搜索赛事名称" placeholder="搜索赛事名称" autocomplete="off" />
          </label>

          <div class="month-switch" aria-label="选择报名月份">
            <button type="button" aria-label="上一月" @click="switchMonth(-1)"><ChevronLeft :size="20" /></button>
            <strong>{{ monthLabel }}</strong>
            <button type="button" aria-label="下一月" @click="switchMonth(1)"><ChevronRight :size="20" /></button>
          </div>
        </div>

        <div class="event-results" :aria-busy="loading">
          <p class="sr-only" role="status" aria-live="polite">
            {{ loading ? '正在加载赛事' : `找到 ${filteredEvents.length} 场赛事` }}
          </p>

          <div v-if="loading" class="event-grid" aria-hidden="true">
            <article v-for="index in 4" :key="index" class="event-skeleton">
              <SkeletonBlock height="0.72rem" radius="6px" />
              <SkeletonBlock height="1.8rem" radius="8px" />
              <SkeletonBlock height="1rem" radius="7px" />
              <SkeletonBlock height="3.15rem" radius="0" />
            </article>
          </div>

          <div v-else-if="filteredEvents.length" class="event-grid">
            <EventPassCard v-for="item in filteredEvents" :key="item.id" :event="item" />
          </div>

          <div v-else class="empty-state">
            <div class="empty-mark"><Search :size="22" /></div>
            <div><h3>这个月份还没有匹配赛事</h3><p>切换月份或缩短搜索关键词后再试。</p></div>
          </div>
        </div>
      </section>
    </main>

    <footer class="public-footer">
      <BrandMark compact />
      <p>博樾赛事报名与运营平台</p>
      <span>清晰报名 · 安心上场</span>
    </footer>
  </div>
</template>

<style scoped>
.home-page {
  min-height: 100vh;
  background:
    radial-gradient(circle at 82% 9%, rgba(33, 102, 243, 0.1), transparent 28%),
    linear-gradient(90deg, rgba(33, 102, 243, 0.04) 1px, transparent 1px),
    linear-gradient(rgba(33, 102, 243, 0.04) 1px, transparent 1px),
    var(--canvas);
  background-size: auto, 40px 40px, 40px 40px, auto;
  color: var(--ink);
}

.public-header {
  position: sticky;
  top: 12px;
  z-index: var(--z-header);
  width: min(1180px, calc(100% - 2rem));
  min-height: 68px;
  margin: 0 auto;
  padding: 0.7rem 0.8rem 0.7rem 1rem;
  border: 1px solid rgba(255, 255, 255, 0.9);
  border-radius: 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  background: rgba(255, 255, 255, 0.76);
  box-shadow: 0 12px 36px rgba(16, 24, 40, 0.08);
  backdrop-filter: blur(20px) saturate(170%);
}

.public-actions { display: flex; align-items: center; gap: 0.35rem; }
.user-menu { position: relative; }
.user-trigger { min-height: 40px; border: 1px solid var(--line); border-radius: 999px; padding: 0 0.72rem 0 0.38rem; display: flex; align-items: center; gap: 0.45rem; background: #fff; color: var(--ink); font-weight: 680; cursor: pointer; }
.user-avatar { width: 30px; height: 30px; border-radius: 50%; display: grid; place-items: center; overflow: hidden; background: var(--brand-soft); color: var(--brand); }.user-avatar img { width: 100%; height: 100%; object-fit: cover; }
.user-dropdown { position: absolute; top: calc(100% + 8px); right: 0; min-width: 150px; padding: 0.38rem; border: 1px solid var(--line); border-radius: 14px; background: rgba(255,255,255,.96); box-shadow: var(--shadow-lift); backdrop-filter: blur(18px); transform-origin: top right; animation: menu-materialize 180ms var(--ease-out) both; }.user-dropdown::before { content: ''; position: absolute; left: 0; right: 0; top: -9px; height: 9px; }.user-dropdown button { width: 100%; min-height: 40px; border: 0; border-radius: 10px; padding: 0 .65rem; display: flex; align-items: center; gap: .5rem; background: transparent; color: var(--text-secondary); cursor: pointer; }.user-dropdown button:hover { background: var(--surface-soft); color: var(--ink); }
@keyframes menu-materialize { from { opacity: 0; transform: translateY(-5px) scale(.98); } }

.home-container { width: min(1180px, calc(100% - 2rem)); margin: 0 auto; padding: clamp(2.5rem, 5vw, 4rem) 0 4rem; }
.home-hero { width: 100%; }
.hero-kicker, .section-kicker { margin: 0; color: var(--brand); font: 760 .72rem/1 var(--font-data); letter-spacing: .12em; }.hero-kicker { display: flex; align-items: center; gap: .55rem; }.hero-kicker span { width: 26px; height: 3px; border-radius: 99px; background: linear-gradient(90deg, var(--brand), var(--finish)); }
.hero-copy h1 { margin: 1.2rem 0 0; display: flex; align-items: baseline; white-space: nowrap; font-size: clamp(2.65rem, 5vw, 4.5rem); line-height: .98; letter-spacing: -.065em; }.hero-copy h1 em { color: var(--brand); font-style: normal; }
.hero-stats { margin-top: 1.45rem; display: flex; flex-wrap: wrap; gap: 1.5rem; }.hero-stats div { min-width: 88px; }.hero-stats strong { display: block; color: var(--ink); font: 760 1.45rem/1 var(--font-data); letter-spacing: -.05em; }.hero-stats span { display: block; margin-top: .38rem; color: var(--text-muted); font-size: .78rem; }

.event-browser { margin-top: clamp(2rem, 3.5vw, 3rem); }.browser-head { display: flex; align-items: end; justify-content: space-between; gap: 2rem; padding-bottom: .85rem; border-bottom: 1px solid var(--line); }.browser-head h2 { margin: 0; font-size: clamp(1.8rem, 3vw, 2.5rem); letter-spacing: -.04em; }.browser-head > p { max-width: 360px; margin: 0; color: var(--text-muted); font-size: .9rem; text-align: right; }
.filters { margin-top: 1rem; padding: .72rem; border: 1px solid var(--line-soft); border-radius: var(--radius-card); display: grid; grid-template-columns: minmax(0,1fr) auto; gap: .7rem; background: rgba(255,255,255,.82); box-shadow: var(--shadow-card); }.search-box { min-height: 48px; border: 1px solid transparent; border-radius: 12px; padding: 0 .9rem; display: flex; align-items: center; gap: .65rem; background: var(--surface-soft); color: var(--text-muted); }.search-box:focus-within { border-color: var(--brand); box-shadow: 0 0 0 4px var(--focus-ring); background: #fff; }.search-box input { width: 100%; border: 0; outline: 0; background: transparent; color: var(--ink); }
.month-switch { min-width: 235px; display: grid; grid-template-columns: 44px minmax(120px,1fr) 44px; align-items: center; gap: .3rem; }.month-switch button { width: 44px; height: 44px; border: 1px solid var(--line); border-radius: 12px; display: grid; place-items: center; background: #fff; color: var(--brand); cursor: pointer; }.month-switch strong { text-align: center; font: 720 .9rem/1 var(--font-data); }
.event-grid { margin-top: 1rem; display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 1rem; }
.event-skeleton { min-height: 286px; border: 1px solid var(--line-soft); border-radius: var(--radius-panel); padding: 1.2rem; display: grid; grid-template-rows: auto auto 1fr auto; gap: 1.1rem; background: #fff; box-shadow: var(--shadow-card); overflow: hidden; }.event-skeleton :deep(.skeleton-block:first-child) { width: 32%; }.event-skeleton :deep(.skeleton-block:nth-child(2)) { width: 78%; }.event-skeleton :deep(.skeleton-block:nth-child(3)) { width: 58%; }.event-skeleton :deep(.skeleton-block:last-child) { width: calc(100% + 2.4rem); margin: 0 -1.2rem -1.2rem; }
.empty-state { margin-top: 1rem; min-height: 170px; border: 1px dashed #c5cdd8; border-radius: var(--radius-panel); display: flex; align-items: center; justify-content: center; gap: 1rem; background: rgba(255,255,255,.7); }.empty-mark { width: 48px; height: 48px; border-radius: 16px; display: grid; place-items: center; background: var(--brand-soft); color: var(--brand); }.empty-state h3 { margin: 0; font-size: 1rem; }.empty-state p { margin: .28rem 0 0; color: var(--text-muted); font-size: .88rem; }
.public-footer { width: min(1180px, calc(100% - 2rem)); margin: 0 auto; padding: 1.25rem 0 2rem; border-top: 1px solid var(--line); display: flex; align-items: center; gap: .75rem; color: var(--text-muted); font-size: .8rem; }.public-footer p { margin: 0; color: var(--ink); font-weight: 680; }.public-footer span { margin-left: auto; font-family: var(--font-data); letter-spacing: .04em; }

@media (max-width: 900px) { .event-grid { grid-template-columns: 1fr; } }
@media (max-width: 620px) {
  .public-header { top: 8px; width: calc(100% - 1rem); min-height: 62px; padding: .6rem; }.public-header :deep(.brand-copy small) { display: none; }.public-actions :deep(.app-button span) { display: none; }.public-actions :deep(.app-button) { width: 40px; min-height: 40px; padding: 0; }.user-trigger > span:last-child { display: none; }.user-trigger { padding-right: .38rem; }
  .home-container { width: calc(100% - 1rem); padding-top: 3rem; }.hero-copy h1 { display: block; white-space: normal; font-size: clamp(2.55rem, 13vw, 4rem); }.hero-copy h1 span, .hero-copy h1 em { display: block; }.hero-stats { gap: .8rem; }.hero-stats div { min-width: 78px; }
  .browser-head { align-items: flex-start; }.browser-head > p { display: none; }.filters { grid-template-columns: 1fr; padding: .6rem; }.month-switch { min-width: 0; width: 100%; }.empty-state { padding: 1rem; justify-content: flex-start; }.public-footer span { display: none; }
}
@media (prefers-reduced-motion: reduce) { .user-dropdown { animation: menu-fade 120ms var(--ease-out) both; } @keyframes menu-fade { from { opacity: 0; } } }
@media (prefers-reduced-transparency: reduce) { .public-header, .user-dropdown { background: #fff; backdrop-filter: none; } }
</style>
