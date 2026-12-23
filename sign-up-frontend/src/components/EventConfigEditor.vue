<script setup>
import { computed, nextTick, onMounted, reactive, ref, useId, watch } from 'vue'
import { ChevronDown } from '@lucide/vue'
import { contestApi, contestGroupApi, contestGroupItemApi, loadEventContestConfig, signupApi, signupDetailApi } from '../utils/api'
import {
  FALLBACK_PROJECT_CATALOG,
  formatTeamMemberRule,
  getAllowedGenderScopes,
  getAllowedSignupTypeForProject,
  getCatalogItem,
  getDisplayGenderScopeLabel,
  getSignupTypeLabel,
  hasTeamGenderRule,
  inferTeamMemberRules,
  loadProjectCatalog,
  mergeTeamMemberRules,
  normalizeTeamMemberRules,
  validateTeamMemberRules
} from '../utils/projectCatalog'

const props = defineProps({
  visible: Boolean,
  eventId: [Number, String]
})

const emit = defineEmits(['close', 'saved'])

const loading = ref(false)
const catalog = ref(FALLBACK_PROJECT_CATALOG)
const contests = ref([])
const groups = ref([])
const groupItems = ref([])
const activeContestId = ref('')
const usedGroupIds = ref(new Set())
const showProjectForm = ref(false)
const showGroupForm = ref(false)
const groupFormId = useId()
const expandedRuleId = ref(null)
let nextItemId = 0
let pendingInvalidRule = false
const AGE_POLICY_STRICT = 'strict'
const AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR = 'allow_younger_with_anchor'
const OPEN_AGE_RANGE_START = '1900-01-01'
const OPEN_AGE_RANGE_END = '2099-12-31'

const teamRuleRows = [
  { label: '总人数', min: 'minMembers', max: 'maxMembers' },
  { label: '男子', min: 'minMale', max: 'maxMale' },
  { label: '女子', min: 'minFemale', max: 'maxFemale' }
]
const teamRuleFields = teamRuleRows.flatMap(({ label, min, max }) => [
  [min, `${label}最少`],
  [max, `${label}最多`]
])

const agePolicyOptions = [
  {
    value: AGE_POLICY_STRICT,
    label: '按年龄组报名',
    description: '全体成员须符合组别年龄。'
  },
  {
    value: AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR,
    label: '允许低龄成员跨高年龄组别报名',
    description: '允许低龄跨组，至少一人须符合目标组年龄。'
  }
]

const projectForm = reactive({
  id: '',
  projectCode: '',
  projectCodes: [],
  maxAthletesPerUnit: '',
  maxAthletesPerDelegation: '',
  exclusiveGroup: '',
  deduplicateByMember: false,
  allowMultipleItems: false,
  agePolicy: AGE_POLICY_STRICT
})

const groupForm = reactive({
  id: '',
  contestId: '',
  name: '',
  startDate: '',
  endDate: '',
  maxMaleTeamsPerUnit: '',
  maxFemaleTeamsPerUnit: '',
  items: []
})

const groupSignupType = computed(() => {
  const contest = contests.value.find(item => Number(item.id) === Number(groupForm.contestId))
  return getAllowedSignupTypeForProject(getCatalogItem(catalog.value, contest?.projectCode))
})

const activeContest = computed(() => {
  return contests.value.find(item => Number(item.id) === Number(activeContestId.value)) || null
})

const activeProject = computed(() => getCatalogItem(catalog.value, activeContest.value?.projectCode))
const activeSignupType = computed(() => activeProject.value ? getAllowedSignupTypeForProject(activeProject.value) : '')
const selectedProjectsForForm = computed(() => {
  const selectedCodes = projectForm.id ? [projectForm.projectCode] : projectForm.projectCodes
  return selectedCodes.map(code => getCatalogItem(catalog.value, code)).filter(Boolean)
})
const canConfigureYoungerWithAnchor = computed(() =>
  selectedProjectsForForm.value.some(project => supportsYoungerWithAnchor(project))
)

const itemsByGroup = computed(() => {
  const map = new Map()
  groupItems.value.forEach(item => {
    const key = Number(item.contestGroupId)
    if (!map.has(key)) map.set(key, [])
    map.get(key).push(item)
  })
  return map
})

const activeGroups = computed(() => {
  if (!activeContest.value) return []
  return groups.value
    .filter(group => Number(group.contestId) === Number(activeContest.value.id))
    .sort((a, b) => String(a.name).localeCompare(String(b.name), 'zh-CN'))
})

const usedContestIds = computed(() => {
  const ids = new Set()
  groups.value.forEach(group => {
    if (usedGroupIds.value.has(Number(group.id))) ids.add(Number(group.contestId))
  })
  return ids
})

const usedProjectCodes = computed(() => {
  return new Set(contests.value
    .filter(contest => !projectForm.id || Number(contest.id) !== Number(projectForm.id))
    .map(contest => contest.projectCode)
    .filter(code => code !== null && code !== undefined && code !== '')
    .map(code => Number(code))
    .filter(code => !Number.isNaN(code)))
})

function isProjectCodeDisabled(item) {
  if (projectForm.id && isContestUsed(projectForm.id)) return true
  return usedProjectCodes.value.has(Number(item.code))
}

function isProjectCodeSelected(item) {
  const code = Number(item.code)
  if (projectForm.id) return Number(projectForm.projectCode) === code
  return projectForm.projectCodes.map(Number).includes(code)
}

function toggleProjectCode(item) {
  if (isProjectCodeDisabled(item)) return
  const code = Number(item.code)
  if (projectForm.id) {
    projectForm.projectCode = code
    projectForm.projectCodes = [code]
    return
  }
  if (projectForm.projectCodes.map(Number).includes(code)) {
    projectForm.projectCodes = projectForm.projectCodes.filter(value => Number(value) !== code)
  } else {
    projectForm.projectCodes = [...projectForm.projectCodes, code]
  }
  projectForm.projectCode = projectForm.projectCodes[0] ?? ''
}

watch(() => props.visible, (visible) => {
  if (visible) reload()
})

watch(() => props.eventId, () => {
  if (props.visible) reload()
})

onMounted(() => {
  if (props.visible) reload()
})

