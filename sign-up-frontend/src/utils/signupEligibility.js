import { getBirthdateForAgeGroup, getIdCardError } from './idCard.js'
import { normalizeTeamMemberRules } from './projectCatalog.js'

export const ELIGIBILITY_STATUS = Object.freeze({
  ELIGIBLE: 'eligible',
  BLOCKED: 'blocked',
  REVIEW: 'review'
})

const AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR = 'allow_younger_with_anchor'

export function evaluateSignupProjects({
  contests = [],
  groups = [],
  items = [],
  signupType = 'individual',
  members = [],
  duplicateContestIds = []
} = {}) {
  const duplicateIds = new Set(duplicateContestIds.map(Number))
  return contests
    .map(contest => evaluateSignupProject({
      contest,
      groups: groups.filter(group => Number(group.contestId) === Number(contest.id)),
      items,
      signupType,
      members,
      duplicate: duplicateIds.has(Number(contest.id))
    }))
    .filter(Boolean)
}

export function evaluateSignupProject({
  contest,
  groups = [],
  items = [],
  signupType = 'individual',
  members = [],
  duplicate = false
} = {}) {
  if (!contest) return null
  const groupIds = new Set(groups.map(group => Number(group.id)))
  const projectItems = items.filter(item => groupIds.has(Number(item.contestGroupId)))
  if (!isContestRelatedToSignupType(groups, projectItems, signupType)) return null

  const baseReasons = evaluateMemberSelection(signupType, members)
  const basePassedChecks = getMemberSelectionPassedChecks(signupType, members, baseReasons)
  const groupEvaluations = groups.map(group => evaluateSignupGroup({
    contest,
    group,
    items: projectItems.filter(item => Number(item.contestGroupId) === Number(group.id)),
    signupType,
    members,
    skipEligibility: baseReasons.length > 0
  }))
  const eligibleGroups = groupEvaluations.filter(result => result.eligible)
  const ineligibleGroups = groupEvaluations.filter(result => !result.eligible)
  const manualNotes = uniqueStrings(eligibleGroups.flatMap(result => result.manualNotes))

  if (duplicate) {
    return makeProjectResult(contest, ELIGIBILITY_STATUS.BLOCKED, {
      reasons: [reason(
        'duplicate',
        '这个组合已经报过该项目',
        '如需调整组别或级别，请先从报名清单中删除原项目。',
        1
      )],
      suggestion: '先到“已添加项目”中删除原报名项，再重新选择。',
      passedChecks: basePassedChecks,
      eligibleGroups,
      ineligibleGroups,
      manualNotes: []
    })
  }

  if (baseReasons.length > 0) {
    return makeProjectResult(contest, ELIGIBILITY_STATUS.BLOCKED, {
      reasons: baseReasons,
      suggestion: getSuggestion(baseReasons),
      passedChecks: basePassedChecks,
      eligibleGroups: [],
      ineligibleGroups,
      manualNotes: []
    })
  }

  if (eligibleGroups.length === 0) {
    const bestGroups = [...ineligibleGroups]
      .sort((a, b) => a.score - b.score)
      .slice(0, 2)
    const reasons = uniqueReasons(bestGroups.flatMap(result => result.reasons))
    const fallbackReasons = reasons.length > 0
      ? reasons
      : [reason('no-config', '没有匹配的组别或级别', '当前赛事没有为这组成员配置可报名的组别或级别。', 8)]
    return makeProjectResult(contest, ELIGIBILITY_STATUS.BLOCKED, {
      reasons: fallbackReasons,
      suggestion: getSuggestion(fallbackReasons),
      passedChecks: uniqueStrings([
        ...basePassedChecks,
        ...bestGroups.flatMap(result => result.passedChecks || [])
      ]),
      eligibleGroups: [],
      ineligibleGroups,
      manualNotes: []
    })
  }

  if (manualNotes.length > 0) {
    return makeProjectResult(contest, ELIGIBILITY_STATUS.REVIEW, {
      reasons: [],
      suggestion: '系统已核对年龄、人数和性别；请按赛事规程确认以下人工核验事项。',
      passedChecks: uniqueStrings([
        ...basePassedChecks,
        ...eligibleGroups.flatMap(result => result.passedChecks || [])
      ]),
      eligibleGroups,
      ineligibleGroups,
      manualNotes
    })
  }

  return makeProjectResult(contest, ELIGIBILITY_STATUS.ELIGIBLE, {
    reasons: [],
    suggestion: '',
    passedChecks: uniqueStrings([
      ...basePassedChecks,
      ...eligibleGroups.flatMap(result => result.passedChecks || [])
    ]),
    eligibleGroups,
    ineligibleGroups,
    manualNotes: []
  })
}

