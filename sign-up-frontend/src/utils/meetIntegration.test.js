import test from 'node:test'
import assert from 'node:assert/strict'
import { normalizedProjectMapping, canConfirmMeetSync } from './meetIntegration.js'

test('only the previewed project mapping and approved revision can be confirmed', () => {
  const result = { previewId: '123', revision: 5, mappingKey: JSON.stringify(normalizedProjectMapping({ a: 12 })), preview: { errors: [], resetCounts: {} } }
  assert.equal(canConfirmMeetSync(result, { a: '12' }, 5), true)
  assert.equal(canConfirmMeetSync(result, { a: '13' }, 5), false)
  assert.equal(canConfirmMeetSync(result, { a: '12' }, 6), false)
  assert.equal(canConfirmMeetSync({ ...result, preview: { errors: ['冲突'] } }, { a: '12' }, 5), false)
  assert.equal(canConfirmMeetSync({ ...result, preview: { resetCounts: { Score: 1 } } }, { a: '12' }, 5), false)
})
