<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { BadgeCheck, CircleX, Clock3, LoaderCircle } from '@lucide/vue'
import { badgeApi } from '../../utils/api'
import BrandMark from '../../components/ui/BrandMark.vue'

const route = useRoute()
const loading = ref(true)
const verifyInfo = ref(null)
const errorMessage = ref('')

const isValid = computed(() => verifyInfo.value?.valid === true)
const isExpired = computed(() => verifyInfo.value?.state === 'expired')
const isReadableBadge = computed(() => isValid.value || isExpired.value)
const projects = computed(() => {
  if (!Array.isArray(verifyInfo.value?.projects)) return []
  return [...new Set(verifyInfo.value.projects.map(value => String(value || '').trim()).filter(Boolean))]
})

onMounted(async () => {
  const token = String(route.query.token || '')
  if (!token) {
    loading.value = false
    errorMessage.value = '缺少核验码'
    return
  }

  try {
    const res = await badgeApi.verify(token)
    verifyInfo.value = res.data
    if (!res.data?.valid && res.data?.state !== 'expired') {
      errorMessage.value = '名牌核验未通过'
    }
  } catch (error) {
    console.error('名牌核验失败:', error)
    errorMessage.value = error.message || '名牌核验失败'
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <main class="verify-page">
    <section class="verify-panel">
      <div class="verify-ribbon" :class="{ invalid: !isReadableBadge && !loading, expired: isExpired }"></div>
      <BrandMark />
      <p class="verify-kicker">BADGE CHECK · 名牌核验</p>
      <h1>{{ loading ? '正在核验' : (isValid ? '核验有效' : (isExpired ? '历史名牌' : '核验无效')) }}</h1>

      <div v-if="loading" class="verify-state"><LoaderCircle :size="18" />正在读取二维码信息...</div>

      <div v-else-if="isReadableBadge" class="verify-card" :class="{ expired: isExpired }">
        <div class="verify-status">
          <Clock3 v-if="isExpired" :size="17" />
          <BadgeCheck v-else :size="17" />
          {{ isExpired ? '赛事已结束 · 仅供历史查阅' : '有效名牌' }}
        </div>
        <dl>
          <div>
            <dt>赛事</dt>
            <dd>{{ verifyInfo.eventName || '-' }}</dd>
          </div>
          <div>
            <dt>单位</dt>
            <dd>{{ verifyInfo.unitName || '-' }}</dd>
          </div>
          <div v-if="verifyInfo.delegationName">
            <dt>队伍</dt>
            <dd>{{ verifyInfo.delegationName }}</dd>
          </div>
          <div>
            <dt>姓名</dt>
            <dd>{{ verifyInfo.name || '-' }}</dd>
          </div>
          <div>
            <dt>角色</dt>
            <dd>{{ verifyInfo.role || '-' }}</dd>
          </div>
          <div v-if="projects.length" class="project-row">
            <dt>参赛项目</dt>
            <dd>
              <ul class="project-list">
                <li v-for="project in projects" :key="project">{{ project }}</li>
              </ul>
            </dd>
          </div>
        </dl>
      </div>

      <div v-else class="verify-card invalid">
        <div class="verify-status"><CircleX :size="17" />未通过</div>
        <p>{{ errorMessage || '二维码内容无效或已被篡改' }}</p>
      </div>
    </section>
  </main>
</template>

<style scoped>
.verify-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 1.2rem;
  background:
    radial-gradient(circle at 12% 8%, rgba(33, 102, 243, 0.12), transparent 28%),
    linear-gradient(90deg, rgba(33,102,243,.035) 1px, transparent 1px),
    linear-gradient(rgba(33,102,243,.035) 1px, transparent 1px),
    var(--canvas);
  background-size: auto, 40px 40px, 40px 40px, auto;
}

.verify-panel {
  width: min(540px, 100%);
  position: relative;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 24px;
  background: #fff;
  box-shadow: var(--shadow-lift);
  padding: 1.5rem;
}

.verify-ribbon {
  height: 8px;
  position: absolute;
  inset: 0 0 auto;
  background: linear-gradient(90deg, var(--brand) 0 58%, var(--finish) 58% 80%, var(--coral) 80%);
}

.verify-ribbon.invalid {
  background: linear-gradient(90deg, #64748b, #dc2626);
}

.verify-ribbon.expired {
  background: linear-gradient(90deg, #64748b, #94a3b8);
}

.verify-kicker {
  margin: 0.6rem 0 0.35rem;
  color: var(--brand);
  font: 760 0.7rem/1 var(--font-data);
  font-weight: 700;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

h1 {
  margin: 0;
  color: var(--ink);
  font-size: 1.85rem;
  letter-spacing: -0.035em;
}

.verify-state {
  margin-top: 1.2rem;
  display: flex;
  align-items: center;
  gap: .5rem;
  color: var(--text-secondary);
}
.verify-state svg { color: var(--brand); animation: verify-spin .9s linear infinite; }

.verify-card {
  margin-top: 1.2rem;
  border: 1px solid #c6d7f5;
  border-radius: 16px;
  background: var(--brand-soft);
  padding: 1rem;
}

.verify-card.invalid {
  border-color: rgba(220, 38, 38, 0.22);
  background: #fff7f7;
}

.verify-card.expired {
  border-color: #cbd5e1;
  background: #f8fafc;
}

.verify-status {
  display: inline-flex;
  align-items: center;
  gap: .38rem;
  min-height: 32px;
  padding: 0 0.72rem;
  border-radius: 999px;
  background: var(--success);
  color: #fff;
  font-weight: 700;
}

.verify-card.invalid .verify-status {
  background: #dc2626;
}

.verify-card.expired .verify-status {
  background: #64748b;
}

dl {
  margin: 1rem 0 0;
  display: grid;
  gap: 0.78rem;
}

dl div {
  display: grid;
  grid-template-columns: 76px minmax(0, 1fr);
  gap: 0.65rem;
}

dt {
  color: var(--text-muted);
  font-weight: 650;
}

dd {
  margin: 0;
  color: var(--ink);
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.project-row {
  margin-top: 0.12rem;
  border-top: 1px solid rgba(33, 102, 243, 0.14);
  padding-top: 0.78rem;
}

.project-list {
  margin: 0;
  padding-left: 1.15rem;
  display: grid;
  gap: 0.28rem;
}

.project-list li::marker {
  color: var(--brand);
}

p {
  color: var(--text-secondary);
  line-height: 1.65;
}

@keyframes verify-spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .verify-state svg { animation-duration: 1.5s; } }
</style>
