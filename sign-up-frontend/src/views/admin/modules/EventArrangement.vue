<script setup>
import { computed, onMounted, ref } from 'vue'
import { ArrowUpRight, Download } from '@lucide/vue'
import { useAuth } from '../../../composables/useAuth'
import { findBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { useToast } from '../../../composables/useToast'
import { eventApi, signupDetailApi } from '../../../utils/api'
import { buildArrangementRoster } from '../../../utils/arrangementRoster'

const { currentUser } = useAuth()
const { showToast } = useToast()
const events = ref([])
const eventId = ref(null)
const selectedEvent = computed(() => events.value.find(event => event.id === eventId.value))
const loading = ref(true)
const exporting = ref(false)
const loadFailed = ref(false)

async function loadEvents() {
  loading.value = true
  loadFailed.value = false
  try {
    const { data } = await eventApi.getList()
    events.value = data || []
    const stored = findBackofficeSelectedEvent(events.value, currentUser.value)
    eventId.value = stored?.id ?? (events.value.length === 1 ? events.value[0].id : null)
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

onMounted(loadEvents)

async function exportRoster() {
  const event = selectedEvent.value
  if (!event || exporting.value) return
  exporting.value = true
  try {
    const workbook = await buildArrangementRoster(event.id, signupDetailApi.getPage)
    const link = document.createElement('a')
    link.href = URL.createObjectURL(new Blob([workbook], { type: 'application/vnd.ms-excel' }))
    link.download = event.name + '-运动员名单.xls'
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 1000)
  } catch (error) {
    showToast(error.message || '导出失败，请重试', 'error')
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <section class="arrangement">
    <h2>赛事编排</h2>
    <p>导出已审核通过的个人报名名单（.xls），核对后前往编排平台安排赛程。</p>
    <div class="actions">
      <button v-if="loadFailed" type="button" @click="loadEvents">重新加载赛事</button>
      <select v-else v-model="eventId" aria-label="选择赛事" :disabled="loading || exporting || !events.length">
        <option :value="null" disabled>{{ loading ? '加载中…' : events.length ? '请选择赛事' : '暂无赛事' }}</option>
        <option v-for="event in events" :key="event.id" :value="event.id">{{ event.name }}</option>
      </select>
      <button type="button" :disabled="!selectedEvent || exporting" @click="exportRoster">
        <Download :size="18" aria-hidden="true" />
        {{ exporting ? '正在导出…' : '导出运动员名单' }}
      </button>
      <a href="https://arrangement.boyue-sport.com" target="_blank" rel="noopener noreferrer">
        前往赛事编排
        <ArrowUpRight :size="18" aria-hidden="true" />
      </a>
    </div>
  </section>
</template>

<style scoped>
.arrangement {
  padding: clamp(20px, 4vw, 40px);
  background: white;
  border: 1px solid #e2e8f0;
  border-radius: 16px;
}

h2 { margin: 0; font-size: 22px; }
p { margin: 10px 0 24px; color: #475569; line-height: 1.7; }
.actions { display: flex; flex-wrap: wrap; gap: 12px; }
select, button, a {
  min-height: 44px;
  padding: 0 16px;
  border: 1px solid #cbd5e1;
  border-radius: 10px;
  background: white;
  color: #1e293b;
  font: inherit;
  cursor: pointer;
}
select { width: min(100%, 380px); min-width: 0; text-overflow: ellipsis; }
button, a {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  font-weight: 600;
  text-decoration: none;
  color: #1d4ed8;
}
button:not(:disabled):hover { background: #eff6ff; }
:disabled { opacity: .6; cursor: not-allowed; }
a { background: #1d4ed8; border-color: #1d4ed8; color: white; }
a:hover { background: #1e40af; }
@media (max-width: 600px) {
  .actions > * { width: 100%; box-sizing: border-box; }
}
</style>