async function reload() {
  if (!props.eventId) return
  loading.value = true
  try {
    catalog.value = await loadProjectCatalog(contestApi)
    const [contestRes, groupRes, itemRes] = await loadEventContestConfig(props.eventId)
    contests.value = contestRes.data || []
    groups.value = groupRes.data || []
    groupItems.value = itemRes.data || []
    await loadUsage()
    if (!activeContestId.value || !contests.value.some(item => Number(item.id) === Number(activeContestId.value))) {
      activeContestId.value = contests.value[0]?.id || ''
    }
  } catch (error) {
    console.error('加载手动设置项目失败:', error)
    alert(error?.message || '加载配置失败')
  } finally {
    loading.value = false
  }
}

async function loadUsage() {
  const nextUsed = new Set()
  try {
    const signupRes = await signupApi.getByEventId(props.eventId)
    const signups = signupRes.data || []
    const detailResponses = await Promise.all(signups.map(signup =>
      signupDetailApi.getBySignupId(signup.id).catch(() => ({ data: [] }))
    ))
    detailResponses.flatMap(res => res.data || []).forEach(detail => {
      if (detail.contestGroupId) nextUsed.add(Number(detail.contestGroupId))
    })
  } catch (error) {
    console.error('加载报名引用失败:', error)
  }
  usedGroupIds.value = nextUsed
}

function close() {
  showProjectForm.value = false
  showGroupForm.value = false
  emit('close')
}

function selectContest(contest) {
  activeContestId.value = contest.id
  showProjectForm.value = false
  showGroupForm.value = false
}

function openAddProject() {
  projectForm.maxAthletesPerUnit = ''
  projectForm.maxAthletesPerDelegation = ''
  projectForm.exclusiveGroup = ''
  projectForm.deduplicateByMember = false
  projectForm.allowMultipleItems = false
  projectForm.id = ''
  projectForm.projectCode = ''
  projectForm.projectCodes = []
  projectForm.agePolicy = AGE_POLICY_STRICT
  showProjectForm.value = true
  showGroupForm.value = false
}

function openEditProject(contest) {
  projectForm.maxAthletesPerUnit = contest.maxAthletesPerUnit ?? ''
  projectForm.maxAthletesPerDelegation = contest.maxAthletesPerDelegation ?? ''
  projectForm.exclusiveGroup = contest.exclusiveGroup ?? ''
  projectForm.deduplicateByMember = Boolean(contest.deduplicateByMember)
  projectForm.allowMultipleItems = Boolean(contest.allowMultipleItems)
  projectForm.id = contest.id
  projectForm.projectCode = contest.projectCode ?? ''
  projectForm.projectCodes = contest.projectCode === null || contest.projectCode === undefined || contest.projectCode === ''
    ? []
    : [Number(contest.projectCode)]
  const project = getCatalogItem(catalog.value, contest.projectCode)
  projectForm.agePolicy = supportsYoungerWithAnchor(project)
    ? normalizeAgePolicy(contest.agePolicy)
    : AGE_POLICY_STRICT
  showProjectForm.value = true
  showGroupForm.value = false
}

async function saveProject() {
  const selectedCodes = projectForm.id ? [projectForm.projectCode] : projectForm.projectCodes
  const selectedProjects = selectedCodes
    .map(code => getCatalogItem(catalog.value, code))
    .filter(Boolean)

  if (selectedProjects.length === 0) {
    alert('请至少选择一个项目')
    return
  }
  if (!projectForm.id) {
    const duplicated = selectedProjects.find(project => usedProjectCodes.value.has(Number(project.code)))
    if (duplicated) {
      alert(`项目「${duplicated.code}-${duplicated.name}」已经有了，请不要重复添加`)
      return
    }
  }

  loading.value = true
  try {
    const projectPayload = project => ({
      eventId: Number(props.eventId),
      projectCode: Number(project.code),
      name: project.name,
      maxAthletesPerUnit: normalizeEntryLimit(projectForm.maxAthletesPerUnit, '每单位项目人数上限'),
      maxAthletesPerDelegation: normalizeEntryLimit(projectForm.maxAthletesPerDelegation, '每支代表队项目人数上限'),
      exclusiveGroup: projectForm.exclusiveGroup.trim() || null,
      deduplicateByMember: supportsYoungerWithAnchor(project) && projectForm.deduplicateByMember,
      allowMultipleItems: projectForm.allowMultipleItems,
      agePolicy: getAgePolicyForProject(project)
    })
    if (projectForm.id) {
      await contestApi.update({ id: projectForm.id, ...projectPayload(selectedProjects[0]) })
    } else {
      await contestApi.createBatch(selectedProjects.map(projectPayload))
    }
    showProjectForm.value = false
    activeContestId.value = ''
    await reload()
    activeContestId.value = contests.value.find(item => Number(item.projectCode) === Number(selectedProjects[0].code))?.id || activeContestId.value
    emit('saved')
  } catch (error) {
    console.error('保存项目失败:', error)
    alert(error?.message || '保存项目失败')
  } finally {
    loading.value = false
  }
}

async function deleteProject(contest) {
  if (isContestUsed(contest.id)) {
    alert('该竞赛项目已有报名数据，不能删除')
    return
  }
  if (!confirm(`确定删除「${contest.projectCode ?? ''}-${contest.name}」及其全部组别吗？`)) return
  loading.value = true
  try {
    await contestApi.delete(contest.id)
    activeContestId.value = ''
    await reload()
    emit('saved')
  } catch (error) {
    console.error('删除项目失败:', error)
    alert(error?.message || '删除项目失败')
  } finally {
    loading.value = false
  }
}

function openAddGroup(contest = activeContest.value) {
  if (!contest) return
  if (!ensureContestHasCode(contest)) return
  groupForm.id = ''
  groupForm.contestId = contest.id
  groupForm.name = ''
  groupForm.startDate = ''
  groupForm.endDate = ''
  groupForm.maxMaleTeamsPerUnit = ''
  groupForm.maxFemaleTeamsPerUnit = ''
  groupForm.items = [createDefaultItem(contest)]
  expandedRuleId.value = null
  showGroupForm.value = true
  showProjectForm.value = false
}

