<script setup>
import { ref, onMounted } from 'vue'
import { useAuth } from '../../../composables/useAuth'
import { eventApi, signupApi } from '../../../utils/api'

const { currentUser } = useAuth()

const stats = ref({
  total: 0,    // 我的赛事
  open: 0,     // 开放报名
  signuping: 0, // 待处理报名
  notice: 0    // 待发布通知
})

async function loadStats() {
  try {
    const [eventRes, signupRes] = await Promise.all([
      eventApi.getMyEvents(),
      signupApi.getMySignups()
    ])

    const events = eventRes.data || []
    const signups = signupRes.data || []

    stats.value.total = events.length
    stats.value.open = events.filter(e => e.status === '报名中').length
    stats.value.signuping = signups.filter(s => s.status === 'pending').length
    stats.value.notice = 0
  } catch (error) {
    console.error('加载统计数据失败:', error)
  }
}

onMounted(() => {
  loadStats()
})
</script>

<template>
  <section class="organizer-dashboard">
    <div class="stats-grid">
      <article class="stat-card"><p>我的赛事</p><strong>{{ stats.total }}</strong></article>
      <article class="stat-card"><p>开放报名</p><strong>{{ stats.open }}</strong></article>
      <article class="stat-card"><p>待处理报名</p><strong>{{ stats.signuping }}</strong></article>
      <article class="stat-card"><p>待发布通知</p><strong>{{ stats.notice }}</strong></article>
    </div>
  </section>
</template>

<style scoped>
.organizer-dashboard {
  display: grid;
  gap: 1rem;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 1rem;
}

.stat-card {
  background: #fff;
  border: 1px solid rgba(148, 163, 184, 0.2);
  border-radius: 18px;
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.05);
  padding: 1rem 1.1rem;
}

.stat-card p {
  margin: 0;
  color: #64748b;
  font-size: 0.88rem;
}

.stat-card strong {
  display: block;
  margin-top: 0.6rem;
  font-size: 1.8rem;
  color: #0f172a;
}

@media (max-width: 980px) {
  .stats-grid {
    grid-template-columns: 1fr 1fr;
  }
}
</style>
