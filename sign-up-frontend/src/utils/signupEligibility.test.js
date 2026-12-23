import test from 'node:test'
import assert from 'node:assert/strict'
import { ELIGIBILITY_STATUS, evaluateSignupProjects } from './signupEligibility.js'

function athlete(id, name, gender, birthdate) {
  return {
    id,
    name,
    gender,
    birthdate,
    idCard: makeMainlandId(birthdate, gender)
  }
}

function makeMainlandId(birthdate, gender) {
  const datePart = birthdate.replaceAll('-', '')
  const sequence = gender === '男' ? '081' : '082'
  const body = `330521${datePart}${sequence}`
  const weights = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
  const checksums = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2']
  const sum = body.split('').reduce((total, digit, index) => total + Number(digit) * weights[index], 0)
  return `${body}${checksums[sum % 11]}`
}

function projectFixture({
  projectCode = 9,
  agePolicy = 'strict',
  years = '2014-01-01 至 2015-12-31',
  signupType = 'team',
  genderScope = 'all',
  itemName = '团体项目',
  rules = {}
} = {}) {
  return {
    contests: [{ id: 1, name: '测试团体', projectCode, agePolicy }],
    groups: [{ id: 11, contestId: 1, name: 'C组', years }],
    items: [{
      id: 101,
      contestGroupId: 11,
      signupType,
      genderScope,
      itemName,
      ...rules
    }]
  }
}

function evaluate(fixture, members, options = {}) {
  return evaluateSignupProjects({
    ...fixture,
    signupType: options.signupType || fixture.items[0].signupType,
    members,
    duplicateContestIds: options.duplicateContestIds || []
  })[0]
}

test('uses the event signup birthdate to determine eligible groups', () => {
  const fixture = projectFixture({ projectCode: 1, signupType: 'individual', years: '2013-09-01 至 2015-08-31' })
  const member = athlete(1, '测试运动员', '男', '2010-12-18')

  assert.equal(evaluate(fixture, [member]).status, ELIGIBILITY_STATUS.BLOCKED)
  const eligible = evaluate(fixture, [{ ...member, signupBirthdate: '2013-11-21' }])
  assert.ok(eligible.eligibleGroups.length > 0)
})

test('passport signup uses the roster birthday even when the passport number resembles a mainland ID', () => {
  const fixture = projectFixture({ projectCode: 1, signupType: 'individual', years: '2013-09-01 至 2015-08-31' })
  const member = { ...athlete(1, '测试护照运动员', '男', '2009-12-18'), identityType: 'PASSPORT', birthdate: '2014-01-12' }
  assert.equal(evaluate(fixture, [member]).status, ELIGIBILITY_STATUS.ELIGIBLE)
  assert.equal(evaluate(fixture, [{ ...member, idCard: 'AA-120' }]).status, ELIGIBILITY_STATUS.BLOCKED)
})

