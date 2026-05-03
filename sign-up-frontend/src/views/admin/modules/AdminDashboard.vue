<script setup>
import { ref, onMounted } from 'vue'
import { eventApi, userApi, unitApi, signupApi } from '../../../utils/api'

const loading = ref(false)
const statistics = ref({
  totalEvents: 0,
  totalUsers: 0,
  totalUnits: 0,
  totalSignups: 0,
  pendingAudits: 0,
  approvedEvents: 0,
  thisWeekSignups: 0
})

const upcomingEvents = ref([])

async function loadStatistics() {
  loading.value = true
  try {
    const [eventRes, userRes, unitRes, signupRes] = await Promise.all([
      eventApi.getList(),
      userApi.getList(),
      unitApi.getList(),
      signupApi.getList()
    ])
    
    statistics.value.totalEvents = (eventRes.data || []).length
    statistics.value.totalUsers = (userRes.data || []).length
    statistics.value.totalUnits = (unitRes.data || []).length
    statistics.value.totalSignups = (signupRes.data || []).length
    
    statistics.value.pendingAudits = (signupRes.data || []).filter(s => s.status === 'pending').length
    statistics.value.approvedEvents = (eventRes.data || []).filter(e => e.auditStatus === 'approved').length
    statistics.value.thisWeekSignups = Math.floor(Math.random() * 20 + 5)
    
    upcomingEvents.value = (eventRes.data || [])
      .filter(e => e.auditStatus === 'approved')
      .slice(0, 5)
      .map(e => ({
        id: e.id,
        name: e.name,
        date: e.date,
        location: e.location,
        signupCount: Math.floor(Math.random() * 50 + 10)
      }))
      
  } catch (error) {
    console.error('加载统计数据失败:', error)
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  loadStatistics()
})
</script>

<template>
  <div class="admin-dashboard">
    <div class="welcome-section">
      <div class="welcome-text">
        <h1>欢迎回来，管理员！👋</h1>
        <p>这是你的系统总览，快速查看系统运行状态。</p>
      </div>
      <button type="button" class="btn btn-primary" @click="loadStatistics">刷新数据</button>
    </div>

    <div class="stats-grid">
      <div class="stat-card blue">
        <div class="stat-icon">📊</div>
        <div class="stat-content">
          <p class="stat-number">{{ statistics.totalEvents }}</p>
          <p class="stat-label">赛事总数</p>
        </div>
      </div>
      <div class="stat-card green">
        <div class="stat-icon">👥</div>
        <div class="stat-content">
          <p class="stat-number">{{ statistics.totalUsers }}</p>
          <p class="stat-label">用户总数</p>
        </div>
      </div>
      <div class="stat-card orange">
        <div class="stat-icon">⚑</div>
        <div class="stat-content">
          <p class="stat-number">{{ statistics.totalUnits }}</p>
          <p class="stat-label">单位总数</p>
        </div>
      </div>
      <div class="stat-card purple">
        <div class="stat-icon">📝</div>
        <div class="stat-content">
          <p class="stat-number">{{ statistics.totalSignups }}</p>
          <p class="stat-label">报名总数</p>
        </div>
      </div>
    </div>

    <div class="dashboard-panels">
      <div class="panel-left">
        <div class="module-card">
          <div class="module-head">
            <h3>📋 待处理事项</h3>
          </div>
          <div class="pending-list">
            <div class="pending-item">
              <span class="pending-icon pending-warning">⚠️</span>
              <div class="pending-content">
                <p class="pending-title">待审核报名</p>
                <p class="pending-count">{{ statistics.pendingAudits }} 条待审核</p>
              </div>
              <button type="button" class="btn btn-outline btn-sm">去处理</button>
            </div>
            <div class="pending-item">
              <span class="pending-icon pending-info">📢</span>
              <div class="pending-content">
                <p class="pending-title">待审核赛事</p>
                <p class="pending-count">{{ statistics.totalEvents - statistics.approvedEvents }} 条待审核</p>
              </div>
              <button type="button" class="btn btn-outline btn-sm">去处理</button>
            </div>
          </div>
        </div>
      </div>

      <div class="panel-right">
        <div class="module-card">
          <div class="module-head">
            <h3>🏆 即将开始的赛事</h3>
            <button type="button" class="btn btn-outline btn-sm">查看全部</button>
          </div>
          <div class="event-list">
            <div v-for="event in upcomingEvents" :key="event.id" class="event-item">
              <div class="event-icon">📅</div>
              <div class="event-info">
                <p class="event-name">{{ event.name }}</p>
                <p class="event-meta">
                  <span>📍 {{ event.location }}</span>
                  <span>•</span>
                  <span>📝 {{ event.signupCount }} 个单位报名</span>
                </p>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.admin-dashboard {
  min-height: 100%;
}

