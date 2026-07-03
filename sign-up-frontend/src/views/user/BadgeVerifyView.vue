<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { badgeApi } from '../../utils/api'

const route = useRoute()
const loading = ref(true)
const verifyInfo = ref(null)
const errorMessage = ref('')

const isValid = computed(() => verifyInfo.value?.valid === true)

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
    if (!res.data?.valid) {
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
      <div class="verify-ribbon" :class="{ invalid: !isValid && !loading }"></div>
      <p class="verify-kicker">名牌核验</p>
      <h1>{{ loading ? '正在核验' : (isValid ? '核验有效' : '核验无效') }}</h1>

      <div v-if="loading" class="verify-state">正在读取二维码信息...</div>

      <div v-else-if="isValid" class="verify-card">
        <div class="verify-status">有效名牌</div>
        <dl>
          <div>
            <dt>赛事</dt>
            <dd>{{ verifyInfo.eventName || '-' }}</dd>
          </div>
          <div>
            <dt>单位</dt>
            <dd>{{ verifyInfo.unitName || '-' }}</dd>
          </div>
          <div>
            <dt>姓名</dt>
            <dd>{{ verifyInfo.name || '-' }}</dd>
          </div>
          <div>
            <dt>角色</dt>
            <dd>{{ verifyInfo.role || '-' }}</dd>
          </div>
        </dl>
      </div>

      <div v-else class="verify-card invalid">
        <div class="verify-status">未通过</div>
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
    linear-gradient(135deg, rgba(37, 99, 235, 0.14), transparent 34%),
    linear-gradient(315deg, rgba(20, 184, 166, 0.16), transparent 38%),
    #f7fafc;
}

.verify-panel {
  width: min(540px, 100%);
  position: relative;
  overflow: hidden;
  border: 1px solid rgba(148, 163, 184, 0.32);
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 18px 46px rgba(15, 23, 42, 0.14);
  padding: 1.4rem;
}

.verify-ribbon {
  height: 8px;
  position: absolute;
  inset: 0 0 auto;
  background: linear-gradient(90deg, #2563eb, #14b8a6, #f59e0b);
}

.verify-ribbon.invalid {
  background: linear-gradient(90deg, #64748b, #dc2626);
}

.verify-kicker {
  margin: 0.6rem 0 0.35rem;
  color: #64748b;
  font-size: 0.82rem;
  font-weight: 700;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

h1 {
  margin: 0;
  color: #0f172a;
  font-size: 1.85rem;
  letter-spacing: 0;
}

.verify-state {
  margin-top: 1.2rem;
  color: #475569;
}

.verify-card {
  margin-top: 1.2rem;
  border: 1px solid rgba(37, 99, 235, 0.18);
  border-radius: 8px;
  background: #f8fbff;
  padding: 1rem;
}

.verify-card.invalid {
  border-color: rgba(220, 38, 38, 0.22);
  background: #fff7f7;
}

.verify-status {
  display: inline-flex;
  align-items: center;
  min-height: 32px;
  padding: 0 0.72rem;
  border-radius: 6px;
  background: #16a34a;
  color: #fff;
  font-weight: 700;
}

.verify-card.invalid .verify-status {
  background: #dc2626;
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
  color: #64748b;
  font-weight: 650;
}

dd {
  margin: 0;
  color: #111827;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

p {
  color: #334155;
  line-height: 1.65;
}
</style>
