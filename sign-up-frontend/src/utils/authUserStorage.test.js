import test from 'node:test'
import assert from 'node:assert/strict'
import { loadStoredUser, saveStoredUser, sanitizeUser } from './authUserStorage.js'

function memoryStorage(initial = {}) {
  const values = new Map(Object.entries(initial))
  return {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => values.set(key, value),
    removeItem: key => values.delete(key),
  }
}

const key = 'boyue_auth_user'

test('legacy password is removed from loaded identity and persisted cache', () => {
  const storage = memoryStorage({ [key]: JSON.stringify({ id: 7, password: 'old-secret', role: 'user', unitId: 4 }) })
  assert.deepEqual(loadStoredUser(storage), { id: 7, role: 'user', unitId: 4 })
  assert.equal(storage.getItem(key).includes('old-secret'), false)
  assert.equal(Object.hasOwn(JSON.parse(storage.getItem(key)), 'password'), false)
})

test('fresh API identities never cache passwords and preserve unit details', () => {
  const user = { id: 8, password: 'new-secret', unit: { id: 4, area: ' 浙江省 ' } }
  const storage = memoryStorage()
  saveStoredUser(storage, user)
  assert.deepEqual(loadStoredUser(storage), { id: 8, unit: { id: 4, area: '浙江省' } })
  assert.equal(user.password, 'new-secret', 'does not mutate API payload')
  assert.equal(Object.hasOwn(sanitizeUser(user), 'password'), false)
})

test('invalid identities and logout clear cache', () => {
  const storage = memoryStorage({ [key]: '[]' })
  assert.equal(loadStoredUser(storage), null)
  assert.equal(storage.getItem(key), null)
  saveStoredUser(storage, { id: 8 })
  saveStoredUser(storage, null)
  assert.equal(storage.getItem(key), null)
})
