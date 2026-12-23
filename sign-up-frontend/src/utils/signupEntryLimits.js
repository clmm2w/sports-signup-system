const individualScopes = { 男: 'male', 女: 'female' }
const scopeLabels = { male: '男子', female: '女子', all: '不限性别' }
const teamLimitFields = { 男: 'maxMaleTeamsPerUnit', 女: 'maxFemaleTeamsPerUnit' }

function teamGender(members = []) {
  const gender = members[0]?.gender
  return teamLimitFields[gender] && members.every(member => member.gender === gender) ? gender : ''
}

function positiveLimit(value) {
  const number = Number(value)
  return Number.isInteger(number) && number > 0 ? number : null
}

// The unit's entire draft is counted, including every delegation.
export function getSignupEntryLimit({ group, items, entries, signupType, members, itemName }) {
  if (!group) return null
  const groupEntries = entries.filter(entry =>
    entry.signupType === signupType && Number(entry.contestGroupId) === Number(group.id)
  )

  if (signupType === 'team') {
    const gender = teamGender(members)
    const maximum = positiveLimit(group[teamLimitFields[gender]])
    if (maximum === null) return null
    const teams = groupEntries.filter(entry => teamGender(entry.members) === gender)
    const used = new Set(teams.map(entry => entry.participantId ?? entry.id)).size
    return { label: `${group.name}${gender}子团体`, used, maximum, unit: '支' }
  }

  if (signupType !== 'individual' || !itemName) return null
  const scope = individualScopes[members[0]?.gender]
  const levelEntries = groupEntries.filter(entry => String(entry.item || '').trim() === itemName)
  let tightestLimit = null
  for (const item of items) {
    const maximum = positiveLimit(item.maxAthletesPerUnit)
    if (maximum === null || item.signupType !== 'individual' ||
        Number(item.contestGroupId) !== Number(group.id) || item.itemName !== itemName ||
        (item.genderScope !== 'all' && item.genderScope !== scope)) continue
    const matchingEntries = item.genderScope === 'all'
      ? levelEntries
      : levelEntries.filter(entry => individualScopes[entry.members?.[0]?.gender] === item.genderScope)
    const athleteIds = matchingEntries.map(entry => entry.athleteIds?.[0]).filter(id => id != null)
    const used = new Set(athleteIds.map(Number)).size
    if (!tightestLimit || maximum - used < tightestLimit.maximum - tightestLimit.used) {
      tightestLimit = { label: `${group.name}${scopeLabels[item.genderScope]} ${itemName}`, used, maximum, unit: '人' }
    }
  }
  return tightestLimit
}

export function getProjectLimit(contest, entries, athleteIds = [], delegationNo = 1) {
  const unitLimit = positiveLimit(contest?.maxAthletesPerUnit)
  const teamLimit = positiveLimit(contest?.maxAthletesPerDelegation)
  if (!unitLimit && !teamLimit) return null
  const matches = entries.filter(entry => Number(entry.contestId) === Number(contest.id))
  const usage = (maximum, rows, scope) => {
    const ids = new Set(rows.flatMap(entry => entry.athleteIds || []).map(Number))
    const used = ids.size
    athleteIds.forEach(id => ids.add(Number(id)))
    return { label: contest.name, scope, maximum, used, exceeded: ids.size > maximum }
  }
  const unit = unitLimit && usage(unitLimit, matches, '每单位')
  const team = teamLimit && usage(teamLimit, matches.filter(entry =>
    Number(entry.delegationNo || 1) === Number(delegationNo)), '每支代表队')
  if (!team || unit?.exceeded) return unit
  if (!unit || team.exceeded) return team
  return unit.maximum - unit.used <= team.maximum - team.used ? unit : team
}

// A restriction is shared only by different contests in the same named group.
export function findExclusiveConflict(contests, entries) {
  const restricted = new Map(contests.filter(contest => contest.exclusiveGroup)
    .map(contest => [Number(contest.id), contest]))
  if (!restricted.size) return ''
  const groupMembers = new Map()
  for (const entry of entries) {
    const contest = restricted.get(Number(entry.contestId))
    if (!contest) continue
    if (!groupMembers.has(contest.exclusiveGroup)) groupMembers.set(contest.exclusiveGroup, new Map())
    const members = groupMembers.get(contest.exclusiveGroup)
    for (const id of entry.athleteIds || []) {
      const previous = members.get(Number(id))
      if (previous && previous !== contest) return `同一名运动员不能兼报「${previous.name}」和「${contest.name}」`
      members.set(Number(id), contest)
    }
  }
  return ''
}

export function checkRosterPolicy(policy, counts, getMaximum) {
  const { maxAthletesPerUnit, maxDelegations, requirePreviousFull } = policy || {}
  const total = [...counts.values()].reduce((sum, count) => sum + count, 0)
  if (maxAthletesPerUnit && total > maxAthletesPerUnit)
    return `本场每单位最多可报 ${maxAthletesPerUnit} 名运动员，当前共 ${total} 名（兼项只计一次）`
  for (const no of counts.keys()) {
    if (maxDelegations && no > maxDelegations) return `每单位最多可报 ${maxDelegations} 支代表队`
    if (!requirePreviousFull || no <= 1) continue
    const maximum = getMaximum(no - 1)
    if (maximum && (counts.get(no - 1) || 0) < maximum)
      return `第 ${no - 1} 队须报满 ${maximum} 人才能报第 ${no} 队`
  }
  return ''
}

// Team entries normally use the full roster. Some regulations limit each member
// even if that athlete changes partners.
export function hasDuplicateRoster(existing, selected, byMember = false) {
  const ids = new Set(existing.map(Number))
  if (byMember) return selected.some(id => ids.has(Number(id)))
  return existing.length === selected.length && selected.every(id => ids.has(Number(id)))
}