export function parseGroupYearRange(value) {
  const match = String(value || '').match(/^\s*(\d{4}-\d{1,2}-\d{1,2})\s*至\s*(\d{4}-\d{1,2}-\d{1,2})\s*$/)
  if (!match) return null
  const normalize = date => {
    const [year, month, day] = date.split('-').map(Number)
    const parsed = new Date(Date.UTC(year, month - 1, day))
    if (parsed.getUTCFullYear() !== year || parsed.getUTCMonth() !== month - 1 || parsed.getUTCDate() !== day) {
      return null
    }
    return `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`
  }
  const start = normalize(match[1])
  const end = normalize(match[2])
  if (!start || !end || start > end) return null
  return { start, end }
}

function isUnrestrictedGroupYearRange(value) {
  return String(value || '').trim() === '-'
}

function evaluateSignupGroup({ contest, group, items, signupType, members, skipEligibility }) {
  const configuredItems = items.filter(item => normalizeSignupType(item.signupType) === signupType)
  const allConfiguredItems = items.length > 0
  const manualNotes = collectManualReviewNotes(group, configuredItems)

  if (skipEligibility) {
    return {
      group,
      eligible: false,
      reasons: [],
      score: 99,
      passedChecks: [],
      eligibleLevels: [],
      ineligibleLevels: [],
      manualNotes
    }
  }

  const ageReasons = evaluateGroupAge(contest, group, members, signupType)
  const allowedScopes = getAllowedGenderScopes(signupType, members, contest)
  const levelMap = new Map()

  if (configuredItems.length > 0) {
    configuredItems.forEach(item => {
      splitItems(item.itemName).forEach(levelName => {
        if (!levelMap.has(levelName)) levelMap.set(levelName, [])
        levelMap.get(levelName).push(item)
      })
    })
  } else if (!allConfiguredItems && signupType === 'individual') {
    const member = members[0]
    const legacyItems = member?.gender === '女' ? group.femaleItems : group.maleItems
    splitItems(legacyItems).forEach(levelName => levelMap.set(levelName, []))
  }

  const eligibleLevels = []
  const ineligibleLevels = []
  for (const [name, levelItems] of levelMap.entries()) {
    if (levelItems.length === 0) {
      eligibleLevels.push({ name, rules: '', manualNotes: collectManualReviewNotes(group, [{ itemName: name }]) })
      continue
    }
    const scopeMatched = levelItems.filter(item => allowedScopes.has(normalizeGenderScope(item.genderScope)))
    const passed = scopeMatched.filter(item => signupType !== 'team' || teamRulesSatisfied(item, members))
    if (passed.length > 0) {
      eligibleLevels.push({
        name,
        rules: describeTeamRules(passed[0]),
        manualNotes: collectManualReviewNotes(group, passed)
      })
      continue
    }
    const levelReasons = scopeMatched.length > 0
      ? getBestTeamRuleReasons(scopeMatched, members, group)
      : [getGenderScopeReason(signupType, members, contest, group)]
    ineligibleLevels.push({ name, reasons: uniqueReasons(levelReasons) })
  }

  const configurationReasons = []
  if (allConfiguredItems && configuredItems.length === 0) {
    configurationReasons.push(reason(
      'signup-type',
      `${group.name}未配置${getSignupTypeLabel(signupType)}报名`,
      '请选择其他报名类型或联系赛事方补充项目配置。',
      8
    ))
  } else if (levelMap.size === 0) {
    configurationReasons.push(reason(
      'no-level',
      `${group.name}没有可选级别`,
      '当前赛事未给这个组别配置可报名级别。',
      8
    ))
  } else if (eligibleLevels.length === 0) {
    const bestLevel = [...ineligibleLevels].sort((a, b) => reasonScore(a.reasons) - reasonScore(b.reasons))[0]
    configurationReasons.push(...(bestLevel?.reasons || []))
  }

  const reasons = uniqueReasons([...ageReasons, ...configurationReasons])
  const passedChecks = []
  if (parseGroupYearRange(group.years) && ageReasons.length === 0) {
    passedChecks.push(`${group.name}的年龄条件符合`)
  }
  if (eligibleLevels.length > 0) {
    passedChecks.push(`${group.name}的人数、性别和报名类型符合`)
  }
  return {
    group,
    eligible: reasons.length === 0 && eligibleLevels.length > 0,
    reasons,
    score: reasonScore(reasons),
    passedChecks,
    eligibleLevels,
    ineligibleLevels,
    manualNotes: uniqueStrings([
      ...manualNotes,
      ...eligibleLevels.flatMap(level => level.manualNotes || [])
    ])
  }
}

