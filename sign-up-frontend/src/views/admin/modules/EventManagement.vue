<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { useSignupExport } from '../../../composables/useSignupExport'
import { useOrderBook } from '../../../composables/useOrderBook'
import { eventApi, signupDetailApi, signupApi, eventUnitParticipationApi, fileApi } from '../../../utils/api'

const { showToast } = useToast()
const { currentUser } = useAuth()
const { exportMultipleEvents } = useSignupExport()
const { exportGeneratedOrderBook } = useOrderBook()

const loading = ref(false)
const events = ref([])
const eventCoverInput = ref(null)
const showParticipationModal = ref(false)
const currentParticipationEvent = ref(null)
const participationUnits = ref([])
const showOrderBookFormatModal = ref(false)
const orderBookEventId = ref(null)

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
      date: event.date,
      // 从 gameStart 和 gameEnd 提取日期部分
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
      status: event.status || 'open',
      coverUrl: event.coverUrl || '',
    }))
  } catch (error) {
    console.error('加载赛事列表失败:', error)
    showToast('加载赛事列表失败', 'error')
  } finally {
    loading.value = false
  }
}

const eventFilter = reactive({
  name: '',
})
const eventPageSize = ref(20)
const eventCurrentPage = ref(1)
const checkedEventIds = ref([])

// 弹窗相关状态
const showEventModal = ref(false)
const eventModalMode = ref('add')
const eventForm = reactive({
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
  coverUrl: '',
})

const organizerList = ref([])

