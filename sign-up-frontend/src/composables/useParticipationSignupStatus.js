export function formatDateTime(value) {
  if (!value) return ''
  return new Date(value).toLocaleString('zh-CN')
}

export function isSignupEnded(event) {
  if (!event?.signupEnd) return false
  const endTime = new Date(event.signupEnd).getTime()
  return Number.isFinite(endTime) && Date.now() > endTime
}

export function signupStatusLabel(status) {
  switch (status) {
    case 'approved':
      return '已通过'
    case 'rejected':
      return '已驳回'
    case 'withdrawn':
      return '已撤回'
    case 'draft':
    case 'incomplete':
      return '未完成报名'
    case 'missed':
      return '未报名已截止'
    default:
      return '待审核'
  }
}

export function signupStatusClass(status) {
  switch (status) {
    case 'approved':
      return 'pass'
    case 'rejected':
    case 'missed':
      return 'reject'
    case 'withdrawn':
    case 'draft':
    case 'incomplete':
      return 'warning'
    default:
      return 'pending'
  }
}

export function buildLatestSignupMap(signups) {
  const signupMap = new Map()
  ;(signups || []).forEach((signup) => {
    const unitId = Number(signup.unitId)
    if (!Number.isFinite(unitId)) return
    const existing = signupMap.get(unitId)
    if (!existing || Number(signup.id) > Number(existing.id)) {
      signupMap.set(unitId, signup)
    }
  })
  return signupMap
}

export function buildParticipationSignupRows({ event, participations, signups, formatSignup }) {
  const signupMap = buildLatestSignupMap(signups)
  const ended = isSignupEnded(event)

  return (participations || [])
    .filter((participation) => participation.status === 'confirmed')
    .map((participation) => {
      const signup = signupMap.get(Number(participation.unitId)) || null
      const formalSignupStatus = signup?.id ? (signup.status || 'pending') : (ended ? 'missed' : 'incomplete')
      const signupRow = signup?.id && typeof formatSignup === 'function' ? formatSignup(signup) : null

      return {
        id: participation.id,
        eventId: participation.eventId,
        eventName: participation.eventName || event?.name || '未知赛事',
        unitId: participation.unitId,
        unitName: participation.unitName || signupRow?.unitName || '未知单位',
        unitArea: participation.unitArea || '',
        unitType: participation.unitType || '',
        confirmedByName: participation.confirmedByName || '',
        confirmedAt: formatDateTime(participation.confirmedAt),
        formalSignupStatus,
        formalSignupLabel: signupStatusLabel(formalSignupStatus),
        formalSignupClass: signupStatusClass(formalSignupStatus),
        signup,
        signupRow,
        signupCreatedAt: signupRow?.createdAt || ''
      }
    })
}