function openEditGroup(group) {
  if (isGroupUsed(group.id)) {
    alert('该组别已有报名数据，只能查看，不能修改')
    return
  }
  const contest = contests.value.find(item => Number(item.id) === Number(group.contestId))
  if (!ensureContestHasCode(contest)) return
  const dates = parseYears(group.years)
  groupForm.id = group.id
  groupForm.contestId = group.contestId
  groupForm.name = group.name || ''
  groupForm.startDate = dates.start
  groupForm.endDate = dates.end
  groupForm.maxMaleTeamsPerUnit = group.maxMaleTeamsPerUnit ?? ''
  groupForm.maxFemaleTeamsPerUnit = group.maxFemaleTeamsPerUnit ?? ''
  groupForm.items = getEditableItemsForGroup(group).map(item => ({
    editorId: nextItemId++,
    signupType: item.signupType,
    genderScope: item.genderScope,
    itemName: item.itemName,
    maxAthletesPerUnit: item.maxAthletesPerUnit ?? '',
    ...normalizeTeamMemberRules(item)
  }))
  if (groupForm.items.length === 0 && contest) {
    groupForm.items = [createDefaultItem(contest)]
  }
  expandedRuleId.value = null
  showGroupForm.value = true
  showProjectForm.value = false
}

async function saveGroup() {
  const contest = contests.value.find(item => Number(item.id) === Number(groupForm.contestId))
  if (!contest) {
    alert('请选择竞赛项目')
    return
  }
  if (!ensureContestHasCode(contest)) return
  if (!groupForm.name.trim()) {
    alert('请输入组别名称')
    return
  }
  let items, years, maxMaleTeamsPerUnit, maxFemaleTeamsPerUnit
  try {
    items = normalizedGroupItems()
    years = buildYears()
    if (groupSignupType.value === 'team') {
      maxMaleTeamsPerUnit = normalizeEntryLimit(groupForm.maxMaleTeamsPerUnit, '每单位男子团体队数上限')
      maxFemaleTeamsPerUnit = normalizeEntryLimit(groupForm.maxFemaleTeamsPerUnit, '每单位女子团体队数上限')
    }
  } catch (error) {
    alert(error?.message || '组别配置不正确')
    return
  }
  if (items.length === 0) {
    alert('请至少添加一个级别')
    return
  }
  loading.value = true
  try {
    const payload = {
      id: groupForm.id || undefined,
      contestId: Number(groupForm.contestId),
      eventId: Number(props.eventId),
      name: groupForm.name.trim(),
      years,
      maleItems: buildLegacyItems(items, 'male'),
      femaleItems: buildLegacyItems(items, 'female'),
      maxMaleTeamsPerUnit,
      maxFemaleTeamsPerUnit
    }
    await contestGroupItemApi.saveGroupConfig(payload, items)
    showGroupForm.value = false
    await reload()
    emit('saved')
  } catch (error) {
    console.error('保存组别失败:', error)
    alert(error?.message || '保存组别失败')
  } finally {
    loading.value = false
  }
}

async function deleteGroup(group) {
  if (isGroupUsed(group.id)) {
    alert('该组别已有报名数据，不能删除')
    return
  }
  if (!confirm(`确定删除组别「${group.name}」吗？`)) return
  loading.value = true
  try {
    await contestGroupApi.delete(group.id)
    await reload()
    emit('saved')
  } catch (error) {
    console.error('删除组别失败:', error)
    alert(error?.message || '删除组别失败')
  } finally {
    loading.value = false
  }
}

async function addItemRow() {
  const contest = contests.value.find(item => Number(item.id) === Number(groupForm.contestId))
  if (!contest) return
  const item = createDefaultItem(contest)
  groupForm.items.push(item)
  await nextTick()
  document.getElementById(`${groupFormId}-level-${item.editorId}`)?.focus()
}

function removeItemRow(index) {
  if (groupForm.items.length <= 1) {
    alert('至少保留一个级别')
    return
  }
  const [removed] = groupForm.items.splice(index, 1)
  if (expandedRuleId.value === removed.editorId) expandedRuleId.value = null
}

function isTeamItem(item) {
  return item?.signupType === 'team'
}

function getItemRuleSummary(item) {
  if (isTeamItem(item)) {
    if (getInvalidRuleInput(item)) return '请检查人数限制'
    return formatTeamMemberRule(item) || '不限'
  }
  const limit = item.maxAthletesPerUnit
  return limit === '' || limit == null ? '不限' : `每单位最多 ${limit} 人`
}

function itemRulesId(item) {
  return `${groupFormId}-rules-${item.editorId}`
}

function toggleItemRules(item) {
  expandedRuleId.value = expandedRuleId.value === item.editorId ? null : item.editorId
}

async function revealItemRuleError(item) {
  expandedRuleId.value = item.editorId
  await nextTick()
  const panel = document.getElementById(itemRulesId(item))
  const field = panel?.querySelector('input:invalid') || panel?.querySelector('input')
  field?.focus()
}

async function revealHiddenInvalidRule(event) {
  const input = event.target
  const rulePanel = input.closest('[data-rule-id]')
  if (!rulePanel || rulePanel.style.display !== 'none') return

  event.preventDefault()
  if (pendingInvalidRule) return

  pendingInvalidRule = true
  expandedRuleId.value = Number(rulePanel.dataset.ruleId)
  await nextTick()
  pendingInvalidRule = false
  input.focus()
  input.reportValidity()
}

function applyInferredItemRules(item) {
  if (!isTeamItem(item)) return
  const contest = contests.value.find(contest => Number(contest.id) === Number(groupForm.contestId))
  const rules = mergeTeamMemberRules(item, inferTeamMemberRules({
    projectCode: contest?.projectCode,
    signupType: item.signupType,
    genderScope: item.genderScope,
    itemName: item.itemName
  }))
  Object.assign(item, rules)
}

function createDefaultItem(contest) {
  const project = getCatalogItem(catalog.value, contest.projectCode)
  const signupType = getAllowedSignupTypeForProject(project)
  const genderScope = signupType === 'mixed' ? 'mixed' : 'all'
  return {
    editorId: nextItemId++,
    signupType,
    genderScope,
    itemName: '',
    ...normalizeTeamMemberRules(inferTeamMemberRules({
      projectCode: contest.projectCode,
      signupType,
      genderScope,
      itemName: ''
    }))
  }
}

