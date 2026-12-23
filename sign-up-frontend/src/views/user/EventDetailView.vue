<script setup>
import { computed, nextTick, reactive, ref, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter, onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import { ArrowLeft, Building2, CalendarDays, ChevronRight, FileText, ListChecks, MapPin, Trophy } from '@lucide/vue'
import { eventApi, signupApi, contestGroupApi, contestGroupItemApi, contestApi, coachApi, signupDetailApi, signupCoachApi, athleteApi, eventUnitParticipationApi, fileApi } from '../../utils/api'
import { useAuth } from '../../composables/useAuth'
import { getRegistrationHomePath } from '../../utils/authNavigation'
import { parseUserAthleteImportWorkbook } from '../../utils/athleteImport'
import { getBirthdateForAgeGroup, getIdCardBirthdate, getIdCardError, getIdCardGender, normalizeAthleteDocumentNumber } from '../../utils/idCard'
import { buildContestDisplayGroups, formatTeamMemberRule, isTeamMemberRuleSatisfied } from '../../utils/projectCatalog'
import { useEventRegulation } from '../../composables/useEventRegulation'
import { useToast } from '../../composables/useToast'
import { loadXlsx } from '../../utils/xlsxLoader'
import { getThumbnailUrl } from '../../utils/imageUrl'
import { ELIGIBILITY_STATUS, evaluateSignupProjects } from '../../utils/signupEligibility'
import { signupPeriodText, signupTimestamp } from '../../utils/signupWindow'
import { checkRosterPolicy, findExclusiveConflict, getProjectLimit, getSignupEntryLimit, hasDuplicateRoster } from '../../utils/signupEntryLimits'
import athleteTemplateUrl from '../../assets/files/运动员批量导入模板.xlsx?url'
import BrandMark from '../../components/ui/BrandMark.vue'
import SportsMeetEventIntro from '../../components/SportsMeetEventIntro.vue'

const route = useRoute()
const router = useRouter()
const { currentUser, isAuthenticated } = useAuth()
const {
  formatFileSize,
  formatUploadedAt,
  previewRegulation,
  regulationDownloading,
  regulationDownloadLabel,
} = useEventRegulation()
const { showToast } = useToast()
const AGE_POLICY_STRICT = 'strict'
const AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR = 'allow_younger_with_anchor'

// Each routed instance owns one event, including pending saves and local drafts.
const eventId = route.params.eventId
const selectedId = ref(eventId)
const eventData = ref(null)
const contestGroups = ref([])
const loading = ref(false)
const eventLoadError = ref('')
const events = ref([])
const selectableEvents = computed(() => eventData.value && !events.value.some(item => String(item.id) === String(eventId))
  ? [eventData.value, ...events.value]
  : events.value)
const eventParticipation = ref(null)
const participationLoading = ref(false)
const currentUnitSignup = ref(null)
const isResubmittingSignup = ref(false)
const isReeditingSubmittedSignup = ref(false)
const existingSignupDetailsLoaded = ref(false)
const delegationRules = ref([])
const entryPolicy = ref({})
const canAddDelegation = computed(() => !entryPolicy.value.maxDelegations ||
  delegationCount.value < entryPolicy.value.maxDelegations)
const delegationCount = ref(1)
const athleteDelegations = ref({})
const activeDelegationNo = ref(1)
let disposed = false
let eventRequestVersion = 0
let participationRequestVersion = 0
let signupRequestVersion = 0
let navigationPending = false
let signupOpenVersion = 0

function changeSelectedEvent(event) {
  const nextId = event.target.value
  // Keep the current selection when a navigation guard cancels the switch.
  event.target.value = String(eventId)
  if (String(nextId) === String(eventId)) return
  void router.push({ name: 'event-detail', params: { eventId: nextId } })
}

async function openEventRegulation() {
  if (!eventData.value?.id || !eventData.value?.hasRegulation) return
  try {
    await previewRegulation(eventData.value.id, eventData.value.regulationFileName)
  } catch (error) {
    alert(error.message || '赛事规程打开失败，请稍后重试')
  }
}

async function loadEventData() {
  const requestVersion = ++eventRequestVersion
  loading.value = true
  eventLoadError.value = ''
  eventData.value = null
  contestGroups.value = []
  delegationRules.value = []
  entryPolicy.value = {}
  try {
    const response = await eventApi.getDetail(eventId)
    if (disposed || requestVersion !== eventRequestVersion) return false
    const detail = {
      ...response.data,
      signupPeriod: signupPeriodText(response.data.signupStart, response.data.signupEnd),
      gamePeriod: response.data.gameStart && response.data.gameEnd ? `${response.data.gameStart.slice(0, 10)} 至 ${response.data.gameEnd.slice(0, 10)}` : '未知',
    }

    if (detail.registrationMode === 'SPORTS_MEET') {
      eventData.value = detail
      return true
    }

    const [groupRes, contestRes, itemRes, delegationRes] = await Promise.all([
      contestGroupApi.getList({ eventId: eventId }),
      contestApi.getList(eventId),
      contestGroupItemApi.getList({ eventId: eventId }),
      eventApi.getDelegationRules(eventId)
    ])
    if (disposed || requestVersion !== eventRequestVersion) return false

    eventData.value = detail
    contestGroups.value = buildContestDisplayGroups(groupRes.data || [], contestRes.data || [], itemRes.data || [])
    delegationRules.value = delegationRes.data?.rules || []
    entryPolicy.value = delegationRes.data?.policy || {}
    delegationCount.value = Math.max(1, delegationRules.value.length)
    activeDelegationNo.value = 1

    openKeys.value = new Set(contestGroups.value.map((g) => g.key));
    return true
  } catch (error) {
    if (disposed || requestVersion !== eventRequestVersion) return false
    console.error('获取赛事详情失败:', error)
    eventLoadError.value = error?.message || '赛事详情加载失败，请稍后重试'
    return false
  } finally {
    if (!disposed && requestVersion === eventRequestVersion) loading.value = false
  }
}

async function initializeEvent() {
  const loaded = await loadEventData()
  if (!loaded || disposed || eventData.value?.registrationMode === 'SPORTS_MEET') return
  await Promise.all([loadParticipationStatus(), loadCurrentUnitSignup()])
  if (!disposed && shouldAutoOpenSignup() && (!isUnitAdmin.value || isParticipationConfirmed.value)) await openSignup()
}

onMounted(() => {
  // A list failure must not prevent opening a valid event deep link.
  void eventApi.getList().then(response => {
    if (!disposed) events.value = response.data || []
  }).catch(error => console.error('获取赛事列表失败:', error))
  void initializeEvent()
})

async function prepareNavigation() {
  if (navigationPending || signupSubmissionInProgress) return false
  if (!showSignupModal.value || currentStep.value >= 6) return true
  const draft = buildSignupDraftPayload()
  saveSignupDraft(draft)
  if (hasSignupDraftProgress(draft) && !window.confirm('当前报名尚未提交，草稿会保留，确定离开？')) return false
  navigationPending = true
  try {
    await waitForActiveServerDraftSave()
    await saveServerSignupDraft()
    return true
  } finally {
    navigationPending = false
  }
}

onBeforeRouteLeave(prepareNavigation)
onBeforeRouteUpdate(to => String(to.params.eventId) === String(eventId) ? true : prepareNavigation())

const isInSignupPeriod = computed(() => {
  if (!eventData.value || !eventData.value.signupStart || !eventData.value.signupEnd) {
    return false
  }

  const now = Date.now()
  const signupStart = signupTimestamp(eventData.value.signupStart)
  const signupEnd = signupTimestamp(eventData.value.signupEnd)

  return now >= signupStart && now <= signupEnd;
});

const canSignup = computed(() => {
  return !loading.value && !eventLoadError.value && isInSignupPeriod.value && eventData.value?.auditStatus === 'approved' && eventData.value?.status === 'open';
});

const canConfirmParticipation = computed(() => {
  if (loading.value || eventLoadError.value) return false
  if (!eventData.value || eventData.value.auditStatus !== 'approved') return false
  if (!eventData.value.signupEnd) return true
  return Date.now() <= signupTimestamp(eventData.value.signupEnd)
})

const canCancelParticipation = computed(() => {
  if (!canConfirmParticipation.value) return false
  return !['pending', 'approved'].includes(currentUnitSignup.value?.status)
})

const participationCancelHint = computed(() => {
  if (!canConfirmParticipation.value) return '报名已截止，请联系赛事管理方取消参赛'
  if (['pending', 'approved'].includes(currentUnitSignup.value?.status)) {
    return '请先处理待审核或已通过的正式报名'
  }
  return '取消本单位参加该赛事'
})

const currentUnit = computed(() => currentUser.value?.unit || null)

const isUnitAdmin = computed(() => {
  const user = currentUser.value
  return user?.role === 'user' && user?.unitId && (user.userType === 'unit_admin' || !user.userType)
})

const signupAccountHint = computed(() => {
  if (!isAuthenticated.value || isUnitAdmin.value) return ''
  const user = currentUser.value
  if (user?.userType === 'athlete') return '赛事由单位管理员统一报名。'
  if (user?.userType === 'unit_applicant') {
    return '单位申请审核通过后，才会显示“确认参加”并开放正式报名。'
  }
  if (user?.role === 'user' && !user?.unitId) {
    return '当前账号尚未绑定单位，请先完成单位创建或绑定。'
  }
  return '当前账号不是报名方管理员账号，请切换报名方账号登录后报名。'
})

const participationStatus = computed(() => eventParticipation.value?.status || 'none')

const isParticipationConfirmed = computed(() => participationStatus.value === 'confirmed')

const hasSubmittedSignup = computed(() => Boolean(currentUnitSignup.value?.id))

const isCurrentUnitSignupResubmittable = computed(() => isResubmittableSignupStatus(currentUnitSignup.value?.status))

const hasIncompleteConfirmedSignup = computed(() => {
  return isUnitAdmin.value && isParticipationConfirmed.value && !hasSubmittedSignup.value
})

const participationButtonText = computed(() => {
  if (isParticipationConfirmed.value) return '已确认参加'
  if (participationLoading.value) return '正在核对参赛状态'
  if (canSignup.value) return participationStatus.value === 'cancelled' ? '重新确认并填写报名' : '确认参加并填写报名'
  if (participationStatus.value === 'cancelled') return '重新确认参加'
  return '确认参加'
})

const signupButtonText = computed(() => {
  if (!isAuthenticated.value) return '登录后报名'
  if (!isUnitAdmin.value) {
    if (currentUser.value?.userType === 'unit_applicant') return '单位审核中'
    if (currentUser.value?.role === 'user' && !currentUser.value?.unitId) return '绑定单位后报名'
    return '请切换报名方账号'
  }
  if (eventData.value?.auditStatus !== 'approved') return '暂不可报名'
  if (eventData.value?.status === 'upcoming') return '报名未开始'
  if (eventData.value?.status !== 'open') return '报名已结束'
  if (currentUnitSignup.value?.status === 'draft' && canSignup.value) return '继续报名'
  if (currentUnitSignup.value?.status === 'pending' && canSignup.value) return '修改报名'
  if (currentUnitSignup.value?.status === 'approved' && canSignup.value) return '修改报名（需重新审核）'
  if (isCurrentUnitSignupResubmittable.value && canSignup.value) return '修改后重新提交'
  if (hasIncompleteConfirmedSignup.value && canSignup.value) return '继续报名'
  return '点击报名'
})

async function loadParticipationStatus() {
  const requestVersion = ++participationRequestVersion
  participationLoading.value = false
  eventParticipation.value = null
  if (!selectedId.value || !isUnitAdmin.value || !currentUnit.value?.id) return
  const unitId = currentUnit.value.id

  try {
    participationLoading.value = true
    const response = await eventUnitParticipationApi.getMyUnit()
    if (disposed || requestVersion !== participationRequestVersion || currentUnit.value?.id !== unitId) return
    eventParticipation.value = (response.data || []).find(item =>
      Number(item.eventId) === Number(selectedId.value)
    ) || null
  } catch (error) {
    console.error('加载参赛确认状态失败:', error)
  } finally {
    if (requestVersion === participationRequestVersion) participationLoading.value = false
  }
}

async function loadCurrentUnitSignup() {
  const requestVersion = ++signupRequestVersion
  currentUnitSignup.value = null
  if (!selectedId.value || !isUnitAdmin.value || !currentUnit.value?.id) return
  const unitId = currentUnit.value.id

  try {
    const signupsRes = await signupApi.getByEventId(selectedId.value)
    if (disposed || requestVersion !== signupRequestVersion || currentUnit.value?.id !== unitId) return
    currentUnitSignup.value = (signupsRes.data || [])
      .filter(item => Number(item.unitId) === Number(unitId))
      .sort((a, b) => Number(b.id) - Number(a.id))[0] || null
  } catch (error) {
    console.error('加载当前单位报名状态失败:', error)
  }
}

async function confirmCurrentParticipation() {
  if (loading.value || participationLoading.value || isParticipationConfirmed.value) return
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

  const unitId = currentUnit.value.id
  const actor = currentUser.value.id
  const sameAccount = () => !disposed && !navigationPending && currentUser.value?.id === actor
    && currentUnit.value?.id === unitId && String(route.params.eventId) === String(eventId)
  loading.value = true
  try {
    const response = await eventUnitParticipationApi.confirm({
      eventId: Number(selectedId.value),
      unitId: Number(unitId)
    })
    if (!sameAccount()) return
    eventParticipation.value = response.data
    await loadCurrentUnitSignup()
  } catch (error) {
    console.error('确认参赛失败:', error)
    if (sameAccount()) alert(error?.message || '确认参赛失败，请稍后再试')
    return
  } finally {
    loading.value = false
  }
  if (!sameAccount()) return
  // canSignup and openSignup both guard against an in-flight confirmation.
  if (canSignup.value && isParticipationConfirmed.value) await openSignup()
  else if (isParticipationConfirmed.value) showToast('已确认参加，请在报名开放后填写报名信息。', 'success')
  else showToast('参赛状态尚未确认，请刷新后再试。', 'warning')
}

async function cancelCurrentParticipation() {
  if (!eventParticipation.value?.id || loading.value) return
  if (!window.confirm('确定取消参赛吗？取消后，本单位将不再出现在该赛事的待报名单位中。')) return
  loading.value = true
  try {
    eventParticipation.value = (await eventUnitParticipationApi.cancel(eventParticipation.value.id)).data
    alert('已取消参赛')
  } catch (error) {
    alert(error?.message || '取消参赛失败')
  } finally {
    loading.value = false
  }
}

watch(currentUser, () => {
  loadParticipationStatus()
  loadCurrentUnitSignup()
});

function shouldAutoOpenSignup() {
  return route.query.startSignup === '1' || route.query.resubmitSignup === '1'
}

function isResubmittableSignupStatus(status) {
  return status === 'rejected' || status === 'withdrawn' || status === 'draft'
}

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

function getContestRowGridStyle(row) {
  const columnCount = Math.max(row?.displayCells?.length || 1, 1)
  return {
    '--contest-grid-template': `320px repeat(${columnCount}, minmax(0, 1fr))`
  }
}

const showSignupModal = ref(false)
const isSignupFullscreen = ref(false)
const showSignupListDrawer = ref(false)
const lockedBodyScrollY = ref(0)
let previousBodyStyles = null
const currentStep = ref(1)
const mobileSignupStage = ref('athletes')
const signupModalContent = ref(null)
const mobileSignupHeading = ref(null)
const signupListCloseButton = ref(null)
let signupListOpener = null
const mobileSignupStageTitles = {
  athletes: '选择运动员',
  projects: '选择项目',
  levels: '设置组别和级别'
}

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
const expandedUnavailableGroupProjects = ref([])
const showInlineAthleteModal = ref(false)
const inlineAthleteMode = ref('add')
const showInlineTeamModal = ref(false)
const inlineAthletePhotoInput = ref(null)
const inlineTeamPhotoInput = ref(null)
const inlineAthleteImportInput = ref(null)
const inlineAthleteForm = reactive({
  id: '',
  name: '',
  gender: '男',
  birthDate: '',
  idNumber: '',
  identityType: '',
  issuingCountry: '',
  phone: '',
  photoUrl: ''
})
const inlineTeamForm = reactive({
  name: '',
  role: '教练',
  phone: '',
  idNumber: '',
  photoUrl: ''
})
const hasTeamMembers = computed(() => headCoaches.value.length > 0 || leaders.value.length > 0 || staff.value.length > 0)
const showSignupDraftConfirm = ref(false)
const signupDraftConfirmUpdatedAt = ref('')
const serverDraftSaving = ref(false)
const lastServerDraftSavedAt = ref('')
const serverDraftError = ref('')
let pendingSignupDraftConfirmResolve = null
let serverDraftTimer = null
let serverDraftSavePromise = null
let queuedServerDraftSave = null
let lastServerDraftPayloadFingerprint = ''
let signupSubmissionInProgress = false
const SIGNUP_DRAFT_STORAGE_PREFIX = 'signup-flow-draft:v1'

const delegationRulesEnabled = computed(() => delegationRules.value.length > 0)
const availableDelegations = computed(() =>
  Array.from({ length: Math.max(1, delegationCount.value) }, (_, index) => index + 1)
)

function normalizeDelegationNo(value) {
  const delegationNo = Number(value)
  return Number.isInteger(delegationNo) && delegationNo > 0 ? delegationNo : 1
}

function getDelegationShortName(delegationNo) {
  const names = ['一', '二', '三', '四', '五', '六', '七', '八', '九', '十']
  const normalized = normalizeDelegationNo(delegationNo)
  return `${names[normalized - 1] || normalized}队`
}

function getDelegationFullName(delegationNo) {
  return `${selectedUnit.value?.name || currentUnit.value?.name || ''}${getDelegationShortName(delegationNo)}`
}

function getDelegationMaxAthletes(delegationNo) {
  if (!delegationRulesEnabled.value) return null
  const normalized = normalizeDelegationNo(delegationNo)
  const rule = [...delegationRules.value]
    .filter(item => Number(item.delegationNo) <= normalized)
    .sort((a, b) => Number(b.delegationNo) - Number(a.delegationNo))[0]
  return rule?.maxAthletes ?? null
}

function getDelegationAthleteCount(delegationNo) {
  const normalized = normalizeDelegationNo(delegationNo)
  return selectedEventAthleteIds.value.filter(id =>
    normalizeDelegationNo(athleteDelegations.value[String(id)]) === normalized
  ).length
}

function addDelegation() {
  if (!delegationRulesEnabled.value || !canAddDelegation.value) return
  delegationCount.value += 1
  activeDelegationNo.value = delegationCount.value
  resetDraft(false)
}

function removeDelegation(delegationNo) {
  if (!delegationRulesEnabled.value || delegationCount.value <= 1) return

  const destination = Math.max(1, delegationNo - 1)
  const hasEntries = signupItems.value.some(item => normalizeDelegationNo(item.delegationNo) === delegationNo)
  if (getDelegationAthleteCount(delegationNo) > 0 || hasEntries) {
    const destinationName = delegationNo === 1 ? '原二队（补位后的一队）' : getDelegationShortName(destination)
    const confirmed = confirm(
      `删除${getDelegationShortName(delegationNo)}后，该队的运动员和报名项目将转入${destinationName}，后续队伍依次补位。确定删除吗？`
    )
    if (!confirmed) return
  }

  function renumber(currentNo) {
    const number = normalizeDelegationNo(currentNo)
    if (number === delegationNo) return destination
    return number > delegationNo ? number - 1 : number
  }

  athleteDelegations.value = Object.fromEntries(
    selectedEventAthleteIds.value.map(id => [String(id), renumber(athleteDelegations.value[String(id)])])
  )
  signupItems.value = signupItems.value.map(item => ({
    ...item,
    delegationNo: renumber(item.delegationNo)
  }))
  if (activeDelegationNo.value === delegationNo) resetDraft(false)
  activeDelegationNo.value = renumber(activeDelegationNo.value)
  delegationCount.value -= 1
}

function switchDelegation(delegationNo) {
  const nextDelegationNo = normalizeDelegationNo(delegationNo)
  if (activeDelegationNo.value === nextDelegationNo) return
  activeDelegationNo.value = nextDelegationNo
  resetDraft(false)
}

function getSignupDraftKey(userId, eventId, unitId) {
  if (!userId || !eventId || !unitId) return ''
  return `${SIGNUP_DRAFT_STORAGE_PREFIX}:${userId}:${eventId}:${unitId}`
}

function getCurrentSignupDraftKey() {
  return getSignupDraftKey(currentUser.value?.id, selectedId.value, selectedUnit.value?.id)
}

function normalizeDraftIds(value) {
  if (!Array.isArray(value)) return []
  return Array.from(new Set(value.map(id => Number(id)).filter(id => Number.isFinite(id) && id > 0)))
}

function clampSignupDraftStep(value) {
  const step = Number(value) || 1
  return Math.min(Math.max(step, 1), 5)
}

function getCheckedIds(list) {
  return list.filter(member => member.checked).map(member => Number(member.id)).filter(Boolean)
}

function applyCheckedIds(list, ids) {
  const checkedIds = new Set(normalizeDraftIds(ids))
  list.forEach(member => {
    member.checked = checkedIds.has(Number(member.id))
  })
}

function buildSignupDraftPayload() {
  return {
    version: 2,
    eventId: Number(selectedId.value),
    unitId: Number(selectedUnit.value?.id),
    userId: Number(currentUser.value?.id),
    currentStep: clampSignupDraftStep(currentStep.value),
    selectedSignupType: selectedSignupType.value,
    selectedEventAthleteIds: normalizeDraftIds(selectedEventAthleteIds.value),
    athleteDelegations: { ...athleteDelegations.value },
    delegationCount: delegationCount.value,
    activeDelegationNo: activeDelegationNo.value,
    headCoachIds: getCheckedIds(headCoaches.value),
    leaderIds: getCheckedIds(leaders.value),
    staffIds: getCheckedIds(staff.value),
    signupItems: signupItems.value.map(item => ({
      id: item.id,
      delegationNo: normalizeDelegationNo(item.delegationNo),
      signupType: item.signupType,
      participantName: item.participantName,
      participantNumber: item.participantNumber,
      athleteIds: normalizeDraftIds(item.athleteIds),
      members: Array.isArray(item.members) ? item.members.map(member => ({ ...member })) : [],
      contestId: item.contestId,
      contestName: item.contestName,
      contestGroupId: item.contestGroupId,
      groupName: item.groupName,
      item: item.item
    })),
    draftMemberIds: normalizeDraftIds(draftMemberIds.value),
    draftContestId: draftContestId.value,
    draftGroupId: draftGroupId.value,
    draftItemName: draftItemName.value,
    draftContestIds: normalizeDraftIds(draftContestIds.value),
    draftProjectChoices: { ...draftProjectChoices.value },
    draftParticipantName: draftParticipantName.value
  }
}

function buildServerSignupDraftState() {
  const draft = buildSignupDraftPayload()
  return {
    ...draft,
    signupItems: draft.signupItems.map(({ members, ...item }) => item)
  }
}

function hasSignupDraftProgress(payload) {
  if (!payload) return false
  return Number(payload.currentStep) > 1 ||
    normalizeDraftIds(payload.selectedEventAthleteIds).length > 0 ||
    normalizeDraftIds(payload.headCoachIds).length > 0 ||
    normalizeDraftIds(payload.leaderIds).length > 0 ||
    normalizeDraftIds(payload.staffIds).length > 0 ||
    normalizeDraftIds(payload.draftMemberIds).length > 0 ||
    normalizeDraftIds(payload.draftContestIds).length > 0 ||
    String(payload.draftParticipantName || '').trim() !== '' ||
    (Array.isArray(payload.signupItems) && payload.signupItems.length > 0)
}

function saveSignupDraft(payload = buildSignupDraftPayload()) {
  const key = getCurrentSignupDraftKey()
  if (!key || currentStep.value >= 6) return
  try {
    if (!hasSignupDraftProgress(payload)) {
      localStorage.removeItem(key)
      return
    }
    localStorage.setItem(key, JSON.stringify({
      ...payload,
      updatedAt: new Date().toISOString()
    }))
  } catch (error) {
    console.warn('保存报名草稿失败:', error)
  }
}

function loadSignupDraft(userId, eventId, unitId) {
  const key = getSignupDraftKey(userId, eventId, unitId)
  if (!key) return null
  try {
    const raw = localStorage.getItem(key)
    if (!raw) return null
    const draft = JSON.parse(raw)
    if (!hasSignupDraftProgress(draft)) {
      localStorage.removeItem(key)
      return null
    }
    return draft
  } catch (error) {
    console.warn('读取报名草稿失败:', error)
    localStorage.removeItem(key)
    return null
  }
}

function normalizeServerSignupDraft(snapshot) {
  const payload = snapshot?.payload
  if (!payload) return null
  const state = payload.draftState && typeof payload.draftState === 'object'
    ? payload.draftState
    : {}
  const signupItems = Array.isArray(state.signupItems)
    ? state.signupItems
    : (Array.isArray(payload.items) ? payload.items : [])
  const selectedEventAthleteIds = normalizeDraftIds(
    state.selectedEventAthleteIds ||
    signupItems.flatMap(item => item?.athleteIds || [])
  )
  return {
    version: state.version || 3,
    eventId: Number(payload.eventId),
    unitId: Number(payload.unitId),
    userId: Number(payload.userId),
    currentStep: state.currentStep || (signupItems.length > 0 ? 5 : 1),
    selectedSignupType: state.selectedSignupType || 'individual',
    selectedEventAthleteIds,
    athleteDelegations: state.athleteDelegations || {},
    delegationCount: state.delegationCount || 1,
    activeDelegationNo: state.activeDelegationNo || 1,
    headCoachIds: state.headCoachIds || payload.coachIds || [],
    leaderIds: state.leaderIds || payload.coachIds || [],
    staffIds: state.staffIds || payload.coachIds || [],
    signupItems,
    draftMemberIds: state.draftMemberIds || [],
    draftContestId: state.draftContestId || '',
    draftGroupId: state.draftGroupId || '',
    draftItemName: state.draftItemName || '',
    draftContestIds: state.draftContestIds || [],
    draftProjectChoices: state.draftProjectChoices || {},
    draftParticipantName: state.draftParticipantName || '',
    updatedAt: snapshot.updatedAt
  }
}

function getSignupDraftTimestamp(draft) {
  const timestamp = new Date(draft?.updatedAt || 0).getTime()
  return Number.isFinite(timestamp) ? timestamp : 0
}

function clearSignupDraft(userId = currentUser.value?.id, eventId = selectedId.value, unitId = selectedUnit.value?.id) {
  const key = getSignupDraftKey(userId, eventId, unitId)
  if (!key) return
  try {
    localStorage.removeItem(key)
  } catch (error) {
    console.warn('清除报名草稿失败:', error)
  }
}

function formatSignupDraftUpdatedAt(value) {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return date.toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit'
  })
}