function evaluateMemberSelection(signupType, members) {
  const reasons = []
  if (members.length === 0) {
    return [reason('members-empty', '请先选择参赛成员', '选择成员后，系统会自动核对年龄、人数和性别。', 1)]
  }

  const incompleteMembers = members.filter(member =>
    !member?.name ||
    !member?.gender ||
    !getBirthdateForAgeGroup(member) ||
    Boolean(getIdCardError(member?.idCard))
  )
  if (incompleteMembers.length > 0) {
    reasons.push(reason(
      'member-info',
      `${joinNames(incompleteMembers)}的资料不完整`,
      '请补全姓名、性别、出生日期和有效证件号后再报名。',
      incompleteMembers.length
    ))
  }

  if (signupType === 'individual' && members.length !== 1) {
    reasons.push(countReason('个人报名需要1名运动员', members.length, 1, 1))
  }
  if (signupType === 'team' && members.length < 2) {
    reasons.push(countReason('团队报名至少需要2名运动员', members.length, 2, null))
  }
  if (signupType === 'mixed') {
    if (members.length !== 2) {
      reasons.push(countReason('混双报名需要2名运动员', members.length, 2, 2))
    }
    const male = members.filter(member => member.gender === '男').length
    const female = members.filter(member => member.gender === '女').length
    if (male !== 1 || female !== 1) {
      reasons.push(reason(
        'mixed-gender',
        '混双需要1名男运动员和1名女运动员',
        `当前选择：男${male}人、女${female}人。`,
        Math.abs(male - 1) + Math.abs(female - 1)
      ))
    }
  }
  return uniqueReasons(reasons)
}

function getMemberSelectionPassedChecks(signupType, members, reasons) {
  if (members.length === 0) return []
  const codes = new Set(reasons.map(item => item.code))
  const checks = []
  if (!codes.has('member-info')) checks.push('已选成员的姓名、性别、出生日期和证件号完整')
  if (!codes.has('member-count') && !codes.has('mixed-gender')) {
    if (signupType === 'individual') checks.push('个人报名人数符合')
    if (signupType === 'team') checks.push('团队报名基础人数符合')
    if (signupType === 'mixed') checks.push('混双人数和男女组合符合')
  }
  return checks
}

function evaluateGroupAge(contest, group, members, signupType) {
  const range = parseGroupYearRange(group.years)
  if (!range) {
    if (isUnrestrictedGroupYearRange(group.years)) return []
    return [reason(
      'age-config',
      `${group.name}的年龄范围配置不完整`,
      '暂时不能报名该组别，请联系赛事方修正出生日期范围。',
      10
    )]
  }
  const memberDates = members.map(member => ({
    member,
    birthdate: getBirthdateForAgeGroup(member)
  }))
  if (memberDates.some(entry => !entry.birthdate)) return []

  const isMultiPerson = signupType === 'team' || signupType === 'mixed'
  if (isMultiPerson && contest?.agePolicy === AGE_POLICY_ALLOW_YOUNGER_WITH_ANCHOR) {
    const olderMembers = memberDates.filter(entry => entry.birthdate < range.start)
    if (olderMembers.length > 0) {
      return [ageReason(
        'age-older',
        olderMembers,
        group,
        range,
        '年龄超过该组要求，不能下调到低年龄组'
      )]
    }
    const anchors = memberDates.filter(entry => entry.birthdate >= range.start && entry.birthdate <= range.end)
    if (anchors.length === 0) {
      return [reason(
        'age-anchor',
        `${group.name}至少需要1名成员符合本组年龄`,
        `该组要求${formatYearRange(range)}出生；低龄成员可以上调，但必须有至少1名成员处于本年龄组。`,
        members.length
      )]
    }
    return []
  }

  const mismatched = memberDates.filter(entry => entry.birthdate < range.start || entry.birthdate > range.end)
  if (mismatched.length === 0) return []
  return [ageReason('age-strict', mismatched, group, range, '出生日期不在该组范围内')]
}

function ageReason(code, entries, group, range, suffix) {
  const memberText = entries
    .map(({ member, birthdate }) => `${member.name || '未命名'}（${birthdate.slice(0, 4)}年）`)
    .join('、')
  return reason(
    code,
    `${joinNames(entries.map(entry => entry.member))}不符合${group.name}年龄要求`,
    `${memberText}${suffix}；${group.name}要求${formatYearRange(range)}出生。`,
    entries.length,
    entries.map(entry => entry.member.id)
  )
}