function ensureContestHasCode(contest) {
  if (!contest) return false
  if (contest.projectCode === null || contest.projectCode === undefined || contest.projectCode === '') {
    alert('这个项目还没有项目编号。请先点“补编号”，选好编号后再添加组别。')
    return false
  }
  return true
}

function getProjectCodeText(contest) {
  return contest.projectCode === null || contest.projectCode === undefined ? '未编号' : contest.projectCode
}

function getProjectStatusText(contest) {
  const status = []
  if (isContestUsed(contest.id)) status.push('已报名')
  if (contest.projectCode === null || contest.projectCode === undefined || contest.projectCode === '') status.push('旧项目')
  if (contest.maxAthletesPerUnit) status.push(`每单位限 ${contest.maxAthletesPerUnit} 人`)
  if (contest.maxAthletesPerDelegation) status.push(`每支代表队限 ${contest.maxAthletesPerDelegation} 人`)
  if (contest.exclusiveGroup) status.push(`互斥组「${contest.exclusiveGroup}」`)
  if (contest.deduplicateByMember) status.push('按运动员判重')
  if (contest.allowMultipleItems) status.push('可兼项')
  if (normalizeAgePolicy(contest.agePolicy) === AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR) status.push('低龄可高报')
  return status.join(' · ')
}

function getProjectEditText(contest) {
  if (contest.projectCode === null || contest.projectCode === undefined || contest.projectCode === '') return '补编号'
  return '项目设置'
}

function getActiveProjectHint(contest) {
  if (activeSignupType.value) return `报名方式：${getSignupTypeLabel(activeSignupType.value)}；年龄规则：${getAgePolicyLabel(contest.agePolicy)}`
  if (isContestUsed(contest.id)) return '旧项目：已经有人报名，只能查看。'
  return '旧项目：请先补编号，再添加组别。'
}

function getProjectFormHint() {
  if (!projectForm.id) {
    return ''
  }
  if (isContestUsed(projectForm.id)) {
    return '已有报名，仅可修改年龄规则。'
  }
  return ''
}

function canChangeContest(contest) {
  return contest && !isContestUsed(contest.id)
}

function canEditContestSettings(contest) {
  return contest && contest.projectCode !== null && contest.projectCode !== undefined && contest.projectCode !== ''
}

function canAddGroup(contest) {
  return contest && contest.projectCode !== null && contest.projectCode !== undefined && contest.projectCode !== ''
}

function isReadOnlyOldProject(contest) {
  return contest && !canAddGroup(contest) && isContestUsed(contest.id)
}

function canChangeGroup(group) {
  return group && !isGroupUsed(group.id) && canAddGroup(activeContest.value)
}

function getEditableItemsForGroup(group) {
  const configuredItems = itemsByGroup.value.get(Number(group.id)) || []
  if (configuredItems.length > 0) return configuredItems
  const contest = contests.value.find(item => Number(item.id) === Number(group.contestId))
  const project = getCatalogItem(catalog.value, contest?.projectCode)
  const signupType = getAllowedSignupTypeForProject(project)
  const preserveGenderSides = signupType === 'team' && Number(contest?.projectCode) === 11
  const items = []
  splitLevels(group.maleItems).forEach(itemName => {
    items.push({ signupType, genderScope: 'male', itemName })
  })
  splitLevels(group.femaleItems).forEach(itemName => {
    const existing = items.find(item => item.itemName === itemName)
    if (existing && existing.genderScope === 'male' && !preserveGenderSides) {
      existing.genderScope = 'all'
    } else {
      items.push({ signupType, genderScope: 'female', itemName })
    }
  })
  return items
}

function getGroupLevelSummary(group) {
  const items = getEditableItemsForGroup(group)
  const contest = contests.value.find(item => Number(item.id) === Number(group.contestId))
  if (items.length > 0) {
    return items.map(item => {
      const ruleText = formatTeamMemberRule(item)
      const limitText = item.maxAthletesPerUnit ? `每单位最多 ${item.maxAthletesPerUnit} 人` : ''
      const rules = ruleText || limitText
      return `${getDisplayGenderScopeLabel(item.genderScope, item.signupType, contest?.projectCode, hasTeamGenderRule(item))} ${item.itemName}${rules ? `（${rules}）` : ''}`
    }).join('；')
  }
  return '暂无级别'
}

function getItemGenderScopeLabel(scope, signupType) {
  const contest = contests.value.find(item => Number(item.id) === Number(groupForm.contestId))
  return getDisplayGenderScopeLabel(scope, signupType, contest?.projectCode)
}

function splitLevels(value) {
  return String(value || '')
    .split(/[,，、]/)
    .map(item => item.trim())
    .filter(Boolean)
}

function normalizedGroupItems() {
  const seen = new Set()
  const contest = contests.value.find(item => Number(item.id) === Number(groupForm.contestId))
  const project = getCatalogItem(catalog.value, contest?.projectCode)
  const allowedSignupType = getAllowedSignupTypeForProject(project)
  const items = []
  groupForm.items
    .map(item => {
      const invalidRule = getInvalidRuleInput(item)
      if (invalidRule) {
        revealItemRuleError(item)
        throw new Error(`${String(item.itemName || '未命名级别').trim() || '未命名级别'}：${invalidRule}必须是整数`)
      }
      const base = {
        signupType: allowedSignupType,
        genderScope: allowedSignupType === 'mixed' ? 'mixed' : item.genderScope,
        itemName: String(item.itemName || '').trim()
      }
      const rules = allowedSignupType === 'team'
        ? mergeTeamMemberRules(item, inferTeamMemberRules({
            projectCode: contest?.projectCode,
            ...base
          }))
        : normalizeTeamMemberRules({})
      let maxAthletesPerUnit = null
      if (allowedSignupType === 'individual') {
        try {
          maxAthletesPerUnit = normalizeEntryLimit(item.maxAthletesPerUnit, '每单位该级别人数上限')
        } catch (error) {
          revealItemRuleError(item)
          throw error
        }
      }
      return { source: item, normalized: { ...base, ...rules, maxAthletesPerUnit } }
    })
    .filter(({ normalized }) => normalized.itemName)
    .forEach(({ source, normalized }) => {
      const errors = validateTeamMemberRules(normalized)
      if (errors.length > 0) {
        revealItemRuleError(source)
        throw new Error(`${normalized.itemName}：${errors[0]}`)
      }
      addNormalizedGroupItem(items, seen, normalized)
    })

  return items
}