function askContinueSignupDraft(updatedAtText) {
  signupDraftConfirmUpdatedAt.value = updatedAtText || ''
  showSignupDraftConfirm.value = true
  return new Promise(resolve => {
    pendingSignupDraftConfirmResolve = resolve
  })
}

function resolveSignupDraftConfirm(shouldContinue) {
  showSignupDraftConfirm.value = false
  signupDraftConfirmUpdatedAt.value = ''
  const resolve = pendingSignupDraftConfirmResolve
  pendingSignupDraftConfirmResolve = null
  resolve?.(shouldContinue)
}

function normalizeSignupDraftItems(items) {
  if (!Array.isArray(items)) return []
  const athleteIdSet = new Set(athletes.value.map(athlete => Number(athlete.id)))
  return items
    .map(item => {
      const athleteIds = normalizeDraftIds(item.athleteIds).filter(id => athleteIdSet.has(id))
      if (athleteIds.length === 0) return null
      const members = athleteIds.map(id => {
        const athlete = getAthleteById(id)
        const savedMember = (item.members || []).find(member => Number(member.athleteId) === id) || {}
        return {
          ...savedMember,
          athleteId: id,
          name: athlete?.name || savedMember.name || '',
          gender: athlete?.gender || savedMember.gender || '',
          idCard: athlete?.idCard || savedMember.idCard || '',
          phone: athlete?.phone || savedMember.phone || '',
          photoUrl: athlete?.photoUrl || savedMember.photoUrl || ''
        }
      })
      const group = signupContestGroups.value.find(group => Number(group.id) === Number(item.contestGroupId))
      return {
        ...item,
        id: item.id || `draft-${Date.now()}-${Math.random().toString(36).slice(2)}`,
        delegationNo: normalizeDelegationNo(item.delegationNo),
        signupType: ['individual', 'team', 'mixed'].includes(item.signupType) ? item.signupType : 'individual',
        participantName: item.participantName || getDefaultParticipantName(item.signupType || 'individual', members),
        participantNumber: item.participantNumber || '提交后生成',
        athleteIds,
        members,
        contestId: Number(item.contestId || group?.contestId || 0),
        contestName: item.contestName || getContestName(item.contestId || group?.contestId),
        contestGroupId: Number(item.contestGroupId),
        groupName: item.groupName || getGroupName(item.contestGroupId),
        item: item.item || ''
      }
    })
    .filter(item => item && item.contestGroupId && item.item)
}

function restoreSignupDraft(draft) {
  const athleteIdSet = new Set(athletes.value.map(athlete => Number(athlete.id)))
  selectedSignupType.value = ['individual', 'team', 'mixed'].includes(draft.selectedSignupType)
    ? draft.selectedSignupType
    : 'individual'
  applyCheckedIds(headCoaches.value, draft.headCoachIds)
  applyCheckedIds(leaders.value, draft.leaderIds)
  applyCheckedIds(staff.value, draft.staffIds)
  selectedEventAthleteIds.value = normalizeDraftIds(draft.selectedEventAthleteIds).filter(id => athleteIdSet.has(id))
  athleteDelegations.value = Object.fromEntries(
    selectedEventAthleteIds.value.map(id => [
      String(id),
      normalizeDelegationNo(draft.athleteDelegations?.[String(id)])
    ])
  )
  signupItems.value = normalizeSignupDraftItems(draft.signupItems)
  const selectedIds = new Set(selectedEventAthleteIds.value.map(id => Number(id)))
  signupItems.value.forEach(item => {
    item.athleteIds.forEach(id => {
      selectedIds.add(Number(id))
      athleteDelegations.value[String(id)] = normalizeDelegationNo(item.delegationNo)
    })
  })
  normalizeDraftIds(draft.draftMemberIds).forEach(id => selectedIds.add(Number(id)))
  selectedEventAthleteIds.value = Array.from(selectedIds).filter(id => athleteIdSet.has(id))
  selectedEventAthleteIds.value.forEach(id => {
    if (!athleteDelegations.value[String(id)]) {
      athleteDelegations.value[String(id)] = normalizeDelegationNo(draft.activeDelegationNo)
    }
  })
  delegationCount.value = Math.max(
    1,
    normalizeDelegationNo(draft.delegationCount ?? delegationRules.value.length),
    ...Object.values(athleteDelegations.value).map(normalizeDelegationNo)
  )
  activeDelegationNo.value = Math.min(
    normalizeDelegationNo(draft.activeDelegationNo),
    delegationCount.value
  )
  draftMemberIds.value = normalizeDraftIds(draft.draftMemberIds).filter(id => athleteIdSet.has(id))
  draftContestId.value = draft.draftContestId || ''
  draftGroupId.value = draft.draftGroupId || ''
  draftItemName.value = draft.draftItemName || ''
  draftContestIds.value = normalizeDraftIds(draft.draftContestIds)
  draftProjectChoices.value = draft.draftProjectChoices && typeof draft.draftProjectChoices === 'object'
    ? { ...draft.draftProjectChoices }
    : {}
  draftParticipantName.value = draft.draftParticipantName || ''
  normalizeDraftProjectChoices()
  if (canChooseDraftProjects.value) {
    mobileSignupStage.value = draftContestIds.value.length ? 'levels' : 'projects'
  }
  currentStep.value = clampSignupDraftStep(draft.currentStep)
}

function buildSignupSubmissionPayload() {
  const selectedCoaches = [
    ...headCoaches.value.filter(c => c.checked),
    ...leaders.value.filter(l => l.checked),
    ...staff.value.filter(s => s.checked)
  ]

  return {
    eventId: Number(selectedId.value),
    unitId: Number(selectedUnit.value?.id),
    userId: Number(currentUser.value?.id),
    coachIds: selectedCoaches.map(coach => coach.id),
    existingDetailsLoaded: existingSignupDetailsLoaded.value,
    draftState: buildServerSignupDraftState(),
    items: signupItems.value.map(item => ({
      delegationNo: normalizeDelegationNo(item.delegationNo),
      signupType: item.signupType,
      participantName: item.participantName,
      athleteIds: item.athleteIds,
      contestGroupId: item.contestGroupId,
      item: item.item
    }))
  }
}

function canSaveServerSignupDraft() {
  return !signupSubmissionInProgress &&
    showSignupModal.value &&
    currentStep.value < 6 &&
    selectedId.value &&
    selectedUnit.value?.id &&
    currentUser.value?.id
}

function getServerDraftFingerprint(payload) {
  return JSON.stringify(payload)
}

async function persistServerSignupDraft(payload, fingerprint, notify) {
  serverDraftSaving.value = true
  serverDraftError.value = ''
  serverDraftSavePromise = signupApi.saveDraft(payload)
  try {
    const response = await serverDraftSavePromise
    lastServerDraftPayloadFingerprint = fingerprint
    lastServerDraftSavedAt.value = response.data?.updatedAt || new Date().toISOString()
    if (notify) {
      alert(response.data?.changed === false ? '草稿内容没有变化' : '已暂存，可稍后继续报名')
    }
    return response.data || null
  } catch (error) {
    console.error('服务端暂存报名失败:', error)
    serverDraftError.value = error?.message || '暂存失败'
    if (notify) {
      alert(error?.message || '暂存失败，已保存在当前浏览器，网络恢复后会继续同步。')
    }
    return null
  } finally {
    serverDraftSavePromise = null
    const queued = queuedServerDraftSave
    queuedServerDraftSave = null
    if (queued && !disposed && !navigationPending && !signupSubmissionInProgress && queued.fingerprint !== lastServerDraftPayloadFingerprint) {
      void persistServerSignupDraft(queued.payload, queued.fingerprint, queued.notify)
    } else {
      serverDraftSaving.value = false
    }
  }
}

async function saveServerSignupDraft({ notify = false } = {}) {
  const localDraft = buildSignupDraftPayload()
  saveSignupDraft(localDraft)
  if (!canSaveServerSignupDraft()) return null
  if (!hasSignupDraftProgress(localDraft)) {
    if (notify) {
      alert('当前还没有需要暂存的报名内容')
    }
    return null
  }

  const payload = buildSignupSubmissionPayload()
  const fingerprint = getServerDraftFingerprint(payload)
  if (fingerprint === lastServerDraftPayloadFingerprint) {
    if (notify) {
      alert('草稿内容没有变化')
    }
    return null
  }
  if (serverDraftSavePromise) {
    queuedServerDraftSave = { payload, fingerprint, notify }
    return serverDraftSavePromise
  }
  return persistServerSignupDraft(payload, fingerprint, notify)
}

function scheduleServerSignupDraftSave() {
  saveSignupDraft()
  if (disposed || navigationPending) return
  if (!canSaveServerSignupDraft()) return
  if (serverDraftTimer) {
    clearTimeout(serverDraftTimer)
  }
  serverDraftTimer = window.setTimeout(() => {
    serverDraftTimer = null
    saveServerSignupDraft()
  }, 4000)
}

async function waitForActiveServerDraftSave() {
  if (serverDraftTimer) {
    clearTimeout(serverDraftTimer)
    serverDraftTimer = null
  }
  queuedServerDraftSave = null
  if (serverDraftSavePromise) {
    try {
      await serverDraftSavePromise
    } catch (error) {
      console.warn('等待暂存完成失败，继续正式提交:', error)
    }
  }
}

async function manualSaveSignupDraft() {
  await saveServerSignupDraft({ notify: true })
}

