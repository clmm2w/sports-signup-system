const STORAGE_KEY = 'boyue_auth_user'

function normalizeRegionText(value) {
  const text = String(value || '').trim()
  return /^.+.+/.test(text) ? text : ''
}

export function sanitizeUser(user) {
  if (!user || typeof user !== 'object' || Array.isArray(user)) return null
  const { password, ...normalized } = user
  if (normalized.unit && typeof normalized.unit === 'object') {
    normalized.unit = { ...normalized.unit, area: normalizeRegionText(normalized.unit.area) }
  }
  return normalized
}

export function loadStoredUser(storage) {
  try {
    const raw = storage.getItem(STORAGE_KEY)
    if (!raw) return null
    const user = sanitizeUser(JSON.parse(raw))
    // Rewrite legacy caches immediately so an old password does not persist.
    saveStoredUser(storage, user)
    return user
  } catch {
    return null
  }
}

export function saveStoredUser(storage, user) {
  const sanitized = sanitizeUser(user)
  if (!sanitized) storage.removeItem(STORAGE_KEY)
  else storage.setItem(STORAGE_KEY, JSON.stringify(sanitized))
}