function getInvalidRuleInput(item) {
  const invalid = teamRuleFields.find(([key]) => {
    const value = item[key]
    return value !== null && value !== undefined && value !== '' && !Number.isInteger(Number(value))
  })
  return invalid ? invalid[1] : ''
}

function normalizeEntryLimit(value, label) {
  if (value === '' || value == null) return null
  const limit = Number(value)
  if (!Number.isInteger(limit) || limit < 1 || limit > 2147483647) {
    throw new Error(`${label}必须是正整数`)
  }
  return limit
}

function addNormalizedGroupItem(items, seen, item) {
  const rules = normalizeTeamMemberRules(item)
  const key = `${item.signupType}|${item.genderScope}|${item.itemName}|${rules.minMembers ?? ''}|${rules.maxMembers ?? ''}|${rules.minMale ?? ''}|${rules.maxMale ?? ''}|${rules.minFemale ?? ''}|${rules.maxFemale ?? ''}|${item.maxAthletesPerUnit ?? ''}`
  if (seen.has(key)) return
  seen.add(key)
  items.push({ ...item, ...rules })
}

function buildLegacyItems(items, side) {
  return items
    .filter(item => item.genderScope === side || item.genderScope === 'all' || item.genderScope === 'mixed')
    .map(item => item.itemName)
    .filter(Boolean)
    .join(',')
}

function buildYears() {
  const start = groupForm.startDate || ''
  const end = groupForm.endDate || ''
  if (!start && !end) return '-'
  const normalizedStart = start || OPEN_AGE_RANGE_START
  const normalizedEnd = end || OPEN_AGE_RANGE_END
  if (normalizedStart > normalizedEnd) {
    throw new Error('出生日期开始时间不能晚于结束时间')
  }
  return `${normalizedStart} 至 ${normalizedEnd}`
}

function parseYears(value) {
  const parts = String(value || '').split('至').map(item => item.trim())
  const start = parts[0] && parts[0] !== '-' && parts[0] !== OPEN_AGE_RANGE_START ? parts[0] : ''
  const end = parts[1] && parts[1] !== OPEN_AGE_RANGE_END ? parts[1] : ''
  return { start, end }
}

function isGroupUsed(groupId) {
  return usedGroupIds.value.has(Number(groupId))
}

function isContestUsed(contestId) {
  return usedContestIds.value.has(Number(contestId))
}

function normalizeAgePolicy(agePolicy) {
  return agePolicy === AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR
    ? AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR
    : AGE_POLICY_STRICT
}

function supportsYoungerWithAnchor(project) {
  const signupType = getAllowedSignupTypeForProject(project)
  return signupType === 'team' || signupType === 'mixed'
}

function getAgePolicyForProject(project) {
  return supportsYoungerWithAnchor(project)
    ? normalizeAgePolicy(projectForm.agePolicy)
    : AGE_POLICY_STRICT
}

function getAgePolicyLabel(agePolicy) {
  const normalized = normalizeAgePolicy(agePolicy)
  return agePolicyOptions.find(item => item.value === normalized)?.label || '按年龄组报名'
}
</script>

