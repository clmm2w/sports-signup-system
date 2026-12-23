import test from 'node:test'
import assert from 'node:assert/strict'
import { entryPolicyText, asText, countItems, editablePlan, isTeam, planEdits, projectRule, queueRegulation,
  takeRegulation, projectOption, availableProjectCodes, proposalDecision } from './eventBuilder.js'

test('builder uses server capabilities for project types and availability', () => {
  const options = {
    1: { available: false, type: 'individual' },
    11: { available: true, type: 'team', teamQuota: true },
    42: { available: true, type: 'mixed', separate: false }
  }
  assert.deepEqual(availableProjectCodes({ plan: { projects: [{ code: 11 }] }, projectOptions: options }), [42])
  assert.equal(projectOption(11, options).teamQuota, true)
  assert.equal(projectRule({ code: 42 }, [], {}, options), '一男一女')
  assert.match(projectRule({ code: 1 }, [{ id: 'quota:1:clauseA:2' }], {}, options), /待确认/)
})

test('undecided shared or per-team quotas are not presented as unlimited', () => {
  const draft = { delegations: [null], maxDelegations: 2 }
  const id = 'eventQuota:origin:8'
  assert.match(entryPolicyText(draft, [{ id }]), /待确认/)
  assert.doesNotMatch(entryPolicyText(draft, [{ id }]), /每队人数不限/)
  assert.match(entryPolicyText({ ...draft, answers: { [id]: 'wait' } }), /待确认/)
  assert.match(entryPolicyText({ ...draft, unitLimit: 8, answers: { [id]: 'unit' } }), /每单位全场最多 8 人/)
})

test('decisions carry a pending proposal reference without copying model operations', () => {
  assert.deepEqual(proposalDecision('review-id', true).edits, [{ field: 'proposal', group: 'review-id', value: 'accept' }])
  assert.deepEqual(proposalDecision('review-id', false).edits, [{ field: 'proposal', group: 'review-id', value: 'dismiss' }])
})
import { consumeAiStream } from './aiStream.js'
import { getSafePostLoginRedirect, isOrganizerRoute } from './authNavigation.js'

function fixture() {
  return {
    name: '跆拳道比赛',
    signupEnd: '2026-12-31T23:59',
    delegations: [30, 30],
    projects: [
      { code: 0, multiple: false, points: [], groups: [] },
      { code: 15, perUnit: 2, multiple: true, points: [9, 7, 5.5, 5.5, 2.5, 2.5, 2.5, 2.5], groups: [
        { name: 'A组', male: ['横踢', '双飞踢'], female: ['横踢', '双飞踢'], shared: [], start: '2011-01-01', end: '2012-12-31' }
      ] }
    ]
  }
}

test('a private review note can be added and cleared independently of registration rules', () => {
  const original = fixture()
  const copy = editablePlan(original)
  copy.reviewNote = ' 到场顺序按签收单核对 '
  assert.deepEqual(planEdits(original, copy), [{ field: 'reviewNote', value: '到场顺序按签收单核对' }])
  original.reviewNote = '到场顺序按签收单核对'
  copy.reviewNote = ''
  assert.deepEqual(planEdits(original, copy), [{ field: 'reviewNote', value: '' }])
})

test('editing a copied plan sends only whitelisted deltas and never modifies its source', () => {
  const original = fixture()
  const copy = editablePlan(original)
  assert.deepEqual(planEdits(original, copy), [])
  Object.assign(copy, { ownerId: 7, eventId: 1, auditStatus: 'approved', name: ' 新赛事 ' })
  copy.projects[1].groups[0].female = '横踢'
  copy.projects[1].multiple = false
  assert.deepEqual(planEdits(original, copy), [
    { field: 'name', value: '新赛事' },
    { field: 'multiple', code: 15, value: 'false' },
    { field: 'female', group: 'A组', code: 15, value: '横踢' }
  ])
  assert.equal(countItems(original.projects[1]), 4)
  assert.equal(asText(original.projects[1].points), '9、7、5.5、5.5、2.5、2.5、2.5、2.5')
})

test('code zero and new groups survive the edit projection', () => {
  const original = fixture()
  const next = editablePlan(original)
  next.projects[0].groups.push({ name: '乙组', start: '2016-01-01', end: '2017-12-31', male: '初级', female: '初级' })
  const edits = planEdits(original, next)
  assert.equal(edits.length, 5)
  assert.deepEqual(edits[0], { field: 'addGroup', code: 0, value: '乙组' })
  assert.ok(edits.every(e => e.code === 0))
  assert.equal(countItems({ groups: [{ male: [], female: [], shared: ['太极五章'] }] }), 1)
})

test('speed limits do not imply a choice until clarified', () => {
  const speed = fixture().projects[1]
  assert.match(projectRule(speed), /每单位共 2 人 · 允许兼项/)
  assert.match(projectRule(speed, [{ id: 'multiple' }]), /待确认/)
  assert.doesNotMatch(projectRule(speed, [{ id: 'speed:2' }]), /允许兼项/)
  assert.equal(isTeam(9), true)
  assert.equal(projectRule({ code: 10 }), '一男一女')
})