function getBestTeamRuleReasons(items, members, group) {
  return items
    .map(item => getTeamRuleReasons(item, members, group))
    .sort((a, b) => reasonScore(a) - reasonScore(b))[0] || []
}

function getTeamRuleReasons(item, members, group) {
  const rules = normalizeTeamMemberRules(item)
  const counts = {
    total: members.length,
    male: members.filter(member => member.gender === '男').length,
    female: members.filter(member => member.gender === '女').length
  }
  const reasons = []
  appendRangeReason(reasons, 'team-count', '总人数', counts.total, rules.minMembers, rules.maxMembers, group)
  appendRangeReason(reasons, 'team-male', '男运动员', counts.male, rules.minMale, rules.maxMale, group)
  appendRangeReason(reasons, 'team-female', '女运动员', counts.female, rules.minFemale, rules.maxFemale, group)
  return reasons
}

function appendRangeReason(target, code, label, actual, min, max, group) {
  if ((min === null || actual >= min) && (max === null || actual <= max)) return
  const required = formatRequiredRange(min, max)
  target.push(reason(
    code,
    `${group.name}${label}需要${required}`,
    `当前${label}${actual}人，要求${required}。`,
    countDistance(actual, min, max)
  ))
}

function getGenderScopeReason(signupType, members, contest, group) {
  const male = members.filter(member => member.gender === '男').length
  const female = members.filter(member => member.gender === '女').length
  if (signupType === 'team' && Number(contest?.projectCode) === 11 && male > 0 && female > 0) {
    return reason(
      'team-same-gender',
      `${group.name}团体品势需要同性别成员`,
      `当前选择男${male}人、女${female}人；请改为全男或全女队伍。`,
      Math.min(male, female)
    )
  }
  return reason(
    'gender-scope',
    `${group.name}没有匹配当前性别组合的级别`,
    `当前选择男${male}人、女${female}人，请查看该组别的男子、女子或混合报名要求。`,
    5
  )
}

function collectManualReviewNotes(group, items) {
  const text = [group?.name, group?.maleItems, group?.femaleItems, ...items.map(item => item?.itemName)]
    .filter(Boolean)
    .join(' ')
  const notes = []
  if (/体重|重量|公斤|kg|称重/i.test(text)) {
    notes.push('该项目包含体重或总重量限制；系统没有运动员当前体重，请按规程人工确认。')
  }
  if (/替补/.test(text)) {
    notes.push('该项目涉及替补队员；当前系统未区分正式队员和替补，请人工确认。')
  }
  if (/学校|社团/.test(text)) {
    notes.push('该组别涉及学校或社团资格，系统无法自动确认参赛单位是否满足规程要求。')
  }
  return notes
}

function isContestRelatedToSignupType(groups, items, signupType) {
  if (items.some(item => normalizeSignupType(item.signupType) === signupType)) return true
  if (signupType !== 'individual') return false
  return groups.some(group => {
    const groupItems = items.filter(item => Number(item.contestGroupId) === Number(group.id))
    return groupItems.length === 0 && (splitItems(group.maleItems).length > 0 || splitItems(group.femaleItems).length > 0)
  })
}

function getAllowedGenderScopes(signupType, members, contest) {
  const scopes = new Set()
  if (signupType === 'mixed') {
    scopes.add('all')
    scopes.add('mixed')
    return scopes
  }
  const male = members.some(member => member.gender === '男')
  const female = members.some(member => member.gender === '女')
  if (signupType === 'team' && Number(contest?.projectCode) === 11) {
    if (male && female) scopes.add('all')
    else if (male) scopes.add('male')
    else if (female) scopes.add('female')
    return scopes
  }
  scopes.add('all')
  if (male && !female) scopes.add('male')
  if (female && !male) scopes.add('female')
  return scopes
}

function makeProjectResult(contest, status, {
  reasons,
  suggestion,
  passedChecks = [],
  eligibleGroups,
  ineligibleGroups,
  manualNotes
}) {
  const shortReason = status === ELIGIBILITY_STATUS.ELIGIBLE
    ? `找到${eligibleGroups.length}个符合条件的组别`
    : status === ELIGIBILITY_STATUS.REVIEW
      ? manualNotes[0]
      : reasons[0]?.summary || '当前不可报名'
  return {
    contest,
    status,
    selectable: status !== ELIGIBILITY_STATUS.BLOCKED,
    statusLabel: status === ELIGIBILITY_STATUS.ELIGIBLE
      ? '可以报名'
      : status === ELIGIBILITY_STATUS.REVIEW
        ? '需人工确认'
        : '当前不可报名',
    shortReason,
    reasons,
    suggestion,
    passedChecks,
    eligibleGroups,
    ineligibleGroups,
    manualNotes
  }
}