<template>
  <div v-if="visible" class="config-editor-overlay" @click.self="close">
    <section class="config-editor" role="dialog" aria-modal="true" aria-label="手动设置项目">
      <header class="config-editor-head">
        <div>
          <h2>手动设置项目</h2>
        </div>
        <button type="button" class="icon-btn" aria-label="关闭项目配置" data-dialog-close @click="close"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
      </header>

      <div class="config-editor-body">
        <aside class="project-pane">
          <div class="pane-head">
            <h3>比赛项目</h3>
            <button type="button" class="small-btn primary" @click="openAddProject">添加项目</button>
          </div>
          <button
            v-for="contest in contests"
            :key="contest.id"
            type="button"
            class="project-row"
            :class="{ active: Number(activeContestId) === Number(contest.id) }"
            @click="selectContest(contest)"
          >
            <span>{{ getProjectCodeText(contest) }}</span>
            <strong>{{ contest.name }}</strong>
            <em v-if="getProjectStatusText(contest)">{{ getProjectStatusText(contest) }}</em>
          </button>
          <p v-if="!contests.length" class="empty-tip">暂无项目配置</p>
        </aside>

        <main class="config-pane">
          <form v-if="showProjectForm" class="editor-form" @submit.prevent="saveProject">
            <h3>{{ projectForm.id ? '项目设置' : '添加项目' }}</h3>
            <div class="project-code-picker">
              <span>{{ projectForm.id ? '项目编号和名称' : '可以一次选择多个项目' }}</span>
              <div class="project-code-grid">
                <button
                  v-for="item in catalog"
                  :key="item.code"
                  type="button"
                  class="project-code-option"
                  :class="{ selected: isProjectCodeSelected(item) }"
                  :disabled="isProjectCodeDisabled(item)"
                  @click="toggleProjectCode(item)"
                >
                  <strong>{{ item.code }}</strong>
                  <span>{{ item.name }}</span>
                  <em>{{ getSignupTypeLabel(getAllowedSignupTypeForProject(item)) }}</em>
                </button>
              </div>
            </div>
            <label class="age-policy-field">
              <span>年龄规则</span>
              <select v-model="projectForm.agePolicy" :disabled="!canConfigureYoungerWithAnchor">
                <option v-for="option in agePolicyOptions" :key="option.value" :value="option.value">
                  {{ option.label }}
                </option>
              </select>
              <small v-if="canConfigureYoungerWithAnchor">
                {{ agePolicyOptions.find(option => option.value === projectForm.agePolicy)?.description }}
              </small>
              <small v-else>个人项目须符合组别年龄。</small>
            </label>
            <label class="age-policy-field">
              <span>每单位项目人数上限</span>
              <input v-model="projectForm.maxAthletesPerUnit" type="number" min="1" step="1" placeholder="不限" />
              <small>各队、各组别合计，兼项只计一人。</small>
            </label>
            <label class="age-policy-field">
              <span>每支代表队项目人数上限</span>
              <input v-model="projectForm.maxAthletesPerDelegation" type="number" min="1" step="1" placeholder="不限" />
            </label>
            <label class="age-policy-field">
              <span>互斥组</span>
              <input v-model.trim="projectForm.exclusiveGroup" maxlength="30" placeholder="留空为不限制" />
              <small>填相同组名的不同项目不可兼报。</small>
            </label>
            <label v-if="canConfigureYoungerWithAnchor" class="age-policy-field">
              <span>团体或混双重复报名</span>
              <select v-model="projectForm.deduplicateByMember">
                <option :value="false">按完整组合判重</option>
                <option :value="true">按运动员判重，换搭档仍受限</option>
              </select>
            </label>
            <label class="age-policy-field">
              <span>同一项目内兼项</span>
              <select v-model="projectForm.allowMultipleItems">
                <option :value="false">只可报一项</option>
                <option :value="true">允许兼报不同单项</option>
              </select>
            </label>
            <p v-if="getProjectFormHint()" class="form-hint">
              {{ getProjectFormHint() }}
            </p>
            <div class="form-actions">
              <button type="button" class="small-btn" @click="showProjectForm = false">取消</button>
              <button type="submit" class="small-btn primary" :disabled="loading">
                {{ projectForm.id ? '保存' : `保存${projectForm.projectCodes.length ? ` ${projectForm.projectCodes.length} 个` : ''}` }}
              </button>
            </div>
          </form>

          <template v-else-if="activeContest">
            <div class="active-project-head">
              <div>
                <h3>{{ getProjectCodeText(activeContest) }} - {{ activeContest.name }}</h3>
                <p>{{ getActiveProjectHint(activeContest) }}</p>
              </div>
              <div v-if="!isReadOnlyOldProject(activeContest)" class="project-actions">
                <button
                  type="button"
                  class="small-btn"
                  :disabled="!canEditContestSettings(activeContest)"
                  :title="canEditContestSettings(activeContest) ? '' : '请先补编号'"
                  @click="openEditProject(activeContest)"
                >
                  {{ getProjectEditText(activeContest) }}
                </button>
                <button
                  type="button"
                  class="small-btn danger"
                  :disabled="!canChangeContest(activeContest)"
                  :title="canChangeContest(activeContest) ? '' : '已经有人报名，不能删除'"
                  @click="deleteProject(activeContest)"
                >
                  删除项目
                </button>
                <button
                  type="button"
                  class="small-btn primary"
                  :disabled="!canAddGroup(activeContest)"
                  :title="canAddGroup(activeContest) ? '' : '请先补编号'"
                  @click="openAddGroup(activeContest)"
                >
                  添加组别
                </button>
              </div>
            </div>

            <form
              v-if="showGroupForm"
              :id="groupFormId"
              class="editor-form group-form"
              @invalid.capture="revealHiddenInvalidRule"
              @submit.prevent="saveGroup"
            >
              <h3>{{ groupForm.id ? '修改组别' : '添加组别' }}</h3>
              <div class="form-grid">
                <label>
                  <span>组别名称</span>
                  <input v-model="groupForm.name" type="text" placeholder="如 少年组" />
                </label>
                <label>
                  <span>出生日期从</span>
                  <input v-model="groupForm.startDate" type="date" />
                </label>
                <label>
                  <span>出生日期到</span>
                  <input v-model="groupForm.endDate" type="date" />
                </label>
              </div>

              <div v-if="groupSignupType === 'team'" class="form-grid">
                <label>
                  <span>每单位男子团体队数上限</span>
                  <input v-model.number="groupForm.maxMaleTeamsPerUnit" type="number" min="1" step="1" placeholder="不限" />
                </label>
                <label>
                  <span>每单位女子团体队数上限</span>
                  <input v-model.number="groupForm.maxFemaleTeamsPerUnit" type="number" min="1" step="1" placeholder="不限" />
                </label>
              </div>

              <div class="item-editor">
                <div class="item-editor-head">
                  <strong>级别/重量</strong>
                  <button type="button" class="small-btn" @click="addItemRow">添加级别</button>
                </div>
                <div class="item-columns item-columns-head" aria-hidden="true">
                  <span>级别名称</span>
                  <span>性别范围</span>
                  <span>人数限制</span>
                  <span></span>
                </div>
                <div v-for="(item, index) in groupForm.items" :key="item.editorId" class="item-row">
                  <div class="item-columns">
                    <input
                      :id="`${groupFormId}-level-${item.editorId}`"
                      v-model="item.itemName"
                      :aria-label="`第 ${index + 1} 行级别名称`"
                      type="text"
                      :placeholder="isTeamItem(item) ? '如 团体竞技' : '如 48-55KG'"
                      @blur="applyInferredItemRules(item)"
                    />
                    <select
                      v-model="item.genderScope"
                      :aria-label="`第 ${index + 1} 行性别范围`"
                      :title="getItemGenderScopeLabel(item.genderScope, item.signupType)"
                      :disabled="item.signupType === 'mixed'"
                      @change="applyInferredItemRules(item)"
                    >
                      <option v-for="scope in getAllowedGenderScopes(item.signupType)" :key="scope" :value="scope">
                        {{ getItemGenderScopeLabel(scope, item.signupType) }}
                      </option>
                    </select>
                    <button
                      v-if="item.signupType === 'individual' || isTeamItem(item)"
                      type="button"
                      class="rule-toggle"
                      :aria-label="`第 ${index + 1} 行人数限制，${getItemRuleSummary(item)}`"
                      :aria-controls="itemRulesId(item)"
                      :aria-expanded="expandedRuleId === item.editorId"
                      @click="toggleItemRules(item)"
                    >
                      <span>{{ getItemRuleSummary(item) }}</span>
                      <ChevronDown :size="15" aria-hidden="true" />
                    </button>
                    <span v-else class="rule-not-applicable">—</span>
                    <button
                      type="button"
                      class="small-btn item-delete"
                      :aria-label="`删除第 ${index + 1} 行级别`"
                      @click="removeItemRow(index)"
                    >删除</button>
                  </div>
                  <div
                    v-if="item.signupType === 'individual' || isTeamItem(item)"
                    v-show="expandedRuleId === item.editorId"
                    :id="itemRulesId(item)"
                    :data-rule-id="item.editorId"
                    class="item-rule-panel"
                    role="group"
                    :aria-label="`第 ${index + 1} 行人数限制`"
                  >
                    <label v-if="item.signupType === 'individual'" class="individual-limit">
                      <span>每单位该级别人数上限</span>
                      <input v-model.number="item.maxAthletesPerUnit" type="number" min="1" step="1" placeholder="不限" />
                    </label>
                    <div v-else class="team-rule-grid">
                      <span></span>
                      <span>最少</span>
                      <span>最多</span>
                      <template v-for="rule in teamRuleRows" :key="rule.min">
                        <span>{{ rule.label }}</span>
                        <input v-model="item[rule.min]" :aria-label="`${rule.label}最少`" type="number" min="0" step="1" placeholder="不限" />
                        <input v-model="item[rule.max]" :aria-label="`${rule.label}最多`" type="number" min="0" step="1" placeholder="不限" />
                      </template>
                    </div>
                  </div>
                </div>
              </div>
            </form>

            <div class="group-list">
              <div v-for="group in activeGroups" :key="group.id" class="group-row">
                <div>
                  <strong>{{ group.name }}</strong>
                  <span>{{ group.years || '-' }}</span>
                </div>
                <p>
                  {{ getGroupLevelSummary(group) }}
                  <span v-if="group.maxMaleTeamsPerUnit"> · 每单位男子团体最多 {{ group.maxMaleTeamsPerUnit }} 支</span>
                  <span v-if="group.maxFemaleTeamsPerUnit"> · 每单位女子团体最多 {{ group.maxFemaleTeamsPerUnit }} 支</span>
                </p>
                <div class="row-actions">
                  <span v-if="isGroupUsed(group.id)" class="used-tag">已报名</span>
                  <template v-if="canAddGroup(activeContest)">
                    <button
                      type="button"
                      class="small-btn"
                      :disabled="!canChangeGroup(group)"
                      :title="canChangeGroup(group) ? '' : '不能修改'"
                      @click="openEditGroup(group)"
                    >
                      修改
                    </button>
                    <button
                      type="button"
                      class="small-btn danger"
                      :disabled="!canChangeGroup(group)"
                      :title="canChangeGroup(group) ? '' : '不能删除'"
                      @click="deleteGroup(group)"
                    >
                      删除
                    </button>
                  </template>
                </div>
              </div>
              <p v-if="!activeGroups.length" class="empty-tip">该项目暂无组别</p>
            </div>
          </template>

          <p v-else class="empty-tip">请选择或新增一个竞赛项目</p>
        </main>
        <footer v-if="showGroupForm && !showProjectForm && activeContest" class="form-actions group-form-actions">
          <button type="button" class="small-btn" @click="showGroupForm = false">取消</button>
          <button type="submit" :form="groupFormId" class="small-btn primary" :disabled="loading">保存组别</button>
        </footer>
      </div>
    </section>
  </div>
