function isGroupedSignupType(type) {
  return type === 'team' || type === 'mixed'
}

function signupTypeLabel(type) {
  if (type === 'team') return '团队'
  if (type === 'mixed') return '混双'
  return '个人'
}

function memberNames(members) {
  return (members || []).map(member => member.name).filter(Boolean).join('、')
}

function flattenCoaches(fullInfo) {
  return ['headCoaches', 'assistantCoaches', 'leaders', 'staff']
    .flatMap(key => fullInfo?.[key] || [])
    .map((coach, index) => ({
      id: coach.id ?? index,
      coachId: coach.id,
      name: coach.name || '未知',
      role: coach.role || '未知',
      idCard: coach.idCard || '未知',
      phone: coach.phone || '未知'
    }))
}

function formatAthletes(fullInfo) {
  return (fullInfo?.athletes || []).map((athlete, index) => {
    const signupType = athlete.signupType || 'individual'
    const groupedSignup = isGroupedSignupType(signupType)
    const members = athlete.members || []
    const names = memberNames(members)
    const participantName = athlete.participantName || ''

    return {
      id: athlete.participantId ?? athlete.id ?? index,
      athleteId: athlete.id,
      signupType,
      delegationNo: athlete.delegationNo || 1,
      delegationName: fullInfo?.delegationEnabled ? (athlete.delegationName || '') : '',
      name: groupedSignup
        ? (participantName || names || athlete.name || '未知')
        : (participantName || athlete.name || '未知'),
      contestName: athlete.contestName || '',
      members,
      memberNames: names,
      idCard: groupedSignup ? '—' : (athlete.idCard || '未知'),
      gender: groupedSignup ? signupTypeLabel(signupType) : (athlete.gender || '未知'),
      phone: groupedSignup ? '—' : (athlete.phone || '未知'),
      athleteNumber: athlete.participantNumber || athlete.athleteNumber || '',
      groupName: athlete.groupName || '未知',
      level: athlete.level || '未知'
    }
  })
}

export function formatSignupFullInfo(fullInfo) {
  return {
    coaches: flattenCoaches(fullInfo),
    athletes: formatAthletes(fullInfo)
  }
}
