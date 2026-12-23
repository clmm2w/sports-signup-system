export const aiEventBuilderV2Enabled = import.meta.env?.VITE_AI_EVENT_BUILDER_V2_ENABLED === 'true'
export const aiEventBuilderEnabled = import.meta.env?.VITE_AI_EVENT_BUILDER_ENABLED === 'true'

export const titles = {
  0: '品势 PK', 1: '个人竞技', 8: '个人品势', 9: '团体竞技', 10: '混双', 11: '团体品势',
  12: '击破', 13: '幼儿体适能', 14: '跆拳道舞', 15: '电子竞速'
}
export const isTeam = code => [9, 11, 14].includes(code)

// Project capabilities come from the same catalog used to compile and validate the draft.
// Older drafts and the event audit endpoint do not always include the builder catalog.
export function projectOption(code, options) {
  if (options?.[code]) return options[code]
  return {
    title: titles[code],
    type: code === 10 ? 'mixed' : isTeam(code) ? 'team' : 'individual',
    teamQuota: code === 9 || code === 11,
    separate: ![10, 14].includes(code),
    sharedLabel: ({ 10: '混双', 11: '男女混合', 14: '不限性别' })[code],
    confirmMultiple: code === 15
  }
}

export function availableProjectCodes(draft) {
  const catalog = draft.projectOptions
  return Object.keys(catalog || titles).map(Number)
    .filter(code => (!catalog || catalog[code]?.available) && !draft.plan.projects.some(p => p.code === code))
}

// The server owns the proposed operations. A decision sends only their opaque ID.
export function proposalDecision(id, accept) {
  return {
    message: accept ? '采纳这组修改' : '放弃这组修改',
    edits: [{ field: 'proposal', group: id, value: accept ? 'accept' : 'dismiss' }]
  }
}

// One navigation, one account. Never put a regulation or a prompt in the URL or browser storage.
let attachment
export function queueRegulation(owner, file, prompt) {
  attachment = owner && file ? { owner, file, prompt } : undefined
}
export function takeRegulation(owner) {
  const pending = attachment
  attachment = undefined
  return owner && pending?.owner === owner ? pending : null
}

export const basicFields = {
  name: '赛事名称', host: '主办单位', location: '比赛地点', contact: '联系方式',
  signupStart: '报名开始', signupEnd: '报名截止', gameStart: '比赛开始', gameEnd: '比赛结束'
}
export function countItems(project) {
  return project.groups.reduce((sum, group) => sum + group.male.length + group.female.length + (group.shared?.length || 0), 0)
}

export function entryPolicyText(plan, pending = []) {
  const rules = []
  const unresolved = pending.some(q => q.id.startsWith('eventQuota:')) ||
    Object.entries(plan.answers || {}).some(([key, value]) => key.startsWith('eventQuota:') && value === 'wait')
  if (unresolved) rules.push('全场名额按单位共享或按队计算，待确认')
  if (plan.unitLimit) rules.push('每单位全场最多 ' + plan.unitLimit + ' 人（兼项不重复计数）')
  if (pending.some(q => q.id === 'unitConflict')) rules.push('全场人数上限有冲突，待确认')
  if (pending.some(q => q.id === 'delegationMode')) rules.push('同一单位能否派多队待确认')
  else if (!plan.delegations.length) rules.push('每单位一队')
  else {
    rules.push(plan.maxDelegations ? '每单位最多 ' + plan.maxDelegations + ' 队' : '每单位可派多队，队数不限')
    const limits = plan.delegations
    if (limits.every(limit => limit === limits[0])) {
      if (limits[0] != null) rules.push('每队最多 ' + limits[0] + ' 人')
      else if (!unresolved) rules.push('每队人数不限')
    } else {
      rules.push(limits.map((n, i) => '第 ' + (i + 1) + ' 队' + (n == null ? '不限人数' : '最多 ' + n + ' 人')).join('，'))
      if (limits.length !== plan.maxDelegations) rules.push('后续队沿用最后一队上限')
    }
    if (plan.requirePreviousFull) rules.push('前一队报满才可开下一队')
  }
  return rules.join(' · ')
}

