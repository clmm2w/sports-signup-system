<script setup>
import { computed, reactive, ref, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useToast } from '../../../composables/useToast'
import { eventApi } from '../../../utils/api'

const { showToast } = useToast()
const route = useRoute()
const router = useRouter()

const auditFilter = reactive({
  eventName: '',
  auditStatus: ''
})
const auditPageSize = ref(20)
const auditCurrentPage = ref(1)
const checkedAuditIds = ref([])
const showAuditModal = ref(false)
const currentAuditEvent = ref(null)
const auditComment = ref('')
const auditEvents = ref([])
const loading = ref(false)

const filteredAuditEvents = computed(() => {
  let result = [...auditEvents.value]
  const name = auditFilter.eventName.trim().toLowerCase()
  if (name) {
    result = result.filter(item => item.name.toLowerCase().includes(name))
  }
  if (auditFilter.auditStatus) {
    result = result.filter(item => item.auditStatus === auditFilter.auditStatus)
  }
  return result
})

const auditTotal = computed(() => filteredAuditEvents.value.length)
const auditTotalPages = computed(() => Math.max(1, Math.ceil(auditTotal.value / auditPageSize.value)))
const pagedAuditEvents = computed(() => {
  const start = (auditCurrentPage.value - 1) * auditPageSize.value
  return filteredAuditEvents.value.slice(start, start + auditPageSize.value)
})
const allAuditChecked = computed(() => {
  if (pagedAuditEvents.value.length === 0) return false
  return pagedAuditEvents.value.every(item => checkedAuditIds.value.includes(item.id))
})

async function loadAuditEvents() {
  loading.value = true
  try {
    const res = await eventApi.getAllList()
    auditEvents.value = res.data || []
    applyRouteFilters()
  } catch (error) {
    console.error('加载赛事列表失败:', error)
    showToast('加载失败', 'error')
  } finally {
    loading.value = false
  }
}

function queryAuditEvents() {
  auditCurrentPage.value = 1
  checkedAuditIds.value = []
}

function queryValue(value) {
  return Array.isArray(value) ? value[0] : value
}

function applyRouteFilters() {
  const auditStatus = queryValue(route.query.auditStatus)
  const eventId = queryValue(route.query.eventId)
  const hasRouteFilter = auditStatus !== undefined || eventId !== undefined

  if (!hasRouteFilter) return

  auditFilter.eventName = ''
  auditFilter.auditStatus = ['pending', 'approved', 'rejected'].includes(auditStatus) ? auditStatus : ''

  if (eventId) {
    const event = auditEvents.value.find((item) => Number(item.id) === Number(eventId))
    if (event) auditFilter.eventName = event.name
  }

  queryAuditEvents()
}

function resetAuditEvents() {
  auditFilter.eventName = ''
  auditFilter.auditStatus = ''
  auditCurrentPage.value = 1
  checkedAuditIds.value = []
  if (route.query.auditStatus !== undefined || route.query.eventId !== undefined) {
    router.replace({ path: route.path })
  }
}

function showAllAuditEvents() {
  resetAuditEvents()
  loadAuditEvents()
}

function toggleCheckAllAudit() {
  const ids = pagedAuditEvents.value.map(item => item.id)
  if (allAuditChecked.value) {
    checkedAuditIds.value = checkedAuditIds.value.filter(id => !ids.includes(id))
    return
  }
  checkedAuditIds.value = [...new Set([...checkedAuditIds.value, ...ids])]
}

function toggleCheckOneAudit(id) {
  if (checkedAuditIds.value.includes(id)) {
    checkedAuditIds.value = checkedAuditIds.value.filter(item => item !== id)
    return
  }
  checkedAuditIds.value = [...checkedAuditIds.value, id]
}

function toAuditPage(page) {
  if (page < 1 || page > auditTotalPages.value) return
  auditCurrentPage.value = page
}

function onAuditPageSizeChange() {
  auditCurrentPage.value = 1
}

function viewAuditEvent(event) {
  currentAuditEvent.value = event
  auditComment.value = ''
  showAuditModal.value = true
}

function closeAuditModal() {
  showToast('审核模态框已关闭', 'success')
  showAuditModal.value = false
  currentAuditEvent.value = null
  auditComment.value = ''
}

async function approveAuditEvent() {
  if (!currentAuditEvent.value) return
  try {
    await eventApi.audit(currentAuditEvent.value.id, 'approved')
    const index = auditEvents.value.findIndex(item => item.id === currentAuditEvent.value.id)
    if (index !== -1) {
      auditEvents.value[index].auditStatus = 'approved'
    }
    showToast('审核通过', 'success')
  } catch (error) {
    showToast('审核失败', 'error')
  } finally {
    closeAuditModal()
  }
}