test('strict age policy names the member outside the group range', () => {
  const fixture = projectFixture({
    rules: { minMembers: 3, maxMembers: 4, minMale: 2, maxMale: 2, minFemale: 1, maxFemale: 2 }
  })
  const result = evaluate(fixture, [
    athlete(1, '闻一帆', '男', '2014-01-15'),
    athlete(2, '潘正', '男', '2014-09-16'),
    athlete(3, '叶雨萌', '女', '2015-03-20'),
    athlete(4, '邵依诺', '女', '2016-06-30')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.match(result.shortReason, /邵依诺/)
  assert.match(result.reasons[0].detail, /2014–2015/)
})

test('allow-younger policy accepts younger members when an anchor exists', () => {
  const fixture = projectFixture({
    projectCode: 11,
    agePolicy: 'allow_younger_with_anchor',
    genderScope: 'female',
    rules: { minMembers: 3, maxMembers: 3, minFemale: 3, maxFemale: 3 }
  })
  const result = evaluate(fixture, [
    athlete(1, '甲', '女', '2014-02-01'),
    athlete(2, '乙', '女', '2016-02-01'),
    athlete(3, '丙', '女', '2017-02-01')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.ELIGIBLE)
})

test('allow-younger policy rejects older members', () => {
  const fixture = projectFixture({
    projectCode: 11,
    agePolicy: 'allow_younger_with_anchor',
    genderScope: 'male',
    rules: { minMembers: 3, maxMembers: 3, minMale: 3, maxMale: 3 }
  })
  const result = evaluate(fixture, [
    athlete(1, '甲', '男', '2013-02-01'),
    athlete(2, '乙', '男', '2014-02-01'),
    athlete(3, '丙', '男', '2015-02-01')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.equal(result.reasons[0].code, 'age-older')
})

test('allow-younger policy requires an anchor member', () => {
  const fixture = projectFixture({
    projectCode: 11,
    agePolicy: 'allow_younger_with_anchor',
    genderScope: 'male',
    rules: { minMembers: 3, maxMembers: 3, minMale: 3, maxMale: 3 }
  })
  const result = evaluate(fixture, [
    athlete(1, '甲', '男', '2016-02-01'),
    athlete(2, '乙', '男', '2016-03-01'),
    athlete(3, '丙', '男', '2017-02-01')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.equal(result.reasons[0].code, 'age-anchor')
})

test('allow-younger policy never relaxes an individual project', () => {
  const fixture = projectFixture({
    projectCode: 8,
    agePolicy: 'allow_younger_with_anchor',
    signupType: 'individual',
    itemName: '个人品势'
  })
  const result = evaluate(fixture, [athlete(1, '甲', '女', '2016-02-01')])

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.equal(result.reasons[0].code, 'age-strict')
})

test('malformed age range blocks signup instead of silently allowing it', () => {
  const fixture = projectFixture({ years: '2014-01-01' })
  const result = evaluate(fixture, [
    athlete(1, '甲', '男', '2014-02-01'),
    athlete(2, '乙', '女', '2015-03-01')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.equal(result.reasons[0].code, 'age-config')
})

test('explicit unrestricted group remains eligible for compatibility', () => {
  const fixture = projectFixture({ years: '-' })
  const result = evaluate(fixture, [
    athlete(1, '甲', '男', '2010-02-01'),
    athlete(2, '乙', '女', '2020-03-01')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.ELIGIBLE)
})

test('team member rules report actual gender counts', () => {
  const fixture = projectFixture({
    rules: { minMembers: 3, maxMembers: 4, minMale: 2, maxMale: 2, minFemale: 1, maxFemale: 2 }
  })
  const result = evaluate(fixture, [
    athlete(1, '甲', '男', '2014-02-01'),
    athlete(2, '乙', '女', '2014-03-01'),
    athlete(3, '丙', '女', '2015-02-01')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.match(result.reasons[0].detail, /当前男运动员1人/)
})

test('mixed signup requires exactly one male and one female', () => {
  const fixture = projectFixture({
    signupType: 'mixed',
    genderScope: 'mixed'
  })
  const result = evaluate(fixture, [
    athlete(1, '甲', '女', '2014-02-01'),
    athlete(2, '乙', '女', '2015-03-01')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.match(result.shortReason, /1名男运动员和1名女运动员/)
})

test('duplicate project is visible but blocked', () => {
  const fixture = projectFixture({
    rules: { minMembers: 3, maxMembers: 3 }
  })
  const result = evaluate(fixture, [
    athlete(1, '甲', '男', '2014-02-01'),
    athlete(2, '乙', '男', '2014-03-01'),
    athlete(3, '丙', '女', '2015-02-01')
  ], { duplicateContestIds: [1] })

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.equal(result.reasons[0].code, 'duplicate')
})

test('weight language alone does not require manual review', () => {
  const fixture = projectFixture({
    itemName: '混合团体竞技（2名男子总重量≤80kg，女子仅报一人≤39kg）',
    rules: { minMembers: 3, maxMembers: 4, minMale: 2, maxMale: 2, minFemale: 1, maxFemale: 2 }
  })
  const result = evaluate(fixture, [
    athlete(1, '甲', '男', '2014-02-01'),
    athlete(2, '乙', '男', '2014-03-01'),
    athlete(3, '丙', '女', '2015-02-01')
  ])

  assert.equal(result.status, ELIGIBILITY_STATUS.ELIGIBLE)
})

test('school and club group names do not change team eligibility', () => {
  const fixture = projectFixture({ itemName: '团体品势（含替补）' })
  fixture.groups[0].name = '少儿甲组'
  fixture.groups.push({ ...fixture.groups[0], id: 12, name: '小学社团A组' })
  fixture.items.push({ ...fixture.items[0], id: 102, contestGroupId: 12, itemName: '学校团体品势' })
  const members = [
    athlete(1, '甲', '男', '2014-02-01'),
    athlete(2, '乙', '女', '2015-02-01')
  ]

  const eligible = evaluate(fixture, members)
  assert.equal(eligible.status, ELIGIBILITY_STATUS.ELIGIBLE)
  assert.deepEqual(eligible.eligibleGroups.map(result => result.group.name), ['少儿甲组', '小学社团A组'])

  const blocked = evaluate(fixture, [members[0], athlete(2, '乙', '女', '2016-02-01')])
  assert.equal(blocked.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.equal(blocked.reasons[0].code, 'age-strict')
})

test('missing member information blocks every related project with a clear reason', () => {
  const fixture = projectFixture()
  const incomplete = athlete(1, '甲', '男', '2014-02-01')
  incomplete.idCard = ''
  const result = evaluate(fixture, [incomplete, athlete(2, '乙', '女', '2015-03-01')])

  assert.equal(result.status, ELIGIBILITY_STATUS.BLOCKED)
  assert.equal(result.reasons[0].code, 'member-info')
})