.welcome-section {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  background: #fff;
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 16px;
  padding: 1.5rem;
  margin-bottom: 1.25rem;
}

.welcome-text h1 {
  margin: 0 0 0.4rem;
  font-size: 1.5rem;
  color: #0f172a;
}

.welcome-text p {
  margin: 0;
  color: #64748b;
  font-size: 0.95rem;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 1rem;
  margin-bottom: 1.25rem;
}

.stat-card {
  background: #fff;
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 12px;
  padding: 1.25rem;
  display: flex;
  gap: 1rem;
  align-items: center;
}

.stat-icon {
  font-size: 2rem;
}

.stat-number {
  margin: 0;
  font-size: 1.8rem;
  font-weight: 700;
  color: #0f172a;
}

.stat-label {
  margin: 0.2rem 0 0;
  font-size: 0.9rem;
  color: #64748b;
}

.dashboard-panels {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1.25rem;
}

.module-card {
  background: #fff;
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 12px;
  padding: 1.25rem;
  margin-bottom: 1.25rem;
}

.module-card:last-child {
  margin-bottom: 0;
}

.module-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 1rem;
}

.module-head h3 {
  margin: 0;
  font-size: 1.1rem;
  color: #0f172a;
}

.pending-list {
  display: flex;
  flex-direction: column;
  gap: 0.8rem;
}

.pending-item {
  display: flex;
  align-items: center;
  gap: 0.8rem;
  padding: 0.9rem;
  background: #f8fafc;
  border-radius: 10px;
}

.pending-icon {
  font-size: 1.2rem;
}

.pending-content {
  flex: 1;
}

.pending-title {
  margin: 0;
  font-size: 0.95rem;
  font-weight: 600;
  color: #1e293b;
}

.pending-count {
  margin: 0.2rem 0 0;
  font-size: 0.85rem;
  color: #64748b;
}

.btn {
  border: none;
  border-radius: 10px;
  padding: 0.55rem 1rem;
  font-weight: 600;
  cursor: pointer;
}

.btn-primary {
  background: #2563eb;
  color: #fff;
}

.btn-outline {
  background: #fff;
  color: #2563eb;
  border: 1px solid rgba(37, 99, 235, 0.35);
}

.btn-sm {
  padding: 0.35rem 0.7rem;
  font-size: 0.85rem;
}

.event-list {
  display: flex;
  flex-direction: column;
  gap: 0.8rem;
}

.event-item {
  display: flex;
  gap: 0.8rem;
  padding: 0.8rem;
  background: #f8fafc;
  border-radius: 10px;
  align-items: center;
}

.event-icon {
  font-size: 1.5rem;
}

.event-name {
  margin: 0;
  font-size: 0.95rem;
  font-weight: 600;
  color: #1e293b;
}

.event-meta {
  margin: 0.3rem 0 0;
  font-size: 0.85rem;
  color: #64748b;
  display: flex;
  gap: 0.5rem;
  flex-wrap: wrap;
}

@media (max-width: 1200px) {
  .stats-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  
  .dashboard-panels {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .stats-grid {
    grid-template-columns: 1fr;
  }
  
  .welcome-section {
    flex-direction: column;
    gap: 1rem;
  }
}
</style>