function getSuggestion(reasons) {
  const memberInfo = reasons.find(item => item.code === 'member-info')
  if (memberInfo) return '先补全提示成员的资料，再重新选择项目。'
  const age = reasons.find(item => item.code.startsWith('age-'))
  if (age?.memberIds?.length) return '移出提示的成员，或为他们另选符合出生年份的组别和队伍。'
  if (age) return '调整成员年龄组合，确保至少有成员符合目标组别要求。'
  const count = reasons.find(item => item.code === 'member-count' || item.code === 'team-count')
  if (count) return '按提示增加或移除成员后，系统会立即重新匹配项目。'
  const gender = reasons.find(item => ['mixed-gender', 'team-male', 'team-female', 'team-same-gender', 'gender-scope'].includes(item.code))
  if (gender) return '调整男女人数或改选符合当前性别组合的项目。'
  const duplicate = reasons.find(item => item.code === 'duplicate')
  if (duplicate) return '先从报名清单删除原项目，再重新选择。'
  return '请根据上面的条件调整成员，系统会自动重新计算可报名项目。'
}

function countReason(summary, actual, min, max) {
  return reason(
    'member-count',
    summary,
    `当前已选择${actual}人。`,
    countDistance(actual, min, max)
  )
}

function teamRulesSatisfied(item, members) {
  const rules = normalizeTeamMemberRules(item)
  if (Object.values(rules).every(value => value === null)) return true
  const counts = {
    total: members.length,
    male: members.filter(member => member.gender === '男').length,
    female: members.filter(member => member.gender === '女').length
  }
  return inRange(counts.total, rules.minMembers, rules.maxMembers) &&
    inRange(counts.male, rules.minMale, rules.maxMale) &&
    inRange(counts.female, rules.minFemale, rules.maxFemale)
}

function describeTeamRules(item) {
  const rules = normalizeTeamMemberRules(item)
  const parts = []
  if (rules.minMembers !== null || rules.maxMembers !== null) parts.push(`人数${formatRequiredRange(rules.minMembers, rules.maxMembers)}`)
  if (rules.minMale !== null || rules.maxMale !== null) parts.push(`男${formatRequiredRange(rules.minMale, rules.maxMale)}`)
  if (rules.minFemale !== null || rules.maxFemale !== null) parts.push(`女${formatRequiredRange(rules.minFemale, rules.maxFemale)}`)
  return parts.join('；')
}

function reason(code, summary, detail, score = 1, memberIds = []) {
  return { code, summary, detail, score, memberIds }
}

function uniqueReasons(reasons) {
  const seen = new Set()
  return reasons.filter(item => {
    if (!item) return false
    const key = `${item.code}|${item.summary}|${item.detail}`
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
}

function uniqueStrings(values) {
  return Array.from(new Set(values.filter(Boolean)))
}

function reasonScore(reasons) {
  if (!reasons || reasons.length === 0) return 0
  return reasons.reduce((total, item) => total + (item.score || 1), 0)
}

function countDistance(actual, min, max) {
  if (min !== null && actual < min) return min - actual
  if (max !== null && actual > max) return actual - max
  return 0
}

function inRange(value, min, max) {
  if (min !== null && value < min) return false
  return max === null || value <= max
}

function formatRequiredRange(min, max) {
  if (min !== null && max !== null && min === max) return `${min}人`
  if (min !== null && max !== null) return `${min}–${max}人`
  if (min !== null) return `不少于${min}人`
  return `不超过${max}人`
}

function formatYearRange(range) {
  const start = range.start.slice(0, 4)
  const end = range.end.slice(0, 4)
  return start === end ? `${start}年` : `${start}–${end}年`
}

function joinNames(members) {
  const names = members.map(member => member?.name || '未命名')
  if (names.length <= 2) return names.join('、')
  return `${names.slice(0, 2).join('、')}等${names.length}人`
}

function splitItems(value) {
  return String(value || '')
    .split(/[,，、;；\n\r]+/)
    .map(item => item.trim())
    .filter(Boolean)
}

function normalizeSignupType(value) {
  return ['team', 'mixed'].includes(value) ? value : 'individual'
}

function normalizeGenderScope(value) {
  return ['male', 'female', 'mixed'].includes(value) ? value : 'all'
}

function getSignupTypeLabel(value) {
  if (value === 'team') return '团队'
  if (value === 'mixed') return '混双'
  return '个人'
}
