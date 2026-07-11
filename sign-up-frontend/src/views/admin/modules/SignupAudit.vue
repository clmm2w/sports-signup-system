<script setup>
import { computed, reactive, ref, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { useBadgeExport } from '../../../composables/useBadgeExport'
import { getBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { signupApi, signupCoachApi, signupDetailApi, eventApi, unitApi, coachApi, athleteApi, contestGroupApi } from '../../../utils/api'

const { showToast } = useToast()
const { currentUser } = useAuth()
const { exportBadges } = useBadgeExport()
const route = useRoute()
const router = useRouter()

const loading = ref(false)
const signups = ref([])
const eventList = ref([])
const unitList = ref([])
const adminSignupContestGroups = ref([])

const signupFilter = reactive({
  eventName: '',
  unitName: '',
  status: ''
})

const signupPageSize = ref(20)
const signupCurrentPage = ref(1)
const checkedSignupIds = ref([])

const showAuditModal = ref(false)
const currentSignup = ref(null)
const auditComment = ref('')
const showDetailModal = ref(false)
const detailData = ref({
  coaches: [],
  athletes: []
})

onMounted(async () => {
  await Promise.all([
    loadEvents(),
    loadUnits(),
    loadContestGroups()
  ])
  await loadSignups()
  applyRouteFilters()
})

watch(() => [route.query.status, route.query.eventId], () => {
  applyRouteFilters()
})

async function loadContestGroups() {
  try {
    const res = await contestGroupApi.getList()
    adminSignupContestGroups.value = res.data || []
  } catch (error) {
    console.error('加载组别列表失败:', error)
  }
}

async function loadEvents() {
  try {
    const res = await eventApi.getList()
    console.log('赛事列表响应:', res)
    eventList.value = res.data || []
    console.log('赛事列表:', eventList.value)
  } catch (error) {
    console.error('加载赛事列表失败:', error)
  }
}

async function loadUnits() {
  try {
    const res = await unitApi.getList()
    console.log('单位列表响应:', res)
    unitList.value = res.data || []
    console.log('单位列表:', unitList.value)
  } catch (error) {
    console.error('加载单位列表失败:', error)
  }
}

async function loadSignups() {
  loading.value = true
  try {
    const res = await signupApi.getList()
    console.log('报名列表响应:', res)
    const backendSignups = res.data || []
    console.log('原始报名列表:', backendSignups)

    const eventMap = new Map()
    eventList.value.forEach(e => {
      console.log('添加赛事到 map:', e.id, '->', e.name)
      eventMap.set(e.id, e.name)
    })

    const unitMap = new Map()
    unitList.value.forEach(u => {
      console.log('添加单位到 map:', u.id, '->', u.name)
      unitMap.set(u.id, u.name)
    })

    const formattedSignups = backendSignups.map(signup => {
      console.log('处理报名:', signup)
      return {
        id: signup.id?.toString() || '',
        eventId: signup.eventId,
        eventName: eventMap.get(signup.eventId) || '未知赛事',
        unitId: signup.unitId,
        unitName: unitMap.get(signup.unitId) || '未知单位',
        userId: signup.userId,
        status: signup.status || 'pending',
        createdAt: signup.createdAt ? new Date(signup.createdAt).toLocaleString('zh-CN') : ''
      }
    })

    console.log('格式化后的报名列表:', formattedSignups)
    signups.value = formattedSignups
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

const allSignupsChecked = computed(() => {
  if (pagedSignups.value.length === 0) return false
  return pagedSignups.value.every((item) => checkedSignupIds.value.includes(item.id))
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
  signupFilter.status = ['pending', 'approved', 'rejected'].includes(status) ? status : ''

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

function toggleCheckAllSignups() {
  const ids = pagedSignups.value.map((item) => item.id)
  if (allSignupsChecked.value) {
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

function viewSignupDetail(item) {
  currentSignup.value = item
  auditComment.value = ''
  showAuditModal.value = true
}

function closeAuditModal() {
  showAuditModal.value = false
  currentSignup.value = null
  auditComment.value = ''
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

    await signupApi.audit(parseInt(currentSignup.value.id), 'approved')
    const index = signups.value.findIndex(item => item.id === currentSignup.value.id)
    if (index > -1) {
      signups.value[index].status = 'approved'
    }
    showToast('审核通过', 'success')
    closeAuditModal()
  } catch (error) {
    showToast(error.message || '审核失败', 'error')
  } finally {
    loading.value = false
  }
}

async function rejectSignup() {
  if (!currentSignup.value) return

  loading.value = true
  try {
    await signupApi.audit(parseInt(currentSignup.value.id), 'rejected')
    const index = signups.value.findIndex(item => item.id === currentSignup.value.id)
    if (index > -1) {
      signups.value[index].status = 'rejected'
    }
    showToast('已驳回', 'success')
    closeAuditModal()
  } catch (error) {
    showToast(error.message || '驳回失败', 'error')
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

    await signupApi.approveBatch(checkedSignupIds.value.map(id => parseInt(id)))
    signups.value.forEach(item => {
      if (checkedSignupIds.value.includes(item.id)) {
        item.status = 'approved'
      }
    })
    checkedSignupIds.value = []
    signupCurrentPage.value = 1
    showToast('批量审核通过成功', 'success')
  } catch (error) {
    showToast(error.message || '批量审核失败', 'error')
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
    await signupApi.rejectBatch(checkedSignupIds.value.map(id => parseInt(id)))
    signups.value.forEach(item => {
      if (checkedSignupIds.value.includes(item.id)) {
        item.status = 'rejected'
      }
    })
    checkedSignupIds.value = []
    signupCurrentPage.value = 1
    showToast('批量驳回成功', 'success')
  } catch (error) {
    showToast(error.message || '批量驳回失败', 'error')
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
    default:
      return '待审核'
  }
}

async function viewFullDetail(item) {
  currentSignup.value = item
  loading.value = true
  try {
    const [coachRes, fullInfoRes] = await Promise.all([
      signupCoachApi.getBySignupId(parseInt(item.id)),
      signupApi.getFullInfoByEventId(item.eventId)
    ])
    
    const coaches = coachRes.data || []
    const fullInfo = fullInfoRes.data || []
    const currentSignupInfo = fullInfo.find(s => s.id === parseInt(item.id))
    
    const coachMap = new Map()
    const coachList = []
    try {
      const allCoaches = await coachApi.getList()
      allCoaches.data?.forEach(c => coachMap.set(c.id, c))
    } catch (e) {
      console.error('加载教练列表失败', e)
    }
    
    coaches.forEach(sc => {
      const coach = coachMap.get(sc.coachId)
      coachList.push({
        id: sc.id,
        coachId: sc.coachId,
        name: coach?.name || '未知',
        role: coach?.role || '未知',
        idCard: coach?.idNumber || '未知',
        phone: coach?.phone || '未知'
      })
    })
    
    const athleteList = []
    if (currentSignupInfo && currentSignupInfo.athletes) {
      currentSignupInfo.athletes.forEach((athlete, index) => {
        athleteList.push({
          id: athlete.participantId || athlete.id || index,
          athleteId: athlete.id,
          signupType: athlete.signupType || 'individual',
          name: athlete.participantName || athlete.name || '未知',
          members: athlete.members || [],
          memberNames: (athlete.members || []).map(member => member.name).filter(Boolean).join('、'),
          idCard: athlete.idCard || '未知',
          gender: athlete.signupType === 'team' ? '团队' : (athlete.signupType === 'mixed' ? '混双' : (athlete.gender || '未知')),
          phone: athlete.phone || '未知',
          groupName: athlete.groupName || '未知',
          level: athlete.level || '未知',
          athleteNumber: athlete.participantNumber || athlete.athleteNumber || ''
        })
      })
    }
    
    detailData.value = {
      coaches: coachList,
      athletes: athleteList
    }
    showDetailModal.value = true
  } catch (error) {
    console.error('加载详情失败:', error)
    showToast('加载详情失败', 'error')
  } finally {
    loading.value = false
  }
}

function closeDetailModal() {
  showDetailModal.value = false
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
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">报名管理</p>
    <h1>报名审核</h1>
    <p class="role-note">正式报名日常由编排方按负责赛事审核；管理员可查看并处理全部赛事报名。</p>

    <section class="query-block signup-audit-query">
      <div class="signup-audit-query-grid">
        <label>
          <span>比赛名称</span>
          <input v-model="signupFilter.eventName" type="text" placeholder="请输入比赛名称" />
        </label>
        <label>
          <span>单位名称</span>
          <input v-model="signupFilter.unitName" type="text" placeholder="请输入单位名称" />
        </label>
        <label>
          <span>审核状态</span>
          <select v-model="signupFilter.status">
            <option value="">全部</option>
            <option value="pending">待审核</option>
            <option value="approved">已通过</option>
            <option value="rejected">已驳回</option>
          </select>
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="querySignups">查询</button>
          <button class="btn btn-muted" type="button" @click="resetSignups">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split signup-audit-actions">
        <button class="btn btn-primary" type="button" @click="batchApprove">批量通过</button>
        <button class="btn btn-danger" type="button" @click="batchReject">批量驳回</button>
        <button class="btn btn-green" type="button" @click="exportSelectedBadges">导出所选名牌</button>
      </div>

      <div class="table-wrap">
        <table class="data-table signup-audit-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allSignupsChecked" @change="toggleCheckAllSignups" /></th>
              <th>比赛名称</th>
              <th>报名单位</th>
              <th>审核状态</th>
              <th>报名时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedSignups" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedSignupIds.includes(item.id)" @change="toggleCheckOneSignup(item.id)" /></td>
              <td>{{ item.eventName }}</td>
              <td>{{ item.unitName }}</td>
              <td>
                <span :class="{
                  'status-tag pending': item.status === 'pending',
                  'status-tag pass': item.status === 'approved',
                  'status-tag reject': item.status === 'rejected'
                }">{{ statusLabel(item.status) }}</span>
              </td>
              <td>{{ item.createdAt }}</td>
              <td class="op-col">
                <button class="text-op" type="button" @click="viewFullDetail(item)">查看详情</button>
                <button v-if="item.status === 'approved'" class="text-op" type="button" @click="exportSignupBadges(item)">导出名牌</button>
                <button class="text-op" type="button" @click="viewSignupDetail(item)">审核</button>
              </td>
            </tr>
            <tr v-if="pagedSignups.length === 0"><td colspan="6" class="empty-cell">暂无匹配数据</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="signupPageSize" @change="onSignupPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ signupTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toSignupPage(signupCurrentPage - 1)">‹</button>
          <span class="page-no">{{ signupCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toSignupPage(signupCurrentPage + 1)">›</button>
          <span>/ {{ signupTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showAuditModal" @click.self="closeAuditModal">
      <section class="single-op-modal">
        <header class="single-op-head">
          <h3>报名审核详情</h3>
          <button type="button" class="modal-close" @click="closeAuditModal">×</button>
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
                'status-tag reject': currentSignup?.status === 'rejected'
              }">{{ statusLabel(currentSignup?.status) }}</span>
            </div>
            <div class="audit-info-item">
              <span class="audit-info-label">报名时间</span>
              <span class="audit-info-value">{{ currentSignup?.createdAt }}</span>
            </div>
          </div>
        </div>

        <div class="modal-actions roomy-actions">
          <button class="btn btn-green" type="button" @click="approveSignup">审核通过</button>
          <button class="btn btn-danger" type="button" @click="rejectSignup">驳回</button>
          <button class="btn btn-outline" type="button" @click="closeAuditModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showDetailModal" @click.self="closeDetailModal">
      <section class="detail-modal">
        <header class="detail-head">
          <h3>报名详情</h3>
          <button type="button" class="modal-close" @click="closeDetailModal">×</button>
        </header>

        <div class="detail-body">
          <div class="detail-summary">
            <div class="summary-item">
              <span class="summary-label">比赛名称</span>
              <span class="summary-value">{{ currentSignup?.eventName }}</span>
            </div>
            <div class="summary-item">
              <span class="summary-label">报名单位</span>
              <span class="summary-value">{{ currentSignup?.unitName }}</span>
            </div>
            <div class="summary-item">
              <span class="summary-label">审核状态</span>
              <span :class="{
                'status-tag pending': currentSignup?.status === 'pending',
                'status-tag pass': currentSignup?.status === 'approved',
                'status-tag reject': currentSignup?.status === 'rejected'
              }">{{ statusLabel(currentSignup?.status) }}</span>
            </div>
            <div class="summary-item">
              <span class="summary-label">报名时间</span>
              <span class="summary-value">{{ currentSignup?.createdAt }}</span>
            </div>
          </div>

          <div class="detail-section">
            <h4 class="section-title">教练/领队信息</h4>
            <div v-if="detailData.coaches.length === 0" class="empty-tip">暂无教练/领队信息</div>
            <div v-else class="detail-table-wrap">
              <table class="detail-table">
                <thead>
                  <tr>
                    <th>姓名</th>
                    <th>角色</th>
                    <th>身份证号</th>
                    <th>联系电话</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="coach in detailData.coaches" :key="coach.id">
                    <td>{{ coach.name }}</td>
                    <td>{{ coach.role }}</td>
                    <td>{{ coach.idCard }}</td>
                    <td>{{ coach.phone }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>

          <div class="detail-section">
            <h4 class="section-title">运动员信息</h4>
            <div v-if="detailData.athletes.length === 0" class="empty-tip">暂无运动员信息</div>
            <div v-else class="detail-table-wrap">
              <table class="detail-table">
                <thead>
                  <tr>
                    <th>姓名</th>
                    <th>报名类型</th>
                    <th>成员</th>
                    <th>性别</th>
                    <th>运动员号码</th>
                    <th>身份证号</th>
                    <th>联系电话</th>
                    <th>项目组别</th>
                    <th>级别</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="athlete in detailData.athletes" :key="athlete.id">
                    <td>{{ athlete.name }}</td>
                    <td>{{ athlete.signupType === 'team' ? '团队' : (athlete.signupType === 'mixed' ? '混双' : '个人') }}</td>
                    <td>{{ athlete.memberNames }}</td>
                    <td>{{ athlete.gender }}</td>
                    <td>{{ athlete.athleteNumber }}</td>
                    <td>{{ athlete.idCard }}</td>
                    <td>{{ athlete.phone }}</td>
                    <td>{{ athlete.groupName }}</td>
                    <td>{{ athlete.level }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>

        <div class="modal-actions roomy-actions">
          <button v-if="currentSignup?.status === 'approved'" class="btn btn-green" type="button" @click="exportCurrentSignupBadges">导出名牌</button>
          <button class="btn btn-outline" type="button" @click="closeDetailModal">关闭</button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.role-note { margin-top: 0.45rem; color: #64748b; font-size: 0.92rem; line-height: 1.55; }
.query-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 12px; background: rgba(248, 250, 252, 0.75); padding: 1rem; }
.signup-audit-query .signup-audit-query-grid { display: grid; grid-template-columns: 1fr 1fr 1fr auto; gap: 0.85rem; align-items: end; }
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
.table-head-actions.split { justify-content: flex-start; }
.signup-audit-actions { gap: 0.55rem; flex-wrap: wrap; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.signup-audit-table { min-width: 1000px; }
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
.btn-green { background: #16a34a; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: 60; padding: 1rem; }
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
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }
.roomy-actions { padding: 0.8rem 1.2rem 1.2rem; }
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
@media (max-width: 1280px) { .signup-audit-query .signup-audit-query-grid { grid-template-columns: 1fr 1fr; } .query-actions.vertical { flex-direction: row; justify-content: flex-end; min-width: 0; } .query-actions.vertical .btn { min-width: 96px; } }
@media (max-width: 700px) { .pager { flex-direction: column; align-items: flex-start; } .detail-summary { grid-template-columns: 1fr; } }
</style>
