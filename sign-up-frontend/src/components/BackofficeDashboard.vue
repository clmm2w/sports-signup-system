<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, ChevronRight, RefreshCw } from '@lucide/vue'
import { useAuth } from '../composables/useAuth'
import { useToast } from '../composables/useToast'
import { setBackofficeSelectedEvent } from '../composables/useBackofficeEventContext'
import { dashboardApi } from '../utils/api'

const props = defineProps({
  mode: {
    type: String,
    required: true,
    validator: value => ['admin', 'organizer'].includes(value)
  }
})

const router = useRouter()
const { currentUser } = useAuth()
const { showToast } = useToast()

const overview = ref(null)
const loading = ref(true)
const refreshing = ref(false)
const loadError = ref('')

const isOrganizer = computed(() => props.mode === 'organizer')
const stats = computed(() => overview.value?.summary || {})

const metricCards = computed(() => {
  if (isOrganizer.value) {
    return [
      { key: 'events', mark: '赛', label: '我的赛事', value: stats.value.totalEvents, note: `${stats.value.approvedEvents || 0} 场已通过`, target: { path: '/admin/org-event' } },
      { key: 'open', mark: '开', label: '报名开放', value: stats.value.registrationOpenEvents, note: '正在接收报名', target: eventStageTarget('open') },
      { key: 'units', mark: '队', label: '报名单位', value: stats.value.totalUnits, note: `${stats.value.totalSignups || 0} 份报名`, target: { path: '/admin/org-signup' } },
      { key: 'pending', mark: '审', label: '待审报名', value: stats.value.pendingSignups, note: '需要尽快处理', target: signupTarget({ status: 'pending' }), urgent: (stats.value.pendingSignups || 0) > 0 },
      { key: 'week', mark: '周', label: '本周新增', value: stats.value.signupsThisWeek, note: `${stats.value.closingSoonEvents || 0} 场即将截止`, target: { path: '/admin/org-signup' } }
    ]
  }

  return [
    { key: 'events', mark: '赛', label: '赛事总数', value: stats.value.totalEvents, note: `${stats.value.approvedEvents || 0} 场已通过`, target: { path: '/admin/event' } },
    { key: 'signups', mark: '报', label: '报名总数', value: stats.value.totalSignups, note: `${stats.value.pendingSignups || 0} 条待审核`, target: signupTarget({ status: stats.value.pendingSignups > 0 ? 'pending' : undefined }), urgent: (stats.value.pendingSignups || 0) > 0 },
    { key: 'week', mark: '周', label: '本周新增', value: stats.value.signupsThisWeek, note: '自然周报名量', target: signupTarget() },
    { key: 'users', mark: '人', label: '用户总数', value: stats.value.totalUsers, note: '系统注册用户', target: { path: '/admin/user' } },
    { key: 'units', mark: '队', label: '单位总数', value: stats.value.totalUnits, note: '已录入参赛单位', target: { path: '/admin/unit' } }
  ]
})

const lifecycleStages = computed(() => [
  { key: 'audit', label: '待审核', value: stats.value.pendingEvents || 0, hint: '赛事准入', tone: 'amber', target: isOrganizer.value ? { path: '/admin/org-event', query: { auditStatus: 'pending' } } : { path: '/admin/audit-event', query: { auditStatus: 'pending' } } },
  { key: 'open', label: '报名开放', value: stats.value.registrationOpenEvents || 0, hint: '正在报名', tone: 'blue', target: eventStageTarget('open') },
  { key: 'upcoming', label: '等待开赛', value: stats.value.upcomingEvents || 0, hint: '报名已截止', tone: 'violet', target: eventStageTarget('upcoming') },
  { key: 'running', label: '比赛进行', value: stats.value.runningEvents || 0, hint: '赛期内', tone: 'green', target: eventStageTarget('running') },
  { key: 'ended', label: '已经结束', value: stats.value.endedEvents || 0, hint: '历史赛事', tone: 'slate', target: eventStageTarget('ended') }
])
const lifecycleTotal = computed(() => lifecycleStages.value.reduce((total, stage) => total + stage.value, 0))