const filteredAthletes = computed(() => {
  const keyword = athleteSearch.value.trim().toLowerCase()
  return selectedEventAthletes.value.filter(athlete => {
    const delegationMatched = normalizeDelegationNo(athleteDelegations.value[String(athlete.id)]) === activeDelegationNo.value
    const genderMatched = !athleteGenderFilter.value || athlete.gender === athleteGenderFilter.value
    const keywordMatched = !keyword ||
      String(athlete.name || '').toLowerCase().includes(keyword) ||
      String(athlete.idCard || '').toLowerCase().includes(keyword) ||
      String(athlete.phone || '').toLowerCase().includes(keyword)
    return delegationMatched && genderMatched && keywordMatched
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

const draftProjectBlockReason = computed(() => {
  const count = selectedDraftAthletes.value.length
  if (selectedSignupType.value === 'individual' && count < 1) {
    return '选择 1 名运动员'
  }
  if (selectedSignupType.value === 'mixed' && count < 2) {
    return '混双需选 1 男 1 女'
  }
  if (selectedSignupType.value === 'team' && count < 1) {
    return '选择团队成员（至少 2 人）'
  }
  return ''
})

const canChooseDraftProjects = computed(() => !draftProjectBlockReason.value)

const signupProjectEvaluations = computed(() => {
  const duplicateContestIds = signupContests.value
    .filter(contest => !contest.allowMultipleItems && isDraftProjectDuplicate(contest.id))
    .map(contest => contest.id)
  return evaluateSignupProjects({
    contests: signupContests.value,
    groups: signupContestGroups.value,
    items: signupContestGroupItems.value,
    signupType: selectedSignupType.value,
    members: selectedDraftAthletes.value,
    duplicateContestIds
  })
})

const draftProjectEligibilityMap = computed(() => {
  return new Map(signupProjectEvaluations.value.map(evaluation => [
    Number(evaluation.contest.id),
    evaluation
  ]))
})

const draftContests = computed(() => {
  return signupProjectEvaluations.value.map(evaluation => evaluation.contest)
})

const draftProjectForms = computed(() => {
  return draftContestIds.value
    .map(contestId => {
      const contest = draftContests.value.find(item => Number(item.id) === Number(contestId))
      if (!contest) return null
      const evaluation = getDraftProjectEligibility(contest.id)
      if (!evaluation || evaluation.status === ELIGIBILITY_STATUS.BLOCKED) return null
      const groups = evaluation.eligibleGroups.map(result => result.group)
      const choice = getDraftProjectChoice(contest.id)
      const selectedGroup = groups.find(group => Number(group.id) === Number(choice.groupId)) || null
      const selectedGroupEvaluation = evaluation.eligibleGroups.find(result =>
        Number(result.group.id) === Number(selectedGroup?.id)
      ) || null
      const teamLimit = selectedSignupType.value === 'team'
        ? getUnitEntryLimit(selectedGroup, selectedSignupType.value, selectedDraftAthletes.value)
        : null
      const athleteIds = selectedDraftAthletes.value.map(member => member.id)
      const projectLimit = getProjectLimit(contest, signupItems.value, athleteIds, activeDelegationNo.value)
      const levels = (selectedGroupEvaluation?.eligibleLevels || []).map(({ name }) => {
        const limit = selectedSignupType.value === 'individual'
          ? getUnitEntryLimit(selectedGroup, selectedSignupType.value, selectedDraftAthletes.value, name)
          : null
        const registered = contest.allowMultipleItems && Boolean(findDuplicateProject(selectedSignupType.value, athleteIds, contest.id, name))
        return { name, limit, registered, full: isEntryLimitFull(teamLimit || limit) }
      })
      const quotaBlocked = projectLimit?.exceeded || levels.some(level => choice.itemNames.includes(level.name) && (level.full || level.registered))
        || (levels.length > 0 && levels.every(level => level.full || level.registered))
      return {
        contest,
        evaluation,
        groups,
        choice,
        selectedGroup,
        selectedGroupEvaluation,
        levels,
        teamLimit,
        projectLimit,
        quotaBlocked,
        unavailableGroups: evaluation.ineligibleGroups
      }
    })
    .filter(Boolean)
})

const draftConflict = computed(() => {
  if (!draftProjectForms.value.length) return ''
  const athleteIds = selectedDraftAthletes.value.map(member => member.id)
  return findExclusiveConflict(signupContests.value, [
    ...signupItems.value,
    ...draftProjectForms.value.map(({ contest }) => ({ contestId: contest.id, athleteIds }))
  ])
})

const hasBlockedDraftQuota = computed(() => Boolean(draftConflict.value) || draftProjectForms.value.some(form => form.quotaBlocked))

const mobileDraftMemberNames = computed(() => selectedDraftAthletes.value
  .map(athlete => athlete.name || '未填写姓名').join('、'))

watch([canChooseDraftProjects, () => draftProjectForms.value.length], ([canChoose, formCount]) => {
  if (!canChoose) mobileSignupStage.value = 'athletes'
  else if (!formCount && mobileSignupStage.value === 'levels') mobileSignupStage.value = 'projects'
})

watch(mobileSignupStage, () => {
  if (currentStep.value === 4 && mobileSignupHeading.value?.getClientRects().length) {
    signupModalContent.value.scrollTop = 0
  }
}, { flush: 'post' })

async function showMobileSignupStage(stage) {
  mobileSignupStage.value = stage
  await nextTick()
  mobileSignupHeading.value?.focus({ preventScroll: true })
}

function getUnitEntryLimit(group, signupType, members, itemName) {
  return getSignupEntryLimit({
    group,
    items: signupContestGroupItems.value,
    entries: signupItems.value,
    signupType,
    members,
    itemName
  })
}

function isEntryLimitFull(limit) {
  return limit !== null && limit.used >= limit.maximum
}

function formatEntryLimitUsage(limit) {
  return `已选 ${limit.used} ${limit.unit}，每单位最多 ${limit.maximum} ${limit.unit}${isEntryLimitFull(limit) ? '（已满）' : ''}`
}

function getEntryLimitAdjustment(signupType) {
  return signupType === 'team'
    ? '请选择其他符合条件的组别，或从报名清单移除一支同组别、同性别的队伍。'
    : '请选择其他符合条件的级别，或从报名清单移除一名已报该级别的运动员。'
}

const draftGroups = computed(() => {
  return getDraftGroupsByContest(draftContestId.value)
})

const draftGroupHint = computed(() => {
  const invalidMembers = selectedDraftAthletes.value.filter(member => getIdCardError(member.idCard, member.identityType))
  if (invalidMembers.length > 0) {
    return `以下运动员证件号无效，无法自动匹配项目级别：${invalidMembers.map(member => member.name || '未命名').join('、')}`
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
  if (!contestId) {
    return signupProjectEvaluations.value.flatMap(evaluation =>
      evaluation.eligibleGroups.map(result => result.group)
    )
  }
  const evaluation = getDraftProjectEligibility(contestId)
  return evaluation?.eligibleGroups.map(result => result.group) || []
}

function getDraftLevelsForGroup(group) {
  if (!group) return []
  const evaluation = getDraftProjectEligibility(group.contestId)
  const groupEvaluation = evaluation?.eligibleGroups.find(result =>
    Number(result.group.id) === Number(group.id)
  )
  return groupEvaluation?.eligibleLevels.map(level => level.name) || []
}

function getCompatibleConfiguredItems(group, itemName = '') {
  const scopeSet = getDraftGenderScopes(group)
  return signupContestGroupItems.value.filter(item => {
    if (Number(item.contestGroupId) !== Number(group.id)) return false
    if (item.signupType !== selectedSignupType.value) return false
    if (!scopeSet.has(item.genderScope || 'all')) return false
    if (itemName && !splitItems(item.itemName).includes(itemName)) return false
    if (selectedSignupType.value !== 'team' || selectedDraftAthletes.value.length === 0) return true
    return isTeamMemberRuleSatisfied(item, selectedDraftAthletes.value)
  })
}

function getAllMatchingConfiguredItems(group, itemName = '') {
  const scopeSet = getDraftGenderScopes(group)
  return signupContestGroupItems.value.filter(item =>
    Number(item.contestGroupId) === Number(group.id) &&
    item.signupType === selectedSignupType.value &&
    scopeSet.has(item.genderScope || 'all') &&
    (!itemName || splitItems(item.itemName).includes(itemName))
  )
}

function getDraftLevelRuleText(groupId, itemName) {
  const group = signupContestGroups.value.find(item => Number(item.id) === Number(groupId))
  if (!group) return ''
  const item = getAllMatchingConfiguredItems(group, itemName)
    .find(candidate => formatTeamMemberRule(candidate))
  return item ? formatTeamMemberRule(item) : ''
}

function getDraftProjectChoice(contestId) {
  const choice = draftProjectChoices.value[String(contestId)]
  if (!choice) return { groupId: '', itemNames: [] }
  // Older drafts stored a single selected level.
  const names = Array.isArray(choice.itemNames) ? choice.itemNames : [choice.itemName].filter(Boolean)
  const contest = signupContests.value.find(entry => Number(entry.id) === Number(contestId))
  return { groupId: choice.groupId, itemNames: contest?.allowMultipleItems ? names : names.slice(0, 1) }
}

function getDraftProjectEligibility(contestId) {
  return draftProjectEligibilityMap.value.get(Number(contestId)) || null
}

function getDraftProjectStatusClass(contestId) {
  return getDraftProjectEligibility(contestId)?.status || ELIGIBILITY_STATUS.BLOCKED
}

function getDraftProjectStatusLabel(contestId) {
  return getDraftProjectEligibility(contestId)?.statusLabel || '当前不可报名'
}

function getDraftProjectShortReason(contestId) {
  return getDraftProjectEligibility(contestId)?.shortReason || '当前配置无法匹配'
}

function getDefaultDraftGroupId(contestId) {
  const groups = getDraftGroupsByContest(contestId)
  const compatibleGroup = groups.find(group => getDraftLevelsForGroup(group).length > 0)
  return compatibleGroup?.id || groups[0]?.id || ''
}

function normalizeDraftProjectChoices() {
  const availableContestIds = new Set(signupProjectEvaluations.value
    .filter(evaluation => evaluation.status !== ELIGIBILITY_STATUS.BLOCKED)
    .map(evaluation => Number(evaluation.contest.id)))
  draftContestIds.value = draftContestIds.value.filter(contestId => availableContestIds.has(Number(contestId)))

  const nextChoices = {}
  draftContestIds.value.forEach(contestId => {
    const key = String(contestId)
    const groups = getDraftGroupsByContest(contestId)
    const current = getDraftProjectChoice(contestId)
    let groupId = current.groupId
    if (!groupId || !groups.some(group => Number(group.id) === Number(groupId))) {
      groupId = getDefaultDraftGroupId(contestId)
    }
    const group = groups.find(item => Number(item.id) === Number(groupId))
    const levels = group ? getDraftLevelsForGroup(group) : []
    const itemNames = current.itemNames.filter(name => levels.includes(name))
    nextChoices[key] = { groupId, itemNames }
  })
  draftProjectChoices.value = nextChoices
}

function isDraftContestSelected(contestId) {
  return draftContestIds.value.some(id => Number(id) === Number(contestId))
}

function isDraftProjectDuplicate(contestId) {
  if (selectedDraftAthletes.value.length === 0) return false
  const athleteIds = selectedDraftAthletes.value.map(member => member.id)
  return Boolean(findDuplicateProject(selectedSignupType.value, athleteIds, contestId))
}

function isDraftProjectDisabled(contestId) {
  return getDraftProjectStatusClass(contestId) === ELIGIBILITY_STATUS.BLOCKED
}

function removeDraftContest(contestId) {
  const existingIndex = draftContestIds.value.findIndex(id => Number(id) === Number(contestId))
  if (existingIndex < 0) return
  draftContestIds.value.splice(existingIndex, 1)
  const nextChoices = { ...draftProjectChoices.value }
  delete nextChoices[String(contestId)]
  draftProjectChoices.value = nextChoices
}

function toggleDraftContest(contestId) {
  if (isDraftContestSelected(contestId)) {
    removeDraftContest(contestId)
    return
  }
  if (isDraftProjectDisabled(contestId)) return
  draftContestIds.value.push(contestId)
  normalizeDraftProjectChoices()
}

function isUnavailableGroupsExpanded(contestId) {
  return expandedUnavailableGroupProjects.value.some(id => Number(id) === Number(contestId))
}

function toggleUnavailableGroups(contestId) {
  if (isUnavailableGroupsExpanded(contestId)) {
    expandedUnavailableGroupProjects.value = expandedUnavailableGroupProjects.value
      .filter(id => Number(id) !== Number(contestId))
    return
  }
  expandedUnavailableGroupProjects.value = [...expandedUnavailableGroupProjects.value, contestId]
}

function setDraftProjectGroup(contestId, groupId) {
  const key = String(contestId)
  draftProjectChoices.value = {
    ...draftProjectChoices.value,
    [key]: { groupId, itemNames: [] }
  }
}

function setDraftProjectItem(contest, itemName) {
  const contestId = contest.id
  const key = String(contestId)
  const current = getDraftProjectChoice(contestId)
  draftProjectChoices.value = {
    ...draftProjectChoices.value,
    [key]: { ...current, itemNames: !contest.allowMultipleItems ? [itemName]
      : current.itemNames.includes(itemName)
        ? current.itemNames.filter(name => name !== itemName)
        : [...current.itemNames, itemName] }
  }
}

const groupedSignupItems = computed(() => {
  const map = new Map()
  signupItems.value.forEach(item => {
    const delegationNo = normalizeDelegationNo(item.delegationNo)
    const key = `${delegationNo}|${item.signupType}|${item.participantName}|${item.athleteIds.join(',')}`
    if (!map.has(key)) {
      map.set(key, {
        key,
        delegationNo,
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

const currentSignupItems = computed(() => {
  return signupItems.value.filter(item =>
    item.signupType === selectedSignupType.value &&
    normalizeDelegationNo(item.delegationNo) === activeDelegationNo.value
  )
})

const currentSignupTypeLabel = computed(() => getSignupTypeLabel(selectedSignupType.value))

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

function getContestAgePolicy(contestId) {
  const contest = signupContests.value.find(item => Number(item.id) === Number(contestId))
  return contest?.agePolicy === AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR
    ? AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR
    : AGE_POLICY_STRICT
}

function isGroupAgeEligible(group, birthdates, range) {
  if (getContestAgePolicy(group.contestId) === AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR) {
    const hasAnchor = birthdates.some(birthdate => birthdate >= range.start && birthdate <= range.end)
    const hasOlderMember = birthdates.some(birthdate => birthdate < range.start)
    return hasAnchor && !hasOlderMember
  }
  return birthdates.every(birthdate => birthdate >= range.start && birthdate <= range.end)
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

function getAthleteAgeText(athlete) {
  const idCardError = getIdCardError(athlete?.idCard, athlete?.identityType)
  const birthdate = getBirthdateForAgeGroup(athlete)
  if (idCardError) {
    return '证件号错误，无法计算年龄'
  }
  if (!birthdate) {
    return '出生日期缺失，无法计算年龄'
  }

  const [year, month, day] = birthdate.split('-').map(Number)
  const today = new Date()
  let age = today.getFullYear() - year
  const currentMonth = today.getMonth() + 1
  const currentDay = today.getDate()
  if (currentMonth < month || (currentMonth === month && currentDay < day)) {
    age -= 1
  }
  return `${age}岁`
}

function isAthleteInfoMissing(athlete) {
  return !athlete?.name || !athlete?.idCard || !athlete?.gender || !getBirthdateForAgeGroup(athlete) ||
    Boolean(getIdCardError(athlete?.idCard, athlete?.identityType))
}

function isAthleteInDraft(athleteId) {
  return draftMemberIds.value.some(id => Number(id) === Number(athleteId))
}

function isAthleteInSignupItems(athleteId, signupType = '') {
  return signupItems.value.some(item =>
    (!signupType || item.signupType === signupType) &&
    item.athleteIds.some(id => Number(id) === Number(athleteId))
  )
}

function getAthleteStatus(athlete) {
  if (!athlete?.name || !athlete?.idCard || !athlete?.gender) return '信息缺失'
  if (!getBirthdateForAgeGroup(athlete)) return '生日缺失'
  if (getIdCardError(athlete.idCard, athlete.identityType)) return '证件号无效'
  if (isAthleteInSignupItems(athlete.id, selectedSignupType.value)) return '本类已报'
  return ''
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
    const nextDelegations = { ...athleteDelegations.value }
    delete nextDelegations[String(athleteId)]
    athleteDelegations.value = nextDelegations
    removeDraftMember(athleteId)
    return
  }
  selectedEventAthleteIds.value.push(athleteId)
  athleteDelegations.value = {
    ...athleteDelegations.value,
    [String(athleteId)]: 1
  }
}

function selectAllFilteredEventAthletes() {
  const next = new Set(selectedEventAthleteIds.value.map(id => Number(id)))
  const nextDelegations = { ...athleteDelegations.value }
  filteredEventAthletes.value.forEach(athlete => {
    next.add(Number(athlete.id))
    nextDelegations[String(athlete.id)] = nextDelegations[String(athlete.id)] || 1
  })
  selectedEventAthleteIds.value = Array.from(next)
  athleteDelegations.value = nextDelegations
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
  athleteDelegations.value = Object.fromEntries(
    Object.entries(athleteDelegations.value).filter(([id]) => !filteredIds.has(Number(id)))
  )
  draftMemberIds.value = draftMemberIds.value.filter(id => isAthleteSelectedForEvent(id))
}

function setAthleteDelegation(athleteId, delegationNo) {
  const targetDelegationNo = normalizeDelegationNo(delegationNo)
  const linkedAthleteIds = new Set([Number(athleteId)])
  let changed = true
  while (changed) {
    changed = false
    signupItems.value.forEach(item => {
      if (!item.athleteIds.some(id => linkedAthleteIds.has(Number(id)))) return
      item.athleteIds.forEach(id => {
        if (!linkedAthleteIds.has(Number(id))) {
          linkedAthleteIds.add(Number(id))
          changed = true
        }
      })
    })
  }
  if (linkedAthleteIds.size > 1 && !confirm('该运动员已有团队或混双报名项，调整队伍会同步移动同一参赛组合中的所有运动员，是否继续？')) {
    return
  }
  const nextDelegations = { ...athleteDelegations.value }
  linkedAthleteIds.forEach(id => {
    nextDelegations[String(id)] = targetDelegationNo
  })
  athleteDelegations.value = nextDelegations
  signupItems.value = signupItems.value.map(item => {
    if (!item.athleteIds.some(id => linkedAthleteIds.has(Number(id)))) return item
    return { ...item, delegationNo: targetDelegationNo }
  })
  delegationCount.value = Math.max(delegationCount.value, targetDelegationNo)
  resetDraft(false)
}

function switchSignupType(type) {
  if (selectedSignupType.value === type) return
  selectedSignupType.value = type
  showSignupListDrawer.value = false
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

function getDraftGenderScopes(group = null) {
  const scopes = new Set()
  if (selectedSignupType.value === 'mixed') {
    scopes.add('all')
    scopes.add('mixed')
    return scopes
  }
  const members = selectedDraftAthletes.value
  if (members.length === 0) {
    scopes.add('all')
    scopes.add('male')
    scopes.add('female')
    return scopes
  }
  const hasMale = members.some(member => member.gender === '男')
  const hasFemale = members.some(member => member.gender === '女')
  if (selectedSignupType.value === 'team' && isPoomsaeTeamGroup(group)) {
    if (hasMale && hasFemale) scopes.add('all')
    else if (hasMale) scopes.add('male')
    else if (hasFemale) scopes.add('female')
    return scopes
  }
  scopes.add('all')
  if (hasMale && !hasFemale) scopes.add('male')
  if (hasFemale && !hasMale) scopes.add('female')
  return scopes
}

function isPoomsaeTeamGroup(group) {
  if (!group) return false
  const contest = signupContests.value.find(item => Number(item.id) === Number(group.contestId))
  return Number(contest?.projectCode) === 11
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
    alert('请先选择运动员')
    return false
  }
  if (members.some(isAthleteInfoMissing)) {
    alert('有运动员信息缺失或证件号无效，请先补全姓名、性别和有效证件号')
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

function findDuplicateProject(signupType, athleteIds, contestId, itemName) {
  const contest = signupContests.value.find(entry => Number(entry.id) === Number(contestId))
  return signupItems.value.find(item =>
    item.signupType === signupType &&
    Number(item.contestId) === Number(contestId) &&
    (!itemName || item.item.trim() === itemName) &&
    hasDuplicateRoster(item.athleteIds, athleteIds, contest?.deduplicateByMember)
  )
}

function addSignupItem() {
  if (!validateDraft()) return
  const members = selectedDraftAthletes.value
  const athleteIds = members.map(member => member.id)
  const participantName = (draftParticipantName.value || '').trim() || getDefaultParticipantName(selectedSignupType.value, members)
  normalizeDraftProjectChoices()

  if (draftConflict.value) {
    showToast(draftConflict.value, 'warning')
    return
  }
  const nextItems = []
  for (const form of draftProjectForms.value) {
    if (form.projectLimit?.exceeded) {
      showToast(`${form.contest.name}${form.projectLimit.scope}最多可报 ${form.projectLimit.maximum} 人`, 'warning')
      return
    }
    if (!form.choice.groupId || !form.choice.itemNames.length) {
      alert(`请为「${form.contest.name}」选择组别和级别`)
      return
    }
    if (!form.groups.some(group => Number(group.id) === Number(form.choice.groupId))) {
      alert(`「${form.contest.name}」与所选运动员年龄不匹配，请重新选择`)
      return
    }
    const selectedGroup = form.groups.find(group => Number(group.id) === Number(form.choice.groupId))
    for (const itemName of form.choice.itemNames) {
      const matchingItems = selectedGroup ? getAllMatchingConfiguredItems(selectedGroup, itemName) : []
      if (selectedSignupType.value === 'team' && matchingItems.length > 0 && !matchingItems.some(item => isTeamMemberRuleSatisfied(item, members))) {
        const ruleText = matchingItems.map(item => formatTeamMemberRule(item)).find(Boolean) || '请检查团队人数和男女人数'
        alert(`「${form.contest.name}」${itemName} 团队人数不符合规则：${ruleText}`)
        return
      }
      const duplicate = findDuplicateProject(selectedSignupType.value, athleteIds, form.contest.id, form.contest.allowMultipleItems ? itemName : null)
      if (duplicate) {
        alert(`所选运动员或组合已经报名过「${duplicate.contestName}」，不能重复报名同一单项。如需调整组别或级别，请先删除原报名项后再添加。`)
        return
      }
      const limit = getUnitEntryLimit(selectedGroup, selectedSignupType.value, members, itemName)
      if (isEntryLimitFull(limit)) {
        showToast(`${limit.label} ${formatEntryLimitUsage(limit)}。${getEntryLimitAdjustment(selectedSignupType.value)}`, 'warning')
        return
      }
      nextItems.push({
        id: `${Date.now()}-${Math.random().toString(36).slice(2)}-${form.contest.id}`,
        delegationNo: activeDelegationNo.value,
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
        item: itemName
      })
    }
  }

  signupItems.value.push(...nextItems)
  resetDraft(true)
  return nextItems.length
}

function addMobileSignupItems() {
  const addedCount = addSignupItem()
  if (!addedCount) return
  showToast(`已添加 ${addedCount} 项报名`, 'success')
  void showMobileSignupStage('athletes')
}

function removeSignupItem(id) {
  signupItems.value = signupItems.value.filter(item => item.id !== id)
  if (currentSignupItems.value.length === 0) {
    showSignupListDrawer.value = false
  }
}

function openSignupListDrawer(event) {
  signupListOpener = event.currentTarget
  showSignupListDrawer.value = true
}

watch(showSignupListDrawer, (visible) => {
  if (visible) {
    signupListCloseButton.value?.focus()
  } else {
    signupListOpener?.focus()
    signupListOpener = null
  }
}, { flush: 'post' })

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
  mobileSignupStage.value = 'athletes'
}

function validateSignupItems() {
  if (signupItems.value.length === 0) {
    alert('请至少添加一个报名项目')
    return false
  }
  const conflict = findExclusiveConflict(signupContests.value, signupItems.value)
  if (conflict) {
    showToast(conflict, 'warning')
    return false
  }
  const athletesByDelegation = new Map()
  for (const item of signupItems.value) {
    const group = signupContestGroups.value.find(candidate => Number(candidate.id) === Number(item.contestGroupId))
    const contest = signupContests.value.find(candidate => Number(candidate.id) === Number(item.contestId))
    const projectLimit = getProjectLimit(contest, signupItems.value, [], item.delegationNo)
    if (projectLimit?.exceeded) {
      showToast(`${contest.name}${projectLimit.scope}最多可报 ${projectLimit.maximum} 人，请移除超额报名。`, 'warning')
      return false
    }
    const limit = getUnitEntryLimit(group, item.signupType, item.members || [], item.item)
    if (limit && limit.used > limit.maximum) {
      showToast(`${limit.label} ${formatEntryLimitUsage(limit)}。请在参赛项目的报名清单中移除超额报名。`, 'warning')
      return false
    }
    const delegationNo = normalizeDelegationNo(item.delegationNo)
    if (!athletesByDelegation.has(delegationNo)) {
      athletesByDelegation.set(delegationNo, new Set())
    }
    for (const athleteId of item.athleteIds) {
      const assignedDelegationNo = normalizeDelegationNo(athleteDelegations.value[String(athleteId)])
      if (assignedDelegationNo !== delegationNo) {
        alert('报名项目中的运动员队伍不一致，请返回上一步重新分队')
        return false
      }
      athletesByDelegation.get(delegationNo).add(Number(athleteId))
    }
  }
  const lastDelegationNo = Math.max(...athletesByDelegation.keys())
  for (let delegationNo = 1; delegationNo <= lastDelegationNo; delegationNo += 1) {
    if (!athletesByDelegation.has(delegationNo)) {
      alert(`报名项目必须从一队开始连续分队，${getDelegationShortName(delegationNo)}还没有报名项目`)
      return false
    }
  }
  for (const [delegationNo, athleteIds] of athletesByDelegation.entries()) {
    const maxAthletes = getDelegationMaxAthletes(delegationNo)
    if (maxAthletes != null && athleteIds.size > Number(maxAthletes)) {
      alert(`${getDelegationShortName(delegationNo)}最多可报${maxAthletes}名运动员，报名项目中共有${athleteIds.size}名`)
      return false
    }
  }
  return validateRoster(new Map([...athletesByDelegation].map(([no, ids]) => [no, ids.size])))
}

function validateRoster(counts) {
  const message = checkRosterPolicy(entryPolicy.value, counts, getDelegationMaxAthletes)
  if (message) showToast(message, 'warning')
  return !message
}

function validateEventAthletes() {
  if (selectedEventAthleteIds.value.length === 0) {
    alert('请先选择本次赛事要报名的运动员')
    return false
  }
  const missingAthletes = selectedEventAthletes.value.filter(isAthleteInfoMissing)
  if (missingAthletes.length > 0) {
    alert('已选择的运动员中存在信息缺失或证件号无效，请先补全姓名、性别和有效证件号')
    return false
  }
  const usedDelegations = new Set(selectedEventAthleteIds.value.map(id =>
    normalizeDelegationNo(athleteDelegations.value[String(id)])
  ))
  const lastDelegationNo = Math.max(...usedDelegations)
  for (let delegationNo = 1; delegationNo <= lastDelegationNo; delegationNo += 1) {
    if (!usedDelegations.has(delegationNo)) {
      alert(`队伍必须从一队开始连续使用，不能跳过${getDelegationShortName(delegationNo)}`)
      return false
    }
  }
  for (const delegationNo of usedDelegations) {
    if (!delegationRulesEnabled.value && delegationNo > 1) {
      alert('该赛事未启用多队报名')
      return false
    }
    const maxAthletes = getDelegationMaxAthletes(delegationNo)
    const athleteCount = getDelegationAthleteCount(delegationNo)
    if (maxAthletes != null && athleteCount > Number(maxAthletes)) {
      alert(`${getDelegationShortName(delegationNo)}最多可报${maxAthletes}名运动员，当前已选${athleteCount}名`)
      return false
    }
  }
  return validateRoster(new Map([...usedDelegations].map(no => [no, getDelegationAthleteCount(no)])))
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

watch(draftProjectBlockReason, (reason) => {
  if (!reason) return
  draftContestIds.value = []
  draftProjectChoices.value = {}
})

async function loadExistingSignupItems(isActive = () => !disposed, unitId = selectedUnit.value?.id) {
  try {
    const signupsRes = await signupApi.getByEventId(selectedId.value)
    if (!isActive()) return false
    const existingSignup = (signupsRes.data || [])
      .filter(item => Number(item.unitId) === Number(unitId))
      .sort((a, b) => Number(b.id) - Number(a.id))[0]
    if (!existingSignup) return false

    const [detailRes, coachRes] = await Promise.all([
      signupDetailApi.getBySignupId(existingSignup.id),
      signupCoachApi.getBySignupId(existingSignup.id)
    ])
    if (!isActive()) return false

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
        delegationNo: normalizeDelegationNo(detail.delegationNo),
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
      item.athleteIds.forEach(id => {
        existingAthleteIds.add(Number(id))
        athleteDelegations.value[String(id)] = normalizeDelegationNo(item.delegationNo)
      })
    })
    selectedEventAthleteIds.value = Array.from(existingAthleteIds)
    delegationCount.value = Math.max(
      1,
      delegationRules.value.length,
      ...signupItems.value.map(item => normalizeDelegationNo(item.delegationNo))
    )
    existingSignupDetailsLoaded.value = true
    return true
  } catch (error) {
    if (!isActive()) return false
    console.error('加载已有报名失败:', error)
    existingSignupDetailsLoaded.value = false
    return false
  }
}

async function findCurrentUnitSignup(unitId = selectedUnit.value?.id) {
  if (!selectedId.value || !unitId) return null
  const signupsRes = await signupApi.getByEventId(selectedId.value)
  return (signupsRes.data || [])
    .filter(item => Number(item.unitId) === Number(unitId))
    .sort((a, b) => Number(b.id) - Number(a.id))[0] || null
}

async function loadTeamMembersForUnit(unitId, isActive = () => !disposed) {
  try {
    const res = await coachApi.getList({ unitId })
    if (!isActive()) return
    const members = res.data || []
    headCoaches.value = members.filter(m => m.role === '教练').map(m => ({ ...m, checked: false }))
    leaders.value = members.filter(m => m.role === '领队').map(m => ({ ...m, checked: false }))
    staff.value = members.filter(m => m.role === '工作人员').map(m => ({ ...m, checked: false }))
  } catch (error) {
    if (!isActive()) return
    console.error('加载带队成员失败:', error)
  }
}

async function loadAthletesForUnit(unitId, isActive = () => !disposed) {
  try {
    const res = await athleteApi.getList({ unitId, eventId: selectedId.value })
    if (!isActive()) return
    athletes.value = (res.data || []).map(item => ({
      id: item.id,
      name: item.name || '',
      gender: item.gender || '',
      idCard: item.idCard || '',
      identityType: item.identityType || '',
      issuingCountry: item.issuingCountry || '',
      phone: item.phone || '',
      photoUrl: item.photoUrl || '',
      signupBirthdate: item.signupBirthdate,
      birthdate: item.birthdate ? String(item.birthdate).split('T')[0] : ''
    }))
    refreshSignupItemAthleteSnapshots()
  } catch (error) {
    if (!isActive()) return
    console.error('加载报名候选运动员失败:', error)
    athletes.value = []
    alert(error?.message || '加载报名候选运动员失败')
  }
}

function resetInlineAthleteForm() {
  inlineAthleteForm.id = ''
  inlineAthleteForm.name = ''
  inlineAthleteForm.gender = '男'
  inlineAthleteForm.birthDate = ''
  inlineAthleteForm.idNumber = ''
  inlineAthleteForm.identityType = ''
  inlineAthleteForm.issuingCountry = ''
  inlineAthleteForm.phone = ''
  inlineAthleteForm.photoUrl = ''
}

function resetInlineTeamForm() {
  inlineTeamForm.name = ''
  inlineTeamForm.role = '教练'
  inlineTeamForm.phone = ''
  inlineTeamForm.idNumber = ''
  inlineTeamForm.photoUrl = ''
}

function openInlineAthleteModal(mode = 'add', athlete = null) {
  inlineAthleteMode.value = mode
  if (mode === 'edit' && athlete) {
    const passport = athlete.identityType === 'PASSPORT'
    const idNumber = normalizeAthleteDocumentNumber(athlete.idCard, athlete.identityType)
    inlineAthleteForm.id = athlete.id
    inlineAthleteForm.name = athlete.name || ''
    inlineAthleteForm.gender = (!passport && getIdCardGender(idNumber)) || athlete.gender || '男'
    inlineAthleteForm.birthDate = (!passport && getIdCardBirthdate(idNumber)) || athlete.birthdate || ''
    inlineAthleteForm.idNumber = idNumber
    inlineAthleteForm.identityType = athlete.identityType
    inlineAthleteForm.issuingCountry = athlete.issuingCountry
    inlineAthleteForm.phone = athlete.phone || ''
    inlineAthleteForm.photoUrl = athlete.photoUrl || ''
  } else {
    resetInlineAthleteForm()
  }
  showInlineAthleteModal.value = true
}

function editInlineAthlete(athlete) {
  openInlineAthleteModal('edit', athlete)
}

const inlineAthleteSignupBirthdate = computed(() => {
  const athlete = getAthleteById(inlineAthleteForm.id)
  return athlete?.idCard === inlineAthleteForm.idNumber ? athlete?.signupBirthdate : ''
})

function openInlineTeamModal() {
  resetInlineTeamForm()
  showInlineTeamModal.value = true
}

function syncInlineAthleteIdNumber(value) {
  const idNumber = normalizeAthleteDocumentNumber(value, inlineAthleteForm.identityType)
  inlineAthleteForm.idNumber = idNumber
  if (inlineAthleteForm.identityType === 'PASSPORT') return
  const idBirthdate = getIdCardBirthdate(idNumber)
  const idGender = getIdCardGender(idNumber)
  if (idGender) {
    inlineAthleteForm.birthDate = idBirthdate
    inlineAthleteForm.gender = idGender
  }
}

function handleInlineAthleteIdNumberInput(event) {
  syncInlineAthleteIdNumber(event.target.value)
}

const inlineAthleteBirthDateHint = computed(() => {
  const { identityType, idNumber } = inlineAthleteForm
  if (!idNumber) return '大陆身份证可自动识别出生日期，其他证件请手动填写'
  const idCardError = getIdCardError(idNumber, identityType)
  if (idCardError) return idCardError
  const idBirthdate = identityType === 'PASSPORT' ? '' : getIdCardBirthdate(idNumber)
  if (idBirthdate) return '根据身份证自动识别'
  if (inlineAthleteForm.birthDate) return `已填写：${inlineAthleteForm.birthDate}`
  return '该证件号无法自动识别出生日期，请手动填写'
})
const inlineAthleteIdentityAutoDetected = computed(() =>
  inlineAthleteForm.identityType !== 'PASSPORT' && Boolean(getIdCardGender(inlineAthleteForm.idNumber)))

function openInlineAthletePhotoUpload() {
  inlineAthletePhotoInput.value?.click()
}

function openInlineTeamPhotoUpload() {
  inlineTeamPhotoInput.value?.click()
}

function openInlineAthleteImport() {
  inlineAthleteImportInput.value?.click()
}

function exportInlineAthleteTemplate() {
  const link = document.createElement('a')
  link.href = athleteTemplateUrl
  link.setAttribute('download', '运动员批量导入模板.xlsx')
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  alert('模板已导出')
}

async function uploadInlineImage(event, scope, assignUrl) {
  const file = event.target.files?.[0]
  if (!file) return

  const formData = new FormData()
  formData.append('file', file)
  formData.append('scope', scope)

  loading.value = true
  try {
    const response = await fileApi.uploadImage(formData)
    const url = response.data?.url
    if (!url) throw new Error('上传结果缺少图片地址')
    assignUrl(url)
    alert('图片上传成功')
  } catch (error) {
    console.error('图片上传失败:', error)
    alert(error?.message || '图片上传失败')
  } finally {
    loading.value = false
    event.target.value = ''
  }
}

function handleInlineAthletePhotoChange(event) {
  uploadInlineImage(event, 'athletes', (url) => {
    inlineAthleteForm.photoUrl = url
  })
}

function handleInlineTeamPhotoChange(event) {
  uploadInlineImage(event, 'coaches', (url) => {
    inlineTeamForm.photoUrl = url
  })
}

function normalizeImportGender(value) {
  const raw = String(value || '').trim()
  if (!raw) return '男'
  if (['男', 'male', 'Male', 'M', 'm'].includes(raw)) return '男'
  if (['女', 'female', 'Female', 'F', 'f'].includes(raw)) return '女'
  return ''
}

async function handleInlineAthleteImportChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  try {
    if (!selectedUnit.value?.id) {
      alert('请先选择单位')
      return
    }

    const buffer = await file.arrayBuffer()
    const XLSX = await loadXlsx()
    const workbook = XLSX.read(buffer, { type: 'array' })
    const { errors, records } = parseUserAthleteImportWorkbook(XLSX, workbook, {
      unitId: selectedUnit.value.id,
      normalizeGender: normalizeImportGender,
      resolveUnitIdBySheetName: (sheetName) => signupUnits.value.find((item) => item.name === sheetName)?.id,
    })

    if (errors.length) {
      alert(`导入失败：${errors[0]}`)
      return
    }

    loading.value = true
    try {
      await athleteApi.batchCreate(records)
      await loadAthletesForUnit(selectedUnit.value.id)
      alert(`导入完成：共${records.length}条数据。仅创建运动员档案，运动员可在小程序注册后申请认领。`)
    } catch (apiError) {
      console.error('批量导入失败:', apiError)
      alert(`导入失败：${apiError?.message || '保存到数据库时出错'}`)
    } finally {
      loading.value = false
    }
  } catch (error) {
    console.error('导入失败:', error)
    alert('导入失败：文件解析异常，请检查文件格式')
  } finally {
    event.target.value = ''
  }
}

async function saveInlineAthlete() {
  if (!selectedUnit.value?.id) {
    alert('请先选择单位')
    return
  }

  if (!inlineAthleteForm.name.trim() || !inlineAthleteForm.idNumber.trim()) {
    alert('请完整填写运动员必填项后再保存')
    return
  }

  const { identityType, issuingCountry } = inlineAthleteForm
  const idNumber = normalizeAthleteDocumentNumber(inlineAthleteForm.idNumber, identityType)
  const idCardError = getIdCardError(idNumber, identityType)
  if (idCardError) {
    alert(idCardError)
    return
  }

  const idBirthdate = identityType === 'PASSPORT' ? '' : getIdCardBirthdate(idNumber)
  const birthdate = idBirthdate || inlineAthleteForm.birthDate
  if (idBirthdate && inlineAthleteForm.birthDate && inlineAthleteForm.birthDate !== idBirthdate) {
    alert('出生日期与身份证号不一致')
    return
  }
  if (!birthdate) {
    alert('请填写出生日期')
    return
  }

  loading.value = true
  try {
    const athleteData = {
      unitId: selectedUnit.value.id,
      name: inlineAthleteForm.name.trim(),
      idCard: idNumber,
      ...(identityType === 'PASSPORT' ? { identityType, issuingCountry } : {}),
      gender: inlineAthleteForm.gender,
      birthdate,
      phone: inlineAthleteForm.phone || '',
      photoUrl: inlineAthleteForm.photoUrl || ''
    }
    if (inlineAthleteMode.value === 'edit') {
      await athleteApi.update({ ...athleteData, id: inlineAthleteForm.id })
    } else {
      await athleteApi.create(athleteData)
    }
    showInlineAthleteModal.value = false
    await loadAthletesForUnit(selectedUnit.value.id)
    alert(inlineAthleteMode.value === 'edit'
      ? '运动员信息已更新'
      : '运动员档案已创建，未创建登录账号；运动员可在小程序注册后申请认领。请在列表中选择参赛人员')
  } catch (error) {
    console.error('保存运动员失败:', error)
    alert(error?.message || '保存运动员失败')
  } finally {
    loading.value = false
  }
}

function refreshSignupItemAthleteSnapshots() {
  const athleteMap = new Map(athletes.value.map(athlete => [Number(athlete.id), athlete]))
  signupItems.value = signupItems.value.map(item => {
    const members = item.athleteIds
      .map(id => {
        const athlete = athleteMap.get(Number(id))
        const existing = (item.members || []).find(member => Number(member.athleteId) === Number(id)) || {}
        return {
          ...existing,
          athleteId: Number(id),
          name: athlete?.name || existing.name || '',
          gender: athlete?.gender || existing.gender || '',
          idCard: athlete?.idCard || existing.idCard || '',
          phone: athlete?.phone || existing.phone || '',
          photoUrl: athlete?.photoUrl || existing.photoUrl || ''
        }
      })
      .filter(member => member.name || member.athleteId)
    const nextItem = { ...item, members }
    if (item.signupType === 'individual' && members[0]?.name) {
      nextItem.participantName = members[0].name
    } else if ((item.signupType === 'team' || item.signupType === 'mixed') && members.length > 0) {
      const prefix = item.signupType === 'team' ? '团队-' : '混双-'
      if (String(item.participantName || '').startsWith(prefix)) {
        nextItem.participantName = `${prefix}${members.map(member => member.name).filter(Boolean).join('、')}`
      }
    }
    return nextItem
  })
}

async function saveInlineTeamMember() {
  if (!selectedUnit.value?.id) {
    alert('请先选择单位')
    return
  }

  if (!inlineTeamForm.name.trim() || !inlineTeamForm.role) {
    alert('请完整填写成员信息后再保存')
    return
  }

  loading.value = true
  try {
    await coachApi.create({
      unitId: selectedUnit.value.id,
      name: inlineTeamForm.name.trim(),
      role: inlineTeamForm.role,
      phone: inlineTeamForm.phone || '',
      idNumber: inlineTeamForm.idNumber || '',
      photoUrl: inlineTeamForm.photoUrl || ''
    })
    showInlineTeamModal.value = false
    await loadTeamMembersForUnit(selectedUnit.value.id)
    alert('带队成员新增成功，请按需勾选')
  } catch (error) {
    console.error('新增带队成员失败:', error)
    alert(error?.message || '新增带队成员失败')
  } finally {
    loading.value = false
  }
}

async function openSignup() {
  if (loading.value || eventLoadError.value || disposed || navigationPending) return
  if (!isAuthenticated.value) {
    router.push('/login')
    return
  }

  if (!isUnitAdmin.value) {
    if (currentUser.value?.userType === 'unit_applicant') {
      alert('单位申请尚未审核通过，审核通过后才能确认参加并正式报名。')
    } else if (currentUser.value?.role === 'user' && !currentUser.value?.unitId) {
      alert('当前账号尚未绑定单位，请先完成单位创建或绑定后再报名。')
    } else {
      alert('当前账号不是报名方管理员账号，请切换报名方账号登录后报名。')
    }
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

  if (pendingSignupDraftConfirmResolve) resolveSignupDraftConfirm('close')
  const openVersion = ++signupOpenVersion
  const userId = currentUser.value.id
  const unit = currentUser.value.unit
  const isActive = () => !disposed && openVersion === signupOpenVersion
    && route.name === 'event-detail' && String(route.params.eventId) === String(eventId)
    && currentUser.value?.id === userId && currentUser.value?.unit?.id === unit.id
    && isUnitAdmin.value && !navigationPending
  signupUnits.value = [unit]
  selectedUnit.value = unit
  isReeditingSubmittedSignup.value = false
  existingSignupDetailsLoaded.value = false

  try {
    await loadParticipationStatus()
    if (!isActive()) return
    if (!isParticipationConfirmed.value) {
      alert('尚未核实本单位的参赛状态，请返回赛事详情确认参加。')
      return
    }
  } catch (error) {
    if (!isActive()) return
    console.error('检查参赛确认失败:', error)
    alert(error?.message || '检查参赛确认失败，请稍后再试')
    return
  }

  let existingSignup = null
  let draftToRestore = null
  try {
    existingSignup = await findCurrentUnitSignup(unit.id)
    if (!isActive()) return
    if (existingSignup) {
      currentUnitSignup.value = existingSignup
      if (existingSignup.status === 'approved' || existingSignup.status === 'pending') {
        const message = existingSignup.status === 'approved'
          ? '该报名已通过审核。修改并重新提交后将回到待审核状态，是否继续？'
          : '该赛事已存在待审核报名信息，是否基于上一次报名继续编辑？'
        const confirmed = confirm(message)
        if (!confirmed || !isActive()) return
        isReeditingSubmittedSignup.value = true
      } else if (isResubmittableSignupStatus(existingSignup.status)) {
        isReeditingSubmittedSignup.value = existingSignup.status !== 'draft'
      } else {
        alert('当前报名状态不能进入编辑流程。')
        return
      }
      if (!isActive()) return
      const editRes = await signupApi.startEdit(existingSignup.id)
      if (!isActive()) return
      existingSignup = editRes.data || { ...existingSignup, status: 'draft' }
      currentUnitSignup.value = existingSignup
      isResubmittingSignup.value = true
    } else {
      isResubmittingSignup.value = false
      isReeditingSubmittedSignup.value = false
    }
  } catch (error) {
    if (!isActive()) return
    console.error('检查已有报名失败:', error)
    alert(error?.message || '检查已有报名失败，请稍后再试')
    return
  }

  const localDraft = loadSignupDraft(userId, eventId, unit.id)
  let serverDraft = null
  try {
    const draftRes = await signupApi.getDraft(eventId, unit.id)
    if (!isActive()) return
    serverDraft = normalizeServerSignupDraft(draftRes.data)
  } catch (error) {
    if (!isActive()) return
    console.warn('读取服务端报名草稿失败，继续使用本机草稿:', error)
  }
  if (!isActive()) return
  const savedDraft = getSignupDraftTimestamp(serverDraft) > getSignupDraftTimestamp(localDraft)
    ? serverDraft
    : localDraft
  const restoringServerDraft = Boolean(savedDraft && savedDraft === serverDraft)
  if (savedDraft) {
    const updatedAtText = formatSignupDraftUpdatedAt(savedDraft.updatedAt)
    const shouldContinue = await askContinueSignupDraft(updatedAtText)
    if (!isActive()) return
    if (shouldContinue === 'close') {
      return
    }
    if (shouldContinue) {
      draftToRestore = savedDraft
    } else {
      if (!isActive()) return
      clearSignupDraft(userId, eventId, unit.id)
      if (serverDraft) {
        try {
          if (!isActive()) return
          await signupApi.deleteDraft(eventId, unit.id)
          if (!isActive()) return
        } catch (error) {
          if (!isActive()) return
          console.warn('清除服务端报名草稿失败:', error)
        }
      }
    }
  }

  if (selectedId.value) {
    try {
      const [groupRes, contestRes, itemRes, delegationRes] = await Promise.all([
        contestGroupApi.getList({ eventId: selectedId.value }),
        contestApi.getList(selectedId.value),
        contestGroupItemApi.getList({ eventId: selectedId.value }),
        eventApi.getDelegationRules(selectedId.value)
      ])
      if (!isActive()) return
      signupContestGroups.value = groupRes.data || []
      signupContests.value = contestRes.data || []
      signupContestGroupItems.value = itemRes.data || []
      delegationRules.value = delegationRes.data?.rules || []
      entryPolicy.value = delegationRes.data?.policy || {}
      delegationCount.value = Math.max(1, delegationRules.value.length)
    } catch (error) {
      if (!isActive()) return
      console.error('加载数据失败:', error)
      signupContestGroups.value = []
      signupContests.value = []
      signupContestGroupItems.value = []
      delegationRules.value = []
      entryPolicy.value = {}
      delegationCount.value = 1
    }
  }

  signupItems.value = []
  athleteDelegations.value = {}
  activeDelegationNo.value = 1
  resetDraft(false)
  await loadTeamMembersForUnit(unit.id, isActive)
  if (!isActive()) return
  await loadAthletesForUnit(unit.id, isActive)
  if (!isActive()) return
  if (isResubmittingSignup.value) {
    const existingDetailsLoaded = await loadExistingSignupItems(isActive, unit.id)
    if (!isActive()) return
    if (!existingDetailsLoaded) {
      alert('原报名数据加载失败，为避免覆盖原数据，本次未进入编辑，请刷新页面后重试。')
      return
    }
    if (isReeditingSubmittedSignup.value && signupItems.value.length === 0) {
      existingSignupDetailsLoaded.value = false
      alert('原报名项目为空或加载不完整，为避免覆盖原数据，本次未进入编辑，请联系管理员处理。')
      return
    }
    if (draftToRestore) {
      restoreSignupDraft(draftToRestore)
    }
  } else if (draftToRestore) {
    restoreSignupDraft(draftToRestore)
  }
  if (restoringServerDraft && draftToRestore) {
    lastServerDraftPayloadFingerprint = getServerDraftFingerprint(buildSignupSubmissionPayload())
  }
  if (athletes.value.length === 0) {
    alert('本单位还没有运动员。你可以先进入报名流程，并在“选择参赛运动员”步骤新增或批量导入。')
  }

  currentStep.value = isResubmittingSignup.value && signupItems.value.length > 0
    ? 5
    : (draftToRestore ? currentStep.value : 1)
  if (!isActive()) return
  showSignupModal.value = true
  isSignupFullscreen.value = true
  await saveServerSignupDraft()
}

function closeSignup() {
  if (signupSubmissionInProgress) return
  signupOpenVersion += 1
  if (showSignupModal.value) {
    saveServerSignupDraft()
  }
  if (serverDraftTimer) {
    clearTimeout(serverDraftTimer)
    serverDraftTimer = null
  }
  showSignupModal.value = false
  isSignupFullscreen.value = false
  showSignupListDrawer.value = false
  unlockBodyScroll()
  currentStep.value = 1
  selectedUnit.value = null
  headCoaches.value = []
  leaders.value = []
  staff.value = []
  athletes.value = []
  selectedEventAthleteIds.value = []
  athleteDelegations.value = {}
  delegationCount.value = Math.max(1, delegationRules.value.length)
  activeDelegationNo.value = 1
  eventAthleteSearch.value = ''
  eventAthleteGenderFilter.value = ''
  signupItems.value = []
  signupContestGroupItems.value = []
  isResubmittingSignup.value = false
  isReeditingSubmittedSignup.value = false
  existingSignupDetailsLoaded.value = false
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
    showSignupListDrawer.value = false
    unlockBodyScroll()
  }
})

watch(currentStep, () => {
  showSignupListDrawer.value = false
  if (signupModalContent.value) signupModalContent.value.scrollTop = 0
})

watch([
  currentStep,
  selectedUnit,
  selectedSignupType,
  selectedEventAthleteIds,
  athleteDelegations,
  delegationCount,
  activeDelegationNo,
  draftMemberIds,
  draftContestId,
  draftGroupId,
  draftItemName,
  draftContestIds,
  draftProjectChoices,
  draftParticipantName,
  signupItems,
  headCoaches,
  leaders,
  staff
], () => {
  if (!showSignupModal.value) return
  scheduleServerSignupDraftSave()
}, { deep: true })

onUnmounted(() => {
  disposed = true
  eventRequestVersion += 1
  if (pendingSignupDraftConfirmResolve) resolveSignupDraftConfirm('close')
  if (showSignupModal.value) {
    saveServerSignupDraft()
  }
  if (serverDraftTimer) {
    clearTimeout(serverDraftTimer)
    serverDraftTimer = null
  }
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
  if (loading.value) return

  if (!selectedId.value || !selectedUnit.value) {
    alert('请先选择赛事和单位')
    return
  }

  if (!currentUser.value || !currentUser.value.id) {
    alert('请先登录')
    return
  }

  loading.value = true
  signupSubmissionInProgress = true
  try {
    if (!validateSignupItems()) {
      loading.value = false
      return
    }

    const signupData = buildSignupSubmissionPayload()

    await waitForActiveServerDraftSave()
    await signupApi.saveFull(signupData)
    lastServerDraftPayloadFingerprint = ''
    clearSignupDraft(signupData.userId, signupData.eventId, signupData.unitId)
    await loadCurrentUnitSignup()

    showToast(isReeditingSubmittedSignup.value ? '报名已重新提交，等待审核' : '报名成功')
    isResubmittingSignup.value = false
    isReeditingSubmittedSignup.value = false
    existingSignupDetailsLoaded.value = false
    currentStep.value = 6
  } catch (error) {
    console.error('提交报名失败:', error)
    alert(error?.message || '报名失败，请重试')
  } finally {
    signupSubmissionInProgress = false
    loading.value = false
  }
}
</script>

<template>
  <SportsMeetEventIntro v-if="eventData?.registrationMode === 'SPORTS_MEET'" :event="eventData" :downloading="regulationDownloading" @regulation="openEventRegulation" />
  <template v-else>
  <main class="detail-page">
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级"><ArrowLeft :size="20" /></button>
    <div class="backdrop backdrop-left" aria-hidden="true"></div>
    <div class="backdrop backdrop-right" aria-hidden="true"></div>

    <section class="layout">
      <header class="top-card glass">
        <div class="detail-brand"><BrandMark compact /><h1>赛事主页</h1></div>
        <div class="event-picker">
          <select id="eventId" :value="selectedId" aria-label="切换赛事" @change="changeSelectedEvent">
            <option v-for="item in selectableEvents" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </div>
      </header>

      <section v-if="eventLoadError" class="event-load-feedback glass" role="alert">
        <p>{{ eventLoadError }}</p>
        <button type="button" :disabled="loading" @click="initializeEvent">重新加载赛事</button>
      </section>
      <p v-else-if="loading && !eventData" class="event-load-feedback" role="status">正在加载赛事信息…</p>

      <section class="hero-card glass">
        <div class="hero-logo" aria-hidden="true">
          <img v-if="eventData?.coverUrl" :src="getThumbnailUrl(eventData.coverUrl, { width: 1200, height: 640, quality: 86 })" alt="" decoding="async" fetchpriority="high" />
          <Trophy v-else :size="34" />
        </div>
        <h2>{{ eventData?.name }}</h2>
        <div class="hero-meta">
          <span><CalendarDays :size="17" />开赛时间：{{ eventData?.date }}</span>
          <span><MapPin :size="17" />赛事地址：{{ eventData?.location }}</span>
        </div>

        <div class="hero-actions">
          <button
            v-if="isUnitAdmin"
            type="button"
            :class="[!isParticipationConfirmed && canSignup ? 'signup-btn' : 'participation-btn',
              { confirmed: isParticipationConfirmed, disabled: isParticipationConfirmed || !canConfirmParticipation || participationLoading }]"
            :disabled="isParticipationConfirmed || !canConfirmParticipation || participationLoading"
            @click="confirmCurrentParticipation"
          >
            {{ participationButtonText }}
          </button>
          <button
            v-if="isUnitAdmin && isParticipationConfirmed"
            type="button"
            class="participation-btn"
            :disabled="loading || !canCancelParticipation"
            :title="participationCancelHint"
            @click="cancelCurrentParticipation"
          >
            取消参赛
          </button>
          <button
            v-if="!isUnitAdmin || isParticipationConfirmed || !isInSignupPeriod"
            type="button"
            class="signup-btn"
            :class="{ 'disabled': !canSignup }"
            :disabled="!canSignup"
            @click="openSignup"
          >
            {{ signupButtonText }}
          </button>
        </div>
        <div v-if="signupAccountHint" class="signup-warning">
          <span>{{ signupAccountHint }}</span>
        </div>
        <div v-if="hasIncompleteConfirmedSignup" class="signup-warning">
          <span>已确认参赛，请继续提交运动员和项目报名信息。</span>
        </div>
        <div v-if="currentUnitSignup?.rejectReason" class="signup-warning">
          <strong>上次驳回原因</strong>
          <span>{{ currentUnitSignup.rejectReason }}</span>
        </div>
      </section>

      <section class="info-grid">
        <article class="panel glass">
          <h3><Building2 :size="18" />组织机构</h3>
          <div class="field-grid">
            <p class="label">主办单位</p>
            <p class="value">{{ eventData?.host }}</p>
            <template v-if="eventData?.organizerNickname">
              <p class="label">编排方</p>
              <p class="value">{{ eventData.organizerNickname }}</p>
            </template>
          </div>
        </article>

        <article class="panel glass">
          <h3>时间与联系方式</h3>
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
          <h3><FileText :size="18" />赛事规程</h3>
          <template v-if="eventData?.hasRegulation">
            <p class="public-regulation-name">{{ eventData.regulationFileName }}</p>
            <p class="public-regulation-meta">
              {{ formatFileSize(eventData.regulationFileSize) }} · {{ formatUploadedAt(eventData.regulationUploadedAt) }}
            </p>
          </template>
          <p v-else class="public-regulation-empty">暂无赛事规程</p>
        </div>
        <button v-if="eventData?.hasRegulation" type="button" class="regulation-preview-btn" :disabled="regulationDownloading" @click="openEventRegulation">
          {{ regulationDownloading ? regulationDownloadLabel : '查看规程' }}
        </button>
      </section>

      <section class="contest-section">
        <h3 class="section-title">竞技项目</h3>

        <article v-for="group in contestGroups" :key="group.key" class="contest-card glass">
          <button type="button" class="contest-head" @click="toggleGroup(group.key)">
            <span class="triangle" :class="{ closed: !isOpen(group.key) }">▼</span>
            <span>{{ group.title }}</span>
          </button>

          <div class="contest-table" v-show="isOpen(group.key)">
            <div v-for="row in group.rows" :key="`${group.key}-${row.name}`" class="contest-row" :style="getContestRowGridStyle(row)">
              <div class="cell age">
                <p class="group-name">{{ row.name }}</p>
              </div>

              <div v-for="cell in row.displayCells" :key="cell.key" class="cell types">
                <p class="type-title">{{ cell.title }}</p>
                <p class="type-years">({{ cell.years }})</p>
                <p class="type-value">{{ cell.value }}</p>
              </div>
            </div>
          </div>
        </article>
      </section>
    </section>

    <div v-if="showSignupDraftConfirm" class="draft-confirm-overlay">
      <section class="draft-confirm-modal glass" role="dialog" aria-modal="true" aria-labelledby="draft-confirm-title">
        <button
          type="button"
          class="draft-confirm-close"
          aria-label="关闭"
          @click="resolveSignupDraftConfirm('close')"
        ><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        <h3 id="draft-confirm-title">未提交的报名草稿</h3>
        <p v-if="signupDraftConfirmUpdatedAt">上次保存于 {{ signupDraftConfirmUpdatedAt }}</p>
        <div class="draft-confirm-actions">
          <button type="button" class="draft-confirm-btn secondary" @click="resolveSignupDraftConfirm(false)">重新开始</button>
          <button type="button" class="draft-confirm-btn primary" @click="resolveSignupDraftConfirm(true)">继续报名</button>
        </div>
      </section>
    </div>

    <Transition name="signup-modal-motion">
    <div v-if="showSignupModal" class="modal-overlay" @click.self="closeSignup">
      <div class="signup-modal glass" :class="{ fullscreen: isSignupFullscreen, 'signup-step-four': currentStep === 4 }">
        <div class="modal-header" :inert="showSignupListDrawer">
          <h2 class="signup-modal-title">报名流程</h2>
          <div v-if="currentStep === 4" class="mobile-signup-modal-title">
            <h2>参赛项目</h2>
            <span>第 4 / 6 步</span>
          </div>
          <div class="modal-header-actions">
            <button
              v-if="currentStep === 4"
              type="button"
              class="nav-btn draft-save-btn mobile-signup-draft-save"
              :disabled="serverDraftSaving"
              @click="manualSaveSignupDraft"
            >{{ serverDraftSaving ? '暂存中...' : '暂存' }}</button>
            <button type="button" class="close-btn" :disabled="loading || signupSubmissionInProgress" @click="closeSignup" aria-label="关闭报名流程"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
          </div>
        </div>

        <div class="progress-steps" :inert="showSignupListDrawer">
          <div class="step" :class="{ active: currentStep >= 1, completed: currentStep > 1 }">
            <div class="step-circle">1</div>
            <div class="step-label">选择单位</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 1 }"></div>
          <div class="step" :class="{ active: currentStep >= 2, completed: currentStep > 2 }">
            <div class="step-circle">2</div>
            <div class="step-label">带队成员</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 2 }"></div>
          <div class="step" :class="{ active: currentStep >= 3, completed: currentStep > 3 }">
            <div class="step-circle">3</div>
            <div class="step-label">运动员</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 3 }"></div>
          <div class="step" :class="{ active: currentStep >= 4, completed: currentStep > 4 }">
            <div class="step-circle">4</div>
            <div class="step-label">参赛项目</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 4 }"></div>
          <div class="step" :class="{ active: currentStep >= 5, completed: currentStep > 5 }">
            <div class="step-circle">5</div>
            <div class="step-label">确认报名</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 5 }"></div>
          <div class="step" :class="{ active: currentStep >= 6 }">
            <div class="step-circle">6</div>
            <div class="step-label">完成</div>
          </div>
        </div>

        <div ref="signupModalContent" class="modal-content" :class="{ 'signup-modal-content': currentStep === 4 }" :inert="showSignupListDrawer">
          <Transition name="signup-step" mode="out-in">
          <div :key="currentStep" class="signup-step-frame">
          <div v-if="currentStep === 1" class="step-content">
            <h3>选择单位</h3>
            <div v-if="signupUnits.length === 0" class="empty-state">
              <p>您还没有绑定单位，无法报名</p>
            </div>
            <div v-else class="unit-list">
              <button
                v-for="unit in signupUnits"
                :key="unit.id"
                type="button"
                class="unit-item"
                :class="{ selected: selectedUnit?.id === unit.id }"
                :aria-pressed="selectedUnit?.id === unit.id"
                @click="selectUnit(unit)"
              >
                <span class="unit-info">
                  <strong>{{ unit.name }}</strong>
                  <small v-if="unit.type || unit.area">{{ [unit.type, unit.area].filter(Boolean).join(' · ') }}</small>
                </span>
                <span class="unit-check" v-if="selectedUnit?.id === unit.id"><IconCheck :size="18" aria-hidden="true" /></span>
              </button>
            </div>
          </div>

          <div v-if="currentStep === 2" class="step-content">
            <div class="step-title-row">
              <div>
                <h3>选择带队成员</h3>
              </div>
              <button v-if="hasTeamMembers" type="button" class="inline-action-btn" @click="openInlineTeamModal">新增成员</button>
            </div>
            <div v-if="!hasTeamMembers" class="guided-empty slim">
              <strong>本单位还没有带队成员</strong>
              <button type="button" class="inline-action-btn" @click="openInlineTeamModal">新增带队成员</button>
            </div>
            <div v-if="hasTeamMembers" class="member-section">
              <div class="section-header">
                <span class="section-title">教练</span>
              </div>
              <div class="member-list">
                <div v-for="coach in headCoaches" :key="coach.id" class="member-item">
                  <div class="roster-avatar">
                    <img v-if="coach.photoUrl" :src="getThumbnailUrl(coach.photoUrl)" alt="" loading="lazy" decoding="async" />
                    <span v-else>{{ (coach.name || '教').slice(0, 1) }}</span>
                  </div>
                  <div class="member-name">{{ coach.name }}</div>
                  <input type="checkbox" :checked="coach.checked" :aria-label="coach.name" @change="toggleHeadCoach(coach)" />
                </div>
                <div v-if="headCoaches.length === 0" class="empty-tip">暂无教练</div>
              </div>
            </div>

            <div v-if="hasTeamMembers" class="member-section">
              <div class="section-header">
                <span class="section-title">领队</span>
              </div>
              <div class="member-list">
                <div v-for="leader in leaders" :key="leader.id" class="member-item">
                  <div class="roster-avatar">
                    <img v-if="leader.photoUrl" :src="getThumbnailUrl(leader.photoUrl)" alt="" loading="lazy" decoding="async" />
                    <span v-else>{{ (leader.name || '领').slice(0, 1) }}</span>
                  </div>
                  <div class="member-name">{{ leader.name }}</div>
                  <input type="checkbox" :checked="leader.checked" :aria-label="leader.name" @change="toggleLeader(leader)" />
                </div>
                <div v-if="leaders.length === 0" class="empty-tip">暂无领队</div>
              </div>
            </div>

            <div v-if="hasTeamMembers" class="member-section">
              <div class="section-header">
                <span class="section-title">工作人员</span>
              </div>
              <div class="member-list">
                <div v-for="staffMember in staff" :key="staffMember.id" class="member-item">
                  <div class="roster-avatar">
                    <img v-if="staffMember.photoUrl" :src="getThumbnailUrl(staffMember.photoUrl)" alt="" loading="lazy" decoding="async" />
                    <span v-else>{{ (staffMember.name || '工').slice(0, 1) }}</span>
                  </div>
                  <div class="member-name">{{ staffMember.name }}</div>
                  <input type="checkbox" :checked="staffMember.checked" :aria-label="staffMember.name" @change="toggleStaff(staffMember)" />
                </div>
                <div v-if="staff.length === 0" class="empty-tip">暂无工作人员</div>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 3" class="step-content">
            <div class="event-athlete-head">
              <div>
                <h3>选择参赛运动员</h3>
              </div>
              <div class="event-athlete-head-actions">
                <button type="button" class="inline-action-btn" @click="openInlineAthleteModal">新增运动员</button>
                <div class="event-athlete-count" role="status">已选择 {{ selectedEventAthleteIds.length }} 人</div>
              </div>
            </div>

            <p v-if="entryPolicy.maxAthletesPerUnit" class="entry-limit-text">每单位全场最多 {{ entryPolicy.maxAthletesPerUnit }} 名运动员，兼项只计一次</p>
            <div v-if="delegationRulesEnabled" class="delegation-assignment-panel">
              <div class="delegation-assignment-head">
                <strong>代表队<template v-if="entryPolicy.maxDelegations">（最多 {{ entryPolicy.maxDelegations }} 队）</template></strong>
                <button v-if="canAddDelegation" type="button" class="inline-secondary-btn" @click="addDelegation">添加代表队</button>
              </div>
              <p v-if="entryPolicy.requirePreviousFull" class="entry-limit-text">前一队报满才可报下一队，按已报项目中的运动员人数计算</p>
              <div class="delegation-summary-list">
                <div v-for="delegationNo in availableDelegations" :key="delegationNo" class="delegation-summary">
                  {{ getDelegationFullName(delegationNo) }}：
                  {{ getDelegationAthleteCount(delegationNo) }}人
                  <template v-if="getDelegationMaxAthletes(delegationNo) != null">
                    / 上限{{ getDelegationMaxAthletes(delegationNo) }}人
                  </template>
                  <button
                    v-if="delegationCount > 1"
                    type="button"
                    class="delegation-remove-btn"
                    :aria-label="`删除${getDelegationShortName(delegationNo)}`"
                    @click="removeDelegation(delegationNo)"
                  >删除</button>
                </div>
              </div>
            </div>

            <div class="event-athlete-toolbar">
              <input v-model="eventAthleteSearch" type="search" placeholder="搜索姓名 / 身份证 / 手机号" aria-label="按姓名、身份证或手机号搜索运动员" />
              <select v-model="eventAthleteGenderFilter" aria-label="筛选运动员性别">
                <option value="">全部性别</option>
                <option value="男">男</option>
                <option value="女">女</option>
              </select>
            </div>

            <div class="event-athlete-list">
              <div class="event-athlete-table">
                <div class="event-athlete-table-head" :class="{ 'multi-delegation': delegationRulesEnabled }">
                  <label class="event-athlete-check">
                    <input
                      type="checkbox"
                      aria-label="全选当前名单"
                      :checked="areAllFilteredEventAthletesSelected()"
                      :disabled="filteredEventAthletes.length === 0"
                      @change="toggleAllFilteredEventAthletes"
                    />
                    <span class="event-athlete-select-all">全选当前名单</span>
                  </label>
                  <span>运动员</span>
                  <span v-if="delegationRulesEnabled">所属队伍</span>
                  <span>性别</span>
                  <span>年龄</span>
                  <span>身份证/手机号</span>
                  <span>状态</span>
                </div>

                <label
                  v-for="athlete in filteredEventAthletes"
                  :key="athlete.id"
                  class="event-athlete-row"
                  :class="{ selected: isAthleteSelectedForEvent(athlete.id), used: isAthleteInSignupItems(athlete.id), missing: isAthleteInfoMissing(athlete), 'multi-delegation': delegationRulesEnabled }"
                >
                  <span class="event-athlete-check">
                    <input
                      type="checkbox"
                      :aria-label="`选择${athlete.name || '未填写姓名的运动员'}`"
                      :checked="isAthleteSelectedForEvent(athlete.id)"
                      @change="toggleEventAthlete(athlete.id)"
                    />
                  </span>
                  <span class="athlete-identity">
                    <span class="roster-avatar athlete" aria-hidden="true">
                      <img v-if="athlete.photoUrl" :src="getThumbnailUrl(athlete.photoUrl)" alt="" loading="lazy" decoding="async" />
                      <span v-else>{{ (athlete.name || '运').slice(0, 1) }}</span>
                    </span>
                    <span class="athlete-name-block">
                      <strong>{{ athlete.name || '未填写姓名' }}</strong>
                      <button type="button" class="inline-text-btn" @click.prevent.stop="editInlineAthlete(athlete)">编辑资料</button>
                    </span>
                  </span>
                  <span v-if="delegationRulesEnabled" class="event-athlete-delegation" @click.stop>
                    <span class="event-athlete-delegation-label">所属队伍</span>
                    <select
                      class="delegation-select"
                      :aria-label="`${athlete.name || '运动员'}所属队伍`"
                      :value="normalizeDelegationNo(athleteDelegations[String(athlete.id)])"
                      :disabled="!isAthleteSelectedForEvent(athlete.id)"
                      @change="setAthleteDelegation(athlete.id, $event.target.value)"
                    >
                      <option v-for="delegationNo in availableDelegations" :key="delegationNo" :value="delegationNo">
                        {{ getDelegationShortName(delegationNo) }}
                      </option>
                    </select>
                  </span>
                  <span class="event-athlete-demographics">
                    <span>{{ athlete.gender || '未知' }}</span>
                    <span :class="{ 'age-error-text': getIdCardError(athlete.idCard, athlete.identityType) || !getBirthdateForAgeGroup(athlete) }">{{ getAthleteAgeText(athlete) }}</span>
                  </span>
                  <span class="event-athlete-contact">{{ athlete.idCard || '未填写身份证' }}<small v-if="athlete.phone"> · {{ athlete.phone }}</small></span>
                  <span v-if="isAthleteSelectedForEvent(athlete.id)" class="athlete-selected-mark"><IconCheck :size="18" aria-hidden="true" /></span>
                  <span v-else-if="getAthleteStatus(athlete)" class="status-pill">{{ getAthleteStatus(athlete) }}</span>
                </label>
              </div>
              <div v-if="filteredEventAthletes.length === 0" class="guided-empty">
                <strong>{{ athletes.length === 0 ? '本单位还没有运动员，无法继续报名' : '没有符合条件的运动员' }}</strong>
                <div class="guided-empty-actions">
                  <button type="button" class="inline-secondary-btn" @click="openInlineAthleteImport">批量导入</button>
                </div>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 4" class="step-content signup-step-content" :data-mobile-stage="mobileSignupStage">
            <div v-if="delegationRulesEnabled" class="delegation-tabs">
              <button
                v-for="delegationNo in availableDelegations"
                :key="delegationNo"
                type="button"
                :class="{ active: activeDelegationNo === delegationNo }"
                :aria-label="`${getDelegationFullName(delegationNo)} ${getDelegationAthleteCount(delegationNo)}人`"
                :aria-pressed="activeDelegationNo === delegationNo"
                @click="switchDelegation(delegationNo)"
              >
                <strong class="delegation-full-name">{{ getDelegationFullName(delegationNo) }}</strong>
                <strong class="delegation-mobile-name">{{ getDelegationShortName(delegationNo) }}</strong>
                <span>{{ getDelegationAthleteCount(delegationNo) }}人</span>
              </button>
              <button v-if="canAddDelegation" type="button" @click="addDelegation">+ 添加代表队</button>
              <button
                v-if="delegationCount > 1"
                type="button"
                class="delegation-remove-btn"
                @click="removeDelegation(activeDelegationNo)"
              >删除{{ getDelegationShortName(activeDelegationNo) }}</button>
            </div>
            <div class="athlete-type-tabs">
              <button
                v-for="type in athleteTypes"
                :key="type.value"
                class="type-tab"
                :class="{ active: selectedSignupType === type.value }"
                :aria-pressed="selectedSignupType === type.value"
                @click="switchSignupType(type.value)"
              >
                {{ type.label }}
              </button>
            </div>

            <div class="signup-workspace">
              <header class="mobile-signup-stage">
                <div class="mobile-signup-stage-heading">
                  <h3 ref="mobileSignupHeading" tabindex="-1">{{ mobileSignupStageTitles[mobileSignupStage] }}</h3>
                  <button v-if="mobileSignupStage === 'projects'" type="button" @click="showMobileSignupStage('athletes')">修改运动员</button>
                  <button v-if="mobileSignupStage === 'levels'" type="button" @click="showMobileSignupStage('projects')">修改项目</button>
                </div>
                <p v-if="mobileDraftMemberNames">
                  {{ mobileDraftMemberNames }}
                  <small v-if="mobileSignupStage !== 'athletes'">
                    · {{ currentSignupTypeLabel }}<template v-if="delegationRulesEnabled"> · {{ getDelegationShortName(activeDelegationNo) }}</template>
                  </small>
                </p>
                <p v-if="mobileSignupStage === 'athletes' && selectedSignupType !== 'individual' && draftProjectBlockReason">{{ draftProjectBlockReason }}</p>
              </header>
              <section class="athlete-pool">
                <div class="pool-tools">
                  <input v-model="athleteSearch" type="search" placeholder="搜索姓名 / 身份证 / 手机号" aria-label="按姓名、身份证或手机号搜索候选运动员" />
                  <select v-model="athleteGenderFilter" aria-label="筛选性别">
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
                    :class="{ selected: isAthleteInDraft(athlete.id), used: isAthleteInSignupItems(athlete.id, selectedSignupType), missing: isAthleteInfoMissing(athlete) }"
                    :aria-pressed="isAthleteInDraft(athlete.id)"
                    @click="toggleDraftMember(athlete.id)"
                  >
                    <span class="roster-avatar athlete" aria-hidden="true">
                      <img v-if="athlete.photoUrl" :src="getThumbnailUrl(athlete.photoUrl)" alt="" loading="lazy" decoding="async" />
                      <span v-else>{{ (athlete.name || '运').slice(0, 1) }}</span>
                    </span>
                    <span class="athlete-pool-main">
                      <strong>{{ athlete.name || '未填写姓名' }}</strong>
                      <small>{{ athlete.gender || '未知性别' }} · {{ getAthleteAgeText(athlete) }}</small>
                    </span>
                    <span v-if="isAthleteInDraft(athlete.id)" class="athlete-selected-mark"><IconCheck :size="18" aria-hidden="true" /></span>
                    <span v-else-if="getAthleteStatus(athlete)" class="status-pill">{{ getAthleteStatus(athlete) }}</span>
                  </button>
                  <div v-if="filteredAthletes.length === 0" class="guided-empty compact">
                    <strong>{{ selectedEventAthletes.length === 0 ? '尚未选择参赛运动员' : '没有符合条件的运动员' }}</strong>
                    <div class="guided-empty-actions">
                      <button type="button" class="inline-action-btn" @click="openInlineAthleteModal">新增运动员</button>
                      <button type="button" class="inline-secondary-btn" @click="openInlineAthleteImport">批量导入</button>
                    </div>
                  </div>
                </div>
              </section>

              <section class="signup-builder">
                <div class="draft-panel">
                  <div v-if="selectedDraftAthletes.length" class="draft-members">
                    <button
                      v-for="athlete in selectedDraftAthletes"
                      :key="athlete.id"
                      type="button"
                      class="member-chip"
                      :aria-label="`移除${athlete.name}`"
                      @click="removeDraftMember(athlete.id)"
                    >
                      {{ athlete.name }} · {{ athlete.gender }} <IconX :size="14" aria-hidden="true" />
                    </button>
                  </div>

                  <p v-if="draftProjectBlockReason" class="draft-selection-prompt">{{ draftProjectBlockReason }}</p>
                  <div v-else class="project-choice-panel">
                    <div class="level-radio-title project-choice-title">选择项目</div>
                    <div v-if="draftContests.length === 0" class="level-empty">当前报名类型没有配置相关项目</div>
                    <div v-else class="project-choice-list">
                      <button
                        v-for="contest in draftContests"
                        :key="contest.id"
                        type="button"
                        class="project-choice-option"
                        :class="[
                          getDraftProjectStatusClass(contest.id),
                          { selected: isDraftContestSelected(contest.id) }
                        ]"
                        :role="isDraftProjectDisabled(contest.id) ? undefined : 'checkbox'"
                        :aria-label="contest.name"
                        :aria-checked="isDraftProjectDisabled(contest.id) ? undefined : isDraftContestSelected(contest.id)"
                        :disabled="isDraftProjectDisabled(contest.id)"
                        :aria-describedby="isDraftProjectDisabled(contest.id) ? `draft-project-reason-${contest.id}` : undefined"
                        @click="toggleDraftContest(contest.id)"
                      >
                        <span class="project-choice-check" aria-hidden="true">
                          {{ isDraftContestSelected(contest.id) ? '✓' : '' }}
                        </span>
                        <span class="project-choice-copy">
                          <strong>{{ contest.name }}</strong>
                          <small v-if="isDraftProjectDisabled(contest.id)" :id="`draft-project-reason-${contest.id}`">{{ getDraftProjectShortReason(contest.id) }}</small>
                        </span>
                        <span v-if="isDraftProjectDisabled(contest.id)" class="project-status-tag">{{ getDraftProjectStatusLabel(contest.id) }}</span>
                      </button>
                    </div>
                  </div>
                  <div v-if="canChooseDraftProjects && draftGroupHint" class="group-auto-hint">{{ draftGroupHint }}</div>

                  <div v-if="draftProjectForms.length" class="project-config-list">
                    <p v-if="draftConflict" class="entry-limit-text entry-limit-full" role="alert">{{ draftConflict }}</p>
                    <div v-for="form in draftProjectForms" :key="form.contest.id" class="project-config-card">
                      <div class="project-config-head">
                        <div class="project-config-main">
                          <strong>{{ form.contest.name }}</strong>
                          <div class="project-config-group">
                            <span v-if="form.groups.length <= 1">组别</span>
                            <select
                              v-if="form.groups.length > 1"
                              class="athlete-select"
                              :aria-label="`${form.contest.name}组别`"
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
                        </div>
                        <button type="button" @click="removeDraftContest(form.contest.id)">移除</button>
                      </div>
                      <div v-if="form.unavailableGroups.length" class="unavailable-disclosure">
                        <button
                          type="button"
                          class="unavailable-toggle"
                          :aria-expanded="isUnavailableGroupsExpanded(form.contest.id)"
                          @click="toggleUnavailableGroups(form.contest.id)"
                        >
                          {{ isUnavailableGroupsExpanded(form.contest.id) ? '收起' : '查看' }}{{ form.unavailableGroups.length }}个不适用组别
                          <span aria-hidden="true">{{ isUnavailableGroupsExpanded(form.contest.id) ? '⌃' : '⌄' }}</span>
                        </button>
                        <div
                          v-if="isUnavailableGroupsExpanded(form.contest.id)"
                          class="unavailable-list"
                        >
                          <div
                            v-for="groupResult in form.unavailableGroups"
                            :key="groupResult.group.id"
                            class="unavailable-row"
                            aria-disabled="true"
                          >
                            <div>
                              <strong>{{ groupResult.group.name }}</strong>
                              <small v-if="groupResult.group.years">{{ groupResult.group.years }}</small>
                            </div>
                            <span>{{ groupResult.reasons[0]?.summary || '当前配置不适用' }}</span>
                          </div>
                        </div>
                      </div>
                      <div class="level-radio-panel project-level-panel">
                        <div class="level-radio-title">{{ form.contest.allowMultipleItems ? '选择单项（可多选）' : '选择级别' }}</div>
                        <p v-if="form.projectLimit" class="entry-limit-text" :class="{ 'entry-limit-full': form.projectLimit.exceeded }">
                          本项目{{ form.projectLimit.scope }}限 {{ form.projectLimit.maximum }} 人，已选 {{ form.projectLimit.used }} 人，兼项只计一次{{ form.projectLimit.exceeded ? '，加入后将超额' : '' }}
                        </p>
                        <p v-if="form.teamLimit" class="entry-limit-text" :class="{ 'entry-limit-full': isEntryLimitFull(form.teamLimit) }">
                          {{ form.teamLimit.label }} {{ formatEntryLimitUsage(form.teamLimit) }}
                        </p>
                        <div v-if="!form.choice.groupId" class="level-empty">请先选择组别</div>
                        <div v-else-if="form.levels.length === 0" class="level-empty">当前项目暂无可报名级别</div>
                        <div v-else class="level-radio-list">
                          <label v-for="level in form.levels" :key="level.name" class="level-radio-option" :class="{ 'quota-full': level.full }">
                            <input
                              :type="form.contest.allowMultipleItems ? 'checkbox' : 'radio'"
                              :name="`draft-level-${form.contest.id}`"
                              :checked="form.choice.itemNames.includes(level.name)"
                              :value="level.name"
                              :disabled="level.full || level.registered || form.projectLimit?.exceeded"
                              @change="setDraftProjectItem(form.contest, level.name)"
                            />
                            <span>{{ level.name }}{{ level.registered ? '（已报）' : '' }}</span>
                            <small v-if="getDraftLevelRuleText(form.choice.groupId, level.name)" class="level-rule-text">{{ getDraftLevelRuleText(form.choice.groupId, level.name) }}</small>
                            <small v-if="level.limit" class="level-rule-text" :class="{ 'entry-limit-full': level.full }">{{ formatEntryLimitUsage(level.limit) }}</small>
                          </label>
                        </div>
                        <p v-if="form.levels.some(level => level.full)" class="entry-limit-text entry-limit-full" role="status">
                          {{ getEntryLimitAdjustment(selectedSignupType) }}
                        </p>
                      </div>
                    </div>
                  </div>
                  <input
                    v-if="draftProjectForms.length && selectedSignupType !== 'individual'"
                    v-model="draftParticipantName"
                    class="draft-name-input"
                    type="text"
                    aria-label="队伍名称（选填）"
                    placeholder="队伍名称（选填）"
                  />
                  <button v-if="draftProjectForms.length" type="button" class="action-btn green" :disabled="hasBlockedDraftQuota" @click="addSignupItem">
                    添加到清单
                  </button>
                  <button v-if="signupItems.length" type="button" class="signup-list-drawer-trigger" @click="openSignupListDrawer">
                    查看清单 <span>{{ currentSignupItems.length }} 项</span>
                  </button>
                </div>

                <div class="signup-item-list">
                  <div class="signup-list-head">
                    <h3>{{ currentSignupTypeLabel }}项目清单</h3>
                    <div class="signup-list-tools">
                      <button
                        v-if="!isSignupFullscreen && currentSignupItems.length"
                        type="button"
                        class="detail-expand-btn"
                        @click="expandSignupDetails"
                      >
                        查看详情
                      </button>
                      <span>{{ currentSignupItems.length }} 项<template v-if="currentSignupItems.length !== signupItems.length"> · 全部 {{ signupItems.length }} 项</template></span>
                    </div>
                  </div>
                  <div v-for="item in currentSignupItems" v-show="isSignupFullscreen" :key="item.id" class="signup-item-row">
                    <div>
                      <div class="item-title">
                        <strong>{{ item.participantName }}</strong>
                      </div>
                      <div class="item-subtitle with-avatars">
                        <span v-for="member in item.members" :key="member.athleteId || member.name" class="mini-member">
                          <span class="roster-avatar mini">
                            <img v-if="member.photoUrl" :src="getThumbnailUrl(member.photoUrl, { width: 96, height: 96 })" alt="" loading="lazy" decoding="async" />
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
                  <img v-if="coach.photoUrl" :src="getThumbnailUrl(coach.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (coach.name || '教').slice(0, 1) }}</span>
                </span>
                <span>{{ coach.name }}</span>
                <span class="member-role">教练</span>
              </div>
              <div v-for="leader in leaders.filter(l => l.checked)" :key="leader.id" class="selected-member">
                <span class="roster-avatar compact">
                  <img v-if="leader.photoUrl" :src="getThumbnailUrl(leader.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (leader.name || '领').slice(0, 1) }}</span>
                </span>
                <span>{{ leader.name }}</span>
                <span class="member-role">领队</span>
              </div>
              <div v-for="staffMember in staff.filter(s => s.checked)" :key="staffMember.id" class="selected-member">
                <span class="roster-avatar compact">
                  <img v-if="staffMember.photoUrl" :src="getThumbnailUrl(staffMember.photoUrl)" alt="" loading="lazy" decoding="async" />
                  <span v-else>{{ (staffMember.name || '工').slice(0, 1) }}</span>
                </span>
                <span>{{ staffMember.name }}</span>
                <span class="member-role">工作人员</span>
              </div>
              <div v-if="!headCoaches.filter(c => c.checked).length && !leaders.filter(l => l.checked).length && !staff.filter(s => s.checked).length" class="empty-tip">
                未选择任何带队成员
              </div>
            </div>

            <h3 style="margin-top: 2rem;">参赛人/队伍与项目</h3>
            <div class="participant-confirm-list">
              <div v-for="group in groupedSignupItems" :key="group.key" class="participant-confirm-block">
                <div class="participant-confirm-head">
                  <div>
                    <span v-if="delegationRulesEnabled" class="delegation-badge">{{ getDelegationFullName(group.delegationNo) }}</span>
                    <span class="type-badge">{{ getSignupTypeLabel(group.signupType) }}</span>
                    <strong>{{ group.participantName }}</strong>
                  </div>
                  <span class="number-preview">{{ getNumberLabel(group.signupType) }}：{{ group.participantNumber }}</span>
                </div>
                <div class="member-line with-avatars">
                  <span v-for="member in group.members" :key="member.athleteId || member.name" class="mini-member">
                    <span class="roster-avatar mini">
                      <img v-if="member.photoUrl" :src="getThumbnailUrl(member.photoUrl, { width: 96, height: 96 })" alt="" loading="lazy" decoding="async" />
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
            <div class="complete-icon"><IconCheck :size="18" aria-hidden="true" /></div>
            <h3>报名已提交</h3>
            <button type="button" class="complete-btn" @click="closeSignup">关闭</button>
          </div>
          </div>
          </Transition>
        </div>

        <input
          ref="inlineAthleteImportInput"
          type="file"
          accept=".xlsx,.xls,.csv"
          class="hidden-file-input"
          @change="handleInlineAthleteImportChange"
        />

        <div v-if="showInlineAthleteModal" class="inline-maintenance-overlay" @click.self="showInlineAthleteModal = false">
          <section class="inline-maintenance-modal glass">
            <div class="inline-maintenance-head">
              <div>
                <h3>{{ inlineAthleteMode === 'edit' ? '编辑运动员信息' : '新增运动员' }}</h3>
              </div>
              <div class="inline-maintenance-actions">
                <button v-if="inlineAthleteMode === 'add'" type="button" class="inline-secondary-btn" @click="exportInlineAthleteTemplate">导出模板</button>
                <button v-if="inlineAthleteMode === 'add'" type="button" class="inline-secondary-btn" @click="openInlineAthleteImport">批量导入</button>
                <button type="button" class="inline-close-btn" @click="showInlineAthleteModal = false"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
              </div>
            </div>

            <button class="inline-avatar-upload" type="button" @click="openInlineAthletePhotoUpload">
              <img v-if="inlineAthleteForm.photoUrl" :src="getThumbnailUrl(inlineAthleteForm.photoUrl, { width: 320, height: 320 })" alt="运动员头像" decoding="async" />
              <span v-else>＋<br />头像</span>
            </button>
            <input
              ref="inlineAthletePhotoInput"
              type="file"
              accept="image/jpeg,image/png,image/webp"
              class="hidden-file-input"
              @change="handleInlineAthletePhotoChange"
            />

            <div class="inline-form-grid">
              <label>
                <span>* 姓名</span>
                <input v-model="inlineAthleteForm.name" type="text" />
              </label>

              <label>
                <span>* 性别</span>
                <select v-model="inlineAthleteForm.gender" :disabled="inlineAthleteIdentityAutoDetected" class="readonly-input">
                  <option>男</option>
                  <option>女</option>
                </select>
              </label>

              <label>
                <span>* 证件号</span>
                <input
                  :value="inlineAthleteForm.idNumber"
                  type="text"
                  placeholder="请输入大陆/香港/澳门证件号或回乡证"
                  @input="handleInlineAthleteIdNumberInput"
                />
              </label>

              <label>
                <span>* {{ inlineAthleteSignupBirthdate ? '证件出生日期' : '出生日期' }}</span>
                <input v-model="inlineAthleteForm.birthDate" type="date" :disabled="inlineAthleteIdentityAutoDetected" class="readonly-input" />
                <p v-if="inlineAthleteForm.idNumber && !inlineAthleteForm.birthDate" class="inline-form-hint error">
                  {{ inlineAthleteBirthDateHint }}
                </p>
                <p v-if="inlineAthleteSignupBirthdate" class="inline-form-hint">
                  本场比赛参赛出生日期 <strong>{{ inlineAthleteSignupBirthdate }}</strong>
                </p>
              </label>

              <label>
                <span>联系电话（选填）</span>
                <input v-model="inlineAthleteForm.phone" type="tel" />
              </label>
            </div>

            <div class="inline-modal-actions">
              <button type="button" class="inline-secondary-btn" @click="showInlineAthleteModal = false">取消</button>
              <button type="button" class="inline-action-btn" @click="saveInlineAthlete">{{ inlineAthleteMode === 'edit' ? '保存修改' : '保存运动员' }}</button>
            </div>
          </section>
        </div>

        <div v-if="showInlineTeamModal" class="inline-maintenance-overlay" @click.self="showInlineTeamModal = false">
          <section class="inline-maintenance-modal glass">
            <div class="inline-maintenance-head">
              <div>
                <h3>新增带队成员</h3>
              </div>
              <button type="button" class="inline-close-btn" @click="showInlineTeamModal = false"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
            </div>

            <button class="inline-avatar-upload" type="button" @click="openInlineTeamPhotoUpload">
              <img v-if="inlineTeamForm.photoUrl" :src="getThumbnailUrl(inlineTeamForm.photoUrl, { width: 320, height: 320 })" alt="成员头像" decoding="async" />
              <span v-else>＋<br />头像</span>
            </button>
            <input
              ref="inlineTeamPhotoInput"
              type="file"
              accept="image/jpeg,image/png,image/webp"
              class="hidden-file-input"
              @change="handleInlineTeamPhotoChange"
            />

            <div class="inline-form-grid">
              <label>
                <span>* 姓名</span>
                <input v-model="inlineTeamForm.name" type="text" />
              </label>

              <label>
                <span>* 职务</span>
                <select v-model="inlineTeamForm.role">
                  <option>教练</option>
                  <option>领队</option>
                  <option>工作人员</option>
                </select>
              </label>

              <label>
                <span>{{ inlineAthleteForm.identityType === 'PASSPORT' ? '护照号' : '证件号' }}</span>
                <input v-model="inlineTeamForm.idNumber" type="text" />
              </label>

              <label>
                <span>联系电话</span>
                <input v-model="inlineTeamForm.phone" type="tel" />
              </label>
            </div>

            <div class="inline-modal-actions">
              <button type="button" class="inline-secondary-btn" @click="showInlineTeamModal = false">取消</button>
              <button type="button" class="inline-action-btn" @click="saveInlineTeamMember">保存成员</button>
            </div>
          </section>
        </div>

        <div v-if="currentStep < 6" class="modal-footer" :inert="showSignupListDrawer">
          <div v-if="currentStep === 4" class="mobile-signup-actions">
            <button type="button" class="mobile-signup-list" aria-haspopup="dialog" @click="openSignupListDrawer">
              <ListChecks :size="18" aria-hidden="true" />
              清单 {{ currentSignupItems.length }} 项
            </button>
            <button
              v-if="mobileSignupStage === 'athletes'"
              type="button"
              class="mobile-signup-primary"
              :disabled="!canChooseDraftProjects"
              @click="showMobileSignupStage('projects')"
            >选项目 <ChevronRight :size="18" aria-hidden="true" /></button>
            <button
              v-else-if="mobileSignupStage === 'projects'"
              type="button"
              class="mobile-signup-primary"
              :disabled="!draftProjectForms.length"
              @click="showMobileSignupStage('levels')"
            >
              设置组别和级别 <span v-if="draftProjectForms.length" class="mobile-signup-project-count" aria-hidden="true">{{ draftProjectForms.length }}</span>
            </button>
            <button
              v-else
              type="button"
              class="mobile-signup-primary"
              :disabled="hasBlockedDraftQuota || !draftProjectForms.length"
              @click="addMobileSignupItems"
            >添加到清单</button>
          </div>
          <button v-if="currentStep > 1" type="button" class="nav-btn prev-btn" @click="prevStep">上一步</button>
          <button
            type="button"
            class="nav-btn draft-save-btn"
            :disabled="serverDraftSaving"
            @click="manualSaveSignupDraft"
          >
            {{ serverDraftSaving ? '暂存中...' : '暂存' }}
          </button>
          <span v-if="serverDraftError" class="draft-save-status error">暂存失败，本机已保存</span>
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
            :disabled="loading"
            @click="submitSignup"
          >
            {{ loading ? '提交中...' : (isReeditingSubmittedSignup ? '重新提交报名' : '提交报名') }}
          </button>
        </div>
        <Transition name="signup-drawer">
        <div
          v-if="currentStep === 4 && showSignupListDrawer"
          class="signup-list-drawer-overlay"
          @click.self="showSignupListDrawer = false"
        >
          <section class="signup-list-drawer" role="dialog" aria-modal="true" aria-labelledby="signup-list-drawer-title" @keydown.esc.stop="showSignupListDrawer = false">
            <div class="signup-list-drawer-head">
              <div>
                <h3 id="signup-list-drawer-title">{{ currentSignupTypeLabel }}项目清单</h3>
                <p v-if="signupItems.length">{{ currentSignupItems.length }} 项<template v-if="currentSignupItems.length !== signupItems.length"> · 全部 {{ signupItems.length }} 项</template></p>
              </div>
              <button ref="signupListCloseButton" type="button" class="signup-list-drawer-close" @click="showSignupListDrawer = false"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
            </div>

            <div v-if="currentSignupItems.length === 0" class="empty-state signup-list-drawer-empty">
              <p>暂无项目</p>
            </div>
            <div v-else class="signup-list-drawer-body">
              <div v-for="item in currentSignupItems" :key="item.id" class="signup-item-row">
                <div>
                  <div class="item-title">
                    <strong>{{ item.participantName }}</strong>
                  </div>
                  <div class="item-subtitle with-avatars">
                    <span v-for="member in item.members" :key="member.athleteId || member.name" class="mini-member">
                      <span class="roster-avatar mini">
                        <img v-if="member.photoUrl" :src="getThumbnailUrl(member.photoUrl, { width: 96, height: 96 })" alt="" loading="lazy" decoding="async" />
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
        </Transition>
      </div>
    </div>
    </Transition>
  </main>
</template>
</template>

<style scoped>
.detail-page {
  --accent-red: #ff3b30;
  --accent-orange: #2166f3;
  min-height: 100vh;
  background:
    radial-gradient(circle at 6% 8%, rgba(33, 102, 243, 0.17) 0%, transparent 34%),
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
  background: rgba(33, 102, 243, 0.28);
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
  border: 1px solid rgba(33, 102, 243, 0.16);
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

.event-picker select {
  height: 44px;
  border-radius: 12px;
  border: 1px solid rgba(33, 102, 243, 0.28);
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
  border: 1px solid rgba(33, 102, 243, 0.25);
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
  border: 1px solid rgba(33, 102, 243, 0.35);
  border-radius: 12px;
  padding: 0.6rem 1rem;
  background: rgba(255, 255, 255, 0.95);
  color: #9a3412;
  font-weight: 600;
}

.draft-confirm-overlay {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgba(15, 23, 42, 0.36);
}

.draft-confirm-modal {
  width: min(520px, 100%);
  padding: 1.4rem 1.5rem 1.2rem;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.98);
  box-shadow: 0 24px 70px rgba(15, 23, 42, 0.18);
  position: relative;
}

.draft-confirm-close {
  position: absolute;
  top: 0.75rem;
  right: 0.85rem;
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 999px;
  background: transparent;
  color: #64748b;
  cursor: pointer;
  font-size: 1.45rem;
  line-height: 1;
}

.draft-confirm-close:hover {
  background: #f1f5f9;
  color: #0f172a;
}

.draft-confirm-modal h3 {
  margin: 0 0 0.75rem;
  color: #111827;
  font-size: 1.18rem;
  font-weight: 760;
}

.draft-confirm-modal p {
  margin: 0.45rem 0 0;
  color: #475569;
  line-height: 1.7;
  font-weight: 650;
}

.draft-confirm-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.75rem;
  margin-top: 1.25rem;
}

.draft-confirm-btn {
  min-width: 76px;
  height: 38px;
  border-radius: 10px;
  border: 1px solid transparent;
  padding: 0 1rem;
  cursor: pointer;
  font-weight: 800;
}

.draft-confirm-btn.secondary {
  border-color: rgba(148, 163, 184, 0.45);
  background: #fff;
  color: #475569;
}

.draft-confirm-btn.primary {
  background: linear-gradient(145deg, #ff3b30, #2166f3);
  color: #fff;
  box-shadow: 0 8px 18px rgba(33, 102, 243, 0.2);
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
  border: 1px solid rgba(33, 102, 243, 0.22);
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
  border-bottom: 1px solid rgba(33, 102, 243, 0.18);
  display: flex;
  align-items: center;
  gap: 0.6rem;
  text-align: left;
  cursor: pointer;
}

.triangle {
  font-size: 1rem;
  transition: transform var(--duration-base) var(--ease-in-out);
}

.triangle.closed {
  transform: rotate(-90deg);
}

.contest-row {
  display: grid;
  grid-template-columns: var(--contest-grid-template, 320px 1fr 1fr);
  border-top: 1px solid rgba(33, 102, 243, 0.14);
}

.contest-row:first-child { border-top: none; }
.cell { padding: 1rem 1.1rem; }
.cell + .cell { border-left: 1px solid rgba(33, 102, 243, 0.14); }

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
  border-bottom: 1px dashed rgba(33, 102, 243, 0.24);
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
  .contest-row { grid-template-columns: var(--contest-grid-template, 260px 1fr 1fr); }
  .group-name { font-size: 1.35rem; }
  .group-years { font-size: 1rem; }
}

@media (max-width: 960px) {
  .info-grid { grid-template-columns: 1fr; }
  .public-regulation { align-items: flex-start; flex-direction: column; }
  .contest-row { grid-template-columns: 1fr; }
  .cell + .cell { border-left: none; border-top: 1px solid rgba(33, 102, 243, 0.14); }
  .event-picker { grid-template-columns: 1fr; }
}
.back-up {
  position: fixed;
  top: 1.05rem;
  left: 1.05rem;
  z-index: 30;
  border: 1px solid rgba(33, 102, 243, 0.38);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.92);
  color: #9a3412;
  font-weight: 600;
  padding: 0.45rem 0.95rem;
  cursor: pointer;
}

.back-up:hover {
  background: rgba(33, 102, 243, 0.12);
}

.signup-btn {
  background: linear-gradient(145deg, #ff3b30, #2166f3);
  color: #fff;
  border: none;
  border-radius: 12px;
  padding: 0.6rem 1.2rem;
  font-weight: 600;
  cursor: pointer;
  transition: transform 180ms var(--ease-out), box-shadow var(--duration-base) ease;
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

.signup-warning {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 0.5rem;
  margin-top: 0.9rem;
  padding: 0.66rem 0.9rem;
  border: 1px solid rgba(33, 102, 243, 0.36);
  border-radius: 12px;
  background: #fff7ed;
  color: #7c2d12;
  font-weight: 650;
}

.signup-warning strong {
  color: #c2410c;
}

.participation-btn {
  border: 1px solid rgba(37, 99, 235, 0.28);
  border-radius: 12px;
  padding: 0.6rem 1.2rem;
  background: rgba(239, 246, 255, 0.96);
  color: #1d4ed8;
  font-weight: 600;
  cursor: pointer;
  transition: transform 180ms var(--ease-out), box-shadow var(--duration-base) ease, background var(--duration-base) ease;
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
  border: 1px solid rgba(33, 102, 243, 0.16);
  box-shadow: 0 14px 30px rgba(15, 23, 42, 0.1);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  overscroll-behavior: contain;
}

.signup-modal-motion-enter-active { transition: opacity var(--duration-base) var(--ease-out); }
.signup-modal-motion-leave-active { transition: opacity var(--duration-fast) var(--ease-out); }
.signup-modal-motion-enter-active .signup-modal { transition: transform var(--duration-panel) var(--ease-out), opacity var(--duration-base) var(--ease-out); }
.signup-modal-motion-leave-active .signup-modal { transition: transform 180ms var(--ease-out), opacity var(--duration-fast) var(--ease-out); }
.signup-modal-motion-enter-from, .signup-modal-motion-leave-to { opacity: 0; }
.signup-modal-motion-enter-from .signup-modal, .signup-modal-motion-leave-to .signup-modal { opacity: 0; transform: translateY(12px) scale(.98); }

.signup-step-frame { min-height: 100%; }
.signup-modal-content .signup-step-frame { min-height: 0; flex: 1; display: flex; flex-direction: column; }
.signup-step-enter-active { transition: opacity var(--duration-fast) var(--ease-out), transform var(--duration-fast) var(--ease-out); }
.signup-step-leave-active { transition: opacity 120ms var(--ease-out), transform 120ms var(--ease-out); }
.signup-step-enter-from { opacity: 0; transform: translateY(8px); }
.signup-step-leave-to { opacity: 0; transform: translateY(-4px); }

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
  border-bottom: 1px solid rgba(33, 102, 243, 0.15);
  position: relative;
  z-index: 2;
  flex-shrink: 0;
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
  border: 1px solid rgba(33, 102, 243, 0.3);
  background: rgba(255, 255, 255, 0.9);
  font-size: 1.5rem;
  color: #7c2d12;
  cursor: pointer;
  display: grid;
  place-items: center;
  line-height: 1;
  position: relative;
  z-index: 3;
}

.modal-icon-btn {
  font-size: 1.1rem;
  font-weight: 800;
}

.modal-icon-btn:hover,
.close-btn:hover {
  background: rgba(33, 102, 243, 0.1);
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
  transition: background-color var(--duration-base) ease, border-color var(--duration-base) ease, color var(--duration-base) ease;
}

.step.active .step-circle,
.step.completed .step-circle {
  background: linear-gradient(145deg, #ff3b30, #2166f3);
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
  background: linear-gradient(90deg, #ff3b30, #2166f3);
}

.modal-content {
  flex: 1;
  overflow-y: auto;
  padding: 1.5rem;
  min-height: 0;
  overscroll-behavior: contain;
  position: relative;
  z-index: 1;
}

.modal-content.signup-modal-content {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.signup-modal.signup-step-four .modal-header {
  padding: 0.55rem 1.25rem;
}

.signup-modal.signup-step-four .modal-header h2 {
  font-size: 1.12rem;
}

.signup-modal.signup-step-four .close-btn {
  width: 32px;
  height: 32px;
  font-size: 1.25rem;
}

.signup-modal.signup-step-four .progress-steps {
  padding: 0.55rem 1.25rem;
  gap: 0.38rem;
}

.signup-modal.signup-step-four .step {
  gap: 0.24rem;
}

.signup-modal.signup-step-four .step-circle {
  width: 34px;
  height: 34px;
  font-size: 0.95rem;
}

.signup-modal.signup-step-four .step-label {
  font-size: 0.76rem;
  line-height: 1.2;
}

.signup-modal.signup-step-four .step-line {
  height: 2px;
}

.signup-modal.signup-step-four .modal-content {
  padding: 0.7rem 1.25rem;
}

.signup-modal.signup-step-four .modal-footer {
  padding: 0.55rem 1.25rem;
}

.signup-modal.signup-step-four .nav-btn {
  min-height: 38px;
  padding: 0.48rem 1.05rem;
  font-size: 0.9rem;
}

.signup-modal.signup-step-four .athlete-type-tabs {
  gap: 0.35rem;
  margin-bottom: 0.65rem;
}

.signup-modal.signup-step-four .type-tab {
  min-height: 36px;
  padding: 0.42rem 0.95rem;
  border-radius: 8px;
  font-size: 0.88rem;
  font-weight: 700;
}

.signup-modal.signup-step-four .signup-workspace {
  grid-template-columns: minmax(230px, 290px) minmax(0, 1fr);
  gap: 0.75rem;
}

.signup-modal.signup-step-four .athlete-pool,
.signup-modal.signup-step-four .signup-builder,
.signup-modal.signup-step-four .draft-panel,
.signup-modal.signup-step-four .signup-item-list {
  border-radius: 10px;
}

.signup-modal.signup-step-four .athlete-pool,
.signup-modal.signup-step-four .signup-builder {
  padding: 0.65rem;
}

.signup-modal.signup-step-four .pool-tools {
  grid-template-columns: 1fr 96px;
  gap: 0.45rem;
  margin-bottom: 0.55rem;
}

.signup-modal.signup-step-four .pool-tools input,
.signup-modal.signup-step-four .pool-tools select,
.signup-modal.signup-step-four .draft-selection-prompt {
  grid-column: 1 / -1;
  margin: 0;
  padding: 0.5rem 0.25rem;
  color: #475569;
  font-size: 0.88rem;
}

.athlete-selected-mark {
  display: inline-flex;
  color: #1d4ed8;
}

.draft-name-input {
  height: 34px;
  padding: 0 0.55rem;
  border-radius: 8px;
  font-size: 0.86rem;
}

.signup-modal.signup-step-four .athlete-pool-list {
  gap: 0.35rem;
}

.signup-modal.signup-step-four .athlete-pool-row {
  min-height: 48px;
  grid-template-columns: 34px minmax(0, 1fr) auto;
  gap: 0.5rem;
  padding: 0.42rem 0.52rem;
  border-radius: 8px;
}

.signup-modal.signup-step-four .athlete-pool .roster-avatar.athlete {
  width: 34px;
  height: 34px;
  font-size: 0.78rem;
}

.signup-modal.signup-step-four .athlete-pool-main {
  gap: 0.08rem;
}

.signup-modal.signup-step-four .athlete-pool-main strong {
  font-size: 0.86rem;
}

.signup-modal.signup-step-four .athlete-pool-main small {
  font-size: 0.76rem;
}

.signup-modal.signup-step-four .status-pill,
.signup-modal.signup-step-four .type-badge,
.signup-modal.signup-step-four .number-preview {
  padding: 0.2rem 0.45rem;
  font-size: 0.72rem;
}

.signup-modal.signup-step-four .signup-builder {
  gap: 0.65rem;
}

.signup-modal.signup-step-four .signup-builder > .draft-panel {
  order: 0;
}

.signup-modal.signup-step-four .signup-builder > .signup-item-list {
  order: 1;
}

.signup-modal.signup-step-four .draft-panel {
  gap: 0.5rem;
  padding: 0.65rem;
}

.signup-modal.signup-step-four .draft-members {
  min-height: 32px;
  gap: 0.35rem;
}

.signup-modal.signup-step-four .member-chip {
  padding: 0.28rem 0.5rem;
  font-size: 0.82rem;
}

.signup-modal.signup-step-four .empty-tip {
  padding: 0.25rem;
  font-size: 0.84rem;
}

.signup-modal.signup-step-four .project-choice-panel {
  padding: 0.55rem;
  border-radius: 8px;
}

.signup-modal.signup-step-four .project-choice-list {
  gap: 0.4rem;
}

.signup-modal.signup-step-four .project-choice-option {
  min-height: 32px;
  padding: 0.28rem 0.55rem;
  gap: 0.32rem;
  font-size: 0.82rem;
}

.signup-modal.signup-step-four .project-choice-option input,
.signup-modal.signup-step-four .level-radio-option input {
  width: 14px;
  height: 14px;
}

.signup-modal.signup-step-four .group-auto-hint {
  padding: 0.42rem 0.55rem;
  font-size: 0.78rem;
}

.signup-modal.signup-step-four .project-config-list {
  gap: 0.5rem;
}

.signup-modal.signup-step-four .project-config-card {
  padding: 0.6rem;
  border-radius: 10px;
}

.signup-modal.signup-step-four .project-config-head {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 0.55rem;
  align-items: center;
  margin-bottom: 0.45rem;
}

.signup-modal.signup-step-four .project-config-main {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  min-width: 0;
}

.signup-modal.signup-step-four .project-config-main > strong {
  min-width: 0;
  color: #111827;
  font-size: 0.92rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.signup-modal.signup-step-four .project-config-group {
  flex: 0 1 auto;
  min-width: 0;
  display: inline-flex;
  align-items: center;
  gap: 0.32rem;
  margin-left: auto;
}

.signup-modal.signup-step-four .project-config-group > span,
.signup-modal.signup-step-four .level-radio-title {
  color: #64748b;
  font-size: 0.75rem;
  font-weight: 800;
  white-space: nowrap;
}

.signup-modal.signup-step-four .project-config-group .athlete-select {
  width: min(180px, 100%);
  min-width: 112px;
  height: 32px;
  padding: 0.35rem 0.55rem;
  font-size: 0.82rem;
}

.signup-modal.signup-step-four .project-group-badge {
  padding: 0.24rem 0.55rem;
  font-size: 0.78rem;
}

.signup-modal.signup-step-four .project-config-head button {
  min-height: 32px;
  padding: 0.24rem 0.55rem;
  border-radius: 8px;
  font-size: 0.82rem;
}

.signup-modal.signup-step-four .project-level-panel .level-radio-title {
  margin-bottom: 0.32rem;
}

.signup-modal.signup-step-four .level-radio-list {
  gap: 0.38rem;
}

.signup-modal.signup-step-four .level-radio-option {
  min-height: 30px;
  padding: 0.24rem 0.5rem;
  gap: 0.28rem;
  font-size: 0.82rem;
}

.signup-modal.signup-step-four .level-rule-text {
  font-size: 0.72rem;
  line-height: 1.25;
  padding-left: 1.05rem;
}

.signup-modal.signup-step-four .level-empty {
  font-size: 0.82rem;
}

.signup-modal.signup-step-four .draft-panel > .action-btn.green {
  min-height: 40px;
  padding: 0.48rem 0.75rem;
  font-size: 0.9rem;
}

.signup-modal.signup-step-four .signup-list-head {
  padding: 0.65rem 0.65rem 0;
}

.signup-modal.signup-step-four .signup-list-head h3 {
  font-size: 1rem;
}

.signup-modal.signup-step-four .signup-list-tools {
  gap: 0.45rem;
  font-size: 0.82rem;
}

.signup-list-drawer-trigger {
  display: none;
  grid-column: 1 / -1;
  min-height: 36px;
  border: 1px solid rgba(37, 99, 235, 0.22);
  border-radius: 8px;
  background: #eff6ff;
  color: #1d4ed8;
  cursor: pointer;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.45rem 0.7rem;
  font-weight: 800;
}

.signup-list-drawer-trigger span {
  color: #475569;
  font-weight: 700;
}

.signup-list-drawer-overlay {
  position: absolute;
  inset: 0;
  z-index: 30;
  display: grid;
  align-items: end;
  background: rgba(15, 23, 42, 0.28);
}

.signup-list-drawer {
  max-height: min(68vh, 560px);
  min-height: 180px;
  display: flex;
  flex-direction: column;
  border-radius: 16px 16px 0 0;
  border: 1px solid rgba(148, 163, 184, 0.26);
  background: rgba(255, 255, 255, 0.98);
  box-shadow: 0 -20px 48px rgba(15, 23, 42, 0.18);
  overflow: hidden;
}

.signup-drawer-enter-active { transition: opacity var(--duration-base) var(--ease-out); }
.signup-drawer-leave-active { transition: opacity var(--duration-fast) var(--ease-out); }
.signup-drawer-enter-active .signup-list-drawer { transition: transform 260ms var(--ease-drawer); }
.signup-drawer-leave-active .signup-list-drawer { transition: transform 180ms var(--ease-out); }
.signup-drawer-enter-from, .signup-drawer-leave-to { opacity: 0; }
.signup-drawer-enter-from .signup-list-drawer, .signup-drawer-leave-to .signup-list-drawer { transform: translateY(100%); }

.signup-list-drawer-head {
  flex: 0 0 auto;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.9rem 1rem 0.75rem;
  border-bottom: 1px solid rgba(148, 163, 184, 0.18);
}

.signup-list-drawer-head h3 {
  margin: 0 0 0.25rem;
  color: #111827;
  font-size: 1rem;
}

.signup-list-drawer-head p {
  margin: 0;
  color: #64748b;
  font-size: 0.84rem;
  font-weight: 700;
}

.signup-list-drawer-close {
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 999px;
  background: #fee2e2;
  color: #991b1b;
  cursor: pointer;
  font-size: 1.2rem;
  line-height: 1;
}

.signup-list-drawer-body {
  flex: 1;
  min-height: 0;
  display: grid;
  align-content: start;
  gap: 0.65rem;
  overflow-y: auto;
  padding: 0.75rem 0;
}

.signup-list-drawer-empty {
  margin: 0.75rem;
}

@media (min-width: 769px) {
  .signup-modal.signup-step-four.fullscreen .signup-workspace {
    grid-template-columns: minmax(230px, 290px) minmax(0, 1fr);
  }

  .signup-modal.signup-step-four .signup-builder {
    grid-template-columns: minmax(280px, 1fr) minmax(220px, 340px);
    grid-template-rows: minmax(0, 1fr);
    align-items: stretch;
  }

  .signup-modal.signup-step-four.fullscreen .signup-builder {
    grid-template-columns: minmax(280px, 1fr) minmax(220px, 340px);
  }

  .signup-modal.signup-step-four .signup-builder > .draft-panel,
  .signup-modal.signup-step-four .signup-builder > .signup-item-list {
    order: 0;
  }
}

@media (min-width: 1100px) {
  .signup-modal.signup-step-four .signup-builder,
  .signup-modal.signup-step-four.fullscreen .signup-builder {
    grid-template-columns: minmax(330px, 1fr) minmax(300px, 380px);
  }
}

@media (max-width: 900px), (orientation: portrait) and (max-width: 1100px) {
  .signup-modal.signup-step-four .signup-workspace {
    grid-template-columns: 1fr;
    gap: 0.65rem;
  }

  .signup-modal.signup-step-four .athlete-pool {
    max-height: min(32vh, 240px);
  }

  .signup-modal.signup-step-four .signup-builder,
  .signup-modal.signup-step-four.fullscreen .signup-builder {
    grid-template-columns: 1fr;
    grid-template-rows: minmax(0, 1fr);
    padding: 0.55rem;
  }

  .signup-modal.signup-step-four .signup-builder > .signup-item-list {
    display: none;
  }

  .signup-modal.signup-step-four .draft-panel {
    grid-template-columns: 1fr;
    max-height: none;
  }

  .signup-modal.signup-step-four .draft-panel > .action-btn.green {
    position: sticky;
    bottom: 0;
  }

  .signup-modal.signup-step-four .signup-list-drawer-trigger {
    display: flex;
  }

  .signup-modal.signup-step-four .project-config-main {
    flex-wrap: wrap;
  }

  .signup-modal.signup-step-four .project-config-group {
    margin-left: 0;
  }
}

@media (max-width: 768px) {
  .signup-modal.signup-step-four .signup-workspace,
  .signup-modal.signup-step-four .draft-panel {
    grid-template-columns: 1fr;
  }

  .signup-modal.signup-step-four .project-config-head,
  .signup-modal.signup-step-four .project-config-main {
    grid-template-columns: 1fr;
    flex-direction: column;
    align-items: stretch;
  }

  .signup-modal.signup-step-four .project-config-group {
    margin-left: 0;
  }
}

.step-content h3 {
  font-size: 1.25rem;
  font-weight: 700;
  margin-bottom: 1.2rem;
  color: #111827;
}

.step-title-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1rem;
}

.step-title-row h3 {
  margin-bottom: 0.35rem;
}

.step-title-row p {
  margin: 0;
  color: #64748b;
  font-weight: 600;
}

.unit-list {
  display: grid;
  gap: 0.8rem;
}

.unit-item {
  width: 100%;
  padding: 1rem;
  border: 2px solid rgba(33, 102, 243, 0.2);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.9);
  cursor: pointer;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.75rem;
  text-align: left;
  transition: background-color var(--duration-fast) ease, border-color var(--duration-fast) ease, box-shadow var(--duration-fast) ease;
}

.unit-item:hover {
  border-color: rgba(33, 102, 243, 0.4);
  background: rgba(33, 102, 243, 0.05);
}

.unit-item.selected {
  border-color: #2166f3;
  background: rgba(33, 102, 243, 0.1);
}

.unit-info {
  display: grid;
  gap: 0.35rem;
  color: #111827;
  font-size: 1.1rem;
  overflow-wrap: anywhere;
}

.unit-info small {
  color: #475569;
  font-size: 0.88rem;
}

.unit-check {
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  border-radius: 50%;
  background: linear-gradient(145deg, #ff3b30, #2166f3);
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
  border-bottom: 1px solid rgba(33, 102, 243, 0.15);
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
  border: 1px solid rgba(33, 102, 243, 0.2);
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

.event-athlete-head-actions {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.event-athlete-count {
  flex: 0 0 auto;
  border-radius: 999px;
  background: #eff6ff;
  color: #1d4ed8;
  padding: 0.4rem 0.75rem;
  font-weight: 800;
}

.inline-action-btn,
.inline-secondary-btn {
  border: none;
  border-radius: 10px;
  min-height: 36px;
  padding: 0.52rem 0.78rem;
  font-weight: 800;
  cursor: pointer;
  white-space: nowrap;
}

.inline-action-btn {
  background: linear-gradient(145deg, #ff3b30, #2166f3);
  color: #fff;
  box-shadow: 0 8px 16px rgba(33, 102, 243, 0.18);
}

.inline-secondary-btn {
  border: 1px solid rgba(37, 99, 235, 0.22);
  background: #eff6ff;
  color: #1d4ed8;
}

.guided-empty {
  display: grid;
  justify-items: center;
  gap: 0.6rem;
  padding: 1.2rem;
  margin: 0.8rem;
  border: 1px dashed rgba(33, 102, 243, 0.42);
  border-radius: 12px;
  background: #fff7ed;
  color: #7c2d12;
  text-align: center;
}

.guided-empty.slim {
  justify-items: start;
  text-align: left;
  margin: 0 0 1rem;
}

.guided-empty.compact {
  margin: 0;
  padding: 1rem;
}

.guided-empty strong {
  color: #111827;
  font-size: 1rem;
}

.guided-empty-actions {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: 0.55rem;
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
  overflow-x: auto;
  overscroll-behavior-x: contain;
  border: 1px solid rgba(148, 163, 184, 0.22);
  border-radius: 12px;
  background: #fff;
}

.hidden-file-input {
  display: none;
}

.event-athlete-table {
  min-width: 920px;
}

.event-athlete-table-head,
.event-athlete-row {
  display: grid;
  grid-template-columns: 56px minmax(150px, 1.15fr) 0.45fr minmax(96px, 0.72fr) 1.55fr 120px;
  gap: 0.8rem;
  align-items: center;
  padding: 0.75rem 0.9rem;
}

.event-athlete-table-head.multi-delegation,
.event-athlete-row.multi-delegation {
  grid-template-columns: 56px minmax(150px, 1.15fr) 110px 0.45fr minmax(96px, 0.72fr) 1.55fr 120px;
}

.delegation-assignment-panel {
  display: grid;
  gap: 0.8rem;
  padding: 0.9rem 1rem;
  border: 1px solid #bfdbfe;
  border-radius: 12px;
  background: #eff6ff;
}

.delegation-assignment-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
}

.delegation-summary-list {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
}

.delegation-summary,
.delegation-badge {
  padding: 0.3rem 0.58rem;
  border-radius: 999px;
  background: #dbeafe;
  color: #1d4ed8;
  font-size: 0.82rem;
  font-weight: 750;
}

.delegation-summary {
  display: flex;
  align-items: center;
  gap: 0.4rem;
}

.delegation-remove-btn {
  padding: 0.15rem 0.3rem;
  border: 0;
  border-radius: 0.4rem;
  background: transparent;
  color: #991b1b;
  font: inherit;
  cursor: pointer;
}

.delegation-remove-btn:hover {
  background: #fee2e2;
}

.delegation-select {
  width: 100%;
  height: 34px;
  border: 1px solid #bfdbfe;
  border-radius: 8px;
  background: #fff;
  color: #1e3a8a;
  padding: 0 0.45rem;
}

.delegation-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.55rem;
  margin-bottom: 0.8rem;
}

.delegation-tabs button {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  border: 1px solid #bfdbfe;
  border-radius: 10px;
  background: #fff;
  color: #475569;
  padding: 0.55rem 0.8rem;
  cursor: pointer;
}

.delegation-tabs button.active {
  border-color: #2563eb;
  background: #eff6ff;
  color: #1d4ed8;
}

.delegation-tabs button.delegation-remove-btn {
  border-color: #fecaca;
  color: #991b1b;
}

.delegation-tabs button.delegation-remove-btn:hover {
  background: #fee2e2;
}

.delegation-tabs span {
  color: #64748b;
  font-size: 0.8rem;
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

.athlete-name-block {
  display: grid;
  gap: 0.22rem;
  min-width: 0;
}

.inline-text-btn {
  width: fit-content;
  border: none;
  background: transparent;
  color: #2563eb;
  cursor: pointer;
  font: inherit;
  font-size: 0.82rem;
  font-weight: 800;
  padding: 0;
}

.inline-text-btn:hover {
  color: #1d4ed8;
  text-decoration: underline;
}

.event-athlete-row .status-pill {
  justify-self: end;
  width: auto;
  min-width: max-content;
}

.age-error-text {
  color: #dc2626;
  font-size: 0.82rem;
  font-weight: 700;
  line-height: 1.35;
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

.event-athlete-select-all,
.event-athlete-delegation-label {
  display: none;
}

.event-athlete-demographics {
  display: contents;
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
  border: 1px solid rgba(33, 102, 243, 0.3);
  background: rgba(255, 255, 255, 0.9);
  color: #7c2d12;
  font-weight: 600;
  cursor: pointer;
  transition: background-color var(--duration-fast) ease, border-color var(--duration-fast) ease, color var(--duration-fast) ease;
}

.type-tab.active {
  background: linear-gradient(145deg, #ff3b30, #2166f3);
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
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.signup-step-content .signup-workspace {
  flex: 1 1 auto;
  min-height: 0;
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
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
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
  flex: 1;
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
.athlete-pool-main small {
  display: block;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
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
  align-self: stretch;
  align-content: start;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.draft-panel > .action-btn.green {
  grid-column: 1 / -1;
  position: sticky;
  bottom: 0;
  z-index: 2;
  width: 100%;
  min-height: 42px;
  box-shadow: 0 10px 18px rgba(22, 163, 74, 0.22);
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
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(210px, 1fr));
  gap: 0.65rem;
}

.project-choice-option {
  width: 100%;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: start;
  gap: 0.6rem;
  min-height: 64px;
  padding: 0.65rem 0.72rem;
  border: 1px solid rgba(148, 163, 184, 0.36);
  border-radius: 10px;
  background: #ffffff;
  color: #334155;
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition: border-color 150ms ease, background-color 150ms ease, box-shadow 150ms ease;
}

.project-choice-option:not(:disabled):hover {
  border-color: #94a3b8;
  background: #f8fafc;
}

.project-choice-option:focus-visible {
  outline: 3px solid rgba(37, 99, 235, 0.24);
  outline-offset: 2px;
}

.project-choice-check {
  width: 19px;
  height: 19px;
  display: grid;
  place-items: center;
  margin-top: 0.08rem;
  border: 1.5px solid #94a3b8;
  border-radius: 5px;
  background: #ffffff;
  color: #ffffff;
  font-size: 0.74rem;
  font-weight: 900;
}

.project-choice-copy {
  min-width: 0;
  display: grid;
  gap: 0.2rem;
}

.project-choice-copy strong {
  overflow: hidden;
  color: #1e293b;
  font-size: 0.86rem;
  line-height: 1.35;
  text-overflow: ellipsis;
}

.project-choice-copy small {
  color: #64748b;
  font-size: 0.74rem;
  font-weight: 600;
  line-height: 1.35;
}

.project-status-tag {
  padding: 0.16rem 0.42rem;
  border-radius: 6px;
  background: #dcfce7;
  color: #15803d;
  font-size: 0.68rem;
  font-weight: 850;
  white-space: nowrap;
}

.project-choice-option.selected {
  border-color: #2563eb;
  background: #eff6ff;
  box-shadow: inset 3px 0 0 #2563eb;
}

.project-choice-option.selected .project-choice-check {
  border-color: #2563eb;
  background: #2563eb;
}

.project-choice-option.blocked {
  border-color: #e2e8f0;
  background: #f8fafc;
  cursor: not-allowed;
}

.project-choice-option.blocked .project-choice-copy strong,
.project-choice-option.blocked .project-choice-copy small {
  color: #64748b;
}

.project-choice-option.blocked .project-status-tag {
  background: #e2e8f0;
  color: #475569;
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

.unavailable-disclosure {
  display: grid;
  gap: 0.45rem;
  margin: -0.15rem 0 0.7rem;
}

.unavailable-toggle {
  width: fit-content;
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  padding: 0.25rem 0;
  border: 0;
  background: transparent;
  color: #64748b;
  font-size: 0.78rem;
  font-weight: 800;
  cursor: pointer;
}

.unavailable-toggle:hover,
.unavailable-toggle:focus-visible {
  color: #2563eb;
  outline: none;
}

.unavailable-list {
  display: grid;
  gap: 0.4rem;
}

.unavailable-row {
  display: grid;
  grid-template-columns: minmax(120px, auto) minmax(0, 1fr);
  gap: 0.7rem;
  align-items: center;
  padding: 0.52rem 0.62rem;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #f8fafc;
  color: #64748b;
}

.unavailable-row > div {
  min-width: 0;
  display: grid;
  gap: 0.08rem;
}

.unavailable-row strong {
  color: #475569;
  font-size: 0.8rem;
}

.unavailable-row small,
.unavailable-row > span {
  color: #64748b;
  font-size: 0.74rem;
  line-height: 1.4;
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
  flex-wrap: wrap;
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

.level-rule-text {
  width: 100%;
  color: #64748b;
  font-size: 0.76rem;
  font-weight: 600;
  line-height: 1.35;
  padding-left: 1.25rem;
}

.entry-limit-text {
  margin: 0.35rem 0;
  color: #475569;
  font-size: 0.78rem;
  line-height: 1.4;
}

.entry-limit-full {
  color: #92400e;
}

.level-radio-option.quota-full {
  border-color: #e2e8f0;
  background: #f1f5f9;
  color: #64748b;
  cursor: not-allowed;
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
  margin-bottom: 0.25rem;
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
  border-bottom: 1px solid rgba(33, 102, 243, 0.15);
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

.signup-step-four .draft-panel > .action-btn.green:disabled {
  background: #e5eaf2;
  color: #53647b;
  box-shadow: none;
  cursor: not-allowed;
}

.selected-members {
  display: flex;
  gap: 1rem;
  flex-wrap: wrap;
  margin-bottom: 1rem;
}

.selected-member {
  padding: 0.8rem 1rem;
  border: 1px solid rgba(33, 102, 243, 0.2);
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
  border: 1px solid rgba(33, 102, 243, 0.3);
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
  border: 1px solid rgba(33, 102, 243, 0.2);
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
  animation: completion-mark 240ms var(--ease-out) both;
}

@keyframes completion-mark {
  from { opacity: 0; transform: scale(.95); }
  to { opacity: 1; transform: scale(1); }
}

.complete-step h3 {
  font-size: 1.6rem;
  margin-bottom: 1.5rem;
}

.complete-btn {
  padding: 0.8rem 2rem;
  border-radius: 12px;
  border: none;
  background: linear-gradient(145deg, #ff3b30, #2166f3);
  color: #fff;
  font-size: 1.1rem;
  font-weight: 700;
  cursor: pointer;
}

.inline-maintenance-overlay {
  position: absolute;
  inset: 0;
  z-index: 20;
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgba(15, 23, 42, 0.34);
}

.inline-maintenance-modal {
  width: min(680px, 100%);
  max-height: min(720px, calc(100vh - 3rem));
  overflow-y: auto;
  padding: 1.25rem;
  border-radius: 18px;
  background: rgba(255, 255, 255, 0.96);
}

.inline-maintenance-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1rem;
}

.inline-maintenance-head h3 {
  margin: 0 0 0.32rem;
  color: #111827;
  font-size: 1.18rem;
}

.inline-maintenance-head p {
  margin: 0;
  color: #64748b;
  font-weight: 650;
  line-height: 1.5;
}

.inline-maintenance-actions {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 0.45rem;
}

.inline-close-btn {
  width: 36px;
  height: 36px;
  border: none;
  border-radius: 999px;
  background: #fee2e2;
  color: #991b1b;
  font-size: 1.2rem;
  line-height: 1;
  cursor: pointer;
}

.inline-avatar-upload {
  width: 86px;
  height: 86px;
  border: 1px dashed rgba(33, 102, 243, 0.5);
  border-radius: 18px;
  background: #fff7ed;
  color: #c2410c;
  display: grid;
  place-items: center;
  margin-bottom: 1rem;
  overflow: hidden;
  cursor: pointer;
  font-weight: 800;
}

.inline-avatar-upload img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.inline-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.8rem;
}

.inline-form-grid label {
  display: grid;
  gap: 0.36rem;
  color: #334155;
  font-weight: 700;
}

.inline-form-grid input,
.inline-form-grid select {
  height: 42px;
  border: 1px solid rgba(148, 163, 184, 0.45);
  border-radius: 10px;
  background: #fff;
  padding: 0 0.72rem;
  color: #111827;
  outline: none;
}

.inline-form-grid input:focus,
.inline-form-grid select:focus {
  border-color: rgba(33, 102, 243, 0.66);
  box-shadow: 0 0 0 3px rgba(33, 102, 243, 0.12);
}

.readonly-input {
  color: #64748b;
  background: #f8fafc !important;
}

.inline-form-hint {
  margin: 0;
  color: #64748b;
  font-size: 0.78rem;
  line-height: 1.4;
}

.inline-form-hint.error {
  color: #dc2626;
}

.inline-modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.6rem;
  margin-top: 1.1rem;
}

.modal-footer {
  padding: 1rem 1.5rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 0.65rem;
  flex-wrap: wrap;
  border-top: 1px solid rgba(33, 102, 243, 0.15);
  position: relative;
  z-index: 2;
  flex-shrink: 0;
}

.nav-btn {
  padding: 0.7rem 1.5rem;
  border-radius: 10px;
  border: none;
  font-weight: 600;
  font-size: 1rem;
  cursor: pointer;
  transition: transform var(--duration-press) var(--ease-out), background-color var(--duration-fast) ease, box-shadow var(--duration-fast) ease;
}

.prev-btn {
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
}

.next-btn {
  background: linear-gradient(145deg, #ff3b30, #2166f3);
  color: #fff;
}

.draft-save-btn {
  background: #eef2ff;
  color: #1d4ed8;
  border: 1px solid rgba(37, 99, 235, 0.18);
}

.draft-save-btn:disabled {
  cursor: not-allowed;
  opacity: 0.7;
}

.draft-save-status {
  color: #64748b;
  font-size: 0.85rem;
  white-space: nowrap;
}

.draft-save-status.error {
  color: #b91c1c;
}

@media (hover: hover) and (pointer: fine) {
  .signup-btn:hover { transform: translateY(-2px); box-shadow: 0 8px 20px rgba(255, 59, 48, 0.3); }
  .participation-btn:hover { background: #dbeafe; transform: translateY(-2px); box-shadow: 0 8px 20px rgba(37, 99, 235, 0.16); }
  .nav-btn:hover { transform: translateY(-2px); box-shadow: 0 6px 16px rgba(0, 0, 0, 0.15); }
}

.spacer {
  flex: 1;
}

@media (max-width: 768px) {
  .step-title-row,
  .inline-maintenance-head {
    flex-direction: column;
  }

  .event-athlete-head-actions,
  .inline-maintenance-actions,
  .inline-modal-actions {
    width: 100%;
    justify-content: flex-start;
  }

  .inline-form-grid {
    grid-template-columns: 1fr;
  }

  .inline-maintenance-overlay {
    align-items: stretch;
    padding: 0.75rem;
  }

  .progress-steps {
    overflow-x: auto;
  }

  .step-label {
    font-size: 0.75rem;
  }

  .contest-selector {
    flex-direction: column;
  }

  .contest-select {
    width: 100%;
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

@media (max-width: 960px) {
  .event-athlete-toolbar {
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 0.5rem;
  }

  .event-athlete-toolbar input,
  .event-athlete-toolbar select,
  .event-athlete-row .delegation-select {
    min-width: 0;
    min-height: 44px;
    font-size: 1rem;
  }

  .event-athlete-head-actions .inline-action-btn,
  .delegation-assignment-panel button,
  .event-athlete-row .inline-text-btn,
  .event-athlete-list .inline-secondary-btn {
    min-height: 44px;
  }

  .delegation-summary {
    max-width: 100%;
    flex-wrap: wrap;
    overflow-wrap: anywhere;
  }

  .event-athlete-list {
    overflow: visible;
  }

  .event-athlete-table {
    min-width: 0;
  }

  .event-athlete-table-head,
  .event-athlete-table-head.multi-delegation {
    position: static;
    display: block;
    padding: 0 0.5rem;
    border-radius: 12px 12px 0 0;
  }

  .event-athlete-table-head > span {
    display: none;
  }

  .event-athlete-table-head .event-athlete-check {
    width: fit-content;
    min-height: 44px;
    padding: 0 0.5rem;
    gap: 0.5rem;
    cursor: pointer;
  }

  .event-athlete-select-all {
    display: inline;
  }

  .event-athlete-row,
  .event-athlete-row.multi-delegation {
    grid-template-columns: 2.75rem minmax(0, 1fr) auto;
    gap: 0.25rem 0.5rem;
    padding: 0.5rem 0.65rem 0.65rem 0.3rem;
  }

  .event-athlete-row .event-athlete-check {
    min-height: 44px;
    grid-area: 1 / 1;
  }

  .event-athlete-check input {
    width: 20px;
    height: 20px;
    margin: 0;
    flex-shrink: 0;
  }

  .event-athlete-row .athlete-identity {
    grid-area: 1 / 2;
  }

  .event-athlete-row .roster-avatar {
    width: 34px;
    height: 34px;
  }

  .event-athlete-row .athlete-name-block {
    gap: 0;
  }

  .event-athlete-row .inline-text-btn {
    max-width: 100%;
    overflow-wrap: anywhere;
    text-align: left;
  }

  .event-athlete-row .status-pill,
  .event-athlete-row .athlete-selected-mark {
    grid-area: 1 / 3;
    justify-self: end;
  }

  .event-athlete-demographics,
  .event-athlete-contact,
  .event-athlete-delegation {
    grid-column: 2 / -1;
    font-size: 0.85rem;
  }

  .event-athlete-demographics {
    grid-row: 2;
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: 0.25rem 0.55rem;
  }

  .event-athlete-contact {
    grid-row: 3;
    color: #64748b;
  }

  .event-athlete-contact small {
    font-size: inherit;
  }

  .event-athlete-delegation {
    grid-row: 4;
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    align-items: center;
    gap: 0.55rem;
    margin-top: 0.25rem;
  }

  .event-athlete-delegation-label {
    display: block;
  }
}

.empty-state {
  padding: 2rem;
  text-align: center;
  background: rgba(255, 255, 255, 0.8);
  border: 1px dashed rgba(33, 102, 243, 0.2);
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
  border: 1px solid rgba(33, 102, 243, 0.2);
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
  border: 1px solid rgba(33, 102, 243, 0.3);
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
  background: rgba(33, 102, 243, 0.05);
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
  background: rgba(33, 102, 243, 0.05);
  border-radius: 8px;
  font-weight: 600;
  color: #374151;
  font-size: 0.95rem;
}

.athlete-select-row {
  display: grid;
  grid-template-columns: 1fr 1.5fr 80px 60px;
  padding: 0.8rem 1rem;
  border-bottom: 1px solid rgba(33, 102, 243, 0.1);
  align-items: center;
}

.athlete-select-row:hover {
  background: rgba(33, 102, 243, 0.03);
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

<style scoped>
/* Digital event-pass presentation layered over the existing registration flow. */
.detail-page {
  --accent-red: var(--coral);
  --accent-orange: var(--brand);
  min-height: 100vh;
  padding: 1rem;
  background:
    radial-gradient(circle at 88% 5%, rgba(33,102,243,.1), transparent 25%),
    linear-gradient(90deg, rgba(33,102,243,.035) 1px, transparent 1px),
    linear-gradient(rgba(33,102,243,.035) 1px, transparent 1px),
    var(--canvas);
  background-size: auto, 40px 40px, 40px 40px, auto;
  color: var(--ink);
}
.backdrop { display: none; }
.back-up { top: 1rem; left: 1rem; width: 44px; height: 44px; border: 1px solid var(--line); background: rgba(255,255,255,.9); color: var(--ink); box-shadow: var(--shadow-card); backdrop-filter: blur(16px); transition: transform var(--duration-press) var(--ease-out), background var(--duration-fast) ease; }.back-up:hover { background: #fff; }
.layout { width: min(1180px, calc(100% - 5rem)); gap: 1rem; }
.glass { border: 1px solid var(--line-soft); border-radius: var(--radius-panel); background: rgba(255,255,255,.96); box-shadow: var(--shadow-card); backdrop-filter: none; }
.top-card { position: sticky; top: .75rem; z-index: 20; min-height: 70px; padding: .72rem .85rem; border-color: rgba(255,255,255,.9); display: flex; align-items: center; justify-content: space-between; gap: 1rem; background: rgba(255,255,255,.8); backdrop-filter: blur(20px) saturate(160%); box-shadow: 0 12px 34px rgba(16,24,40,.08); }
.detail-brand { display: flex; align-items: center; gap: .58rem; }.detail-brand h1 { margin: 0; color: var(--ink); font-size: 1.03rem; letter-spacing: -.02em; }
.event-picker { min-width: min(460px,60%); display: flex; align-items: center; gap: .65rem; }.event-picker select { min-width: 0; min-height: 44px; flex: 1; border: 1px solid var(--line); border-radius: 12px; padding: 0 .75rem; background: #fff; color: var(--ink); }
.hero-card { position: relative; min-height: 300px; padding: clamp(1.3rem,4vw,2.5rem) clamp(1.3rem,5vw,3.5rem); display: grid; grid-template-columns: 104px minmax(0,1fr); align-content: center; column-gap: 1.5rem; overflow: hidden; background: #101828; color: #fff; box-shadow: 0 22px 54px rgba(16,24,40,.16); }.hero-card::before { content: ''; position: absolute; inset: 0 auto 0 0; width: 11px; background: linear-gradient(var(--brand) 0 54%,var(--finish) 54% 77%,var(--coral) 77%); }
.hero-logo { grid-row: 1 / span 4; align-self: center; width: 104px; height: 104px; border: 1px solid rgba(255,255,255,.16); border-radius: 24px; display: grid; place-items: center; background: rgba(255,255,255,.08); color: var(--finish); overflow: hidden; }.hero-logo img { width: 100%; height: 100%; object-fit: cover; }
.hero-card h2 { margin: 0; color: #fff; font-size: clamp(1.8rem,4vw,3.15rem); line-height: 1.08; letter-spacing: -.045em; }.hero-meta { margin-top: .85rem; display: flex; flex-wrap: wrap; gap: .55rem 1rem; color: rgba(255,255,255,.68); }.hero-meta span { display: inline-flex; align-items: center; gap: .35rem; }
.hero-actions { margin-top: 1.35rem; display: flex; flex-wrap: wrap; gap: .65rem; }.hero-actions button { min-height: 46px; border-radius: 12px; padding: 0 1rem; font-weight: 730; transition: transform var(--duration-press) var(--ease-out), background var(--duration-fast) ease, border-color var(--duration-fast) ease; }.participation-btn { border: 1px solid rgba(255,255,255,.3); background: rgba(255,255,255,.08); color: #fff; }.participation-btn.confirmed { border-color: rgba(184,242,56,.5); color: var(--finish); }.signup-btn { border: 0; background: var(--brand); color: #fff; box-shadow: 0 9px 22px rgba(33,102,243,.25); }.signup-btn:hover:not(:disabled) { background: #3477ff; }
.hero-card .signup-warning { grid-column: 2; border: 1px solid rgba(255,184,178,.3); border-radius: 12px; background: rgba(255,90,79,.12); color: #ffd6d2; }.hero-card .signup-warning strong { color: #fff; }
.info-grid { gap: 1rem; }.panel { padding: 1.15rem; }.panel h3,.public-regulation h3 { display: flex; align-items: center; gap: .5rem; color: var(--ink); }.panel h3 svg,.public-regulation h3 svg { color: var(--brand); }.field-grid { padding: .85rem 0; border-top: 1px solid var(--line-soft); grid-template-columns: 105px minmax(0,1fr); }.field-grid .label { color: var(--text-muted); }.field-grid .value { align-self: center; padding: 0; border: 0; border-radius: 0; background: transparent; color: var(--ink); font-weight: 650; }
.public-regulation { padding: 1rem 1.15rem; }.regulation-preview-btn { min-height: 42px; border: 0; border-radius: 11px; background: var(--brand); color: #fff; font-weight: 700; }
.section-title { color: var(--ink); font-size: 1.35rem; letter-spacing: -.025em; }.contest-card { overflow: hidden; }.contest-head { min-height: 58px; padding: 0 1rem; background: #f8f9fb; color: var(--ink); }.triangle { color: var(--brand); }.contest-row,.cell + .cell { border-color: var(--line-soft); }.cell { background: #fff; }.type-title,.group-name { color: var(--ink); }
.modal-overlay,.draft-confirm-overlay { background: rgba(9,16,29,.52); backdrop-filter: blur(8px); }.signup-modal,.draft-confirm-modal,.signup-list-drawer { border: 1px solid rgba(255,255,255,.82); border-radius: 24px; background: rgba(255,255,255,.98); box-shadow: var(--shadow-material); }.modal-header { background: rgba(255,255,255,.88); backdrop-filter: blur(18px); }.step-circle.active,.step-line.active { background: var(--brand); }.step-circle.completed { background: var(--success); }.next-btn,.draft-confirm-btn.primary { background: var(--brand); color: #fff; }.prev-btn,.draft-confirm-btn.secondary { border-color: var(--line); background: #fff; color: var(--text-secondary); }

@media (max-width: 760px) { .detail-page { padding: .5rem; padding-top: 4.3rem; }.back-up { position: fixed; }.layout { width: 100%; }.top-card { top: .5rem; }.detail-brand :deep(.brand-symbol) { width: 32px; height: 32px; }.event-picker { min-width: 0; flex: 1; }.hero-card { min-height: 0; grid-template-columns: 1fr; padding: 1.3rem 1rem 1.15rem 1.35rem; }.hero-logo { grid-row: auto; width: 70px; height: 70px; margin-bottom: 1rem; border-radius: 18px; }.hero-card h2,.hero-meta,.hero-actions,.hero-card .signup-warning { grid-column: 1; }.hero-actions { display: grid; grid-template-columns: 1fr; }.hero-actions button { width: 100%; }.hero-card .signup-warning { margin-top: .65rem; }.info-grid { grid-template-columns: 1fr; }.signup-modal { border-radius: 22px 22px 0 0; } }
@media (prefers-reduced-motion: reduce) {
  .back-up,.hero-actions button { transition: none; }
  .triangle { transition: none; }
  .signup-btn:hover, .participation-btn:hover, .nav-btn:hover { transform: none; box-shadow: none; }
  .signup-modal-motion-enter-active, .signup-modal-motion-leave-active,
  .signup-modal-motion-enter-active .signup-modal, .signup-modal-motion-leave-active .signup-modal,
  .signup-step-enter-active, .signup-step-leave-active,
  .signup-drawer-enter-active, .signup-drawer-leave-active,
  .signup-drawer-enter-active .signup-list-drawer, .signup-drawer-leave-active .signup-list-drawer { transition: opacity 120ms var(--ease-out); }
  .signup-modal-motion-enter-from .signup-modal, .signup-modal-motion-leave-to .signup-modal,
  .signup-step-enter-from, .signup-step-leave-to,
  .signup-drawer-enter-from .signup-list-drawer, .signup-drawer-leave-to .signup-list-drawer { transform: none; }
  .complete-icon { animation: completion-mark-reduced var(--duration-base) var(--ease-out) both; }
}
@keyframes completion-mark-reduced { from { opacity: 0; } to { opacity: 1; } }
.event-load-feedback { padding: 1rem; color: var(--text-secondary); }
.event-load-feedback p { margin: 0 0 .75rem; }
.event-load-feedback button { min-height: 42px; padding: .6rem 1rem; border: 1px solid var(--line); border-radius: 10px; background: #fff; color: var(--brand); cursor: pointer; }
.event-load-feedback button:focus-visible { outline: 3px solid var(--focus-ring); outline-offset: 3px; }
/* Keep fullscreen workflow actions above the fixed assistant launcher. */
.signup-modal.fullscreen .modal-footer { padding-bottom: calc(80px + env(safe-area-inset-bottom, 0px)); }

.mobile-signup-modal-title,
.mobile-signup-stage,
.mobile-signup-actions,
.mobile-signup-draft-save,
.delegation-mobile-name {
  display: none;
}

@media (max-width: 768px), (max-height: 500px) and (max-width: 960px) and (pointer: coarse) {
  .signup-modal.signup-step-four.fullscreen {
    width: 100%;
    height: 100dvh;
    max-height: 100dvh;
    border: 0;
    border-radius: 0;
  }

  .signup-modal.signup-step-four .modal-header {
    padding: max(0.25rem, env(safe-area-inset-top, 0px)) 1rem 0.25rem;
  }

  .signup-modal.signup-step-four .close-btn {
    width: 44px;
    height: 44px;
  }

  .signup-step-four .signup-modal-title,
  .signup-step-four .progress-steps,
  .signup-step-four .modal-footer .draft-save-btn {
    display: none;
  }

  .mobile-signup-modal-title {
    display: flex;
    align-items: baseline;
    gap: 0.75rem;
  }

  .mobile-signup-modal-title h2 { margin: 0; }
  .mobile-signup-modal-title span { color: #475569; font-size: 0.8rem; }

  .signup-modal.signup-step-four .mobile-signup-draft-save {
    display: inline-flex;
    min-height: 44px;
    align-items: center;
    padding: 0.35rem 0.65rem;
    white-space: nowrap;
  }

  .signup-modal.signup-step-four .modal-content {
    display: block;
    overflow-y: auto;
    padding: 0.75rem 1rem 1rem;
    background: #f5f7fb;
  }

  .signup-modal.signup-step-four .signup-step-content,
  .signup-modal.signup-step-four .signup-workspace {
    height: auto;
    overflow: visible;
  }

  .signup-modal.signup-step-four .signup-workspace {
    grid-template-columns: minmax(0, 1fr);
    gap: 0.65rem;
  }

  .signup-step-four .delegation-tabs {
    gap: 0.35rem;
  }

  .signup-step-four .delegation-tabs button {
    min-height: 44px;
    flex: 0 0 auto;
    padding: 0.35rem 0.55rem;
    white-space: nowrap;
  }

  .signup-step-four .delegation-full-name { display: none; }
  .signup-step-four .delegation-mobile-name { display: inline; }

  .signup-modal.signup-step-four .athlete-type-tabs {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: 0.25rem;
    border-radius: 12px;
    padding: 0.25rem;
    background: #e9eef7;
  }

  .signup-modal.signup-step-four .type-tab {
    min-height: 44px;
    padding: 0.35rem;
    border-color: transparent;
    background: transparent;
    color: #475569;
  }

  .signup-step-four .type-tab.active {
    border-color: #a5c1fb;
    background: #fff;
    color: #1d4ed8;
  }

  .mobile-signup-stage { display: block; }

  .mobile-signup-stage-heading {
    display: flex;
    min-height: 44px;
    align-items: center;
    justify-content: space-between;
    gap: 0.5rem;
  }

  .mobile-signup-stage h3 { margin: 0; font-size: 1.15rem; }
  .mobile-signup-stage p { margin: 0; color: #475569; overflow-wrap: anywhere; }
  .mobile-signup-stage small { white-space: nowrap; }

  .mobile-signup-stage button {
    min-height: 44px;
    flex-shrink: 0;
    border: 0;
    border-radius: 8px;
    padding: 0.25rem 0.4rem;
    background: transparent;
    color: #1d4ed8;
    font: inherit;
    font-weight: 700;
    cursor: pointer;
  }

  .signup-modal.signup-step-four .athlete-pool,
  .signup-modal.signup-step-four .signup-builder,
  .signup-modal.signup-step-four .draft-panel,
  .signup-modal.signup-step-four .project-choice-panel {
    height: auto;
    max-height: none;
    overflow: visible;
    border: 0;
    padding: 0;
    background: transparent;
  }

  .signup-modal.signup-step-four .signup-builder,
  .signup-modal.signup-step-four .draft-panel {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: auto;
  }

  .signup-step-four .athlete-pool-list { overflow: visible; }
  .signup-modal.signup-step-four .pool-tools { grid-template-columns: minmax(0, 1fr) 5.5rem; }

  .signup-modal.signup-step-four .pool-tools input,
  .signup-modal.signup-step-four .pool-tools select,
  .signup-modal.signup-step-four .project-config-group .athlete-select,
  .signup-modal.signup-step-four .draft-name-input {
    min-width: 0;
    height: 44px;
    font-size: 16px;
  }

  .signup-modal.signup-step-four [data-mobile-stage="athletes"] .signup-builder,
  .signup-modal.signup-step-four [data-mobile-stage]:not([data-mobile-stage="athletes"]) :is(.athlete-pool, .delegation-tabs, .athlete-type-tabs),
  .signup-modal.signup-step-four [data-mobile-stage]:not([data-mobile-stage="levels"]) :is(.project-config-list, .draft-name-input),
  .signup-modal.signup-step-four [data-mobile-stage="levels"] .project-choice-panel,
  .signup-modal.signup-step-four .signup-builder > .signup-item-list,
  .signup-modal.signup-step-four .draft-members,
  .signup-modal.signup-step-four .project-choice-title,
  .signup-modal.signup-step-four .draft-panel > .action-btn.green,
  .signup-modal.signup-step-four .signup-list-drawer-trigger {
    display: none;
  }

  .signup-modal.signup-step-four .project-choice-list,
  .signup-modal.signup-step-four .level-radio-list {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
  }

  .signup-modal.signup-step-four .project-choice-option,
  .signup-modal.signup-step-four .level-radio-option {
    min-height: 48px;
    align-items: center;
    padding: 0.55rem 0.65rem;
    border-radius: 8px;
    font-size: 0.94rem;
  }

  .signup-step-four .project-choice-copy { overflow-wrap: anywhere; }
  .signup-step-four .project-choice-copy strong { font-size: 0.94rem; }

  .signup-modal.signup-step-four .project-config-head {
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: start;
  }

  .signup-modal.signup-step-four .project-config-main {
    align-items: flex-start;
    flex-wrap: nowrap;
    flex-direction: column;
  }

  .signup-modal.signup-step-four .project-config-main > strong {
    font-size: 1rem;
    white-space: normal;
    overflow-wrap: anywhere;
  }

  .signup-modal.signup-step-four .project-config-group { width: 100%; margin-left: 0; }
  .signup-modal.signup-step-four .project-config-group .athlete-select { width: 100%; }

  .signup-modal.signup-step-four .project-config-head button,
  .signup-step-four .unavailable-toggle,
  .signup-step-four .signup-list-drawer-close,
  .signup-step-four .signup-list-drawer-body .action-btn {
    min-height: 44px;
  }

  .signup-step-four .unavailable-row { grid-template-columns: minmax(0, 1fr); gap: 0.25rem; }

  .signup-step-four .signup-list-drawer {
    max-height: 80dvh;
    border-radius: 18px 18px 0 0;
    padding-bottom: env(safe-area-inset-bottom, 0px);
  }

  .signup-step-four .signup-list-drawer-close { width: 44px; }

  .signup-modal.signup-step-four .modal-footer {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 0.4rem;
    padding: 0.55rem 1rem max(0.55rem, env(safe-area-inset-bottom, 0px));
    background: #fff;
  }

  .signup-modal.signup-step-four .modal-footer .spacer { display: none; }
  .signup-modal.signup-step-four .draft-save-status { grid-column: 1 / -1; order: 1; }
  .signup-modal.signup-step-four .modal-footer .nav-btn { min-height: 44px; padding: 0.35rem 0.25rem; }
  .signup-modal.signup-step-four .modal-footer .next-btn { background: #eef4ff; color: #1d4ed8; }

  .mobile-signup-actions {
    grid-column: 1 / -1;
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    gap: 0.5rem;
  }

  .mobile-signup-actions button {
    min-height: 46px;
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 0.35rem;
    padding: 0.4rem 0.65rem;
    border: 1px solid transparent;
    border-radius: 10px;
    font: inherit;
    font-weight: 700;
    cursor: pointer;
  }

  .mobile-signup-actions .mobile-signup-list { border-color: #c9daf8; background: #fff; color: #1d4ed8; }
  .mobile-signup-primary { background: var(--brand); color: #fff; }
  .mobile-signup-primary:disabled { background: #e5eaf2; color: #53647b; cursor: default; }

  .mobile-signup-project-count {
    min-width: 1.4rem;
    padding: 0.05rem 0.3rem;
    border-radius: 999px;
    background: rgba(255, 255, 255, 0.2);
    font-size: 0.8rem;
  }

  .mobile-signup-stage :focus-visible,
  .mobile-signup-actions :focus-visible {
    outline: 3px solid var(--focus-ring, #2563eb);
    outline-offset: 2px;
  }
}
</style>
