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
      <h1 aria-live="polite">
        <LoaderCircle v-if="loading" :size="24" class="verify-spinner" aria-hidden="true" />
        <Clock3 v-else-if="isExpired" :size="24" aria-hidden="true" />
        <BadgeCheck v-else-if="isValid" :size="24" class="verify-valid" aria-hidden="true" />
        <CircleX v-else :size="24" class="verify-invalid" aria-hidden="true" />
        {{ loading ? '正在核验名牌' : (isExpired ? '历史名牌' : (isValid ? '名牌有效' : '名牌无效')) }}
      </h1>

      <div v-if="!loading && isReadableBadge" class="verify-card" :class="{ expired: isExpired }">
        <p v-if="isExpired">赛事已结束，仅供历史查阅。</p>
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

      <div v-else-if="!loading && errorMessage" class="verify-card invalid">
        <p>{{ errorMessage }}</p>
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

h1 {
  margin: 1rem 0 0;
  display: flex;
  align-items: center;
  gap: 0.55rem;
  color: var(--ink);
  font-size: 1.85rem;
  letter-spacing: -0.035em;
}

.verify-spinner { color: var(--brand); animation: verify-spin .9s linear infinite; }
.verify-valid { color: var(--success); }
.verify-invalid { color: var(--danger); }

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

dl {
  margin: 0;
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
  margin: 0;
  color: var(--text-secondary);
  line-height: 1.65;
}

.verify-card.expired p { margin-bottom: 1rem; }

@keyframes verify-spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .verify-spinner { animation: none; } }
</style>
