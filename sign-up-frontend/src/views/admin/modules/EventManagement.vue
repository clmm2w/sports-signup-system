<script setup>
import { Image as ImageIcon, Sparkles } from '@lucide/vue'
import { computed, reactive, ref, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { setBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { useSignupExport } from '../../../composables/useSignupExport'
import { useOrderBook } from '../../../composables/useOrderBook'
import { eventApi, signupDetailApi, signupApi, eventUnitParticipationApi, fileApi } from '../../../utils/api'
import { useEventRegulation } from '../../../composables/useEventRegulation'
import EventRegulationPanel from '../../../components/EventRegulationPanel.vue'
import { aiEventBuilderEnabled, aiEventBuilderV2Enabled } from '../../../utils/eventBuilder'
import BuilderManualChecks from '../builder/BuilderManualChecks.vue'
import { getThumbnailUrl } from '../../../utils/imageUrl'

const { showToast } = useToast()
const { currentUser } = useAuth()
const route = useRoute()
const router = useRouter()
const { exportMultipleEvents, signupExporting, signupExportProgressLabel } = useSignupExport()
const { exportGeneratedOrderBook, orderBookExporting, orderBookExportProgressLabel } = useOrderBook()
const { validateRegulationFile, uploadRegulation } = useEventRegulation()

const loading = ref(false)
const events = ref([])
const eventCoverInput = ref(null)
const eventRegulationInput = ref(null)
const pendingRegulationFile = ref(null)
const showParticipationModal = ref(false)
const currentParticipationEvent = ref(null)
const participationUnits = ref([])
const showOrderBookFormatModal = ref(false)
const orderBookEventId = ref(null)

function openWorkspace(item) {
  if (item.auditStatus !== 'approved' && item.registrationMode !== 'SPORTS_MEET') {
    openEditEventModal(item)
    return
  }
  const eventId = Number(item.id.replace('em-', ''))
  setBackofficeSelectedEvent({ ...item, id: eventId }, currentUser.value)
  router.push(item.registrationMode === 'SPORTS_MEET' ? `/admin/sports-meet/${eventId}` : isOrganizer.value ? '/admin/org-event-home' : '/admin/event-home')
}
const isAdmin = computed(() => currentUser.value?.role === 'admin')
const isOrganizer = computed(() => currentUser.value?.role === 'organizer')

async function loadEvents() {
  loading.value = true
  try {
    let response
    if (isOrganizer.value) {
      response = await eventApi.getMyEvents()
    } else {
      response = await eventApi.getAllList()
    }
    events.value = response.data.map(event => ({
      id: `em-${event.id}`,
      name: event.name,
      registrationMode: event.registrationMode || 'STANDARD',
      date: event.date,
      // 从 gameStart 和 gameEnd 提取日期部分
      gameStart: event.gameStart,
      gameEnd: event.gameEnd,
      eventStartDate: event.gameStart ? event.gameStart.substring(0, 10) : event.date,
      eventEndDate: event.gameEnd ? event.gameEnd.substring(0, 10) : event.date,
      signupStart: event.signupStart,
      signupEnd: event.signupEnd,
      signupStartAt: event.signupStart ? new Date(event.signupStart).toLocaleString('zh-CN') : '',
      signupEndAt: event.signupEnd ? new Date(event.signupEnd).toLocaleString('zh-CN') : '',
      location: event.location,
      organizerId: event.organizerId,
      organizer: event.organizerNickname || event.organizer || '', // 编排方
      host: event.host, // 主办方
      contact: event.contact, // 联系方式
      creatorName: event.creatorName || '未知',
      auditStatus: event.auditStatus || 'pending',
      rejectReason: event.rejectReason || '',
      status: event.status || 'open',
      coverUrl: event.coverUrl || '',
      hasRegulation: Boolean(event.hasRegulation),
      regulationFileName: event.regulationFileName || null,
      regulationFileSize: event.regulationFileSize || null,
      regulationUploadedAt: event.regulationUploadedAt || null,
    }))
  } catch (error) {
    console.error('加载赛事列表失败:', error)
    showToast('加载赛事列表失败', 'error')
  } finally {
    loading.value = false
  }
}

const eventFilter = reactive({
  registrationMode: '',
  name: '',
  auditStatus: '',
  stage: '',
})
const eventPageSize = ref(20)
const eventCurrentPage = ref(1)
const checkedEventIds = ref([])

// 弹窗相关状态
const showEventModal = ref(false)
const eventModalMode = ref('add')
const eventForm = reactive({
  registrationMode: 'STANDARD',
  id: '',
  name: '',
  eventStartDate: '',
  eventEndDate: '',
  signupStartAt: '',
  signupEndAt: '',
  venue: '',
  schedulerId: null,
  scheduler: '',
  organizer: '',
  organizerContact: '',
  auditStatus: 'pending',
  rejectReason: '',
  coverUrl: '',
  hasRegulation: false,
  regulationFileName: null,
  regulationFileSize: null,
  regulationUploadedAt: null,
  delegationRulesEnabled: false,
  delegationRules: [],
})

const organizerList = ref([])
const policyReady = ref(false)
const savingEvent = ref(false)
const entryPolicy = ref({})
let policyRequest = 0

onMounted(async () => {
  await loadEvents()
  if (isAdmin.value) await loadOrganizers()
  applyRouteFilters()
})

watch(() => [route.query.auditStatus, route.query.stage, route.query.eventId], () => {
  applyRouteFilters()
})

async function loadOrganizers() {
  try {
    const res = await eventApi.getOrganizers()
    organizerList.value = res.data || []
  } catch (error) {
    console.error('加载编排方列表失败:', error)
    organizerList.value = []
  }
}

function onOrganizerChange() {
  const selected = organizerList.value.find(item => item.id === eventForm.schedulerId)
  eventForm.scheduler = selected ? selected.nickname : ''
}

const filteredEvents = computed(() => {
  const name = eventFilter.name.trim().toLowerCase()
  const auditStatus = eventFilter.auditStatus
  const stage = eventFilter.stage

  return events.value.filter((item) => {
    const nameMatched = !name || item.name.toLowerCase().includes(name)
    const auditMatched = !auditStatus || item.auditStatus === auditStatus
    const stageMatched = !stage || eventMatchesStage(item, stage)
    return nameMatched && auditMatched && stageMatched && (!eventFilter.registrationMode || item.registrationMode === eventFilter.registrationMode)
  })
})

const eventTotal = computed(() => filteredEvents.value.length)
const eventTotalPages = computed(() => Math.max(1, Math.ceil(eventTotal.value / eventPageSize.value)))
const pagedEvents = computed(() => {
  const start = (eventCurrentPage.value - 1) * eventPageSize.value
  return filteredEvents.value.slice(start, start + eventPageSize.value)
})
const allEventsChecked = computed(() => {
  if (pagedEvents.value.length === 0) return false
  return pagedEvents.value.every((item) => checkedEventIds.value.includes(item.id))
})

function updateEvents(newEvents) {
  events.value = newEvents
}

function queryEvents() {
  eventCurrentPage.value = 1
  checkedEventIds.value = []
}

function queryValue(value) {
  return Array.isArray(value) ? value[0] : value
}

function normalizeEventId(id) {
  return String(id || '').replace('em-', '')
}

function applyRouteFilters() {
  const auditStatus = queryValue(route.query.auditStatus)
  const stage = queryValue(route.query.stage)
  const eventId = queryValue(route.query.eventId)
  const hasRouteFilter = auditStatus !== undefined || stage !== undefined || eventId !== undefined

  if (!hasRouteFilter) return

  eventFilter.name = ''
  eventFilter.auditStatus = ['pending', 'approved', 'rejected'].includes(auditStatus) ? auditStatus : ''
  eventFilter.stage = ['closing-soon', 'open', 'upcoming', 'running', 'ended'].includes(stage) ? stage : ''

  if (eventId) {
    const event = events.value.find((item) => Number(normalizeEventId(item.id)) === Number(eventId))
    if (event) eventFilter.name = event.name
    if (route.query.fromBuilder === '1') {
      if (event) openEditEventModal(event)
      else showToast('该赛事已删除或当前账号没有管理权限', 'warning')
    }
  }

  queryEvents()
}

function resetEvents() {
  eventFilter.name = ''
  eventFilter.auditStatus = ''
  eventFilter.stage = ''
  eventCurrentPage.value = 1
  checkedEventIds.value = []
  if (route.query.auditStatus !== undefined || route.query.stage !== undefined || route.query.eventId !== undefined) {
    router.replace({ path: route.path })
  }
}

function toggleCheckAllEvents() {
  const ids = pagedEvents.value.map((item) => item.id)
  if (allEventsChecked.value) {
    checkedEventIds.value = checkedEventIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedEventIds.value = [...new Set([...checkedEventIds.value, ...ids])]
}

function toggleCheckOneEvent(id) {
  if (checkedEventIds.value.includes(id)) {
    checkedEventIds.value = checkedEventIds.value.filter((item) => item !== id)
    return
  }
  checkedEventIds.value = [...checkedEventIds.value, id]
}

function toEventPage(page) {
  if (page < 1 || page > eventTotalPages.value) return
  eventCurrentPage.value = page
}

function onEventPageSizeChange() {
  eventCurrentPage.value = 1
}

function openNewEventModal() {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  const today = `${now.getFullYear()}-${month}-${day}`
  const startOfDay = `${today}T00:00`
  const endOfDay = `${today}T23:59`

  eventModalMode.value = 'add'
  eventForm.registrationMode = 'STANDARD'
  eventForm.auditStatus = 'pending'
  eventForm.id = ''
  eventForm.name = ''
  eventForm.eventStartDate = startOfDay
  eventForm.eventEndDate = endOfDay
  eventForm.signupStartAt = startOfDay
  eventForm.signupEndAt = endOfDay
  eventForm.venue = ''
  if (isOrganizer.value && currentUser.value?.id) {
    eventForm.schedulerId = currentUser.value.id
    eventForm.scheduler = currentUser.value.nickname
  } else {
    eventForm.schedulerId = null
    eventForm.scheduler = ''
  }
  eventForm.organizer = ''
  eventForm.organizerContact = ''
  eventForm.rejectReason = ''
  eventForm.coverUrl = ''
  eventForm.hasRegulation = false
  eventForm.regulationFileName = null
  eventForm.regulationFileSize = null
  eventForm.regulationUploadedAt = null
  eventForm.delegationRulesEnabled = false
  eventForm.delegationRules = []
  policyRequest++
  entryPolicy.value = {}
  policyReady.value = true
  pendingRegulationFile.value = null
  showEventModal.value = true
}

function formatDateTimeForInput(dateTime) {
  if (!dateTime) return ''
  return dateTime.replace(' ', 'T').substring(0, 16)
}

function formatDateTimeForSubmit(dateTime) {
  if (!dateTime) return ''
  return dateTime.replace('T', ' ') + ':00'
}

async function openEditEventModal(event) {
  eventModalMode.value = 'edit'
  eventForm.registrationMode = event.registrationMode || 'STANDARD'
  eventForm.id = event.id
  eventForm.name = event.name || ''
  eventForm.eventStartDate = formatDateTimeForInput(event.gameStart || event.eventStartDate || '')
  eventForm.eventEndDate = formatDateTimeForInput(event.gameEnd || event.eventEndDate || '')
  eventForm.signupStartAt = formatDateTimeForInput(event.signupStart || event.signupStartAt || '')
  eventForm.signupEndAt = formatDateTimeForInput(event.signupEnd || event.signupEndAt || '')
  eventForm.venue = event.location || event.venue || ''
  eventForm.schedulerId = event.organizerId || null
  eventForm.scheduler = event.organizer || ''
  eventForm.organizer = event.host || ''
  eventForm.organizerContact = event.contact || event.organizerContact || ''
  eventForm.auditStatus = event.auditStatus || 'pending'
  eventForm.rejectReason = event.rejectReason || ''
  eventForm.coverUrl = event.coverUrl || ''
  eventForm.hasRegulation = Boolean(event.hasRegulation)
  eventForm.regulationFileName = event.regulationFileName || null
  eventForm.regulationFileSize = event.regulationFileSize || null
  eventForm.regulationUploadedAt = event.regulationUploadedAt || null
  eventForm.delegationRulesEnabled = false
  eventForm.delegationRules = []
  pendingRegulationFile.value = null
  showEventModal.value = true
  const request = ++policyRequest
  entryPolicy.value = {}
  policyReady.value = eventForm.registrationMode === 'SPORTS_MEET'
  if (policyReady.value) return
  try {
    const response = await eventApi.getDelegationRules(normalizeEventId(event.id))
    if (request !== policyRequest) return
    entryPolicy.value = response.data?.policy || {}
    eventForm.delegationRulesEnabled = Boolean(response.data?.enabled)
    eventForm.delegationRules = (response.data?.rules || []).map(rule => ({
      delegationNo: Number(rule.delegationNo),
      maxAthletes: rule.maxAthletes ?? ''
    }))
    policyReady.value = true
  } catch (error) {
    if (request !== policyRequest) return
    showToast('队伍人数规则加载失败，请关闭弹窗后重试', 'error')
  }
}

function closeEventModal() {
  policyRequest++
  showEventModal.value = false
}

const canEditEvent = computed(() => {
  return isAdmin.value
    || eventModalMode.value === 'add'
    || ['pending', 'rejected'].includes(eventForm.auditStatus)
})

function delegationShortName(delegationNo) {
  const names = ['一', '二', '三', '四', '五', '六', '七', '八', '九', '十']
  return `${names[delegationNo - 1] || delegationNo}队`
}

function toggleDelegationRules() {
  if (eventForm.delegationRulesEnabled && eventForm.delegationRules.length === 0) {
    eventForm.delegationRules = [{ delegationNo: 1, maxAthletes: '' }]
  }
}

function addDelegationRule() {
  eventForm.delegationRules.push({
    delegationNo: eventForm.delegationRules.length + 1,
    maxAthletes: ''
  })
}

function removeDelegationRule() {
  if (eventForm.delegationRules.length <= 1) return
  eventForm.delegationRules.pop()
}

function buildDelegationRulesPayload() {
  if (!eventForm.delegationRulesEnabled) return []
  return eventForm.delegationRules.map((rule, index) => ({
    delegationNo: index + 1,
    maxAthletes: rule.maxAthletes === '' || rule.maxAthletes == null
      ? null
      : Number(rule.maxAthletes)
  }))
}

function buildEntryPolicyPayload() {
  const policy = entryPolicy.value
  const multi = eventForm.delegationRulesEnabled
  const limit = value => value == null || value === '' ? null : Number(value)
  return {
    maxAthletesPerUnit: limit(policy.maxAthletesPerUnit),
    maxDelegations: multi ? limit(policy.maxDelegations) : null,
    requirePreviousFull: multi && Boolean(policy.requirePreviousFull)
  }
}

function handleSaveEvent() {
  if (!policyReady.value || savingEvent.value) return
  if (!canEditEvent.value) {
    showToast('赛事已通过审核，不可编辑', 'error')
    return
  }
  saveEvent()
}

async function saveEvent() {
  if (!eventForm.name.trim()) {
    showToast('请填写赛事名称', 'error')
    return
  }

  const signupStart = eventForm.signupStartAt ? new Date(eventForm.signupStartAt) : null
  const signupEnd = eventForm.signupEndAt ? new Date(eventForm.signupEndAt) : null
  const eventStart = eventForm.eventStartDate ? new Date(eventForm.eventStartDate) : null
  const eventEnd = eventForm.eventEndDate ? new Date(eventForm.eventEndDate) : null

  if (!signupStart || !signupEnd) {
    showToast('请填写完整的报名时间', 'error')
    return
  }

  if (!eventStart || !eventEnd) {
    showToast('请填写完整的比赛时间', 'error')
    return
  }

  if (signupEnd >= eventStart) {
    showToast('报名结束时间必须早于比赛开始时间', 'error')
    return
  }

  if (signupStart >= signupEnd) {
    showToast('报名开始时间必须早于报名结束时间', 'error')
    return
  }

  if (eventEnd <= eventStart) {
    showToast('比赛开始时间必须早于比赛结束时间', 'error')
    return
  }
  if (eventForm.delegationRulesEnabled && eventForm.delegationRules.some(rule =>
    rule.maxAthletes !== '' && (!Number.isInteger(Number(rule.maxAthletes)) || Number(rule.maxAthletes) < 1)
  )) {
    showToast('每队运动员上限必须是大于0的整数，留空表示不限人数', 'error')
    return
  }

  const policy = buildEntryPolicyPayload()
  const rules = buildDelegationRulesPayload()
  if (eventForm.registrationMode !== 'SPORTS_MEET') {
    const { maxAthletesPerUnit, maxDelegations, requirePreviousFull } = policy
    if (maxAthletesPerUnit != null && (!Number.isInteger(maxAthletesPerUnit) || maxAthletesPerUnit < 1))
      return showToast('每单位全场运动员上限须为正整数', 'error')
    if (maxDelegations != null && (!Number.isInteger(maxDelegations) || maxDelegations < Math.max(2, rules.length)))
      return showToast('最多队数不能小于 2 或少于已配置的队数', 'error')
    if (requirePreviousFull && rules.some(r => r.maxAthletes == null && r.delegationNo !== maxDelegations))
      return showToast('要求前队报满时，除最后允许的一队外都要设置人数上限', 'error')
  }

  savingEvent.value = true
  try {
    const eventData = {
      name: eventForm.name.trim(),
      registrationMode: eventForm.registrationMode,
      date: eventForm.eventStartDate.slice(0, 10),
      location: eventForm.venue,
      organizerId: eventForm.schedulerId,
      host: eventForm.organizer,
      contact: eventForm.organizerContact,
      coverUrl: eventForm.coverUrl,
      signupStart: formatDateTimeForSubmit(eventForm.signupStartAt),
      signupEnd: formatDateTimeForSubmit(eventForm.signupEndAt),
      gameStart: formatDateTimeForSubmit(eventForm.eventStartDate),
      gameEnd: formatDateTimeForSubmit(eventForm.eventEndDate),
      status: 'open',
      auditStatus: 'pending',
      entryRules: eventForm.registrationMode === 'SPORTS_MEET' ? undefined : { rules, policy }
    }
    if (eventModalMode.value === 'add') {
      const createResponse = await eventApi.create(eventData)
      const createdId = createResponse.data?.id
      if (!createdId) throw new Error('赛事创建成功但未返回赛事ID')

      eventForm.id = `em-${createdId}`
      eventForm.auditStatus = 'pending'
      if (pendingRegulationFile.value) {
        try {
          const updated = await uploadRegulation(createdId, pendingRegulationFile.value)
          applyRegulationUpdate(updated)
        } catch (error) {
          eventModalMode.value = 'edit'
          await loadEvents()
          showToast(`赛事已创建，规程上传失败：${error.message || '请重新上传'}`, 'warning')
          return
        }
      }
      showToast(pendingRegulationFile.value ? '赛事及规程添加成功' : '赛事添加成功', 'success')
    } else {
      await eventApi.update({ ...eventData, id: normalizeEventId(eventForm.id) })
      showToast(
        ['approved', 'rejected'].includes(eventForm.auditStatus)
          ? '赛事已重新提交，等待审核'
          : '赛事信息更新成功',
        'success'
      )
    }
    showEventModal.value = false
    pendingRegulationFile.value = null
    loadEvents()
  } catch (error) {
    console.error('保存赛事失败:', error)
    showToast('保存失败：' + (error.message || '未知错误'), 'error')
  } finally {
    savingEvent.value = false
  }
}

function openPendingRegulationUpload() {
  eventRegulationInput.value?.click()
}

function handlePendingRegulationChange(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file) return
  const error = validateRegulationFile(file)
  if (error) {
    showToast(error, 'error')
    return
  }
  pendingRegulationFile.value = file
}

function clearPendingRegulation() {
  pendingRegulationFile.value = null
}

function applyRegulationUpdate(updated) {
  if (!updated) return
  eventForm.hasRegulation = Boolean(updated.hasRegulation)
  eventForm.regulationFileName = updated.regulationFileName || null
  eventForm.regulationFileSize = updated.regulationFileSize || null
  eventForm.regulationUploadedAt = updated.regulationUploadedAt || null
  const listItem = events.value.find(item => String(item.id).replace('em-', '') === String(updated.id))
  if (listItem) {
    listItem.hasRegulation = eventForm.hasRegulation
    listItem.regulationFileName = eventForm.regulationFileName
    listItem.regulationFileSize = eventForm.regulationFileSize
    listItem.regulationUploadedAt = eventForm.regulationUploadedAt
  }
}

function openEventCoverUpload() {
  eventCoverInput.value?.click()
}

async function handleEventCoverChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  const formData = new FormData()
  formData.append('file', file)
  formData.append('scope', 'events')

  try {
    const response = await fileApi.uploadImage(formData)
    eventForm.coverUrl = response.data.url
    showToast('赛事图上传成功', 'success')
  } catch (error) {
    console.error('赛事图上传失败:', error)
    showToast(error.message || '赛事图上传失败', 'error')
  } finally {
    event.target.value = ''
  }
}

function newEvent() {
  openNewEventModal()
}

function handleExportOrderBook() {
  if (events.value.some(e => checkedEventIds.value.includes(e.id) && e.registrationMode === 'SPORTS_MEET')) {
    showToast('运动会请进入专用报名页面导出编排名单', 'warning'); return
  }
  if (checkedEventIds.value.length === 0) {
    showToast('请先选择一个赛事', 'error')
    return
  }
  if (checkedEventIds.value.length > 1) {
    showToast('一次只能导出一个赛事的秩序册', 'error')
    return
  }
  orderBookEventId.value = checkedEventIds.value[0]
  showOrderBookFormatModal.value = true
}

function closeOrderBookFormatModal() {
  showOrderBookFormatModal.value = false
}

async function confirmExportOrderBook(format) {
  showOrderBookFormatModal.value = false
  await exportGeneratedOrderBook(orderBookEventId.value, showToast, format)
}

async function exportSignupInfo() {
  if (events.value.some(e => checkedEventIds.value.includes(e.id) && e.registrationMode === 'SPORTS_MEET')) {
    showToast('运动会请进入专用报名页面导出编排名单', 'warning'); return
  }
  const selectedEventIds = checkedEventIds.value.map(id => parseInt(id.replace('em-', '')))
  await exportMultipleEvents(
    selectedEventIds,
    events.value,
    (id, onDownloadProgress) => signupApi.getFullInfoByEventId(id, onDownloadProgress),
    showToast
  )
}

function editEvent(event) {
  openEditEventModal(event)
}

function deleteEvent(id, name) {
  if (!confirm(`确定要删除赛事 ${name} 吗？`)) return
  const eventId = id.replace('em-', '')
  eventApi.delete(eventId).then(() => {
    showToast(`已删除赛事：${name}`, 'success')
    loadEvents()
  }).catch(error => {
    showToast('删除失败', 'error')
  })
}

function auditStatusLabel(status) {
  if (status === 'approved') return '已通过'
  if (status === 'rejected') return '已驳回'
  return '未审核'
}

function parseDate(value) {
  if (!value) return null
  const parsed = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(parsed.getTime()) ? null : parsed
}

function eventMatchesStage(event, stage) {
  if (event.auditStatus !== 'approved') return false

  const now = Date.now()
  const signupStart = parseDate(event.signupStart)?.getTime()
  const signupEnd = parseDate(event.signupEnd)?.getTime()
  const gameStart = parseDate(event.gameStart || event.eventStartDate)?.getTime()
  const gameEnd = parseDate(event.gameEnd || event.eventEndDate)?.getTime()

  if (stage === 'closing-soon') {
    return Boolean(signupEnd && signupEnd >= now && signupEnd <= now + 7 * 24 * 60 * 60 * 1000)
  }
  if (stage === 'open') return Boolean(signupStart && signupEnd && now >= signupStart && now <= signupEnd)
  if (stage === 'upcoming') return Boolean(signupEnd && gameStart && signupEnd < now && gameStart > now)
  if (stage === 'running') return Boolean(signupEnd && gameStart && gameEnd && signupEnd < now && now >= gameStart && now <= gameEnd)
  if (stage === 'ended') return Boolean(signupEnd && gameEnd && signupEnd < now && gameEnd < now)
  return true
}

function participationStatusLabel(status) {
  if (status === 'confirmed') return '已确认'
  if (status === 'cancelled') return '已取消'
  return '未知'
}

async function openParticipationModal(event) {
  currentParticipationEvent.value = event
  showParticipationModal.value = true
  participationUnits.value = []
  try {
    const eventId = String(event.id).replace('em-', '')
    const response = await eventUnitParticipationApi.getByEvent(eventId)
    participationUnits.value = response.data || []
  } catch (error) {
    console.error('加载确认参赛单位失败:', error)
    showToast(error.message || '加载确认参赛单位失败', 'error')
  }
}

function closeParticipationModal() {
  showParticipationModal.value = false
  currentParticipationEvent.value = null
  participationUnits.value = []
}
</script>

<template>
  <div class="panel-card">
    <section class="query-block event-query">
      <div class="event-query-grid">
        <label>
          <span>赛事名称</span>
          <input v-model="eventFilter.name" type="text" />
        </label>
        <label>
          <span>审核状态</span>
          <select v-model="eventFilter.auditStatus">
            <option value="">全部</option>
            <option value="pending">未审核</option>
            <option value="approved">已通过</option>
            <option value="rejected">已驳回</option>
          </select>
        </label>
        <label>
          <span>赛事阶段</span>
          <select v-model="eventFilter.stage">
            <option value="">全部</option>
            <option value="closing-soon">7日内截止报名</option>
            <option value="open">报名开放</option>
            <option value="upcoming">等待开赛</option>
            <option value="running">比赛进行</option>
            <option value="ended">已经结束</option>
          </select>
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="queryEvents">查询</button>
          <button class="btn btn-muted" type="button" @click="resetEvents">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split event-actions-row">
        <div class="event-actions-left">
          <button class="btn btn-primary" type="button" @click="newEvent">新增赛事</button>
          <button v-if="aiEventBuilderEnabled" class="btn btn-outline builder-entry" type="button" @click="router.push({ name: 'event-builder' })">
            <Sparkles :size="16" aria-hidden="true" /> AI 创建赛事
          </button>
          <button v-if="aiEventBuilderV2Enabled" class="btn btn-outline builder-entry" type="button" @click="router.push({ name: 'event-builder-v2' })">
            <Sparkles :size="16" aria-hidden="true" /> AI 建赛 V2
          </button>
        </div>
        <div class="event-actions-right">
          <button class="btn btn-green" type="button" :disabled="orderBookExporting" @click="handleExportOrderBook">
            {{ orderBookExporting ? orderBookExportProgressLabel : '导出秩序册' }}
          </button>
          <button class="btn btn-outline" type="button" :disabled="signupExporting" @click="exportSignupInfo">
            {{ signupExporting ? signupExportProgressLabel : '报名信息导出' }}
          </button>
        </div>
      </div>

      <label>赛事类型 <select v-model="eventFilter.registrationMode"><option value="">全部</option><option value="STANDARD">其他赛事</option><option value="SPORTS_MEET">运动会</option></select></label>
      <div class="table-wrap">
        <table class="data-table event-table">
          <thead>
            <tr>
              <th class="event-id-col">赛事ID</th>
              <th class="check-col"><input type="checkbox" :checked="allEventsChecked" @change="toggleCheckAllEvents" /></th>
              <th>赛事名称</th>              <th>比赛开始日期</th>
              <th>比赛结束日期</th>
              <th>报名开始时间</th>
              <th>报名结束时间</th>
              <th>编排方</th>
              <th>赛事创建者</th>
              <th>审核状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedEvents" :key="item.id">
              <td class="event-id-col">{{ normalizeEventId(item.id) }}</td>
              <td class="check-col"><input type="checkbox" :checked="checkedEventIds.includes(item.id)" @change="toggleCheckOneEvent(item.id)" /></td>
              <td>{{ item.name }} <small v-if="item.registrationMode === 'SPORTS_MEET'">运动会</small></td>
              <td>{{ item.eventStartDate }}</td>
              <td>{{ item.eventEndDate }}</td>
              <td>{{ item.signupStartAt }}</td>
              <td>{{ item.signupEndAt }}</td>
              <td>{{ item.organizer || '未知' }}</td>
              <td>{{ item.creatorName || '未知' }}</td>
              <td><span class="status-badge" :class="{ 
                'pending': item.auditStatus === 'pending',
                'pass': item.auditStatus === 'approved', 
                'reject': item.auditStatus === 'rejected' 
              }">{{ auditStatusLabel(item.auditStatus) }}</span></td>
              <td class="op-col">
                <button v-if="item.registrationMode === 'SPORTS_MEET'" class="text-op" type="button" @click="router.push(`/admin/sports-meet/${item.id.replace('em-','')}`)">运动会报名</button>
                <button v-if="item.registrationMode !== 'SPORTS_MEET'" class="text-op" @click="openWorkspace(item)">赛事主页</button>
                <button v-if="item.registrationMode !== 'SPORTS_MEET'" class="text-op" type="button" @click="openParticipationModal(item)">确认单位</button>
                <button class="text-op" type="button" @click="editEvent(item)">编辑</button>
                <button class="text-op danger" type="button" @click="deleteEvent(item.id, item.name)">删除</button>
              </td>
            </tr>
            <tr v-if="pagedEvents.length === 0"><td colspan="11" class="empty-cell">暂无匹配赛事</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="eventPageSize" @change="onEventPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ eventTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toEventPage(eventCurrentPage - 1)">‹</button>
          <span class="page-no">{{ eventCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toEventPage(eventCurrentPage + 1)">›</button>
          <span>/ {{ eventTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showOrderBookFormatModal" @click.self="closeOrderBookFormatModal">
      <div class="order-book-format-modal" role="dialog" aria-modal="true" aria-labelledby="order-book-format-title">
        <div class="order-book-format-header">
          <h2 id="order-book-format-title">导出秩序册</h2>
          <button type="button" class="modal-close" @click="closeOrderBookFormatModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </div>
        <div class="order-book-format-body">
          <button type="button" class="order-book-format-btn" @click="confirmExportOrderBook('docx')">
            <span class="order-book-format-name">Word</span>
            <span class="order-book-format-ext">.docx</span>
          </button>
          <button type="button" class="order-book-format-btn" @click="confirmExportOrderBook('pdf')">
            <span class="order-book-format-name">PDF</span>
            <span class="order-book-format-ext">.pdf</span>
          </button>
        </div>
      </div>
    </div>

    <div class="modal-mask" v-if="showEventModal" @click.self="closeEventModal">
      <section class="event-modal">
        <header class="event-modal-head">
          <h3>{{ eventModalMode === 'add' ? '新增赛事' : canEditEvent ? '编辑赛事' : '赛事详情' }}</h3>
          <button type="button" class="modal-close" @click="closeEventModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="event-modal-content">
          <div v-if="eventForm.rejectReason" class="reject-reason-notice">
            <strong>上次驳回原因</strong>
            <span>{{ eventForm.rejectReason }}</span>
          </div>

          <div class="event-form-grid">
            <label>
              <span class="required">赛事名称:</span>
              <select v-model="eventForm.registrationMode" aria-label="赛事类型" :disabled="eventModalMode !== 'add'"><option value="STANDARD">其他赛事（跆拳道、拳击等）</option><option value="SPORTS_MEET">运动会 · 大学田径模板</option></select>
              <input v-model="eventForm.name" type="text" :disabled="!canEditEvent" />
            </label>
          </div>

          <section class="image-upload-section">
            <div class="image-preview-box">
              <img v-if="eventForm.coverUrl" :src="getThumbnailUrl(eventForm.coverUrl, { width: 960, height: 540, quality: 86 })" alt="赛事图" decoding="async" />
              <ImageIcon v-else :size="32" aria-hidden="true" />
            </div>
            <div class="image-upload-actions">
              <button class="btn btn-primary" type="button" :disabled="!canEditEvent" @click="openEventCoverUpload">上传赛事图</button>
              <input
                ref="eventCoverInput"
                class="hidden-file-input"
                type="file"
                accept="image/jpeg,image/png,image/webp"
                @change="handleEventCoverChange"
              />
            </div>
          </section>

          <section v-if="eventModalMode === 'add'" class="pending-regulation-section">
            <div>
              <h4>赛事规程（选填）</h4>
              <p v-if="pendingRegulationFile">{{ pendingRegulationFile.name }}</p>
              <p v-else>PDF / Word ≤ 50 MB</p>
            </div>
            <div class="pending-regulation-actions">
              <input ref="eventRegulationInput" class="hidden-file-input" type="file" accept=".pdf,.doc,.docx,application/pdf,application/msword,application/vnd.openxmlformats-officedocument.wordprocessingml.document" @change="handlePendingRegulationChange" />
              <button class="btn btn-primary" type="button" @click="openPendingRegulationUpload">选择规程文件</button>
              <button v-if="pendingRegulationFile" class="btn btn-outline" type="button" @click="clearPendingRegulation">移除</button>
            </div>
          </section>

          <EventRegulationPanel
            v-else
            :event="eventForm"
            title="赛事规程"
            @updated="applyRegulationUpdate"
          />
          <BuilderManualChecks v-if="eventModalMode !== 'add' && eventForm.id" :event-id="normalizeEventId(eventForm.id)" />

          <div class="event-form-grid two-col">
            <label>
              <span class="required">报名开始时间:</span>
              <input v-model="eventForm.signupStartAt" type="datetime-local" :disabled="!canEditEvent" />
            </label>
            <label>
              <span class="required">报名结束时间:</span>
              <input v-model="eventForm.signupEndAt" type="datetime-local" :disabled="!canEditEvent" />
            </label>
          </div>

          <section v-if="eventForm.registrationMode !== 'SPORTS_MEET'" class="delegation-rule-section">
            <div class="delegation-rule-list">
              <label>
                <span>每单位全场运动员上限</span>
                <input v-model="entryPolicy.maxAthletesPerUnit" type="number" min="1" step="1" placeholder="不限" :disabled="!canEditEvent || !policyReady" />
              </label>
              <label v-if="eventForm.delegationRulesEnabled">
                <span>每单位最多队数</span>
                <input v-model="entryPolicy.maxDelegations" type="number" min="2" step="1" placeholder="不限" :disabled="!canEditEvent" />
              </label>
            </div>
            <p>兼项只计一次，带队成员不计入运动员人数。</p>
            <label class="delegation-rule-toggle">
              <input
                v-model="eventForm.delegationRulesEnabled"
                type="checkbox"
                :disabled="!canEditEvent || !policyReady"
                @change="toggleDelegationRules"
              />
              <span>启用多队报名</span>
            </label>
            <template v-if="eventForm.delegationRulesEnabled">
              <div class="delegation-rule-list">
                <label v-for="rule in eventForm.delegationRules" :key="rule.delegationNo">
                  <span>{{ delegationShortName(rule.delegationNo) }}运动员上限</span>
                  <input
                    v-model="rule.maxAthletes"
                    type="number"
                    min="1"
                    step="1"
                    placeholder="不限人数"
                    :disabled="!canEditEvent"
                  />
                </label>
              </div>
              <div class="delegation-rule-actions">
                <button type="button" class="btn btn-outline" :disabled="!canEditEvent" @click="addDelegationRule">增加下一队规则</button>
                <button
                  type="button"
                  class="btn btn-outline"
                  :disabled="!canEditEvent || eventForm.delegationRules.length <= 1"
                  @click="removeDelegationRule"
                >移除最后一条</button>
              </div>
              <p>后续队伍沿用最后一条人数规则。</p>
              <label class="delegation-rule-toggle">
                <input v-model="entryPolicy.requirePreviousFull" type="checkbox" :disabled="!canEditEvent" />
                前一队报满才可开下一队
              </label>
            </template>
          </section>

          <div class="event-form-grid two-col">
            <label>
              <span class="required">比赛开始时间:</span>
              <input v-model="eventForm.eventStartDate" type="datetime-local" :disabled="!canEditEvent" />
            </label>
            <label>
              <span class="required">比赛结束时间:</span>
              <input v-model="eventForm.eventEndDate" type="datetime-local" :disabled="!canEditEvent" />
            </label>
          </div>

          <div class="event-form-grid two-col">
            <label>
              <span>比赛场馆:</span>              <input v-model="eventForm.venue" type="text" :disabled="!canEditEvent" />
            </label>
            <label>
              <span class="required">编排方:</span>
              <template v-if="isOrganizer">
                <input v-model="eventForm.scheduler" type="text" readonly />
              </template>
              <template v-else>
                <select v-model="eventForm.schedulerId" :disabled="!canEditEvent" @change="onOrganizerChange">
                  <option :value="null">请选择</option>
                  <option v-for="option in organizerList" :key="option.id" :value="option.id">{{ option.nickname }}</option>
                </select>
              </template>
            </label>
          </div>

          <div class="event-form-grid two-col">
            <label>
              <span>主办方:</span>
              <input v-model="eventForm.organizer" type="text" :disabled="!canEditEvent" />
            </label>
            <label>
              <span>主办方联系方式:</span>
              <input v-model="eventForm.organizerContact" type="text" :disabled="!canEditEvent" />
            </label>
          </div>
        </div>

        <div class="modal-actions roomy-actions">
          <span v-if="canEditEvent && eventForm.auditStatus === 'approved'" class="audit-reminder">重新审核期间将暂停报名</span>
          <button
            class="btn btn-primary"
            :disabled="!canEditEvent || !policyReady || savingEvent"
            type="button"
            @click="handleSaveEvent"
          >{{ savingEvent ? '保存中…' : eventForm.auditStatus === 'approved' ? '保存并重新提交审核' : '保存' }}</button>
          <button class="btn btn-outline" type="button" @click="closeEventModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showParticipationModal" @click.self="closeParticipationModal">
      <section class="event-modal">
        <header class="event-modal-head">
          <h3>确认参赛单位</h3>
          <button type="button" class="modal-close" @click="closeParticipationModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="event-modal-content">
          <p class="modal-hint">{{ currentParticipationEvent?.name || '-' }}</p>
          <div class="table-wrap compact-table">
            <table class="data-table">
              <thead>
                <tr>
                  <th>单位名称</th>
                  <th>地区</th>
                  <th>单位类型</th>
                  <th>状态</th>
                  <th>确认时间</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="item in participationUnits" :key="item.id">
                  <td>{{ item.unitName }}</td>
                  <td>{{ item.unitArea || '-' }}</td>
                  <td>{{ item.unitType || '-' }}</td>
                  <td>{{ participationStatusLabel(item.status) }}</td>
                  <td>{{ item.confirmedAt ? new Date(item.confirmedAt).toLocaleString('zh-CN') : '-' }}</td>
                </tr>
                <tr v-if="participationUnits.length === 0">
                  <td colspan="5" class="empty-cell">暂无单位确认参加</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.query-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 12px; background: rgba(248, 250, 252, 0.75); padding: 1rem; }
.event-query .event-query-grid { display: grid; grid-template-columns: minmax(220px, 1.3fr) minmax(160px, 0.8fr) minmax(180px, 0.9fr) auto; gap: 0.85rem; align-items: end; }
.event-query .event-query-grid label { max-width: 430px; display: grid; gap: 0.35rem; }
.event-query .event-query-grid span { font-size: 0.9rem; color: #374151; }
.event-query .event-query-grid input, .event-query .event-query-grid select { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; background: #fff; padding: 0 0.72rem; }
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.event-actions-row { justify-content: space-between; gap: 0.8rem; }
.event-actions-left, .event-actions-right { display: inline-flex; gap: 0.55rem; flex-wrap: wrap; }
.builder-entry { display: inline-flex; align-items: center; gap: 6px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.event-table { min-width: 1320px; }
.event-id-col { min-width: 72px; white-space: nowrap; }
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
.btn-green { background: #16a34a; }
.btn-orange { background: #f97316; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.btn.disabled { 
  background: #9ca3af; 
  cursor: not-allowed; 
  opacity: 0.7; 
}
.status-badge { display: inline-flex; align-items: center; justify-content: center; min-width: 70px; padding: 0.2rem 0.45rem; border-radius: 999px; font-size: 0.85rem; font-weight: 600; }
.status-badge.pending { color: #92400e; background: rgba(251, 146, 60, 0.16); }
.status-badge.pass { color: #166534; background: rgba(34, 197, 94, 0.16); }
.status-badge.reject { color: #991b1b; background: rgba(239, 68, 68, 0.16); }
.text-op.disabled { color: #9ca3af; cursor: not-allowed; }
.event-form-grid input:disabled, .event-form-grid select:disabled { background: #f3f4f6; color: #6b7280; cursor: not-allowed; }

/* 弹窗样式 */
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.event-modal { width: min(900px, 100%); max-height: calc(100vh - 2rem); overflow: auto; background: #fff; border-radius: 8px; border: 1px solid #e5e7eb; }
.event-modal-head { display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.event-modal-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.order-book-format-modal { width: min(420px, 100%); border-radius: 16px; background: #fff; border: 1px solid rgba(148, 163, 184, 0.24); box-shadow: 0 18px 42px rgba(15, 23, 42, 0.18); overflow: hidden; }
.order-book-format-header { padding: 1rem 1.15rem; display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid rgba(148, 163, 184, 0.18); }
.order-book-format-header h2 { margin: 0; color: #0f172a; font-size: 1.15rem; }
.order-book-format-body { padding: 1.15rem; display: grid; grid-template-columns: 1fr 1fr; gap: 0.8rem; }
.order-book-format-btn { min-height: 84px; border: 1px solid rgba(37, 99, 235, 0.28); border-radius: 10px; background: #fff; color: #1e40af; cursor: pointer; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 0.25rem; font-weight: 700; }
.order-book-format-btn:hover { border-color: #2563eb; background: #eff6ff; }
.order-book-format-name { font-size: 1.05rem; }
.order-book-format-ext { color: #64748b; font-size: 0.86rem; font-weight: 600; }
.event-modal-content { padding: 1.2rem; }
.reject-reason-notice { display: grid; gap: 0.35rem; margin-bottom: 1rem; padding: 0.85rem 1rem; border: 1px solid #fecaca; border-radius: 8px; background: #fef2f2; color: #991b1b; }
.reject-reason-notice strong { font-size: 0.9rem; }
.reject-reason-notice span { white-space: pre-wrap; overflow-wrap: anywhere; }
.event-form-grid { display: grid; gap: 1.2rem; margin-bottom: 1rem; }
.event-form-grid.two-col { grid-template-columns: 1fr 1fr; }
.event-form-grid.three-col { grid-template-columns: 1fr 1fr 1fr; }
.event-form-grid label { display: grid; gap: 0.35rem; }
.event-form-grid span { color: #111827; font-size: 0.95rem; font-weight: 500; }
.event-form-grid input, .event-form-grid select, .event-form-grid textarea {
  border: 1px solid #d1d5db;
  border-radius: 6px;
  padding: 0 0.75rem;
  background: #fff;
  font-size: 1rem;
}
.event-form-grid input, .event-form-grid select {
  height: 44px;
}
.image-upload-section { margin-bottom: 1rem; display: grid; grid-template-columns: 180px 1fr; gap: 1rem; align-items: center; }
.image-preview-box { width: 180px; aspect-ratio: 4 / 3; border: 1px dashed #cbd5e1; border-radius: 8px; overflow: hidden; background: #f8fafc; color: #64748b; display: grid; place-items: center; }
.image-preview-box img { width: 100%; height: 100%; object-fit: cover; display: block; }
.image-upload-actions { display: flex; align-items: center; gap: 0.7rem; flex-wrap: wrap; }
.pending-regulation-section { display: flex; align-items: center; justify-content: space-between; gap: 1rem; margin-bottom: 1rem; padding: 1rem; border: 1px solid #e2e8f0; background: #f8fafc; }
.pending-regulation-section h4 { margin: 0; color: #0f172a; font-size: 1rem; }
.pending-regulation-section p { margin: 0.35rem 0 0; overflow-wrap: anywhere; color: #64748b; font-size: 0.88rem; }
.pending-regulation-actions { display: flex; align-items: center; gap: 0.55rem; flex-wrap: wrap; }
.audit-reminder { color: #92400e; font-size: 0.86rem; }
.delegation-rule-section { margin-bottom: 1rem; padding: 1rem; border: 1px solid #dbeafe; border-radius: 10px; background: #f8fbff; }
.delegation-rule-section p { margin: 0.45rem 0; color: #64748b; font-size: 0.86rem; }
.delegation-rule-toggle { display: inline-flex; align-items: center; gap: 0.55rem; color: #0f172a; font-weight: 650; }
.delegation-rule-list { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0.8rem; margin-top: 0.85rem; }
.delegation-rule-list label { display: grid; gap: 0.35rem; color: #334155; font-size: 0.9rem; }
.delegation-rule-list input { min-width: 0; width: 100%; box-sizing: border-box; height: 40px; border: 1px solid #cbd5e1; border-radius: 7px; padding: 0 0.7rem; }
.delegation-rule-actions { display: flex; gap: 0.55rem; margin-top: 0.8rem; }
.hidden-file-input { display: none; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }
.roomy-actions { padding: 0.8rem 1.2rem 1.2rem; }
.required::before { content: '*'; color: #dc2626; margin-right: 4px; }

@media (max-width: 1280px) { .event-query .event-query-grid { grid-template-columns: 1fr; } .event-actions-row { flex-direction: column; align-items: flex-start; } }
@media (max-width: 700px) { .pager, .pending-regulation-section { flex-direction: column; align-items: flex-start; } .event-form-grid.two-col, .event-form-grid.three-col, .image-upload-section { grid-template-columns: 1fr; } }
</style>
