import assert from 'node:assert/strict'
import test from 'node:test'
import { checkRosterPolicy, findExclusiveConflict, getProjectLimit, getSignupEntryLimit, hasDuplicateRoster } from './signupEntryLimits.js'

const group = { id: 7, name: '甲组', maxMaleTeamsPerUnit: 2, maxFemaleTeamsPerUnit: 2 }
const men = [{ gender: '男' }]
const women = [{ gender: '女' }]

function individual(id, gender, item, delegationNo = 1) {
  return {
    signupType: 'individual', contestGroupId: group.id, athleteIds: [id],
    members: [{ gender }], item, delegationNo
  }
}

test('individual level counts distinct eligible athletes across all delegations', () => {
  const items = [
    { contestGroupId: group.id, signupType: 'individual', genderScope: 'male', itemName: '45kg', maxAthletesPerUnit: 3 }
  ]
  const entries = [
    individual(1, '男', '45kg'),
    individual(1, '男', '45kg'),
    individual(2, '男', '45kg'),
    individual(3, '男', '45kg', 2),
    individual(4, '女', '45kg'),
    individual(5, '男', '49kg')
  ]
  const quota = members => getSignupEntryLimit({ group, items, entries, signupType: 'individual', members, itemName: '45kg' })
  assert.deepEqual(quota(men), { label: '甲组男子 45kg', used: 3, maximum: 3, unit: '人' })
  assert.equal(quota(women), null)
  entries.splice(3, 1)
  assert.equal(quota(men).used, 2)
})

test('an all-gender individual limit includes men and women in the same level', () => {
  const items = [
    { contestGroupId: group.id, signupType: 'individual', genderScope: 'all', itemName: '45kg', maxAthletesPerUnit: 3 },
    { contestGroupId: group.id, signupType: 'individual', genderScope: 'male', itemName: '45kg', maxAthletesPerUnit: 2 }
  ]
  const entries = [individual(1, '男', '45kg'), individual(2, '女', '45kg'), individual(3, '女', '45kg')]
  const quota = getSignupEntryLimit({ group, items, entries, signupType: 'individual', members: men, itemName: '45kg' })
  assert.equal(quota.label, '甲组不限性别 45kg')
  assert.equal(quota.used, quota.maximum)
})

test('team limit spans levels in the same group and tracks each gender separately', () => {
  const team = (id, members, item) => ({ id, signupType: 'team', contestGroupId: group.id, members, item })
  const entries = [
    { ...team('existing-a', men, '轻量'), participantId: 20 },
    { ...team('existing-b', men, '混合重量'), participantId: 20 },
    team('draft-a', men, '重量'),
    team('draft-b', women, '重量'),
    team('draft-c', [...men, ...women], '重量'),
    { ...team('another-group', men, '重量'), contestGroupId: 8 }
  ]
  const quota = members => getSignupEntryLimit({ group, items: [], entries, signupType: 'team', members })
  assert.deepEqual(quota(men), { label: '甲组男子团体', used: 2, maximum: 2, unit: '支' })
  assert.deepEqual(quota(women), { label: '甲组女子团体', used: 1, maximum: 2, unit: '支' })
  assert.equal(quota([...men, ...women]), null)
})

test('project cap shares slots across delegations, groups and items', () => {
  const contest = { id: 1, maxAthletesPerUnit: 2 }
  const entries = [
    { contestId: 1, contestGroupId: 7, delegationNo: 1, athleteIds: [1], item: '横踢' },
    { contestId: 1, contestGroupId: 7, delegationNo: 1, athleteIds: [1], item: '双飞踢' },
    { contestId: 1, contestGroupId: 8, delegationNo: 2, athleteIds: [2] },
    { contestId: 2, athleteIds: [3] }
  ]
  assert.equal(getProjectLimit(contest, entries, ['2']).used, 2)
  assert.equal(getProjectLimit(contest, entries, ['2']).exceeded, false)
  assert.equal(getProjectLimit(contest, entries, [3]).exceeded, true)
  assert.equal(getProjectLimit({ id: 1 }, entries), null)
})

test('member-based limits detect a new partner without changing roster-based projects', () => {
  assert.equal(hasDuplicateRoster([1, 2], [2, 3]), false)
  assert.equal(hasDuplicateRoster([1, 2], [2, '1']), true)
  assert.equal(hasDuplicateRoster([1, 2], ['2', 3], true), true)
  assert.equal(hasDuplicateRoster([1, 2, 3], [4, 5, 6], true), false)
})

test('project caps count an athlete once in the correct team and enforce both scopes', () => {
  const contest = { id: 15, maxAthletesPerDelegation: 2, maxAthletesPerUnit: 3 }
  const rows = [
    { contestId: 15, athleteIds: [1, 2] },
    { contestId: '15', delegationNo: 1, athleteIds: [2] },
    { contestId: 15, delegationNo: 2, athleteIds: ['3'] }
  ]
  assert.equal(getProjectLimit(contest, rows, [2], 1).exceeded, false)
  assert.equal(getProjectLimit(contest, rows, [3], 1).scope, '每支代表队')
  assert.equal(getProjectLimit(contest, rows, [3], 1).exceeded, true)
  assert.equal(getProjectLimit(contest, rows, [4], 2).scope, '每单位')
  assert.equal(getProjectLimit(contest, rows, [4], 2).exceeded, true)
  assert.equal(getProjectLimit({ ...contest, maxAthletesPerUnit: null }, rows, [4], '2').exceeded, false)
})

test('mutual exclusion is across contests for an individual, including team members', () => {
  const contests = [{ id: 1, name: '竞技', exclusiveGroup: '比赛' }, { id: 2, name: '品势', exclusiveGroup: '比赛' }, { id: 3, name: '竞速' }]
  const rows = [{ contestId: 1, athleteIds: [1] }, { contestId: 1, athleteIds: [1] },
    { contestId: 2, athleteIds: [2, 3] }, { contestId: 3, athleteIds: [1] }]
  assert.equal(findExclusiveConflict(contests, rows), '')
  assert.match(findExclusiveConflict(contests, [...rows, { contestId: '2', athleteIds: [4, '1'] }]), /竞技.*品势/)
})

test('unit caps, hard team count and filling the previous team are independent', () => {
  const policy = { maxDelegations: 2, requirePreviousFull: true }
  const check = rows => checkRosterPolicy(policy, new Map(rows), () => 30)
  assert.match(check([[1, 29], [2, 1]]), /报满 30/)
  assert.equal(check([[1, 30], [2, 1]]), '')
  assert.match(check([[1, 30], [2, 30], [3, 1]]), /最多可报 2 支/)
  assert.match(checkRosterPolicy({ maxAthletesPerUnit: 12 }, new Map([[1, 12], [2, 1]])), /最多可报 12 名/)
  assert.equal(checkRosterPolicy(undefined, new Map([[1, 30], [2, 30], [3, 1]])), '')
})
