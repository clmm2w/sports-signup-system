<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Building2, Plus } from '@lucide/vue'
import CountryCombobox from '../../components/CountryCombobox.vue'
import RegionPicker from '../../components/RegionPicker.vue'
import SignupDetailModal from '../../components/SignupDetailModal.vue'
import { useAuth } from '../../composables/useAuth'
import { useBadgeExport } from '../../composables/useBadgeExport'
import { canExportSignupRoster, useSignupRosterExport } from '../../composables/useSignupRosterExport'
import { useToast } from '../../composables/useToast'
import { getRegistrationHomePath } from '../../utils/authNavigation'
import { formatSignupFullInfo } from '../../utils/signupFullInfo'
import { athleteApi, coachApi, signupApi, eventApi, unitJoinRequestApi, signupIntentionApi, eventUnitParticipationApi, fileApi, unitApi } from '../../utils/api'
import { parseUserAthleteImportWorkbook } from '../../utils/athleteImport'
import { getIdCardBirthdate, getIdCardError, getIdCardGender, normalizeIdCard } from '../../utils/idCard'
import {
  IDENTITY_TYPES,
  getFixedIssuingCountry,
  getIdentityDocumentError,
  identityTypeOptions,
  inferIdentityType,
  isMainlandIdentity,
  normalizeIdentityNumber,
} from '../../utils/identityDocument'
import { loadXlsx } from '../../utils/xlsxLoader'
import { getThumbnailUrl } from '../../utils/imageUrl'
import athleteTemplateUrl from '../../assets/files/运动员批量导入模板.xlsx?url'

const route = useRoute()
const router = useRouter()
const { currentUser, updateUnit, clearLocalUnit } = useAuth()
const { exportBadges } = useBadgeExport()
const { isExportingRoster, rosterExportProgressLabel, exportSignupRoster } = useSignupRosterExport()
const { showToast } = useToast()

const activeTab = ref('athlete')
const showUnitModal = ref(false)
const showAthleteModal = ref(false)
const showTeamModal = ref(false)
const showJoinAuditModal = ref(false)
const athleteMode = ref('add')
const teamMode = ref('add')
const athleteImportInput = ref(null)
const unitLogoInput = ref(null)
const athletePhotoInput = ref(null)
const teamPhotoInput = ref(null)

const unitForm = reactive({
  name: '',
  contactPerson: '',
  contactPhone: '',
  type: '个人',
  area: '',
  address: '',
  logoUrl: '',
})

const athleteForm = reactive({
  id: '',
  name: '',
  identityType: IDENTITY_TYPES.MAINLAND_ID_CARD,
  issuingCountry: 'CN',
  gender: '男',
  birthDate: '',
  idNumber: '',
  phone: '',
  photoUrl: '',
})

const teamForm = reactive({
  id: '',
  name: '',
  role: '教练',
  phone: '',
  idNumber: '',
  photoUrl: '',
})

const joinAuditForm = reactive({
  requestId: null,
  matchedAthleteId: null,
  matchedAthleteName: '',
  name: '',
  gender: '男',
  birthdate: '',
  idCard: '',
  phone: '',
})

const athleteFilter = reactive({ gender: '', keyword: '' })
const teamFilter = reactive({ role: '', keyword: '' })
const participationFilter = reactive({
  signupState: 'notEnded',
  keyword: ''
})

const loading = ref(false)
const athletes = ref([])
const teamMembers = ref([])
const signupList = ref([])
const joinRequests = ref([])
const signupIntentions = ref([])
const participationEvents = ref([])

const showDetailModal = ref(false)
const currentSignup = ref(null)
const detailData = ref({ coaches: [], athletes: [] })
const detailLoading = ref(false)
let detailRequestVersion = 0
const showTodoModal = ref(false)

const unit = computed(() => currentUser.value?.unit || null)
const isUnitAdmin = computed(() => {
  const user = currentUser.value
  return user?.role === 'user' && user?.unitId && (user.userType === 'unit_admin' || !user.userType)
})
const joinAuditMatchesExisting = computed(() => Boolean(joinAuditForm.matchedAthleteId))

const validTabs = ['athlete', 'team', 'signup', 'participation', 'joinAudit', 'intentionAudit']

async function ensureCurrentUnitValid() {
  const unitId = currentUser.value?.unitId || currentUser.value?.unit?.id
  if (!unitId) {
    clearLocalUnit()
    router.replace('/profile')
    return false
  }

  try {
    const response = await unitApi.getDetail(unitId)
    if (!response.data?.id) {
      clearLocalUnit()
      showToast('该单位已被删除，请重新申请或绑定单位', 'warning')
      router.replace('/profile')
      return false
    }
    currentUser.value = {
      ...currentUser.value,
      unitId: response.data.id,
      unit: response.data,
      userType: 'unit_admin',
    }
    localStorage.setItem('boyue_auth_user', JSON.stringify(currentUser.value))
    return true
  } catch (error) {
    console.error('校验单位状态失败:', error)
    clearLocalUnit()
    showToast('单位状态已失效，请重新申请或绑定单位', 'warning')
    router.replace('/profile')
    return false
  }
}

function getTodayKey() {
  return new Date().toISOString().slice(0, 10)
}

function getTodoDismissKey() {
  const userId = currentUser.value?.id || currentUser.value?.username || 'guest'
  return `unit_todo_popup_dismissed:${userId}:${getTodayKey()}`
}

function isTodoPopupDismissedToday() {
  return localStorage.getItem(getTodoDismissKey()) === '1'
}

function dismissTodoPopup() {
  localStorage.setItem(getTodoDismissKey(), '1')
  showTodoModal.value = false
}

function getTabTodoCount(tab) {
  switch (tab) {
    case 'athlete':
      return athletes.value.length === 0 ? 1 : 0
    case 'team':
      return teamMembers.value.length === 0 ? 1 : 0
    case 'signup':
      return signupList.value.filter(item => item.status === 'draft' || item.status === 'rejected' || item.status === 'withdrawn').length
    case 'participation':
      return participationEvents.value.filter(item => getParticipationFormalSignupState(item) === 'incomplete').length
    case 'joinAudit':
      return isUnitAdmin.value ? joinRequests.value.length : 0
    case 'intentionAudit':
      return isUnitAdmin.value ? signupIntentions.value.filter(item => item.status === 'pending').length : 0
    default:
      return 0
  }
}

const unitTodoItems = computed(() => {
  const items = [
    { tab: 'athlete', label: '未添加运动员', count: getTabTodoCount('athlete') },
    { tab: 'team', label: '未添加团队成员', count: getTabTodoCount('team') },
    { tab: 'signup', label: '报名需继续处理', count: getTabTodoCount('signup'), unit: '条' },
    { tab: 'participation', label: '已确认未报名', count: getTabTodoCount('participation'), unit: '场' },
    { tab: 'joinAudit', label: '加入单位申请待审核', count: getTabTodoCount('joinAudit'), unit: '条' },
    { tab: 'intentionAudit', label: '资格/意向待审核', count: getTabTodoCount('intentionAudit'), unit: '条' }
  ]
  return items.filter(item => item.count > 0)
})

const unitTodoSummary = computed(() => {
  const total = unitTodoItems.value.reduce((sum, item) => sum + item.count, 0)
  return {
    total,
    firstTab: unitTodoItems.value[0]?.tab || '',
    labels: unitTodoItems.value.map(item => {
      if (!item.unit) return item.label
      return `${item.label} ${item.count} ${item.unit}`
    })
  }
})

function goFirstTodo() {
  if (unitTodoSummary.value.firstTab) {
    activeTab.value = unitTodoSummary.value.firstTab
  }
  dismissTodoPopup()
}

function maybeShowTodoModal() {
  if (!isUnitAdmin.value) return
  if (unitTodoSummary.value.total <= 0) return
  if (isTodoPopupDismissedToday()) return
  showTodoModal.value = true
}