</template>

<style scoped>
.config-editor-overlay {
  position: fixed;
  inset: 0;
  z-index: var(--z-modal-nested);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 1rem;
  background: rgba(15, 23, 42, 0.5);
}

.config-editor {
  width: min(1120px, 100%);
  max-height: min(760px, calc(100vh - 2rem));
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 14px;
  overflow: hidden;
  box-shadow: 0 22px 52px rgba(15, 23, 42, 0.22);
}

.config-editor-head {
  padding: 1rem 1.15rem;
  border-bottom: 1px solid rgba(148, 163, 184, 0.22);
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 1rem;
}

.config-editor-head h2,
.config-editor-head p,
.pane-head h3,
.active-project-head h3,
.editor-form h3 {
  margin: 0;
}

.config-editor-head p,
.active-project-head p,
.form-hint,
.empty-tip,
.group-row span {
  color: #64748b;
}

.icon-btn {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  border: 1px solid rgba(148, 163, 184, 0.35);
  background: #fff;
  color: #334155;
  cursor: pointer;
  font-size: 1.45rem;
  line-height: 1;
}

.config-editor-body {
  min-height: 0;
  flex: 1;
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr) auto;
}

.project-pane {
  grid-row: 1 / 3;
  border-right: 1px solid rgba(148, 163, 184, 0.22);
  padding: 0.9rem;
  overflow-y: auto;
}

.pane-head,
.active-project-head,
.form-actions,
.item-editor-head,
.row-actions,
.project-actions {
  display: flex;
  align-items: center;
  gap: 0.65rem;
}

.pane-head,
.active-project-head,
.item-editor-head {
  justify-content: space-between;
}

.project-row {
  width: 100%;
  min-height: 48px;
  margin-top: 0.55rem;
  border: 1px solid rgba(148, 163, 184, 0.28);
  border-radius: 10px;
  background: #fff;
  display: grid;
  grid-template-columns: 58px minmax(0, 1fr) auto;
  gap: 0.55rem;
  align-items: center;
  text-align: left;
  padding: 0.55rem 0.7rem;
  cursor: pointer;
}

.project-row.active {
  border-color: #2563eb;
  background: #eff6ff;
}

.project-row span {
  border-radius: 999px;
  background: #f1f5f9;
  color: #475569;
  padding: 0.22rem 0.52rem;
  font-size: 0.78rem;
  font-weight: 700;
  text-align: center;
}

.project-row em {
  color: #b45309;
  background: #fffbeb;
  font-style: normal;
}

.config-pane {
  min-width: 0;
  min-height: 0;
  overflow-y: auto;
  padding: 1rem;
}

.editor-form {
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 10px;
  padding: 0.9rem;
  background: #f8fafc;
  margin-bottom: 0.9rem;
}

.editor-form label {
  display: grid;
  gap: 0.35rem;
  color: #334155;
  font-weight: 700;
}

