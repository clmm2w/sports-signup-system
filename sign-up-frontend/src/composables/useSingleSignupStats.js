function normalizeIdentityPart(value) {
  return String(value ?? '').trim().toLowerCase()
}

function buildAthleteKey(athlete, signup) {
  const athleteId = normalizeIdentityPart(athlete?.athleteId)
  if (athleteId) return `athlete:${athleteId}`

  const name = normalizeIdentityPart(athlete?.name)
  if (!name) return ''

  const unitId = normalizeIdentityPart(athlete?.unitId ?? signup?.unitId)
  const unitName = normalizeIdentityPart(athlete?.unit ?? signup?.unit)
  const unitKey = unitId ? `unit:${unitId}` : `unit-name:${unitName}`
  return `${unitKey}|name:${name}`
}

export function buildSingleSignupStats(rows) {
  const unitIds = new Set()
  const unitNames = new Set()
  const athleteKeys = new Set()
  let individualCount = 0
  let teamMixedCount = 0

  ;(rows || []).forEach((item) => {
    if (item.unitId) {
      unitIds.add(Number(item.unitId))
    } else if (item.unit) {
      unitNames.add(item.unit)
    }

    if (item.signupType === 'team' || item.signupType === 'mixed') {
      teamMixedCount += 1
      ;(item.members || []).forEach((member) => {
        const athleteKey = buildAthleteKey(member, item)
        if (athleteKey) athleteKeys.add(athleteKey)
      })
    } else {
      individualCount += 1
      const athleteKey = buildAthleteKey({
        athleteId: item.athleteId,
        name: item.participantName || item.athlete,
        unitId: item.unitId,
        unit: item.unit
      }, item)
      if (athleteKey) athleteKeys.add(athleteKey)
    }
  })

  return {
    unitCount: unitIds.size + unitNames.size,
    athleteCount: athleteKeys.size,
    individualCount,
    teamMixedCount
  }
}
