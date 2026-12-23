<script setup>
import { useRouter } from 'vue-router'
const sportsRouter = useRouter()
import { computed, ref, onMounted } from 'vue'
import { Image as ImageIcon, MapPin } from '@lucide/vue'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { useSignupExport } from '../../../composables/useSignupExport'
import { useOrderBook } from '../../../composables/useOrderBook'
import { useBadgeExport } from '../../../composables/useBadgeExport'
import { useWeighInSheetExport } from '../../../composables/useWeighInSheetExport'
import { findBackofficeSelectedEvent, setBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { loadEventContestConfig, eventApi, contestGroupApi, contestGroupItemApi, contestApi, unitApi, coachApi, athleteApi, signupApi, signupDetailApi, signupCoachApi } from '../../../utils/api'
import TeamScoringEditor from '../../../components/TeamScoringEditor.vue'
import EventConfigEditor from '../../../components/EventConfigEditor.vue'
import EventRegulationPanel from '../../../components/EventRegulationPanel.vue'
import BuilderManualChecks from '../builder/BuilderManualChecks.vue'
import BadgeTemplatePanel from '../../../components/BadgeTemplatePanel.vue'
import { buildContestDisplayGroups, downloadEventConfigTemplate, loadProjectCatalog, parseEventConfigWorkbook } from '../../../utils/projectCatalog'
import { loadXlsx } from '../../../utils/xlsxLoader'
import { getThumbnailUrl } from '../../../utils/imageUrl'

const { showToast } = useToast()
const { currentUser } = useAuth()
const { exportSingleEvent, signupExporting, signupExportProgressLabel } = useSignupExport()
const { exportGeneratedOrderBook, orderBookExporting, orderBookExportProgressLabel } = useOrderBook()
const {
  exportBadges,
  downloadCurrentBadges,
  badgeExportTask,
  badgeExporting,
  badgeExportLabel,
} = useBadgeExport()
const { exportWeighInSheet, weighInSheetExporting, weighInSheetExportProgressLabel } = useWeighInSheetExport()

const loading = ref(false)
const adminEventList = ref([])
const adminEventSearch = ref('')
const adminEventSelectedId = ref(null)
const adminContestGroups = ref([])
const adminContestOpenKeys = ref(new Set())
const showOrderBookFormatModal = ref(false)
const showConfigEditor = ref(false)
const projectCatalog = ref([])

const adminEventOptions = computed(() => {
  const word = adminEventSearch.value.trim().toLowerCase()
  if (!word) return adminEventList.value
  return adminEventList.value.filter((item) => item.name.toLowerCase().includes(word))
})

const adminSelectedEvent = computed(() => {
  return adminEventList.value.find((item) => item.id === adminEventSelectedId.value) || adminEventList.value[0] || null
})

const isSportsMeet = computed(() => adminSelectedEvent.value?.registrationMode === 'SPORTS_MEET')

function openSportsMeet() {
  sportsRouter.push(`/admin/sports-meet/${adminEventSelectedId.value}`)
}

async function loadEvents() {
  loading.value = true
  try {
    projectCatalog.value = await loadProjectCatalog(contestApi)
    const res = await eventApi.getList()
    adminEventList.value = res.data || []
    if (adminEventList.value.length > 0) {
      const storedEvent = findBackofficeSelectedEvent(adminEventList.value, currentUser.value)
      adminEventSelectedId.value = storedEvent?.id || adminEventList.value[0].id
      setBackofficeSelectedEvent(adminSelectedEvent.value, currentUser.value)
      await loadContestGroups(adminEventSelectedId.value)
    }
  } catch (error) {
    console.error('加载赛事列表失败:', error)
    showToast('加载赛事列表失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadContestGroups(eventId) {
  if (adminEventList.value.find(e => Number(e.id) === Number(eventId))?.registrationMode === 'SPORTS_MEET') {
    adminContestGroups.value = []
    adminContestOpenKeys.value = new Set()
    return
  }
  try {
    const [contestRes, groupRes, itemRes] = await loadEventContestConfig(eventId)

    adminContestGroups.value = buildContestDisplayGroups(groupRes.data || [], contestRes.data || [], itemRes.data || [], { includeEmpty: true })
    if (adminContestGroups.value.length > 0) {
      adminContestOpenKeys.value = new Set(adminContestGroups.value.map((g) => g.key))
    }
  } catch (error) {
    console.error('加载组别列表失败:', error)
    showToast('加载组别列表失败: ' + (error.message || '未知错误'), 'error')
    adminContestGroups.value = []
  }
}

function getContestRowGridStyle(row, hasAction = false) {
  const columnCount = Math.max(row?.displayCells?.length || 1, 1)
  return {
    '--admin-contest-grid-template': `280px repeat(${columnCount}, minmax(0, 1fr))${hasAction ? ' 80px' : ''}`
  }
}

async function chooseAdminEvent() {
  if (adminEventSelectedId.value) {
    setBackofficeSelectedEvent(adminSelectedEvent.value, currentUser.value)
    await loadContestGroups(adminEventSelectedId.value)
  }
}

async function handleRegulationUpdated() {
  setBackofficeSelectedEvent(adminSelectedEvent.value, currentUser.value)
  await loadEvents()
}

async function searchAdminEvent() {
  if (!adminEventOptions.value.length) {
    showToast('未找到匹配赛事', 'error')
    return
  }
  adminEventSelectedId.value = adminEventOptions.value[0].id
  adminEventSearch.value = adminEventOptions.value[0].name
  setBackofficeSelectedEvent(adminEventOptions.value[0], currentUser.value)
  await loadContestGroups(adminEventSelectedId.value)
}

function isAdminContestOpen(key) {
  return adminContestOpenKeys.value.has(key)
}

function toggleAdminContest(key) {
  const next = new Set(adminContestOpenKeys.value)
  if (next.has(key)) next.delete(key)
  else next.add(key)
  adminContestOpenKeys.value = next
}

async function adminDownloadSignup() {
  await exportSingleEvent(
    adminEventSelectedId.value,
    adminSelectedEvent.value,
    (id, onDownloadProgress) => signupApi.getFullInfoByEventId(id, onDownloadProgress),
    showToast
  )
}

async function handleExportOrderBook() {
  if (!adminEventSelectedId.value) {
    showToast('请先选择赛事', 'error')
    return
  }
  showOrderBookFormatModal.value = true
}

function closeOrderBookFormatModal() {
  showOrderBookFormatModal.value = false
}

async function confirmExportOrderBook(format) {
  showOrderBookFormatModal.value = false
  await exportGeneratedOrderBook(adminEventSelectedId.value, showToast, format)
}

async function exportCurrentEventBadges(selection) {
  if (!adminEventSelectedId.value) {
    showToast('请先选择赛事', 'error')
    return
  }
  await exportBadges({ ...selection, eventId: adminEventSelectedId.value }, showToast)
}

function openBadgeTemplatePanel() {
  document.getElementById('badge-template-panel')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

async function exportCurrentWeighInSheet() {
  await exportWeighInSheet(adminEventSelectedId.value, adminSelectedEvent.value, showToast)
}

async function adminDownloadConfigTemplate() {
  const XLSX = await loadXlsx()
  downloadEventConfigTemplate(XLSX, projectCatalog.value.length ? projectCatalog.value : undefined)
  showToast('配置模板下载成功', 'success')
}

function openConfigEditor() {
  if (!adminEventSelectedId.value) {
    showToast('请先选择赛事', 'error')
    return
  }
  showConfigEditor.value = true
}

async function handleConfigSaved() {
  await loadContestGroups(adminEventSelectedId.value)
}

async function deleteContestGroup(groupId, groupName) {
  if (!groupId) {
    showToast('组别信息不完整，无法删除', 'error')
    return
  }

  const confirmed = confirm(`确定要删除组别"${groupName}"吗？此操作不可恢复。`)
  if (!confirmed) return

  loading.value = true
  try {
    const ids = Array.isArray(groupId) ? groupId : [groupId]
    for (const id of ids) {
      await contestGroupApi.delete(id)
    }
    showToast('删除成功', 'success')
    await loadContestGroups(adminEventSelectedId.value)
  } catch (error) {
    console.error('删除组别失败:', error)
    showToast('删除失败，请重试', 'error')
  } finally {
    loading.value = false
  }
}

async function deleteContest(contestId, contestName) {
  if (!contestId) {
    showToast('竞赛项目信息不完整，无法删除', 'error')
    return
  }

  const confirmed = confirm(`确定要删除竞赛项目"${contestName}"吗？此操作将同时删除该竞赛下的所有组别，且不可恢复。`)
  if (!confirmed) return

  loading.value = true
  try {
    await contestApi.delete(contestId)
    showToast('删除成功', 'success')
    await loadContestGroups(adminEventSelectedId.value)
  } catch (error) {
    console.error('删除竞赛项目失败:', error)
    showToast('删除失败，请重试', 'error')
  } finally {
    loading.value = false
  }
}

function openAdminConfigImport() {
  const input = document.getElementById('admin-config-upload')
  input?.click()
}

async function onAdminConfigImportChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  if (!adminEventSelectedId.value) {
    showToast('请先选择赛事', 'error')
    event.target.value = ''
    return
  }

    loading.value = true
  try {
    const arrayBuffer = await file.arrayBuffer()
    const XLSX = await loadXlsx()
    const workbook = XLSX.read(arrayBuffer, { type: 'array' })
    const [catalog, existingContestRes] = await Promise.all([
      loadProjectCatalog(contestApi),
      contestApi.getList(adminEventSelectedId.value, { fresh: true })
    ])
    projectCatalog.value = catalog
    const parsed = parseEventConfigWorkbook(XLSX, workbook, {
      eventId: adminEventSelectedId.value,
      catalog,
      existingContests: existingContestRes.data || []
    })
    if (parsed.errors.length > 0) {
      showToast(parsed.errors.slice(0, 6).join('\n'), 'error')
      return
    }

    const contestsToCreate = parsed.contestsToCreate
    const contestRes = await contestApi.createBatch(contestsToCreate)
    const savedContests = contestRes.data || []

    const savedContestMap = new Map()
    for (const contest of savedContests) {
      savedContestMap.set(Number(contest.projectCode), contest.id)
    }

    const groupsToCreate = []
    for (const row of parsed.groupRows) {
      const contestId = savedContestMap.get(Number(row.projectCode))
      if (!contestId) continue
      groupsToCreate.push({
        name: row.groupName,
        contestId: contestId,
        eventId: adminEventSelectedId.value,
        years: row.years,
        maleItems: row.maleItems,
        femaleItems: row.femaleItems
      })
    }

    let savedGroups = []
    if (groupsToCreate.length > 0) {
      const groupRes = await contestGroupApi.createBatch(groupsToCreate)
      savedGroups = groupRes.data || []
    }

    const savedGroupMap = new Map()
    for (const group of savedGroups) {
      savedGroupMap.set(`${group.contestId}|${group.name}|${group.years}`, group.id)
    }

    const itemsToCreate = []
    for (const row of parsed.groupRows) {
      const contestId = savedContestMap.get(Number(row.projectCode))
      const groupId = savedGroupMap.get(`${contestId}|${row.groupName}|${row.years}`)
      if (!groupId) continue
      for (const item of row.items || []) {
        itemsToCreate.push({
          contestGroupId: groupId,
          signupType: item.signupType,
          genderScope: item.genderScope,
          itemName: item.itemName,
          minMembers: item.minMembers,
          maxMembers: item.maxMembers,
          minMale: item.minMale,
          maxMale: item.maxMale,
          minFemale: item.minFemale,
          maxFemale: item.maxFemale
        })
      }
    }
    if (itemsToCreate.length > 0) {
      await contestGroupItemApi.createBatch(itemsToCreate)
    }

    showToast('成功导入 ' + savedContests.length + ' 个竞赛项目，' + groupsToCreate.length + ' 个组别，' + itemsToCreate.length + ' 个可报项', 'success')

    await loadContestGroups(adminEventSelectedId.value)
  } catch (error) {
    console.error('导入失败:', error)
    showToast('导入失败: ' + (error.message || '未知错误'), 'error')
  } finally {
    loading.value = false
    event.target.value = ''
  }
}

const showAdminSignupModal = ref(false)
const adminCurrentStep = ref(1)
const showAddMemberModal = ref(false)
const addMemberRole = ref('')
const addMemberForm = ref({
  name: '',
  idCard: '',
  phone: ''
})
const showSelectAthleteModal = ref(false)
const selectedAthletes = ref([])

const adminUnits = ref([])
const adminSelectedUnit = ref(null)
const adminHeadCoaches = ref([])
const adminLeaders = ref([])
const adminStaff = ref([])
const adminAthletes = ref([])
const adminRegisteredAthletes = ref([])
const adminAthleteTypes = ['个人', '团体', '混双']
const adminSelectedAthleteType = ref('个人')
const adminSelectedAthletePair = ref('')
const adminAthletePairs = []
const adminSelectedContest = ref('')
const adminContests = []
const adminSignupContestGroups = ref([])
const adminSignupContests = ref([])
const adminAthleteSelections = ref({})

function getAthleteSelection(athleteId) {
  return adminAthleteSelections.value[athleteId] || { contestId: '', groupId: '', levelName: '' }
}

function setAthleteSelection(athleteId, key, value) {
  if (!adminAthleteSelections.value[athleteId]) {
    adminAthleteSelections.value[athleteId] = { contestId: '', groupId: '', levelName: '' }
  }
  adminAthleteSelections.value[athleteId][key] = value

  if (key === 'contestId') {
    adminAthleteSelections.value[athleteId].groupId = ''
    adminAthleteSelections.value[athleteId].levelName = ''
  } else if (key === 'groupId') {
    adminAthleteSelections.value[athleteId].levelName = ''
  }
}

function getContestsForAthlete() {
  return adminSignupContests.value
}

function getGroupsForAthlete(athlete) {
  const selection = getAthleteSelection(athlete.id)
  if (!selection.contestId) return adminSignupContestGroups.value
  return adminSignupContestGroups.value.filter(g => g.contestId === parseInt(selection.contestId))
}

function getLevelsForAthlete(athlete) {
  const selection = getAthleteSelection(athlete.id)
  if (!selection.groupId) return []

  const group = adminSignupContestGroups.value.find(g => g.id === parseInt(selection.groupId))
  if (!group) return []

  const items = athlete.gender === '男' ? group.maleItems : group.femaleItems
  return items ? items.split(',').map(item => item.trim()).filter(item => item) : []
}

async function loadUnits() {
  try {
    const res = await unitApi.getList()
    adminUnits.value = res.data || []
  } catch (error) {
    console.error('加载单位列表失败:', error)
    adminUnits.value = []
  }
}

async function loadTeamMembersForUnit(unitId) {
  try {
    const res = await coachApi.getList({ unitId })
    const members = res.data || []
    adminHeadCoaches.value = members.filter(m => m.role === '教练').map(m => ({ ...m, checked: false }))
    adminLeaders.value = members.filter(m => m.role === '领队').map(m => ({ ...m, checked: false }))
    adminStaff.value = members.filter(m => m.role === '工作人员').map(m => ({ ...m, checked: false }))
  } catch (error) {
    console.error('加载带队成员失败:', error)
  }
}

async function loadAthletesForUnit(unitId) {
  try {
    const res = await athleteApi.getList({ unitId })
    adminAthletes.value = res.data || []
  } catch (error) {
    console.error('加载运动员失败:', error)
  }
}

async function openAdminSignup() {
  loadUnits()
  if (adminEventSelectedId.value) {
    try {
      const [groupRes, contestRes] = await Promise.all([
        contestGroupApi.getList({ eventId: adminEventSelectedId.value }),
        contestApi.getList(adminEventSelectedId.value)
      ])
      adminSignupContestGroups.value = groupRes.data || []
      adminSignupContests.value = contestRes.data || []
    } catch (error) {
      console.error('加载数据失败:', error)
      adminSignupContestGroups.value = []
      adminSignupContests.value = []
    }
  }
  showAdminSignupModal.value = true
  adminCurrentStep.value = 1
}

function closeAdminSignup() {
  showAdminSignupModal.value = false
  adminCurrentStep.value = 1
  adminSelectedUnit.value = null
}

async function selectAdminUnit(unit) {
  adminSelectedUnit.value = unit
  await loadTeamMembersForUnit(unit.id)
  await loadAthletesForUnit(unit.id)
}

function toggleAdminHeadCoach(coach) {
  coach.checked = !coach.checked
}

function toggleAdminLeader(leader) {
  leader.checked = !leader.checked
}

function toggleAdminStaff(staff) {
  staff.checked = !staff.checked
}

function openAddMemberModal(role) {
  addMemberRole.value = role
  addMemberForm.value = {
    name: '',
    idCard: '',
    phone: ''
  }
  showAddMemberModal.value = true
}

function closeAddMemberModal() {
  showAddMemberModal.value = false
  addMemberRole.value = ''
  addMemberForm.value = {
    name: '',
    idCard: '',
    phone: ''
  }
}

async function submitAddMember() {
  if (!addMemberForm.value.name.trim()) {
    showToast('请输入姓名', 'error')
    return
  }
  
  try {
    const memberData = {
      name: addMemberForm.value.name,
      idCard: addMemberForm.value.idCard,
      phone: addMemberForm.value.phone,
      role: addMemberRole.value,
      unitId: adminSelectedUnit.value.id
    }
    
    await coachApi.create(memberData)
    showToast('添加成功', 'success')
    await loadTeamMembersForUnit(adminSelectedUnit.value.id)
    closeAddMemberModal()
  } catch (error) {
    console.error('添加成员失败:', error)
    showToast('添加失败，请重试', 'error')
  }
}

function openSelectAthleteModal() {
  selectedAthletes.value = adminRegisteredAthletes.value.map(a => a.id)
  showSelectAthleteModal.value = true
}

function closeSelectAthleteModal() {
  showSelectAthleteModal.value = false
}

function toggleSelectAthlete(athleteId) {
  const index = selectedAthletes.value.indexOf(athleteId)
  if (index > -1) {
    selectedAthletes.value.splice(index, 1)
  } else {
    selectedAthletes.value.push(athleteId)
  }
}

function toggleSelectAllAthletes() {
  if (selectedAthletes.value.length === adminAthletes.value.length) {
    selectedAthletes.value = []
  } else {
    selectedAthletes.value = adminAthletes.value.map(a => a.id)
  }
}

function confirmSelectAthletes() {
  adminRegisteredAthletes.value = adminAthletes.value.filter(a => selectedAthletes.value.includes(a.id))
  closeSelectAthleteModal()
}

function deleteAdminRegisteredAthlete(id) {
  adminRegisteredAthletes.value = adminRegisteredAthletes.value.filter(a => a.id !== id)
}

async function submitAdminSignup() {
  if (!adminEventSelectedId.value || !adminSelectedUnit.value) {
    showToast('请先选择赛事和单位', 'error')
    return
  }

  if (!currentUser.value || !currentUser.value.id) {
    showToast('请先登录', 'error')
    return
  }

  loading.value = true
  try {
    const existingSignups = await signupApi.getByEventId(adminEventSelectedId.value)
    const hasValidSignup = existingSignups.data?.some(s => 
      s.unitId === adminSelectedUnit.value.id && s.status !== 'rejected'
    )
    
    if (hasValidSignup) {
      showToast('该单位已报名此赛事，无法重复报名', 'error')
      loading.value = false
      return
    }

    if (adminRegisteredAthletes.value.length === 0) {
      showToast('请至少选择一个运动员', 'error')
      loading.value = false
      return
    }

    const selectedCoaches = [
      ...adminHeadCoaches.value.filter(c => c.checked),
      ...adminLeaders.value.filter(c => c.checked),
      ...adminStaff.value.filter(c => c.checked)
    ]
    const items = adminRegisteredAthletes.value
      .map(athlete => ({ athlete, selection: getAthleteSelection(athlete.id) }))
      .filter(({ selection }) => selection.groupId)
      .map(({ athlete, selection }) => ({
        delegationNo: 1,
        signupType: 'individual',
        participantName: athlete.name,
        athleteIds: [athlete.id],
        contestGroupId: parseInt(selection.groupId),
        item: selection.levelName || ''
      }))

    await signupApi.saveFull({
      eventId: adminEventSelectedId.value,
      unitId: adminSelectedUnit.value.id,
      coachIds: selectedCoaches.map(coach => coach.id),
      items
    })

    showToast('报名成功', 'success')
    adminCurrentStep.value = 5
  } catch (error) {
    console.error('提交报名失败:', error)
    showToast('报名失败，请重试', 'error')
  } finally {
    loading.value = false
  }
}

function adminNextStep() {
  // 步骤1：选择单位
  if (adminCurrentStep.value === 1) {
    if (!adminSelectedUnit.value) {
      showToast('请选择单位', 'error')
      return
    }
  }

  // 步骤2：录入领队及教练（可选，但建议至少选择一个）
  if (adminCurrentStep.value === 2) {
    const hasSelectedCoach = adminHeadCoaches.value.some(c => c.checked) ||
      adminLeaders.value.some(l => l.checked) ||
      adminStaff.value.some(s => s.checked)
    if (!hasSelectedCoach) {
      const confirmed = confirm('您还没有选择任何带队成员，确定要继续吗？')
      if (!confirmed) return
    }
  }

  // 步骤3：选手报名 - 必须选择至少一个运动员且选择项目
  if (adminCurrentStep.value === 3) {
    if (adminRegisteredAthletes.value.length === 0) {
      showToast('请至少选择一个运动员', 'error')
      return
    }

    // 检查每个运动员是否都选择了项目
    const allAthletesHaveSelection = adminRegisteredAthletes.value.every(athlete => {
      const selection = getAthleteSelection(athlete.id)
      return selection.contestId && selection.groupId && selection.levelName
    })

    if (!allAthletesHaveSelection) {
      showToast('请为每个选择的运动员选择项目、组别和级别', 'error')
      return
    }
  }

  if (adminCurrentStep.value < 5) {
    adminCurrentStep.value++
  }
}

function adminPrevStep() {
  if (adminCurrentStep.value > 1) {
    adminCurrentStep.value--
  }
}

onMounted(() => {
  loadEvents()
})
</script>

<template>
  <div class="panel-card event-home-panel">
    <section class="admin-event-top">
      <div class="admin-event-picker">
        <label for="admin-event-search">赛事名称</label>
        <div class="admin-event-picker-main">
          <input id="admin-event-search" v-model="adminEventSearch" type="text" />
          <button type="button" class="btn btn-primary" @click="searchAdminEvent">查询</button>
          <select v-model="adminEventSelectedId" aria-label="选择赛事" @change="chooseAdminEvent">
            <option v-for="item in adminEventOptions" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </div>
      </div>
    </section>

    <section v-if="adminSelectedEvent" class="admin-event-hero">
      <div class="admin-event-logo" aria-hidden="true">
        <img v-if="adminSelectedEvent.coverUrl" :src="getThumbnailUrl(adminSelectedEvent.coverUrl, { width: 1200, height: 640, quality: 86 })" alt="" decoding="async" fetchpriority="high" />
        <ImageIcon v-else :size="26" />
      </div>
      <h2>{{ adminSelectedEvent.name }}</h2>
      <div v-if="adminSelectedEvent.location" class="admin-event-meta">
        <MapPin :size="17" aria-hidden="true" />
        <span>{{ adminSelectedEvent.location }}</span>
      </div>
      <div class="admin-event-hero-actions">
        <button v-if="isSportsMeet" type="button" class="btn btn-orange" @click="openSportsMeet">进入运动会报名</button>
        <template v-else>
          <button type="button" class="btn btn-orange" @click="openAdminSignup">代单位报名</button>
          <button type="button" class="btn btn-outline" :disabled="signupExporting" @click="adminDownloadSignup">
            {{ signupExporting ? signupExportProgressLabel : '报名信息下载' }}
          </button>
          <button type="button" class="btn btn-outline" :disabled="orderBookExporting" @click="handleExportOrderBook">
            {{ orderBookExporting ? orderBookExportProgressLabel : '导出秩序册' }}
          </button>
          <button type="button" class="btn btn-outline" :disabled="weighInSheetExporting" @click="exportCurrentWeighInSheet">
            {{ weighInSheetExporting ? weighInSheetExportProgressLabel : '导出称重表' }}
          </button>
          <button type="button" class="btn btn-outline" @click="openBadgeTemplatePanel">
            名牌模板与导出
          </button>
        </template>
      </div>
    </section>

    <section v-if="adminSelectedEvent" class="admin-event-info-grid">
      <dl class="admin-event-info-panel admin-field-grid">
        <dt>主办单位</dt>
        <dd>{{ adminSelectedEvent.host || '-' }}</dd>
        <dt>承办单位</dt>
        <dd>{{ adminSelectedEvent.organizer || '-' }}</dd>
        <dt>联系方式</dt>
        <dd>{{ adminSelectedEvent.contact || '-' }}</dd>
      </dl>

      <dl class="admin-event-info-panel admin-field-grid">
        <dt>赛事状态</dt>
        <dd>{{ adminSelectedEvent.status }}</dd>
        <dt>报名时间</dt>
        <dd>{{ adminSelectedEvent.signupStart }} - {{ adminSelectedEvent.signupEnd }}</dd>
        <dt>比赛时间</dt>
        <dd>{{ adminSelectedEvent.gameStart || adminSelectedEvent.date }}<template v-if="adminSelectedEvent.gameEnd"> - {{ adminSelectedEvent.gameEnd }}</template></dd>
      </dl>
    </section>

    <BuilderManualChecks v-if="adminSelectedEvent && !isSportsMeet" :event-id="adminSelectedEvent.id" />
    <EventRegulationPanel
      v-if="adminSelectedEvent"
      :event="adminSelectedEvent"
      @updated="handleRegulationUpdated"
    />

    <BadgeTemplatePanel
      v-if="adminSelectedEvent && !isSportsMeet"
      :key="adminSelectedEvent.id"
      :event="adminSelectedEvent"
      :badge-exporting="badgeExporting"
      :badge-export-label="badgeExportLabel"
      :badge-export-task="badgeExportTask"
      @export="exportCurrentEventBadges"
      @download="downloadCurrentBadges(showToast)"
    />

    <section v-if="adminSelectedEvent && !isSportsMeet" class="admin-contest-section">
      <div class="admin-contest-head-row">
        <h3 class="admin-section-title">竞技项目</h3>
        <div class="admin-contest-actions">
          <TeamScoringEditor :key="adminSelectedEvent.id" :event-id="adminSelectedEvent.id" />
          <button type="button" class="btn btn-orange" @click="adminDownloadConfigTemplate">配置模板下载</button>
          <input id="admin-config-upload" class="hidden-upload" type="file" accept=".xlsx,.xls,.csv,.json" @change="onAdminConfigImportChange" />
          <button type="button" class="btn btn-primary" @click="openAdminConfigImport">导入配置</button>
          <button type="button" class="btn btn-outline" @click="openConfigEditor">手动设置项目</button>
        </div>
      </div>

      <article v-for="group in adminContestGroups" :key="group.key" class="admin-contest-card">
        <div class="admin-contest-header">
          <button type="button" class="admin-contest-toggle" @click="toggleAdminContest(group.key)">
            <span class="admin-triangle" :class="{ closed: !isAdminContestOpen(group.key) }">▼</span>
            <span>{{ group.title }}</span>
          </button>
          <button type="button" class="admin-delete-contest-btn" @click="deleteContest(group.contestId, group.title)" title="删除整个竞赛项目">
            删除
          </button>
        </div>

        <div class="admin-contest-table" v-show="isAdminContestOpen(group.key)">
          <div v-if="!group.rows.length" class="admin-cell">暂无组别</div>
          <div v-for="row in group.rows" :key="group.key + '-' + row.name" class="admin-contest-row" :style="getContestRowGridStyle(row, true)">
            <div class="admin-cell age">
              <p class="admin-group-name">{{ row.name }}</p>
            </div>

            <div v-for="cell in row.displayCells" :key="cell.key" class="admin-cell types">
              <p class="admin-type-title">{{ cell.title }}</p>
              <p class="admin-group-years">({{ cell.years }})</p>
              <p class="admin-type-value">{{ cell.value }}</p>
            </div>

            <div class="admin-cell action">
              <button type="button" class="admin-delete-group-btn" @click="deleteContestGroup(row.ids?.length ? row.ids : row.id, row.name)" title="删除组别">
                删除
              </button>
            </div>
          </div>
        </div>
      </article>
    </section>

    <div v-if="showOrderBookFormatModal" class="admin-modal-overlay" @click.self="closeOrderBookFormatModal">
      <div class="order-book-format-modal" role="dialog" aria-modal="true" aria-labelledby="order-book-format-title">
        <div class="order-book-format-header">
          <h2 id="order-book-format-title">导出秩序册</h2>
          <button type="button" class="admin-close-btn" @click="closeOrderBookFormatModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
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

    <EventConfigEditor
      v-if="!isSportsMeet"
      :visible="showConfigEditor"
      :event-id="adminEventSelectedId"
      @close="showConfigEditor = false"
      @saved="handleConfigSaved"
    />

    <Transition name="admin-signup-modal-motion">
    <div v-if="showAdminSignupModal" class="admin-modal-overlay" @click.self="closeAdminSignup">
      <div class="admin-signup-modal">
        <div class="admin-modal-header">
          <h2>代单位报名</h2>
          <button type="button" class="admin-close-btn" @click="closeAdminSignup"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </div>

        <div class="admin-progress-steps">
          <div class="admin-step" :class="{ active: adminCurrentStep >= 1, completed: adminCurrentStep > 1 }" :aria-current="adminCurrentStep === 1 ? 'step' : undefined">
            <div class="admin-step-circle">1</div>
            <div class="admin-step-label">选择单位</div>
          </div>
          <div class="admin-step-line" :class="{ active: adminCurrentStep > 1 }"></div>
          <div class="admin-step" :class="{ active: adminCurrentStep >= 2, completed: adminCurrentStep > 2 }" :aria-current="adminCurrentStep === 2 ? 'step' : undefined">
            <div class="admin-step-circle">2</div>
            <div class="admin-step-label">选择带队成员</div>
          </div>
          <div class="admin-step-line" :class="{ active: adminCurrentStep > 2 }"></div>
          <div class="admin-step" :class="{ active: adminCurrentStep >= 3, completed: adminCurrentStep > 3 }" :aria-current="adminCurrentStep === 3 ? 'step' : undefined">
            <div class="admin-step-circle">3</div>
            <div class="admin-step-label">选择运动员</div>
          </div>
          <div class="admin-step-line" :class="{ active: adminCurrentStep > 3 }"></div>
          <div class="admin-step" :class="{ active: adminCurrentStep >= 4, completed: adminCurrentStep > 4 }" :aria-current="adminCurrentStep === 4 ? 'step' : undefined">
            <div class="admin-step-circle">4</div>
            <div class="admin-step-label">核对名单</div>
          </div>
          <div class="admin-step-line" :class="{ active: adminCurrentStep > 4 }"></div>
          <div class="admin-step" :class="{ active: adminCurrentStep >= 5 }" :aria-current="adminCurrentStep === 5 ? 'step' : undefined">
            <div class="admin-step-circle">5</div>
            <div class="admin-step-label">报名完成</div>
          </div>
        </div>

        <div class="admin-modal-content">
          <Transition name="admin-signup-step" mode="out-in">
          <div :key="adminCurrentStep" class="admin-signup-step-frame">
          <div v-if="adminCurrentStep === 1" class="admin-step-content">
            <div class="admin-unit-list">
              <div
                v-for="unit in adminUnits"
                :key="unit.id"
                class="admin-unit-item"
                :class="{ selected: adminSelectedUnit?.id === unit.id }"
                @click="selectAdminUnit(unit)"
              >
                <div class="admin-unit-info">
                  <strong class="admin-unit-name">{{ unit.name }}</strong>
                  <div class="admin-field">
                    <span class="admin-field-label">地区</span>
                    <span class="admin-field-value">{{ unit.area || '-' }}</span>
                  </div>
                  <div class="admin-field">
                    <span class="admin-field-label">类型</span>
                    <span class="admin-field-value">{{ unit.type }}</span>
                  </div>
                </div>
                <div class="admin-unit-check" v-if="adminSelectedUnit?.id === unit.id"><IconCheck :size="18" aria-hidden="true" /></div>
              </div>
            </div>
          </div>

          <div v-if="adminCurrentStep === 2" class="admin-step-content">
            <div class="admin-member-section">
              <div class="admin-section-header">
                <span class="admin-section-title">教练</span>
              </div>
              <div class="admin-member-list">
                <div v-for="coach in adminHeadCoaches" :key="coach.id" class="admin-member-item">
                  <div class="admin-roster-avatar">
                    <img v-if="coach.photoUrl" :src="getThumbnailUrl(coach.photoUrl)" alt="" loading="lazy" decoding="async" />
                    <span v-else>{{ (coach.name || '教').slice(0, 1) }}</span>
                  </div>
                  <div class="admin-member-name">{{ coach.name }}</div>
                  <input type="checkbox" :checked="coach.checked" @change="toggleAdminHeadCoach(coach)" />
                </div>
              </div>
            </div>

            <div class="admin-member-section">
              <div class="admin-section-header">
                <span class="admin-section-title">领队</span>
              </div>
              <div class="admin-member-list">
                <div v-for="leader in adminLeaders" :key="leader.id" class="admin-member-item">
                  <div class="admin-roster-avatar">
                    <img v-if="leader.photoUrl" :src="getThumbnailUrl(leader.photoUrl)" alt="" loading="lazy" decoding="async" />
                    <span v-else>{{ (leader.name || '领').slice(0, 1) }}</span>
                  </div>
                  <div class="admin-member-name">{{ leader.name }}</div>
                  <input type="checkbox" :checked="leader.checked" @change="toggleAdminLeader(leader)" />
                </div>
              </div>
            </div>

            <div class="admin-member-section">
              <div class="admin-section-header">
                <span class="admin-section-title">工作人员</span>
                <!-- 暂时用不上，如果后续要用到这个按钮，读到这里，可以复用此处功能 -->
                <!-- <button type="button" class="admin-add-btn" @click="openAddMemberModal('工作人员')">添加成员</button> -->
              </div>
              <div class="admin-member-list">
                <div v-for="staff in adminStaff" :key="staff.id" class="admin-member-item">
                  <div class="admin-roster-avatar">
                    <img v-if="staff.photoUrl" :src="getThumbnailUrl(staff.photoUrl)" alt="" loading="lazy" decoding="async" />
                    <span v-else>{{ (staff.name || '工').slice(0, 1) }}</span>
                  </div>
                  <div class="admin-member-name">{{ staff.name }}</div>
                  <input type="checkbox" :checked="staff.checked" @change="toggleAdminStaff(staff)" />
                </div>
              </div>
            </div>
          </div>

          <div v-if="adminCurrentStep === 3" class="admin-step-content">
            <div class="admin-athlete-type-tabs">
              <button
                class="admin-type-tab active"
                @click="adminSelectedAthleteType = '个人'"
              >
                个人
              </button>
              <button
                class="admin-type-tab disabled"
                disabled
              >
                团体（未开放）
              </button>
              <button
                class="admin-type-tab disabled"
                disabled
              >
                混双（未开放）
              </button>
            </div>

            <div class="admin-select-athlete-section">
              <button type="button" class="btn btn-primary" @click="openSelectAthleteModal">选择运动员</button>
            </div>

            <h3>已选择的参赛人员</h3>
            <div v-if="adminRegisteredAthletes.length === 0" class="admin-empty-state">
              <p>尚未选择运动员</p>
            </div>
            <div v-else class="admin-registered-athlete-list">
              <div v-for="athlete in adminRegisteredAthletes" :key="athlete.id" class="admin-registered-athlete-item">
                <div class="admin-roster-avatar athlete">
                  <img v-if="athlete.photoUrl" :src="getThumbnailUrl(athlete.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (athlete.name || '运').slice(0, 1) }}</span>
                </div>
                <div class="admin-athlete-info">
                  <div class="admin-athlete-name">{{ athlete.name }}</div>
                  <div class="admin-athlete-idcard">{{ athlete.idCard }}</div>
                  <div class="admin-athlete-gender">性别：{{ athlete.gender === '男' ? '男' : (athlete.gender === '女' ? '女' : '未知') }}</div>
                </div>
                <div class="admin-athlete-actions">
                  <select
                    class="admin-athlete-select"
                    :value="getAthleteSelection(athlete.id).contestId"
                    @change="setAthleteSelection(athlete.id, 'contestId', $event.target.value)"
                  >
                    <option value="">选择项目名称</option>
                    <option v-for="contest in getContestsForAthlete()" :key="contest.id" :value="contest.id">
                      {{ contest.name }}
                    </option>
                  </select>
                  <select
                    class="admin-athlete-select"
                    :value="getAthleteSelection(athlete.id).groupId"
                    @change="setAthleteSelection(athlete.id, 'groupId', $event.target.value)"
                  >
                    <option value="">选择项目级别</option>
                    <option v-for="group in getGroupsForAthlete(athlete)" :key="group.id" :value="group.id">
                      {{ group.name }}
                    </option>
                  </select>
                  <select
                    class="admin-athlete-select"
                    :value="getAthleteSelection(athlete.id).levelName"
                    @change="setAthleteSelection(athlete.id, 'levelName', $event.target.value)"
                    :disabled="!getAthleteSelection(athlete.id).groupId"
                  >
                    <option value="">选择级别名称</option>
                    <option v-for="level in getLevelsForAthlete(athlete)" :key="level" :value="level">
                      {{ level }}
                    </option>
                  </select>
                  <button type="button" class="admin-action-btn red" @click="deleteAdminRegisteredAthlete(athlete.id)">删除</button>
                </div>
              </div>
            </div>
          </div>

          <div v-if="adminCurrentStep === 4" class="admin-step-content">
            <h3>带队成员</h3>
            <div class="admin-selected-members">
              <div v-for="coach in adminHeadCoaches.filter(c => c.checked)" :key="coach.id" class="admin-selected-member">
                <span class="admin-roster-avatar compact">
                  <img v-if="coach.photoUrl" :src="getThumbnailUrl(coach.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (coach.name || '教').slice(0, 1) }}</span>
                </span>
                <span>{{ coach.name }}</span>
                <span class="admin-member-role">教练</span>
              </div>
              <div v-for="leader in adminLeaders.filter(l => l.checked)" :key="leader.id" class="admin-selected-member">
                <span class="admin-roster-avatar compact">
                  <img v-if="leader.photoUrl" :src="getThumbnailUrl(leader.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (leader.name || '领').slice(0, 1) }}</span>
                </span>
                <span>{{ leader.name }}</span>
                <span class="admin-member-role">领队</span>
              </div>
              <div v-for="staff in adminStaff.filter(s => s.checked)" :key="staff.id" class="admin-selected-member">
                <span class="admin-roster-avatar compact">
                  <img v-if="staff.photoUrl" :src="getThumbnailUrl(staff.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (staff.name || '工').slice(0, 1) }}</span>
                </span>
                <span>{{ staff.name }}</span>
                <span class="admin-member-role">工作人员</span>
              </div>
            </div>

            <h3 style="margin-top: 2rem;">运动员参赛信息</h3>

            <div class="admin-registered-list">
              <div v-for="athlete in adminRegisteredAthletes" :key="athlete.id" class="admin-registered-item">
                <div class="admin-athlete-avatar">
                  <img v-if="athlete.photoUrl" :src="getThumbnailUrl(athlete.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (athlete.name || '运').slice(0, 1) }}</span>
                </div>
                <div class="admin-athlete-info">
                  <div class="admin-athlete-name">{{ athlete.name }}</div>
                </div>
                <button type="button" class="admin-delete-btn" @click="deleteAdminRegisteredAthlete(athlete.id)">
                  <IconTrash :size="16" aria-hidden="true" />
                  删除
                </button>
              </div>
            </div>
          </div>

          <div v-if="adminCurrentStep === 5" class="admin-step-content admin-complete-step">
            <div class="admin-complete-icon"><IconCheck :size="18" aria-hidden="true" /></div>
            <h3>报名完成</h3>
            <button type="button" class="admin-complete-btn" @click="closeAdminSignup">完成</button>
          </div>
          </div>
          </Transition>
        </div>

        <div v-if="adminCurrentStep < 5" class="admin-modal-footer">
          <button v-if="adminCurrentStep > 1" type="button" class="admin-nav-btn prev-btn" @click="adminPrevStep">上一步</button>
          <div class="admin-spacer"></div>
          <button
            v-if="adminCurrentStep < 4"
            type="button"
            class="admin-nav-btn next-btn"
            @click="adminNextStep"
          >
            下一步
          </button>
          <button
            v-if="adminCurrentStep === 4"
            type="button"
            class="admin-nav-btn next-btn"
            @click="submitAdminSignup"
          >
            提交报名
          </button>
        </div>
      </div>
    </div>
    </Transition>

    <div v-if="showAddMemberModal" class="admin-modal-overlay" @click.self="closeAddMemberModal">
      <div class="admin-signup-modal">
        <div class="admin-modal-header">
          <h2>添加{{ addMemberRole }}</h2>
          <button type="button" class="admin-close-btn" @click="closeAddMemberModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </div>

        <div class="admin-modal-content">
          <div class="admin-add-member-form">
            <div class="admin-form-group">
              <label class="admin-form-label">姓名</label>
              <input v-model="addMemberForm.name" type="text" class="admin-form-input" placeholder="请输入姓名" />
            </div>
            <div class="admin-form-group">
              <label class="admin-form-label">身份证号</label>
              <input v-model="addMemberForm.idCard" type="text" class="admin-form-input" placeholder="请输入身份证号" />
            </div>
            <div class="admin-form-group">
              <label class="admin-form-label">联系电话</label>
              <input v-model="addMemberForm.phone" type="text" class="admin-form-input" placeholder="请输入联系电话" />
            </div>
          </div>
        </div>

        <div class="admin-modal-footer">
          <button type="button" class="admin-nav-btn prev-btn" @click="closeAddMemberModal">取消</button>
          <div class="admin-spacer"></div>
          <button type="button" class="admin-nav-btn next-btn" @click="submitAddMember">确认添加</button>
        </div>
      </div>
    </div>

    <div v-if="showSelectAthleteModal" class="admin-modal-overlay" @click.self="closeSelectAthleteModal">
      <div class="admin-signup-modal">
        <div class="admin-modal-header">
          <h2>选择运动员</h2>
          <button type="button" class="admin-close-btn" @click="closeSelectAthleteModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </div>

        <div class="admin-modal-content">
          <div class="admin-athlete-select-header-row">
            <label class="admin-select-all-label">
              <input 
                type="checkbox" 
                :checked="adminAthletes.length > 0 && selectedAthletes.length === adminAthletes.length" 
                @change="toggleSelectAllAthletes" 
                :disabled="adminAthletes.length === 0"
              />
              <span>全选</span>
            </label>
            <span class="admin-select-count">已选择 {{ selectedAthletes.length }} 人</span>
          </div>
          
          <div class="admin-athlete-select-list">
            <div class="admin-athlete-select-header">
              <div class="admin-select-col-name">运动员</div>
              <div class="admin-select-col-idcard">身份证号</div>
              <div class="admin-select-col-gender">性别</div>
              <div class="admin-select-col-action">选择</div>
            </div>
            <div v-for="athlete in adminAthletes" :key="athlete.id" class="admin-athlete-select-row">
              <div class="admin-select-col-name admin-select-athlete-name">
                <span class="admin-roster-avatar compact">
                  <img v-if="athlete.photoUrl" :src="getThumbnailUrl(athlete.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (athlete.name || '运').slice(0, 1) }}</span>
                </span>
                <span>{{ athlete.name }}</span>
              </div>
              <div class="admin-select-col-idcard">{{ athlete.idCard }}</div>
              <div class="admin-select-col-gender">{{ athlete.gender === '男' ? '男' : (athlete.gender === '女' ? '女' : '未知') }}</div>
              <div class="admin-select-col-action">
                <input type="checkbox" :checked="selectedAthletes.includes(athlete.id)" @change="toggleSelectAthlete(athlete.id)" />
              </div>
            </div>
            <div v-if="adminAthletes.length === 0" class="admin-empty-state">
              <p>该单位暂无运动员</p>
            </div>
          </div>
        </div>

        <div class="admin-modal-footer">
          <button type="button" class="admin-nav-btn prev-btn" @click="closeSelectAthleteModal">取消</button>
          <div class="admin-spacer"></div>
          <button type="button" class="admin-nav-btn next-btn" @click="confirmSelectAthletes">确认选择</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.admin-event-top { border-bottom: 1px solid rgba(148, 163, 184, 0.24); padding-bottom: 0.95rem; }
.admin-event-picker { display: grid; grid-template-columns: 88px minmax(0, 1fr); gap: 0.8rem; align-items: center; }
.admin-event-picker label { color: #334155; font-weight: 560; }
.admin-event-picker-main { display: grid; grid-template-columns: minmax(220px, 360px) auto minmax(260px, 1fr); gap: 0.6rem; align-items: center; }
.admin-event-picker-main input, .admin-event-picker-main select { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; padding: 0 0.7rem; background: #fff; }
.admin-event-hero { margin-top: 1rem; border-bottom: 1px solid rgba(148, 163, 184, 0.24); padding: 1.4rem 1rem 1rem; text-align: center; }
.admin-event-logo { width: 90px; height: 66px; border-radius: 12px; margin: 0 auto; border: 1px solid rgba(148, 163, 184, 0.3); background: linear-gradient(145deg, #f8fafc, #e2e8f0); color: #64748b; display: grid; place-items: center; overflow: hidden; }
.admin-event-logo img { width: 100%; height: 100%; object-fit: cover; display: block; }
.admin-event-hero h2 { margin-top: 0.9rem; color: #0f172a; font-size: clamp(1.25rem, 2.3vw, 1.8rem); }
.admin-event-meta { margin-top: 0.5rem; display: flex; align-items: center; justify-content: center; gap: 0.4rem; color: #475569; }
.admin-event-meta svg { flex: none; }
.admin-event-hero-actions { margin-top: 0.85rem; display: inline-flex; gap: 0.6rem; flex-wrap: wrap; justify-content: center; }
.admin-event-info-grid { margin-top: 1rem; display: grid; grid-template-columns: 1fr 1fr; gap: 0.85rem; }
.admin-event-info-panel { margin: 0; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.95rem; }
.admin-field-grid { display: grid; grid-template-columns: max-content minmax(0, 1fr); align-items: baseline; gap: 0.7rem 0.85rem; }
.admin-contest-section { margin-top: 1rem; }
.admin-contest-head-row { display: flex; justify-content: space-between; align-items: center; gap: 0.8rem; margin-bottom: 0.8rem; }
.admin-section-title { margin: 0; color: #0f172a; font-size: 1.4rem; }
.admin-contest-actions { display: inline-flex; align-items: center; gap: 0.45rem; flex-wrap: wrap; }
.hidden-upload { display: none; }
.admin-contest-card { border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 10px; overflow: hidden; background: #fff; margin-bottom: 0.65rem; }
.admin-contest-header { display: flex; justify-content: space-between; align-items: center; border-bottom: 1px solid rgba(148, 163, 184, 0.2); }
.admin-contest-toggle { flex: 1; border: none; background: #f8fafc; text-align: left; padding: 0.7rem 0.9rem; font-size: 1.2rem; font-weight: 650; color: #1f2937; display: flex; align-items: center; gap: 0.45rem; cursor: pointer; }
.admin-delete-contest-btn { padding: 0.4rem 0.8rem; border: none; background: #ef4444; color: #fff; border-radius: 6px; font-size: 0.85rem; font-weight: 600; cursor: pointer; margin-right: 0.8rem; white-space: nowrap; }
.admin-delete-contest-btn:hover { background: #dc2626; }
.admin-triangle { display: inline-block; font-size: 0.9rem; line-height: 1; transform: rotate(0deg); transition: transform var(--duration-base) var(--ease-in-out); }
.admin-triangle.closed { transform: rotate(-90deg); }
.admin-contest-row { display: grid; grid-template-columns: var(--admin-contest-grid-template, 280px 1fr 1fr 80px); border-top: 1px solid rgba(148, 163, 184, 0.2); }
.admin-contest-row:first-child { border-top: none; }
.admin-cell { padding: 0.9rem 1rem; }
.admin-cell + .admin-cell { border-left: 1px solid rgba(148, 163, 184, 0.2); }
.admin-cell.action { display: flex; align-items: center; justify-content: center; }
.admin-delete-group-btn { padding: 0.3rem 0.6rem; border: none; background: #ef4444; color: #fff; border-radius: 6px; font-size: 0.8rem; font-weight: 600; cursor: pointer; }
.admin-delete-group-btn:hover { background: #dc2626; }
.admin-group-name { margin: 0; font-weight: 700; color: #111827; }
.admin-group-years { margin: 0.4rem 0 0; color: #6b7280; }
.admin-type-title { margin: 0 0 0.48rem; color: #374151; font-weight: 600; border-bottom: 1px dashed rgba(148, 163, 184, 0.4); padding-bottom: 0.3rem; }
.admin-type-value { margin: 0; color: #4b5563; line-height: 1.65; }
.admin-field-grid dt { color: #374151; font-weight: 560; }
.admin-field-grid dd { margin: 0; color: #475569; overflow-wrap: anywhere; }
.btn { border: none; border-radius: 10px; padding: 0.56rem 0.92rem; color: #fff; cursor: pointer; font-weight: 600; white-space: nowrap; }
.btn-primary { background: #2563eb; }
.btn-green { background: #16a34a; }
.btn-orange { background: #f97316; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.order-book-format-modal { width: min(420px, 100%); border-radius: 16px; background: #fff; border: 1px solid rgba(148, 163, 184, 0.24); box-shadow: 0 18px 42px rgba(15, 23, 42, 0.18); overflow: hidden; }
.order-book-format-header { padding: 1rem 1.15rem; display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid rgba(148, 163, 184, 0.18); }
.order-book-format-header h2 { margin: 0; color: #0f172a; font-size: 1.15rem; }
.order-book-format-body { padding: 1.15rem; display: grid; grid-template-columns: 1fr 1fr; gap: 0.8rem; }
.order-book-format-btn { min-height: 84px; border: 1px solid rgba(37, 99, 235, 0.28); border-radius: 10px; background: #fff; color: #1e40af; cursor: pointer; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 0.25rem; font-weight: 700; }
.order-book-format-btn:hover { border-color: #2563eb; background: #eff6ff; }
.order-book-format-name { font-size: 1.05rem; }
.order-book-format-ext { color: #64748b; font-size: 0.86rem; font-weight: 600; }

@media (max-width: 980px) { .admin-event-info-grid { grid-template-columns: 1fr; } .admin-event-picker { grid-template-columns: 1fr; } .admin-event-picker-main { grid-template-columns: 1fr; } .admin-contest-row { grid-template-columns: 1fr; } .admin-cell + .admin-cell { border-left: none; border-top: 1px solid rgba(148, 163, 184, 0.2); } }

.admin-modal-overlay {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: var(--z-modal);
  padding: 1rem;
}

.admin-signup-modal {
  width: min(900px, 100%);
  max-height: 90vh;
  border-radius: 24px;
  background: rgba(255, 255, 255, 0.95);
  backdrop-filter: blur(10px);
  border: 1px solid rgba(255, 106, 0, 0.16);
  box-shadow: 0 14px 30px rgba(15, 23, 42, 0.1);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.admin-signup-modal-motion-enter-active { transition: opacity var(--duration-base) var(--ease-out); }
.admin-signup-modal-motion-leave-active { transition: opacity var(--duration-fast) var(--ease-out); }
.admin-signup-modal-motion-enter-active .admin-signup-modal { transition: transform var(--duration-panel) var(--ease-out), opacity var(--duration-base) var(--ease-out); }
.admin-signup-modal-motion-leave-active .admin-signup-modal { transition: transform 180ms var(--ease-out), opacity var(--duration-fast) var(--ease-out); }
.admin-signup-modal-motion-enter-from, .admin-signup-modal-motion-leave-to { opacity: 0; }
.admin-signup-modal-motion-enter-from .admin-signup-modal, .admin-signup-modal-motion-leave-to .admin-signup-modal { opacity: 0; transform: translateY(12px) scale(.98); }

.admin-signup-step-frame { min-height: 100%; }
.admin-signup-step-enter-active { transition: opacity var(--duration-fast) var(--ease-out), transform var(--duration-fast) var(--ease-out); }
.admin-signup-step-leave-active { transition: opacity 120ms var(--ease-out), transform 120ms var(--ease-out); }
.admin-signup-step-enter-from { opacity: 0; transform: translateY(8px); }
.admin-signup-step-leave-to { opacity: 0; transform: translateY(-4px); }

.admin-modal-header {
  padding: 1.2rem 1.5rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.admin-modal-header h2 {
  font-size: 1.4rem;
  font-weight: 700;
  color: #111827;
}

.admin-close-btn {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.9);
  font-size: 1.5rem;
  color: #7c2d12;
  cursor: pointer;
  display: grid;
  place-items: center;
  line-height: 1;
}

.admin-close-btn:hover {
  background: rgba(255, 106, 0, 0.1);
}

.admin-progress-steps {
  display: flex;
  align-items: center;
  padding: 1.2rem 1.5rem;
  gap: 0.5rem;
}

.admin-step {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.4rem;
  flex: 1;
}

.admin-step-circle {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-weight: 700;
  font-size: 1.1rem;
  background: #e5e7eb;
  color: #6b7280;
  border: 2px solid #d1d5db;
  transition: background-color var(--duration-base) ease, border-color var(--duration-base) ease, color var(--duration-base) ease;
}

.admin-step.active .admin-step-circle,
.admin-step.completed .admin-step-circle {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  border-color: transparent;
}

.admin-step-label {
  font-size: 0.85rem;
  color: #6b7280;
  text-align: center;
  font-weight: 500;
}

.admin-step.active .admin-step-label,
.admin-step.completed .admin-step-label {
  color: #111827;
}

.admin-step-line {
  height: 3px;
  flex: 1;
  background: #e5e7eb;
  border-radius: 2px;
  transition: background 0.3s ease;
}

.admin-step-line.active {
  background: linear-gradient(90deg, #ff3b30, #ff6a00);
}

.admin-modal-content {
  flex: 1;
  overflow-y: auto;
  padding: 1.5rem;
}

.admin-step-content h3 {
  font-size: 1.25rem;
  font-weight: 700;
  margin-bottom: 1.2rem;
  color: #111827;
}

.admin-unit-list {
  display: grid;
  gap: 0.8rem;
}

.admin-unit-item {
  padding: 1rem;
  border: 2px solid rgba(255, 106, 0, 0.2);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.9);
  cursor: pointer;
  display: flex;
  justify-content: space-between;
  align-items: center;
  transition: background-color var(--duration-fast) ease, border-color var(--duration-fast) ease, box-shadow var(--duration-fast) ease;
}

.admin-unit-item:hover {
  border-color: rgba(255, 106, 0, 0.4);
  background: rgba(255, 106, 0, 0.05);
}

.admin-unit-item.selected {
  border-color: #ff6a00;
  background: rgba(255, 106, 0, 0.1);
}

.admin-unit-info {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.6rem 1rem;
}

.admin-unit-name {
  grid-column: 1 / -1;
  color: #111827;
  overflow-wrap: anywhere;
}

.admin-field {
  display: flex;
  gap: 0.5rem;
  align-items: center;
}

.admin-field-label {
  font-weight: 600;
  color: #374151;
  min-width: 60px;
}

.admin-field-value {
  color: #111827;
  font-weight: 600;
  font-size: 1.1rem;
}

.admin-unit-check {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  display: grid;
  place-items: center;
  font-size: 1.3rem;
  font-weight: 700;
}

.admin-member-section {
  margin-bottom: 1.5rem;
}

.admin-section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 0.8rem;
  padding-bottom: 0.6rem;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.admin-section-title {
  font-size: 1rem;
  font-weight: 600;
  color: #374151;
}

.admin-add-btn {
  padding: 0.4rem 0.9rem;
  border-radius: 8px;
  border: none;
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.admin-member-list {
  display: flex;
  gap: 1rem;
  flex-wrap: wrap;
}

.admin-member-item {
  padding: 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  min-width: 140px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.5rem;
}

.admin-roster-avatar {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: linear-gradient(145deg, #fff2e8, #fff8f2);
  color: #c2410c;
  display: grid;
  place-items: center;
  overflow: hidden;
  flex: 0 0 auto;
  font-weight: 800;
}

.admin-roster-avatar.athlete,
.admin-roster-avatar.compact {
  border-radius: 50%;
}

.admin-roster-avatar.compact {
  width: 34px;
  height: 34px;
  font-size: 0.85rem;
}

.admin-roster-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.admin-member-name {
  font-weight: 600;
  color: #111827;
  font-size: 1rem;
}

.admin-athlete-type-tabs {
  display: flex;
  gap: 0.5rem;
  margin-bottom: 1.5rem;
}

.admin-type-tab {
  padding: 0.6rem 1.2rem;
  border-radius: 10px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.9);
  color: #7c2d12;
  font-weight: 600;
  cursor: pointer;
  transition: background-color var(--duration-fast) ease, border-color var(--duration-fast) ease, color var(--duration-fast) ease;
}

.admin-type-tab.active {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  border-color: transparent;
}

.admin-athlete-form {
  display: grid;
  gap: 1rem;
}

.admin-form-field {
  display: flex;
  align-items: center;
  gap: 1rem;
  padding: 0.8rem 0;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.admin-form-label {
  font-weight: 600;
  color: #374151;
  min-width: 100px;
  font-size: 1rem;
}

.admin-form-value {
  color: #111827;
  font-size: 1.1rem;
  flex: 1;
}

.admin-form-buttons {
  display: flex;
  gap: 0.6rem;
  flex-wrap: wrap;
}

.admin-action-btn {
  padding: 0.5rem 0.9rem;
  border-radius: 8px;
  border: none;
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.admin-action-btn.blue {
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
}

.admin-action-btn.orange {
  background: linear-gradient(145deg, #f97316, #ea580c);
}

.admin-action-btn.green {
  background: linear-gradient(145deg, #22c55e, #16a34a);
}

.admin-selected-members {
  display: flex;
  gap: 1rem;
  flex-wrap: wrap;
  margin-bottom: 1rem;
}

.admin-selected-member {
  padding: 0.8rem 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  flex-direction: row;
  align-items: center;
  gap: 0.45rem;
}

.admin-member-role {
  font-size: 0.85rem;
  color: #6b7280;
}

.admin-contest-selector {
  display: flex;
  gap: 1rem;
  align-items: center;
  margin-bottom: 1rem;
  flex-wrap: wrap;
}

.admin-contest-select {
  flex: 1;
  min-width: 200px;
  padding: 0.7rem 1rem;
  border-radius: 10px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.95);
  font-size: 1rem;
  color: #111827;
}

.admin-query-btn {
  padding: 0.7rem 1.2rem;
  border-radius: 10px;
  border: none;
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.admin-note {
  color: #dc2626;
  font-size: 0.95rem;
  margin-bottom: 1rem;
}

.admin-registered-list {
  display: grid;
  gap: 0.8rem;
}

.admin-registered-item {
  padding: 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  align-items: center;
  gap: 1rem;
}

.admin-athlete-avatar {
  width: 50px;
  height: 50px;
  border-radius: 10px;
  background: linear-gradient(145deg, #fff2e8, #fff8f2);
  display: grid;
  place-items: center;
  font-size: 1.8rem;
  color: #c2410c;
  overflow: hidden;
  flex: 0 0 auto;
  font-weight: 800;
}

.admin-athlete-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.admin-athlete-name {
  font-weight: 700;
  color: #111827;
  font-size: 1.1rem;
}

.admin-athlete-info {
  flex: 1;
}

.admin-delete-btn {
  padding: 0.5rem 0.9rem;
  border-radius: 8px;
  border: none;
  background: linear-gradient(145deg, #ef4444, #dc2626);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.admin-complete-step {
  text-align: center;
  padding: 2rem;
}

.admin-complete-icon {
  width: 100px;
  height: 100px;
  border-radius: 50%;
  background: linear-gradient(145deg, #22c55e, #16a34a);
  color: #fff;
  font-size: 3rem;
  display: grid;
  place-items: center;
  margin: 0 auto 1.5rem;
  animation: admin-completion-mark 240ms var(--ease-out) both;
}

@keyframes admin-completion-mark {
  from { opacity: 0; transform: scale(.95); }
  to { opacity: 1; transform: scale(1); }
}

.admin-complete-step h3 {
  font-size: 1.6rem;
  margin-bottom: 1.5rem;
}

.admin-complete-btn {
  padding: 0.8rem 2rem;
  border-radius: 12px;
  border: none;
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  font-size: 1.1rem;
  font-weight: 700;
  cursor: pointer;
}

.admin-modal-footer {
  padding: 1rem 1.5rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-top: 1px solid rgba(255, 106, 0, 0.15);
}

.admin-nav-btn {
  padding: 0.7rem 1.5rem;
  border-radius: 10px;
  border: none;
  font-weight: 600;
  font-size: 1rem;
  cursor: pointer;
  transition: transform var(--duration-press) var(--ease-out), background-color var(--duration-fast) ease, box-shadow var(--duration-fast) ease;
}

.admin-nav-btn.prev-btn {
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
}

.admin-nav-btn.next-btn {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
}

@media (hover: hover) and (pointer: fine) {
  .admin-nav-btn:hover { transform: translateY(-2px); box-shadow: 0 6px 16px rgba(0, 0, 0, 0.15); }
}

.admin-spacer {
  flex: 1;
}

.admin-type-tab.disabled {
  background: #e5e7eb;
  color: #9ca3af;
  cursor: not-allowed;
}

.admin-select-athlete-section {
  margin-bottom: 1.5rem;
}

.admin-empty-state {
  padding: 2rem;
  text-align: center;
  background: rgba(255, 255, 255, 0.8);
  border: 1px dashed rgba(255, 106, 0, 0.2);
  border-radius: 12px;
  color: #6b7280;
}

.admin-registered-athlete-list {
  display: grid;
  gap: 0.8rem;
}

.admin-registered-athlete-item {
  padding: 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  gap: 0.85rem;
  justify-content: space-between;
  align-items: center;
}

.admin-athlete-idcard {
  color: #6b7280;
  font-size: 0.95rem;
  margin-top: 0.25rem;
}

.admin-athlete-gender {
  color: #9ca3af;
  font-size: 0.85rem;
  margin-top: 0.25rem;
}

.admin-athlete-actions {
  display: flex;
  gap: 0.5rem;
}

.admin-action-btn.red {
  background: linear-gradient(145deg, #ef4444, #dc2626);
}

.admin-athlete-select {
  padding: 0.5rem 0.7rem;
  border-radius: 8px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.95);
  font-size: 0.9rem;
  color: #111827;
  min-width: 140px;
  cursor: pointer;
}

.admin-athlete-select:disabled {
  background: #f3f4f6;
  color: #9ca3af;
  cursor: not-allowed;
}

.admin-athlete-select-header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 0.8rem 1rem;
  background: rgba(255, 106, 0, 0.05);
  border-radius: 8px;
  margin-bottom: 0.5rem;
}

.admin-select-all-label {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  font-weight: 600;
  color: #374151;
  cursor: pointer;
}

.admin-select-all-label input[type="checkbox"] {
  width: 18px;
  height: 18px;
  cursor: pointer;
}

.admin-select-all-label input[type="checkbox"]:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.admin-select-count {
  color: #6b7280;
  font-size: 0.9rem;
}

.admin-athlete-select-list {
  max-height: 380px;
  overflow-y: auto;
}

.admin-athlete-select-header {
  display: grid;
  grid-template-columns: 1fr 1.5fr 80px 60px;
  padding: 0.8rem 1rem;
  background: rgba(255, 106, 0, 0.05);
  border-radius: 8px;
  font-weight: 600;
  color: #374151;
  font-size: 0.95rem;
}

.admin-athlete-select-row {
  display: grid;
  grid-template-columns: 1fr 1.5fr 80px 60px;
  padding: 0.8rem 1rem;
  border-bottom: 1px solid rgba(255, 106, 0, 0.1);
  align-items: center;
}

.admin-athlete-select-row:hover {
  background: rgba(255, 106, 0, 0.03);
}

.admin-select-col-name {
  font-weight: 600;
  color: #111827;
}

.admin-select-athlete-name {
  display: inline-flex;
  align-items: center;
  gap: 0.5rem;
  min-width: 0;
}

.admin-select-col-idcard {
  color: #6b7280;
  font-size: 0.9rem;
}

.admin-select-col-gender {
  color: #9ca3af;
  font-size: 0.9rem;
}

.admin-select-col-action {
  text-align: center;
}

@media (max-width: 768px) {
  .admin-progress-steps {
    overflow-x: auto;
  }

  .admin-step-label {
    font-size: 0.75rem;
  }

  .admin-unit-info {
    grid-template-columns: 1fr;
  }

  .admin-contest-selector {
    flex-direction: column;
  }

  .admin-contest-select {
    width: 100%;
  }

  .admin-registered-athlete-item {
    flex-direction: column;
    align-items: flex-start;
    gap: 1rem;
  }

  .admin-athlete-select-header,
  .admin-athlete-select-row {
    grid-template-columns: 1fr 1fr 60px 50px;
    font-size: 0.8rem;
  }

  .admin-select-col-idcard {
    display: none;
  }

  .admin-contest-row {
    grid-template-columns: 1fr 1fr 60px;
    font-size: 0.85rem;
  }

  .admin-contest-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 0.5rem;
  }

  .admin-delete-contest-btn {
    margin-right: 0;
    margin-left: 0.9rem;
  }
}

@media (prefers-reduced-motion: reduce) {
  .admin-signup-modal-motion-enter-active, .admin-signup-modal-motion-leave-active,
  .admin-signup-modal-motion-enter-active .admin-signup-modal, .admin-signup-modal-motion-leave-active .admin-signup-modal,
  .admin-signup-step-enter-active, .admin-signup-step-leave-active { transition: opacity 120ms var(--ease-out); }
  .admin-signup-modal-motion-enter-from .admin-signup-modal, .admin-signup-modal-motion-leave-to .admin-signup-modal,
  .admin-signup-step-enter-from, .admin-signup-step-leave-to { transform: none; }
  .admin-triangle { transition: none; }
  .admin-nav-btn:hover { transform: none; box-shadow: none; }
  .admin-complete-icon { animation: admin-completion-mark-reduced var(--duration-base) var(--ease-out) both; }
}

@keyframes admin-completion-mark-reduced { from { opacity: 0; } to { opacity: 1; } }
</style>
