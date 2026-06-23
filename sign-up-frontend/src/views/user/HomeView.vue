<script setup>
import { computed, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAuth } from '../../composables/useAuth'
import { eventApi } from '../../utils/api'

const router = useRouter()
const { currentUser, isAuthenticated, logout } = useAuth()

const events = ref([])
const loading = ref(false)

onMounted(async () => {
  loading.value = true
  try {
    const response = await eventApi.getList()
    const eventList = response.data || []
    events.value = eventList.map(event => {
      if (!event) return null
      return {
        id: event.id,
        name: event.name,
        venue: event.location,
        signupStart: event.signupStart ? event.signupStart.split(' ')[0] : '未知',
        signupEnd: event.signupEnd ? event.signupEnd.split(' ')[0] : '未知',
        status: event.status,
        coverUrl: event.coverUrl || '',
      }
    }).filter(Boolean)
  } catch (error) {
    console.error('获取赛事列表失败:', error)
  } finally {
    loading.value = false
  }
})

const keyword = ref('')
const current = new Date()
const selectedMonth = ref(new Date(current.getFullYear(), current.getMonth(), 1))

function parseDate(value) {
  if (!value || value === '未知' || !value.includes('-')) {
    return new Date()
  }
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year, month - 1, day)
}

function monthKey(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`
}

const monthLabel = computed(() => {
  const year = selectedMonth.value.getFullYear()
  const month = String(selectedMonth.value.getMonth() + 1).padStart(2, '0')
  return `${year}年${month}月`
})

const filteredEvents = computed(() => {
  const targetMonth = monthKey(selectedMonth.value)
  const searchWord = keyword.value.trim().toLowerCase()

  return events.value.filter((item) => {
    let monthMatched = true
    if (item.signupStart) {
      const signupMonth = monthKey(parseDate(item.signupStart))
      monthMatched = signupMonth === targetMonth
    }
    const keywordMatched = searchWord.length === 0 || item.name.toLowerCase().includes(searchWord)
    return monthMatched && keywordMatched
  })
})

function switchMonth(offset) {
  const next = new Date(selectedMonth.value)
  next.setMonth(next.getMonth() + offset)
  selectedMonth.value = next
}

function goToDetail(eventId) {
  router.push(`/events/${eventId}`)
}

function goToLogin() {
  router.push('/login')
}

function goToProfile() {
  router.push('/profile')
}

function goToUnitManagement() {
  if (!isAuthenticated.value) {
    router.push('/login')
    return
  }

  if (currentUser.value?.unit) {
    router.push('/unit-detail')
    return
  }

  router.push('/profile')
}

function handleLogout() {
  logout()
}

function formatDateRange(start, end) {
  return `${start} ~ ${end}`
}

function statusLabel(status) {
  if (status === 'upcoming') return '报名未开始'
  if (status === 'open') return '点击报名'
  return '报名已结束'
}

function statusClass(status) {
  if (status === 'upcoming') return 'is-upcoming'
  if (status === 'open') return 'is-open'
  return 'is-ended'
}
</script>

<template>
  <div class="home-page">
    <header class="top-nav glass">
      <div class="brand-wrap">
        <h1 class="brand">博樾科技</h1>
        <span class="brand-tag">赛事专区</span>
      </div>
      <div class="top-actions">
        <button type="button" class="unit-link" @click="goToUnitManagement">单位管理</button>

        <button v-if="!isAuthenticated" type="button" class="login-link" @click="goToLogin">登录</button>

        <div v-else class="user-menu">
          <button type="button" class="user-trigger" aria-haspopup="menu">
            <span class="user-avatar" aria-hidden="true">
              <img v-if="currentUser?.avatarUrl" :src="currentUser.avatarUrl" alt="" />
              <span v-else>👤</span>
            </span>
            <span class="user-name">{{ currentUser?.nickname || '用户' }}</span>
          </button>
          <div class="user-dropdown">
            <button type="button" @click="goToProfile">个人信息</button>
            <button type="button" @click="handleLogout">退出登录</button>
          </div>
        </div>
      </div>
    </header>

    <main class="container">
      <section class="title-block">
        <p class="eyebrow">Sport Events</p>
        <h2>近期赛事</h2>
      </section>

      <section class="filters glass">
        <label class="search-box" for="event-search">
          <span aria-hidden="true">⌕</span>
          <input
            id="event-search"
            v-model="keyword"
            type="text"
            placeholder="请输入赛事名称"
            autocomplete="off"
          />
        </label>

        <div class="month-switch">
          <button type="button" class="month-btn" aria-label="上一月" @click="switchMonth(-1)">‹</button>
          <div class="month-label">{{ monthLabel }}</div>
          <button type="button" class="month-btn" aria-label="下一月" @click="switchMonth(1)">›</button>
        </div>
      </section>

      <section class="event-grid" v-if="filteredEvents.length > 0">
        <article
          v-for="(item, index) in filteredEvents"
          :key="item.id"
          class="event-card"
          :style="{ animationDelay: `${index * 60}ms` }"
        >
          <div class="event-cover" aria-hidden="true">
            <img v-if="item.coverUrl" :src="item.coverUrl" alt="" />
            <span v-else>赛事</span>
          </div>

          <div class="event-content" @click="goToDetail(item.id)">
            <h3>{{ item.name }}</h3>

            <p class="meta-line">
              <span aria-hidden="true">⌖</span>
              <span>比赛场馆 {{ item.venue }}</span>
            </p>

            <p class="meta-line">
              <span aria-hidden="true">◴</span>
              <span>报名时间 {{ formatDateRange(item.signupStart, item.signupEnd) }}</span>
            </p>
          </div>

          <div class="actions">
            <button
              type="button"
              class="status-trigger"
              :class="statusClass(item.status)"
              @click="goToDetail(item.id)"
            >
              {{ statusLabel(item.status) }}
            </button>
          </div>
        </article>
      </section>

      <section v-else class="empty-state glass">
        <h3>当前月份暂无匹配赛事</h3>
        <p>尝试切换月份或调整搜索关键词。</p>
      </section>
    </main>
  </div>
</template>

<style scoped>
.home-page {
  --accent-red: #ff3b30;
  --accent-orange: #ff6a00;
  --accent-soft: rgba(255, 106, 0, 0.12);
  min-height: 100vh;
  background:
    radial-gradient(circle at 8% 6%, rgba(255, 106, 0, 0.18) 0%, transparent 34%),
    radial-gradient(circle at 85% 10%, rgba(255, 59, 48, 0.14) 0%, transparent 30%),
    linear-gradient(180deg, #f8f8f9 0%, #edeef1 100%);
  color: #111827;
}

.glass {
  background: rgba(255, 255, 255, 0.74);
  backdrop-filter: blur(10px);
  border: 1px solid rgba(15, 23, 42, 0.08);
  box-shadow: 0 10px 30px rgba(15, 23, 42, 0.06);
}

.top-nav {
  position: sticky;
  top: 0;
  z-index: 10;
  width: min(1200px, calc(100% - 2rem));
  margin: 1rem auto 0;
  padding: 1rem 1.3rem;
  border-radius: 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.brand-wrap {
  display: flex;
  align-items: baseline;
  gap: 0.75rem;
}

.brand {
  font-family: 'SF Pro Display', 'PingFang SC', 'Helvetica Neue', sans-serif;
  font-size: 1.65rem;
  font-weight: 680;
  line-height: 1;
  letter-spacing: 0.02em;
}

.brand-tag {
  color: var(--accent-orange);
  font-size: 0.95rem;
  font-weight: 560;
}

.top-actions {
  display: flex;
  align-items: center;
  gap: 0.6rem;
}

.unit-link,
.login-link,
.user-trigger {
  border: 1px solid rgba(255, 106, 0, 0.35);
  border-radius: 999px;
  color: #9a3412;
  text-decoration: none;
  padding: 0.43rem 1.1rem;
  font-weight: 560;
  background: rgba(255, 255, 255, 0.9);
  transition: all 0.2s ease;
  cursor: pointer;
}

.unit-link:hover,
.login-link:hover,
.user-trigger:hover {
  transform: translateY(-1px);
  background: var(--accent-soft);
  border-color: rgba(255, 59, 48, 0.4);
}

.user-menu {
  position: relative;
}

.user-avatar {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: #fff2e8;
  display: grid;
  place-items: center;
  overflow: hidden;
  flex: 0 0 auto;
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.user-dropdown {
  position: absolute;
  right: 0;
  top: 100%;          /* 改成 100%，贴紧上方 */
  padding-top: 10px;  /* 内部撑开，不留空隙 */
  min-width: 130px;
  padding: 0.4rem;
  border-radius: 12px;
  border: 1px solid rgba(255, 106, 0, 0.24);
  background: rgba(255, 255, 255, 0.98);
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.12);
  opacity: 0;
  pointer-events: none;
  transform: translateY(-4px);
  transition: all 0.16s ease;
  z-index: 999; /* 确保在最上层 */
}

.user-menu {
  position: relative; /* 必须保留，否则下拉定位异常 */
}

/* 把 hover 从 .user-menu 改成父元素 + 下拉一起触发 */
.user-menu:hover .user-dropdown,
.user-dropdown:hover {
  opacity: 1;
  pointer-events: auto;
  transform: translateY(0);
}

.user-dropdown button {
  width: 100%;
  border: none;
  background: transparent;
  text-align: left;
  padding: 0.55rem 0.55rem;
  border-radius: 8px;
  color: #374151;
  cursor: pointer;
}

.user-dropdown button:hover {
  background: rgba(255, 106, 0, 0.1);
}

.container {
  width: min(1200px, calc(100% - 2rem));
  margin: 3rem auto 0;
  padding-bottom: 4rem;
}

.title-block {
  position: relative;
  text-align: center;
  margin-bottom: 1.8rem;
}

.title-block::after {
  content: '';
  display: block;
  width: min(220px, 38vw);
  height: 3px;
  margin: 0.95rem auto 0;
  background: linear-gradient(90deg, transparent 0%, rgba(255, 106, 0, 0.72) 28%, rgba(255, 59, 48, 0.8) 72%, transparent 100%);
  transform: skewX(-24deg);
}

.eyebrow {
  color: #9a3412;
  text-transform: uppercase;
  letter-spacing: 0.18em;
  font-size: 0.74rem;
  margin-bottom: 0.45rem;
  font-weight: 560;
}

.title-block h2 {
  font-family: 'SF Pro Display', 'PingFang SC', 'Helvetica Neue', sans-serif;
  font-size: clamp(2rem, 5vw, 3.2rem);
  font-weight: 700;
  letter-spacing: -0.02em;
}

.filters {
  border-radius: 20px;
  padding: 1.15rem;
  display: grid;
  gap: 1rem;
  grid-template-columns: 1fr auto;
  align-items: center;
}

.search-box {
  height: 50px;
  border-radius: 14px;
  border: 1px solid rgba(255, 106, 0, 0.2);
  background: rgba(255, 255, 255, 0.92);
  display: flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0 0.95rem;
}

.search-box span { color: #ea580c; }
.search-box input {
  width: 100%;
  border: none;
  background: transparent;
  outline: none;
  color: #111827;
  font-size: 0.95rem;
}

.month-switch {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.month-btn {
  width: 42px;
  height: 42px;
  border-radius: 999px;
  border: 1px solid rgba(255, 106, 0, 0.28);
  background: rgba(255, 255, 255, 0.9);
  color: #c2410c;
  font-size: 1.35rem;
  cursor: pointer;
}

.month-btn:hover { box-shadow: 0 8px 20px rgba(255, 106, 0, 0.24); }

.month-label {
  min-width: 130px;
  text-align: center;
  border: 1px solid rgba(255, 106, 0, 0.24);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.92);
  padding: 0.56rem 0.9rem;
  color: #7c2d12;
  font-weight: 600;
}

.event-grid {
  margin-top: 1.35rem;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 1rem;
}

.event-card {
  position: relative;
  overflow: hidden;
  border-radius: 22px;
  border: 1px solid rgba(255, 106, 0, 0.16);
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.86) 0%, rgba(255, 255, 255, 0.78) 100%);
  padding: 1.35rem;
  display: grid;
  grid-template-columns: 74px 1fr auto;
  align-items: center;
  gap: 1rem;
  min-height: 180px;
  animation: card-enter 0.5s ease forwards;
  opacity: 0;
  transform: translateY(10px);
  transition: transform 0.22s ease, box-shadow 0.22s ease, border-color 0.22s ease;
}

.event-card::after {
  content: '';
  position: absolute;
  top: -48px;
  right: -70px;
  width: 180px;
  height: 140px;
  background: linear-gradient(145deg, rgba(255, 106, 0, 0.26), rgba(255, 59, 48, 0.04));
  transform: rotate(-18deg);
  pointer-events: none;
}

.event-card:hover {
  transform: translateY(-3px);
  border-color: rgba(255, 106, 0, 0.34);
  box-shadow: 0 14px 30px rgba(255, 106, 0, 0.2);
}

.event-cover {
  width: 74px;
  height: 74px;
  border-radius: 16px;
  border: 1px solid rgba(255, 106, 0, 0.28);
  background: linear-gradient(145deg, #fff2e8, #fff8f2);
  color: #c2410c;
  display: grid;
  place-items: center;
  overflow: hidden;
}

.event-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.event-content { cursor: pointer; position: relative; z-index: 2; }
.event-content h3 { font-size: 1.2rem; font-weight: 660; margin-bottom: 0.8rem; }
.meta-line { display: flex; gap: 0.5rem; color: #475569; font-size: 0.93rem; }
.meta-line + .meta-line { margin-top: 0.4rem; }

.actions { display: grid; gap: 0.6rem; position: relative; z-index: 2; }

.status-trigger {
  border: none;
  border-radius: 12px;
  font-size: 0.9rem;
  font-weight: 600;
  padding: 0.58rem 1rem;
  min-width: 98px;
  color: #fff;
  cursor: pointer;
}

.status-trigger.is-upcoming { background: linear-gradient(145deg, #3b82f6, #2563eb); }
.status-trigger.is-open { background: linear-gradient(145deg, #ff3b30, #ff6a00); }
.status-trigger.is-ended { background: linear-gradient(145deg, #6b7280, #4b5563); }

.empty-state { margin-top: 1.35rem; border-radius: 22px; text-align: center; padding: 2.3rem 1rem; }
.empty-state p { margin-top: 0.45rem; color: #64748b; }

@keyframes card-enter { to { opacity: 1; transform: translateY(0); } }

@media (max-width: 992px) { .event-grid { grid-template-columns: 1fr; } }

@media (max-width: 768px) {
  .top-nav { width: calc(100% - 1rem); padding: 0.9rem 0.85rem; }
  .container { width: calc(100% - 1rem); margin-top: 2rem; }
  .filters { grid-template-columns: 1fr; }
  .month-switch { justify-content: space-between; }
  .month-label { flex: 1; }
  .event-card { grid-template-columns: 1fr; }
  .actions { grid-template-columns: 1fr; }
}
</style>
