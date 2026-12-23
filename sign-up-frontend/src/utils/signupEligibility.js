import { getBirthdateForAgeGroup, getIdCardError } from './idCard.js'
import { normalizeTeamMemberRules } from './projectCatalog.js'

export const ELIGIBILITY_STATUS = Object.freeze({
  ELIGIBLE: 'eligible',
  BLOCKED: 'blocked'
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

  if (duplicate) {
    return makeProjectResult(contest, ELIGIBILITY_STATUS.BLOCKED, {
      reasons: [reason(
        'duplicate',
        contest.deduplicateByMember ? '已有队员报过该项目' : '这个组合已经报过该项目',
        '如需调整组别或级别，请先从报名清单中删除原项目。',
        1
      )],
      eligibleGroups,
      ineligibleGroups
    })
  }

  if (baseReasons.length > 0) {
    return makeProjectResult(contest, ELIGIBILITY_STATUS.BLOCKED, {
      reasons: baseReasons,
      eligibleGroups: [],
      ineligibleGroups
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
      eligibleGroups: [],
      ineligibleGroups
    })
  }

  return makeProjectResult(contest, ELIGIBILITY_STATUS.ELIGIBLE, {
    reasons: [],
    eligibleGroups,
    ineligibleGroups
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

  if (skipEligibility) {
    return {
      group,
      eligible: false,
      reasons: [],
      score: 99,
      eligibleLevels: [],
      ineligibleLevels: []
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
      eligibleLevels.push({ name, rules: '' })
      continue
    }
    const scopeMatched = levelItems.filter(item => allowedScopes.has(normalizeGenderScope(item.genderScope)))
    const passed = scopeMatched.filter(item => signupType !== 'team' || teamRulesSatisfied(item, members))
    if (passed.length > 0) {
      eligibleLevels.push({
        name,
        rules: describeTeamRules(passed[0])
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
  return {
    group,
    eligible: reasons.length === 0 && eligibleLevels.length > 0,
    reasons,
    score: reasonScore(reasons),
    eligibleLevels,
    ineligibleLevels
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
    Boolean(getIdCardError(member?.idCard, member?.identityType))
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

function makeProjectResult(contest, status, { reasons, eligibleGroups, ineligibleGroups }) {
  const eligible = status === ELIGIBILITY_STATUS.ELIGIBLE
  return {
    contest,
    status,
    statusLabel: eligible ? '可以报名' : '当前不可报名',
    shortReason: eligible ? '' : reasons[0]?.summary || '当前不可报名',
    reasons,
    eligibleGroups,
    ineligibleGroups
  }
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