// 加载运动员数据
async function loadAthletes() {
  if (!unit.value) return
  
  loading.value = true
  try {
    const response = await athleteApi.getList({ unitId: unit.value.id })
    athletes.value = response.data.map(item => ({
      id: item.id,
      name: item.name,
      gender: item.gender,
      birthDate: item.birthdate ? item.birthdate.split('T')[0] : '',
      identityType: item.identityType || inferIdentityType(item.idCard),
      issuingCountry: item.issuingCountry || '',
      idNumber: item.idCard,
      phone: item.phone || '',
      photoUrl: item.photoUrl || ''
    }))
  } catch (error) {
    console.error('加载运动员数据失败:', error)
    showToast('加载运动员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

// 加载团队成员数据
async function loadTeamMembers() {
  if (!unit.value) return
  
  loading.value = true
  try {
    const response = await coachApi.getList({ unitId: unit.value.id })
    teamMembers.value = response.data.map(item => ({
      id: item.id,
      name: item.name,
      role: item.role || '教练',
      phone: item.phone || '',
      idNumber: item.idNumber || '',
      photoUrl: item.photoUrl || ''
    }))
  } catch (error) {
    console.error('加载团队成员数据失败:', error)
    showToast('加载团队成员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadSignupInfo() {
  if (!unit.value) return
  
  loading.value = true
  try {
    const [signupRes, eventRes] = await Promise.all([
      signupApi.getByUnitId(unit.value.id),
      eventApi.getList()
    ])
    
    const signups = signupRes.data || []
    const events = eventRes.data || []
    
    const eventMap = new Map()
    events.forEach(e => eventMap.set(e.id, e))
    
    signupList.value = signups.map(s => ({
      id: s.id,
      eventId: s.eventId,
      eventName: eventMap.get(s.eventId)?.name || '未知赛事',
      status: s.status,
      rejectReason: s.rejectReason || '',
      createdAt: s.createdAt ? new Date(s.createdAt).toLocaleString('zh-CN') : ''
    }))
  } catch (error) {
    console.error('加载报名信息失败:', error)
    showToast('加载报名信息失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadJoinRequests() {
  if (!unit.value || !isUnitAdmin.value) return

  loading.value = true
  try {
    const response = await unitJoinRequestApi.getByUnit(unit.value.id, { status: 'pending' })
    joinRequests.value = response.data || []
  } catch (error) {
    console.error('加载加入申请失败:', error)
    showToast(error.message || '加载加入申请失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadSignupIntentions() {
  if (!unit.value || !isUnitAdmin.value) return

  loading.value = true
  try {
    const response = await signupIntentionApi.getByUnit(unit.value.id)
    signupIntentions.value = response.data || []
  } catch (error) {
    console.error('加载报名意向失败:', error)
    showToast(error.message || '加载报名意向失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadParticipationEvents() {
  if (!unit.value || !isUnitAdmin.value) return

  loading.value = true
  try {
    const [eventRes, participationRes, signupRes] = await Promise.all([
      eventApi.getList(),
      eventUnitParticipationApi.getMyUnit(),
      signupApi.getByUnitId(unit.value.id)
    ])
    const eventMap = new Map((eventRes.data || []).map(event => [Number(event.id), event]))
    const signupMap = new Map()
    ;(signupRes.data || []).forEach(signup => {
      const eventId = Number(signup.eventId)
      const existing = signupMap.get(eventId)
      if (!existing || Number(signup.id) > Number(existing.id)) {
        signupMap.set(eventId, signup)
      }
    })
    participationEvents.value = (participationRes.data || [])
      .filter(item => item.status === 'confirmed')
      .map(participation => {
        const event = eventMap.get(Number(participation.eventId)) || {}
        const signup = signupMap.get(Number(participation.eventId)) || null
        return {
          ...event,
          id: participation.eventId,
          name: event.name || participation.eventName || '未知赛事',
          participation,
          participationStatus: participation.status,
          signup
        }
      })
  } catch (error) {
    console.error('加载已确认赛事失败:', error)
    showToast(error.message || '加载已确认赛事失败', 'error')
  } finally {
    loading.value = false
  }
}

async function cancelParticipation(item) {
  if (!item?.participation?.id) return
  if (!window.confirm(`确定取消参加「${item.name}」吗？`)) return
  try {
    await eventUnitParticipationApi.cancel(item.participation.id)
    showToast('已取消参赛', 'success')
    await loadParticipationEvents()
  } catch (error) {
    showToast(error.message || '取消参赛失败', 'error')
  }
}

function getSignupStatusLabel(status) {
  switch (status) {
    case 'draft': return '未完成报名'
    case 'approved': return '已通过'
    case 'rejected': return '已驳回'
    case 'withdrawn': return '已撤回'
    default: return '待审核'
  }
}

function getSignupStatusTag(status) {
  if (status === 'approved') return 'green'
  if (status === 'rejected') return 'red'
  if (status === 'draft' || status === 'withdrawn') return 'orange'
  return 'blue'
}

function getIntentionStatusLabel(status) {
  switch (status) {
    case 'approved': return '已通过'
    case 'rejected': return '已驳回'
    case 'cancelled': return '已取消'
    default: return '待审核'
  }
}

function getParticipationStatusLabel(status) {
  if (status === 'confirmed') return '已确认参加'
  if (status === 'cancelled') return '已取消'
  return '未确认'
}

function getParticipationSignupState(item) {
  const now = Date.now()
  const start = item.signupStart ? new Date(item.signupStart).getTime() : null
  const end = item.signupEnd ? new Date(item.signupEnd).getTime() : null

  if (Number.isFinite(end) && now > end) return 'ended'
  if (Number.isFinite(start) && now < start) return 'upcoming'
  return 'active'
}

function getParticipationSignupStateLabel(item) {
  const state = getParticipationSignupState(item)
  if (state === 'ended') return '报名已截止'
  if (state === 'upcoming') return '即将开始'
  return '报名中'
}

function getParticipationFormalSignupState(item) {
  if (item.signup?.id) return item.signup.status || 'pending'
  return getParticipationSignupState(item) === 'ended' ? 'missed' : 'incomplete'
}

function getParticipationFormalSignupLabel(item) {
  const state = getParticipationFormalSignupState(item)
  if (state === 'incomplete') return '未完成报名'
  if (state === 'missed') return '未报名已截止'
  return getSignupStatusLabel(state)
}

function getParticipationFormalSignupTag(item) {
  const state = getParticipationFormalSignupState(item)
  if (state === 'approved') return 'green'
  if (state === 'rejected' || state === 'missed') return 'red'
  if (state === 'incomplete' || state === 'draft' || state === 'withdrawn') return 'orange'
  return 'blue'
}

function canCancelParticipation(item) {
  const signupState = getParticipationSignupState(item)
  const formalState = getParticipationFormalSignupState(item)
  return signupState !== 'ended' && !['pending', 'approved'].includes(formalState)
}

function getParticipationCancelHint(item) {
  if (getParticipationSignupState(item) === 'ended') {
    return '报名已截止，请联系赛事管理方取消参赛'
  }
  if (['pending', 'approved'].includes(getParticipationFormalSignupState(item))) {
    return '请先处理待审核或已通过的正式报名'
  }
  return '取消本单位参加该赛事'
}

function canContinueParticipationSignup(item) {
  const state = getParticipationFormalSignupState(item)
  return (state === 'incomplete' || state === 'draft' || state === 'withdrawn') && getParticipationSignupState(item) === 'active'
}

function goParticipationSignup(item) {
  const state = getParticipationFormalSignupState(item)
  router.push(`/events/${item.id}${state === 'withdrawn' ? '?resubmitSignup=1' : ''}`)
}

function goResubmitSignup(item) {
  router.push(`/events/${item.eventId}?resubmitSignup=1`)
}

function formatEventDateTime(value) {
  return value ? new Date(value).toLocaleString('zh-CN') : '-'
}

async function withdrawSignup(item) {
  if (!confirm(`确定要撤回「${item.eventName}」的报名吗？撤回后报名信息会保留，可修改后重新提交。`)) return

  loading.value = true
  try {
    await signupApi.withdraw(parseInt(item.id))
    item.status = 'withdrawn'
    showToast('报名已撤回', 'success')
  } catch (error) {
    console.error('撤回报名失败:', error)
    showToast('撤回失败，请重试', 'error')
  } finally {
    loading.value = false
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
  currentSignup.value = null
  detailData.value = { coaches: [], athletes: [] }
}

async function exportSignupBadges(item) {
  if (!item || item.status !== 'approved') {
    showToast('报名通过后才能导出名牌', 'warning')
    return
  }
  await exportBadges({ eventId: item.eventId, signupIds: [item.id] }, showToast)
}

async function exportCurrentSignupBadges() {
  if (!currentSignup.value) return
  await exportSignupBadges(currentSignup.value)
}

async function exportRoster(item) {
  await exportSignupRoster(item, showToast)
}

async function exportCurrentSignupRoster() {
  if (!currentSignup.value) return
  await exportRoster(currentSignup.value)
}

onMounted(async () => {
  const validUnit = await ensureCurrentUnitValid()
  if (!validUnit) return

  if (unit.value) {
    await Promise.all([
      loadAthletes(),
      loadTeamMembers(),
      loadSignupInfo(),
      loadJoinRequests(),
      loadSignupIntentions(),
      loadParticipationEvents()
    ])
    const tab = typeof route.query.tab === 'string' ? route.query.tab : ''
    if (validTabs.includes(tab) && (isUnitAdmin.value || !['participation', 'joinAudit', 'intentionAudit'].includes(tab))) {
      activeTab.value = tab
    }
    maybeShowTodoModal()
  }
})

function goBack() {
  router.replace(getRegistrationHomePath(currentUser.value))
}

function openUnitModal() {
  if (!unit.value) return
  unitForm.name = unit.value.name || ''
  unitForm.contactPerson = unit.value.contactPerson || ''
  unitForm.contactPhone = unit.value.contactPhone || ''
  unitForm.type = unit.value.type || '个人'
  unitForm.area = unit.value.area || ''
  unitForm.address = unit.value.address || ''
  unitForm.logoUrl = unit.value.logoUrl || ''
  showUnitModal.value = true
}

async function saveUnit() {
  if (!unitForm.name.trim() || !unitForm.contactPerson.trim() || !unitForm.contactPhone.trim() || !unitForm.area.trim()) {
    showToast('请完整填写单位信息（含所属地区）', 'error')
    return
  }

  try {
    const result = await updateUnit({
      name: unitForm.name.trim(),
      contactPerson: unitForm.contactPerson.trim(),
      contactPhone: unitForm.contactPhone.trim(),
      type: unitForm.type,
      area: unitForm.area.trim(),
      address: unitForm.address.trim(),
      logoUrl: unitForm.logoUrl,
    })
    
    if (result.ok) {
      showUnitModal.value = false
      showToast('单位信息已更新', 'success')
    } else {
      showToast(result.message, 'error')
    }
  } catch (error) {
    console.error('保存单位信息失败:', error)
    showToast('保存单位信息失败，请重试', 'error')
  }
}

function openUnitLogoUpload() {
  unitLogoInput.value?.click()
}

async function handleUnitLogoChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  const formData = new FormData()
  formData.append('file', file)
  formData.append('scope', 'units')

  try {
    const response = await fileApi.uploadImage(formData)
    unitForm.logoUrl = response.data.url
    showToast('单位头像上传成功', 'success')
  } catch (error) {
    console.error('单位头像上传失败:', error)
    showToast(error.message || '单位头像上传失败', 'error')
  } finally {
    event.target.value = ''
  }
}

const filteredAthletes = computed(() => {
  return athletes.value.filter((item) => {
    const genderMatch = !athleteFilter.gender || item.gender === athleteFilter.gender
    const keyword = athleteFilter.keyword.trim()
    const keywordMatch = !keyword || item.name.includes(keyword) || item.idNumber.includes(keyword)
    return genderMatch && keywordMatch
  })
})

const filteredTeam = computed(() => {
  return teamMembers.value.filter((item) => {
    const roleMatch = !teamFilter.role || item.role === teamFilter.role
    const keyword = teamFilter.keyword.trim()
    const keywordMatch = !keyword || item.name.includes(keyword) || item.phone.includes(keyword)
    return roleMatch && keywordMatch
  })
})

const filteredParticipationEvents = computed(() => {
  const keyword = participationFilter.keyword.trim().toLowerCase()
  return participationEvents.value.filter((item) => {
    const signupState = getParticipationSignupState(item)
    const stateMatch = participationFilter.signupState === 'all'
      || (participationFilter.signupState === 'notEnded' && signupState !== 'ended')
      || signupState === participationFilter.signupState
    const keywordText = `${item.name || ''} ${item.location || ''}`.toLowerCase()
    const keywordMatch = !keyword || keywordText.includes(keyword)
    return stateMatch && keywordMatch
  })
})

function resetAthleteFilter() {
  athleteFilter.gender = ''
  athleteFilter.keyword = ''
}

function resetTeamFilter() {
  teamFilter.role = ''
  teamFilter.keyword = ''
}

function resetParticipationFilter() {
  participationFilter.signupState = 'notEnded'
  participationFilter.keyword = ''
}

function openAthleteModal(mode, item = null) {
  athleteMode.value = mode

  if (mode === 'edit' && item) {
    const identityType = item.identityType || inferIdentityType(item.idNumber)
    const idNumber = normalizeIdentityNumber(identityType, item.idNumber)
    athleteForm.id = item.id
    athleteForm.name = item.name
    athleteForm.identityType = identityType
    athleteForm.issuingCountry = item.issuingCountry || getFixedIssuingCountry(identityType)
    athleteForm.gender = getIdCardGender(idNumber) || item.gender
    athleteForm.birthDate = getIdCardBirthdate(idNumber) || item.birthDate
    athleteForm.idNumber = idNumber
    athleteForm.phone = item.phone || ''
    athleteForm.photoUrl = item.photoUrl || ''
  } else {
    athleteForm.id = ''
    athleteForm.name = ''
    athleteForm.identityType = IDENTITY_TYPES.MAINLAND_ID_CARD
    athleteForm.issuingCountry = 'CN'
    athleteForm.gender = '男'
    athleteForm.birthDate = ''
    athleteForm.idNumber = ''
    athleteForm.phone = ''
    athleteForm.photoUrl = ''
  }

  showAthleteModal.value = true
}

const athleteBirthDateHint = computed(() => {
  const idNumber = normalizeIdentityNumber(athleteForm.identityType, athleteForm.idNumber)
  if (!idNumber) return isMainlandIdentity(athleteForm.identityType)
    ? '填写大陆身份证后自动识别出生日期'
    : '该证件不包含可读取的出生日期，请手动填写'
  const idCardError = getIdentityDocumentError(athleteForm.identityType, athleteForm.issuingCountry, idNumber)
  if (idCardError) return idCardError
  const idBirthdate = isMainlandIdentity(athleteForm.identityType) ? getIdCardBirthdate(idNumber) : ''
  if (idBirthdate) return '根据身份证自动识别'
  if (athleteForm.birthDate) return `已填写：${athleteForm.birthDate}`
  return '该证件号无法自动识别出生日期，请手动填写'
})
const athleteIdentityAutoDetected = computed(() => isMainlandIdentity(athleteForm.identityType) && Boolean(getIdCardGender(athleteForm.idNumber)))
const athleteIdNumberPlaceholder = computed(() => athleteForm.identityType === IDENTITY_TYPES.PASSPORT
  ? '请输入护照号码'
  : '请输入所选类型的证件号码')

function handleAthleteIdentityTypeChange() {
  athleteForm.idNumber = ''
  athleteForm.issuingCountry = getFixedIssuingCountry(athleteForm.identityType)
  athleteForm.gender = ''
  athleteForm.birthDate = ''
}

function syncAthleteIdNumber(value) {
  const idNumber = normalizeIdentityNumber(athleteForm.identityType, value)
  athleteForm.idNumber = idNumber
  if (!isMainlandIdentity(athleteForm.identityType)) return
  const idBirthdate = getIdCardBirthdate(idNumber)
  const idGender = getIdCardGender(idNumber)
  if (idGender) {
    athleteForm.birthDate = idBirthdate
    athleteForm.gender = idGender
  }
}

function handleAthleteIdNumberInput(event) {
  syncAthleteIdNumber(event.target.value)
}

function normalizeGender(value) {
  const raw = String(value || '').trim()
  if (!raw) return '男'
  if (['男', 'male', 'Male', 'M', 'm'].includes(raw)) return '男'
  if (['女', 'female', 'Female', 'F', 'f'].includes(raw)) return '女'
  return ''
}

function openAthleteImport() {
  athleteImportInput.value?.click()
}

function exportAthleteTemplate() {
  const link = document.createElement('a')
  link.href = athleteTemplateUrl
  link.setAttribute('download', '运动员批量导入模板.xlsx')
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)

  showToast('模板已导出', 'success')
}

async function handleAthleteImportChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  try {
    const buffer = await file.arrayBuffer()
    const XLSX = await loadXlsx()
    const workbook = XLSX.read(buffer, { type: 'array' })
    const { errors, records } = parseUserAthleteImportWorkbook(XLSX, workbook, {
      unitId: unit.value?.id,
      normalizeGender,
    })

    if (errors.length) {
      showToast(`导入失败：${errors[0]}`, 'error')
      return
    }

    loading.value = true
    try {
      await athleteApi.batchCreate(records)
      await loadAthletes()
      showToast(`导入完成：共${records.length}条数据。仅创建运动员档案，运动员可在小程序注册后申请认领。`, 'success')
    } catch (apiError) {
      console.error('批量导入失败:', apiError)
      showToast(`导入失败：${apiError?.message || '保存到数据库时出错'}`, 'error')
    } finally {
      loading.value = false
    }
  } catch (error) {
    console.error('导入失败:', error)
    showToast('导入失败：文件解析异常，请检查文件格式', 'error')
  } finally {
    event.target.value = ''
  }
}

async function saveAthlete() {
  if (!athleteForm.name.trim() || !athleteForm.idNumber.trim()) {
    showToast('请完整填写必填项后再提交', 'error')
    return
  }
  const idNumber = normalizeIdentityNumber(athleteForm.identityType, athleteForm.idNumber)
  const idCardError = getIdentityDocumentError(athleteForm.identityType, athleteForm.issuingCountry, idNumber)
  if (idCardError) {
    showToast(idCardError, 'error')
    return
  }
  const idBirthdate = isMainlandIdentity(athleteForm.identityType) ? getIdCardBirthdate(idNumber) : ''
  const birthdate = idBirthdate || athleteForm.birthDate
  if (idBirthdate && athleteForm.birthDate && athleteForm.birthDate !== idBirthdate) {
    showToast('出生日期与证件号不一致', 'error')
    return
  }
  if (!birthdate) {
    showToast('请填写出生日期', 'error')
    return
  }
  if (!athleteForm.gender) {
    showToast('请选择性别', 'error')
    return
  }
  athleteForm.birthDate = birthdate

  if (!unit.value) {
    showToast('请先绑定单位', 'error')
    return
  }

  loading.value = true
  try {
    const athleteData = {
      unitId: unit.value.id,
      name: athleteForm.name.trim(),
      identityType: athleteForm.identityType,
      issuingCountry: athleteForm.issuingCountry || getFixedIssuingCountry(athleteForm.identityType),
      idCard: idNumber,
      gender: athleteForm.gender,
      birthdate,
      phone: athleteForm.phone || '',
      photoUrl: athleteForm.photoUrl || ''
    }

    if (athleteMode.value === 'add') {
      await athleteApi.create(athleteData)
    } else {
      await athleteApi.update({ ...athleteData, id: athleteForm.id })
    }

    showAthleteModal.value = false
    await loadAthletes()
    showToast(athleteMode.value === 'add'
      ? '运动员档案已创建；不会自动创建登录账号，运动员可在小程序注册后申请认领。'
      : '运动员信息已更新', 'success')
  } catch (error) {
    console.error('保存运动员数据失败:', error)
    showToast(error?.message || '保存运动员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

async function removeAthlete(id) {
  if (!confirm('确定要处理该运动员吗？无关联记录的误录档案会删除；有报名或认领记录的档案将移出单位并保留历史。')) return
  loading.value = true
  try {
    await athleteApi.delete(id)
    await loadAthletes()
    showToast('处理完成：档案已删除或移出单位，历史记录已保留', 'success')
  } catch (error) {
    console.error('删除运动员数据失败:', error)
    showToast('删除运动员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

function openTeamModal(mode, item = null) {
  teamMode.value = mode

  if (mode === 'edit' && item) {
    teamForm.id = item.id
    teamForm.name = item.name
    teamForm.role = item.role
    teamForm.phone = item.phone
    teamForm.idNumber = item.idNumber || ''
    teamForm.photoUrl = item.photoUrl || ''
  } else {
    teamForm.id = ''
    teamForm.name = ''
    teamForm.role = '教练'
    teamForm.phone = ''
    teamForm.idNumber = ''
    teamForm.photoUrl = ''
  }

  showTeamModal.value = true
}

async function saveTeamMember() {
  if (!teamForm.name.trim() || !teamForm.role) {
    showToast('请完整填写成员信息后再提交', 'error')
    return
  }

  if (!unit.value) {
    showToast('请先绑定单位', 'error')
    return
  }

  loading.value = true
  try {
    const memberData = {
      unitId: unit.value.id,
      name: teamForm.name.trim(),
      role: teamForm.role,
      phone: teamForm.phone || '',
      idNumber: teamForm.idNumber || '',
      photoUrl: teamForm.photoUrl || ''
    }

    if (teamMode.value === 'add') {
      await coachApi.create(memberData)
    } else {
      await coachApi.update({ ...memberData, id: teamForm.id })
    }

    showTeamModal.value = false
    await loadTeamMembers()
    showToast(teamMode.value === 'add' ? '成员新增成功' : '成员信息已更新', 'success')
  } catch (error) {
    console.error('保存团队成员数据失败:', error)
    showToast('保存团队成员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

function openAthletePhotoUpload() {
  athletePhotoInput.value?.click()
}

function openTeamPhotoUpload() {
  teamPhotoInput.value?.click()
}

async function uploadImageToForm(event, scope, onSuccess, successMessage) {
  const file = event.target.files?.[0]
  if (!file) return

  const formData = new FormData()
  formData.append('file', file)
  formData.append('scope', scope)

  try {
    const response = await fileApi.uploadImage(formData)
    onSuccess(response.data.url)
    showToast(successMessage, 'success')
  } catch (error) {
    console.error(`${successMessage}失败:`, error)
    showToast(error.message || `${successMessage}失败`, 'error')
  } finally {
    event.target.value = ''
  }
}

function handleAthletePhotoChange(event) {
  uploadImageToForm(event, 'athletes', (url) => {
    athleteForm.photoUrl = url
  }, '运动员头像上传成功')
}

function handleTeamPhotoChange(event) {
  uploadImageToForm(event, 'coaches', (url) => {
    teamForm.photoUrl = url
  }, '成员头像上传成功')
}

async function removeTeamMember(id) {
  loading.value = true
  try {
    await coachApi.delete(id)
    await loadTeamMembers()
    showToast('成员已删除', 'success')
  } catch (error) {
    console.error('删除团队成员数据失败:', error)
    showToast('删除团队成员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

function openJoinAuditModal(item) {
  joinAuditForm.requestId = item.id
  joinAuditForm.matchedAthleteId = item.matchedAthleteId || null
  joinAuditForm.matchedAthleteName = item.matchedAthleteName || ''
  joinAuditForm.name = item.applicantName || ''
  joinAuditForm.gender = item.gender || '男'
  joinAuditForm.birthdate = item.birthdate ? item.birthdate.split('T')[0] : ''
  joinAuditForm.idCard = item.idCard || ''
  joinAuditForm.phone = item.phone || ''
  showJoinAuditModal.value = true
}

async function approveJoinRequest() {
  if (!joinAuditForm.requestId) return

  if (!joinAuditForm.name.trim() || !joinAuditForm.idCard.trim() || !joinAuditForm.gender || !joinAuditForm.birthdate) {
    showToast('请完整确认运动员档案', 'error')
    return
  }
  const idCard = normalizeIdCard(joinAuditForm.idCard)
  const idCardError = getIdCardError(idCard)
  if (idCardError) {
    showToast(idCardError, 'error')
    return
  }
  const payload = {
    status: 'approved',
    createAthlete: !joinAuditMatchesExisting.value,
    name: joinAuditForm.name.trim(),
    gender: joinAuditForm.gender,
    birthdate: joinAuditForm.birthdate,
    idCard,
    phone: joinAuditForm.phone.trim(),
  }

  loading.value = true
  try {
    await unitJoinRequestApi.audit(joinAuditForm.requestId, payload)
    showJoinAuditModal.value = false
    await Promise.all([loadJoinRequests(), loadAthletes()])
    showToast(joinAuditMatchesExisting.value ? '加入申请已通过，已绑定现有运动员档案' : '加入申请已通过，已创建并绑定运动员档案', 'success')
  } catch (error) {
    console.error('审核加入申请失败:', error)
    showToast(error.message || '审核失败', 'error')
  } finally {
    loading.value = false
  }
}

async function rejectJoinRequest(item) {
  const rejectReason = window.prompt(`请输入驳回「${item.applicantName}」加入申请的原因`, '资料不完整')
  if (rejectReason === null) return

  loading.value = true
  try {
    await unitJoinRequestApi.audit(item.id, { status: 'rejected', rejectReason })
    await loadJoinRequests()
    showToast('加入申请已驳回', 'success')
  } catch (error) {
    console.error('驳回加入申请失败:', error)
    showToast(error.message || '驳回失败', 'error')
  } finally {
    loading.value = false
  }
}

async function auditIntention(item, status) {
  const payload = { status }
  if (status === 'rejected') {
    const rejectReason = window.prompt(`请输入驳回「${item.athleteName}」报名意向的原因`, '不符合本单位报名安排')
    if (rejectReason === null) return
    payload.rejectReason = rejectReason
  }

  loading.value = true
  try {
    await signupIntentionApi.audit(item.id, payload)
    await loadSignupIntentions()
    showToast(status === 'approved' ? '报名意向已通过' : '报名意向已驳回', 'success')
  } catch (error) {
    console.error('审核报名意向失败:', error)
    showToast(error.message || '审核失败', 'error')
  } finally {
    loading.value = false
  }
}

</script>

<template>
  <main class="unit-page">
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级"><ArrowLeft :size="20" /></button>

    <section class="container" v-if="unit">
      <header class="summary-card glass">
        <div class="summary-avatar">
          <img v-if="unit.logoUrl" :src="getThumbnailUrl(unit.logoUrl, { width: 240, height: 240 })" alt="" decoding="async" />
          <Building2 v-else :size="30" aria-hidden="true" />
        </div>
        <div class="summary-main">
          <h1>{{ unit.name }}</h1>
          <p>联系人：{{ unit.contactPerson || '-' }} / {{ unit.contactPhone || '-' }}</p>
        </div>
        <button class="summary-edit" type="button" @click="openUnitModal">修改资料</button>
      </header>

      <section class="tab-card glass">
        <button type="button" :class="['tab-btn', { active: activeTab === 'athlete' }]" @click="activeTab = 'athlete'">
          普通运动员
          <span v-if="getTabTodoCount('athlete')" class="tab-badge">{{ getTabTodoCount('athlete') }}</span>
        </button>
        <button type="button" :class="['tab-btn', { active: activeTab === 'team' }]" @click="activeTab = 'team'">
          团队管理
          <span v-if="getTabTodoCount('team')" class="tab-badge">{{ getTabTodoCount('team') }}</span>
        </button>
        <button type="button" :class="['tab-btn', { active: activeTab === 'signup' }]" @click="activeTab = 'signup'">
          报名信息
          <span v-if="getTabTodoCount('signup')" class="tab-badge">{{ getTabTodoCount('signup') }}</span>
        </button>
        <button v-if="isUnitAdmin" type="button" :class="['tab-btn', { active: activeTab === 'participation' }]" @click="activeTab = 'participation'">
          已确认赛事
          <span v-if="getTabTodoCount('participation')" class="tab-badge">{{ getTabTodoCount('participation') }}</span>
        </button>
        <button v-if="isUnitAdmin" type="button" :class="['tab-btn', { active: activeTab === 'joinAudit' }]" @click="activeTab = 'joinAudit'">
          加入单位审核
          <span v-if="getTabTodoCount('joinAudit')" class="tab-badge">{{ getTabTodoCount('joinAudit') }}</span>
        </button>
        <button v-if="isUnitAdmin" type="button" :class="['tab-btn', { active: activeTab === 'intentionAudit' }]" @click="activeTab = 'intentionAudit'">
          资格/意向审核
          <span v-if="getTabTodoCount('intentionAudit')" class="tab-badge">{{ getTabTodoCount('intentionAudit') }}</span>
        </button>
      </section>

      <section class="table-card glass" v-if="activeTab === 'athlete'">
        <div class="table-tools">
          <select v-model="athleteFilter.gender">
            <option value="">请选择性别</option>
            <option value="男">男</option>
            <option value="女">女</option>
          </select>
          <input v-model="athleteFilter.keyword" type="text" placeholder="输入姓名、证件号搜索" />
          <button class="tool-btn" type="button" @click="resetAthleteFilter">重置</button>
          <p>共计{{ filteredAthletes.length }}名运动员</p>
          <button class="add-btn" type="button" @click="openAthleteModal('add')"><Plus :size="17" /> 新增运动员</button>
        </div>

        <table class="data-table">
          <thead>
            <tr>
              <th>姓名</th>
              <th>性别</th>
              <th>出生日期</th>
              <th>证件号</th>
              <th>联系电话</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in filteredAthletes" :key="item.id">
              <td>{{ item.name }}</td>
              <td><span class="tag blue">{{ item.gender }}</span></td>
              <td>{{ item.birthDate }}</td>
              <td>{{ item.idNumber }}</td>
              <td>{{ item.phone || '-' }}</td>
              <td>
                <button class="row-btn edit" type="button" @click="openAthleteModal('edit', item)">编辑</button>
                <button class="row-btn delete" type="button" @click="removeAthlete(item.id)">移出</button>
              </td>
            </tr>
          </tbody>
        </table>
      </section>

      <section class="table-card glass" v-if="activeTab === 'team'">
        <div class="table-tools">
          <select v-model="teamFilter.role">
            <option value="">选择职务类型</option>
            <option value="教练">教练</option>
            <option value="领队">领队</option>
            <option value="工作人员">工作人员</option>
          </select>
          <input v-model="teamFilter.keyword" type="text" placeholder="输入姓名、联系电话搜索" />
          <button class="tool-btn" type="button" @click="resetTeamFilter">重置</button>
          <p>共计{{ filteredTeam.length }}名成员</p>
          <button class="add-btn" type="button" @click="openTeamModal('add')"><Plus :size="17" /> 新增成员</button>
        </div>

        <table class="data-table">
          <thead>
            <tr>
              <th>姓名</th>
              <th>职务</th>
              <th>身份证号</th>
              <th>联系电话</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in filteredTeam" :key="item.id">
              <td>{{ item.name }}</td>
              <td><span class="tag blue">{{ item.role }}</span></td>
              <td>{{ item.idNumber || '-' }}</td>
              <td>{{ item.phone || '-' }}</td>
              <td>
                <button class="row-btn edit" type="button" @click="openTeamModal('edit', item)">编辑</button>
                <button class="row-btn delete" type="button" @click="removeTeamMember(item.id)">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
      </section>

      <section class="table-card glass" v-if="activeTab === 'signup'">
        <div class="table-tools">
          <p>共计{{ signupList.length }}条报名记录</p>
        </div>

        <table class="data-table" v-if="signupList.length > 0">
          <thead>
            <tr>
              <th>赛事名称</th>
              <th>报名状态</th>
              <th>上次驳回原因</th>
              <th>报名时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in signupList" :key="item.id">
              <td>{{ item.eventName }}</td>
              <td>
                <span :class="['tag', getSignupStatusTag(item.status)]">
                  {{ getSignupStatusLabel(item.status) }}
                </span>
              </td>
              <td>{{ item.rejectReason || '-' }}</td>
              <td>{{ item.createdAt }}</td>
              <td>
                <button class="row-btn edit" type="button" @click="viewFullDetail(item)">查看详情</button>
                <button v-if="item.status === 'pending'" class="row-btn edit" type="button" @click="goResubmitSignup(item)">修改报名</button>
                <button v-if="item.status === 'draft'" class="row-btn edit" type="button" @click="goResubmitSignup(item)">继续报名</button>
                <button v-if="item.status === 'rejected' || item.status === 'withdrawn'" class="row-btn edit" type="button" @click="goResubmitSignup(item)">修改后重新提交</button>
                <button v-if="item.status === 'approved'" class="row-btn edit" type="button" @click="goResubmitSignup(item)">修改报名（需重新审核）</button>
                <button v-if="item.status === 'approved'" class="row-btn edit" type="button" @click="exportSignupBadges(item)">导出名牌</button>
                <button v-if="canExportSignupRoster(item)" class="row-btn edit" type="button" :disabled="isExportingRoster(item.id)" @click="exportRoster(item)">
                  {{ isExportingRoster(item.id) ? rosterExportProgressLabel : '导出报名名单' }}
                </button>
                <button v-if="item.status !== 'withdrawn' && item.status !== 'draft'" class="row-btn delete" type="button" @click="withdrawSignup(item)">撤回</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty-tip">暂无报名信息</div>
      </section>

      <section class="table-card glass" v-if="activeTab === 'participation' && isUnitAdmin">
        <div class="table-tools participation-tools">
          <select v-model="participationFilter.signupState">
            <option value="notEnded">未截止报名</option>
            <option value="active">报名中</option>
            <option value="upcoming">即将开始</option>
            <option value="ended">报名已截止</option>
            <option value="all">全部赛事</option>
          </select>
          <input v-model="participationFilter.keyword" type="text" placeholder="输入赛事名称、地点搜索" />
          <button class="tool-btn" type="button" @click="resetParticipationFilter">重置</button>
          <p>已确认 {{ filteredParticipationEvents.length }} / {{ participationEvents.length }} 场</p>
          <button class="tool-btn" type="button" @click="loadParticipationEvents">刷新</button>
        </div>

        <table class="data-table" v-if="filteredParticipationEvents.length > 0">
          <thead>
            <tr>
              <th>赛事名称</th>
              <th>报名阶段</th>
              <th>报名时间</th>
              <th>比赛地点</th>
              <th>确认状态</th>
              <th>正式报名</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in filteredParticipationEvents" :key="item.id">
              <td>{{ item.name }}</td>
              <td>
                <span :class="['tag', getParticipationSignupState(item) === 'ended' ? 'red' : getParticipationSignupState(item) === 'upcoming' ? 'blue' : 'green']">
                  {{ getParticipationSignupStateLabel(item) }}
                </span>
              </td>
              <td>{{ formatEventDateTime(item.signupStart) }} 至 {{ formatEventDateTime(item.signupEnd) }}</td>
              <td>{{ item.location || '-' }}</td>
              <td>
                <span class="tag green">{{ getParticipationStatusLabel(item.participationStatus) }}</span>
              </td>
              <td>
                <span :class="['tag', getParticipationFormalSignupTag(item)]">{{ getParticipationFormalSignupLabel(item) }}</span>
              </td>
              <td>
                <button v-if="canContinueParticipationSignup(item)" class="row-btn edit" type="button" @click="goParticipationSignup(item)">去报名</button>
                <button
                  class="row-btn delete"
                  type="button"
                  :disabled="!canCancelParticipation(item)"
                  :title="getParticipationCancelHint(item)"
                  @click="cancelParticipation(item)"
                >取消参赛</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty-tip">暂无已确认参加的赛事</div>
      </section>

      <section class="table-card glass" v-if="activeTab === 'joinAudit' && isUnitAdmin">
        <div class="table-tools">
          <p>待审核加入申请 {{ joinRequests.length }} 条</p>
          <button class="tool-btn" type="button" @click="loadJoinRequests">刷新</button>
        </div>
        <p class="audit-scope-tip">单位管理员审核运动员本人认领申请；命中已有档案时只建立账号绑定，不会重复建档。</p>

        <table class="data-table" v-if="joinRequests.length > 0">
          <thead>
            <tr>
              <th>申请人</th>
              <th>证件号</th>
              <th>手机号</th>
              <th>档案匹配</th>
              <th>提交时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in joinRequests" :key="item.id">
              <td>{{ item.applicantName }}</td>
              <td>{{ item.idCard }}</td>
              <td>{{ item.phone }}</td>
              <td>
                <span v-if="item.matchedAthleteId" class="status-badge approved">已匹配：{{ item.matchedAthleteName || '现有档案' }}</span>
                <span v-else class="status-badge pending">审核后新建</span>
              </td>
              <td>{{ item.createdAt ? new Date(item.createdAt).toLocaleString('zh-CN') : '-' }}</td>
              <td>
                <button class="row-btn edit" type="button" @click="openJoinAuditModal(item)">通过</button>
                <button class="row-btn delete" type="button" @click="rejectJoinRequest(item)">驳回</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty-tip">暂无待审核加入申请</div>
      </section>

      <section class="table-card glass" v-if="activeTab === 'intentionAudit' && isUnitAdmin">
        <div class="table-tools">
          <p>运动员资格/报名意向 {{ signupIntentions.length }} 条</p>
          <button class="tool-btn" type="button" @click="loadSignupIntentions">刷新</button>
        </div>
        <p class="audit-scope-tip">这里对应单位侧的运动员参赛资格审核；通过后，该运动员才可进入网页端正式报名选择范围。</p>

        <table class="data-table" v-if="signupIntentions.length > 0">
          <thead>
            <tr>
              <th>运动员</th>
              <th>赛事</th>
              <th>代表单位</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in signupIntentions" :key="item.id">
              <td>{{ item.athleteName }}</td>
              <td>{{ item.eventName }}</td>
              <td>{{ item.unitName || unit.name }}</td>
              <td>
                <span :class="['tag', item.status === 'approved' ? 'green' : item.status === 'rejected' ? 'red' : 'blue']">
                  {{ getIntentionStatusLabel(item.status) }}
                </span>
              </td>
              <td>
                <template v-if="item.status === 'pending'">
                  <button class="row-btn edit" type="button" @click="auditIntention(item, 'approved')">通过</button>
                  <button class="row-btn delete" type="button" @click="auditIntention(item, 'rejected')">驳回</button>
                </template>
                <span v-else>-</span>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty-tip">暂无报名意向</div>
      </section>
    </section>

    <div v-if="showTodoModal" class="todo-modal-mask" @click.self="dismissTodoPopup">
      <section class="todo-modal glass">
        <header>
          <p class="modal-kicker">待办提醒</p>
          <h3>你有 {{ unitTodoSummary.total }} 个未处理事项</h3>
        </header>
        <ul class="todo-list">
          <li v-for="item in unitTodoItems" :key="item.tab">
            <span>{{ item.label }}</span>
            <strong>{{ item.count }}{{ item.unit || '项' }}</strong>
          </li>
        </ul>
        <div class="todo-actions">
          <button class="btn btn-outline" type="button" @click="dismissTodoPopup">稍后再说</button>
          <button class="btn btn-primary" type="button" @click="goFirstTodo">去处理</button>
        </div>
      </section>
    </div>

    <SignupDetailModal
      :visible="showDetailModal"
      :signup="currentSignup"
      :loading="detailLoading"
      :coaches="detailData.coaches"
      :athletes="detailData.athletes"
      :show-unit-name="false"
      :can-export-badges="currentSignup?.status === 'approved'"
      :can-export-roster="canExportSignupRoster(currentSignup)"
      :roster-exporting="isExportingRoster(currentSignup?.id)"
      :roster-export-label="rosterExportProgressLabel"
      @close="closeDetailModal"
      @export-badges="exportCurrentSignupBadges"
      @export-roster="exportCurrentSignupRoster"
    />

    <div class="modal-mask" v-if="showUnitModal" @click.self="showUnitModal = false">
      <section class="unit-modal glass">
        <h3>修改资料</h3>

        <section class="unit-logo-editor">
          <div class="unit-logo-preview">
            <img v-if="unitForm.logoUrl" :src="getThumbnailUrl(unitForm.logoUrl, { width: 320, height: 320 })" alt="单位头像" decoding="async" />
            <span v-else>单位</span>
          </div>
          <button class="tool-btn" type="button" @click="openUnitLogoUpload">上传头像</button>
          <input
            ref="unitLogoInput"
            class="hidden-file-input"
            type="file"
            accept="image/jpeg,image/png,image/webp"
            @change="handleUnitLogoChange"
          />
        </section>

        <label>
          <span>单位名称</span>
          <input v-model="unitForm.name" type="text" />
        </label>

        <p class="modal-note">注：单位类型选择为个人时，单位名称请设置为“张三（个人）”</p>

        <label>
          <span>联系人</span>
          <input v-model="unitForm.contactPerson" type="text" />
        </label>

        <label>
          <span>单位联系电话</span>
          <input v-model="unitForm.contactPhone" type="text" />
        </label>

        <label>
          <span>单位类型</span>
          <select v-model="unitForm.type">
            <option>个人</option>
            <option>学校</option>
            <option>俱乐部</option>
            <option>其他</option>
          </select>
        </label>

        <label>
          <span>所属地区</span>
          <RegionPicker v-model="unitForm.area" />
        </label>

        <label>
          <span>详细地址</span>
          <input v-model="unitForm.address" type="text" />
        </label>
        <p class="modal-note">注：请设置正确的地址，该地址可作为证书邮寄地址</p>

        <div class="modal-actions">
          <button class="tool-btn" type="button" @click="saveUnit">提交数据</button>
          <button class="row-btn delete" type="button" @click="showUnitModal = false">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showAthleteModal" @click.self="showAthleteModal = false">
      <section class="member-modal glass">
        <div class="member-modal-head">
          <h3>{{ athleteMode === 'add' ? '新增运动员' : '编辑运动员信息' }}</h3>
          <div class="head-actions">
            <button class="export-btn" type="button" @click="exportAthleteTemplate">导出模板</button>
            <button class="import-btn" type="button" @click="openAthleteImport">批量导入（Excel）</button>
            <input
              ref="athleteImportInput"
              type="file"
              accept=".xlsx,.xls,.csv"
              class="hidden-file-input"
              @change="handleAthleteImportChange"
            />
          </div>
        </div>
        <button class="avatar-upload" type="button" @click="openAthletePhotoUpload">
          <img v-if="athleteForm.photoUrl" :src="getThumbnailUrl(athleteForm.photoUrl, { width: 320, height: 320 })" alt="运动员头像" decoding="async" />
          <span v-else>＋<br />头像</span>
        </button>
        <input
          ref="athletePhotoInput"
          type="file"
          accept="image/jpeg,image/png,image/webp"
          class="hidden-file-input"
          @change="handleAthletePhotoChange"
        />

        <div class="form-grid">
          <label>
            <span>* 姓名</span>
            <input v-model="athleteForm.name" type="text" placeholder="请输入运动员姓名" />
          </label>

          <label>
            <span>* 性别</span>
            <select v-model="athleteForm.gender" :disabled="athleteIdentityAutoDetected" class="readonly-input">
              <option>男</option>
              <option>女</option>
            </select>
            <p v-if="athleteIdentityAutoDetected" class="form-hint">根据身份证自动识别</p>
          </label>

          <label>
            <span>* 证件类型</span>
            <select v-model="athleteForm.identityType" :disabled="athleteMode === 'edit'" data-testid="athlete-identity-type" @change="handleAthleteIdentityTypeChange">
              <option v-for="option in identityTypeOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
            </select>
          </label>

          <label>
            <span>* 证件号</span>
            <input
              :value="athleteForm.idNumber"
              type="text"
              :readonly="athleteMode === 'edit'"
              :placeholder="athleteIdNumberPlaceholder"
              @input="handleAthleteIdNumberInput"
            />
          </label>

          <label v-if="athleteForm.identityType === IDENTITY_TYPES.PASSPORT" class="country-field">
            <span>* 签发国家或地区</span>
            <CountryCombobox v-model="athleteForm.issuingCountry" />
            <p class="form-hint">可输入中文、英文、常用别名或两位代码搜索</p>
          </label>

          <label>
            <span>* 出生日期</span>
            <input
              v-model="athleteForm.birthDate"
              type="date"
              :disabled="athleteIdentityAutoDetected"
              class="readonly-input"
            />
            <p class="form-hint" :class="{ error: athleteForm.idNumber && !athleteForm.birthDate }">
              {{ athleteBirthDateHint }}
            </p>
          </label>

          <label>
            <span>联系电话（选填）</span>
            <input v-model="athleteForm.phone" type="text" placeholder="可不填" />
          </label>
        </div>

        <div class="modal-actions">
          <button class="row-btn muted" type="button" @click="showAthleteModal = false">取消</button>
          <button class="tool-btn" type="button" @click="saveAthlete">确定</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showTeamModal" @click.self="showTeamModal = false">
      <section class="member-modal glass">
        <h3>{{ teamMode === 'add' ? '新增成员' : '编辑成员信息' }}</h3>
        <button class="avatar-upload" type="button" @click="openTeamPhotoUpload">
          <img v-if="teamForm.photoUrl" :src="getThumbnailUrl(teamForm.photoUrl, { width: 320, height: 320 })" alt="成员头像" decoding="async" />
          <span v-else>＋<br />头像</span>
        </button>
        <input
          ref="teamPhotoInput"
          type="file"
          accept="image/jpeg,image/png,image/webp"
          class="hidden-file-input"
          @change="handleTeamPhotoChange"
        />

        <div class="form-grid">
          <label>
            <span>* 姓名</span>
            <input v-model="teamForm.name" type="text" placeholder="请输入成员姓名" />
          </label>

          <label>
            <span>* 职务</span>
            <select v-model="teamForm.role">
              <option>教练</option>
              <option>领队</option>
              <option>工作人员</option>
            </select>
          </label>

          <label>
            <span>身份证号</span>
            <input v-model="teamForm.idNumber" type="text" placeholder="请输入身份证号" />
          </label>

          <label>
            <span>* 联系电话</span>
            <input v-model="teamForm.phone" type="text" placeholder="请输入联系电话" />
          </label>
        </div>

        <div class="modal-actions">
          <button class="row-btn muted" type="button" @click="showTeamModal = false">取消</button>
          <button class="tool-btn" type="button" @click="saveTeamMember">确定</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showJoinAuditModal" @click.self="showJoinAuditModal = false">
      <section class="member-modal glass">
        <h3>加入单位审核</h3>
        <p class="modal-note" v-if="joinAuditMatchesExisting">已匹配单位内“{{ joinAuditForm.matchedAthleteName || '现有运动员' }}”档案；审核通过后只绑定该账号，不会修改档案资料。</p>
        <p class="modal-note" v-else>未匹配现有档案；审核通过后将按申请资料创建运动员档案并绑定账号。</p>

        <div class="form-grid">
          <label>
            <span>* 姓名</span>
            <input v-model="joinAuditForm.name" type="text" :readonly="joinAuditMatchesExisting" />
          </label>
          <label>
            <span>* 性别</span>
            <select v-model="joinAuditForm.gender" :disabled="joinAuditMatchesExisting">
              <option>男</option>
              <option>女</option>
            </select>
          </label>
          <label>
            <span>* 出生日期</span>
            <input v-model="joinAuditForm.birthdate" type="date" :readonly="joinAuditMatchesExisting" />
          </label>
          <label>
            <span>* 证件号</span>
            <input v-model="joinAuditForm.idCard" type="text" readonly />
          </label>
          <label>
            <span>手机号</span>
            <input v-model="joinAuditForm.phone" type="text" :readonly="joinAuditMatchesExisting" />
          </label>
        </div>

        <div class="modal-actions">
          <button class="row-btn muted" type="button" @click="showJoinAuditModal = false">取消</button>
          <button class="tool-btn" type="button" @click="approveJoinRequest">审核通过</button>
        </div>
      </section>
    </div>
  </main>
</template>

<style scoped>
.unit-page {
  min-height: 100vh;
  background:
    radial-gradient(circle at 10% 8%, rgba(33, 102, 243, 0.14) 0%, transparent 34%),
    linear-gradient(180deg, #f8f8f9 0%, #eeeff2 100%);
  padding: 1rem;
}

.back-up {
  position: fixed;
  top: 1.05rem;
  left: 1.05rem;
  z-index: 30;
  width: 42px;
  height: 42px;
  border: 1px solid rgba(33, 102, 243, 0.38);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.92);
  color: #9a3412;
  font-size: 1.18rem;
  font-weight: 700;
  display: grid;
  place-items: center;
  cursor: pointer;
}

.container {
  width: min(1280px, 100%);
  margin: 0 auto;
  display: grid;
  gap: 1rem;
}

.glass {
  background: rgba(255, 255, 255, 0.86);
  border: 1px solid rgba(33, 102, 243, 0.16);
  border-radius: 14px;
  box-shadow: 0 10px 22px rgba(15, 23, 42, 0.07);
}

.summary-card {
  padding: 1rem;
  display: grid;
  grid-template-columns: 88px 1fr auto;
  gap: 1rem;
  align-items: center;
}

.summary-avatar {
  width: 88px;
  height: 88px;
  border: 1px solid rgba(33, 102, 243, 0.24);
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #c2410c;
  background: linear-gradient(145deg, #fff2e8, #fff8f3);
  overflow: hidden;
}

.summary-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.summary-main h1 { font-size: 1.45rem; margin: 0; }
.summary-main p { margin: 0.3rem 0 0; color: #475569; }

.summary-edit {
  border: none;
  background: transparent;
  color: #2563eb;
  cursor: pointer;
  font-size: 1.08rem;
}

.tab-card { padding: 0.62rem 1rem 0; }

.tab-btn {
  position: relative;
  border: none;
  background: transparent;
  padding: 0.72rem 1.08rem;
  color: #374151;
  cursor: pointer;
  border-bottom: 2px solid transparent;
}

.tab-badge {
  position: absolute;
  top: 0.18rem;
  right: 0.18rem;
  min-width: 18px;
  height: 18px;
  border-radius: 999px;
  background: #ef4444;
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0 0.28rem;
  font-size: 0.72rem;
  font-weight: 800;
  line-height: 1;
  box-shadow: 0 0 0 2px #fff;
}

.tab-btn.active {
  color: #2563eb;
  border-bottom-color: #3b82f6;
}

.table-card { padding: 0.95rem; }

.table-tools {
  display: grid;
  grid-template-columns: 180px 300px auto auto 1fr auto;
  gap: 0.62rem;
  align-items: center;
  margin-bottom: 0.9rem;
}

.participation-tools {
  grid-template-columns: 160px 170px minmax(220px, 1fr) auto auto auto;
}

.table-tools select,
.table-tools input {
  height: 40px;
  border: 1px solid rgba(148, 163, 184, 0.5);
  border-radius: 8px;
  padding: 0 0.7rem;
}

.table-tools p {
  color: #475569;
  font-size: 0.98rem;
}

.tool-btn {
  border: none;
  background: #2f8cf0;
  color: #fff;
  border-radius: 8px;
  height: 40px;
  padding: 0 1rem;
  cursor: pointer;
}

.add-btn {
  border: none;
  background: #ff4d4f;
  color: #fff;
  border-radius: 8px;
  height: 40px;
  padding: 0 1rem;
  cursor: pointer;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
}

.data-table th,
.data-table td {
  border: 1px solid #e5e7eb;
  padding: 0.82rem 0.66rem;
  text-align: center;
}

.data-table th { font-size: 1rem; font-weight: 600; }
.data-table td { font-size: 0.98rem; color: #334155; }

.tag {
  display: inline-block;
  border-radius: 8px;
  padding: 0.18rem 0.45rem;
}

.tag.green {
  color: #166534;
  background: rgba(34, 197, 94, 0.12);
  border: 1px solid rgba(34, 197, 94, 0.35);
}

.tag.red {
  color: #991b1b;
  background: rgba(239, 68, 68, 0.12);
  border: 1px solid rgba(239, 68, 68, 0.35);
}

.empty-tip {
  text-align: center;
  padding: 2rem;
  color: #64748b;
}

.todo-modal-mask {
  position: fixed;
  inset: 0;
  z-index: 70;
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgba(15, 23, 42, 0.5);
}

.todo-modal {
  width: min(460px, 100%);
  background: rgba(255, 255, 255, 0.96);
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 14px;
  padding: 1.2rem;
  box-shadow: 0 20px 50px rgba(15, 23, 42, 0.18);
}

.todo-modal h3 {
  margin: 0.25rem 0 0;
  color: #0f172a;
  font-size: 1.2rem;
}

.modal-kicker {
  margin: 0;
  color: #ef4444;
  font-weight: 800;
  font-size: 0.82rem;
}

.todo-list {
  list-style: none;
  padding: 0;
  margin: 1rem 0;
  display: grid;
  gap: 0.6rem;
}

.todo-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.7rem 0.8rem;
  border: 1px solid #e5e7eb;
  border-radius: 10px;
  background: #f8fafc;
  color: #334155;
}

.todo-list strong {
  color: #dc2626;
  white-space: nowrap;
}

.todo-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.7rem;
}

.audit-scope-tip {
  margin: -0.25rem 0 0.9rem;
  color: #64748b;
  font-size: 0.92rem;
  line-height: 1.55;
}

.tag.blue {
  color: #2563eb;
  background: rgba(59, 130, 246, 0.12);
  border: 1px solid rgba(59, 130, 246, 0.35);
}

.tag.orange {
  color: #c2410c;
  background: #fff7ed;
  border: 1px solid #fed7aa;
}

.muted-op {
  color: #94a3b8;
  font-weight: 700;
}

.row-btn {
  border: none;
  border-radius: 8px;
  padding: 0.38rem 0.6rem;
  cursor: pointer;
}

.row-btn.edit {
  color: #2563eb;
  background: rgba(59, 130, 246, 0.1);
}

.row-btn.delete {
  color: #fff;
  background: #ef4444;
}

.row-btn.muted {
  color: #475569;
  background: #eef2f7;
}

.detail-modal {
  width: min(900px, 100%);
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  max-height: calc(100vh - 2rem);
  overflow: auto;
}

.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.9rem 1.2rem;
  border-bottom: 1px solid #e5e7eb;
}

.detail-head h3 {
  margin: 0;
  font-size: 1.2rem;
  color: #0f172a;
  font-weight: 600;
}

.modal-close {
  border: none;
  background: transparent;
  font-size: 1.8rem;
  line-height: 1;
  color: #6b7280;
  cursor: pointer;
}

.detail-body {
  padding: 1.2rem;
}

.detail-summary {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.8rem;
  margin-bottom: 1.5rem;
  padding-bottom: 1rem;
  border-bottom: 1px solid #e5e7eb;
}

.summary-item {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.summary-label {
  font-size: 0.9rem;
  color: #64748b;
}

.summary-value {
  font-weight: 600;
  color: #1f2937;
}

.detail-section {
  margin-bottom: 1.2rem;
}

.section-title {
  font-size: 1rem;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 0.6rem;
  padding-left: 0.3rem;
  border-left: 3px solid #2563eb;
}

.detail-table-wrap {
  overflow: auto;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
}

.detail-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.9rem;
}

.detail-table th {
  background: #f1f5f9;
  color: #334155;
  font-weight: 600;
  padding: 0.5rem 0.6rem;
  border-bottom: 1px solid #e5e7eb;
  text-align: center;
}

.detail-table td {
  padding: 0.45rem 0.6rem;
  border-bottom: 1px solid #e5e7eb;
  text-align: center;
  color: #1f2937;
}

.detail-table tr:hover td {
  background: #f8fafc;
}

.modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.6rem;
}

.roomy-actions {
  padding: 0.8rem 1.2rem 1.2rem;
}

.btn {
  border: none;
  border-radius: 10px;
  padding: 0.56rem 0.92rem;
  color: #fff;
  cursor: pointer;
  font-weight: 600;
  white-space: nowrap;
}

.btn-primary {
  background: #2563eb;
}

.btn-outline {
  background: #fff;
  color: #2563eb;
  border: 1px solid rgba(37, 99, 235, 0.45);
}

.modal-mask {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.62);
  display: grid;
  align-items: start;
  justify-items: center;
  z-index: 60;
  padding: 1rem;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.unit-modal,
.member-modal {
  width: min(760px, 100%);
  max-height: calc(100vh - 2rem);
  max-height: calc(100dvh - 2rem);
  padding: 1.1rem;
  display: grid;
  gap: 0.72rem;
  overflow-y: auto;
  box-sizing: border-box;
}

.member-modal { width: min(620px, 100%); }

.unit-modal h3,
.member-modal h3 {
  font-size: 1.18rem;
  margin: 0;
}

.member-modal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.8rem;
}

.head-actions {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
}

.hidden-file-input {
  display: none;
}

.import-btn,
.export-btn {
  border-radius: 8px;
  height: 34px;
  padding: 0 0.8rem;
  font-size: 0.9rem;
  cursor: pointer;
}

.import-btn {
  border: 1px solid rgba(37, 99, 235, 0.42);
  background: rgba(239, 246, 255, 0.96);
  color: #1d4ed8;
}

.export-btn {
  border: 1px solid rgba(249, 115, 22, 0.4);
  background: rgba(255, 247, 237, 0.96);
  color: #c2410c;
}

.import-btn:hover {
  background: rgba(219, 234, 254, 1);
}

.export-btn:hover {
  background: rgba(255, 237, 213, 1);
}

.unit-modal label,
.member-modal label {
  display: grid;
  gap: 0.35rem;
}

.unit-modal span,
.member-modal span {
  color: #475569;
  font-size: 0.9rem;
}

.unit-modal input,
.unit-modal select,
.member-modal input,
.member-modal select {
  height: 40px;
  border-radius: 10px;
  border: 1px solid rgba(33, 102, 243, 0.24);
  padding: 0 0.75rem;
}

.modal-note {
  color: #6b7280;
  font-size: 0.9rem;
  margin-top: -0.1rem;
}

.unit-logo-editor {
  display: grid;
  grid-template-columns: 104px auto;
  gap: 0.8rem;
  align-items: center;
}

.unit-logo-preview {
  width: 104px;
  height: 104px;
  border: 1px dashed #cbd5e1;
  border-radius: 12px;
  background: #f8fafc;
  color: #64748b;
  display: grid;
  place-items: center;
  overflow: hidden;
}

.unit-logo-preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.hidden-file-input {
  display: none;
}

.avatar-upload {
  width: 120px;
  height: 120px;
  border: 1px dashed #cbd5e1;
  border-radius: 10px;
  display: grid;
  place-items: center;
  color: #6b7280;
  margin-bottom: 0.2rem;
  line-height: 1.4;
  background: #fff;
  cursor: pointer;
  overflow: hidden;
}

.avatar-upload img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.form-grid {
  display: grid;
  gap: 0.72rem;
}

.readonly-input:disabled {
  background: rgba(241, 245, 249, 0.88);
  color: #475569;
  cursor: not-allowed;
}

.form-hint {
  margin: -0.2rem 0 0;
  font-size: 0.78rem;
  line-height: 1.35;
  color: #64748b;
}

.form-hint.error {
  color: #dc2626;
}

.audit-mode {
  display: flex;
  gap: 1rem;
  flex-wrap: wrap;
  color: #334155;
}

.audit-mode label {
  display: inline-flex;
  grid-template-columns: none;
  align-items: center;
  gap: 0.4rem;
}

.audit-mode input {
  width: auto;
  height: auto;
}

.modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.6rem;
  margin-top: 0.2rem;
}

.unit-modal > .modal-actions,
.member-modal > .modal-actions {
  position: sticky;
  bottom: -1.1rem;
  margin: 0 -1.1rem -1.1rem;
  padding: 0.8rem 1.1rem 1.1rem;
  background: rgba(255, 255, 255, 0.94);
  border-top: 1px solid rgba(148, 163, 184, 0.18);
}

@media (max-width: 1100px) {
  .table-tools {
    grid-template-columns: 1fr 1fr;
  }

  .table-tools p,
  .add-btn {
    grid-column: 1 / -1;
  }
}

@media (max-width: 860px) {
  .summary-card {
    grid-template-columns: 1fr;
    justify-items: start;
  }
}
</style>

<style scoped>
/* Unit control desk: the same credential language with denser information. */
.unit-page { min-height: 100vh; padding: 1rem; background: linear-gradient(90deg,rgba(33,102,243,.035) 1px,transparent 1px),linear-gradient(rgba(33,102,243,.035) 1px,transparent 1px),var(--canvas); background-size: 40px 40px; color: var(--ink); }
.back-up { top: 1rem; left: 1rem; width: 44px; height: 44px; border: 1px solid var(--line); background: rgba(255,255,255,.9); color: var(--ink); box-shadow: var(--shadow-card); backdrop-filter: blur(16px); }
.container { width: min(1240px,calc(100% - 5rem)); gap: 1rem; }
.glass { border: 1px solid var(--line-soft); border-radius: var(--radius-panel); background: rgba(255,255,255,.96); box-shadow: var(--shadow-card); }
.summary-card { position: relative; min-height: 142px; border: 0; padding: 1.35rem 1.5rem 1.35rem 1.8rem; grid-template-columns: 86px minmax(0,1fr) auto; overflow: hidden; background: #101828; color: #fff; box-shadow: 0 20px 48px rgba(16,24,40,.15); }.summary-card::before { content: ''; position: absolute; inset: 0 auto 0 0; width: 10px; background: linear-gradient(var(--brand) 0 54%,var(--finish) 54% 77%,var(--coral) 77%); }.summary-card::after { content: 'UNIT / ACCESS'; position: absolute; right: 1rem; top: 1rem; color: rgba(255,255,255,.28); font: 720 .58rem/1 var(--font-data); letter-spacing: .12em; }.summary-avatar { width: 76px; height: 76px; border: 1px solid rgba(255,255,255,.16); border-radius: 20px; background: rgba(255,255,255,.08); color: var(--finish); }.summary-main h1 { color: #fff; font-size: clamp(1.55rem,3vw,2.35rem); letter-spacing: -.04em; }.summary-main p { color: rgba(255,255,255,.66); }.summary-edit { min-height: 44px; border: 1px solid rgba(255,255,255,.28); border-radius: 12px; padding: 0 .9rem; background: rgba(255,255,255,.08); color: #fff; font-weight: 700; }
.tab-card { position: sticky; top: .6rem; z-index: 20; padding: .45rem; display: flex; gap: .25rem; overflow-x: auto; background: rgba(255,255,255,.84); backdrop-filter: blur(18px) saturate(160%); }.tab-btn { min-height: 44px; border: 0; border-radius: 11px; padding: 0 .85rem; color: var(--text-muted); white-space: nowrap; }.tab-btn.active { border: 0; background: var(--brand-soft); color: var(--brand); box-shadow: inset 0 0 0 1px #c5d7f8; }.tab-badge { background: var(--coral); }
.table-card { padding: 0; overflow: hidden; }.table-tools { padding: .85rem; border-bottom: 1px solid var(--line-soft); background: #fbfcfd; }.table-tools :is(input,select) { min-height: 42px; border: 1px solid #cbd2dc; border-radius: 11px; background: #fff; }.table-tools :is(input,select):focus { border-color: var(--brand); box-shadow: 0 0 0 4px var(--focus-ring); outline: 0; }.table-tools p { color: var(--text-muted); }.tool-btn,.add-btn { min-height: 42px; border-radius: 11px; font-weight: 680; }.tool-btn { border: 1px solid var(--line); background: #fff; color: var(--text-secondary); }.add-btn { border: 0; display: inline-flex; align-items: center; justify-content: center; gap: .3rem; background: var(--brand); color: #fff; box-shadow: 0 7px 16px rgba(33,102,243,.18); }
.data-table { width: 100%; border-collapse: separate; border-spacing: 0; }.data-table th { padding: .8rem .9rem; border-color: var(--line); background: #f3f5f8; color: #596579; font-size: .75rem; letter-spacing: .03em; }.data-table td { padding: .85rem .9rem; border-color: var(--line-soft); color: var(--text-secondary); }.data-table tbody tr:hover td { background: #f7faff; }.row-btn { min-height: 34px; border-radius: 9px; }.row-btn.edit { border-color: #bad0f5; background: var(--brand-soft); color: var(--brand); }
.tag.blue { color: #1856a7; background: #edf5ff; border-color: #b7d5ff; }.status-badge,.status-pill { border-radius: 999px; }
.modal-mask { background: rgba(9,16,29,.52); backdrop-filter: blur(8px); }.unit-modal,.member-modal,.athlete-modal,.team-modal,.join-audit-modal { border: 1px solid rgba(255,255,255,.82); border-radius: 24px; background: rgba(255,255,255,.98); box-shadow: var(--shadow-material); }.modal-actions .primary { background: var(--brand); }

@media (max-width: 860px) { .unit-page { padding: .5rem; padding-top: 4.3rem; }.container { width: 100%; }.summary-card { grid-template-columns: 64px minmax(0,1fr); padding: 1.15rem 1rem 1.15rem 1.35rem; }.summary-avatar { width: 60px; height: 60px; border-radius: 16px; }.summary-edit { grid-column: 1/-1; width: 100%; }.summary-card::after { display: none; }.tab-card { top: .5rem; }.table-card { overflow-x: auto; }.data-table { min-width: 760px; } }
@media (prefers-reduced-motion: reduce) { .tab-btn,.add-btn,.tool-btn { transition: none; } }
</style>
