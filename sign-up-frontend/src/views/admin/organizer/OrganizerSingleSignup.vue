<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { getBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { buildSingleSignupStats } from '../../../composables/useSingleSignupStats'
import { signupDetailApi, signupApi, eventApi, unitApi, athleteApi, contestGroupApi, contestApi } from '../../../utils/api'

const { showToast } = useToast()
const { currentUser } = useAuth()

const loading = ref(false)
const singleSignups = ref([])
const eventList = ref([])
const unitList = ref([])
const athleteList = ref([])
const contestList = ref([])
const contestGroupList = ref([])

const singleSignupFilter = reactive({
  eventName: '',
  unitName: '',
  matchType: '',
  gender: ''
})
const singleSignupPageSize = ref(20)
const singleSignupCurrentPage = ref(1)
const checkedSingleSignupIds = ref([])

const showSingleSignupModal = ref(false)
const singleSignupModalMode = ref('add')
const singleSignupForm = reactive({
  id: '',
  signupId: '',
  eventId: '',
  eventName: '',
  unitId: '',
  unitName: '',
  athleteId: '',
  athleteName: '',
  contestId: '',
  contestName: '',
  contestGroupId: '',
  contestGroupName: '',
  levelName: '',
  item: '',
  gender: ''
})

onMounted(async () => {
  await Promise.all([
    loadEvents(),
    loadUnits(),
    loadAthletes(),
    loadContests(),
    loadContestGroups()
  ])
  await loadSingleSignupsFromBackend()
  applySelectedEventFilter()
})

async function loadEvents() {
  try {
    const res = await eventApi.getMyEvents()
    const allEvents = res.data || []
    // 只显示 organizerId 为当前 organizer 且 auditStatus 为 approved 的赛事
    eventList.value = allEvents.filter(e => e.auditStatus === 'approved')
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

async function loadAthletes() {
  try {
    const res = await athleteApi.getList()
    athleteList.value = res.data || []
  } catch (error) {
    console.error('加载运动员列表失败:', error)
  }
}

async function loadContestGroups() {
  try {
    const res = await contestGroupApi.getList()
    contestGroupList.value = res.data || []
  } catch (error) {
    console.error('加载组别列表失败:', error)
  }
}

async function loadContests() {
  try {
    const res = await contestApi.getList()
    contestList.value = res.data || []
  } catch (error) {
    console.error('加载竞技项目列表失败:', error)
  }
}

async function loadSingleSignupsFromBackend() {
  loading.value = true
  try {
    const res = await signupDetailApi.getFullList()
    const backendSignups = res.data || []

    const eventMap = new Map()
    eventList.value.forEach(e => eventMap.set(e.id, e.name))

    const unitMap = new Map()
    unitList.value.forEach(u => unitMap.set(u.id, u.name))

    const athleteMap = new Map()
    athleteList.value.forEach(a => athleteMap.set(a.id, a))

    const groupMap = new Map()
    contestGroupList.value.forEach(g => groupMap.set(g.id, g))

    const contestMap = new Map()
    contestList.value.forEach(c => contestMap.set(c.id, c))

    // 获取该 organizer 的已审核通过的赛事 ID 集合
    const myEventIds = new Set(eventList.value.map(e => e.id))

    const formattedSignups = backendSignups.map(signup => {
      const athlete = athleteMap.get(signup.athleteId) || {}
      const contestGroup = groupMap.get(signup.contestGroupId) || {}
      const contest = contestMap.get(contestGroup.contestId) || {}

      return {
        id: signup.id?.toString() || '',
        signupId: signup.signupId?.toString() || '',
        eventId: signup.eventId,
        eventName: eventMap.get(signup.eventId) || signup.eventName || '未知赛事',
        unitId: signup.unitId,
        unit: unitMap.get(signup.unitId) || signup.unitName || '未知单位',
        athleteId: signup.athleteId,
        signupType: signup.signupType || 'individual',
        participantName: signup.participantName || '',
        members: signup.members || [],
        athlete: signup.participantName || athlete.name || signup.athleteName || '未知运动员',
        gender: signup.signupType === 'team' ? '团队' : (signup.signupType === 'mixed' ? '混双' : (athlete.gender || signup.athleteGender || '')),
        athleteNumber: signup.participantNumber || signup.athleteNumber || '',
        memberNames: (signup.members || []).map(member => member.name).filter(Boolean).join('、'),
        contestGroupId: signup.contestGroupId,
        contestGroupName: contestGroup.name || signup.contestGroupName || '未知组别',
        matchType: signup.matchTypeName || contest.name || '竞技',
        levelName: signup.levelRange || signup.item || '无级别',
        item: signup.item || '',
        status: signup.status || 'pending',
        createdAt: signup.createdAt ? new Date(signup.createdAt).toLocaleString('zh-CN') : ''
      }
    })

    // 只显示属于该 organizer 的赛事的报名
    singleSignups.value = formattedSignups.filter(s => myEventIds.has(s.eventId))
  } catch (error) {
    console.error('加载参赛报名列表失败:', error)
    showToast('加载参赛数据失败', 'error')
  } finally {
    loading.value = false
  }
}

const eventOptions = computed(() => eventList.value.map(e => e.name))
const contestOptions = computed(() => {
  if (!singleSignupForm.eventId) return []
  return contestList.value.filter(c => c.eventId === singleSignupForm.eventId).map(c => c.name)
})
const contestGroupOptions = computed(() => {
  if (!singleSignupForm.contestId) return []
  return contestGroupList.value.filter(g => g.contestId === singleSignupForm.contestId).map(g => g.name)
})
const genderOptions = ['男', '女']
const levelOptions = computed(() => {
  if (!singleSignupForm.contestGroupId || !singleSignupForm.gender) return []

  const group = contestGroupList.value.find(g => g.id === singleSignupForm.contestGroupId)
  if (!group) return []

  const items = singleSignupForm.gender === '男' ? group.maleItems : group.femaleItems
  if (!items) return []

  return items.split(',').filter(item => item.trim()).map(item => item.trim())
})

const filteredAthleteList = computed(() => {
  if (!singleSignupForm.gender) return athleteList.value
  return athleteList.value.filter(a => a.gender === singleSignupForm.gender)
})

const filteredSingleSignups = computed(() => {
  const eventName = singleSignupFilter.eventName.trim().toLowerCase()
  const unitName = singleSignupFilter.unitName.trim().toLowerCase()
  const matchType = singleSignupFilter.matchType.trim().toLowerCase()
  const gender = singleSignupFilter.gender.trim().toLowerCase()

  return singleSignups.value.filter((item) => {
    if (item.status !== 'approved') return false
    const eventMatched = !eventName || (item.eventName && item.eventName.toLowerCase().includes(eventName))
    const unitMatched = !unitName || (item.unit && item.unit.toLowerCase().includes(unitName))
    const matchTypeMatched = !matchType || (item.matchType && item.matchType.toLowerCase().includes(matchType))
    const genderMatched = !gender || (item.gender && item.gender.toLowerCase().includes(gender))
    return eventMatched && unitMatched && matchTypeMatched && genderMatched
  })
})

const singleSignupStats = computed(() => buildSingleSignupStats(filteredSingleSignups.value))
const singleSignupTotal = computed(() => filteredSingleSignups.value.length)
const singleSignupTotalPages = computed(() => Math.max(1, Math.ceil(singleSignupTotal.value / singleSignupPageSize.value)))
const pagedSingleSignups = computed(() => {
  const start = (singleSignupCurrentPage.value - 1) * singleSignupPageSize.value
  return filteredSingleSignups.value.slice(start, start + singleSignupPageSize.value)
})
const allSingleSignupsChecked = computed(() => {
  if (pagedSingleSignups.value.length === 0) return false
  return pagedSingleSignups.value.every((item) => checkedSingleSignupIds.value.includes(item.id))
})

function querySingleSignups() {
  singleSignupCurrentPage.value = 1
  checkedSingleSignupIds.value = []
}

function applySelectedEventFilter() {
  const selected = getBackofficeSelectedEvent(currentUser.value)
  if (!selected) return
  const event = eventList.value.find((item) => Number(item.id) === Number(selected.id))
    || eventList.value.find((item) => item.name === selected.name)
  if (!event) return
  singleSignupFilter.eventName = event.name
  querySingleSignups()
}

function resetSingleSignups() {
  singleSignupFilter.eventName = ''
  singleSignupFilter.unitName = ''
  singleSignupFilter.matchType = ''
  singleSignupFilter.gender = ''
  singleSignupCurrentPage.value = 1
  checkedSingleSignupIds.value = []
}

function toggleCheckAllSingleSignups() {
  const ids = pagedSingleSignups.value.map((item) => item.id)
  if (allSingleSignupsChecked.value) {
    checkedSingleSignupIds.value = checkedSingleSignupIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedSingleSignupIds.value = [...new Set([...checkedSingleSignupIds.value, ...ids])]
}

function toggleCheckOneSingleSignup(id) {
  if (checkedSingleSignupIds.value.includes(id)) {
    checkedSingleSignupIds.value = checkedSingleSignupIds.value.filter((item) => item !== id)
    return
  }
  checkedSingleSignupIds.value = [...checkedSingleSignupIds.value, id]
}

function toSingleSignupPage(page) {
  if (page < 1 || page > singleSignupTotalPages.value) return
  singleSignupCurrentPage.value = page
}

function onSingleSignupPageSizeChange() {
  singleSignupCurrentPage.value = 1
}

function addSingleSignup() {
  singleSignupModalMode.value = 'add'
  singleSignupForm.id = ''
  singleSignupForm.signupId = ''
  singleSignupForm.eventId = ''
  singleSignupForm.eventName = ''
  singleSignupForm.unitId = ''
  singleSignupForm.unitName = ''
  singleSignupForm.athleteId = ''
  singleSignupForm.athleteName = ''
  singleSignupForm.contestId = ''
  singleSignupForm.contestName = ''
  singleSignupForm.contestGroupId = ''
  singleSignupForm.contestGroupName = ''
  singleSignupForm.levelName = ''
  singleSignupForm.item = ''
  singleSignupForm.gender = ''
  showSingleSignupModal.value = true
}

function onEventChange() {
  const event = eventList.value.find(e => e.name === singleSignupForm.eventName)
  if (event) {
    singleSignupForm.eventId = event.id
  } else {
    singleSignupForm.eventId = ''
  }
  singleSignupForm.contestId = ''
  singleSignupForm.contestName = ''
  singleSignupForm.contestGroupId = ''
  singleSignupForm.contestGroupName = ''
}

function onContestChange() {
  const contest = contestList.value.find(c => c.name === singleSignupForm.contestName && c.eventId === singleSignupForm.eventId)
  if (contest) {
    singleSignupForm.contestId = contest.id
  } else {
    singleSignupForm.contestId = ''
  }
  singleSignupForm.contestGroupId = ''
  singleSignupForm.contestGroupName = ''
}

function onContestGroupChange() {
  const group = contestGroupList.value.find(g => g.name === singleSignupForm.contestGroupName && g.contestId === singleSignupForm.contestId)
  if (group) {
    singleSignupForm.contestGroupId = group.id
  }
}

function onAthleteChange() {
  const athlete = athleteList.value.find(a => a.name === singleSignupForm.athleteName)
  if (athlete) {
    singleSignupForm.athleteId = athlete.id
    singleSignupForm.gender = athlete.gender || ''
  } else {
    singleSignupForm.athleteId = ''
  }
}

function exportSingleSignupInfo() {
  showToast('导出信息功能已触发', 'success')
}

async function deleteSingleSignups() {
  if (!checkedSingleSignupIds.value.length) {
    showToast('请先勾选数据', 'error')
    return
  }

  if (!confirm(`确定要删除选中的 ${checkedSingleSignupIds.value.length} 条参赛记录吗？`)) return

  loading.value = true
  try {
    await signupDetailApi.deleteBatch(checkedSingleSignupIds.value.map(id => parseInt(id)))
    const newList = singleSignups.value.filter((item) => !checkedSingleSignupIds.value.includes(item.id))
    singleSignups.value = newList
    checkedSingleSignupIds.value = []
    singleSignupCurrentPage.value = 1
    showToast('删除成功', 'success')
  } catch (error) {
    showToast(error.message || '删除失败', 'error')
  } finally {
    loading.value = false
  }
}

function editSingleSignup(item) {
  if (item.signupType !== 'individual') {
    showToast('团队和混双报名请在赛事报名流程中编辑', 'warning')
    return
  }
  singleSignupModalMode.value = 'edit'
  singleSignupForm.id = item.id
  singleSignupForm.signupId = item.signupId
  singleSignupForm.eventId = item.eventId
  singleSignupForm.eventName = item.eventName
  singleSignupForm.unitId = item.unitId
  singleSignupForm.unitName = item.unit
  singleSignupForm.athleteId = item.athleteId
  singleSignupForm.athleteName = item.athlete
  singleSignupForm.gender = item.gender

  const group = contestGroupList.value.find(g => g.id === item.contestGroupId)
  if (group) {
    singleSignupForm.contestGroupId = group.id
    singleSignupForm.contestGroupName = group.name
    singleSignupForm.contestId = group.contestId

    const contest = contestList.value.find(c => c.id === group.contestId)
    singleSignupForm.contestName = contest ? contest.name : ''
  }

  singleSignupForm.levelName = item.levelName
  singleSignupForm.item = item.item
  showSingleSignupModal.value = true
}

function closeSingleSignupModal() {
  showSingleSignupModal.value = false
}

async function submitSingleSignupForm() {
  if (!singleSignupForm.eventName || !singleSignupForm.athleteName || !singleSignupForm.contestGroupName) {
    showToast('请填写完整信息', 'error')
    return
  }

  loading.value = true
  try {
    const event = eventList.value.find(e => e.name === singleSignupForm.eventName)
    const athlete = athleteList.value.find(a => a.name === singleSignupForm.athleteName)
    const contestGroup = contestGroupList.value.find(g => g.name === singleSignupForm.contestGroupName && g.contestId === singleSignupForm.contestId)

    if (!event || !athlete || !contestGroup) {
      showToast('请选择有效的信息', 'error')
      loading.value = false
      return
    }

    if (singleSignupModalMode.value === 'add') {
      let signup = null
      const existingSignups = await signupApi.getByUnitId(athlete.unitId)
      signup = existingSignups.data?.find(s => s.eventId === event.id)

      if (!signup) {
        const newSignup = {
          eventId: event.id,
          unitId: athlete.unitId,
          userId: 1,
          status: 'pending'
        }
        const createResult = await signupApi.create(newSignup)
        const newSignupId = createResult.data?.id
        if (!newSignupId) {
          showToast('创建报名记录失败', 'error')
          loading.value = false
          return
        }
        signup = { id: newSignupId }
      }

      const detailData = {
        signupId: signup.id,
        athleteId: athlete.id,
        contestGroupId: contestGroup.id,
        item: singleSignupForm.levelName || singleSignupForm.item || contestGroup.name
      }

      await signupDetailApi.create(detailData)
      showToast('添加成功', 'success')
    } else {
      const detailData = {
        id: parseInt(singleSignupForm.id),
        signupId: parseInt(singleSignupForm.signupId),
        athleteId: athlete.id,
        contestGroupId: contestGroup.id,
        item: singleSignupForm.item || contestGroup.name
      }
      await signupDetailApi.update(detailData)
      showToast('保存成功', 'success')
    }

    showSingleSignupModal.value = false
    await loadSingleSignupsFromBackend()
  } catch (error) {
    showToast(error.message || '操作失败', 'error')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">报名管理</p>
    <h1>参赛报名</h1>

    <section class="single-signup-summary">
      <div class="summary-card primary"><span>参赛项目</span><strong>{{ singleSignupStats.totalItems }}</strong></div>
      <div class="summary-card success"><span>参赛单位</span><strong>{{ singleSignupStats.unitCount }}</strong></div>
      <div class="summary-card info"><span>参赛人/队伍</span><strong>{{ singleSignupStats.participantCount }}</strong></div>
      <div class="summary-card"><span>个人报名</span><strong>{{ singleSignupStats.individualCount }}</strong></div>
      <div class="summary-card warning"><span>团队/混双</span><strong>{{ singleSignupStats.teamMixedCount }}</strong></div>
    </section>

    <section class="query-block single-signup-query">
      <div class="single-signup-query-grid">
        <label>
          <span>比赛名称</span>
          <input v-model="singleSignupFilter.eventName" type="text" placeholder="请输入比赛名称" />
        </label>
        <label>
          <span>所属单位</span>
          <input v-model="singleSignupFilter.unitName" type="text" placeholder="请输入单位名称" />
        </label>
        <label>
          <span>竞赛类型</span>
          <select v-model="singleSignupFilter.matchType">
            <option value="">全部</option>
            <option v-for="contest in contestList" :key="contest.id" :value="contest.name">{{ contest.name }}</option>
          </select>
        </label>
        <label>
          <span>性别</span>
          <select v-model="singleSignupFilter.gender">
            <option value="">全部</option>
            <option v-for="name in genderOptions" :key="name" :value="name">{{ name }}</option>
          </select>
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="querySingleSignups">查询</button>
          <button class="btn btn-muted" type="button" @click="resetSingleSignups">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split single-signup-actions">
        <button class="btn btn-primary" type="button" @click="addSingleSignup">添加</button>
        <button class="btn btn-green" type="button" @click="exportSingleSignupInfo">导出信息</button>
        <button class="btn btn-danger" type="button" @click="deleteSingleSignups">删除</button>
      </div>

      <div class="table-wrap">
        <table class="data-table single-signup-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allSingleSignupsChecked" @change="toggleCheckAllSingleSignups" /></th>
              <th>比赛名称</th>
              <th>比赛类型</th>
              <th>组别</th>
              <th>级别</th>
              <th>所属单位</th>
              <th>报名类型</th>
              <th>性别</th>
              <th>运动员号码</th>
              <th>参赛人/队伍</th>
              <th>成员</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedSingleSignups" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedSingleSignupIds.includes(item.id)" @change="toggleCheckOneSingleSignup(item.id)" /></td>
              <td>{{ item.eventName }}</td>
              <td>{{ item.matchType }}</td>
              <td>{{ item.contestGroupName }}</td>
              <td>{{ item.levelName }}</td>
              <td>{{ item.unit }}</td>
              <td>{{ item.signupType === 'team' ? '团队' : (item.signupType === 'mixed' ? '混双' : '个人') }}</td>
              <td>{{ item.gender }}</td>
              <td>{{ item.athleteNumber }}</td>
              <td>{{ item.athlete }}</td>
              <td>{{ item.memberNames }}</td>
              <td class="op-col"><button class="text-op" type="button" @click="editSingleSignup(item)">编辑</button></td>
            </tr>
            <tr v-if="pagedSingleSignups.length === 0"><td colspan="12" class="empty-cell">暂无匹配数据</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="singleSignupPageSize" @change="onSingleSignupPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ singleSignupTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toSingleSignupPage(singleSignupCurrentPage - 1)">‹</button>
          <span class="page-no">{{ singleSignupCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toSingleSignupPage(singleSignupCurrentPage + 1)">›</button>
          <span>/ {{ singleSignupTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showSingleSignupModal" @click.self="closeSingleSignupModal">
      <section class="single-op-modal">
        <header class="single-op-head">
          <h3>参赛报名_操作页</h3>
          <button type="button" class="modal-close" @click="closeSingleSignupModal">×</button>
        </header>

        <div class="single-op-body">
          <label class="full-row">
            <span><i>*</i>比赛名称</span>
            <select v-model="singleSignupForm.eventName" @change="onEventChange">
              <option value="">请选择</option>
              <option v-for="name in eventOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label class="full-row">
            <span><i>*</i>竞赛类型</span>
            <select v-model="singleSignupForm.contestName" @change="onContestChange" :disabled="!singleSignupForm.eventId">
              <option value="">请选择</option>
              <option v-for="name in contestOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label class="full-row">
            <span><i>*</i>组别名称</span>
            <select v-model="singleSignupForm.contestGroupName" @change="onContestGroupChange" :disabled="!singleSignupForm.contestId">
              <option value="">请选择</option>
              <option v-for="name in contestGroupOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label>
            <span>性别</span>
            <select v-model="singleSignupForm.gender">
              <option value="">请选择</option>
              <option v-for="name in genderOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label>
            <span><i>*</i>级别</span>
            <select v-model="singleSignupForm.levelName" :disabled="!singleSignupForm.gender || !singleSignupForm.contestGroupId">
              <option value="">请选择</option>
              <option v-for="name in levelOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label>
            <span><i>*</i>运动员</span>
            <select v-model="singleSignupForm.athleteName" @change="onAthleteChange">
              <option value="">请选择</option>
              <option v-for="athlete in filteredAthleteList" :key="athlete.id" :value="athlete.name">{{ athlete.name }}</option>
            </select>
          </label>
        </div>

        <div class="modal-actions roomy-actions">
          <button class="btn btn-primary" type="button" @click="submitSingleSignupForm">保存</button>
          <button class="btn btn-outline" type="button" @click="closeSingleSignupModal">取消</button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.single-signup-summary { margin-top: 1rem; display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 0.75rem; }
.summary-card { border: 1px solid #e5e7eb; background: #fff; border-radius: 8px; padding: 0.75rem; display: grid; gap: 0.35rem; }
.summary-card span { color: #64748b; font-size: 0.86rem; }
.summary-card strong { color: #0f172a; font-size: 1.38rem; line-height: 1.15; }
.summary-card.primary strong { color: #2563eb; }
.summary-card.success strong { color: #166534; }
.summary-card.info strong { color: #0369a1; }
.summary-card.warning strong { color: #c2410c; }
.query-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 12px; background: rgba(248, 250, 252, 0.75); padding: 1rem; }
.single-signup-query .single-signup-query-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)) auto; gap: 0.85rem; align-items: end; }
.single-signup-query .single-signup-query-grid label { display: grid; gap: 0.35rem; }
.single-signup-query .single-signup-query-grid span { font-size: 0.9rem; color: #374151; }
.single-signup-query .single-signup-query-grid input,
.single-signup-query .single-signup-query-grid select {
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
.single-signup-actions { gap: 0.55rem; flex-wrap: wrap; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.single-signup-table { min-width: 1240px; }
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
.single-op-modal { width: min(860px, 100%); background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; max-height: calc(100vh - 2rem); overflow: auto; }
.single-op-head { display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.single-op-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.single-op-body { padding: 1.2rem; display: grid; grid-template-columns: 1fr 1fr; gap: 1rem 1.2rem; }
.single-op-body label { display: grid; gap: 0.35rem; }
.single-op-body label.full-row { grid-column: 1 / -1; }
.single-op-body span { color: #111827; font-size: 0.95rem; font-weight: 500; }
.single-op-body span i { color: #ef4444; font-style: normal; margin-right: 4px; }
.single-op-body input,
.single-op-body select {
  height: 44px;
  border: 1px solid #d1d5db;
  border-radius: 6px;
  padding: 0 0.75rem;
  background: #fff;
  font-size: 1rem;
  font: inherit;
}
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }
.roomy-actions { padding: 0.8rem 1.2rem 1.2rem; }
@media (max-width: 1280px) { .single-signup-summary { grid-template-columns: repeat(3, minmax(0, 1fr)); } .single-signup-query .single-signup-query-grid { grid-template-columns: 1fr 1fr; } .query-actions.vertical { flex-direction: row; justify-content: flex-end; min-width: 0; } .query-actions.vertical .btn { min-width: 96px; } .single-op-body { grid-template-columns: 1fr; } }
@media (max-width: 900px) { .single-signup-summary { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 700px) { .pager { flex-direction: column; align-items: flex-start; } }
</style>