const taskItems = computed(() => {
  if (isOrganizer.value) {
    return [
      { key: 'signup', label: '审核报名资料', value: stats.value.pendingSignups || 0, unit: '条待处理', target: signupTarget({ status: 'pending' }), tone: 'urgent' },
      { key: 'closing', label: '关注报名截止', value: stats.value.closingSoonEvents || 0, unit: '场在 7 日内截止', target: eventStageTarget('closing-soon'), tone: 'warning' },
      { key: 'pending-event', label: '跟进赛事审核', value: stats.value.pendingEvents || 0, unit: '场等待审核', target: { path: '/admin/org-event', query: { auditStatus: 'pending' } }, tone: 'neutral' },
      { key: 'rejected', label: '修正驳回赛事', value: stats.value.rejectedEvents || 0, unit: '场需要修改', target: { path: '/admin/org-event', query: { auditStatus: 'rejected' } }, tone: 'danger' }
    ]
  }

  return [
    { key: 'event', label: '审核赛事', value: stats.value.pendingEvents || 0, unit: '场待审核', target: { path: '/admin/audit-event', query: { auditStatus: 'pending' } }, tone: 'urgent' },
    { key: 'signup', label: '审核报名', value: stats.value.pendingSignups || 0, unit: '条待处理', target: signupTarget({ status: 'pending' }), tone: 'urgent' },
    { key: 'rejected', label: '查看驳回赛事', value: stats.value.rejectedEvents || 0, unit: '场被驳回', target: { path: '/admin/event', query: { auditStatus: 'rejected' } }, tone: 'danger' },
    { key: 'closing', label: '关注报名截止', value: stats.value.closingSoonEvents || 0, unit: '场在 7 日内截止', target: eventStageTarget('closing-soon'), tone: 'warning' }
  ]
})

const priorityTotal = computed(() => (stats.value.pendingEvents || 0) + (stats.value.pendingSignups || 0) + (stats.value.rejectedEvents || 0))

const heroTitle = computed(() => {
  if (!overview.value) return isOrganizer.value ? '赛事运营工作台' : '系统运营总览'
  if (priorityTotal.value > 0) return `还有 ${formatNumber(priorityTotal.value)} 项需要处理`
  return isOrganizer.value ? '你负责的赛事运行平稳' : '系统当前运行平稳'
})

const heroDescription = computed(() => {
  if (!overview.value) return '正在汇总赛事、报名和待办数据。'
  if (isOrganizer.value) {
    return `${stats.value.registrationOpenEvents || 0} 场赛事开放报名，${stats.value.closingSoonEvents || 0} 场将在 7 日内截止。`
  }
  return `${stats.value.registrationOpenEvents || 0} 场正在报名，${stats.value.runningEvents || 0} 场正在比赛，本周新增 ${stats.value.signupsThisWeek || 0} 份报名。`
})

const maxTrendValue = computed(() => Math.max(1, ...(overview.value?.signupTrend || []).map(item => Number(item.total) || 0)))
const updatedLabel = computed(() => overview.value?.generatedAt ? formatDateTime(overview.value.generatedAt) : '尚未更新')

async function loadOverview() {
  if (loading.value && overview.value) return
  if (refreshing.value) return

  const hasData = Boolean(overview.value)
  if (hasData) refreshing.value = true
  else loading.value = true
  loadError.value = ''

  try {
    const response = await dashboardApi.getOverview()
    overview.value = response.data
  } catch (error) {
    const message = error?.message || '总览数据加载失败'
    if (hasData) showToast(message, 'error')
    else loadError.value = message
  } finally {
    loading.value = false
    refreshing.value = false
  }
}

function cleanQuery(query = {}) {
  return Object.fromEntries(Object.entries(query).filter(([, value]) => value !== undefined && value !== null && value !== ''))
}

function go(target) {
  if (!target) return
  if (typeof target === 'string') {
    router.push(target)
    return
  }
  if (target.path) router.push({ path: target.path, query: cleanQuery(target.query) })
}

function signupTarget(query = {}) {
  return {
    path: isOrganizer.value ? '/admin/org-signup' : '/admin/signup-audit',
    query
  }
}

function eventStageTarget(stage) {
  return {
    path: isOrganizer.value ? '/admin/org-event' : '/admin/event',
    query: { stage }
  }
}

function goToPrimaryTask() {
  const firstPending = taskItems.value.find(item => item.value > 0)
  go(firstPending?.target || { path: isOrganizer.value ? '/admin/org-event' : '/admin/event' })
}

function openEvent(event, target) {
  setBackofficeSelectedEvent(event, currentUser.value)
  const query = { ...(target?.query || {}), eventId: event.id }
  go({ path: target?.path || target, query })
}

function formatNumber(value) {
  return Number(value || 0).toLocaleString('zh-CN')
}

function parseDate(value) {
  if (!value) return null
  const parsed = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(parsed.getTime()) ? null : parsed
}