async function rejectAuditEvent() {
  if (!currentAuditEvent.value) return
  if (!auditComment.value.trim()) {
    showToast('请输入驳回原因', 'error')
    return
  }
  try {
    await eventApi.audit(currentAuditEvent.value.id, 'rejected')
    const index = auditEvents.value.findIndex(item => item.id === currentAuditEvent.value.id)
    if (index !== -1) {
      auditEvents.value[index].auditStatus = 'rejected'
    }
    showToast('已驳回赛事', 'success')
  } catch (error) {
    showToast('驳回失败', 'error')
  } finally {
    closeAuditModal()
  }
}

function formatDateTime(dateTime) {
  if (!dateTime) return '未知'
  return new Date(dateTime).toLocaleString('zh-CN')
}

function formatDate(date) {
  if (!date) return '未知'
  return new Date(date).toLocaleDateString('zh-CN')
}

function auditStatusLabel(status) {
  if (status === 'approved') return '已通过'
  if (status === 'rejected') return '已驳回'
  return '未审核'
}

onMounted(() => {
  loadAuditEvents()
})

watch(() => [route.query.auditStatus, route.query.eventId], () => {
  applyRouteFilters()
})
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">系统管理</p>
    <h1>赛事审核</h1>

    <section class="query-block audit-query">
      <div class="audit-query-grid">
        <label>
          <span>赛事名称</span>
          <input v-model="auditFilter.eventName" type="text" placeholder="请输入赛事名称" />
        </label>
        <label>
          <span>审核状态</span>
          <select v-model="auditFilter.auditStatus">
            <option value="">全部</option>
            <option value="pending">未审核</option>
            <option value="approved">已通过</option>
            <option value="rejected">已驳回</option>
          </select>
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="queryAuditEvents">查询</button>
          <button class="btn btn-muted" type="button" @click="resetAuditEvents">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split">
        <button class="btn btn-primary" type="button" @click="showAllAuditEvents">刷新列表</button>
      </div>

      <div class="table-wrap">
        <table class="data-table audit-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allAuditChecked" @change="toggleCheckAllAudit" /></th>
              <th>赛事名称</th>
              <th>比赛日期</th>
              <th>比赛地点</th>
              <th>报名时间</th>
              <th>审核状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedAuditEvents" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedAuditIds.includes(item.id)" @change="toggleCheckOneAudit(item.id)" /></td>
              <td>{{ item.name }}</td>
              <td>{{ formatDate(item.date) }}</td>
              <td>{{ item.location || '未知' }}</td>
              <td>{{ formatDateTime(item.signupStart) }} 至 {{ formatDateTime(item.signupEnd) }}</td>
              <td><span class="status-badge" :class="{ 
                'pending': item.auditStatus === 'pending',
                'pass': item.auditStatus === 'approved', 
                'reject': item.auditStatus === 'rejected' 
              }">{{ auditStatusLabel(item.auditStatus) }}</span></td>
              <td class="op-col">
                <button class="text-op" type="button" @click="viewAuditEvent(item)">审核</button>
              </td>
            </tr>
            <tr v-if="pagedAuditEvents.length === 0"><td colspan="7" class="empty-cell">暂无匹配赛事</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="auditPageSize" @change="onAuditPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ auditTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toAuditPage(auditCurrentPage - 1)">‹</button>
          <span class="page-no">{{ auditCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toAuditPage(auditCurrentPage + 1)">›</button>
          <span>/ {{ auditTotalPages }}</span>
        </div>
      </div>
    </section>
  </div>

  <div class="modal-mask" v-if="showAuditModal" @click.self="closeAuditModal">
    <section class="single-op-modal">
      <div class="single-op-head">
        <h3>赛事审核详情</h3>
        <button class="modal-close" type="button" @click="closeAuditModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
      </div>
      <div class="single-op-body">
        <label>
          <span>赛事名称</span>
          <input type="text" :value="currentAuditEvent?.name || ''" disabled />
        </label>
        <label>
          <span>比赛日期</span>
          <input type="text" :value="formatDate(currentAuditEvent?.date)" disabled />
        </label>
        <label>
          <span>比赛地点</span>
          <input type="text" :value="currentAuditEvent?.location || '未知'" disabled />
        </label>
        <label>
          <span>报名时间</span>
          <input type="text" :value="formatDateTime(currentAuditEvent?.signupStart) + ' 至 ' + formatDateTime(currentAuditEvent?.signupEnd)" disabled />
        </label>
        <label>
          <span>比赛时间</span>
          <input type="text" :value="formatDateTime(currentAuditEvent?.gameStart) + ' 至 ' + formatDateTime(currentAuditEvent?.gameEnd)" disabled />
        </label>
        <label>
          <span>主办方</span>
          <input type="text" :value="currentAuditEvent?.host || '未知'" disabled />
        </label>
        <label>
          <span>承办方</span>
          <input type="text" :value="currentAuditEvent?.organizerNickname || '未知'" disabled />
        </label>
        <label>
          <span>当前审核状态</span>
          <span class="status-badge" :class="{ 
            'pending': currentAuditEvent?.auditStatus === 'pending',
            'pass': currentAuditEvent?.auditStatus === 'approved', 
            'reject': currentAuditEvent?.auditStatus === 'rejected' 
          }">{{ auditStatusLabel(currentAuditEvent?.auditStatus) }}</span>
        </label>
        <label class="full-row">
          <span>驳回原因（驳回时必填）</span>
          <textarea v-model="auditComment" rows="3" placeholder="请输入驳回原因"></textarea>
        </label>
      </div>
      <div class="modal-actions roomy-actions">
        <button class="btn btn-primary" type="button" @click="approveAuditEvent">通过</button>
        <button class="btn btn-danger" type="button" @click="rejectAuditEvent">驳回</button>
        <button class="btn btn-outline" type="button" @click="closeAuditModal">取消</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.query-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 12px; background: rgba(248, 250, 252, 0.75); padding: 1rem; }
