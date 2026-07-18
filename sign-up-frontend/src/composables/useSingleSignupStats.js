function buildParticipantKey(item) {
  const type = item?.signupType || 'individual'
  const members = (item?.members || [])
    .map(member => member.athleteId || member.id || member.name)
    .filter(Boolean)
    .join(',')
  const athleteId = item?.athleteId || ''
  const name = item?.participantName || item?.athlete || ''
  return `${type}|${members || athleteId}|${name}`
}

export function buildSingleSignupStats(rows) {
  const unitIds = new Set()
  const unitNames = new Set()
  const participantKeys = new Set()
  let individualCount = 0
  let teamMixedCount = 0

  ;(rows || []).forEach((item) => {
    if (item.unitId) {
      unitIds.add(Number(item.unitId))
    } else if (item.unit) {
      unitNames.add(item.unit)
    }

    participantKeys.add(buildParticipantKey(item))

    if (item.signupType === 'team' || item.signupType === 'mixed') {
      teamMixedCount += 1
    } else {
      individualCount += 1
    }
  })

  return {
    totalItems: rows?.length || 0,
    unitCount: unitIds.size + unitNames.size,
    participantCount: participantKeys.size,
    individualCount,
    teamMixedCount
  }
}
