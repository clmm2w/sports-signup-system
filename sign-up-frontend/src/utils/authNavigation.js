const ORGANIZER_ROUTE_NAMES = new Set([
  'event-builder',
  'event-builder-v2',
  'sports-meet',
  'organizer-dashboard',
  'organizer-event',
  'organizer-event-home',
  'organizer-arrangement',
  'organizer-signup',
  'organizer-single-signup',
  'organizer-config',
  'organizer-group',
  'organizer-level',
  'admin-personal-info',
])

const REGISTRATION_ROUTE_NAMES = new Set([
  'home',
  'event-detail',
  'profile',
  'unit-detail',
])

export function isUnitAdminUser(user) {
  return user?.role === 'user'
    && !!user?.unitId
    && (user.userType === 'unit_admin' || !user.userType)
}

export function isUnitApplicantUser(user) {
  return user?.role === 'user' && user?.userType === 'unit_applicant'
}

export function isAthleteUser(user) {
  return user?.role === 'user' && user?.userType === 'athlete'
}

export function isBackofficeUser(user) {
  return user?.role === 'admin' || user?.role === 'organizer'
}

export function isAllowedWebUser(user) {
  return isBackofficeUser(user) || isUnitAdminUser(user) || isUnitApplicantUser(user) || isAthleteUser(user)
}

export function getRoleHomePath(user) {
  if (user?.role === 'organizer') return '/admin/org-dashboard'
  if (user?.role === 'admin') return '/admin/dashboard'
  if (isUnitAdminUser(user)) return '/unit-detail'
  if (isUnitApplicantUser(user)) return '/profile'
  if (isAthleteUser(user)) return '/profile'
  return '/login'
}

export function getRegistrationHomePath(user) {
  if (isBackofficeUser(user)) return getRoleHomePath(user)
  return '/'
}

export function isOrganizerRoute(route) {
  return ORGANIZER_ROUTE_NAMES.has(route?.name)
}

export function isRegistrationRoute(route) {
  return REGISTRATION_ROUTE_NAMES.has(route?.name)
}

export function getSafePostLoginRedirect(rawRedirect, user) {
  const defaultPath = getRoleHomePath(user)
  if (!rawRedirect || !rawRedirect.startsWith('/') || rawRedirect.startsWith('//')) {
    return defaultPath
  }
  if (rawRedirect === '/login') return defaultPath

  if (isUnitAdminUser(user)) {
    const allowed = rawRedirect === '/'
      || rawRedirect.startsWith('/events/')
      || rawRedirect.startsWith('/profile')
      || rawRedirect.startsWith('/unit-detail')
    return allowed ? rawRedirect : defaultPath
  }

  if (isUnitApplicantUser(user)) {
    const allowed = rawRedirect === '/'
      || rawRedirect.startsWith('/events/')
      || rawRedirect.startsWith('/profile')
    return allowed ? rawRedirect : defaultPath
  }

  if (isAthleteUser(user)) {
    const allowed = rawRedirect === '/'
      || rawRedirect.startsWith('/events/')
      || rawRedirect.startsWith('/profile')
    return allowed ? rawRedirect : defaultPath
  }

  if (user?.role === 'organizer') {
    const allowed = rawRedirect.startsWith('/admin/org-') || rawRedirect.startsWith('/admin/personal-info')
      || ['/admin/event-builder', '/admin/event-builder-v2'].includes(rawRedirect.split('?')[0])
    return allowed ? rawRedirect : defaultPath
  }

  if (user?.role === 'admin') {
    const allowed = rawRedirect.startsWith('/admin') && !rawRedirect.startsWith('/admin/org-')
    return allowed ? rawRedirect : defaultPath
  }

  return defaultPath
}