.project-code-picker {
  display: grid;
  gap: 0.55rem;
  color: #334155;
  font-weight: 700;
}

.project-code-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.55rem;
}

.project-code-option {
  min-height: 48px;
  border: 1px solid rgba(148, 163, 184, 0.34);
  border-radius: 8px;
  background: #fff;
  color: #1f2937;
  display: grid;
  grid-template-columns: 34px minmax(0, 1fr) auto;
  gap: 0.5rem;
  align-items: center;
  padding: 0.55rem 0.65rem;
  text-align: left;
  cursor: pointer;
}

.project-code-option strong {
  height: 28px;
  border-radius: 6px;
  display: grid;
  place-items: center;
  background: #eef2ff;
  color: #3730a3;
}

.project-code-option span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.project-code-option em {
  border-radius: 999px;
  background: #f1f5f9;
  color: #64748b;
  padding: 0.18rem 0.48rem;
  font-size: 0.76rem;
  font-style: normal;
}

.project-code-option.selected {
  border-color: #2563eb;
  background: #eff6ff;
}

.project-code-option:disabled {
  cursor: not-allowed;
  opacity: 0.48;
}

.age-policy-field {
  margin-top: 0.75rem;
}

.age-policy-field small {
  color: #64748b;
  font-weight: 500;
}

.editor-form input,
.editor-form select {
  height: 38px;
  border: 1px solid rgba(148, 163, 184, 0.42);
  border-radius: 8px;
  background: #fff;
  padding: 0 0.65rem;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.75rem;
  margin-top: 0.75rem;
}

.form-actions {
  justify-content: flex-end;
  margin-top: 0.8rem;
}

.group-form-actions {
  margin-top: 0;
  padding: 0.75rem 1rem;
  border-top: 1px solid #e2e8f0;
  background: #fff;
}

.small-btn {
  min-height: 34px;
  border: 1px solid rgba(148, 163, 184, 0.35);
  border-radius: 8px;
  background: #fff;
  color: #334155;
  font-weight: 700;
  padding: 0.35rem 0.7rem;
  cursor: pointer;
}

.small-btn.primary {
  border-color: #2563eb;
  background: #2563eb;
  color: #fff;
}

.small-btn.danger {
  border-color: #ef4444;
  background: #fff5f5;
  color: #dc2626;
}

.small-btn:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.item-editor {
  margin-top: 0.85rem;
}

.item-columns {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(88px, 0.65fr) minmax(0, 1.35fr) auto;
  gap: 0.55rem;
  align-items: center;
}

.item-columns-head {
  margin-top: 0.7rem;
  padding-bottom: 0.35rem;
  color: #475569;
  font-size: 0.78rem;
  font-weight: 700;
}

.item-columns-head > :last-child {
  width: 3.4rem;
}

.item-row {
  padding: 0.4rem 0;
  border-top: 1px solid #e2e8f0;
}

.item-columns input,
.item-columns select,
.group-form .form-grid input,
.item-rule-panel input {
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
}

.rule-toggle {
  min-width: 0;
  min-height: 38px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.3rem;
  padding: 0.3rem 0.55rem;
  border: 1px solid #cbd5e1;
  border-radius: 8px;
  background: #fff;
  color: #334155;
  text-align: left;
  font-size: 0.82rem;
  cursor: pointer;
}

.rule-toggle span {
  overflow-wrap: anywhere;
}

.rule-toggle svg {
  flex: none;
}

.rule-toggle[aria-expanded='true'] {
  border-color: #93b4f8;
  background: #eff6ff;
}

.rule-toggle[aria-expanded='true'] svg {
  transform: rotate(180deg);
}

.rule-not-applicable {
  color: #64748b;
}

.item-delete {
  min-width: 3.4rem;
  padding-inline: 0.35rem;
  color: #b91c1c;
  white-space: nowrap;
}

.item-rule-panel {
  margin-top: 0.4rem;
  padding: 0.65rem 0.75rem;
  border-radius: 8px;
  background: #f1f5f9;
}

.individual-limit {
  max-width: 240px;
}

.team-rule-grid {
  display: grid;
  grid-template-columns: auto repeat(2, minmax(0, 108px));
  align-items: center;
  justify-content: start;
  gap: 0.35rem 0.65rem;
  color: #334155;
  font-size: 0.82rem;
}

.group-list {
  display: grid;
  gap: 0.65rem;
  margin-top: 0.9rem;
}

.group-row {
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 10px;
  padding: 0.85rem;
  display: grid;
  grid-template-columns: 180px minmax(0, 1fr) auto;
  gap: 0.8rem;
  align-items: center;
}

.group-row p {
  margin: 0;
  color: #334155;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

@media (max-width: 860px) {
  .config-editor-body,
  .form-grid,
  .project-code-grid,
  .group-row {
    grid-template-columns: 1fr;
  }

  .config-editor-body {
    grid-template-rows: auto minmax(0, 1fr) auto;
  }

  .project-pane {
    grid-row: auto;
    max-height: 25vh;
    border-right: 0;
    border-bottom: 1px solid rgba(148, 163, 184, 0.22);
  }
}

@media (max-width: 520px) {
  .config-editor-overlay {
    padding: 0.5rem;
  }

  .config-editor {
    max-height: calc(100vh - 1rem);
  }

  .config-pane,
  .group-form {
    padding: 0.65rem;
  }

  .active-project-head,
  .project-actions {
    flex-wrap: wrap;
  }

  .item-columns {
    grid-template-columns: minmax(0, 1fr) minmax(62px, 0.8fr) minmax(0, 1.2fr) auto;
    gap: 0.3rem;
  }

  .item-columns input,
  .item-columns select,
  .rule-toggle {
    padding-inline: 0.3rem;
  }

  .item-delete,
  .item-columns-head > :last-child {
    min-width: 0;
    width: 2.55rem;
  }

  .item-delete {
    padding-inline: 0.15rem;
    font-size: 0.875rem;
  }

  .rule-toggle span {
    overflow: hidden;
    display: -webkit-box;
    -webkit-box-orient: vertical;
    -webkit-line-clamp: 2;
  }
}
</style>