.audit-query .audit-query-grid { display: grid; grid-template-columns: 1fr 1fr auto; gap: 0.85rem; align-items: end; }
.audit-query .audit-query-grid label { max-width: 430px; display: grid; gap: 0.35rem; }
.audit-query .audit-query-grid span { font-size: 0.9rem; color: #374151; }
.audit-query .audit-query-grid input,
.audit-query .audit-query-grid select { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; background: #fff; padding: 0 0.72rem; font: inherit; }
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.audit-table { min-width: 1220px; }
.data-table th, .data-table td { border-bottom: 1px solid #e5e7eb; padding: 0.62rem 0.55rem; text-align: center; }
.data-table th { background: #f1f5f9; color: #334155; font-weight: 620; white-space: nowrap; }
.data-table td { color: #1f2937; }
.check-col { width: 42px; }
.op-col { white-space: nowrap; }
.text-op { border: none; background: transparent; color: #2563eb; cursor: pointer; margin-right: 0.5rem; }
.text-op:last-child { margin-right: 0; }
.text-op.danger { color: #dc2626; }
.empty-cell { padding: 1.3rem 0.8rem; color: #64748b; }
.pager { margin-top: 0.8rem; display: flex; align-items: center; justify-content: space-between; gap: 0.7rem; }
.pager-left { display: inline-flex; align-items: center; gap: 0.72rem; color: #475569; }
.pager-left select { height: 36px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 8px; padding: 0 0.55rem; }
.pager-right { display: inline-flex; align-items: center; gap: 0.5rem; color: #475569; }
.page-no { min-width: 28px; text-align: center; color: #2563eb; font-weight: 620; }
.pager-btn { width: 30px; height: 30px; border: 1px solid rgba(148, 163, 184, 0.45); border-radius: 8px; background: #fff; color: #334155; cursor: pointer; }
.btn { border: none; border-radius: 10px; padding: 0.56rem 0.92rem; color: #fff; cursor: pointer; font-weight: 600; white-space: nowrap; }
.btn-primary { background: #2563eb; }
.btn-muted { background: #64748b; }
.btn-danger { background: #dc2626; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.status-badge { display: inline-flex; align-items: center; justify-content: center; min-width: 70px; padding: 0.2rem 0.45rem; border-radius: 999px; font-size: 0.85rem; font-weight: 600; }
.status-badge.pending { color: #92400e; background: rgba(251, 146, 60, 0.16); }
.status-badge.pass { color: #166534; background: rgba(34, 197, 94, 0.16); }
.status-badge.reject { color: #991b1b; background: rgba(239, 68, 68, 0.16); }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.single-op-modal { width: min(620px, 100%); background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; max-height: calc(100vh - 2rem); overflow: auto; }
.single-op-head { display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.single-op-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.single-op-body { padding: 1.2rem; display: grid; grid-template-columns: 1fr 1fr; gap: 1rem 1.2rem; }
.single-op-body label { display: grid; gap: 0.35rem; }
.single-op-body label.full-row { grid-column: 1 / -1; }
.single-op-body span { color: #111827; font-size: 0.95rem; font-weight: 500; }
.single-op-body input,
.single-op-body textarea { height: 44px; border: 1px solid #d1d5db; border-radius: 6px; padding: 0 0.75rem; background: #fff; font-size: 1rem; font: inherit; }
.single-op-body textarea { height: auto; min-height: 86px; resize: vertical; }
.single-op-body input:disabled { background: #f3f4f6; color: #6b7280; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }
.roomy-actions { padding: 0.8rem 1.2rem 1.2rem; }

@media (max-width: 1280px) { .audit-query .audit-query-grid { grid-template-columns: 1fr 1fr; } .query-actions.vertical { flex-direction: row; justify-content: flex-end; min-width: 0; } .query-actions.vertical .btn { min-width: 96px; } .single-op-body { grid-template-columns: 1fr; } }
@media (max-width: 700px) { .pager { flex-direction: column; align-items: flex-start; } }
</style>
