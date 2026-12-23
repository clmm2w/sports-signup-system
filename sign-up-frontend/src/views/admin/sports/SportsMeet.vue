<script setup>
import { ref, computed, watch, nextTick, onMounted, onBeforeUnmount } from 'vue'
import { ArrowLeft, ArrowRight, Users, Trophy, Flag, ClipboardCheck, Search, Plus, Download, Upload, CheckCircle2 } from '@lucide/vue'
import BrandMark from '../../../components/ui/BrandMark.vue'
import SportsMeetIntegration from '../../../components/SportsMeetIntegration.vue'
import { useRoute, onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import api from '../../../utils/api'
import { useAuth } from '../../../composables/useAuth'
import { setBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { loadXlsx } from '../../../utils/xlsxLoader'
import { parseSportsMeetStudents } from '../../../utils/sportsMeetImport'
import { createSportsMeetId } from '../../../utils/sportsMeetId'
const route = useRoute()
// Pending requests and teardown must keep the scope they started with.
const eventId = route.params.eventId
const routeName = route.name
const routeScope = JSON.stringify([eventId, route.query.unitId, route.query.tab])
const { currentUser } = useAuth()
const draftUserId = currentUser.value?.id
const view = ref(null), roster = ref(null), original = ref(''), busy = ref(false), error = ref(''), notice = ref('')
const saving = ref(false)
let saveTask = null
let disposed = false
let navigationPending = false
const studentTable = ref(null)
const importInput = ref(null)
const contentHeading = ref(null)
const collegeSearch = ref('')
const collegePicker = ref(null)
const matchingColleges = computed(() => (view.value?.units || []).filter(u => u.name.toLowerCase().includes(collegeSearch.value.trim().toLowerCase())))
function closeCollegePicker() { if (collegePicker.value) collegePicker.value.open = false }
function handleCollegePickerFocusOut(event) {
  // Safari does not focus clicked buttons and reports relatedTarget as null.
  // Closing in that case hides the option before its click can select it.
  if (event.relatedTarget && !event.currentTarget.contains(event.relatedTarget)) closeCollegePicker()
}
function handleOutsidePointerDown(event) {
  if (collegePicker.value && !collegePicker.value.contains(event.target)) closeCollegePicker()
}
function addCollege(id) {
  if (readOnly.value || busy.value) return
  if (!roster.value.unitIds.includes(id)) roster.value.unitIds.push(id)
  collegeSearch.value = ''
  closeCollegePicker()
  collegePicker.value?.querySelector('summary')?.focus()
}
function moveCollege(index, offset) {
  if (readOnly.value || busy.value) return
  const ids = [...roster.value.unitIds]
  const target = index + offset
  if (target < 0 || target >= ids.length) return
  const moved = ids[index]
  ids[index] = ids[target]
  ids[target] = moved
  roster.value.unitIds = ids
  exportPreview.value = null
}
const orderReadOnly = computed(() => !manager.value || (view.value?.locked && !admin.value))
async function moveOverviewCollege(unitId, offset) {
  if (busy.value || saving.value || orderReadOnly.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const current = (await api.get(path)).data
    if (current.configRevision !== view.value.configRevision) throw Error('学院配置已更新，请刷新后重试')
    const ids = [...current.roster.unitIds]
    const index = ids.indexOf(unitId), target = index + offset
    if (index < 0 || target < 0 || target >= ids.length) return
    ids[index] = ids[target]; ids[target] = unitId
    current.roster.unitIds = ids
    const data = (await api.put(path, {revision: current.configRevision, roster: current.roster, reason: reason.value.trim() || '调整学院顺序'})).data
    accept(data)
    exportPreview.value = null
    notice.value = '学院顺序已保存'
  } catch (e) { error.value = e.message || '顺序保存失败，请重试' }
  finally { busy.value = false }
}
function removeCollege(id) {
  if (readOnly.value || busy.value) return
  const blocked = collegeRemovalReason(id)
  if (blocked) { error.value = blocked; return }
  roster.value.unitIds = roster.value.unitIds.filter(x => x !== id)
  if (Number(unitId.value) === id) unitId.value = ''
  if (Number(selectedCollege.value) === id) selectedCollege.value = ''
}
const initialTab = ['students', 'individual', 'relays', 'summary', 'review', 'config'].includes(route.query.tab) ? route.query.tab : 'students'
const tab = ref(initialTab), unitId = ref(''), search = ref(''), reason = ref('')
const path = `/event/${eventId}/sports-meet`
const admin = computed(() => currentUser.value?.role === 'admin')
const manager = computed(() => view.value?.manager)
const selectedCollege = ref(route.query.unitId || '')
const overview = ref([]), checkedColleges = ref([]), historyRows = ref([]), showHistory = ref(false), exportPreview = ref(null)
const stateLabel = state => ({draft:'草稿',pending:'待审核',approved:'已通过',rejected:'已驳回',withdrawn:'已撤回'}[state] || state)
const timeLocked = computed(() => !admin.value && (view.value?.locked || !view.value?.started))
const readOnly = computed(() => (tab.value === 'config' ? view.value?.locked && !admin.value : timeLocked.value) || (tab.value !== 'config' && (!view.value?.selectedUnitId || ['pending','approved'].includes(view.value?.status))) || (tab.value === 'config' && !manager.value))
const rulesLocked = computed(() => readOnly.value || overview.value.some(s => ['pending','approved'].includes(s.status)))
function collegeRemovalReason(id) {
  const row = overview.value.find(s => s.unitId === id)
  if (row && ['pending','approved'].includes(row.status)) return '该学院有待审核或已通过报名，请先退回并清理名单'
  if (row && (row.students || row.entries || row.relays)) return '该学院已有学生或接力，请先清理名单'
  return ''
}
const tabs = computed(() => manager.value ? [['students','学生名单'],['individual','个人项目'],['relays','接力报名'],['summary','审核与导出'],['config','赛事配置']] : [['students','学生名单'],['individual','个人项目'],['relays','接力报名'],['review','核对提交']])
async function switchCollege(id) {
  if (busy.value) return
  await finishSaving()
  persistDraft()
  if (dirty.value && !window.confirm('尚有未保存内容，确定切换学院？')) return
  clearTimeout(autoSaveTimer); loaded = false; selectedCollege.value = String(id || ''); exportPreview.value = null; historyRows.value = []; showHistory.value = false
  await load(false)
}
async function switchTab(key) {
  if (key === tab.value || busy.value) return
  const changesScope = key === 'config' || tab.value === 'config'
  if (changesScope) { await finishSaving(); persistDraft() }
  if (changesScope && dirty.value && !window.confirm('尚有未保存内容，确定切换页面？')) return
  tab.value = key
  if (changesScope) await load(false)
  if (key === 'summary') await refreshOverview()
  await nextTick()
  contentHeading.value?.focus({ preventScroll: true })
  if (!manager.value) contentHeading.value?.scrollIntoView({ block: 'start' })
}
async function refreshOverview() { if (manager.value) overview.value = (await api.get(path)).data.submissions }
async function operate(action) {
  if (busy.value || saving.value || dirty.value || !view.value.selectedUnitId) return
  if (action === 'submit' && submitIssues.value.length) { error.value = submitIssues.value[0]; return }
  if (action === 'withdraw' && !window.confirm(view.value.status === 'approved' ? '确认撤回？重新审核通过前不纳入导出；编排系统中的名单需重新导入。' : '撤回待审核名单，返回编辑？')) return
  busy.value = true; error.value = ''
  try { accept((await api.post(`${path}/units/${view.value.selectedUnitId}/${action}`, {revision:view.value.unitRevision,reason:reason.value})).data); notice.value = action === 'submit' ? '已提交' : '已撤回'; await refreshOverview() } catch(e) { error.value = e.message } finally { busy.value = false }
}
async function review(status, rows) {
  if (busy.value || saving.value || !rows.length) return
  let why = ''
  if (status === 'rejected') { why = window.prompt(rows.some(row => row.status === 'approved') ? '填写撤销通过原因（学院可见）。编排系统中的名单需重新导入。' : '填写驳回原因（学院可见）'); if (!why?.trim()) return }
  else if (!window.confirm(`确认通过这 ${rows.length} 个学院的整份报名？`)) return
  busy.value = true; error.value = ''
  try { await api.post(`${path}/review`, {submissions:rows.map(s=>({unitId:s.unitId,revision:s.revision})),status,reason:why}); checkedColleges.value = []; exportPreview.value = null; await load(false); notice.value = '审核已完成。' } catch(e) { error.value=e.message } finally { busy.value = false }
}
async function loadHistory() { try { historyRows.value=(await api.get(`${path}/units/${view.value.selectedUnitId}/history`)).data; showHistory.value=!showHistory.value } catch(e) { error.value=e.message } }
async function previewExport() { try { exportPreview.value=(await api.get(`${path}/export-preview`)).data } catch(e) { error.value=e.message } }

const draftKey = computed(() => `sports-meet-draft:${draftUserId}:${eventId}:${tab.value === 'config' ? 'config' : (view.value?.selectedUnitId || 'overview')}`)
let preserveStoredDraft = false
let autoSaveTimer
let draftTimer
let loaded = false
const draftWarning = ref('')
const saveFailed = ref(false)
function persistDraft() {
  clearTimeout(draftTimer)
  if (!view.value || !roster.value) return
  try {
    if (dirty.value || saving.value) sessionStorage.setItem(draftKey.value, JSON.stringify({sourceId: view.value.sourceId, revision: tab.value === 'config' ? view.value.configRevision : view.value.unitRevision, roster: roster.value, reason: reason.value}))
    else if (!preserveStoredDraft) sessionStorage.removeItem(draftKey.value)
  } catch { draftWarning.value = '浏览器无法暂存未完成内容，请填写完整后再离开页面。' }
}
const dirty = computed(() => roster.value && JSON.stringify(roster.value) !== original.value)
const autoSaveBlocked = computed(() => {
  if (!roster.value || !dirty.value) return ''
  if (readOnly.value) return '当前名单或配置已锁定，无法保存修改'
  if (invalidIndividualEntries.value.length) return '请先核对下方不匹配的个人报名，取消错误项目或修正学生资料'
  if (view.value?.locked && admin.value && !reason.value.trim()) return '请填写本次修改原因'
  if (roster.value.students.some(s => !s.name.trim() || !s.studentNo.trim() || !s.unitId)) return '请补全学生姓名、学号和学院'
  return ''
})
function scheduleAutoSave() {
  clearTimeout(autoSaveTimer)
  if (disposed || navigationPending || !loaded || busy.value || saving.value || saveFailed.value || !dirty.value || autoSaveBlocked.value || readOnly.value) return
  autoSaveTimer = setTimeout(() => { if (!busy.value && dirty.value && !autoSaveBlocked.value) save() }, 1200)
}
const units = computed(() => (roster.value?.unitIds || []).map(id => (view.value?.units || []).find(u => u.id === id)).filter(Boolean))
const selectedStudents = computed(() => (roster.value?.students || []).filter(s => (!unitId.value || s.unitId === Number(unitId.value)) && (!search.value || `${s.name} ${s.studentNo}`.includes(search.value))))
const activeIds = computed(() => new Set([...(roster.value?.entries || []).map(e => e.studentId), ...(roster.value?.relays || []).flatMap(r => r.members)]))
const studentsById = computed(() => new Map((roster.value?.students || []).map(s => [s.id, s])))
const unitName = id => units.value.find(u => u.id === id)?.name || '未选择'
const individual = gender => roster.value.projects.filter(p => p.kind === 'individual' && p.gender === gender)
const relayProjects = computed(() => roster.value?.projects.filter(p => p.kind === 'relay') || [])
const selectedRelays = computed(() => roster.value?.relays.filter(r => !unitId.value || r.unitId === Number(unitId.value)) || [])
const project = id => roster.value.projects.find(p => p.id === id)
const entriesFor = id => roster.value.entries.filter(e => e.studentId === id)
const invalidIndividualEntries = computed(() => (roster.value?.entries || []).flatMap(e => {
  const student = studentsById.value.get(e.studentId)
  const selectedProject = project(e.projectId)
  if (student && selectedProject?.kind === 'individual' && student.gender === selectedProject.gender) return []
  return [{entry: e, label: `${student?.name || '未知学生'}（学号${student?.studentNo || '未填写'}，${student?.gender || '未知性别'}） / ${selectedProject ? `${selectedProject.gender}子${selectedProject.name}` : '已删除项目'}`}]
}))
function removeInvalidEntry(entry) {
  if (readOnly.value || busy.value) return
  roster.value.entries = roster.value.entries.filter(e => e.studentId !== entry.studentId || e.projectId !== entry.projectId)
}

const hasEntry = (sid, pid) => roster.value.entries.some(e => e.studentId === sid && e.projectId === pid)
const countListedStudents = id => roster.value.students.filter(s => s.unitId === id).length
const countUnit = id => roster.value.students.filter(s => s.unitId === id && activeIds.value.has(s.id)).length
const countProject = (uid, pid) => roster.value.entries.filter(e => e.projectId === pid && studentsById.value.get(e.studentId)?.unitId === uid).length
const unassigned = computed(() => (roster.value?.students || []).filter(s => !activeIds.value.has(s.id)))
const submitIssues = computed(() => {
  if (!roster.value) return []
  const issues = []
  if (!activeIds.value.size) issues.push('请至少为一名学生选报个人项目或接力。')
  if (activeIds.value.size > roster.value.config.maxAthletes) issues.push(`参赛人数超过学院上限 ${roster.value.config.maxAthletes} 人，请调整项目报名。`)
  if (roster.value.students.some(s => !s.name.trim() || !s.studentNo.trim() || !s.unitId)) issues.push('学生资料尚未完整，请补全姓名、学号和学院。')
  if (invalidIndividualEntries.value.length) issues.push('个人项目与学生资料不匹配，请返回个人项目调整。')
  if (roster.value.relays.some(r => r.members.length !== 4 || new Set(r.members).size !== 4 || r.members.some(id => { const student = studentsById.value.get(id); return !student || student.unitId !== r.unitId || student.gender !== project(r.projectId)?.gender }))) issues.push('接力队须配齐 4 名同学院、符合项目性别的不同学生。')
  return issues
})
const sectionTitle = computed(() => tabs.value.find(([key]) => key === tab.value)?.[1] || '报名信息')
const previousStep = computed(() => ({ individual: 'students', relays: 'individual', review: 'relays' }[tab.value]))
const nextStep = computed(() => ({ students: 'individual', individual: 'relays', relays: 'review' }[tab.value]))
const stepIcon = key => ({ students: Users, individual: Trophy, relays: Flag, review: ClipboardCheck }[key] || ClipboardCheck)
function accept(data) {
  if (disposed || currentUser.value?.id !== draftUserId || route.name !== routeName
    || JSON.stringify([route.params.eventId, route.query.unitId, route.query.tab]) !== routeScope) return
  // The API roster is JSON data. Reuse its serialized snapshot for an isolated
  // editable copy without requiring the newer structuredClone browser API.
  const snapshot = JSON.stringify(data.roster)
  const editableRoster = JSON.parse(snapshot)
  view.value = data; roster.value = editableRoster; original.value = snapshot
  unitId.value = data.selectedUnitId || ''; selectedCollege.value = String(data.selectedUnitId || selectedCollege.value || '')
  if (!tabs.value.some(([key]) => key === tab.value)) tab.value = 'students'
  if (data.manager) { overview.value = data.submissions; setBackofficeSelectedEvent(data.event, currentUser.value) }
}
async function load(restore = true) {
  busy.value = true; error.value = ''; saveFailed.value = false
  try {
    const data = (await api.get(path, {params: tab.value !== 'config' && selectedCollege.value ? {unitId:selectedCollege.value} : {}})).data
    if (disposed) return
    accept(data)
    let draft
    try { draft = JSON.parse(sessionStorage.getItem(draftKey.value) || 'null') } catch { draftWarning.value = '无法读取浏览器草稿，请检查服务器名单。' }
    if (restore && draft?.roster) {
      if (draft.sourceId === data.sourceId && draft.revision === (tab.value === 'config' ? data.configRevision : data.unitRevision) && !readOnly.value) {
        roster.value = draft.roster
        reason.value = draft.reason || ''
        notice.value = '已恢复上次未完成的内容。'
      } else {
        preserveStoredDraft = true
        draftWarning.value = '服务器名单版本或编辑权限已变化，未自动恢复旧草稿。当前显示服务器名单；旧草稿仍保留在本标签页，继续编辑并保存将替换它。'
      }
    }
  } catch (e) { error.value = e.message } finally { busy.value = false; loaded = !!view.value; scheduleAutoSave() }
}
// Only explicit context changes wait for a pending write. Editing and step navigation stay live.
async function finishSaving() {
  if (!saveTask) return
  busy.value = true
  try { await saveTask } finally { busy.value = false; scheduleAutoSave() }
}
function save() {
  clearTimeout(autoSaveTimer)
  if (saveTask) return saveTask
  if (busy.value || readOnly.value || !dirty.value || autoSaveBlocked.value || disposed) return
  const isConfig = tab.value === 'config'
  const snapshot = JSON.stringify(roster.value)
  const sentReason = reason.value
  const request = {
    revision: isConfig ? view.value.configRevision : view.value.unitRevision,
    roster: JSON.parse(snapshot),
    reason: sentReason,
  }
  const url = isConfig ? path : `${path}/units/${view.value.selectedUnitId}`
  error.value = ''; saveFailed.value = false; saving.value = true
  saveTask = (async () => {
    try {
      const data = (await api.put(url, request)).data
      // The server validates and stores this snapshot verbatim. Never replace the live form:
      // newer keystrokes, selection, focus and filters must survive an older response.
      view.value = data
      exportPreview.value = null
      original.value = snapshot
      if (data.manager) overview.value = data.submissions
      preserveStoredDraft = false
      draftWarning.value = ''
      if (!dirty.value && reason.value === sentReason) reason.value = ''
    } catch (e) {
      saveFailed.value = true
      error.value = `保存失败：${e.message || '网络异常'}，当前编辑内容已保留，请重试。`
    } finally {
      saving.value = false
      saveTask = null
      persistDraft() // Retain newer edits with the acknowledged revision; clear only a clean draft.
      scheduleAutoSave()
    }
  })()
  return saveTask
}
async function addStudent() {
  if (readOnly.value || busy.value) return
  error.value = ''
  if (!units.value.length) {
    if (manager.value) tab.value = 'config'
    notice.value = manager.value ? '请先选择参赛学院' : '本学院无参赛权限，请联系主办方'
    return
  }
  const selectedUnit = units.value.find(u => u.id === Number(unitId.value))
  const studentUnitId = selectedUnit?.id ?? (units.value.length === 1 ? units.value[0].id : null)
  search.value = ''
  if (!selectedUnit) unitId.value = ''
  roster.value.students.push({ id: createSportsMeetId(), name: '', gender: '男', studentNo: '', unitId: studentUnitId })
  notice.value = ''
  await nextTick()
  const input = studentTable.value?.querySelector('tbody tr:last-child input')
  input?.scrollIntoView({ block: 'nearest' })
  input?.focus({ preventScroll: true })
}
function removeStudent(s) {
  if (readOnly.value || busy.value) return
  error.value = ''
  const affectedRelays = roster.value.relays.filter(r => r.members.includes(s.id)).length
  roster.value = {
    ...roster.value,
    students: roster.value.students.filter(x => x.id !== s.id),
    entries: roster.value.entries.filter(e => e.studentId !== s.id),
    relays: roster.value.relays.map(r => ({ ...r, members: r.members.filter(id => id !== s.id) })),
  }
  notice.value = `已从当前名单移除${s.name || '该学生'}及其报名。${affectedRelays ? `涉及 ${affectedRelays} 支接力队，请在提交前补齐成员或删除不参赛的队伍。` : ''}`
}
function toggleEntry(s, p, enabled) { if (enabled) roster.value.entries.push({ studentId: s.id, projectId: p.id }); else roster.value.entries = roster.value.entries.filter(e => e.studentId !== s.id || e.projectId !== p.id) }
function addRelay(p) { if (!unitId.value) { error.value = '请先选择学院'; return } roster.value.relays.push({ id: createSportsMeetId(), unitId: Number(unitId.value), projectId: p.id, members: [] }) }
function member(r, id, checked) { if (checked) r.members.push(id); else r.members = r.members.filter(x => x !== id) }
async function template() {
  try {
    const x = await loadXlsx(); const b = x.utils.book_new()
    const sheet = x.utils.aoa_to_sheet([['姓名', '性别', '学号', '学院']])
    for (let r = 1; r <= 500; r++) sheet[x.utils.encode_cell({ r, c: 2 })] = { t: 's', v: '', z: '@' }
    sheet['!ref'] = 'A1:D501'
    sheet['!cols'] = [{wch:18},{wch:10},{wch:24},{wch:32}]
    x.utils.book_append_sheet(b, sheet, '学生名单'); x.writeFile(b, '运动会学生名单模板.xlsx')
  } catch (e) { error.value = e.message || '模板下载失败，请重试' }
}
async function importStudents(event) {
  error.value = ''; const file = event.target.files?.[0]; if (!file) return
  if (readOnly.value || busy.value) { event.target.value = ''; return }
  clearTimeout(autoSaveTimer)
  busy.value = true
  try {
    if (file.size > 5 * 1024 * 1024) throw Error('文件不能超过5MB')
    if (!units.value.length) throw Error('请先在赛事配置中选择参赛学院')
    const x = await loadXlsx(); const b = x.read(await file.arrayBuffer(), { type: 'array', cellNF: true })
    const added = parseSportsMeetStudents(x, b.Sheets[b.SheetNames[0]], units.value, roster.value.students)
    roster.value.students.push(...added.map(s => ({...s, id: createSportsMeetId()})))
    search.value = ''; unitId.value = view.value.selectedUnitId || ''
    notice.value = `已导入${added.length}名学生。`
  } catch (e) { error.value = e.message || '导入失败，请检查名单格式' } finally { busy.value = false; event.target.value = ''; scheduleAutoSave() }
}
async function download(format = 'review') {
  if (busy.value || !exportPreview.value) return
  if (dirty.value) { error.value = '名单正在更新或尚未填写完整，请稍后再导出'; return }
  busy.value = true
  error.value = ''
  const eventName = (view.value.event.name || '').replace(/[<>:"/\\|?*\u0000-\u001f\u007f]/g, '_').trim().replace(/[. ]+$/, '') || '运动会'
  try { const revision = exportPreview.value.revision; const r = await api.get(`${path}/${format === 'review' ? 'export-review' : 'export'}`, { params: {revision}, responseType: 'blob' }); const url = URL.createObjectURL(r.data); const a = document.createElement('a'); a.href = url; a.download = `${eventName}-${format === 'review' ? '核对名单' : '编排系统文件'}-v${revision}.xlsx`; a.click(); URL.revokeObjectURL(url) } catch (e) { error.value = e.message } finally { busy.value = false }
}
watch([roster, reason], () => {
  clearTimeout(draftTimer)
  draftTimer = setTimeout(persistDraft, 250)
  scheduleAutoSave()
}, { deep: true })
const unload = e => { persistDraft(); if (dirty.value || saving.value) { e.preventDefault(); e.returnValue = '' } }
async function prepareNavigation() {
  if (navigationPending) return false
  navigationPending = true
  clearTimeout(autoSaveTimer)
  let allowed = false
  try {
    await finishSaving()
    persistDraft()
    allowed = !dirty.value || window.confirm('尚有未保存的报名修改，确定离开？')
    return allowed
  } finally {
    navigationPending = false
    if (!allowed) scheduleAutoSave()
  }
}
onBeforeRouteLeave(prepareNavigation)
onBeforeRouteUpdate(to => {
  const nextScope = JSON.stringify([to.params.eventId, to.query.unitId, to.query.tab])
  return nextScope === routeScope ? true : prepareNavigation()
})
onMounted(() => { load(); window.addEventListener('beforeunload', unload); document.addEventListener('pointerdown', handleOutsidePointerDown) })
onBeforeUnmount(() => { disposed = true; persistDraft(); clearTimeout(autoSaveTimer); clearTimeout(draftTimer); window.removeEventListener('beforeunload', unload); document.removeEventListener('pointerdown', handleOutsidePointerDown) })
</script>

<template>
  <section class="meet-workspace" :class="{ 'meet-unit': !manager }" :aria-busy="busy">
    <header v-if="!manager" class="meet-brandbar"><BrandMark compact /><RouterLink to="/unit-detail?tab=signup"><ArrowLeft :size="16" /> 单位报名记录</RouterLink></header>
    <p v-if="error" class="meet-error" role="alert">{{ error }} <button @click="error = ''">关闭</button></p>
    <p v-if="notice" class="meet-notice" role="status">{{ notice }}</p>
    <button v-if="saveFailed" :disabled="busy || saving || readOnly" @click="save">重试保存</button>
    <p v-if="dirty && autoSaveBlocked" class="meet-notice">{{ autoSaveBlocked }}</p>
    <p v-if="draftWarning" class="meet-error" role="alert">{{ draftWarning }}</p>
    <template v-if="view && roster">
      <section v-if="invalidIndividualEntries.length" class="meet-error" aria-label="个人报名冲突">
        <strong>以下个人报名与当前学生资料不匹配</strong>
        <p>请核对性别与项目，取消错误报名。</p>
        <div v-for="item in invalidIndividualEntries" :key="`${item.entry.studentId}:${item.entry.projectId}`" class="meet-toolbar">
          <span>{{ item.label }}</span>
          <button :disabled="readOnly || busy" @click="removeInvalidEntry(item.entry)">取消这条报名</button>
        </div>
      </section>
      <header class="meet-heading">
        <div>
          <component :is="manager ? 'h2' : 'h1'" class="meet-event-title">{{ view.event.name }}</component>
          <p>报名截止 {{ view.event.signupEnd?.replace('T', ' ').slice(0, 16) || '未设置' }} <small v-if="view.event.signupEnd">北京时间</small></p>
        </div>
        <div class="meet-heading-side">
          <span v-if="view.locked" class="meet-status withdrawn">报名已截止</span>
          <span v-else-if="view.started" class="meet-status approved">报名开放中</span>
          <span v-else class="meet-status pending">报名未开始{{ admin ? '' : ' · 名单仅可查看' }}</span>
          <RouterLink v-if="!manager" :to="`/events/${eventId}`">赛事信息与规程 ↗</RouterLink>
        </div>
      </header>
      <p v-if="view.locked && (!manager || admin)">{{ admin ? '截止后修改需填写原因，并重新提交审核' : '如需更正，请联系管理员' }}</p>
      <label v-if="view.locked && admin" class="meet-reason">修改原因 <input v-model="reason" maxlength="500" placeholder="说明本次调整原因" /></label>
      <nav class="meet-tabs" aria-label="运动会报名步骤"><button :disabled="busy" v-for="[key,label] in tabs" :key="key" :aria-current="tab === key ? 'page' : undefined" @click="switchTab(key)"><component :is="stepIcon(key)" :size="18" /><span>{{ label }}</span></button></nav>
      <div v-if="manager && tab !== 'config'" class="meet-toolbar"><label>选择学院 <select :value="selectedCollege" :disabled="busy" @change="switchCollege($event.target.value)"><option value="">请选择学院</option><option v-for="u in overview" :key="u.unitId" :value="u.unitId">{{ u.unitName }} · {{ stateLabel(u.status) }}</option></select></label></div>
      <section v-if="view.selectedUnitId && !['config','summary'].includes(tab)" class="meet-submission">
        <div class="meet-submission-top"><div><strong>{{ unitName(view.selectedUnitId) }}</strong><span class="meet-status" :class="view.status">{{ stateLabel(view.status) }}</span></div><span class="meet-save-state" role="status"><CheckCircle2 :style="{ visibility: !dirty && !busy && !saving ? 'visible' : 'hidden' }" :size="15" />{{ busy ? '正在处理…' : saving ? '正在保存…' : saveFailed ? '保存失败，请重试' : dirty ? '有未保存的修改' : '已保存到云端' }}</span></div>
        <p v-if="view.reason" class="meet-feedback"><strong>审核意见：</strong>{{ view.reason }}</p>
        <div class="meet-metrics"><div><strong>{{ roster.students.length }}</strong><span>已录入学生</span></div><div><strong>{{ activeIds.size }}<small> / {{ roster.config.maxAthletes }}</small></strong><span>实际参赛人数</span></div><div><strong>{{ roster.entries.length }}</strong><span>个人项目报名</span></div><div><strong>{{ roster.relays.length }}</strong><span>接力队伍</span></div></div>
        <div class="meet-submission-actions"><button :disabled="busy" :aria-expanded="showHistory" @click="loadHistory">{{ showHistory ? '收起操作记录' : '审核与操作记录' }}</button><button v-if="['pending','approved'].includes(view.status)" :disabled="busy || timeLocked || (view.locked && admin && !reason.trim())" @click="operate('withdraw')">撤回并编辑</button></div>
        <ol v-if="showHistory" class="meet-history"><li v-for="h in historyRows" :key="h.revision"><span>{{ h.createdAt?.replace('T',' ') }}</span><strong>{{ stateLabel(h.status) }}</strong><span v-if="h.reason">{{ h.reason }}</span></li><li v-if="!historyRows.length">暂无操作记录</li></ol>
      </section>
      <p v-if="manager && !view.selectedUnitId && !['config','summary'].includes(tab)">请选择学院</p>
      <div class="meet-section-heading"><h2 ref="contentHeading" tabindex="-1">{{ sectionTitle }}</h2><label v-if="['students','individual'].includes(tab)" class="meet-search"><Search :size="17" /><input v-model="search" type="search" aria-label="按姓名或学号查找学生" placeholder="查找姓名或学号" /><button v-if="search" @click="search = ''">清空</button></label></div>
      <fieldset :disabled="readOnly || busy" class="meet-body">
        <section v-if="tab === 'students'">
          <div class="meet-toolbar"><button class="meet-primary" @click="addStudent"><Plus :size="16" /> 添加学生</button><button @click="template"><Download :size="16" /> 下载名单模板</button><button @click="importInput?.click()"><Upload :size="16" /> 批量导入名单</button><input ref="importInput" class="meet-hidden-file" type="file" accept=".xlsx,.xls" aria-label="导入学生 Excel 名单" @change="importStudents" /><small>Excel ≤ 5 MB · 学号用文本格式</small></div>
          <div ref="studentTable" class="meet-scroll meet-roster-table"><table><thead><tr><th>姓名</th><th>性别</th><th>学号</th><th>学院</th><th>操作</th></tr></thead><tbody><tr v-for="s in selectedStudents" :key="s.id"><td data-label="姓名"><input v-model.trim="s.name" placeholder="学生姓名" aria-label="姓名" maxlength="50" /></td><td data-label="性别"><select v-model="s.gender" aria-label="性别"><option>男</option><option>女</option></select></td><td data-label="学号"><input v-model.trim="s.studentNo" placeholder="完整学号" aria-label="学号" maxlength="100" /></td><td data-label="学院"><select v-model="s.unitId" aria-label="学院"><option :value="null" disabled>请选择学院</option><option v-for="u in units" :value="u.id" :key="u.id">{{ u.name }}</option></select></td><td><button class="meet-danger" :aria-label="`删除${s.name || '该学生'}`" @click="removeStudent(s)">删除</button></td></tr></tbody></table></div>
          <p v-if="!selectedStudents.length" class="meet-empty">{{ !units.length ? (manager ? '请先配置参赛学院' : '本学院无参赛权限，请联系主办方') : search ? '没有匹配的学生' : '暂无学生' }}</p>
        </section>
        <section v-if="tab === 'individual'">
          <p v-if="!selectedStudents.length" class="meet-empty">{{ search ? '没有匹配的学生' : '请先添加学生' }}</p>
          <article v-for="s in selectedStudents" :key="s.id" class="meet-student"><header><strong>{{ s.name || '未填姓名' }}</strong><span>{{ s.studentNo }} · {{ unitName(s.unitId) }} · 已报{{ entriesFor(s.id).length }}/{{ roster.config.maxIndividual }}项</span></header><p v-if="!individual(s.gender).length" class="meet-help">暂无该性别的个人项目</p><div class="meet-options"><label v-for="p in individual(s.gender)" :key="p.id"><input type="checkbox" :checked="hasEntry(s.id,p.id)" :disabled="!hasEntry(s.id,p.id) && (entriesFor(s.id).length >= roster.config.maxIndividual || countProject(s.unitId,p.id) >= roster.config.maxPerProject)" @change="toggleEntry(s,p,$event.target.checked)" />{{ p.name }} <small>{{ countProject(s.unitId,p.id) >= roster.config.maxPerProject ? '学院名额已满' : `学院 ${countProject(s.unitId,p.id)}/${roster.config.maxPerProject}` }}</small></label></div></article>
        </section>
        <section v-if="tab === 'relays'">
          <p v-if="!relayProjects.length" class="meet-empty">暂无接力项目</p><p v-else-if="!selectedRelays.length" class="meet-empty">暂无接力队</p>
          <div class="meet-toolbar"><button v-for="p in relayProjects" :key="p.id" :disabled="!unitId || roster.relays.filter(r=>r.unitId===Number(unitId)&&r.projectId===p.id).length>=roster.config.maxRelayTeams" @click="addRelay(p)">添加{{ p.gender }}子{{ p.name }}</button></div>
          <article v-for="r in selectedRelays" :key="r.id" class="meet-student"><header><strong>{{ unitName(r.unitId) }} · {{ project(r.projectId)?.gender }}子{{ project(r.projectId)?.name }}</strong><span>已选{{ r.members.length }}/4人</span><button @click="roster.relays = roster.relays.filter(x=>x.id!==r.id)">删除队伍</button></header><p v-if="!roster.students.some(s=>s.unitId===r.unitId && s.gender===project(r.projectId)?.gender)" class="meet-help">暂无符合条件的学生</p><div class="meet-options"><label v-for="s in roster.students.filter(s=>s.unitId===r.unitId && s.gender===project(r.projectId)?.gender)" :key="s.id"><input type="checkbox" :checked="r.members.includes(s.id)" :disabled="!r.members.includes(s.id)&&r.members.length>=4" @change="member(r,s.id,$event.target.checked)" />{{ s.name }} · {{ s.studentNo }}</label></div></article>
        </section>
        <section v-if="tab === 'config'">
          <p v-if="readOnly">当前配置不可修改</p><p v-else-if="rulesLocked">已有待审核或已通过报名，项目和限额已锁定</p><h3>报名限额</h3>
          <div class="meet-options"><label v-for="[key,label] in [['maxAthletes','每学院总人数'],['maxIndividual','每人个人项数'],['maxPerProject','每学院单项人数'],['maxRelayTeams','每学院单项接力队数']]" :key="key">{{ label }} <input v-model.number="roster.config[key]" :disabled="rulesLocked" type="number" min="1" /></label></div>
          <h3>参赛学院</h3>
          <details ref="collegePicker" class="meet-college-picker" @keydown.esc="closeCollegePicker" @focusout="handleCollegePickerFocusOut">
            <summary>选择参赛学院</summary>
            <div class="meet-college-dropdown">
              <input v-model="collegeSearch" type="search" aria-label="搜索学院名称" placeholder="搜索学院名称" :disabled="readOnly || busy" />
              <ul aria-label="可选学院">
                <li v-for="u in matchingColleges" :key="u.id"><button type="button" :disabled="readOnly || busy || roster.unitIds.includes(u.id)" @click="addCollege(u.id)"><span>{{ u.name }}</span><small v-if="roster.unitIds.includes(u.id)">已选择</small></button></li>
              </ul>
              <p v-if="!matchingColleges.length">{{ view.units.length ? '没有找到匹配的学院' : '暂无可选学院' }}</p>
            </div>
          </details>
          <p aria-live="polite">已选择 {{ units.length }} 个学院</p>
          <ul class="meet-selected-colleges" aria-label="已选参赛学院">
            <li v-for="(u, index) in units" :key="u.id"><span>{{ index + 1 }}. {{ u.name }}</span><button type="button" :disabled="readOnly || busy || index === 0" :aria-label="`上移${u.name}`" @click="moveCollege(index, -1)">上移</button><button type="button" :disabled="readOnly || busy || index === units.length - 1" :aria-label="`下移${u.name}`" @click="moveCollege(index, 1)">下移</button><button type="button" :aria-label="`移除${u.name}`" :disabled="!!collegeRemovalReason(u.id)" :title="collegeRemovalReason(u.id) || '移除学院'" @click="removeCollege(u.id)">×</button></li>
          </ul>
          <div class="meet-toolbar"><button type="button" :disabled="readOnly || busy || saving || !dirty || !!autoSaveBlocked" @click="save">保存配置</button><span role="status">{{ saving ? '正在保存…' : dirty ? (autoSaveBlocked || '等待自动保存') : '配置已保存' }}</span></div>
          <h3>比赛项目</h3><fieldset class="meet-body" :disabled="rulesLocked"><button @click="roster.projects.push(...view.templateProjects.filter(p=>!roster.projects.some(x=>x.id===p.id)))">补回模板中未配置的项目</button><div class="meet-options"><label v-for="p in roster.projects" :key="p.id">{{ p.gender }}子 <input v-model.trim="p.name" aria-label="项目名称" /><button @click="roster.projects = roster.projects.filter(x=>x.id!==p.id)">移除</button></label></div></fieldset>
        </section>
      </fieldset>
      <section v-if="tab === 'review' && !manager" class="meet-review">
        <ul v-if="submitIssues.length" class="meet-validation" role="status"><li v-for="issue in submitIssues" :key="issue">{{ issue }}</li></ul>
        <p v-if="unassigned.length" class="meet-help">未选项目，不计入参赛名单（{{ unassigned.length }} 人）：{{ unassigned.map(s => s.name || '未填姓名').join('、') }}。</p>
        <div class="meet-scroll"><table><thead><tr><th>学生</th><th>学号</th><th>个人项目</th><th>接力项目</th></tr></thead><tbody><tr v-for="s in roster.students.filter(s => activeIds.has(s.id))" :key="s.id"><td>{{ s.name }} <small>{{ s.gender }}</small></td><td>{{ s.studentNo }}</td><td>{{ entriesFor(s.id).map(e => project(e.projectId)?.name).join('、') || '—' }}</td><td>{{ roster.relays.filter(r => r.members.includes(s.id)).map(r => project(r.projectId)?.name).join('、') || '—' }}</td></tr></tbody></table></div>
        <p v-if="!activeIds.size" class="meet-empty">暂无参赛学生</p>
      </section>
      <footer v-if="view.selectedUnitId && !['config','summary'].includes(tab)" class="meet-footer">
        <div v-if="!readOnly && (manager || tab === 'review')"><strong>提交名单后进入审核</strong><p v-if="manager && submitIssues.length">{{ submitIssues[0] }}</p></div>
        <div class="meet-footer-buttons"><button v-if="!manager && previousStep" :disabled="busy" @click="switchTab(previousStep)"><ArrowLeft :size="16" /> 上一步</button><button v-if="!readOnly" :disabled="busy || saving || !dirty || !!autoSaveBlocked" @click="save">保存草稿</button><button v-if="!manager && nextStep" class="meet-primary" :disabled="busy" @click="switchTab(nextStep)">下一步：{{ tabs.find(([key]) => key === nextStep)?.[1] }} <ArrowRight :size="16" /></button><button v-if="(manager || tab === 'review') && !['pending','approved'].includes(view.status)" class="meet-primary" :disabled="busy || saving || dirty || timeLocked || !!submitIssues.length || (view.locked && admin && !reason.trim())" @click="operate('submit')">提交整份名单审核</button></div>
      </footer>
      <section v-if="tab === 'summary' && manager" class="meet-body">
        <div class="meet-toolbar"><button :disabled="busy || !checkedColleges.length" @click="review('approved', overview.filter(s=>checkedColleges.includes(s.unitId)))">批量通过</button><button :disabled="busy || !checkedColleges.length" @click="review('rejected', overview.filter(s=>checkedColleges.includes(s.unitId)))">批量驳回</button><button :disabled="busy" @click="previewExport">预览导出范围</button></div>
        <section v-if="exportPreview" class="meet-student">
          <h3>导出预览</h3>
          <p>{{ exportPreview.included.length }}个学院 · {{ exportPreview.athletes }}名学生 · {{ exportPreview.entries }}条个人报名 · {{ exportPreview.relays }}支接力队</p>
          <p>纳入：{{ exportPreview.included.map(s=>s.unitName).join('、') || '无' }}</p>
          <p>未纳入：{{ exportPreview.excluded.map(s=>`${s.unitName}（${stateLabel(s.status)}）`).join('、') || '无' }}</p>
          <div class="meet-toolbar">
            <button class="meet-primary" :disabled="busy || !exportPreview.athletes" @click="download('review')"><Download :size="16" />导出核对名单</button>
            <button :disabled="busy || !exportPreview.athletes" @click="download('exchange')"><Download :size="16" />导出编排系统文件</button>
          </div>
        </section>
        <SportsMeetIntegration :event-id="eventId" :export-preview="exportPreview" />
        <div class="meet-scroll"><table><thead><tr><th>选择</th><th>序号</th><th>学院</th><th>排序</th><th>状态</th><th>学生／参赛</th><th>个人／接力</th><th>原因</th><th>操作</th></tr></thead><tbody>
        <tr v-for="(s, index) in overview" :key="s.unitId"><td><input v-model="checkedColleges" type="checkbox" :value="s.unitId" :disabled="s.status !== 'pending' || busy" /></td><td>{{ index + 1 }}</td><td>{{ s.unitName }}</td><td><div class="meet-order-actions"><button type="button" :disabled="busy || saving || orderReadOnly || index === 0" :aria-label="`上移${s.unitName}`" @click="moveOverviewCollege(s.unitId, -1)">上移</button><button type="button" :disabled="busy || saving || orderReadOnly || index === overview.length - 1" :aria-label="`下移${s.unitName}`" @click="moveOverviewCollege(s.unitId, 1)">下移</button></div></td><td>{{ stateLabel(s.status) }}</td><td>{{ s.students }} / {{ s.athletes }}</td><td>{{ s.entries }} / {{ s.relays }}</td><td>{{ s.reason }}</td><td><button :disabled="busy" @click="tab='students'; switchCollege(s.unitId)">查看名单</button><button v-if="s.status==='pending'" :disabled="busy" @click="review('approved',[s])">通过</button><button v-if="['pending','approved'].includes(s.status)" :disabled="busy" @click="review('rejected',[s])">{{ s.status==='approved' ? '撤销通过' : '驳回' }}</button></td></tr>
        </tbody></table></div>
      </section>

    </template>
    <div v-else class="meet-empty"><p>{{ busy ? '正在加载运动会报名信息…' : '报名信息加载失败' }}</p><button v-if="!busy" @click="load()">重新加载</button></div>
  </section>
</template>

<style scoped>
.meet-workspace{--meet-blue:#2457a7;--meet-ink:#203653;--meet-muted:#69798c;--meet-line:#dce4ed;color:var(--meet-ink);max-width:1280px;margin:auto;padding:28px;font-family:"PingFang SC","Microsoft YaHei",sans-serif;font-size:14px}.meet-unit{max-width:1160px;padding-bottom:48px}.meet-brandbar{display:flex;justify-content:space-between;align-items:center;gap:16px;margin-bottom:30px}.meet-workspace a{color:var(--meet-blue);text-decoration:none;display:inline-flex;align-items:center;gap:8px}.meet-heading{display:flex;align-items:center;justify-content:space-between;gap:24px;padding:24px 28px;border:1px solid #dce5f1;background:#eaf0f8;border-radius:18px}.meet-heading .meet-event-title{font-family:"Avenir Next","PingFang SC",sans-serif;font-size:30px;margin:0 0 12px;letter-spacing:-.03em;overflow-wrap:anywhere}.meet-heading p{margin:0}.meet-heading-side{display:flex;flex-shrink:0;flex-direction:column;gap:20px;align-items:flex-end}.meet-workspace p{line-height:1.8;color:var(--meet-muted)}.meet-workspace button{display:inline-flex;align-items:center;justify-content:center;gap:8px;cursor:pointer;background:white;border:1px solid var(--meet-line);border-radius:8px;padding:10px 15px;font:inherit;color:inherit;min-height:40px;transition:background .15s,border-color .15s}.meet-workspace button:hover:not(:disabled){background:#edf3fb;border-color:#adc2df}.meet-workspace button:disabled{opacity:.45;cursor:not-allowed}.meet-workspace .meet-primary{background:var(--meet-blue);color:white;border-color:var(--meet-blue);font-weight:600}.meet-workspace .meet-primary:hover:not(:disabled){background:#1d478b}.meet-workspace .meet-danger{color:#a93d39}.meet-tabs{display:flex;gap:8px;border-bottom:1px solid var(--meet-line);margin:28px 0 22px;overflow:auto;padding-bottom:12px}.meet-tabs button{flex:1;white-space:nowrap;border-color:transparent;background:transparent;padding:13px 16px;color:var(--meet-muted)}.meet-tabs [aria-current]{color:var(--meet-blue);border-color:#cddcf1;background:#eaf0f8;font-weight:600}.meet-toolbar,.meet-options{display:flex;gap:12px;flex-wrap:wrap;align-items:center;margin:18px 0}.meet-workspace label{display:inline-flex;gap:8px;align-items:center}.meet-workspace input:not([type=checkbox]):not([type=file]),.meet-workspace select{font:inherit;padding:10px 12px;border:1px solid var(--meet-line);border-radius:7px;max-width:100%;box-sizing:border-box;background:white;color:var(--meet-ink);min-height:40px}.meet-workspace input:disabled,.meet-workspace select:disabled{background:#f5f7fa;color:#6b7b8c}.meet-workspace input[type=number]{width:80px}.meet-workspace input[type=checkbox]{accent-color:var(--meet-blue);width:17px;height:17px;flex-shrink:0}.meet-workspace :focus-visible{outline:2px solid var(--meet-blue);outline-offset:3px}.meet-body{border:0;padding:0;min-width:0;margin:0}.meet-body>section{background:white;border:1px solid var(--meet-line);border-radius:14px;padding:4px 22px 18px}.meet-student{border:1px solid var(--meet-line);border-radius:10px;background:white;padding:18px;margin:14px 0}.meet-student header{display:flex;gap:16px;align-items:center;flex-wrap:wrap}.meet-student header>strong{font-size:16px}.meet-student header>button{margin-left:auto}.meet-student span,.meet-workspace small{font-size:12px;color:var(--meet-muted)}.meet-options label{padding:10px 12px;background:#f5f8fc;border:1px solid #e6ecf3;border-radius:8px;min-height:42px;box-sizing:border-box;cursor:pointer}.meet-options label:has(input:checked){border-color:#a8bfdf;background:#eaf1fc;color:var(--meet-blue)}.meet-options label:has(input:disabled):not(:has(input:checked)){color:#8894a4;cursor:not-allowed}.meet-scroll{overflow:auto}.meet-workspace table{border-collapse:collapse;min-width:650px;width:100%;background:white;margin:18px 0;font-variant-numeric:tabular-nums}.meet-workspace th,.meet-workspace td{text-align:left;padding:13px 12px;border-bottom:1px solid var(--meet-line)}.meet-workspace th{background:#f5f8fc;font-size:12px;color:var(--meet-muted);font-weight:500}.meet-workspace td input{width:100%;min-width:120px}.meet-workspace td select{min-width:72px}.meet-workspace h2,.meet-body>section>h3{font-size:18px;margin:20px 0}.meet-workspace .meet-error{background:#fff0ed;border:1px solid #f0c8c2;padding:14px 18px;color:#a33222;border-radius:10px;overflow-wrap:anywhere}.meet-error button{margin-left:10px}.meet-workspace .meet-notice{background:#eaf6ef;border:1px solid #cce6d6;border-radius:10px;padding:14px 18px;color:#246640}.meet-empty{padding:38px 18px;text-align:center;background:#f6f8fb;border:1px dashed #d4deea;border-radius:10px;line-height:1.8}.meet-reason{width:100%;margin:16px 0}.meet-reason input{flex:1}.meet-hidden-file{display:none}.meet-section-heading{display:flex;gap:16px;align-items:center;justify-content:space-between;margin:26px 0 14px}.meet-section-heading h2{margin:0;scroll-margin-top:20px}.meet-search{color:var(--meet-muted)}.meet-search input{width:220px}.meet-workspace .meet-help{font-size:13px;padding:12px 16px;background:#f4f7fb;border-radius:8px}.meet-submission{padding:20px;background:white;border:1px solid var(--meet-line);border-radius:14px}.meet-submission-top{display:flex;justify-content:space-between;align-items:center;gap:18px}.meet-submission-top>div{display:flex;align-items:center;gap:12px}.meet-submission-top strong{font-size:17px}.meet-status{display:inline-flex;align-items:center;white-space:nowrap;font-size:12px;border-radius:6px;padding:5px 10px;background:#edf1f6;color:#617187}.meet-status.approved{background:#e1f2e9;color:#27704f}.meet-status.pending{background:#fff1d8;color:#906514}.meet-status.rejected{background:#ffebe7;color:#a94438}.meet-save-state{min-width:145px;min-height:18px;justify-content:flex-end;white-space:nowrap;display:flex;align-items:center;gap:6px;font-size:12px;color:var(--meet-muted)}.meet-workspace .meet-feedback{color:#9e4539;background:#fff3ef;padding:12px;border-radius:8px}.meet-metrics{display:grid;grid-template-columns:repeat(4,1fr);gap:16px;border-top:1px solid #edf0f5;border-bottom:1px solid #edf0f5;padding:14px 0;margin-top:12px}.meet-metrics>div{display:flex;flex-direction:column;gap:8px;padding-left:18px;border-left:1px solid #edf0f5}.meet-metrics>div:first-child{padding-left:0;border-left:0}.meet-metrics strong{font-size:26px;font-weight:600;line-height:1.2;font-variant-numeric:tabular-nums}.meet-metrics span{font-size:12px;color:var(--meet-muted)}.meet-submission-actions{display:flex;gap:12px;margin-top:14px}.meet-submission-actions button{font-size:12px;padding:6px 10px;min-height:34px}.meet-history{padding:0;list-style:none}.meet-history li{display:flex;gap:18px;flex-wrap:wrap;padding:12px 0;border-bottom:1px solid var(--meet-line);font-size:13px}.meet-review{background:white;padding:24px;border:1px solid var(--meet-line);border-radius:14px}.meet-validation{padding:16px 16px 16px 36px;background:#fff2e4;color:#8b5929;border-radius:8px;line-height:1.9}.meet-footer{position:sticky;bottom:14px;z-index:5;display:flex;justify-content:space-between;align-items:center;gap:20px;padding:18px 22px;margin-top:24px;background:#fff;border:1px solid #d5dfea;border-radius:14px;box-shadow:0 8px 28px #20365312}.meet-footer strong{font-size:13px}.meet-footer p{font-size:12px;margin:5px 0 0;max-width:500px}.meet-footer-buttons{margin-left:auto;display:flex;gap:10px;flex-shrink:0}@media(max-width:700px){.meet-workspace{padding:18px 14px 36px}.meet-heading{align-items:flex-start;padding:22px;flex-direction:column;gap:16px}.meet-heading .meet-event-title{font-size:26px}.meet-heading-side{align-items:center;flex-direction:row;justify-content:space-between;width:100%;font-size:12px}.meet-tabs{gap:4px}.meet-tabs button{flex-direction:column;gap:7px;padding:10px 7px;font-size:12px}.meet-submission{padding:18px}.meet-submission-top{align-items:flex-start;flex-direction:column;gap:10px}.meet-metrics{grid-template-columns:1fr 1fr;gap:22px}.meet-metrics>div:nth-child(3){border-left:0;padding-left:0}.meet-section-heading{align-items:flex-start;flex-direction:column}.meet-search{width:100%}.meet-search input{flex:1;width:0}.meet-body>section{padding:4px 14px 16px}.meet-toolbar{gap:8px}.meet-toolbar small{width:100%}.meet-workspace table{min-width:600px}.meet-footer{position:static;align-items:stretch;flex-direction:column;padding:18px}.meet-footer-buttons{flex-wrap:wrap}.meet-footer-buttons button{flex:1;white-space:nowrap}.meet-review{padding:18px}.meet-options{gap:8px}.meet-options label{font-size:13px}.meet-brandbar{font-size:12px}.meet-student header{gap:8px}.meet-student header>span{width:100%}}@media(prefers-reduced-motion:reduce){.meet-workspace button{transition:none}}
.meet-college-picker{position:relative;width:min(100%,420px);margin:16px 0}.meet-college-picker summary{cursor:pointer;padding:10px 14px;border:1px solid var(--meet-line);border-radius:6px;background:white}.meet-college-dropdown{position:absolute;top:calc(100% + 6px);left:0;right:0;z-index:10;background:white;border:1px solid var(--meet-line);border-radius:8px;padding:12px;box-shadow:0 8px 24px #2534491a}.meet-college-dropdown input{width:100%;box-sizing:border-box}.meet-college-dropdown ul{list-style:none;padding:0;margin:8px 0 0;max-height:240px;overflow:auto}.meet-college-dropdown li button{width:100%;display:flex;justify-content:space-between;gap:12px;text-align:left;border:0}.meet-college-dropdown li button:hover:not(:disabled){background:#edf3fb}.meet-college-dropdown p{margin:12px 0 0}.meet-selected-colleges{list-style:none;display:flex;flex-direction:column;gap:8px;padding:0;margin:12px 0}.meet-selected-colleges li{display:flex;align-items:center;gap:8px;padding:10px 12px;background:#edf3fb;border:1px solid #d5e2f4;border-radius:6px}.meet-selected-colleges li>span{flex:1;min-width:0;overflow-wrap:anywhere}.meet-order-actions{display:flex;gap:6px;white-space:nowrap}.meet-selected-colleges button{flex-shrink:0;padding:4px 8px;background:transparent;border:0;font-size:14px;line-height:1.4}
@media(max-width:700px){.meet-roster-table table{min-width:0;margin:12px 0}.meet-roster-table thead{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%)}.meet-roster-table tbody{display:grid;gap:14px}.meet-roster-table tr{display:grid;grid-template-columns:1fr 90px;border:1px solid var(--meet-line);padding:12px;border-radius:10px;gap:10px}.meet-roster-table td{display:flex;flex-direction:column;gap:6px;padding:0;border:0;min-width:0}.meet-roster-table td::before{content:attr(data-label);font-size:12px;color:var(--meet-muted)}.meet-roster-table td:nth-child(3),.meet-roster-table td:nth-child(4){grid-column:1/-1}.meet-roster-table td:last-child{grid-column:1/-1;align-items:flex-end}.meet-roster-table td:last-child::before{display:none}.meet-roster-table td input{min-width:0}.meet-roster-table td select{width:100%}.meet-roster-table td:last-child button{min-height:36px}}
/* Let the final action row scroll clear of the fixed assistant launcher. */
@media (max-width: 700px) {
  .meet-workspace { padding-bottom: calc(100px + env(safe-area-inset-bottom, 0px)); }
}
</style>
