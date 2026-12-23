import assert from 'node:assert/strict'
import test from 'node:test'
import { signupOverlapsMonth, signupPeriodText, signupTimestamp } from './signupWindow.js'

test('a registration period is visible in every month that accepts entries, including across years', () => {
  const event = { signupStart: '2026-12-19', signupEnd: '2027-02-01' }
  for (const month of ['2026-12', '2027-01', '2027-02']) assert.ok(signupOverlapsMonth(event, month))
  for (const month of ['2026-11', '2027-03']) assert.ok(!signupOverlapsMonth(event, month))
  assert.ok(signupOverlapsMonth({ signupStart: '时间待定' }, '2027-01'))
  assert.ok(!signupOverlapsMonth({ signupStart: '2026-12-19' }, '2027-01'))
})

test('an exact deadline keeps its Beijing hour even in a browser in another time zone', () => {
  assert.equal(signupTimestamp('2027-02-01 00:15:00'), Date.UTC(2027, 0, 31, 16, 15))
  assert.equal(signupTimestamp('2027-06-26T17:30'), Date.UTC(2027, 5, 26, 9, 30))
  assert.ok(Number.isNaN(signupTimestamp(null)))
  assert.equal(signupPeriodText('2027-02-01 08:00:00', '2027-02-06 12:30:00'),
    '2027-02-01 08:00 至 2027-02-06 12:30（北京时间）')
  assert.equal(signupPeriodText(null, '2027-02-06 12:30:00'), '时间待定')
})
