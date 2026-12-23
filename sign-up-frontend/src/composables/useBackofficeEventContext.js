const STORAGE_KEY = 'boyue_backoffice_selected_event'

function resolveContextKey(user) {
  const role = user?.role || 'guest'
  const id = user?.id || user?.username || 'default'
  return `${role}:${id}`
}

function readStore() {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_KEY) || '{}') || {}
  } catch {
    return {}
  }
}

function writeStore(store) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(store))
}

export function setBackofficeSelectedEvent(event, user) {
  if (!event?.id) return
  const store = readStore()
  store[resolveContextKey(user)] = {
    id: Number(event.id),
    name: event.name || '',
    registrationMode: event.registrationMode || 'STANDARD',
    role: user?.role || '',
    updatedAt: Date.now()
  }
  writeStore(store)
}

export function getBackofficeSelectedEvent(user) {
  const store = readStore()
  return store[resolveContextKey(user)] || null
}

export function findBackofficeSelectedEvent(events, user) {
  const selected = getBackofficeSelectedEvent(user)
  if (!selected) return null
  return events.find((event) => Number(event.id) === Number(selected.id))
    || events.find((event) => event.name === selected.name)
    || null
}