onMounted(async () => {
  await loadEvents()
  await loadOrganizers()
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
  return events.value.filter((item) => !name || item.name.toLowerCase().includes(name))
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

function resetEvents() {
  eventFilter.name = ''
  eventCurrentPage.value = 1
  checkedEventIds.value = []
}

function showAllEvents() {
  eventFilter.name = ''
  eventCurrentPage.value = 1
  checkedEventIds.value = []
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
  eventModalMode.value = 'add'
  eventForm.id = ''
  eventForm.name = ''
  eventForm.eventStartDate = ''
  eventForm.eventEndDate = ''
  eventForm.signupStartAt = ''
  eventForm.signupEndAt = ''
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
  eventForm.coverUrl = ''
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

function openEditEventModal(event) {
  eventModalMode.value = 'edit'
  eventForm.id = event.id
  eventForm.name = event.name || ''
  // 优先使用转换好的 eventStartDate/eventEndDate，如果没有就用 event.gameStart/gameEnd
  eventForm.eventStartDate = event.eventStartDate || (event.gameStart ? event.gameStart.substring(0, 10) : event.date) || ''
  eventForm.eventEndDate = event.eventEndDate || (event.gameEnd ? event.gameEnd.substring(0, 10) : event.date) || ''
  eventForm.signupStartAt = formatDateTimeForInput(event.signupStart || event.signupStartAt || '')
  eventForm.signupEndAt = formatDateTimeForInput(event.signupEnd || event.signupEndAt || '')
  eventForm.venue = event.location || event.venue || ''
  eventForm.schedulerId = event.organizerId || null
  eventForm.scheduler = event.organizer || ''
  eventForm.organizer = event.host || ''
  eventForm.organizerContact = event.contact || event.organizerContact || ''
  eventForm.auditStatus = event.auditStatus || 'pending'
  eventForm.coverUrl = event.coverUrl || ''
  showEventModal.value = true
}

function closeEventModal() {
  showEventModal.value = false
}

const canEditEvent = computed(() => {
  return isAdmin.value || eventModalMode.value === 'add' || eventForm.auditStatus === 'pending'
})

function handleSaveEvent() {
  if (!canEditEvent.value) {
    const statusText = eventForm.auditStatus === 'approved' ? '已通过' : '已驳回'
    showToast(`赛事${statusText}，不可编辑`, 'error')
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

  if (eventEnd < eventStart) {
    showToast('比赛结束时间不能早于比赛开始时间', 'error')
    return
  }

  try {
    if (eventModalMode.value === 'add') {
      const eventData = {
        name: eventForm.name.trim(),
        date: eventForm.eventStartDate,
        location: eventForm.venue,
        organizerId: eventForm.schedulerId,
        host: eventForm.organizer,
        contact: eventForm.organizerContact,
        coverUrl: eventForm.coverUrl,
        signupStart: formatDateTimeForSubmit(eventForm.signupStartAt),
        signupEnd: formatDateTimeForSubmit(eventForm.signupEndAt),
        gameStart: eventForm.eventStartDate ? eventForm.eventStartDate + ' 08:00:00' : null,
        gameEnd: eventForm.eventEndDate ? eventForm.eventEndDate + ' 18:00:00' : null,
        status: 'open',
        auditStatus: eventForm.auditStatus || 'pending',
      }
      await eventApi.create(eventData)
      showToast('赛事添加成功', 'success')
    } else {
      const eventData = {
        id: parseInt(eventForm.id.replace('em-', '')),
        name: eventForm.name.trim(),
        date: eventForm.eventStartDate,
        location: eventForm.venue,
        organizerId: eventForm.schedulerId,
        host: eventForm.organizer,
        contact: eventForm.organizerContact,
        coverUrl: eventForm.coverUrl,
        signupStart: formatDateTimeForSubmit(eventForm.signupStartAt),
        signupEnd: formatDateTimeForSubmit(eventForm.signupEndAt),
        gameStart: eventForm.eventStartDate ? eventForm.eventStartDate + ' 08:00:00' : null,
        gameEnd: eventForm.eventEndDate ? eventForm.eventEndDate + ' 18:00:00' : null,
        status: 'open',
        auditStatus: 'pending',
      }
      await eventApi.update(eventData)
      showToast('赛事信息更新成功', 'success')
    }
    showEventModal.value = false
    loadEvents()
  } catch (error) {
    console.error('保存赛事失败:', error)
    showToast('保存失败：' + (error.message || '未知错误'), 'error')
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
  const selectedEventIds = checkedEventIds.value.map(id => parseInt(id.replace('em-', '')))
  await exportMultipleEvents(
    selectedEventIds,
    events.value,
    (id) => signupApi.getFullInfoByEventId(id),
    showToast
  )
}

function importEventTemplate() {
  // 下载导入模板
  window.open('/files/赛事导入模板文件.xlsx', '_blank')
  showToast('导入模板功能已触发', 'success')
}

function importEventData() {
  showToast('导入赛事数据功能已触发', 'success')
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
    <p class="panel-kicker">系统管理</p>
    <h1>赛事管理</h1>

    <section class="query-block event-query">
      <div class="event-query-grid">
        <label>
          <span>赛事名称</span>
          <input v-model="eventFilter.name" type="text" placeholder="请输入赛事名称" />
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
          <button class="btn btn-primary" type="button" @click="showAllEvents">显示全部赛事</button>
          <button class="btn btn-green" type="button" @click="importEventTemplate">导入模板</button>
          <button class="btn btn-green" type="button" @click="importEventData">导入</button>
          <button class="btn btn-primary" type="button" @click="newEvent">新增</button>
        </div>
        <div class="event-actions-right">
          <button class="btn btn-green" type="button" @click="handleExportOrderBook">导出秩序册</button>
          <button class="btn btn-outline" type="button" @click="exportSignupInfo">报名信息导出</button>
        </div>
      </div>

      <div class="table-wrap">
        <table class="data-table event-table">
          <thead>
            <tr>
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
              <td class="check-col"><input type="checkbox" :checked="checkedEventIds.includes(item.id)" @change="toggleCheckOneEvent(item.id)" /></td>
              <td>{{ item.name }}</td>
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
                <button class="text-op" type="button" @click="openParticipationModal(item)">确认单位</button>
                <button class="text-op" type="button" @click="editEvent(item)">编辑</button>
                <button class="text-op danger" type="button" @click="deleteEvent(item.id, item.name)">删除</button>
              </td>
            </tr>
            <tr v-if="pagedEvents.length === 0"><td colspan="10" class="empty-cell">暂无匹配赛事</td></tr>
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
          <button type="button" class="modal-close" @click="closeOrderBookFormatModal">×</button>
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
          <h3>赛事操作</h3>
          <button type="button" class="modal-close" @click="closeEventModal">×</button>
        </header>

        <div class="event-modal-content">
          <div class="event-form-grid">
            <label>
              <span class="required">赛事名称:</span>
              <input v-model="eventForm.name" type="text" />
            </label>
          </div>

          <section class="image-upload-section">
            <div class="image-preview-box">
              <img v-if="eventForm.coverUrl" :src="eventForm.coverUrl" alt="赛事图" />
              <span v-else>赛事图</span>
            </div>
            <div class="image-upload-actions">
              <button class="btn btn-primary" type="button" @click="openEventCoverUpload">上传赛事图</button>
              <input
                ref="eventCoverInput"
                class="hidden-file-input"
                type="file"
                accept="image/jpeg,image/png,image/webp"
                @change="handleEventCoverChange"
              />
            </div>
          </section>

          <div class="event-form-grid two-col">
            <label>
              <span class="required">报名开始时间:</span>
              <input v-model="eventForm.signupStartAt" type="datetime-local" />
            </label>
            <label>
              <span class="required">报名结束时间:</span>
              <input v-model="eventForm.signupEndAt" type="datetime-local" />
            </label>
          </div>

          <div class="event-form-grid two-col">
            <label>
              <span class="required">比赛开始时间:</span>
              <input v-model="eventForm.eventStartDate" type="date" />
            </label>
            <label>
              <span class="required">比赛结束时间:</span>
              <input v-model="eventForm.eventEndDate" type="date" />
            </label>
          </div>

          <div class="event-form-grid two-col">
            <label>
              <span>比赛场馆:</span>              <input v-model="eventForm.venue" type="text" />
            </label>
            <label>
              <span class="required">编排方:</span>
              <template v-if="isOrganizer">
                <input v-model="eventForm.scheduler" type="text" readonly />
              </template>
              <template v-else>
                <select v-model="eventForm.schedulerId" @change="onOrganizerChange">
                  <option :value="null">请选择</option>
                  <option v-for="option in organizerList" :key="option.id" :value="option.id">{{ option.nickname }}</option>
                </select>
              </template>
            </label>
          </div>

          <div class="event-form-grid two-col">
            <label>
              <span>主办方:</span>
              <input v-model="eventForm.organizer" type="text" />
            </label>
            <label>
              <span>主办方联系方式:</span>
              <input v-model="eventForm.organizerContact" type="text" />
            </label>
          </div>
        </div>

        <div class="modal-actions roomy-actions">
          <button 
            class="btn btn-primary" 
            :class="{ disabled: !canEditEvent }" 
            type="button" 
            @click="handleSaveEvent"
          >{{ eventModalMode === 'add' ? '保存' : '保存' }}</button>
          <button class="btn btn-outline" type="button" @click="closeEventModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showParticipationModal" @click.self="closeParticipationModal">
      <section class="event-modal">
        <header class="event-modal-head">
          <h3>确认参赛单位</h3>
          <button type="button" class="modal-close" @click="closeParticipationModal">×</button>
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
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.query-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 12px; background: rgba(248, 250, 252, 0.75); padding: 1rem; }
.event-query .event-query-grid { display: grid; grid-template-columns: 1fr auto; gap: 0.85rem; align-items: end; }
.event-query .event-query-grid label { max-width: 430px; display: grid; gap: 0.35rem; }
.event-query .event-query-grid span { font-size: 0.9rem; color: #374151; }
.event-query .event-query-grid input { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; background: #fff; padding: 0 0.72rem; }
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.event-actions-row { justify-content: space-between; gap: 0.8rem; }
.event-actions-left, .event-actions-right { display: inline-flex; gap: 0.55rem; flex-wrap: wrap; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.event-table { min-width: 1320px; }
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
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: 60; padding: 1rem; }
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
.hidden-file-input { display: none; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }
.roomy-actions { padding: 0.8rem 1.2rem 1.2rem; }
.required::before { content: '*'; color: #dc2626; margin-right: 4px; }

@media (max-width: 1280px) { .event-query .event-query-grid { grid-template-columns: 1fr; } .event-actions-row { flex-direction: column; align-items: flex-start; } }
@media (max-width: 700px) { .pager { flex-direction: column; align-items: flex-start; } .event-form-grid.two-col, .event-form-grid.three-col, .image-upload-section { grid-template-columns: 1fr; } }
</style>
