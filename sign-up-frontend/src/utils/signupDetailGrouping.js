const SIGNUP_TYPE_ORDER = ['individual', 'mixed', 'team']

export function normalizeSignupType(type) {
  const value = String(type || '').trim().toLowerCase()
  if (value === 'team' || value === 'mixed') return value
  return 'individual'
}

export function getSignupTypeLabel(type) {
  const normalized = normalizeSignupType(type)
  if (normalized === 'team') return '团体'
  if (normalized === 'mixed') return '混双'
  return '个人'
}

export function getMemberNames(members) {
  return (members || [])
    .map(member => member?.name || '')
    .filter(Boolean)
    .join('、')
}

function firstText(...values) {
  for (const value of values) {
    if (value === null || value === undefined) continue
    const text = String(value).trim()
    if (text) return text
  }
  return ''
}

function normalizeAthleteRecord(athlete, index) {
  const signupType = normalizeSignupType(athlete?.signupType)
  const groupedSignup = signupType !== 'individual'
  const memberNames = firstText(athlete?.memberNames, getMemberNames(athlete?.members))
  const participantName = firstText(
    athlete?.participantName,
    athlete?.name,
    groupedSignup ? memberNames : '',
    '未知'
  )

  return {
    ...athlete,
    id: athlete?.id || athlete?.participantId || `${signupType}-${index}`,
    signupType,
    signupTypeLabel: getSignupTypeLabel(signupType),
    name: participantName,
    memberNames,
    projectName: firstText(
      athlete?.contestName,
      athlete?.matchTypeName,
      athlete?.projectName,
      '未归类项目'
    ),
    groupName: firstText(
      athlete?.groupName,
      athlete?.contestGroupName,
      athlete?.levelName,
      '未知组别'
    ),
    level: firstText(
      athlete?.level,
      athlete?.item,
      athlete?.levelRange,
      '未知级别'
    ),
    athleteNumber: firstText(athlete?.athleteNumber, athlete?.participantNumber, '—'),
    gender: groupedSignup ? getSignupTypeLabel(signupType) : firstText(athlete?.gender, athlete?.athleteGender, '未知'),
    idCard: groupedSignup ? '—' : firstText(athlete?.idCard, '未知'),
    phone: groupedSignup ? '—' : firstText(athlete?.phone, '未知')
  }
}

function getOrCreate(map, key, factory) {
  if (!map.has(key)) map.set(key, factory())
  return map.get(key)
}

export function buildSignupDetailGroups(athletes) {
  const projectMap = new Map()

  ;(athletes || []).forEach((athlete, index) => {
    const normalized = normalizeAthleteRecord(athlete, index)
    const project = getOrCreate(projectMap, normalized.projectName, () => ({
      key: normalized.projectName,
      name: normalized.projectName,
      total: 0,
      typeMap: new Map()
    }))
    project.total += 1

    const typeGroup = getOrCreate(project.typeMap, normalized.signupType, () => ({
      key: normalized.signupType,
      type: normalized.signupType,
      label: normalized.signupTypeLabel,
      total: 0,
      levelMap: new Map()
    }))
    typeGroup.total += 1

    const levelKey = `${normalized.groupName} / ${normalized.level}`
    const levelGroup = getOrCreate(typeGroup.levelMap, levelKey, () => ({
      key: `${normalized.signupType}-${levelKey}`,
      groupName: normalized.groupName,
      level: normalized.level,
      label: levelKey,
      total: 0,
      items: []
    }))
    levelGroup.total += 1
    levelGroup.items.push(normalized)
  })

  return Array.from(projectMap.values()).map(project => ({
    key: project.key,
    name: project.name,
    total: project.total,
    types: Array.from(project.typeMap.values())
      .sort((a, b) => SIGNUP_TYPE_ORDER.indexOf(a.type) - SIGNUP_TYPE_ORDER.indexOf(b.type))
      .map(typeGroup => ({
        key: typeGroup.key,
        type: typeGroup.type,
        label: typeGroup.label,
        total: typeGroup.total,
        levels: Array.from(typeGroup.levelMap.values())
      }))
  }))
}