test('backoffice routing keeps a private draft for an organizer, never a normal account', () => {
  const path = '/admin/event-builder?draft=test'
  assert.equal(isOrganizerRoute({ name: 'event-builder' }), true)
  assert.equal(getSafePostLoginRedirect(path, { role: 'organizer' }), path)
  assert.notEqual(getSafePostLoginRedirect(path, { role: 'user', userType: 'athlete' }), path)
  assert.notEqual(getSafePostLoginRedirect(path + '-more', { role: 'user' }), path + '-more')
})

test('a regulation selected in the small assistant follows only its owner and only once', () => {
  const file = { name: '规程.pdf' }
  queueRegulation(99, file, '能建吗')
  assert.equal(takeRegulation(10), null)
  queueRegulation(99, file, '能建吗')
  assert.deepEqual(takeRegulation(99), { owner: 99, file, prompt: '能建吗' })
  assert.equal(takeRegulation(99), null)
})

test('stream decoder handles split multibyte Chinese text, CRLF and final events without terminator', async () => {
  const encoded = new TextEncoder().encode('event: meta\r\ndata: "核对年龄"\r\n\r\nevent: done\ndata: {"revision":3}')
  const stream = new ReadableStream({
    start(controller) {
      for (const byte of encoded) controller.enqueue(Uint8Array.of(byte))
      controller.close()
    }
  })
  const events = []
  await consumeAiStream({ body: stream }, { onMeta: v => events.push(v), onDone: v => events.push(v) })
  assert.deepEqual(events, ['核对年龄', { revision: 3 }])
})

test('unlimited delegation slots survive editing and can be changed independently', () => {
  const original = { ...fixture(), delegations: [40, null] }
  const copy = editablePlan(original)
  assert.equal(copy.delegations, '40、不限')
  assert.deepEqual(planEdits(original, copy), [])
  copy.delegations = '35、不限'
  assert.deepEqual(planEdits(original, copy), [{ field: 'delegations', value: '35、不限' }])
})

test('preview describes enforced limits and submits only deliberate policy changes', () => {
  const plan = { ...fixture(), unitLimit: 55, maxDelegations: 2, requirePreviousFull: true }
  assert.match(entryPolicyText(plan), /55 人.*最多 2 队.*30 人.*报满/)
  assert.match(entryPolicyText({ delegations: [null] }), /多队.*不限/)
  assert.match(projectRule({ code: 15, perDelegation: 2 }), /每支代表队共 2 人/)
  assert.match(projectRule({ code: 10 }, [], { 'member:10': 'athlete' }), /换搭档/)
  assert.match(projectRule({ code: 1, exclusiveGroup: '竞技与品势' }), /不可兼报/)
  const copy = editablePlan(plan)
  copy.unitLimit = ''
  copy.requirePreviousFull = false
  copy.projects[1].perDelegation = 2
  assert.deepEqual(planEdits(plan, copy), [
    { field: 'unitLimit', value: '' },
    { field: 'requirePreviousFull', value: 'false' },
    { field: 'perDelegation', code: 15, value: '2' }
  ])
})

test('unresolved scopes are visible without hiding independent caps or settled membership rules', () => {
  const policy = entryPolicyText({ unitLimit: 16, delegations: [] }, [{ id: 'delegationMode' }])
  assert.match(policy, /16 人.*多队待确认/)
  assert.doesNotMatch(policy, /每单位一队/)
  assert.match(entryPolicyText({ delegations: [] }, [{ id: 'unitConflict' }]), /冲突/)
  const rule = projectRule({ code: 12, perUnit: 7 }, [{ id: 'quota:12:3' }])
  assert.match(rule, /7 人.*统计待确认/)
  assert.match(projectRule({ code: 10, byMember: true }, [{ id: 'member:10' }]), /换搭档能否再报待确认/)
  assert.match(projectRule({ code: 11, byMember: false }, [], { 'younger:11': 'anchor' }), /同一组合.*低龄上调/)
  assert.match(projectRule({ code: 12, perLevel: 2 }), /年龄组、性别和小项分别限 2/)
})

test('V2 drafts are backoffice-only and use a separate route', () => {
  const path = '/admin/event-builder-v2?draft=test'
  assert.equal(isOrganizerRoute({ name: 'event-builder-v2' }), true)
  for (const role of ['admin', 'organizer']) assert.equal(getSafePostLoginRedirect(path, { role }), path)
  assert.notEqual(getSafePostLoginRedirect(path, { role: 'user', userType: 'unit_admin', unitId: 1 }), path)
  assert.notEqual(getSafePostLoginRedirect(path.replace('v2', 'v2-extra'), { role: 'organizer' }), path.replace('v2', 'v2-extra'))
})