export function projectRule(project, pending = [], answers = {}, options) {
  const rules = []
  const option = projectOption(project.code, options)
  const needsScope = pending.some(q => q.id.startsWith('quota:' + project.code + ':')
    || (option.confirmMultiple && q.id.startsWith('speed:')))
  const pendingMultiple = option.confirmMultiple && pending.some(q => q.id === 'multiple')
  if (option.type === 'mixed') rules.push('一男一女')
  if (option.type === 'team' && !option.separate) rules.push(option.sharedLabel)
  if (project.members) rules.push('每个组合 ' + project.members + ' 人')
  if (project.perUnit) rules.push('每单位共 ' + project.perUnit + ' 人')
  if (project.perDelegation) rules.push('每支代表队共 ' + project.perDelegation + ' 人')
  if (project.perLevel) rules.push('每单位按年龄组、性别和小项分别限 ' + project.perLevel + ' 人')
  if (project.exclusiveGroup) rules.push('“' + project.exclusiveGroup + '”组内项目不可兼报')
  const memberAnswer = answers['member:' + project.code]
  if (pending.some(q => q.id === 'member:' + project.code)) rules.push('换搭档能否再报待确认')
  else if (memberAnswer ? memberAnswer === 'athlete' : project.byMember) rules.push('换搭档仍不能重复报名')
  else if (option.type !== 'individual' && (memberAnswer || project.byMember === false)) rules.push('同一组合限报一次')
  if (pending.some(q => q.id === 'younger:' + project.code)) rules.push('低龄上调待确认')
  else if (answers['younger:' + project.code] === 'anchor') rules.push('允许低龄上调，至少一人符合本组年龄')
  if (needsScope) rules.push('名额按什么范围统计待确认')
  if (pendingMultiple) rules.push('同一人能否兼项待确认')
  else if (!needsScope && option.type === 'individual') rules.push(project.multiple ? '允许兼项' : '每人限 1 项')
  return rules.join(' · ') || '按组别报名'
}

export function asText(value) {
  if (Array.isArray(value)) return value.join('、')
  return String(value ?? '')
}

function delegationText(limits) {
  return limits.map(n => n ?? '不限').join('、')
}

// Compare the editable projection only. Never post the whole draft or its authority fields.
export function planEdits(original, next) {
  const edits = []
  const collect = (a, b, fields, target = {}) => {
    for (const field of fields) {
      const value = asText(b[field]).trim()
      if (asText(a[field]) !== value) edits.push({ ...target, field, value })
    }
  }
  collect(original, next, [...Object.keys(basicFields), 'unitLimit', 'maxDelegations', 'requirePreviousFull', 'reviewNote'])
  const limits = asText(next.delegations).trim()
  if (delegationText(original.delegations) !== limits) edits.push({ field: 'delegations', value: limits })
  for (const project of next.projects) {
    const old = original.projects.find(p => p.code === project.code)
    if (!old) throw new Error('项目列表已变化，请重新打开预览')
    const { code } = project
    collect(old, project, ['perUnit', 'perDelegation', 'perLevel', 'exclusiveGroup', 'byMember', 'members', 'multiple', 'points'], { code })
    for (const group of project.groups) {
      const before = old.groups.find(g => g.name === group.name)
      if (!before) edits.push({ field: 'addGroup', code, value: group.name })
      collect(before || {}, group, ['start', 'end', 'male', 'female', 'shared', 'maleTeams', 'femaleTeams'], { code, group: group.name })
    }
  }
  return edits
}

export function editablePlan(plan) {
  const copy = JSON.parse(JSON.stringify(plan))
  copy.delegations = delegationText(copy.delegations)
  for (const project of copy.projects) {
    project.points = asText(project.points)
    for (const group of project.groups) {
      group.male = asText(group.male)
      group.female = asText(group.female)
      group.shared = asText(group.shared)
    }
  }
  return copy
}
