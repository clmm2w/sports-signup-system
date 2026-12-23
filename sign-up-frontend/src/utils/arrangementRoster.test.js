import test from 'node:test'
import assert from 'node:assert/strict'
import { read, utils } from 'xlsx'
import { buildArrangementRoster } from './arrangementRoster.js'

const detail = {
  id: 1, eventId: 61, status: 'approved', signupType: 'individual',
  participantNumber: '001', athleteName: '张三', athleteGender: '男',
  unitName: '北京队', contestGroupName: '青年男子组', item: '男子54kg级'
}

test('exports approved individual entries across pages as a six-column XLS', async () => {
  const records = [
    ...Array.from({ length: 98 }, (_, i) => ({ ...detail, id: i + 2, signupType: 'team' })),
    { ...detail, id: 100, status: 'pending' },
    { ...detail, id: 101, participantNumber: '010', athleteName: '=1+1' },
    detail
  ]
  const bytes = await buildArrangementRoster(61, async ({ page, size }) => ({
    data: { page, total: records.length, items: records.slice((page - 1) * size, page * size) }
  }))
  assert.equal(Buffer.from(bytes).subarray(0, 8).toString('hex'), 'd0cf11e0a1b11ae1')
  const sheet = read(bytes).Sheets['运动员名单']
  const rows = utils.sheet_to_json(sheet, { header: 1 })
  assert.equal(rows.length, 3)
  assert.deepEqual(rows[0], ['运动员号', '姓名', '性别', '单位简称', '组别', '级别'])
  assert.deepEqual(rows[1], ['001', '张三', '男', '北京队', '青年男子组', '男子54kg级'])
  assert.equal(sheet.B3.t, 's')
  assert.equal(sheet.B3.f, undefined)
})

test('blocks empty, partial and mismatched exports', async () => {
  for (const items of [[], [detail, detail], [{ ...detail, eventId: 62 }]]) {
    await assert.rejects(buildArrangementRoster(61, async () => ({
      data: { page: 1, total: items.length, items }
    })))
  }
})
