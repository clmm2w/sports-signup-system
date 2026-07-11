<script setup>
import { computed, ref, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { eventApi, signupApi, contestGroupApi, contestGroupItemApi, contestApi, coachApi, signupDetailApi, signupCoachApi, athleteApi, eventUnitParticipationApi } from '../../utils/api'
import { useAuth } from '../../composables/useAuth'
import { getRegistrationHomePath } from '../../utils/authNavigation'
import { getBirthdateForAgeGroup, getIdCardError } from '../../utils/idCard'
import { buildContestDisplayGroups } from '../../utils/projectCatalog'
import { useEventRegulation } from '../../composables/useEventRegulation'

const route = useRoute()
const router = useRouter()
const { currentUser, isAuthenticated } = useAuth()
const { formatFileSize, formatUploadedAt, previewRegulation } = useEventRegulation()

const selectedId = ref(route.params.eventId || 1)
const eventData = ref(null)
const contestGroups = ref([])
const loading = ref(false)
const events = ref([])
const eventParticipation = ref(null)

async function openEventRegulation() {
  if (!eventData.value?.id || !eventData.value?.hasRegulation) return
  try {
    await previewRegulation(eventData.value.id, eventData.value.regulationFileName)
  } catch (error) {
    alert(error.message || '赛事规程打开失败，请稍后重试')
  }
}

async function loadEventData(eventId) {
  loading.value = true
  try {
    const response = await eventApi.getDetail(eventId)
    eventData.value = {
      ...response.data,
      signupPeriod: response.data.signupStart ? `${response.data.signupStart.split('T')[0]} 至 ${response.data.signupEnd.split('T')[0]}` : '未知',
      gamePeriod: response.data.gameStart ? `${response.data.gameStart.split('T')[0]} 至 ${response.data.gameEnd.split('T')[0]}` : '未知',
    }

    const [groupRes, contestRes] = await Promise.all([
      contestGroupApi.getList({ eventId: eventId }),
      contestApi.getList(eventId)
    ])

    contestGroups.value = buildContestDisplayGroups(groupRes.data || [], contestRes.data || [])

    openKeys.value = new Set(contestGroups.value.map((g) => g.key));
  } catch (error) {
    console.error('获取赛事详情失败:', error)
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  try {
    const listResponse = await eventApi.getList()
    events.value = listResponse.data
    await loadEventData(selectedId.value)
    await loadParticipationStatus()
  } catch (error) {
    console.error('初始化失败:', error)
  }
})

watch(selectedId, async (newId) => {
  await loadEventData(newId)
  await loadParticipationStatus()
});

const isInSignupPeriod = computed(() => {
  if (!eventData.value || !eventData.value.signupStart || !eventData.value.signupEnd) {
    return false
  }

  const now = new Date();
  const signupStart = new Date(eventData.value.signupStart);
  const signupEnd = new Date(eventData.value.signupEnd);

  return now >= signupStart && now <= signupEnd;
});

const canSignup = computed(() => {
  return isInSignupPeriod.value && eventData.value?.auditStatus === 'approved' && eventData.value?.status === 'open';
});

const canConfirmParticipation = computed(() => {
  if (!eventData.value || eventData.value.auditStatus !== 'approved') return false
  if (!eventData.value.signupEnd) return true
  return new Date() <= new Date(eventData.value.signupEnd)
})

const currentUnit = computed(() => currentUser.value?.unit || null)

const isUnitAdmin = computed(() => {
  const user = currentUser.value
  return user?.role === 'user' && user?.unitId && (user.userType === 'unit_admin' || !user.userType)
})

const participationStatus = computed(() => eventParticipation.value?.status || 'none')

const isParticipationConfirmed = computed(() => participationStatus.value === 'confirmed')

const participationButtonText = computed(() => {
  if (isParticipationConfirmed.value) return '已确认参加'
  if (participationStatus.value === 'cancelled') return '重新确认参加'
  return '确认参加'
})

async function loadParticipationStatus() {
  eventParticipation.value = null
  if (!selectedId.value || !isUnitAdmin.value || !currentUnit.value?.id) return

  try {
    const response = await eventUnitParticipationApi.getMyUnit()
    eventParticipation.value = (response.data || []).find(item =>
      Number(item.eventId) === Number(selectedId.value)
    ) || null
  } catch (error) {
    console.error('加载参赛确认状态失败:', error)
  }
}

async function confirmCurrentParticipation() {
  if (!isAuthenticated.value) {
    router.push('/login')
    return
  }

  if (!isUnitAdmin.value || !currentUnit.value?.id) {
    alert('只有单位管理员可以确认参加赛事')
    return
  }

  if (!canConfirmParticipation.value) {
    alert('当前赛事暂不能确认参加')
    return
  }

  loading.value = true
  try {
    const response = await eventUnitParticipationApi.confirm({
      eventId: Number(selectedId.value),
      unitId: Number(currentUnit.value.id)
    })
    eventParticipation.value = response.data
    alert('已确认参加赛事')
  } catch (error) {
    console.error('确认参赛失败:', error)
    alert(error?.message || '确认参赛失败，请稍后再试')
  } finally {
    loading.value = false
  }
}

watch(currentUser, () => {
  loadParticipationStatus()
});


const openKeys = ref(new Set());

function isOpen(key) {
  return openKeys.value.has(key);
}

function goBack() {
  router.replace(getRegistrationHomePath(currentUser.value));
}

function toggleGroup(key) {
  const next = new Set(openKeys.value);
  if (next.has(key)) {
    next.delete(key);
  } else {
    next.add(key);
  }
  openKeys.value = next;
}

const showSignupModal = ref(false)
const isSignupFullscreen = ref(false)
const lockedBodyScrollY = ref(0)
let previousBodyStyles = null
const currentStep = ref(1)

const signupUnits = ref([])
const selectedUnit = ref(null)
const headCoaches = ref([])
const leaders = ref([])
const staff = ref([])
const athletes = ref([])
const signupContestGroups = ref([])
const signupContests = ref([])
const signupContestGroupItems = ref([])
const signupItems = ref([])
const athleteTypes = [
  { label: '个人', value: 'individual' },
  { label: '团队', value: 'team' },
  { label: '混双', value: 'mixed' }
]
const selectedSignupType = ref('individual')
const selectedEventAthleteIds = ref([])
const eventAthleteSearch = ref('')
const eventAthleteGenderFilter = ref('')
const athleteSearch = ref('')
const athleteGenderFilter = ref('')
const draftMemberIds = ref([])
const draftContestId = ref('')
const draftGroupId = ref('')
const draftItemName = ref('')
const draftContestIds = ref([])
const draftProjectChoices = ref({})
const draftParticipantName = ref('')

const filteredAthletes = computed(() => {
  const keyword = athleteSearch.value.trim().toLowerCase()
  return selectedEventAthletes.value.filter(athlete => {
    const genderMatched = !athleteGenderFilter.value || athlete.gender === athleteGenderFilter.value
    const keywordMatched = !keyword ||
      String(athlete.name || '').toLowerCase().includes(keyword) ||
      String(athlete.idCard || '').toLowerCase().includes(keyword) ||
      String(athlete.phone || '').toLowerCase().includes(keyword)
    return genderMatched && keywordMatched
  })
})

const filteredEventAthletes = computed(() => {
  const keyword = eventAthleteSearch.value.trim().toLowerCase()
  return athletes.value.filter(athlete => {
    const genderMatched = !eventAthleteGenderFilter.value || athlete.gender === eventAthleteGenderFilter.value
    const keywordMatched = !keyword ||
      String(athlete.name || '').toLowerCase().includes(keyword) ||
      String(athlete.idCard || '').toLowerCase().includes(keyword) ||
      String(athlete.phone || '').toLowerCase().includes(keyword)
    return genderMatched && keywordMatched
  })
})

const selectedEventAthletes = computed(() => {
  const selectedIds = new Set(selectedEventAthleteIds.value.map(id => Number(id)))
  return athletes.value.filter(athlete => selectedIds.has(Number(athlete.id)))
})

const selectedDraftAthletes = computed(() => {
  return draftMemberIds.value
    .map(id => getAthleteById(id))
    .filter(Boolean)
})

const draftContests = computed(() => {
  return signupContests.value.filter(contest =>
    getDraftGroupsByContest(contest.id).some(group => getDraftLevelsForGroup(group).length > 0)
  )
})

const draftProjectForms = computed(() => {
  return draftContestIds.value
    .map(contestId => {
      const contest = draftContests.value.find(item => Number(item.id) === Number(contestId))
      if (!contest) return null
      const groups = getDraftGroupsByContest(contest.id)
      const choice = getDraftProjectChoice(contest.id)
      const selectedGroup = groups.find(group => Number(group.id) === Number(choice.groupId)) || null
      const levels = selectedGroup ? getDraftLevelsForGroup(selectedGroup) : []
      return {
        contest,
        groups,
        choice,
        selectedGroup,
        levels
      }
    })
    .filter(Boolean)
})

const draftGroups = computed(() => {
  return getDraftGroupsByContest(draftContestId.value)
})

const draftGroupHint = computed(() => {
  if (selectedDraftAthletes.value.length === 0) return '请先从左侧选择参赛成员'
  const invalidMembers = selectedDraftAthletes.value.filter(member => getIdCardError(member.idCard))
  if (invalidMembers.length > 0) {
    return `以下运动员身份证号无效，无法自动匹配项目级别：${invalidMembers.map(member => member.name || '未命名').join('、')}`
  }
  if (draftContestId.value && draftGroups.value.length === 0) {
    return '当前项目没有匹配该运动员年龄的项目级别'
  }
  return ''
})

const draftLevels = computed(() => {
  if (!draftGroupId.value) return []
  const group = signupContestGroups.value.find(item => item.id === Number(draftGroupId.value))
  if (!group) return []

  return getDraftLevelsForGroup(group)
})

function getDraftGroupsByContest(contestId = '') {
  const baseGroups = contestId
    ? signupContestGroups.value.filter(group => group.contestId === Number(contestId))
    : signupContestGroups.value
  const members = selectedDraftAthletes.value
  if (members.length === 0) return baseGroups

  const birthdates = members.map(member => getBirthdateForAgeGroup(member)).filter(Boolean)
  if (birthdates.length !== members.length) return []

  return baseGroups.filter(group => {
    const range = parseGroupYearRange(group.years)
    if (!range) return true
    return birthdates.every(birthdate => birthdate >= range.start && birthdate <= range.end)
  })
}

function getDraftLevelsForGroup(group) {
  const scopeSet = getDraftGenderScopes()
  const groupItems = signupContestGroupItems.value.filter(item =>
    Number(item.contestGroupId) === Number(group.id)
  )
  const typedItems = groupItems.filter(item =>
    item.signupType === selectedSignupType.value &&
    scopeSet.has(item.genderScope)
  )
  if (typedItems.length > 0) {
    return Array.from(new Set(typedItems.flatMap(item => splitItems(item.itemName))))
  }
  if (groupItems.length > 0) {
    return []
  }
  if (selectedSignupType.value !== 'individual') {
    return []
  }

  const fallbackItems = []
  if (scopeSet.has('male') || scopeSet.has('all') || scopeSet.has('mixed')) {
    fallbackItems.push(...splitItems(group.maleItems))
  }
  if (scopeSet.has('female') || scopeSet.has('all') || scopeSet.has('mixed')) {
    fallbackItems.push(...splitItems(group.femaleItems))
  }
  return Array.from(new Set(fallbackItems))
}

function getDraftProjectChoice(contestId) {
  return draftProjectChoices.value[String(contestId)] || { groupId: '', itemName: '' }
}

function getDefaultDraftGroupId(contestId) {
  const groups = getDraftGroupsByContest(contestId)
  const compatibleGroup = groups.find(group => getDraftLevelsForGroup(group).length > 0)
  return compatibleGroup?.id || groups[0]?.id || ''
}

function normalizeDraftProjectChoices() {
  const availableContestIds = new Set(draftContests.value.map(contest => Number(contest.id)))
  draftContestIds.value = draftContestIds.value.filter(contestId => availableContestIds.has(Number(contestId)))

  const nextChoices = {}
  draftContestIds.value.forEach(contestId => {
    const key = String(contestId)
    const groups = getDraftGroupsByContest(contestId)
    const current = draftProjectChoices.value[key] || { groupId: '', itemName: '' }
    let groupId = current.groupId
    if (!groupId || !groups.some(group => Number(group.id) === Number(groupId))) {
      groupId = getDefaultDraftGroupId(contestId)
    }
    const group = groups.find(item => Number(item.id) === Number(groupId))
    const levels = group ? getDraftLevelsForGroup(group) : []
    const itemName = levels.includes(current.itemName) ? current.itemName : ''
    nextChoices[key] = { groupId, itemName }
  })
  draftProjectChoices.value = nextChoices
}

function isDraftContestSelected(contestId) {
  return draftContestIds.value.some(id => Number(id) === Number(contestId))
}

function isDraftProjectDisabled(contestId) {
  if (selectedDraftAthletes.value.length === 0) return false
  const athleteIds = selectedDraftAthletes.value.map(member => member.id)
  return Boolean(findDuplicateProject(selectedSignupType.value, athleteIds, contestId))
}

function toggleDraftContest(contestId) {
  if (isDraftProjectDisabled(contestId)) {
    const contestName = getContestName(contestId)
    alert(`这个参赛主体已经报名过「${contestName}」，不能重复报名同一个项目。如需调整，请先删除清单里的原报名项。`)
    return
  }
  const existingIndex = draftContestIds.value.findIndex(id => Number(id) === Number(contestId))
  if (existingIndex >= 0) {
    draftContestIds.value.splice(existingIndex, 1)
    const nextChoices = { ...draftProjectChoices.value }
    delete nextChoices[String(contestId)]
    draftProjectChoices.value = nextChoices
    return
  }
  draftContestIds.value.push(contestId)
  normalizeDraftProjectChoices()
}

function setDraftProjectGroup(contestId, groupId) {
  const key = String(contestId)
  draftProjectChoices.value = {
    ...draftProjectChoices.value,
    [key]: { groupId, itemName: '' }
  }
}

function setDraftProjectItem(contestId, itemName) {
  const key = String(contestId)
  const current = getDraftProjectChoice(contestId)
  draftProjectChoices.value = {
    ...draftProjectChoices.value,
    [key]: { ...current, itemName }
  }
}

const groupedSignupItems = computed(() => {
  const map = new Map()
  signupItems.value.forEach(item => {
    const key = `${item.signupType}|${item.participantName}|${item.athleteIds.join(',')}`
    if (!map.has(key)) {
      map.set(key, {
        key,
        signupType: item.signupType,
        participantName: item.participantName,
        participantNumber: item.participantNumber,
        members: item.members,
        items: []
      })
    }
    map.get(key).items.push(item)
  })
  return Array.from(map.values())
})

function splitItems(value) {
  return String(value || '').split(/[,，、;；\n\r]+/).map(item => item.trim()).filter(Boolean)
}

function parseGroupYearRange(value) {
  const dates = String(value || '').match(/\d{4}-\d{1,2}-\d{1,2}/g)
  if (!dates || dates.length < 2) return null
  const normalize = (date) => {
    const [year, month, day] = date.split('-')
    return `${year}-${month.padStart(2, '0')}-${day.padStart(2, '0')}`
  }
  return {
    start: normalize(dates[0]),
    end: normalize(dates[1])
  }
}

function getAthleteById(id) {
  return athletes.value.find(athlete => Number(athlete.id) === Number(id))
}

function getContestName(contestId) {
  return signupContests.value.find(contest => Number(contest.id) === Number(contestId))?.name || '-'
}

function getGroupName(groupId) {
  return signupContestGroups.value.find(group => Number(group.id) === Number(groupId))?.name || '-'
}

function getSignupTypeLabel(type) {
  if (type === 'team') return '团队'
  if (type === 'mixed') return '混双'
  return '个人'
}

function getNumberLabel(type) {
  return type === 'individual' ? '运动员号' : '队伍号'
}

function isAthleteInfoMissing(athlete) {
  return !athlete?.name || !athlete?.idCard || !athlete?.gender || Boolean(getIdCardError(athlete?.idCard))
}

function isAthleteInDraft(athleteId) {
  return draftMemberIds.value.some(id => Number(id) === Number(athleteId))
}

function isAthleteInSignupItems(athleteId) {
  return signupItems.value.some(item => item.athleteIds.some(id => Number(id) === Number(athleteId)))
}

function getAthleteStatus(athlete) {
  if (!athlete?.name || !athlete?.idCard || !athlete?.gender) return '信息缺失'
  if (getIdCardError(athlete.idCard)) return '身份证无效'
  if (isAthleteInDraft(athlete.id)) return '已选择'
  if (isAthleteInSignupItems(athlete.id)) return '已在清单'
  return '未报名'
}

function isAthleteSelectedForEvent(athleteId) {
  return selectedEventAthleteIds.value.some(id => Number(id) === Number(athleteId))
}

function toggleEventAthlete(athleteId) {
  const existing = selectedEventAthleteIds.value.findIndex(id => Number(id) === Number(athleteId))
  if (existing >= 0) {
    if (isAthleteInSignupItems(athleteId)) {
      const confirmed = confirm('该运动员已经存在于报名项目清单中，取消选择会同步删除相关报名项目，确定继续吗？')
      if (!confirmed) return
      signupItems.value = signupItems.value.filter(item => !item.athleteIds.some(id => Number(id) === Number(athleteId)))
    }
    selectedEventAthleteIds.value.splice(existing, 1)
    removeDraftMember(athleteId)
    return
  }
  selectedEventAthleteIds.value.push(athleteId)
}

function selectAllFilteredEventAthletes() {
  const next = new Set(selectedEventAthleteIds.value.map(id => Number(id)))
  filteredEventAthletes.value.forEach(athlete => next.add(Number(athlete.id)))
  selectedEventAthleteIds.value = Array.from(next)
}

function areAllFilteredEventAthletesSelected() {
  return filteredEventAthletes.value.length > 0 &&
    filteredEventAthletes.value.every(athlete => isAthleteSelectedForEvent(athlete.id))
}

function toggleAllFilteredEventAthletes(event) {
  const checked = event.target.checked
  if (checked) {
    selectAllFilteredEventAthletes()
    return
  }
  const filteredIds = new Set(filteredEventAthletes.value.map(athlete => Number(athlete.id)))
  const usedIds = new Set(signupItems.value.flatMap(item => item.athleteIds.map(id => Number(id))))
  const removingUsed = Array.from(filteredIds).some(id => usedIds.has(id))
  if (removingUsed) {
    const confirmed = confirm('当前结果中有运动员已经存在于报名项目清单中，取消全选会同步删除相关报名项目，确定继续吗？')
    if (!confirmed) {
      event.target.checked = true
      return
    }
    signupItems.value = signupItems.value.filter(item => !item.athleteIds.some(id => filteredIds.has(Number(id))))
  }
  selectedEventAthleteIds.value = selectedEventAthleteIds.value.filter(id => !filteredIds.has(Number(id)))
  draftMemberIds.value = draftMemberIds.value.filter(id => isAthleteSelectedForEvent(id))
}

function switchSignupType(type) {
  selectedSignupType.value = type
  resetDraft(false)
}

function toggleDraftMember(athleteId) {
  const athlete = getAthleteById(athleteId)
  if (!athlete) return
  const existingIndex = draftMemberIds.value.findIndex(id => Number(id) === Number(athleteId))
  if (existingIndex >= 0) {
    draftMemberIds.value.splice(existingIndex, 1)
    draftItemName.value = ''
    normalizeDraftProjectChoices()
    return
  }
  if (selectedSignupType.value === 'individual') {
    draftMemberIds.value = [athleteId]
  } else if (selectedSignupType.value === 'mixed') {
    if (draftMemberIds.value.length >= 2) {
      alert('混双只能选择 2 名运动员')
      return
    }
    draftMemberIds.value.push(athleteId)
  } else {
    draftMemberIds.value.push(athleteId)
  }
  draftItemName.value = ''
  normalizeDraftProjectChoices()
}

function removeDraftMember(athleteId) {
  draftMemberIds.value = draftMemberIds.value.filter(id => Number(id) !== Number(athleteId))
  draftItemName.value = ''
  normalizeDraftProjectChoices()
}

function getDraftGenderScopes() {
  const scopes = new Set(['all'])
  if (selectedSignupType.value === 'mixed') {
    scopes.add('mixed')
    return scopes
  }
  const members = selectedDraftAthletes.value
  if (members.length === 0) {
    scopes.add('male')
    scopes.add('female')
    return scopes
  }
  const allMale = members.every(member => member.gender === '男')
  const allFemale = members.every(member => member.gender === '女')
  if (allMale) scopes.add('male')
  if (allFemale) scopes.add('female')
  return scopes
}

function getDefaultParticipantName(type, members) {
  const names = members.map(member => member.name).filter(Boolean).join('、')
  if (type === 'team') return `团队-${names}`
  if (type === 'mixed') return `混双-${names}`
  return names
}

function validateDraft() {
  const members = selectedDraftAthletes.value
  if (members.length === 0) {
    alert('请先从左侧选择运动员')
    return false
  }
  if (members.some(isAthleteInfoMissing)) {
    alert('有运动员信息缺失或身份证号无效，请先补全姓名、性别和有效身份证号')
    return false
  }
  if (selectedSignupType.value === 'individual' && members.length !== 1) {
    alert('个人报名必须选择 1 名运动员')
    return false
  }
  if (selectedSignupType.value === 'team' && members.length < 2) {
    alert('团队报名至少需要 2 名运动员')
    return false
  }
  if (selectedSignupType.value === 'mixed') {
    const maleCount = members.filter(member => member.gender === '男').length
    const femaleCount = members.filter(member => member.gender === '女').length
    if (members.length !== 2 || maleCount !== 1 || femaleCount !== 1) {
      alert('混双必须选择 1 名男运动员和 1 名女运动员')
      return false
    }
  }
  if (draftContestIds.value.length === 0) {
    alert('请先选择要报名的项目')
    return false
  }
  return true
}

function getRosterKey(athleteIds) {
  return athleteIds.map(id => Number(id)).sort((a, b) => a - b).join(',')
}

function findDuplicateProject(signupType, athleteIds, contestId) {
  const rosterKey = getRosterKey(athleteIds)
  return signupItems.value.find(item =>
    item.signupType === signupType &&
    Number(item.contestId) === Number(contestId) &&
    getRosterKey(item.athleteIds) === rosterKey
  )
}

function addSignupItem() {
  if (!validateDraft()) return
  const members = selectedDraftAthletes.value
  const athleteIds = members.map(member => member.id)
  const participantName = (draftParticipantName.value || '').trim() || getDefaultParticipantName(selectedSignupType.value, members)
  normalizeDraftProjectChoices()

  const nextItems = []
  for (const form of draftProjectForms.value) {
    if (!form.choice.groupId || !form.choice.itemName) {
      alert(`请为「${form.contest.name}」选择组别和级别`)
      return
    }
    if (!form.groups.some(group => Number(group.id) === Number(form.choice.groupId))) {
      alert(`「${form.contest.name}」与所选运动员年龄不匹配，请重新选择`)
      return
    }
    const duplicate = findDuplicateProject(selectedSignupType.value, athleteIds, form.contest.id)
    if (duplicate) {
      alert(`这个参赛主体已经报名过「${duplicate.contestName}」，不能重复报名同一个项目。如需调整组别或级别，请先删除原报名项后再添加。`)
      return
    }
    nextItems.push({
      id: `${Date.now()}-${Math.random().toString(36).slice(2)}-${form.contest.id}`,
      signupType: selectedSignupType.value,
      participantName,
      participantNumber: '提交后生成',
      athleteIds,
      members: members.map(member => ({
        athleteId: member.id,
        name: member.name,
        gender: member.gender,
        idCard: member.idCard,
        phone: member.phone
      })),
      contestId: Number(form.contest.id),
      contestName: form.contest.name,
      contestGroupId: Number(form.choice.groupId),
      groupName: getGroupName(form.choice.groupId),
      item: form.choice.itemName
    })
  }

  signupItems.value.push(...nextItems)
  resetDraft(true)
}

function removeSignupItem(id) {
  signupItems.value = signupItems.value.filter(item => item.id !== id)
}

function resetDraft(keepType = true) {
  if (!keepType) {
    draftContestId.value = ''
    draftGroupId.value = ''
    draftContestIds.value = []
    draftProjectChoices.value = {}
  }
  draftMemberIds.value = []
  draftItemName.value = ''
  draftContestIds.value = []
  draftProjectChoices.value = {}
  draftParticipantName.value = ''
}

function validateSignupItems() {
  if (signupItems.value.length === 0) {
    alert('请至少添加一个报名项目')
    return false
  }
  return true
}

function validateEventAthletes() {
  if (selectedEventAthleteIds.value.length === 0) {
    alert('请先选择本次赛事要报名的运动员')
    return false
  }
  const missingAthletes = selectedEventAthletes.value.filter(isAthleteInfoMissing)
  if (missingAthletes.length > 0) {
    alert('已选择的运动员中存在信息缺失或身份证号无效，请先补全姓名、性别和有效身份证号')
    return false
  }
  return true
}

function autoSelectDraftGroup() {
  if (draftContestId.value && !draftContests.value.some(contest => Number(contest.id) === Number(draftContestId.value))) {
    draftContestId.value = ''
    draftGroupId.value = ''
    draftItemName.value = ''
  }

  if (!draftContestId.value && selectedDraftAthletes.value.length > 0 && draftContests.value.length > 0) {
    draftContestId.value = draftContests.value[0].id
  }

  if (draftGroupId.value && !draftGroups.value.some(group => Number(group.id) === Number(draftGroupId.value))) {
    draftGroupId.value = ''
    draftItemName.value = ''
  }

  if (!draftGroupId.value && draftContestId.value && selectedDraftAthletes.value.length > 0 && draftGroups.value.length > 0) {
    const compatibleGroup = draftGroups.value.find(group => getDraftLevelsForGroup(group).length > 0)
    draftGroupId.value = (compatibleGroup || draftGroups.value[0]).id
  }
}

function handleDraftContestChange() {
  draftGroupId.value = ''
  draftItemName.value = ''
  autoSelectDraftGroup()
}

watch([draftContestId, selectedSignupType, selectedDraftAthletes, signupContestGroups], () => {
  autoSelectDraftGroup()
}, { deep: true })

watch([selectedSignupType, selectedDraftAthletes, signupContestGroups, signupContestGroupItems], () => {
  normalizeDraftProjectChoices()
}, { deep: true })

async function loadExistingSignupItems() {
  try {
    const signupsRes = await signupApi.getByEventId(selectedId.value)
    const existingSignup = (signupsRes.data || [])
      .filter(item => Number(item.unitId) === Number(selectedUnit.value?.id))
      .sort((a, b) => Number(b.id) - Number(a.id))[0]
    if (!existingSignup) return

    const [detailRes, coachRes] = await Promise.all([
      signupDetailApi.getBySignupId(existingSignup.id),
      signupCoachApi.getBySignupId(existingSignup.id)
    ])

    const checkedCoachIds = new Set((coachRes.data || []).map(item => Number(item.coachId)))
    ;[headCoaches.value, leaders.value, staff.value].forEach(list => {
      list.forEach(member => {
        member.checked = checkedCoachIds.has(Number(member.id))
      })
    })

    signupItems.value = (detailRes.data || []).map(detail => {
      const members = (detail.members && detail.members.length > 0)
        ? detail.members
        : [getAthleteById(detail.athleteId)].filter(Boolean).map(athlete => ({
            athleteId: athlete.id,
            name: athlete.name,
            gender: athlete.gender,
            idCard: athlete.idCard,
            phone: athlete.phone,
            photoUrl: athlete.photoUrl || ''
          }))
      members.forEach(member => {
        if (!member.photoUrl) {
          member.photoUrl = getAthleteById(member.athleteId)?.photoUrl || ''
        }
      })
      const group = signupContestGroups.value.find(item => Number(item.id) === Number(detail.contestGroupId))
      return {
        id: `existing-${detail.id}`,
        detailId: detail.id,
        participantId: detail.participantId,
        signupType: detail.signupType || 'individual',
        participantName: detail.participantName || getDefaultParticipantName(detail.signupType || 'individual', members.map(member => ({
          name: member.name,
          gender: member.gender
        }))),
        participantNumber: detail.participantNumber || detail.athleteNumber || '已生成',
        athleteIds: members.map(member => member.athleteId).filter(Boolean),
        members,
        contestId: group?.contestId,
        contestName: getContestName(group?.contestId),
        contestGroupId: detail.contestGroupId,
        groupName: getGroupName(detail.contestGroupId),
        item: detail.item
      }
    })
    const existingAthleteIds = new Set(selectedEventAthleteIds.value.map(id => Number(id)))
    signupItems.value.forEach(item => {
      item.athleteIds.forEach(id => existingAthleteIds.add(Number(id)))
    })
    selectedEventAthleteIds.value = Array.from(existingAthleteIds)
  } catch (error) {
    console.error('加载已有报名失败:', error)
  }
}

async function findCurrentUnitSignup() {
  if (!selectedId.value || !selectedUnit.value?.id) return null
  const signupsRes = await signupApi.getByEventId(selectedId.value)
  return (signupsRes.data || [])
    .filter(item => Number(item.unitId) === Number(selectedUnit.value.id))
    .sort((a, b) => Number(b.id) - Number(a.id))[0] || null
}

async function loadTeamMembersForUnit(unitId) {
  try {
    const res = await coachApi.getList({ unitId })
    const members = res.data || []
    headCoaches.value = members.filter(m => m.role === '教练').map(m => ({ ...m, checked: false }))
    leaders.value = members.filter(m => m.role === '领队').map(m => ({ ...m, checked: false }))
    staff.value = members.filter(m => m.role === '工作人员').map(m => ({ ...m, checked: false }))
  } catch (error) {
    console.error('加载带队成员失败:', error)
  }
}

async function loadAthletesForUnit(unitId) {
  try {
    const res = await athleteApi.getList({ unitId })
    athletes.value = (res.data || []).map(item => ({
      id: item.id,
      name: item.name || '',
      gender: item.gender || '',
      idCard: item.idCard || '',
      phone: item.phone || '',
      photoUrl: item.photoUrl || ''
    }))
  } catch (error) {
    console.error('加载报名候选运动员失败:', error)
    athletes.value = []
    alert(error?.message || '加载报名候选运动员失败')
  }
}

async function openSignup() {
  if (!isAuthenticated.value) {
    router.push('/login')
    return
  }

  if (eventData.value?.auditStatus !== 'approved') {
    alert('赛事尚未审核通过，无法报名')
    return
  }

  if (!isInSignupPeriod.value) {
    alert('当前不在报名时间范围内，无法报名')
    return
  }

  if (!currentUser.value?.unit) {
    alert('您还没有绑定单位，请先绑定单位后再报名')
    return
  }

  signupUnits.value = [currentUser.value.unit]
  selectedUnit.value = currentUser.value.unit

  try {
    await loadParticipationStatus()
    if (!isParticipationConfirmed.value) {
      alert('本单位尚未确认参加该赛事，请先点击报名按钮旁的“确认参加”')
      return
    }
  } catch (error) {
    console.error('检查参赛确认失败:', error)
    alert(error?.message || '检查参赛确认失败，请稍后再试')
    return
  }

  try {
    const existingSignup = await findCurrentUnitSignup()
    if (existingSignup) {
      alert('该单位已报名此赛事，不能重复进入报名流程。请先到单位详情中撤回原报名后再重新报名。')
      return
    }
  } catch (error) {
    console.error('检查已有报名失败:', error)
    alert(error?.message || '检查已有报名失败，请稍后再试')
    return
  }

  if (selectedId.value) {
    try {
      const [groupRes, contestRes, itemRes] = await Promise.all([
        contestGroupApi.getList({ eventId: selectedId.value }),
        contestApi.getList(selectedId.value),
        contestGroupItemApi.getList({ eventId: selectedId.value })
      ])
      signupContestGroups.value = groupRes.data || []
      signupContests.value = contestRes.data || []
      signupContestGroupItems.value = itemRes.data || []
    } catch (error) {
      console.error('加载数据失败:', error)
      signupContestGroups.value = []
      signupContests.value = []
      signupContestGroupItems.value = []
    }
  }

  signupItems.value = []
  resetDraft(false)
  await loadTeamMembersForUnit(currentUser.value.unit.id)
  await loadAthletesForUnit(currentUser.value.unit.id)

  showSignupModal.value = true
  isSignupFullscreen.value = true
  currentStep.value = 1
}

function closeSignup() {
  showSignupModal.value = false
  isSignupFullscreen.value = false
  currentStep.value = 1
  selectedUnit.value = null
  headCoaches.value = []
  leaders.value = []
  staff.value = []
  athletes.value = []
  selectedEventAthleteIds.value = []
  eventAthleteSearch.value = ''
  eventAthleteGenderFilter.value = ''
  signupItems.value = []
  signupContestGroupItems.value = []
  resetDraft(false)
}

function toggleSignupFullscreen() {
  isSignupFullscreen.value = !isSignupFullscreen.value
}

function expandSignupDetails() {
  isSignupFullscreen.value = true
}

function lockBodyScroll() {
  if (previousBodyStyles) return
  lockedBodyScrollY.value = window.scrollY || document.documentElement.scrollTop || 0
  previousBodyStyles = {
    position: document.body.style.position,
    top: document.body.style.top,
    left: document.body.style.left,
    right: document.body.style.right,
    width: document.body.style.width,
    overflow: document.body.style.overflow
  }
  document.body.style.position = 'fixed'
  document.body.style.top = `-${lockedBodyScrollY.value}px`
  document.body.style.left = '0'
  document.body.style.right = '0'
  document.body.style.width = '100%'
  document.body.style.overflow = 'hidden'
}

function unlockBodyScroll() {
  if (!previousBodyStyles) return
  const restoreY = lockedBodyScrollY.value
  document.body.style.position = previousBodyStyles.position
  document.body.style.top = previousBodyStyles.top
  document.body.style.left = previousBodyStyles.left
  document.body.style.right = previousBodyStyles.right
  document.body.style.width = previousBodyStyles.width
  document.body.style.overflow = previousBodyStyles.overflow
  previousBodyStyles = null
  window.scrollTo(0, restoreY)
}

watch(showSignupModal, (visible) => {
  if (visible) {
    lockBodyScroll()
  } else {
    unlockBodyScroll()
  }
})

onUnmounted(() => {
  unlockBodyScroll()
})

function selectUnit(unit) {
  selectedUnit.value = unit
}

function toggleHeadCoach(coach) {
  coach.checked = !coach.checked
}

function toggleLeader(leader) {
  leader.checked = !leader.checked
}

function toggleStaff(staffMember) {
  staffMember.checked = !staffMember.checked
}

function nextStep() {
  // 步骤1：选择单位
  if (currentStep.value === 1) {
    if (!selectedUnit.value) {
      alert('请选择单位')
      return
    }
  }

  // 步骤2：录入领队及教练（可选，但建议至少选择一个）
  if (currentStep.value === 2) {
    const hasSelectedCoach = headCoaches.value.some(c => c.checked) ||
      leaders.value.some(l => l.checked) ||
      staff.value.some(s => s.checked)
    if (!hasSelectedCoach) {
      const confirmed = confirm('您还没有选择任何带队成员，确定要继续吗？')
      if (!confirmed) return
    }
  }

  if (currentStep.value === 3) {
    if (!validateEventAthletes()) {
      return
    }
  }

  if (currentStep.value === 4) {
    if (!validateSignupItems()) {
      return
    }
  }

  if (currentStep.value < 6) {
    currentStep.value++
  }
}

function prevStep() {
  if (currentStep.value > 1) {
    currentStep.value--
  }
}

async function submitSignup() {
  if (!selectedId.value || !selectedUnit.value) {
    alert('请先选择赛事和单位')
    return
  }

  if (!currentUser.value || !currentUser.value.id) {
    alert('请先登录')
    return
  }

  loading.value = true
  try {
    if (!validateSignupItems()) {
      loading.value = false
      return
    }

    const selectedCoaches = [
      ...headCoaches.value.filter(c => c.checked),
      ...leaders.value.filter(l => l.checked),
      ...staff.value.filter(s => s.checked)
    ]

    const signupData = {
      eventId: selectedId.value,
      unitId: selectedUnit.value.id,
      userId: currentUser.value.id,
      coachIds: selectedCoaches.map(coach => coach.id),
      items: signupItems.value.map(item => ({
        signupType: item.signupType,
        participantName: item.participantName,
        athleteIds: item.athleteIds,
        contestGroupId: item.contestGroupId,
        item: item.item
      }))
    }

    await signupApi.saveFull(signupData)

    alert('报名成功')
    currentStep.value = 6
  } catch (error) {
    console.error('提交报名失败:', error)
    alert(error?.message || '报名失败，请重试')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <main class="detail-page">
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级">←</button>
    <div class="backdrop backdrop-left" aria-hidden="true"></div>
    <div class="backdrop backdrop-right" aria-hidden="true"></div>

    <section class="layout">
      <header class="top-card glass">
        <h1>赛事主页</h1>
        <div class="event-picker">
          <label for="eventId">赛事名称</label>
          <select id="eventId" v-model="selectedId">
            <option v-for="item in events" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </div>
      </header>

      <section class="hero-card glass">
        <div class="hero-logo" aria-hidden="true">
          <img v-if="eventData?.coverUrl" :src="eventData.coverUrl" alt="" />
          <span v-else>赛事图</span>
        </div>
        <h2>{{ eventData?.name }}</h2>
        <div class="hero-meta">
          <span>◴ 开赛时间：{{ eventData?.date }}</span>
          <span>⌖ 赛事地址：{{ eventData?.location }}</span>
        </div>

        <div class="hero-actions">
          <button
            v-if="isUnitAdmin"
            type="button"
            class="participation-btn"
            :class="{ confirmed: isParticipationConfirmed, disabled: isParticipationConfirmed || !canConfirmParticipation || loading }"
            :disabled="isParticipationConfirmed || !canConfirmParticipation || loading"
            @click="confirmCurrentParticipation"
          >
            {{ participationButtonText }}
          </button>
          <button 
            type="button" 
            class="signup-btn" 
            :class="{ 'disabled': !canSignup }"
            :disabled="!canSignup"
            @click="openSignup"
          >
            {{ eventData?.auditStatus !== 'approved' ? '暂不可报名' : (eventData?.status === 'upcoming' ? '报名未开始' : (eventData?.status === 'open' ? '点击报名' : '报名已结束')) }}
          </button>
        </div>
      </section>

      <section class="info-grid">
        <article class="panel glass">
          <h3>组织机构</h3>
          <div class="field-grid">
            <p class="label">主办单位</p>
            <p class="value">{{ eventData?.host }}</p>
            <p class="label">承办单位</p>
            <p class="value">{{ eventData?.organizerNickname }}</p>
          </div>
        </article>

        <article class="panel glass">
          <h3>报名时间</h3>
          <div class="field-grid">
            <p class="label">报名时间</p>
            <p class="value">{{ eventData?.signupPeriod }}</p>
            <p class="label">比赛时间</p>
            <p class="value">{{ eventData?.gamePeriod }}</p>
            <p class="label">联系方式</p>
            <p class="value">{{ eventData?.contact }}</p>
          </div>
        </article>
      </section>

      <section class="public-regulation glass">
        <div>
          <h3>赛事规程</h3>
          <template v-if="eventData?.hasRegulation">
            <p class="public-regulation-name">{{ eventData.regulationFileName }}</p>
            <p class="public-regulation-meta">
              {{ formatFileSize(eventData.regulationFileSize) }} · {{ formatUploadedAt(eventData.regulationUploadedAt) }}
            </p>
          </template>
          <p v-else class="public-regulation-empty">暂无赛事规程</p>
        </div>
        <button v-if="eventData?.hasRegulation" type="button" class="regulation-preview-btn" @click="openEventRegulation">查看规程</button>
      </section>

      <section class="contest-section">
        <h3 class="section-title">竞技项目</h3>

        <article v-for="group in contestGroups" :key="group.key" class="contest-card glass">
          <button type="button" class="contest-head" @click="toggleGroup(group.key)">
            <span class="triangle" :class="{ closed: !isOpen(group.key) }">▼</span>
            <span>{{ group.title }}</span>
          </button>

          <div class="contest-table" v-show="isOpen(group.key)">
            <div v-for="row in group.rows" :key="`${group.key}-${row.name}`" class="contest-row">
              <div class="cell age">
                <p class="group-name">{{ row.name }}</p>
              </div>

              <div class="cell types">
                <p class="type-title">男子组</p>
                <p class="type-years">({{ row.maleYears }})</p>
                <p class="type-value">{{ row.male }}</p>
              </div>

              <div class="cell types">
                <p class="type-title">女子组</p>
                <p class="type-years">({{ row.femaleYears }})</p>
                <p class="type-value">{{ row.female }}</p>
              </div>
            </div>
          </div>
        </article>
      </section>
    </section>

    <div v-if="showSignupModal" class="modal-overlay" @click.self="closeSignup">
      <div class="signup-modal glass" :class="{ fullscreen: isSignupFullscreen }">
        <div class="modal-header">
          <h2>报名流程</h2>
          <div class="modal-header-actions">
            <button type="button" class="close-btn" @click="closeSignup" aria-label="关闭报名流程">×</button>
          </div>
        </div>

        <div class="progress-steps">
          <div class="step" :class="{ active: currentStep >= 1, completed: currentStep > 1 }">
            <div class="step-circle">1</div>
            <div class="step-label">选择单位</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 1 }"></div>
          <div class="step" :class="{ active: currentStep >= 2, completed: currentStep > 2 }">
            <div class="step-circle">2</div>
            <div class="step-label">录入领队及教练</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 2 }"></div>
          <div class="step" :class="{ active: currentStep >= 3, completed: currentStep > 3 }">
            <div class="step-circle">3</div>
            <div class="step-label">选择参赛运动员</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 3 }"></div>
          <div class="step" :class="{ active: currentStep >= 4, completed: currentStep > 4 }">
            <div class="step-circle">4</div>
            <div class="step-label">选手报名</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 4 }"></div>
          <div class="step" :class="{ active: currentStep >= 5, completed: currentStep > 5 }">
            <div class="step-circle">5</div>
            <div class="step-label">参赛选手</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 5 }"></div>
          <div class="step" :class="{ active: currentStep >= 6 }">
            <div class="step-circle">6</div>
            <div class="step-label">报名完成</div>
          </div>
        </div>

        <div class="modal-content" :class="{ 'signup-modal-content': currentStep === 4 }">
          <div v-if="currentStep === 1" class="step-content">
            <h3>选择单位</h3>
            <div v-if="signupUnits.length === 0" class="empty-state">
              <p>您还没有绑定单位，无法报名</p>
            </div>
            <div v-else class="unit-list">
              <div
                v-for="unit in signupUnits"
                :key="unit.id"
                class="unit-item"
                :class="{ selected: selectedUnit?.id === unit.id }"
                @click="selectUnit(unit)"
              >
                <div class="unit-info">
                  <div class="field">
                    <span class="field-label">名称</span>
                    <span class="field-value">{{ unit.name }}</span>
                  </div>
                  <div class="field">
                    <span class="field-label">地区</span>
                    <span class="field-value">{{ unit.area || '-' }}</span>
                  </div>
                  <div class="field">
                    <span class="field-label">类型</span>
                    <span class="field-value">{{ unit.type }}</span>
                  </div>
                </div>
                <div class="unit-check" v-if="selectedUnit?.id === unit.id">✓</div>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 2" class="step-content">
            <h3>选择带队成员</h3>
            <div class="member-section">
              <div class="section-header">
                <span class="section-title">教练</span>
              </div>
              <div class="member-list">
                <div v-for="coach in headCoaches" :key="coach.id" class="member-item">
                  <div class="roster-avatar">
                    <img v-if="coach.photoUrl" :src="coach.photoUrl" alt="" />
                    <span v-else>{{ (coach.name || '教').slice(0, 1) }}</span>
                  </div>
                  <div class="member-name">{{ coach.name }}</div>
                  <input type="checkbox" :checked="coach.checked" @change="toggleHeadCoach(coach)" />
                </div>
                <div v-if="headCoaches.length === 0" class="empty-tip">暂无教练</div>
              </div>
            </div>

            <div class="member-section">
              <div class="section-header">
                <span class="section-title">领队</span>
              </div>
              <div class="member-list">
                <div v-for="leader in leaders" :key="leader.id" class="member-item">
                  <div class="roster-avatar">
                    <img v-if="leader.photoUrl" :src="leader.photoUrl" alt="" />
                    <span v-else>{{ (leader.name || '领').slice(0, 1) }}</span>
                  </div>
                  <div class="member-name">{{ leader.name }}</div>
                  <input type="checkbox" :checked="leader.checked" @change="toggleLeader(leader)" />
                </div>
                <div v-if="leaders.length === 0" class="empty-tip">暂无领队</div>
              </div>
            </div>

            <div class="member-section">
              <div class="section-header">
                <span class="section-title">工作人员</span>
              </div>
              <div class="member-list">
                <div v-for="staffMember in staff" :key="staffMember.id" class="member-item">
                  <div class="roster-avatar">
                    <img v-if="staffMember.photoUrl" :src="staffMember.photoUrl" alt="" />
                    <span v-else>{{ (staffMember.name || '工').slice(0, 1) }}</span>
                  </div>
                  <div class="member-name">{{ staffMember.name }}</div>
                  <input type="checkbox" :checked="staffMember.checked" @change="toggleStaff(staffMember)" />
                </div>
                <div v-if="staff.length === 0" class="empty-tip">暂无工作人员</div>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 3" class="step-content event-athlete-step">
            <div class="event-athlete-head">
              <div>
                <h3>选择参赛运动员</h3>
                <p>测试阶段显示本单位全部运动员，下一步为他们选择具体项目。</p>
              </div>
              <div class="event-athlete-count">已选择 {{ selectedEventAthleteIds.length }} 人</div>
            </div>

            <div class="event-athlete-toolbar">
              <input v-model="eventAthleteSearch" type="search" placeholder="搜索姓名 / 身份证 / 手机号" />
              <select v-model="eventAthleteGenderFilter">
                <option value="">全部性别</option>
                <option value="男">男</option>
                <option value="女">女</option>
              </select>
            </div>

            <div class="event-athlete-list">
              <div class="event-athlete-table">
                <div class="event-athlete-table-head">
                  <label class="event-athlete-check">
                    <input
                      type="checkbox"
                      :checked="areAllFilteredEventAthletesSelected()"
                      :disabled="filteredEventAthletes.length === 0"
                      @change="toggleAllFilteredEventAthletes"
                    />
                  </label>
                  <span>运动员</span>
                  <span>性别</span>
                  <span>身份证/手机号</span>
                  <span>状态</span>
                </div>

                <label
                  v-for="athlete in filteredEventAthletes"
                  :key="athlete.id"
                  class="event-athlete-row"
                  :class="{ selected: isAthleteSelectedForEvent(athlete.id), used: isAthleteInSignupItems(athlete.id), missing: isAthleteInfoMissing(athlete) }"
                >
                  <span class="event-athlete-check">
                    <input
                      type="checkbox"
                      :checked="isAthleteSelectedForEvent(athlete.id)"
                      @change="toggleEventAthlete(athlete.id)"
                    />
                  </span>
                  <span class="athlete-identity">
                    <span class="roster-avatar athlete">
                      <img v-if="athlete.photoUrl" :src="athlete.photoUrl" alt="" />
                      <span v-else>{{ (athlete.name || '运').slice(0, 1) }}</span>
                    </span>
                    <strong>{{ athlete.name || '未填写姓名' }}</strong>
                  </span>
                  <span>{{ athlete.gender || '未知' }}</span>
                  <span>{{ athlete.idCard || '未填写身份证' }}<small v-if="athlete.phone"> · {{ athlete.phone }}</small></span>
                  <span class="status-pill">
                    {{ isAthleteSelectedForEvent(athlete.id) ? '已选参赛' : getAthleteStatus(athlete) }}
                  </span>
                </label>
              </div>
              <div v-if="filteredEventAthletes.length === 0" class="empty-state">
                <p>暂无本单位运动员</p>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 4" class="step-content signup-step-content">
            <div class="athlete-type-tabs">
              <button
                v-for="type in athleteTypes"
                :key="type.value"
                class="type-tab"
                :class="{ active: selectedSignupType === type.value }"
                @click="switchSignupType(type.value)"
              >
                {{ type.label }}
              </button>
            </div>

            <div class="signup-workspace">
              <section class="athlete-pool">
                <div class="pool-tools">
                  <input v-model="athleteSearch" type="search" placeholder="搜索姓名 / 身份证 / 手机号" />
                  <select v-model="athleteGenderFilter">
                    <option value="">全部性别</option>
                    <option value="男">男</option>
                    <option value="女">女</option>
                  </select>
                </div>

                <div class="athlete-pool-list">
                  <button
                    v-for="athlete in filteredAthletes"
                    :key="athlete.id"
                    type="button"
                    class="athlete-pool-row"
                    :class="{ selected: isAthleteInDraft(athlete.id), used: isAthleteInSignupItems(athlete.id), missing: isAthleteInfoMissing(athlete) }"
                    @click="toggleDraftMember(athlete.id)"
                  >
                    <span class="roster-avatar athlete">
                      <img v-if="athlete.photoUrl" :src="athlete.photoUrl" alt="" />
                      <span v-else>{{ (athlete.name || '运').slice(0, 1) }}</span>
                    </span>
                    <span class="athlete-pool-main">
                      <strong>{{ athlete.name || '未填写姓名' }}</strong>
                      <small>{{ athlete.gender || '未知性别' }} · {{ athlete.idCard || '未填写身份证' }}</small>
                    </span>
                    <span class="status-pill">{{ getAthleteStatus(athlete) }}</span>
                  </button>
                  <div v-if="filteredAthletes.length === 0" class="empty-state">
                    <p>没有符合条件的运动员</p>
                  </div>
                </div>
              </section>

              <section class="signup-builder">
                <div class="draft-panel">
                  <div class="draft-members">
                    <span v-if="selectedDraftAthletes.length === 0" class="empty-tip">从左侧选择参赛成员</span>
                    <button
                      v-for="athlete in selectedDraftAthletes"
                      :key="athlete.id"
                      type="button"
                      class="member-chip"
                      @click="removeDraftMember(athlete.id)"
                    >
                      {{ athlete.name }} · {{ athlete.gender }} ×
                    </button>
                  </div>

                  <input
                    v-if="selectedSignupType !== 'individual'"
                    v-model="draftParticipantName"
                    class="draft-name-input"
                    type="text"
                    placeholder="主体名称，不填则按成员自动生成"
                  />

                  <div class="project-choice-panel">
                    <div class="level-radio-title">选择项目</div>
                    <div v-if="draftContests.length === 0" class="level-empty">当前类型暂无可报名项目</div>
                    <div v-else class="project-choice-list">
                      <label
                        v-for="contest in draftContests"
                        :key="contest.id"
                        class="project-choice-option"
                        :class="{ selected: isDraftContestSelected(contest.id), disabled: isDraftProjectDisabled(contest.id) }"
                      >
                        <input
                          type="checkbox"
                          :checked="isDraftContestSelected(contest.id)"
                          :disabled="isDraftProjectDisabled(contest.id)"
                          @change="toggleDraftContest(contest.id)"
                        />
                        <span>{{ contest.name }}</span>
                        <small v-if="isDraftProjectDisabled(contest.id)">已在清单</small>
                      </label>
                    </div>
                  </div>
                  <div v-if="draftGroupHint" class="group-auto-hint">{{ draftGroupHint }}</div>

                  <div v-if="draftProjectForms.length === 0" class="project-config-empty">
                    勾选项目后，在这里选择每个项目的级别
                  </div>
                  <div v-else class="project-config-list">
                    <div v-for="form in draftProjectForms" :key="form.contest.id" class="project-config-card">
                      <div class="project-config-head">
                        <strong>{{ form.contest.name }}</strong>
                        <button type="button" @click="toggleDraftContest(form.contest.id)">移除</button>
                      </div>
                      <div class="project-group-row">
                        <span>组别</span>
                        <select
                          v-if="form.groups.length > 1"
                          class="athlete-select"
                          :value="form.choice.groupId"
                          @change="setDraftProjectGroup(form.contest.id, $event.target.value)"
                        >
                          <option value="">选择组别</option>
                          <option v-for="group in form.groups" :key="group.id" :value="group.id">
                            {{ group.name }}
                          </option>
                        </select>
                        <strong v-else-if="form.selectedGroup" class="project-group-badge">{{ form.selectedGroup.name }}</strong>
                        <strong v-else class="project-group-badge muted">无匹配组别</strong>
                      </div>
                      <div class="level-radio-panel project-level-panel">
                        <div class="level-radio-title">选择级别</div>
                        <div v-if="!form.choice.groupId" class="level-empty">请先选择组别</div>
                        <div v-else-if="form.levels.length === 0" class="level-empty">当前项目暂无可报名级别</div>
                        <div v-else class="level-radio-list">
                          <label v-for="level in form.levels" :key="level" class="level-radio-option">
                            <input
                              type="radio"
                              :name="`draft-level-${form.contest.id}`"
                              :checked="form.choice.itemName === level"
                              :value="level"
                              @change="setDraftProjectItem(form.contest.id, level)"
                            />
                            <span>{{ level }}</span>
                          </label>
                        </div>
                      </div>
                    </div>
                  </div>
                  <button type="button" class="action-btn green" @click="addSignupItem">
                    添加到清单
                  </button>
                </div>

                <div class="signup-item-list">
                  <div class="signup-list-head">
                    <h3>报名项目清单</h3>
                    <div class="signup-list-tools">
                      <button
                        v-if="!isSignupFullscreen"
                        type="button"
                        class="detail-expand-btn"
                        @click="expandSignupDetails"
                      >
                        查看详情
                      </button>
                      <span>{{ signupItems.length }} 项</span>
                    </div>
                  </div>
                  <div v-if="!isSignupFullscreen" class="signup-list-compact">
                    <p>已添加 {{ signupItems.length }} 个报名项目</p>
                  </div>
                  <div v-else-if="signupItems.length === 0" class="empty-state">
                    <p>尚未添加报名项目</p>
                  </div>
                  <div v-for="item in signupItems" v-show="isSignupFullscreen" :key="item.id" class="signup-item-row">
                    <div>
                      <div class="item-title">
                        <span>{{ getSignupTypeLabel(item.signupType) }}</span>
                        <strong>{{ item.participantName }}</strong>
                      </div>
                      <div class="item-subtitle with-avatars">
                        <span v-for="member in item.members" :key="member.athleteId || member.name" class="mini-member">
                          <span class="roster-avatar mini">
                            <img v-if="member.photoUrl" :src="member.photoUrl" alt="" />
                            <span v-else>{{ (member.name || '运').slice(0, 1) }}</span>
                          </span>
                          <span>{{ member.name }}</span>
                        </span>
                      </div>
                      <div class="item-meta">{{ item.contestName }} · {{ item.groupName }} · {{ item.item }}</div>
                    </div>
                    <div class="item-state">
                      <span>{{ item.participantNumber }}</span>
                      <button type="button" class="action-btn red" @click="removeSignupItem(item.id)">删除</button>
                    </div>
                  </div>
                </div>
              </section>
            </div>
          </div>

          <div v-if="currentStep === 5" class="step-content">
            <h3>带队成员</h3>
            <div class="selected-members">
              <div v-for="coach in headCoaches.filter(c => c.checked)" :key="coach.id" class="selected-member">
                <span class="roster-avatar compact">
                  <img v-if="coach.photoUrl" :src="coach.photoUrl" alt="" />
                  <span v-else>{{ (coach.name || '教').slice(0, 1) }}</span>
                </span>
                <span>{{ coach.name }}</span>
                <span class="member-role">教练</span>
              </div>
              <div v-for="leader in leaders.filter(l => l.checked)" :key="leader.id" class="selected-member">
                <span class="roster-avatar compact">
                  <img v-if="leader.photoUrl" :src="leader.photoUrl" alt="" />
                  <span v-else>{{ (leader.name || '领').slice(0, 1) }}</span>
                </span>
                <span>{{ leader.name }}</span>
                <span class="member-role">领队</span>
              </div>
              <div v-for="staffMember in staff.filter(s => s.checked)" :key="staffMember.id" class="selected-member">
                <span class="roster-avatar compact">
                  <img v-if="staffMember.photoUrl" :src="staffMember.photoUrl" alt="" />
                  <span v-else>{{ (staffMember.name || '工').slice(0, 1) }}</span>
                </span>
                <span>{{ staffMember.name }}</span>
                <span class="member-role">工作人员</span>
              </div>
              <div v-if="!headCoaches.filter(c => c.checked).length && !leaders.filter(l => l.checked).length && !staff.filter(s => s.checked).length" class="empty-tip">
                未选择任何带队成员
              </div>
            </div>

            <h3 style="margin-top: 2rem;">参赛主体与项目</h3>
            <div class="participant-confirm-list">
              <div v-for="group in groupedSignupItems" :key="group.key" class="participant-confirm-block">
                <div class="participant-confirm-head">
                  <div>
                    <span class="type-badge">{{ getSignupTypeLabel(group.signupType) }}</span>
                    <strong>{{ group.participantName }}</strong>
                  </div>
                  <span class="number-preview">{{ getNumberLabel(group.signupType) }}：{{ group.participantNumber }}</span>
                </div>
                <div class="member-line with-avatars">
                  <span v-for="member in group.members" :key="member.athleteId || member.name" class="mini-member">
                    <span class="roster-avatar mini">
                      <img v-if="member.photoUrl" :src="member.photoUrl" alt="" />
                      <span v-else>{{ (member.name || '运').slice(0, 1) }}</span>
                    </span>
                    <span>{{ member.name }}({{ member.gender || '-' }})</span>
                  </span>
                </div>
                <div class="confirm-item-grid">
                  <div v-for="item in group.items" :key="item.id" class="confirm-item-row">
                    <span>{{ item.contestName }}</span>
                    <span>{{ item.groupName }}</span>
                    <span>{{ item.item }}</span>
                  </div>
                </div>
              </div>
              <div v-if="groupedSignupItems.length === 0" class="empty-state">
                <p>暂无报名项目</p>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 6" class="step-content complete-step">
            <div class="complete-icon">✓</div>
            <h3>报名完成</h3>
            <p>您的报名信息已成功提交</p>
            <button type="button" class="complete-btn" @click="closeSignup">完成</button>
          </div>
        </div>

        <div v-if="currentStep < 6" class="modal-footer">
          <button v-if="currentStep > 1" type="button" class="nav-btn prev-btn" @click="prevStep">上一步</button>
          <div class="spacer"></div>
          <button
            v-if="currentStep < 5"
            type="button"
            class="nav-btn next-btn"
            @click="nextStep"
          >
            下一步
          </button>
          <button
            v-if="currentStep === 5"
            type="button"
            class="nav-btn next-btn"
            @click="submitSignup"
          >
            提交报名
          </button>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.detail-page {
  --accent-red: #ff3b30;
  --accent-orange: #ff6a00;
  min-height: 100vh;
  background:
    radial-gradient(circle at 6% 8%, rgba(255, 106, 0, 0.17) 0%, transparent 34%),
    radial-gradient(circle at 92% 12%, rgba(255, 59, 48, 0.13) 0%, transparent 31%),
    linear-gradient(180deg, #f8f8f9 0%, #eeeff2 100%);
  padding: 1rem;
  position: relative;
}

.backdrop {
  position: absolute;
  border-radius: 999px;
  filter: blur(52px);
  z-index: 0;
}

.backdrop-left {
  width: 260px;
  height: 260px;
  top: -90px;
  left: -80px;
  background: rgba(255, 106, 0, 0.28);
}

.backdrop-right {
  width: 330px;
  height: 330px;
  bottom: -150px;
  right: -120px;
  background: rgba(255, 59, 48, 0.2);
}

.layout {
  width: min(1360px, 100%);
  margin: 0 auto;
  position: relative;
  z-index: 1;
  display: grid;
  gap: 1rem;
}

.glass {
  background: rgba(255, 255, 255, 0.78);
  border: 1px solid rgba(255, 106, 0, 0.16);
  border-radius: 22px;
  box-shadow: 0 14px 30px rgba(15, 23, 42, 0.07);
}

.top-card { padding: 1.2rem 1.35rem; }
.top-card h1 { font-size: 1.45rem; font-weight: 700; }

.event-picker {
  margin-top: 0.9rem;
  display: grid;
  grid-template-columns: 104px minmax(0, 500px);
  align-items: center;
  gap: 0.8rem;
}

.event-picker label { font-weight: 560; color: #334155; }
.event-picker select {
  height: 44px;
  border-radius: 12px;
  border: 1px solid rgba(255, 106, 0, 0.28);
  padding: 0 0.75rem;
  background: rgba(255, 255, 255, 0.95);
  color: #1e293b;
}

.hero-card {
  padding: 2.2rem 1rem;
  display: grid;
  justify-items: center;
  text-align: center;
}

.hero-logo {
  width: 94px;
  height: 72px;
  border-radius: 14px;
  background: linear-gradient(145deg, #fff2e8, #fff8f3);
  border: 1px solid rgba(255, 106, 0, 0.25);
  color: #c2410c;
  display: grid;
  place-items: center;
  overflow: hidden;
}

.hero-logo img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.hero-card h2 {
  margin-top: 1.15rem;
  font-size: clamp(1.6rem, 3.2vw, 2.2rem);
  font-weight: 720;
}

.hero-meta {
  margin-top: 0.65rem;
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 1.1rem;
  color: #475569;
}

.hero-actions {
  margin-top: 1rem;
  display: flex;
  flex-wrap: wrap;
  gap: 0.8rem;
}



.download-btn {
  border: 1px solid rgba(255, 106, 0, 0.35);
  border-radius: 12px;
  padding: 0.6rem 1rem;
  background: rgba(255, 255, 255, 0.95);
  color: #9a3412;
  font-weight: 600;
}

.info-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1rem;
}
.public-regulation { margin-top: 1rem; padding: 1rem 1.15rem; display: flex; align-items: center; justify-content: space-between; gap: 1rem; }
.public-regulation h3 { margin: 0; color: #1f2a44; font-size: 1rem; }
.public-regulation-name { margin: 0.45rem 0 0; overflow-wrap: anywhere; color: #1f2937; font-weight: 600; }
.public-regulation-meta, .public-regulation-empty { margin: 0.3rem 0 0; color: #64748b; font-size: 0.88rem; }
.regulation-preview-btn { min-height: 38px; border: 1px solid #2563eb; background: #2563eb; color: #fff; padding: 0.48rem 0.85rem; cursor: pointer; font-weight: 600; white-space: nowrap; }

.panel { padding: 1.2rem; }
.panel h3 { font-size: 1.65rem; font-weight: 720; margin-bottom: 1rem; }

.field-grid {
  display: grid;
  grid-template-columns: 120px 1fr;
  gap: 0.9rem 1rem;
}

.label { color: #374151; font-weight: 560; }
.value {
  padding: 0.65rem 0.75rem;
  border: 1px solid rgba(255, 106, 0, 0.22);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.94);
  color: #475569;
}

.contest-section { padding-bottom: 2rem; }
.section-title {
  font-size: 1.85rem;
  font-weight: 720;
  margin: 0.1rem 0 0.8rem;
  color: #111827;
}

.contest-card { overflow: hidden; margin-bottom: 0.9rem; }
.contest-head {
  width: 100%;
  padding: 0.9rem 1rem;
  font-size: 1.5rem;
  font-weight: 700;
  color: #7c2d12;
  background: linear-gradient(90deg, rgba(255, 243, 237, 0.95), rgba(255, 255, 255, 0.9));
  border: none;
  border-bottom: 1px solid rgba(255, 106, 0, 0.18);
  display: flex;
  align-items: center;
  gap: 0.6rem;
  text-align: left;
  cursor: pointer;
}

.triangle {
  font-size: 1rem;
  transition: transform 0.2s ease;
}

.triangle.closed {
  transform: rotate(-90deg);
}

.contest-row {
  display: grid;
  grid-template-columns: 320px 1fr 1fr;
  border-top: 1px solid rgba(255, 106, 0, 0.14);
}

.contest-row:first-child { border-top: none; }
.cell { padding: 1rem 1.1rem; }
.cell + .cell { border-left: 1px solid rgba(255, 106, 0, 0.14); }

.group-name {
  font-size: 1.7rem;
  font-weight: 700;
  color: #111827;
}

.group-years {
  margin-top: 0.5rem;
  color: #6b7280;
  font-size: 1.2rem;
}

.type-title {
  color: #374151;
  font-weight: 600;
  margin-bottom: 0.6rem;
  border-bottom: 1px dashed rgba(255, 106, 0, 0.24);
  padding-bottom: 0.45rem;
}

.type-years {
  margin: 0 0 0.45rem;
  color: #6b7280;
  font-size: 0.95rem;
}

.type-value {
  color: #4b5563;
  line-height: 1.65;
  font-size: 1.08rem;
}

@media (max-width: 1200px) {
  .contest-row { grid-template-columns: 260px 1fr 1fr; }
  .group-name { font-size: 1.35rem; }
  .group-years { font-size: 1rem; }
}

@media (max-width: 960px) {
  .info-grid { grid-template-columns: 1fr; }
  .public-regulation { align-items: flex-start; flex-direction: column; }
  .contest-row { grid-template-columns: 1fr; }
  .cell + .cell { border-left: none; border-top: 1px solid rgba(255, 106, 0, 0.14); }
  .event-picker { grid-template-columns: 1fr; }
}
.back-up {
  position: fixed;
  top: 1.05rem;
  left: 1.05rem;
  z-index: 30;
  border: 1px solid rgba(255, 106, 0, 0.38);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.92);
  color: #9a3412;
  font-weight: 600;
  padding: 0.45rem 0.95rem;
  cursor: pointer;
}

.back-up:hover {
  background: rgba(255, 106, 0, 0.12);
}

.signup-btn {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  border: none;
  border-radius: 12px;
  padding: 0.6rem 1.2rem;
  font-weight: 600;
  cursor: pointer;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.signup-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 20px rgba(255, 59, 48, 0.3);
}

.signup-btn.disabled {
  background: linear-gradient(145deg, #9ca3af, #6b7280);
  cursor: not-allowed;
  transform: none;
  box-shadow: none;
}

.signup-btn.disabled:hover {
  transform: none;
  box-shadow: none;
}

.participation-btn {
  border: 1px solid rgba(37, 99, 235, 0.28);
  border-radius: 12px;
  padding: 0.6rem 1.2rem;
  background: rgba(239, 246, 255, 0.96);
  color: #1d4ed8;
  font-weight: 600;
  cursor: pointer;
  transition: transform 0.2s ease, box-shadow 0.2s ease, background 0.2s ease;
}

.participation-btn:hover {
  background: #dbeafe;
  transform: translateY(-2px);
  box-shadow: 0 8px 20px rgba(37, 99, 235, 0.16);
}

.participation-btn.confirmed {
  border-color: rgba(22, 163, 74, 0.28);
  background: rgba(240, 253, 244, 0.96);
  color: #15803d;
}

.participation-btn.disabled {
  cursor: not-allowed;
  opacity: 0.72;
  transform: none;
  box-shadow: none;
}

.participation-btn.disabled:hover {
  transform: none;
  box-shadow: none;
}

.modal-overlay {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 1000;
  padding: 1rem;
  overscroll-behavior: contain;
}

.signup-modal {
  width: min(1120px, 100%);
  max-height: 90vh;
  border-radius: 24px;
  background: rgba(255, 255, 255, 0.95);
  backdrop-filter: blur(10px);
  border: 1px solid rgba(255, 106, 0, 0.16);
  box-shadow: 0 14px 30px rgba(15, 23, 42, 0.1);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  overscroll-behavior: contain;
}

.signup-modal.fullscreen {
  position: fixed;
  inset: 0;
  width: 100vw;
  height: 100vh;
  max-height: 100vh;
  border-radius: 0;
}

.signup-modal.fullscreen .modal-header {
  padding: 0.9rem 1.5rem;
}

.signup-modal.fullscreen .progress-steps {
  padding: 0.8rem 1.5rem;
}

.signup-modal.fullscreen .modal-content {
  padding: 1rem 1.5rem;
}

.modal-header {
  padding: 1.2rem 1.5rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.modal-header h2 {
  font-size: 1.4rem;
  font-weight: 700;
  color: #111827;
}

.modal-header-actions {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.modal-icon-btn,
.close-btn {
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

.modal-icon-btn {
  font-size: 1.1rem;
  font-weight: 800;
}

.modal-icon-btn:hover,
.close-btn:hover {
  background: rgba(255, 106, 0, 0.1);
}

.progress-steps {
  display: flex;
  align-items: center;
  padding: 1.2rem 1.5rem;
  gap: 0.5rem;
}

.step {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.4rem;
  flex: 1;
}

.step-circle {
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
  transition: all 0.3s ease;
}

.step.active .step-circle,
.step.completed .step-circle {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  border-color: transparent;
}

.step-label {
  font-size: 0.85rem;
  color: #6b7280;
  text-align: center;
  font-weight: 500;
}

.step.active .step-label,
.step.completed .step-label {
  color: #111827;
}

.step-line {
  height: 3px;
  flex: 1;
  background: #e5e7eb;
  border-radius: 2px;
  transition: background 0.3s ease;
}

.step-line.active {
  background: linear-gradient(90deg, #ff3b30, #ff6a00);
}

.modal-content {
  flex: 1;
  overflow-y: auto;
  padding: 1.5rem;
  min-height: 0;
  overscroll-behavior: contain;
}

.modal-content.signup-modal-content {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.step-content h3 {
  font-size: 1.25rem;
  font-weight: 700;
  margin-bottom: 1.2rem;
  color: #111827;
}

.unit-list {
  display: grid;
  gap: 0.8rem;
}

.unit-item {
  padding: 1rem;
  border: 2px solid rgba(255, 106, 0, 0.2);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.9);
  cursor: pointer;
  display: flex;
  justify-content: space-between;
  align-items: center;
  transition: all 0.2s ease;
}

.unit-item:hover {
  border-color: rgba(255, 106, 0, 0.4);
  background: rgba(255, 106, 0, 0.05);
}

.unit-item.selected {
  border-color: #ff6a00;
  background: rgba(255, 106, 0, 0.1);
}

.unit-info {
  display: grid;
  grid-template-columns: 120px 1fr;
  gap: 0.6rem 1rem;
}

.field {
  display: flex;
  gap: 0.5rem;
  align-items: center;
}

.field-label {
  font-weight: 600;
  color: #374151;
  min-width: 60px;
}

.field-value {
  color: #111827;
  font-weight: 600;
  font-size: 1.1rem;
}

.unit-check {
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

.member-section {
  margin-bottom: 1.5rem;
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 0.8rem;
  padding-bottom: 0.6rem;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.section-title {
  font-size: 1rem;
  font-weight: 600;
  color: #374151;
}

.add-btn {
  padding: 0.4rem 0.9rem;
  border-radius: 8px;
  border: none;
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.member-list {
  display: flex;
  gap: 1rem;
  flex-wrap: wrap;
}

.member-item {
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

.roster-avatar {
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

.roster-avatar.athlete {
  border-radius: 50%;
}

.roster-avatar.compact {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  font-size: 0.85rem;
}

.roster-avatar.mini {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  font-size: 0.72rem;
}

.roster-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.member-name {
  font-weight: 600;
  color: #111827;
  font-size: 1rem;
}

.event-athlete-step {
  display: flex;
  flex-direction: column;
  min-height: 0;
  height: 100%;
}

.event-athlete-head {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  align-items: flex-start;
  margin-bottom: 1rem;
}

.event-athlete-head h3 {
  margin-bottom: 0.35rem;
}

.event-athlete-head p {
  margin: 0;
  color: #64748b;
  font-weight: 600;
}

.event-athlete-count {
  flex: 0 0 auto;
  border-radius: 999px;
  background: #eff6ff;
  color: #1d4ed8;
  padding: 0.4rem 0.75rem;
  font-weight: 800;
}

.event-athlete-toolbar {
  display: grid;
  grid-template-columns: minmax(220px, 1fr) 140px auto;
  gap: 0.7rem;
  margin-bottom: 1rem;
}

.event-athlete-toolbar input,
.event-athlete-toolbar select {
  height: 38px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.5);
  background: #fff;
  padding: 0 0.65rem;
  color: #111827;
}

.event-athlete-list {
  flex: 1;
  min-height: 0;
  overflow: auto;
  overscroll-behavior: contain;
  border: 1px solid rgba(148, 163, 184, 0.22);
  border-radius: 12px;
  background: #fff;
}

.event-athlete-table {
  min-width: 760px;
}

.event-athlete-table-head,
.event-athlete-row {
  display: grid;
  grid-template-columns: 56px minmax(150px, 1.2fr) 0.55fr 1.6fr 120px;
  gap: 0.8rem;
  align-items: center;
  padding: 0.75rem 0.9rem;
}

.event-athlete-table-head {
  position: sticky;
  top: 0;
  z-index: 1;
  background: #f8fafc;
  border-bottom: 1px solid rgba(148, 163, 184, 0.22);
  color: #475569;
  font-size: 0.86rem;
  font-weight: 800;
}

.event-athlete-table-head span:last-child {
  justify-self: end;
}

.event-athlete-row {
  min-height: 58px;
  border-bottom: 1px solid rgba(148, 163, 184, 0.16);
  cursor: pointer;
  color: #334155;
}

.event-athlete-row:last-child {
  border-bottom: none;
}

.event-athlete-row strong,
.event-athlete-row span {
  min-width: 0;
  overflow-wrap: anywhere;
}

.athlete-identity,
.mini-member {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  min-width: 0;
}

.event-athlete-row .status-pill {
  justify-self: end;
  width: auto;
  min-width: max-content;
}

.event-athlete-row.selected {
  background: #eff6ff;
}

.event-athlete-row.used {
  box-shadow: inset 4px 0 0 #16a34a;
}

.event-athlete-row.missing {
  box-shadow: inset 4px 0 0 #dc2626;
}

.event-athlete-check {
  display: flex;
  justify-content: center;
  align-items: center;
}

.event-athlete-check input {
  width: 16px;
  height: 16px;
  accent-color: #2563eb;
}

.athlete-type-tabs {
  display: flex;
  gap: 0.5rem;
  margin-bottom: 1.5rem;
  flex: 0 0 auto;
}

.type-tab {
  padding: 0.6rem 1.2rem;
  border-radius: 10px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.9);
  color: #7c2d12;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s ease;
}

.type-tab.active {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  border-color: transparent;
}

.signup-workspace {
  display: grid;
  grid-template-columns: minmax(260px, 340px) minmax(0, 1fr);
  gap: 1rem;
  align-items: start;
  min-height: 0;
}

.signup-step-content {
  flex: 1;
  height: auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.signup-step-content .signup-workspace {
  flex: 1;
  height: 100%;
  overflow: hidden;
  align-items: stretch;
}

.athlete-pool,
.signup-builder,
.draft-panel,
.signup-item-list,
.participant-confirm-block {
  border: 1px solid rgba(15, 23, 42, 0.1);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.92);
}

.athlete-pool {
  padding: 0.9rem;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.pool-tools {
  display: grid;
  grid-template-columns: 1fr 110px;
  gap: 0.6rem;
  margin-bottom: 0.8rem;
}

.pool-tools input,
.pool-tools select,
.draft-name-input {
  height: 38px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.5);
  background: #fff;
  padding: 0 0.65rem;
  color: #111827;
}

.athlete-pool-list {
  display: grid;
  gap: 0.5rem;
  min-height: 0;
  overflow-y: auto;
  align-content: start;
  overscroll-behavior: contain;
}

.athlete-pool-row {
  width: 100%;
  min-height: 62px;
  border: 1px solid rgba(148, 163, 184, 0.28);
  border-radius: 10px;
  background: #fff;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  gap: 0.7rem;
  align-items: center;
  text-align: left;
  padding: 0.7rem;
  cursor: pointer;
}

.athlete-pool-row.selected {
  border-color: #2563eb;
  background: #eff6ff;
}

.athlete-pool-row.used {
  box-shadow: inset 3px 0 0 #16a34a;
}

.athlete-pool-row.missing {
  box-shadow: inset 3px 0 0 #dc2626;
}

.athlete-pool-main {
  display: grid;
  gap: 0.18rem;
  min-width: 0;
}

.athlete-pool-main strong,
.item-title strong,
.participant-confirm-head strong {
  overflow-wrap: anywhere;
}

.athlete-pool-main small,
.item-subtitle,
.item-meta,
.member-line {
  color: #64748b;
  font-size: 0.86rem;
  overflow-wrap: anywhere;
}

.item-subtitle.with-avatars,
.member-line.with-avatars {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem 0.7rem;
  align-items: center;
}

.status-pill,
.type-badge,
.number-preview {
  border-radius: 999px;
  background: #eef2ff;
  color: #3730a3;
  padding: 0.28rem 0.55rem;
  font-size: 0.78rem;
  font-weight: 700;
  white-space: nowrap;
}

.signup-builder {
  display: grid;
  grid-template-rows: auto minmax(0, 1fr);
  gap: 0.9rem;
  padding: 0.9rem;
  min-height: 0;
  height: 100%;
  overflow: hidden;
}

.signup-builder > .signup-item-list {
  order: -1;
}

.signup-builder > .draft-panel {
  order: 1;
}

@media (min-width: 961px) {
  .signup-modal.fullscreen .signup-workspace {
    grid-template-columns: minmax(260px, 330px) minmax(0, 1fr);
  }

  .signup-modal.fullscreen .signup-builder {
    grid-template-columns: minmax(360px, 1fr) minmax(320px, 420px);
    grid-template-rows: minmax(0, 1fr);
    align-items: stretch;
  }

  .signup-modal.fullscreen .signup-builder > .draft-panel {
    order: 0;
  }

  .signup-modal.fullscreen .signup-builder > .signup-item-list {
    order: 0;
  }

  .signup-modal.fullscreen .draft-panel,
  .signup-modal.fullscreen .signup-item-list {
    height: 100%;
    min-height: 0;
  }

  .signup-modal.fullscreen .draft-panel {
    align-self: stretch;
    align-content: start;
    overflow-y: auto;
    overscroll-behavior: contain;
  }

  .signup-modal.fullscreen .signup-list-head {
    position: sticky;
    top: 0;
    z-index: 1;
    background: rgba(255, 255, 255, 0.96);
    padding-bottom: 0.4rem;
  }

  .signup-modal.fullscreen .signup-item-row {
    grid-template-columns: 1fr;
    align-items: start;
  }

  .signup-modal.fullscreen .item-state {
    justify-content: space-between;
  }
}

.draft-panel {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.7rem;
  padding: 0.9rem;
  align-self: start;
}

.draft-members {
  grid-column: 1 / -1;
  min-height: 38px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.member-chip {
  border: 1px solid rgba(37, 99, 235, 0.24);
  border-radius: 999px;
  background: #eff6ff;
  color: #1d4ed8;
  padding: 0.36rem 0.62rem;
  font-weight: 700;
  cursor: pointer;
}

.draft-name-input {
  grid-column: 1 / -1;
}

.group-auto-hint {
  grid-column: 1 / -1;
  color: #c2410c;
  background: #fff7ed;
  border: 1px solid #fed7aa;
  border-radius: 8px;
  padding: 0.55rem 0.7rem;
  font-size: 0.82rem;
}

.project-choice-panel,
.project-config-empty,
.project-config-list {
  grid-column: 1 / -1;
}

.project-choice-panel {
  border: 1px solid rgba(148, 163, 184, 0.28);
  border-radius: 10px;
  background: #fff;
  padding: 0.75rem;
}

.project-choice-list {
  display: flex;
  flex-wrap: wrap;
  gap: 0.65rem;
}

.project-choice-option {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  min-height: 40px;
  padding: 0.48rem 0.78rem;
  border: 1px solid rgba(148, 163, 184, 0.36);
  border-radius: 999px;
  background: #f8fafc;
  color: #334155;
  font-weight: 800;
  cursor: pointer;
}

.project-choice-option input {
  accent-color: #2563eb;
}

.project-choice-option.selected {
  border-color: #2563eb;
  background: #eff6ff;
  color: #1d4ed8;
}

.project-choice-option.disabled {
  cursor: not-allowed;
  opacity: 0.62;
}

.project-choice-option small {
  color: #64748b;
  font-size: 0.72rem;
}

.project-config-empty {
  border: 1px dashed rgba(148, 163, 184, 0.42);
  border-radius: 10px;
  background: #f8fafc;
  color: #64748b;
  padding: 0.8rem;
  font-weight: 700;
}

.project-config-list {
  display: grid;
  gap: 0.75rem;
}

.project-config-card {
  border: 1px solid rgba(37, 99, 235, 0.2);
  border-radius: 12px;
  background: #ffffff;
  padding: 0.85rem;
}

.project-config-head,
.project-group-row {
  display: flex;
  align-items: center;
  gap: 0.7rem;
}

.project-config-head {
  justify-content: space-between;
  margin-bottom: 0.75rem;
}

.project-config-head strong {
  color: #111827;
  font-size: 1rem;
}

.project-config-head button {
  border: 1px solid rgba(239, 68, 68, 0.24);
  border-radius: 8px;
  background: #fff5f5;
  color: #dc2626;
  font-weight: 800;
  padding: 0.32rem 0.62rem;
  cursor: pointer;
}

.project-group-row {
  margin-bottom: 0.7rem;
}

.project-group-row > span {
  color: #475569;
  font-size: 0.86rem;
  font-weight: 800;
}

.project-group-row .athlete-select {
  flex: 1;
  min-width: 0;
}

.project-group-badge {
  border-radius: 999px;
  background: #ecfeff;
  color: #0e7490;
  padding: 0.32rem 0.7rem;
  font-size: 0.84rem;
}

.project-group-badge.muted {
  background: #f1f5f9;
  color: #64748b;
}

.level-radio-panel {
  grid-column: 1 / -1;
  border: 1px solid rgba(148, 163, 184, 0.28);
  border-radius: 10px;
  background: #fff;
  padding: 0.75rem;
  min-width: 0;
}

.project-level-panel {
  padding: 0;
  border: 0;
}

.level-radio-title {
  font-size: 0.86rem;
  font-weight: 700;
  color: #475569;
  margin-bottom: 0.55rem;
}

.level-radio-list {
  display: flex;
  flex-wrap: wrap;
  gap: 0.55rem;
}

.level-radio-option {
  display: inline-flex;
  align-items: center;
  gap: 0.38rem;
  min-height: 34px;
  padding: 0.35rem 0.62rem;
  border: 1px solid rgba(148, 163, 184, 0.36);
  border-radius: 999px;
  background: #f8fafc;
  color: #334155;
  font-weight: 700;
  cursor: pointer;
}

.level-radio-option:has(input:checked) {
  border-color: #2563eb;
  background: #eff6ff;
  color: #1d4ed8;
}

.level-radio-option input {
  accent-color: #2563eb;
}

.level-empty {
  color: #94a3b8;
  font-size: 0.9rem;
}

.signup-list-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.8rem;
  padding: 0.9rem 0.9rem 0;
}

.signup-list-head h3 {
  margin: 0;
}

.signup-list-tools {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  color: #475569;
  font-weight: 700;
}

.detail-expand-btn {
  height: 32px;
  border: 1px solid rgba(37, 99, 235, 0.24);
  border-radius: 8px;
  background: #eff6ff;
  color: #1d4ed8;
  font-weight: 700;
  padding: 0 0.75rem;
  cursor: pointer;
}

.detail-expand-btn:hover {
  background: #dbeafe;
}

.signup-item-list {
  display: flex;
  flex-direction: column;
  gap: 0.7rem;
  padding-bottom: 0.9rem;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.signup-list-compact {
  margin: 0 0.9rem 0.9rem;
  padding: 0.65rem 0.75rem;
  border-radius: 10px;
  background: #f8fafc;
  color: #64748b;
  font-weight: 600;
}

.signup-list-compact p {
  margin: 0;
}

.signup-item-row {
  margin: 0 0.9rem;
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 10px;
  padding: 0.8rem;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 1rem;
  align-items: center;
}

.item-title {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  margin-bottom: 0.25rem;
}

.item-title span {
  color: #0f766e;
  background: #ccfbf1;
  border-radius: 999px;
  padding: 0.2rem 0.5rem;
  font-size: 0.78rem;
  font-weight: 700;
}

.item-state {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  color: #64748b;
  font-size: 0.9rem;
}

.participant-confirm-list {
  display: grid;
  gap: 0.8rem;
}

.participant-confirm-block {
  padding: 1rem;
}

.participant-confirm-head {
  display: flex;
  justify-content: space-between;
  gap: 0.8rem;
  align-items: center;
  margin-bottom: 0.55rem;
}

.participant-confirm-head > div {
  display: flex;
  gap: 0.5rem;
  align-items: center;
  min-width: 0;
}

.confirm-item-grid {
  margin-top: 0.75rem;
  display: grid;
  gap: 0.45rem;
}

.confirm-item-row {
  display: grid;
  grid-template-columns: 1.2fr 1fr 1fr;
  gap: 0.6rem;
  padding: 0.55rem 0.65rem;
  border-radius: 8px;
  background: #f8fafc;
  color: #334155;
}

.athlete-form {
  display: grid;
  gap: 1rem;
}

.form-field {
  display: flex;
  align-items: center;
  gap: 1rem;
  padding: 0.8rem 0;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.form-label {
  font-weight: 600;
  color: #374151;
  min-width: 100px;
  font-size: 1rem;
}

.form-value {
  color: #111827;
  font-size: 1.1rem;
  flex: 1;
}

.form-buttons {
  display: flex;
  gap: 0.6rem;
  flex-wrap: wrap;
}

.action-btn {
  padding: 0.5rem 0.9rem;
  border-radius: 8px;
  border: none;
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.action-btn.blue {
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
}

.action-btn.orange {
  background: linear-gradient(145deg, #f97316, #ea580c);
}

.action-btn.green {
  background: linear-gradient(145deg, #22c55e, #16a34a);
}

.selected-members {
  display: flex;
  gap: 1rem;
  flex-wrap: wrap;
  margin-bottom: 1rem;
}

.selected-member {
  padding: 0.8rem 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  flex-direction: row;
  align-items: center;
  gap: 0.45rem;
}

.member-role {
  font-size: 0.85rem;
  color: #6b7280;
}

.contest-selector {
  display: flex;
  gap: 1rem;
  align-items: center;
  margin-bottom: 1rem;
  flex-wrap: wrap;
}

.contest-select {
  flex: 1;
  min-width: 200px;
  padding: 0.7rem 1rem;
  border-radius: 10px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.95);
  font-size: 1rem;
  color: #111827;
}

.query-btn {
  padding: 0.7rem 1.2rem;
  border-radius: 10px;
  border: none;
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.note {
  color: #dc2626;
  font-size: 0.95rem;
  margin-bottom: 1rem;
}

.registered-list {
  display: grid;
  gap: 0.8rem;
}

.registered-item {
  padding: 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  align-items: center;
  gap: 1rem;
}

.athlete-avatar {
  width: 50px;
  height: 50px;
  border-radius: 10px;
  background: linear-gradient(145deg, #fff2e8, #fff8f2);
  display: grid;
  place-items: center;
  font-size: 1.8rem;
}

.athlete-name {
  font-weight: 700;
  color: #111827;
  font-size: 1.1rem;
}

.athlete-info {
  flex: 1;
}

.delete-btn {
  padding: 0.5rem 0.9rem;
  border-radius: 8px;
  border: none;
  background: linear-gradient(145deg, #ef4444, #dc2626);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.complete-step {
  text-align: center;
  padding: 2rem;
}

.complete-icon {
  width: 100px;
  height: 100px;
  border-radius: 50%;
  background: linear-gradient(145deg, #22c55e, #16a34a);
  color: #fff;
  font-size: 3rem;
  display: grid;
  place-items: center;
  margin: 0 auto 1.5rem;
}

.complete-step h3 {
  font-size: 1.6rem;
  margin-bottom: 0.5rem;
}

.complete-step p {
  color: #6b7280;
  margin-bottom: 1.5rem;
}

.complete-btn {
  padding: 0.8rem 2rem;
  border-radius: 12px;
  border: none;
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  font-size: 1.1rem;
  font-weight: 700;
  cursor: pointer;
}

.modal-footer {
  padding: 1rem 1.5rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-top: 1px solid rgba(255, 106, 0, 0.15);
}

.nav-btn {
  padding: 0.7rem 1.5rem;
  border-radius: 10px;
  border: none;
  font-weight: 600;
  font-size: 1rem;
  cursor: pointer;
  transition: all 0.2s ease;
}

.prev-btn {
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
}

.next-btn {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
}

.nav-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 16px rgba(0, 0, 0, 0.15);
}

.spacer {
  flex: 1;
}

@media (max-width: 768px) {
  .progress-steps {
    overflow-x: auto;
  }

  .step-label {
    font-size: 0.75rem;
  }

  .unit-info {
    grid-template-columns: 1fr;
  }

  .contest-selector {
    flex-direction: column;
  }

  .contest-select {
    width: 100%;
  }

  .event-athlete-head,
  .event-athlete-toolbar {
    grid-template-columns: 1fr;
  }

  .event-athlete-head {
    display: grid;
  }

  .signup-workspace,
  .draft-panel {
    grid-template-columns: 1fr;
  }

  .signup-item-row,
  .participant-confirm-head,
  .confirm-item-row {
    grid-template-columns: 1fr;
  }

  .item-state {
    justify-content: space-between;
  }

  .registered-athlete-item {
    flex-direction: column;
    align-items: flex-start;
    gap: 1rem;
  }

  .athlete-select-header,
  .athlete-select-row {
    grid-template-columns: 1fr 1fr 60px 50px;
    font-size: 0.8rem;
  }

  .select-col-idcard {
    display: none;
  }
}

.empty-state {
  padding: 2rem;
  text-align: center;
  background: rgba(255, 255, 255, 0.8);
  border: 1px dashed rgba(255, 106, 0, 0.2);
  border-radius: 12px;
  color: #6b7280;
}

.empty-tip {
  color: #9ca3af;
  font-size: 0.95rem;
  padding: 0.5rem;
}

.select-athlete-section {
  margin-bottom: 1.5rem;
}

.registered-athlete-list {
  display: grid;
  gap: 0.8rem;
}

.registered-athlete-item {
  padding: 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.athlete-idcard {
  color: #6b7280;
  font-size: 0.95rem;
  margin-top: 0.25rem;
}

.athlete-gender {
  color: #9ca3af;
  font-size: 0.85rem;
  margin-top: 0.25rem;
}

.athlete-actions {
  display: flex;
  gap: 0.5rem;
}

.action-btn.red {
  background: linear-gradient(145deg, #ef4444, #dc2626);
}

.athlete-select {
  padding: 0.5rem 0.7rem;
  border-radius: 8px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.95);
  font-size: 0.9rem;
  color: #111827;
  min-width: 140px;
  cursor: pointer;
}

.athlete-select:disabled {
  background: #f3f4f6;
  color: #9ca3af;
  cursor: not-allowed;
}

.type-tab.disabled {
  background: #e5e7eb;
  color: #9ca3af;
  cursor: not-allowed;
}

.athlete-select-header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 0.8rem 1rem;
  background: rgba(255, 106, 0, 0.05);
  border-radius: 8px;
  margin-bottom: 0.5rem;
}

.select-all-label {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  font-weight: 600;
  color: #374151;
  cursor: pointer;
}

.select-all-label input[type="checkbox"] {
  width: 18px;
  height: 18px;
  cursor: pointer;
}

.select-all-label input[type="checkbox"]:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.select-count {
  color: #6b7280;
  font-size: 0.9rem;
}

.athlete-select-list {
  max-height: 380px;
  overflow-y: auto;
}

.athlete-select-header {
  display: grid;
  grid-template-columns: 1fr 1.5fr 80px 60px;
  padding: 0.8rem 1rem;
  background: rgba(255, 106, 0, 0.05);
  border-radius: 8px;
  font-weight: 600;
  color: #374151;
  font-size: 0.95rem;
}

.athlete-select-row {
  display: grid;
  grid-template-columns: 1fr 1.5fr 80px 60px;
  padding: 0.8rem 1rem;
  border-bottom: 1px solid rgba(255, 106, 0, 0.1);
  align-items: center;
}

.athlete-select-row:hover {
  background: rgba(255, 106, 0, 0.03);
}

.select-col-name {
  font-weight: 600;
  color: #111827;
}

.select-col-idcard {
  color: #6b7280;
  font-size: 0.9rem;
}

.select-col-gender {
  color: #9ca3af;
  font-size: 0.9rem;
}

.select-col-action {
  text-align: center;
}
</style>
