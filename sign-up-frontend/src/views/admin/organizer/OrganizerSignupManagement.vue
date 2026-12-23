<script setup>
import SportsMeetSignupList from '../../../components/SportsMeetSignupList.vue'
import { computed, reactive, ref, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { useBadgeExport } from '../../../composables/useBadgeExport'
import { canExportSignupRoster, useSignupRosterExport } from '../../../composables/useSignupRosterExport'
import { isIncompleteSignupUnit, useIncompleteSignupUnitExport } from '../../../composables/useIncompleteSignupUnitExport'
import { getBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { buildParticipationSignupRows } from '../../../composables/useParticipationSignupStatus'
import SignupDetailModal from '../../../components/SignupDetailModal.vue'
import { formatSignupFullInfo } from '../../../utils/signupFullInfo'
import { signupApi, eventApi, unitApi, eventUnitParticipationApi } from '../../../utils/api'

const { showToast } = useToast()
const { currentUser } = useAuth()
const { exportBadges } = useBadgeExport()
const { isExportingRoster, rosterExportProgressLabel, exportSignupRoster } = useSignupRosterExport()
const { exportingIncompleteSignupUnits, incompleteSignupExportLabel, exportIncompleteSignupUnits } = useIncompleteSignupUnitExport()
const route = useRoute()
const router = useRouter()

const loading = ref(false)
const signups = ref([])
const eventList = ref([])
const unitList = ref([])
const activeSignupTab = ref('audit')

const signupFilter = reactive({
  eventName: '',
  unitName: '',
  status: ''
})

const participationFilter = reactive({
  unitKeyword: '',
  signupState: ''
})

const signupPageSize = ref(20)
const signupCurrentPage = ref(1)
const checkedSignupIds = ref([])
const participationLoading = ref(false)
const selectedParticipationEventId = ref('')
const participationRows = ref([])

const showAuditModal = ref(false)
const currentSignup = ref(null)
const auditComment = ref('')

const showDetailModal = ref(false)
const detailLoading = ref(false)
const detailData = ref({
  coaches: [],
  athletes: []
})
let detailRequestVersion = 0

const isOrganizer = computed(() => currentUser.value?.role === 'organizer')

onMounted(async () => {
  await Promise.all([
    loadEvents(),
    loadUnits()
  ])
  await loadSignups()
  applyRouteFilters()
  initializeParticipationEventSelection()
  await loadParticipationRows()
})

watch(() => [route.query.status, route.query.eventId], async () => {
  applyRouteFilters()
  initializeParticipationEventSelection()
  await loadParticipationRows()
})

watch(() => [participationFilter.unitKeyword, participationFilter.signupState], () => {
  checkedSignupIds.value = []
})

async function loadEvents() {
  try {
    const res = isOrganizer.value
      ? await eventApi.getMyEvents()
      : await eventApi.getList()
    eventList.value = (res.data || []).filter(e => e.registrationMode !== 'SPORTS_MEET')
  } catch (error) {
    console.error('加载赛事列表失败:', error)
  }
}

async function loadUnits() {
  try {
    const res = await unitApi.getList()
    unitList.value = res.data || []
  } catch (error) {
    console.error('加载单位列表失败:', error)
  }
}

function formatSignupRow(signup) {
  const event = eventList.value.find((item) => Number(item.id) === Number(signup.eventId))
  const unit = unitList.value.find((item) => Number(item.id) === Number(signup.unitId))

  return {
    id: signup.id?.toString() || '',
    eventId: signup.eventId,
    eventName: event?.name || '未知赛事',
    unitId: signup.unitId,
    unitName: unit?.name || '未知单位',
    userId: signup.userId,
    status: signup.status || 'pending',
    revision: signup.revision,
    createdAt: signup.createdAt ? new Date(signup.createdAt).toLocaleString('zh-CN') : ''
  }
}

async function loadSignups() {
  loading.value = true
  try {
    const res = isOrganizer.value
      ? await signupApi.getMySignups()
      : await signupApi.getList()
    const backendSignups = res.data || []

    signups.value = backendSignups.map(formatSignupRow)
  } catch (error) {
    console.error('加载报名列表失败:', error)
    showToast('加载报名数据失败', 'error')
  } finally {
    loading.value = false
  }
}

const filteredSignups = computed(() => {
  const eventName = signupFilter.eventName.trim().toLowerCase()
  const unitName = signupFilter.unitName.trim().toLowerCase()
  const status = signupFilter.status.trim()

  return signups.value.filter((item) => {
    const eventMatched = !eventName || (item.eventName && item.eventName.toLowerCase().includes(eventName))
    const unitMatched = !unitName || (item.unitName && item.unitName.toLowerCase().includes(unitName))
    const statusMatched = !status || item.status === status
    return eventMatched && unitMatched && statusMatched
  })
})

const signupTotal = computed(() => filteredSignups.value.length)
const signupTotalPages = computed(() => Math.max(1, Math.ceil(signupTotal.value / signupPageSize.value)))
const pagedSignups = computed(() => {
  const start = (signupCurrentPage.value - 1) * signupPageSize.value
  return filteredSignups.value.slice(start, start + signupPageSize.value)
})

const selectedParticipationEvent = computed(() => {
  return eventList.value.find((item) => Number(item.id) === Number(selectedParticipationEventId.value)) || null
})

const filteredParticipationRows = computed(() => {
  const keyword = participationFilter.unitKeyword.trim().toLowerCase()
  const signupState = participationFilter.signupState

  return participationRows.value.filter((item) => {
    const unitMatched = !keyword
      || (item.unitName && item.unitName.toLowerCase().includes(keyword))
      || (item.unitArea && item.unitArea.toLowerCase().includes(keyword))
    const stateMatched = !signupState
      || (signupState === 'incomplete' ? isIncompleteSignupUnit(item) : item.formalSignupStatus === signupState)
    return unitMatched && stateMatched
  })
})

const auditableParticipationRows = computed(() => {
  return filteredParticipationRows.value.filter((item) => canAuditSignup(item.signupRow))
})

const selectedSignupCount = computed(() => checkedSignupIds.value.length)
const allParticipationSignupsChecked = computed(() => {
  return auditableParticipationRows.value.length > 0
    && auditableParticipationRows.value.every((item) => checkedSignupIds.value.includes(item.signupRow.id))
})
const someParticipationSignupsChecked = computed(() => {
  return selectedSignupCount.value > 0 && !allParticipationSignupsChecked.value
})

const participationStats = computed(() => {
  const stats = {
    total: participationRows.value.length,
    incomplete: 0,
    pending: 0,
    approved: 0,
    rejected: 0
  }

  participationRows.value.forEach((item) => {
    if (isIncompleteSignupUnit(item)) stats.incomplete += 1
    if (item.formalSignupStatus === 'pending') stats.pending += 1
    if (item.formalSignupStatus === 'approved') stats.approved += 1
    if (item.formalSignupStatus === 'rejected') stats.rejected += 1
  })

  return stats
})

const incompleteSignupUnitCount = computed(() => {
  return participationRows.value.filter(isIncompleteSignupUnit).length
})

function querySignups() {
  signupCurrentPage.value = 1
  checkedSignupIds.value = []
}

function queryValue(value) {
  return Array.isArray(value) ? value[0] : value
}

function applyRouteFilters() {
  const status = queryValue(route.query.status)
  const eventId = queryValue(route.query.eventId)
  const hasRouteFilter = status !== undefined || eventId !== undefined

  if (!hasRouteFilter) {
    applySelectedEventFilter()
    return
  }

  signupFilter.eventName = ''
  signupFilter.unitName = ''
  signupFilter.status = ['pending', 'approved', 'rejected', 'withdrawn', 'draft'].includes(status) ? status : ''

  if (eventId) {
    const event = eventList.value.find((item) => Number(item.id) === Number(eventId))
    if (event) signupFilter.eventName = event.name
  }

  querySignups()
}

function applySelectedEventFilter() {
  const selected = getBackofficeSelectedEvent(currentUser.value)
  if (!selected) return
  const event = eventList.value.find((item) => Number(item.id) === Number(selected.id))
    || eventList.value.find((item) => item.name === selected.name)
  if (!event) return
  signupFilter.eventName = event.name
  querySignups()
}

function resetSignups() {
  signupFilter.eventName = ''
  signupFilter.unitName = ''
  signupFilter.status = ''
  signupCurrentPage.value = 1
  checkedSignupIds.value = []
  if (route.query.status !== undefined || route.query.eventId !== undefined) {
    router.replace({ path: route.path })
  }
}

function toggleCheckAllParticipationSignups() {
  const ids = auditableParticipationRows.value.map((item) => item.signupRow.id)
  if (allParticipationSignupsChecked.value) {
    checkedSignupIds.value = checkedSignupIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedSignupIds.value = [...new Set([...checkedSignupIds.value, ...ids])]
}

function toggleCheckOneSignup(id) {
  if (checkedSignupIds.value.includes(id)) {
    checkedSignupIds.value = checkedSignupIds.value.filter((item) => item !== id)
    return
  }
  checkedSignupIds.value = [...checkedSignupIds.value, id]
}

function toSignupPage(page) {
  if (page < 1 || page > signupTotalPages.value) return
  signupCurrentPage.value = page
}

function onSignupPageSizeChange() {
  signupCurrentPage.value = 1
}

function initializeParticipationEventSelection() {
  if (!eventList.value.length) {
    selectedParticipationEventId.value = ''
    return
  }

  const routeEventId = queryValue(route.query.eventId)
  const routeEvent = routeEventId
    ? eventList.value.find((item) => Number(item.id) === Number(routeEventId))
    : null
  const selected = getBackofficeSelectedEvent(currentUser.value)
  const storedEvent = selected
    ? eventList.value.find((item) => Number(item.id) === Number(selected.id))
      || eventList.value.find((item) => item.name === selected.name)
    : null
  const existing = eventList.value.find((item) => Number(item.id) === Number(selectedParticipationEventId.value))
  const target = routeEvent || existing || storedEvent || eventList.value[0]
  selectedParticipationEventId.value = target?.id ? String(target.id) : ''
}

async function loadParticipationRows() {
  checkedSignupIds.value = []
  if (!selectedParticipationEventId.value) {
    participationRows.value = []
    return
  }

  participationLoading.value = true
  try {
    const eventId = Number(selectedParticipationEventId.value)
    const [participationRes, signupRes] = await Promise.all([
      eventUnitParticipationApi.getByEvent(eventId),
      signupApi.getByEventId(eventId)
    ])

    participationRows.value = buildParticipationSignupRows({
      event: selectedParticipationEvent.value,
      participations: participationRes.data || [],
      signups: signupRes.data || [],
      formatSignup: formatSignupRow
    })
  } catch (error) {
    console.error('加载参赛确认单位失败:', error)
    participationRows.value = []
    showToast(error.message || '加载参赛确认单位失败', 'error')
  } finally {
    participationLoading.value = false
  }
}

function resetParticipationFilter() {
  participationFilter.unitKeyword = ''
  participationFilter.signupState = ''
}

async function exportIncompleteUnits() {
  if (incompleteSignupUnitCount.value === 0) {
    showToast('当前赛事暂无未完成报名单位', 'warning')
    return
  }
  await exportIncompleteSignupUnits(selectedParticipationEvent.value, showToast)
}

async function cancelUnitParticipation(item) {
  const reason = window.prompt(`请输入取消「${item.unitName}」参赛的原因（必填）`, '')
  if (reason === null) return
  if (!reason.trim()) {
    showToast('请填写取消参赛原因', 'error')
    return
  }
  try {
    await eventUnitParticipationApi.cancel(item.id, reason)
    showToast('已取消参赛', 'success')
    await loadParticipationRows()
  } catch (error) {
    showToast(error.message || '取消参赛失败', 'error')
  }
}

function viewSignupDetail(item) {
  if (!canAuditSignup(item)) {
    showToast('该报名尚未提交或已撤回，需等待单位重新提交后再审核', 'warning')
    return
  }
  currentSignup.value = item
  auditComment.value = ''
  showAuditModal.value = true
}

function canAuditSignup(item) {
  return item && item.status !== 'withdrawn' && item.status !== 'draft'
}

function closeAuditModal() {
  showAuditModal.value = false
  currentSignup.value = null
  auditComment.value = ''
}

async function reportAuditError(error, fallback) {
  const code = Number(error?.code || error?.original?.response?.status)
  if (code === 409) {
    closeAuditModal()
    checkedSignupIds.value = []
    await Promise.all([loadSignups(), loadParticipationRows()])
    showToast(error.message || '报名已更新，请重新查看名单后审核', 'warning')
    return
  }
  showToast(error.message || fallback, 'error')
}

async function approveSignup() {
  if (!currentSignup.value) return

  loading.value = true
  try {
    const existingSignups = await signupApi.getByEventId(currentSignup.value.eventId)
    const hasApprovedSignup = existingSignups.data?.some(s => 
      s.id !== parseInt(currentSignup.value.id) && 
      s.unitId === currentSignup.value.unitId && 
      s.status === 'approved'
    )
    if (hasApprovedSignup) {
      showToast('该单位已有报名通过此赛事，无法再次通过', 'error')
      loading.value = false
      return
    }

    await signupApi.audit(Number(currentSignup.value.id), 'approved', '', currentSignup.value.revision)
    await Promise.all([loadSignups(), loadParticipationRows()])
    showToast('审核通过', 'success')
    closeAuditModal()
  } catch (error) {
    await reportAuditError(error, '审核失败')
  } finally {
    loading.value = false
  }
}

async function rejectSignup() {
  if (!currentSignup.value) return

  loading.value = true
  try {
    await signupApi.audit(Number(currentSignup.value.id), 'rejected', auditComment.value, currentSignup.value.revision)
    await Promise.all([loadSignups(), loadParticipationRows()])
    showToast('已驳回', 'success')
    closeAuditModal()
  } catch (error) {
    await reportAuditError(error, '驳回失败')
  } finally {
    loading.value = false
  }
}

async function batchApprove() {
  if (!checkedSignupIds.value.length) {
    showToast('请先勾选数据', 'error')
    return
  }

  loading.value = true
  try {
    const checkedSignups = signups.value.filter(s => checkedSignupIds.value.includes(s.id))
    if (checkedSignups.length !== checkedSignupIds.value.length) {
      checkedSignupIds.value = []
      showToast('名单已更新，请重新选择要审核的报名', 'warning')
      return
    }
    if (checkedSignups.some(item => !canAuditSignup(item))) {
      showToast('尚未提交或已撤回的报名需等待单位重新提交后再审核', 'warning')
      loading.value = false
      return
    }
    for (const signup of checkedSignups) {
      const existingSignups = await signupApi.getByEventId(signup.eventId)
      const hasApprovedSignup = existingSignups.data?.some(s => 
        s.id !== parseInt(signup.id) && 
        s.unitId === signup.unitId && 
        s.status === 'approved'
      )
      if (hasApprovedSignup) {
        showToast(`单位「${signup.unitName}」已有报名通过此赛事`, 'error')
        loading.value = false
        return
      }
    }

    if (!window.confirm(`确认通过已选的 ${checkedSignupIds.value.length} 个单位报名吗？`)) return

    await signupApi.approveBatch(checkedSignups)
    await Promise.all([loadSignups(), loadParticipationRows()])
    checkedSignupIds.value = []
    signupCurrentPage.value = 1
    showToast('批量审核通过成功', 'success')
  } catch (error) {
    await reportAuditError(error, '批量审核失败')
  } finally {
    loading.value = false
  }
}

async function batchReject() {
  if (!checkedSignupIds.value.length) {
    showToast('请先勾选数据', 'error')
    return
  }

  loading.value = true
  try {
    const checkedSignups = signups.value.filter(s => checkedSignupIds.value.includes(s.id))
    if (checkedSignups.length !== checkedSignupIds.value.length) {
      checkedSignupIds.value = []
      showToast('名单已更新，请重新选择要审核的报名', 'warning')
      return
    }
    if (checkedSignups.some(item => !canAuditSignup(item))) {
      showToast('尚未提交或已撤回的报名需等待单位重新提交后再审核', 'warning')
      loading.value = false
      return
    }

    const reason = window.prompt('请输入批量驳回原因（可留空）', '')
    if (reason === null) {
      loading.value = false
      return
    }
    await signupApi.rejectBatch(checkedSignups, reason)
    await Promise.all([loadSignups(), loadParticipationRows()])
    checkedSignupIds.value = []
    signupCurrentPage.value = 1
    showToast('批量驳回成功', 'success')
  } catch (error) {
    await reportAuditError(error, '批量驳回失败')
  } finally {
    loading.value = false
  }
}

function statusLabel(status) {
  switch (status) {
    case 'approved':
      return '已通过'
    case 'rejected':
      return '已驳回'
    case 'withdrawn':
      return '已撤回'
    case 'draft':
      return '未完成报名'
    default:
      return '待审核'
  }
}

async function viewFullDetail(item) {
  const requestVersion = ++detailRequestVersion
  currentSignup.value = item
  detailData.value = { coaches: [], athletes: [] }
  detailLoading.value = true
  showDetailModal.value = true
  try {
    const response = await signupApi.getFullInfoBySignupId(parseInt(item.id, 10))
    if (requestVersion !== detailRequestVersion) return
    detailData.value = formatSignupFullInfo(response.data)
  } catch (error) {
    if (requestVersion !== detailRequestVersion) return
    console.error('加载详情失败:', error)
    showToast('加载详情失败', 'error')
  } finally {
    if (requestVersion === detailRequestVersion) {
      detailLoading.value = false
    }
  }
}

function closeDetailModal() {
  detailRequestVersion += 1
  showDetailModal.value = false
  detailLoading.value = false
  detailData.value = {
    coaches: [],
    athletes: []
  }
}

async function exportSignupBadges(item) {
  if (!item || item.status !== 'approved') {
    showToast('报名通过后才能导出名牌', 'warning')
    return
  }
  await exportBadges({ eventId: item.eventId, signupIds: [item.id] }, showToast)
}

async function exportSelectedBadges() {
  const selected = signups.value.filter(item => checkedSignupIds.value.includes(item.id))
  const approved = selected.filter(item => item.status === 'approved')
  if (approved.length === 0) {
    showToast('请先勾选已通过的报名', 'warning')
    return
  }
  const eventIds = [...new Set(approved.map(item => Number(item.eventId)))]
  if (eventIds.length > 1) {
    showToast('一次只能导出同一赛事的名牌', 'error')
    return
  }
  await exportBadges({
    eventId: eventIds[0],
    signupIds: approved.map(item => item.id)
  }, showToast)
}

async function exportCurrentSignupBadges() {
  if (!currentSignup.value) return
  await exportSignupBadges(currentSignup.value)
}

async function exportCurrentSignupRoster() {
  if (!currentSignup.value) return
  await exportSignupRoster(currentSignup.value, showToast)
}
</script>

<template>
  <div class="panel-card">
    <nav class="signup-type-nav" aria-label="报名类型">
      <button type="button" class="btn btn-outline" :aria-pressed="activeSignupTab === 'audit'" @click="activeSignupTab = 'audit'">其他赛事</button>
      <button type="button" class="btn btn-outline" :aria-pressed="activeSignupTab === 'sports'" @click="activeSignupTab = 'sports'">运动会</button>
    </nav>
    <SportsMeetSignupList v-if="activeSignupTab==='sports'" />
    <template v-else>
    <section class="query-block signup-audit-query">
      <div class="participation-summary">
        <div class="summary-card"><span>已确认单位</span><strong>{{ participationStats.total }}</strong></div>
        <div class="summary-card warning"><span>未完成报名</span><strong>{{ participationStats.incomplete }}</strong></div>
        <div class="summary-card pending"><span>待审核</span><strong>{{ participationStats.pending }}</strong></div>
        <div class="summary-card pass"><span>已通过</span><strong>{{ participationStats.approved }}</strong></div>
        <div class="summary-card reject"><span>已驳回</span><strong>{{ participationStats.rejected }}</strong></div>
      </div>

      <div class="signup-audit-query-grid participation-query-grid">
        <label>
          <span>比赛名称</span>
          <select v-model="selectedParticipationEventId" @change="loadParticipationRows">
            <option value="">请选择赛事</option>
            <option v-for="event in eventList" :key="event.id" :value="String(event.id)">{{ event.name }}</option>
          </select>
        </label>
        <label>
          <span>单位关键词</span>
          <input v-model="participationFilter.unitKeyword" type="text" placeholder="输入单位名称、地区搜索" />
        </label>
        <label>
          <span>正式报名</span>
          <select v-model="participationFilter.signupState">
            <option value="">全部</option>
            <option value="incomplete">未完成报名</option>
            <option value="draft">编辑中草稿</option>
            <option value="missed">未报名已截止</option>
            <option value="pending">待审核</option>
            <option value="approved">已通过</option>
            <option value="rejected">已驳回</option>
            <option value="withdrawn">已撤回</option>
          </select>
        </label>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions signup-audit-actions">
        <p v-if="!participationLoading && filteredParticipationRows.length !== participationStats.total" class="table-hint">筛选结果 {{ filteredParticipationRows.length }} 个单位</p>
        <div class="table-action-group">
          <span v-if="selectedSignupCount" class="selection-count">已选 {{ selectedSignupCount }} 项</span>
          <button class="btn btn-green" type="button" :disabled="selectedSignupCount === 0 || loading" @click="batchApprove">批量通过</button>
          <button class="btn btn-danger" type="button" :disabled="selectedSignupCount === 0 || loading" @click="batchReject">批量驳回</button>
          <button
            class="btn btn-outline"
            type="button"
            :disabled="!selectedParticipationEvent || incompleteSignupUnitCount === 0 || exportingIncompleteSignupUnits"
            @click="exportIncompleteUnits"
          >
            {{ exportingIncompleteSignupUnits ? incompleteSignupExportLabel : '导出未完成报名单位' }}
          </button>
        </div>
      </div>

      <div class="table-wrap">
        <table class="data-table participation-table">
          <thead>
            <tr>
              <th class="check-col">
                <input
                  type="checkbox"
                  :checked="allParticipationSignupsChecked"
                  :indeterminate="someParticipationSignupsChecked"
                  :disabled="auditableParticipationRows.length === 0 || loading"
                  aria-label="全选当前筛选结果中可审核的报名"
                  @change="toggleCheckAllParticipationSignups"
                />
              </th>
              <th>比赛名称</th>
              <th>单位名称</th>
              <th>地区</th>
              <th>单位类型</th>
              <th>确认人</th>
              <th>确认时间</th>
              <th>正式报名</th>
              <th>报名时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in filteredParticipationRows" :key="item.id">
              <td class="check-col">
                <input
                  v-if="canAuditSignup(item.signupRow)"
                  type="checkbox"
                  :checked="checkedSignupIds.includes(item.signupRow.id)"
                  :disabled="loading"
                  :aria-label="`选择${item.unitName}的报名`"
                  @change="toggleCheckOneSignup(item.signupRow.id)"
                />
                <span v-else class="selection-unavailable">—</span>
              </td>
              <td>{{ item.eventName }}</td>
              <td>{{ item.unitName }}</td>
              <td>{{ item.unitArea || '-' }}</td>
              <td>{{ item.unitType || '-' }}</td>
              <td>{{ item.confirmedByName || '-' }}</td>
              <td>{{ item.confirmedAt || '-' }}</td>
              <td>
                <span :class="['status-tag', item.formalSignupClass]">{{ item.formalSignupLabel }}</span>
              </td>
              <td>{{ item.signupCreatedAt || '-' }}</td>
              <td class="op-col">
                <template v-if="item.signupRow">
                  <button class="text-op" type="button" @click="viewFullDetail(item.signupRow)">查看详情</button>
                  <button v-if="canAuditSignup(item.signupRow)" class="text-op" type="button" @click="viewSignupDetail(item.signupRow)">审核</button>
                </template>
                <button class="text-op danger" type="button" @click="cancelUnitParticipation(item)">取消参赛</button>
              </td>
            </tr>
            <tr v-if="!participationLoading && filteredParticipationRows.length === 0"><td colspan="10" class="empty-cell">{{ selectedParticipationEvent ? '暂无匹配数据' : '请选择赛事' }}</td></tr>
            <tr v-if="participationLoading"><td colspan="10" class="empty-cell">加载中...</td></tr>
          </tbody>
        </table>
      </div>
    </section>

    <div class="modal-mask" v-if="showAuditModal" @click.self="closeAuditModal">
      <section class="single-op-modal">
        <header class="single-op-head">
          <h3>报名审核详情</h3>
          <button type="button" class="modal-close" @click="closeAuditModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="single-op-body">
          <div class="audit-info-grid">
            <div class="audit-info-item">
              <span class="audit-info-label">比赛名称</span>
              <span class="audit-info-value">{{ currentSignup?.eventName }}</span>
            </div>
            <div class="audit-info-item">
              <span class="audit-info-label">报名单位</span>
              <span class="audit-info-value">{{ currentSignup?.unitName }}</span>
            </div>
            <div class="audit-info-item">
              <span class="audit-info-label">当前状态</span>
              <span :class="{
                'status-tag pending': currentSignup?.status === 'pending',
                'status-tag pass': currentSignup?.status === 'approved',
                'status-tag reject': currentSignup?.status === 'rejected',
                'status-tag warning': currentSignup?.status === 'withdrawn' || currentSignup?.status === 'draft'
              }">{{ statusLabel(currentSignup?.status) }}</span>
            </div>
            <div class="audit-info-item">
              <span class="audit-info-label">报名时间</span>
              <span class="audit-info-value">{{ currentSignup?.createdAt }}</span>
            </div>
            <div v-if="currentSignup?.rejectReason" class="audit-info-item">
              <span class="audit-info-label">上次驳回原因</span>
              <span class="audit-info-value">{{ currentSignup.rejectReason }}</span>
            </div>
          </div>
          <label class="audit-comment-field">
            <span>本次驳回原因（选填）</span>
            <textarea v-model="auditComment" rows="3" placeholder="可填写需要修改的内容"></textarea>
          </label>
        </div>

        <div class="modal-actions roomy-actions">
          <button v-if="canAuditSignup(currentSignup)" class="btn btn-green" type="button" @click="approveSignup">审核通过</button>
          <button v-if="canAuditSignup(currentSignup)" class="btn btn-danger" type="button" @click="rejectSignup">驳回</button>
          <button class="btn btn-outline" type="button" @click="closeAuditModal">取消</button>
        </div>
      </section>
    </div>

    <SignupDetailModal
      :visible="showDetailModal"
      :signup="currentSignup"
      :loading="detailLoading"
      :coaches="detailData.coaches"
      :athletes="detailData.athletes"
      :show-unit-name="true"
      :can-export-badges="currentSignup?.status === 'approved'"
      :can-export-roster="canExportSignupRoster(currentSignup)"
      :roster-exporting="isExportingRoster(currentSignup?.id)"
      :roster-export-label="rosterExportProgressLabel"
      @close="closeDetailModal"
      @export-badges="exportCurrentSignupBadges"
      @export-roster="exportCurrentSignupRoster"
    />
    </template>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.signup-type-nav { display: flex; gap: 0.55rem; flex-wrap: wrap; }
.signup-type-nav [aria-pressed='true'] { background: #eff6ff; border-color: #2563eb; }
.role-note { margin-top: 0.45rem; color: #64748b; font-size: 0.92rem; line-height: 1.55; }
.signup-tabs { display: flex; gap: 0.5rem; margin-top: 1rem; border-bottom: 1px solid #e5e7eb; }
.tab-btn { border: none; background: transparent; color: #64748b; padding: 0.65rem 0.9rem; cursor: pointer; font-weight: 700; border-bottom: 2px solid transparent; }
.tab-btn.active { color: #2563eb; border-bottom-color: #2563eb; }
.query-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 12px; background: rgba(248, 250, 252, 0.75); padding: 1rem; }
.signup-audit-query .signup-audit-query-grid { display: grid; grid-template-columns: 1fr 1fr 1fr auto; gap: 0.85rem; align-items: end; }
.signup-audit-query .participation-query-grid { margin-top: 0.95rem; }
.signup-audit-query .signup-audit-query-grid label { display: grid; gap: 0.35rem; }
.signup-audit-query .signup-audit-query-grid span { font-size: 0.9rem; color: #374151; }
.signup-audit-query .signup-audit-query-grid input, 
.signup-audit-query .signup-audit-query-grid select { 
  height: 40px; 
  border: 1px solid rgba(148, 163, 184, 0.42); 
  border-radius: 10px; 
  background: #fff; 
  padding: 0 0.72rem; 
  font: inherit;
}
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.signup-audit-actions { gap: 0.55rem; align-items: center; flex-wrap: wrap; }
.table-action-group { display: flex; align-items: center; justify-content: flex-end; gap: 0.55rem; flex-wrap: wrap; }
.selection-count { color: #1d4ed8; font-size: 0.88rem; font-weight: 700; background: #eff6ff; border: 1px solid #bfdbfe; border-radius: 999px; padding: 0.38rem 0.7rem; }
.table-hint { margin: 0 auto 0 0; color: #475569; font-weight: 700; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.signup-audit-table { min-width: 1000px; }
.participation-table { min-width: 1240px; }
.data-table th, .data-table td { border-bottom: 1px solid #e5e7eb; padding: 0.62rem 0.55rem; text-align: center; }
.data-table th { background: #f1f5f9; color: #334155; font-weight: 620; white-space: nowrap; }
.data-table td { color: #1f2937; }
.check-col { width: 42px; }
.check-col input { width: 16px; height: 16px; accent-color: #2563eb; cursor: pointer; }
.check-col input:disabled { cursor: not-allowed; }
.selection-unavailable { color: #cbd5e1; }
.op-col { white-space: nowrap; }
.text-op { border: none; background: transparent; color: #2563eb; cursor: pointer; margin-right: 0.5rem; }
.text-op:last-child { margin-right: 0; }
.text-op.danger { color: #dc2626; }
.empty-cell { padding: 1.3rem 0.8rem; color: #64748b; }
.participation-summary { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 0.75rem; }
.summary-card { border: 1px solid #e5e7eb; background: #fff; border-radius: 8px; padding: 0.75rem; display: grid; gap: 0.3rem; }
.summary-card span { color: #64748b; font-size: 0.86rem; }
.summary-card strong { color: #0f172a; font-size: 1.35rem; }
.summary-card.warning strong { color: #c2410c; }
.summary-card.pending strong { color: #b45309; }
.summary-card.pass strong { color: #166534; }
.summary-card.reject strong { color: #991b1b; }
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
.btn-green { background: #16a34a; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.btn:disabled { cursor: not-allowed; opacity: 0.5; }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.single-op-modal { width: min(600px, 100%); background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; max-height: calc(100vh - 2rem); overflow: auto; }
.single-op-head { display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.single-op-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.single-op-body { padding: 1.2rem; }
.audit-info-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0.8rem; }
.audit-info-item { display: flex; flex-direction: column; gap: 0.2rem; }
.audit-info-label { font-size: 0.9rem; color: #64748b; }
.audit-info-value { font-weight: 600; color: #1f2937; }
.status-tag { display: inline-block; padding: 0.3rem 0.8rem; border-radius: 20px; font-size: 0.85rem; font-weight: 600; }
.status-tag.pending { background: rgba(251, 191, 36, 0.2); color: #b45309; }
.status-tag.pass { background: rgba(34, 197, 94, 0.2); color: #166534; }
.status-tag.reject { background: rgba(239, 68, 68, 0.2); color: #991b1b; }
.status-tag.warning { background: #fff7ed; color: #c2410c; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }
.roomy-actions { padding: 0.8rem 1.2rem 1.2rem; }
@media (max-width: 1280px) { .signup-audit-query .signup-audit-query-grid { grid-template-columns: 1fr 1fr; } .participation-summary { grid-template-columns: repeat(3, minmax(0, 1fr)); } .query-actions.vertical { flex-direction: row; justify-content: flex-end; min-width: 0; } .query-actions.vertical .btn { min-width: 96px; } }
@media (max-width: 900px) { .participation-summary { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 700px) { .pager { flex-direction: column; align-items: flex-start; } }
.detail-modal { width: min(900px, 100%); background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; max-height: calc(100vh - 2rem); overflow: auto; }
.detail-head { display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.detail-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.detail-body { padding: 1.2rem; }
.detail-summary { display: grid; grid-template-columns: 1fr 1fr; gap: 0.8rem; margin-bottom: 1.5rem; padding-bottom: 1rem; border-bottom: 1px solid #e5e7eb; }
.summary-item { display: flex; flex-direction: column; gap: 0.2rem; }
.summary-label { font-size: 0.9rem; color: #64748b; }
.summary-value { font-weight: 600; color: #1f2937; }
.detail-section { margin-bottom: 1.2rem; }
.section-title { font-size: 1rem; font-weight: 600; color: #0f172a; margin-bottom: 0.6rem; padding-left: 0.3rem; border-left: 3px solid #2563eb; }
.empty-tip { color: #64748b; padding: 0.6rem; background: #f8fafc; border-radius: 6px; }
.detail-table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 6px; }
.detail-table { width: 100%; border-collapse: collapse; font-size: 0.9rem; }
.detail-table th { background: #f1f5f9; color: #334155; font-weight: 600; padding: 0.5rem 0.6rem; border-bottom: 1px solid #e5e7eb; text-align: center; }
.detail-table td { padding: 0.45rem 0.6rem; border-bottom: 1px solid #e5e7eb; text-align: center; color: #1f2937; }
.detail-table tr:hover td { background: #f8fafc; }
@media (max-width: 700px) { .detail-summary { grid-template-columns: 1fr; } }
</style>