function formatDate(value) {
  const date = parseDate(value)
  if (!date) return '时间待定'
  return new Intl.DateTimeFormat('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false }).format(date)
}

function formatDateTime(value) {
  const date = parseDate(value)
  if (!date) return '时间待定'
  return new Intl.DateTimeFormat('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false }).format(date)
}

function eventStage(event) {
  const now = Date.now()
  const signupStart = parseDate(event.signupStart)?.getTime()
  const signupEnd = parseDate(event.signupEnd)?.getTime()
  const gameStart = parseDate(event.gameStart)?.getTime()
  const gameEnd = parseDate(event.gameEnd)?.getTime()

  if (signupStart && now < signupStart) return { label: '等待报名', tone: 'planned' }
  if (signupEnd && now <= signupEnd) return { label: '报名开放', tone: 'open' }
  if (gameStart && now < gameStart) return { label: '等待开赛', tone: 'waiting' }
  if (gameEnd && now <= gameEnd) return { label: '比赛进行', tone: 'running' }
  return { label: '已经结束', tone: 'ended' }
}

function eventCountdown(event) {
  const now = Date.now()
  const signupStart = parseDate(event.signupStart)?.getTime()
  const signupEnd = parseDate(event.signupEnd)?.getTime()
  const gameStart = parseDate(event.gameStart)?.getTime()
  const gameEnd = parseDate(event.gameEnd)?.getTime()
  const day = 24 * 60 * 60 * 1000

  if (signupStart && now < signupStart) return `${Math.max(1, Math.ceil((signupStart - now) / day))} 天后开放报名`
  if (signupEnd && now <= signupEnd) {
    const days = Math.ceil((signupEnd - now) / day)
    return days <= 1 ? '报名即将截止' : `${days} 天后截止报名`
  }
  if (gameStart && now < gameStart) return `${Math.max(1, Math.ceil((gameStart - now) / day))} 天后开赛`
  if (gameEnd && now <= gameEnd) return '比赛正在进行'
  return '赛事已结束'
}

function trendHeight(total) {
  const ratio = (Number(total) || 0) / maxTrendValue.value
  return `${Math.max(total ? 14 : 4, Math.round(ratio * 100))}%`
}

function trendDay(day) {
  return String(day || '').slice(5).replace('-', '.')
}

function statusMeta(status) {
  const mapping = {
    pending: { label: '待审核', tone: 'pending' },
    approved: { label: '已通过', tone: 'approved' },
    rejected: { label: '已驳回', tone: 'rejected' }
  }
  return mapping[status] || { label: status || '状态未知', tone: 'neutral' }
}

onMounted(loadOverview)
</script>

<template>
  <section class="dashboard-page" :class="{ organizer: isOrganizer }">
    <header class="command-hero">
      <div class="hero-copy">
        <p class="hero-kicker">{{ isOrganizer ? '赛事运营 · 今日' : '系统运营 · 今日' }}</p>
        <h2>{{ heroTitle }}</h2>
        <p>{{ heroDescription }}</p>
      </div>
      <div class="hero-actions">
        <button type="button" class="hero-button primary" @click="goToPrimaryTask">{{ priorityTotal > 0 ? '处理待办' : '查看赛事' }}</button>
        <button type="button" class="hero-button secondary" :disabled="loading || refreshing" @click="loadOverview">
          <RefreshCw :size="16" :class="{ spinning: refreshing }" aria-hidden="true" />
          {{ refreshing ? '刷新中' : '刷新数据' }}
        </button>
        <small>更新于 {{ updatedLabel }}</small>
      </div>
      <div class="track-lines" aria-hidden="true"><span></span><span></span><span></span><span></span><span></span></div>
    </header>

    <div v-if="loading" class="dashboard-loading" aria-live="polite" aria-label="正在加载总览数据">
      <div class="skeleton-card" v-for="index in 5" :key="index"></div>
      <div class="skeleton-panel wide"></div>
      <div class="skeleton-panel"></div>
    </div>

    <div v-else-if="loadError" class="state-card error-state" role="alert">
      <span class="state-mark">!</span>
      <div><h3>总览数据没有加载成功</h3><p>{{ loadError }}</p></div>
      <button type="button" @click="loadOverview">重新加载</button>
    </div>

    <template v-else-if="overview">
      <div class="metric-grid" aria-label="核心运营指标">
        <button
          v-for="card in metricCards"
          :key="card.key"
          type="button"
          class="metric-card"
          :class="{ urgent: card.urgent }"
          @click="go(card.target)"
        >
          <span class="metric-mark">{{ card.mark }}</span>
          <span class="metric-copy">
            <span class="metric-label">{{ card.label }}</span>
            <strong>{{ formatNumber(card.value) }}</strong>
            <span class="metric-note">{{ card.note }}</span>
          </span>
          <ArrowRight class="metric-arrow" :size="17" aria-hidden="true" />
        </button>
      </div>

      <section class="panel lifecycle-panel">
        <div class="panel-heading compact">
          <div><p class="section-kicker">赛事生命周期</p><h3>从审核到完赛，一眼掌握当前分布</h3></div>
          <span>{{ formatNumber(lifecycleTotal) }} 场已进入流程</span>
        </div>
        <ol class="lifecycle-rail">
          <li v-for="stage in lifecycleStages" :key="stage.key" :class="`tone-${stage.tone}`">
            <button type="button" class="stage-hitarea" @click="go(stage.target)" :aria-label="`查看${stage.label}赛事`"></button>
            <div class="stage-node"><span></span></div>
            <strong>{{ formatNumber(stage.value) }}</strong>
            <p>{{ stage.label }}</p>
            <small>{{ stage.hint }}</small>
          </li>
        </ol>
      </section>

      <div class="primary-grid">
        <section class="panel focus-panel">
          <div class="panel-heading">
            <div><p class="section-kicker">重点赛事</p><h3>{{ isOrganizer ? '接下来要运营的赛事' : '近期关键赛事' }}</h3></div>
            <button type="button" class="text-action" @click="go({ path: isOrganizer ? '/admin/org-event' : '/admin/event' })">查看全部 <ArrowRight :size="15" /></button>
          </div>

          <div v-if="overview.focusEvents.length" class="event-list">
            <article v-for="event in overview.focusEvents" :key="event.id" class="event-row">
              <div class="event-date">
                <span>开赛</span>
                <strong>{{ formatDate(event.gameStart).slice(0, 5) }}</strong>
              </div>
              <div class="event-main">
                <div class="event-title-line">
                  <h4>{{ event.name }}</h4>
                  <span class="stage-pill" :class="`tone-${eventStage(event).tone}`">{{ eventStage(event).label }}</span>
                </div>
                <p class="event-place">{{ event.location || '地点待定' }} · 报名截止 {{ formatDate(event.signupEnd) }}</p>
                <div class="event-facts">
                  <span><b>{{ formatNumber(event.unitCount) }}</b> 个单位</span>
                  <span><b>{{ formatNumber(event.totalSignups) }}</b> 份报名</span>
                  <span :class="{ attention: event.pendingSignups > 0 }"><b>{{ formatNumber(event.pendingSignups) }}</b> 条待审</span>
                  <span class="countdown">{{ eventCountdown(event) }}</span>
                </div>
              </div>
              <div class="event-actions">
                <button type="button" @click="openEvent(event, signupTarget({ status: 'pending' }))">审核报名</button>
                <button v-if="isOrganizer" type="button" @click="openEvent(event, { path: '/admin/org-group' })">配置赛事</button>
                <button type="button" class="primary" @click="openEvent(event, { path: isOrganizer ? '/admin/org-event-home' : '/admin/event-home' })">{{ isOrganizer ? '管理赛事' : '进入赛事' }}</button>
              </div>
            </article>
          </div>
          <div v-else class="inline-empty">
            <span>○</span><div><strong>近期没有待运营赛事</strong><p>新建或审核通过的赛事会显示在这里。</p></div>
          </div>
        </section>

        <aside class="panel task-panel">
          <div class="panel-heading"><div><p class="section-kicker">待办中心</p><h3>下一步工作</h3></div></div>
          <div class="task-list">
            <button v-for="task in taskItems" :key="task.key" type="button" class="task-row" @click="go(task.target)">
              <span class="task-signal" :class="`tone-${task.tone}`"></span>
              <span class="task-copy"><strong>{{ task.label }}</strong><small>{{ task.value > 0 ? `${task.value} ${task.unit}` : '当前已清空' }}</small></span>
              <span class="task-value">{{ formatNumber(task.value) }}</span>
              <ChevronRight class="task-arrow" :size="17" aria-hidden="true" />
            </button>
          </div>
        </aside>
      </div>

      <div class="insight-grid">
        <section class="panel trend-panel">
          <div class="panel-heading compact">
            <div><p class="section-kicker">报名趋势</p><h3>近 7 日新增报名</h3></div>
            <span>本周 {{ formatNumber(stats.signupsThisWeek) }} 份</span>
          </div>
          <div class="trend-chart" role="img" aria-label="近七日每日新增报名柱状图">
            <div v-for="point in overview.signupTrend" :key="point.day" class="trend-column" :title="`${point.day}：${point.total} 份报名`">
              <span class="trend-value">{{ point.total }}</span>
              <div class="trend-track"><span class="trend-bar" :style="{ height: trendHeight(point.total) }"></span></div>
              <small>{{ trendDay(point.day) }}</small>
            </div>
          </div>
        </section>

        <section class="panel activity-panel">
          <div class="panel-heading compact"><div><p class="section-kicker">最新动态</p><h3>最近报名记录</h3></div></div>
          <div v-if="overview.recentActivities.length" class="activity-list">
            <article v-for="activity in overview.recentActivities" :key="activity.id" class="activity-row">
              <span class="activity-dot" :class="`tone-${statusMeta(activity.status).tone}`"></span>
              <div><strong>{{ activity.unitName }}</strong><p>报名“{{ activity.eventName }}”</p></div>
              <div class="activity-meta"><span :class="`tone-${statusMeta(activity.status).tone}`">{{ statusMeta(activity.status).label }}</span><time>{{ formatDateTime(activity.createdAt) }}</time></div>
            </article>
          </div>
          <div v-else class="inline-empty compact"><span>○</span><div><strong>暂无报名动态</strong><p>新的报名提交后会显示在这里。</p></div></div>
        </section>
      </div>
    </template>
  </section>
</template>

<style scoped>
.dashboard-page {
  --navy: #101828;
  --brand: #2166f3;
  --brand-soft: #e7efff;
  --ink: #101828;
  --muted: #667085;
  --line: #e1e5eb;
  --surface: #ffffff;
  --teal: #1f7a47;
  --amber: #a15c08;
  --rose: #d92d20;
  display: grid;
  gap: 1rem;
  color: var(--ink);
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
}

button { font: inherit; }

.command-hero {
  position: relative;
  overflow: hidden;
  min-height: 164px;
  display: flex;
  justify-content: space-between;
  gap: 2rem;
  padding: 1.6rem 1.75rem 2.2rem;
  border-radius: 22px;
  color: #fff;
  background: var(--navy);
  box-shadow: 0 18px 44px rgba(16, 24, 40, 0.16);
}

.organizer .command-hero { background: #101828; }

.command-hero::before {
  content: "";
  position: absolute;
  inset: auto 0 0;
  height: 8px;
  background: linear-gradient(90deg, var(--brand) 0 58%, #b8f238 58% 80%, #ff5a4f 80%);
}

.command-hero::after {
  content: "";
  position: absolute;
  width: 270px;
  height: 270px;
  right: 17%;
  top: -190px;
  border: 1px solid rgba(255, 255, 255, 0.13);
  border-radius: 50%;
  box-shadow: 0 0 0 34px rgba(255, 255, 255, 0.025), 0 0 0 68px rgba(255, 255, 255, 0.018);
  pointer-events: none;
}

.hero-copy, .hero-actions { position: relative; z-index: 1; }
.hero-copy { max-width: 680px; }
.hero-kicker, .section-kicker { margin: 0; font-size: 0.72rem; font-weight: 700; letter-spacing: 0.14em; text-transform: uppercase; }
.hero-kicker { color: #a9c7f5; }
.hero-copy h2 { margin: 0.45rem 0 0.55rem; font-family: var(--font-display); font-size: clamp(1.65rem, 2.5vw, 2.25rem); letter-spacing: -0.035em; }
.hero-copy > p:last-child { margin: 0; color: #cfddf2; line-height: 1.65; }

.hero-actions { min-width: 245px; display: grid; grid-template-columns: 1fr 1fr; align-content: center; gap: 0.55rem; }
.hero-actions small { grid-column: 1 / -1; color: #aec0db; text-align: right; }
.hero-button { border-radius: 10px; padding: 0.72rem 0.95rem; border: 1px solid transparent; cursor: pointer; font-weight: 700; transition: transform 180ms var(--ease-out), background var(--duration-fast) ease; }
.hero-button.primary { color: var(--navy); background: #fff; }
.hero-button.secondary { color: #fff; border-color: rgba(255,255,255,0.3); background: rgba(255,255,255,0.08); }
.hero-button:disabled { opacity: 0.58; cursor: wait; }
.spinning { display: inline-block; animation: spin 0.8s linear infinite; }

.track-lines { position: absolute; display: grid; grid-template-columns: repeat(5, 1fr); gap: 7px; left: 1.75rem; right: 1.75rem; bottom: 0.75rem; }
.track-lines span { height: 3px; border-radius: 999px; background: rgba(255,255,255,0.17); }
.track-lines span:nth-child(2), .track-lines span:nth-child(3) { background: #78a9ff; }

.metric-grid { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 0.85rem; }
.metric-card { position: relative; min-width: 0; overflow: hidden; display: flex; align-items: center; gap: 0.8rem; padding: 1rem 1rem 1rem 1.18rem; text-align: left; background: var(--surface); border: 1px solid var(--line); border-radius: 16px; cursor: pointer; color: var(--ink); transition: transform 180ms var(--ease-out), border-color 180ms ease, box-shadow 180ms ease; }
.metric-card::before { content: ""; position: absolute; inset: 0 auto 0 0; width: 5px; background: var(--brand); }
.metric-card.urgent::before { background: #ff5a4f; }
.metric-card.urgent { border-color: rgba(195,77,99,0.34); }
.metric-mark { flex: 0 0 auto; width: 38px; height: 38px; display: grid; place-items: center; border-radius: 10px; font-weight: 800; color: var(--brand); background: var(--brand-soft); }
.urgent .metric-mark { color: var(--rose); background: #fff0f3; }
.metric-copy { min-width: 0; display: grid; }
.metric-label { color: var(--muted); font-size: 0.78rem; }
.metric-copy strong { margin: 0.14rem 0 0.06rem; font-family: var(--font-data); font-size: 1.55rem; line-height: 1; font-variant-numeric: tabular-nums; }
.metric-note { overflow: hidden; color: #8996a8; font-size: 0.72rem; text-overflow: ellipsis; white-space: nowrap; }
.metric-arrow { margin-left: auto; color: #a4afbd; }

.panel { background: var(--surface); border: 1px solid var(--line); border-radius: 20px; padding: 1.15rem; box-shadow: var(--shadow-card); }
.panel-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 1rem; margin-bottom: 1rem; }
.panel-heading.compact { align-items: center; }
.section-kicker { color: var(--brand); }
.panel-heading h3 { margin: 0.28rem 0 0; font-size: 1.04rem; }
.panel-heading > span { color: var(--muted); font-size: 0.8rem; }
.text-action { border: 0; padding: 0.25rem 0; display: inline-flex; align-items: center; gap: .25rem; color: var(--brand); background: transparent; cursor: pointer; font-weight: 700; }

.lifecycle-panel { padding-bottom: 1rem; }
.lifecycle-rail { min-width: 660px; display: grid; grid-template-columns: repeat(5, 1fr); margin: 0; padding: 0.25rem 0 0; list-style: none; }
.lifecycle-rail li { position: relative; text-align: center; }
.lifecycle-rail li:not(:last-child)::after { content: ""; position: absolute; top: 8px; left: calc(50% + 10px); width: calc(100% - 20px); height: 2px; background: #dce4ef; }
.stage-hitarea { position: absolute; inset: -0.2rem 0.25rem; z-index: 2; border: 0; border-radius: 10px; background: transparent; cursor: pointer; }
.stage-hitarea:focus-visible { outline: 2px solid var(--brand); outline-offset: 3px; }
.stage-node { position: relative; z-index: 1; width: 18px; height: 18px; margin: 0 auto 0.45rem; display: grid; place-items: center; border-radius: 50%; background: #fff; border: 2px solid currentColor; transition: transform var(--duration-fast) var(--ease-out); }
.stage-node span { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.lifecycle-rail strong { display: block; font-family: "DIN Alternate", "Roboto Mono", monospace; font-size: 1.35rem; color: var(--ink); }
.lifecycle-rail p { margin: 0.12rem 0; font-size: 0.82rem; font-weight: 700; color: var(--ink); }
.lifecycle-rail small { color: #8996a8; }
.tone-amber { color: var(--amber); }.tone-blue { color: var(--brand); }.tone-violet { color: #7455b7; }.tone-green { color: var(--teal); }.tone-slate { color: #8190a4; }

.primary-grid { display: grid; grid-template-columns: minmax(0, 1.9fr) minmax(280px, 0.75fr); gap: 1rem; }
.event-list { display: grid; gap: 0.25rem; }
.event-row { display: grid; grid-template-columns: 72px minmax(0, 1fr) auto; gap: 1rem; align-items: center; padding: 0.9rem 0.2rem; border-top: 1px solid rgba(128,147,173,0.16); }
.event-row:first-child { border-top: 0; padding-top: 0.2rem; }
.event-date { align-self: stretch; display: grid; align-content: center; justify-items: center; border-right: 1px solid var(--line); }
.event-date span { color: #8a98a9; font-size: 0.68rem; letter-spacing: 0.08em; }
.event-date strong { margin-top: 0.2rem; font-family: "DIN Alternate", "Roboto Mono", monospace; font-size: 1.08rem; }
.event-main { min-width: 0; }
.event-title-line { display: flex; align-items: center; gap: 0.65rem; }
.event-title-line h4 { overflow: hidden; margin: 0; font-size: 0.96rem; text-overflow: ellipsis; white-space: nowrap; }
.stage-pill { flex: 0 0 auto; padding: 0.2rem 0.48rem; border-radius: 999px; font-size: 0.68rem; font-weight: 700; }
.stage-pill.tone-open { color: #08766f; background: #e7f7f5; }.stage-pill.tone-waiting { color: #6950a3; background: #f1edfb; }.stage-pill.tone-running { color: #176a44; background: #eaf7ef; }.stage-pill.tone-planned { color: #8b5c13; background: #fff5df; }.stage-pill.tone-ended { color: #64748b; background: #f1f5f9; }
.event-place { overflow: hidden; margin: 0.32rem 0 0.45rem; color: var(--muted); font-size: 0.78rem; text-overflow: ellipsis; white-space: nowrap; }
.event-facts { display: flex; flex-wrap: wrap; gap: 0.45rem 0.8rem; color: #718096; font-size: 0.75rem; }
.event-facts b { color: var(--ink); }.event-facts .attention { color: var(--rose); }.event-facts .attention b { color: var(--rose); }.event-facts .countdown { color: var(--brand); font-weight: 700; }
.event-actions { display: flex; gap: 0.4rem; }
.event-actions button { padding: 0.5rem 0.65rem; border: 1px solid var(--line); border-radius: 9px; color: #526277; background: #fff; cursor: pointer; font-size: 0.75rem; font-weight: 700; }
.event-actions button.primary { border-color: var(--brand); color: #fff; background: var(--brand); }

.task-list { display: grid; }
.task-row { display: grid; grid-template-columns: 8px minmax(0,1fr) auto auto; gap: 0.65rem; align-items: center; padding: 0.75rem 0; text-align: left; color: var(--ink); background: transparent; border: 0; border-top: 1px solid rgba(128,147,173,0.16); cursor: pointer; }
.task-row:first-child { border-top: 0; }
.task-row:hover .task-copy strong { color: var(--brand); }
.task-signal { width: 7px; height: 28px; border-radius: 999px; background: #cbd5e1; }
.task-signal.tone-urgent { background: var(--brand); }.task-signal.tone-warning { background: var(--amber); }.task-signal.tone-danger { background: var(--rose); }.task-signal.tone-neutral { background: #8c9bb0; }
.task-copy { min-width: 0; display: grid; gap: 0.18rem; }
.task-copy strong { font-size: 0.84rem; transition: color 0.15s ease; }.task-copy small { overflow: hidden; color: #8996a8; text-overflow: ellipsis; white-space: nowrap; }
.task-value { font-family: "DIN Alternate", "Roboto Mono", monospace; font-size: 1.05rem; font-weight: 700; }.task-arrow { color: #9ca9b9; }

.insight-grid { display: grid; grid-template-columns: minmax(0, 0.9fr) minmax(0, 1.1fr); gap: 1rem; }
.trend-chart { height: 154px; display: grid; grid-template-columns: repeat(7, 1fr); gap: 0.6rem; align-items: end; padding-top: 0.5rem; }
.trend-column { height: 100%; display: grid; grid-template-rows: 20px 1fr 20px; justify-items: center; align-items: end; }
.trend-value { color: #718096; font-family: "DIN Alternate", "Roboto Mono", monospace; font-size: 0.7rem; }
.trend-track { width: min(28px, 64%); height: 100%; display: flex; align-items: flex-end; border-radius: 7px 7px 3px 3px; background: #eef3f9; overflow: hidden; }
.trend-bar { width: 100%; border-radius: 7px 7px 3px 3px; background: linear-gradient(180deg, #4f86df, #255ebc); }
.organizer .trend-bar { background: linear-gradient(180deg, #2ea39b, #157b75); }
.trend-column small { align-self: end; color: #8794a6; font-size: 0.66rem; }

.activity-list { display: grid; }
.activity-row { display: grid; grid-template-columns: 8px minmax(0, 1fr) auto; gap: 0.7rem; align-items: center; padding: 0.63rem 0; border-top: 1px solid rgba(128,147,173,0.16); }
.activity-row:first-child { border-top: 0; }
.activity-dot { width: 7px; height: 7px; border-radius: 50%; background: #94a3b8; }.activity-dot.tone-pending { background: var(--amber); }.activity-dot.tone-approved { background: var(--teal); }.activity-dot.tone-rejected { background: var(--rose); }
.activity-row strong { font-size: 0.82rem; }.activity-row p { overflow: hidden; margin: 0.18rem 0 0; max-width: 360px; color: var(--muted); font-size: 0.74rem; text-overflow: ellipsis; white-space: nowrap; }
.activity-meta { display: grid; justify-items: end; gap: 0.15rem; }.activity-meta span { font-size: 0.68rem; font-weight: 700; }.activity-meta .tone-pending { color: var(--amber); }.activity-meta .tone-approved { color: var(--teal); }.activity-meta .tone-rejected { color: var(--rose); }.activity-meta time { color: #94a0b0; font-size: 0.66rem; }

.inline-empty { min-height: 150px; display: flex; align-items: center; justify-content: center; gap: 0.8rem; color: #8795a7; }.inline-empty.compact { min-height: 110px; }.inline-empty > span { width: 34px; height: 34px; display: grid; place-items: center; border: 1px dashed #aab6c5; border-radius: 50%; }.inline-empty strong { color: #5a6b80; }.inline-empty p { margin: 0.25rem 0 0; font-size: 0.78rem; }

.dashboard-loading { display: grid; grid-template-columns: repeat(5, 1fr); gap: 0.85rem; }
.skeleton-card, .skeleton-panel { position: relative; overflow: hidden; border-radius: 14px; background: #e9eef5; }
.skeleton-card::after, .skeleton-panel::after { content: ''; position: absolute; inset: 0; background: linear-gradient(90deg, transparent, rgba(255,255,255,.72), transparent); transform: translateX(-100%); animation: shimmer 1.35s linear infinite; }
.skeleton-card { height: 90px; }.skeleton-panel { height: 260px; }.skeleton-panel.wide { grid-column: 1 / 4; }.skeleton-panel:not(.wide) { grid-column: 4 / 6; }
.state-card { min-height: 200px; display: flex; align-items: center; justify-content: center; gap: 1rem; padding: 2rem; border: 1px solid var(--line); border-radius: 16px; background: #fff; }.state-mark { width: 40px; height: 40px; display: grid; place-items: center; border-radius: 50%; color: #fff; background: var(--rose); font-weight: 800; }.state-card h3 { margin: 0; }.state-card p { margin: 0.35rem 0 0; color: var(--muted); }.state-card button { margin-left: 1rem; padding: 0.62rem 0.85rem; border: 0; border-radius: 9px; color: #fff; background: var(--brand); cursor: pointer; }

button:focus-visible { outline: 3px solid rgba(37,99,201,0.28); outline-offset: 2px; }

@keyframes spin { to { transform: rotate(360deg); } }
@keyframes shimmer { to { transform: translateX(100%); } }

@media (hover: hover) and (pointer: fine) {
  .hero-button:hover:not(:disabled) { transform: translateY(-1px); }
  .metric-card:hover { transform: translateY(-2px); border-color: rgba(37,99,201,0.34); box-shadow: 0 10px 24px rgba(25,52,90,0.08); }
  .lifecycle-rail li:hover .stage-node { transform: scale(1.08); }
}

@media (max-width: 1220px) {
  .metric-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .primary-grid { grid-template-columns: 1fr; }
  .task-list { grid-template-columns: 1fr 1fr; gap: 0 1rem; }
  .task-row:nth-child(2) { border-top: 0; }
}

@media (max-width: 880px) {
  .command-hero { flex-direction: column; gap: 1.2rem; }
  .hero-actions { width: min(100%, 420px); }
  .hero-actions small { text-align: left; }
  .lifecycle-panel { overflow-x: auto; }
  .insight-grid { grid-template-columns: 1fr; }
  .event-row { grid-template-columns: 62px minmax(0,1fr); }
  .event-actions { grid-column: 2; }
}

@media (max-width: 620px) {
  .dashboard-page { gap: 0.8rem; }
  .command-hero { min-height: 0; padding: 1.25rem 1.15rem 2rem; border-radius: 14px; }
  .track-lines { left: 1.15rem; right: 1.15rem; }
  .hero-actions { grid-template-columns: 1fr; }
  .hero-actions small { grid-column: 1; }
  .metric-grid { grid-template-columns: 1fr 1fr; gap: 0.65rem; }
  .metric-card { padding: 0.85rem; }
  .metric-mark { width: 32px; height: 32px; }
  .metric-copy strong { font-size: 1.3rem; }
  .metric-arrow { display: none; }
  .panel { padding: 0.95rem; border-radius: 14px; }
  .panel-heading { align-items: flex-start; }
  .lifecycle-rail { min-width: 0; width: 100%; }
  .lifecycle-rail strong { font-size: 1.12rem; }
  .lifecycle-rail p { font-size: 0.7rem; }
  .lifecycle-rail small { display: none; }
  .event-row { grid-template-columns: 1fr; gap: 0.7rem; padding: 0.9rem 0; }
  .event-date { display: none; }
  .event-actions { grid-column: 1; }
  .event-actions button { flex: 1; }
  .task-list { grid-template-columns: 1fr; }
  .task-row:nth-child(2) { border-top: 1px solid rgba(128,147,173,0.16); }
  .activity-row { grid-template-columns: 8px minmax(0,1fr); }
  .activity-meta { grid-column: 2; grid-template-columns: auto auto; justify-content: space-between; width: 100%; }
  .dashboard-loading { grid-template-columns: 1fr 1fr; }
  .skeleton-panel.wide, .skeleton-panel:not(.wide) { grid-column: 1 / -1; }
  .state-card { flex-direction: column; text-align: center; }.state-card button { margin-left: 0; }
}

@media (prefers-reduced-motion: reduce) {
  .skeleton-card::after, .skeleton-panel::after { display: none; }
  .spinning { animation-duration: 1.4s; }
  .hero-button, .metric-card, .stage-node { transition: background var(--duration-fast) ease, border-color var(--duration-fast) ease, box-shadow var(--duration-fast) ease; }
  .hero-button:hover:not(:disabled), .metric-card:hover, .lifecycle-rail li:hover .stage-node { transform: none; }
}
</style>
