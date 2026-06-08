<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { contestApi, contestGroupApi, contestGroupItemApi, signupApi, signupDetailApi } from '../utils/api'
import {
  FALLBACK_PROJECT_CATALOG,
  getAllowedGenderScopes,
  getAllowedSignupTypeForProject,
  getCatalogItem,
  getGenderScopeLabel,
  getSignupTypeLabel,
  loadProjectCatalog
} from '../utils/projectCatalog'

const props = defineProps({
  visible: Boolean,
  eventId: [Number, String]
})

const emit = defineEmits(['close', 'saved'])

const loading = ref(false)
const catalog = ref(FALLBACK_PROJECT_CATALOG)
const contests = ref([])
const groups = ref([])
const groupItems = ref([])
const activeContestId = ref('')
const usedGroupIds = ref(new Set())
const showProjectForm = ref(false)
const showGroupForm = ref(false)

const projectForm = reactive({
  id: '',
  projectCode: '',
  projectCodes: []
})

const groupForm = reactive({
  id: '',
  contestId: '',
  name: '',
  startDate: '',
  endDate: '',
  items: []
})

const activeContest = computed(() => {
  return contests.value.find(item => Number(item.id) === Number(activeContestId.value)) || null
})

const activeProject = computed(() => getCatalogItem(catalog.value, activeContest.value?.projectCode))
const activeSignupType = computed(() => activeProject.value ? getAllowedSignupTypeForProject(activeProject.value) : '')

const itemsByGroup = computed(() => {
  const map = new Map()
  groupItems.value.forEach(item => {
    const key = Number(item.contestGroupId)
    if (!map.has(key)) map.set(key, [])
    map.get(key).push(item)
  })
  return map
})

const activeGroups = computed(() => {
  if (!activeContest.value) return []
  return groups.value
    .filter(group => Number(group.contestId) === Number(activeContest.value.id))
    .sort((a, b) => String(a.name).localeCompare(String(b.name), 'zh-CN'))
})

const usedContestIds = computed(() => {
  const ids = new Set()
  groups.value.forEach(group => {
    if (usedGroupIds.value.has(Number(group.id))) ids.add(Number(group.contestId))
  })
  return ids
})

const usedProjectCodes = computed(() => {
  return new Set(contests.value
    .filter(contest => !projectForm.id || Number(contest.id) !== Number(projectForm.id))
    .map(contest => contest.projectCode)
    .filter(code => code !== null && code !== undefined && code !== '')
    .map(code => Number(code))
    .filter(code => !Number.isNaN(code)))
})

function isProjectCodeDisabled(item) {
  if (projectForm.id && isContestUsed(projectForm.id)) return true
  return usedProjectCodes.value.has(Number(item.code))
}

function isProjectCodeSelected(item) {
  const code = Number(item.code)
  if (projectForm.id) return Number(projectForm.projectCode) === code
  return projectForm.projectCodes.map(Number).includes(code)
}

function toggleProjectCode(item) {
  if (isProjectCodeDisabled(item)) return
  const code = Number(item.code)
  if (projectForm.id) {
    projectForm.projectCode = code
    projectForm.projectCodes = [code]
    return
  }
  if (projectForm.projectCodes.map(Number).includes(code)) {
    projectForm.projectCodes = projectForm.projectCodes.filter(value => Number(value) !== code)
  } else {
    projectForm.projectCodes = [...projectForm.projectCodes, code]
  }
  projectForm.projectCode = projectForm.projectCodes[0] ?? ''
}

watch(() => props.visible, (visible) => {
  if (visible) reload()
})

watch(() => props.eventId, () => {
  if (props.visible) reload()
})

onMounted(() => {
  if (props.visible) reload()
})

async function reload() {
  if (!props.eventId) return
  loading.value = true
  try {
    catalog.value = await loadProjectCatalog(contestApi)
    const [contestRes, groupRes, itemRes] = await Promise.all([
      contestApi.getList(props.eventId),
      contestGroupApi.getList({ eventId: props.eventId }),
      contestGroupItemApi.getList({ eventId: props.eventId })
    ])
    contests.value = contestRes.data || []
    groups.value = groupRes.data || []
    groupItems.value = itemRes.data || []
    await loadUsage()
    if (!activeContestId.value || !contests.value.some(item => Number(item.id) === Number(activeContestId.value))) {
      activeContestId.value = contests.value[0]?.id || ''
    }
  } catch (error) {
    console.error('加载手动设置项目失败:', error)
    alert(error?.message || '加载配置失败')
  } finally {
    loading.value = false
  }
}

async function loadUsage() {
  const nextUsed = new Set()
  try {
    const signupRes = await signupApi.getByEventId(props.eventId)
    const signups = signupRes.data || []
    const detailResponses = await Promise.all(signups.map(signup =>
      signupDetailApi.getBySignupId(signup.id).catch(() => ({ data: [] }))
    ))
    detailResponses.flatMap(res => res.data || []).forEach(detail => {
      if (detail.contestGroupId) nextUsed.add(Number(detail.contestGroupId))
    })
  } catch (error) {
    console.error('加载报名引用失败:', error)
  }
  usedGroupIds.value = nextUsed
}

function close() {
  showProjectForm.value = false
  showGroupForm.value = false
  emit('close')
}

function selectContest(contest) {
  activeContestId.value = contest.id
  showProjectForm.value = false
  showGroupForm.value = false
}

function openAddProject() {
  projectForm.id = ''
  projectForm.projectCode = ''
  projectForm.projectCodes = []
  showProjectForm.value = true
  showGroupForm.value = false
}

function openEditProject(contest) {
  if (isContestUsed(contest.id)) {
    alert('这个项目已经有人报名，不能再改编号。')
    return
  }
  projectForm.id = contest.id
  projectForm.projectCode = contest.projectCode ?? ''
  projectForm.projectCodes = contest.projectCode === null || contest.projectCode === undefined || contest.projectCode === ''
    ? []
    : [Number(contest.projectCode)]
  showProjectForm.value = true
  showGroupForm.value = false
}

async function saveProject() {
  const selectedCodes = projectForm.id ? [projectForm.projectCode] : projectForm.projectCodes
  const selectedProjects = selectedCodes
    .map(code => getCatalogItem(catalog.value, code))
    .filter(Boolean)

  if (selectedProjects.length === 0) {
    alert('请至少选择一个项目')
    return
  }
  if (!projectForm.id) {
    const duplicated = selectedProjects.find(project => usedProjectCodes.value.has(Number(project.code)))
    if (duplicated) {
      alert(`项目「${duplicated.code}-${duplicated.name}」已经有了，请不要重复添加`)
      return
    }
  }

  loading.value = true
  try {
    if (projectForm.id) {
      const project = selectedProjects[0]
      const payload = {
        id: projectForm.id,
        eventId: Number(props.eventId),
        projectCode: Number(project.code),
        name: project.name
      }
      await contestApi.update(payload)
    } else {
      await contestApi.createBatch(selectedProjects.map(project => ({
        eventId: Number(props.eventId),
        projectCode: Number(project.code),
        name: project.name
      })))
    }
    showProjectForm.value = false
    activeContestId.value = ''
    await reload()
    activeContestId.value = contests.value.find(item => Number(item.projectCode) === Number(selectedProjects[0].code))?.id || activeContestId.value
    emit('saved')
  } catch (error) {
    console.error('保存项目失败:', error)
    alert(error?.message || '保存项目失败')
  } finally {
    loading.value = false
  }
}

async function deleteProject(contest) {
  if (isContestUsed(contest.id)) {
    alert('该竞赛项目已有报名数据，不能删除')
    return
  }
  if (!confirm(`确定删除「${contest.projectCode ?? ''}-${contest.name}」及其全部组别吗？`)) return
  loading.value = true
  try {
    await contestApi.delete(contest.id)
    activeContestId.value = ''
    await reload()
    emit('saved')
  } catch (error) {
    console.error('删除项目失败:', error)
    alert(error?.message || '删除项目失败')
  } finally {
    loading.value = false
  }
}

function openAddGroup(contest = activeContest.value) {
  if (!contest) return
  if (!ensureContestHasCode(contest)) return
  groupForm.id = ''
  groupForm.contestId = contest.id
  groupForm.name = ''
  groupForm.startDate = ''
  groupForm.endDate = ''
  groupForm.items = [createDefaultItem(contest)]
  showGroupForm.value = true
  showProjectForm.value = false
}

function openEditGroup(group) {
  if (isGroupUsed(group.id)) {
    alert('该组别已有报名数据，只能查看，不能修改')
    return
  }
  const contest = contests.value.find(item => Number(item.id) === Number(group.contestId))
  if (!ensureContestHasCode(contest)) return
  const dates = parseYears(group.years)
  groupForm.id = group.id
  groupForm.contestId = group.contestId
  groupForm.name = group.name || ''
  groupForm.startDate = dates.start
  groupForm.endDate = dates.end
  groupForm.items = getEditableItemsForGroup(group).map(item => ({
    signupType: item.signupType,
    genderScope: item.genderScope,
    itemName: item.itemName
  }))
  if (groupForm.items.length === 0 && contest) {
    groupForm.items = [createDefaultItem(contest)]
  }
  showGroupForm.value = true
  showProjectForm.value = false
}

async function saveGroup() {
  const contest = contests.value.find(item => Number(item.id) === Number(groupForm.contestId))
  if (!contest) {
    alert('请选择竞赛项目')
    return
  }
  if (!ensureContestHasCode(contest)) return
  if (!groupForm.name.trim()) {
    alert('请输入组别名称')
    return
  }
  const items = normalizedGroupItems()
  if (items.length === 0) {
    alert('请至少添加一个级别')
    return
  }

  loading.value = true
  try {
    const payload = {
      id: groupForm.id || undefined,
      contestId: Number(groupForm.contestId),
      eventId: Number(props.eventId),
      name: groupForm.name.trim(),
      years: buildYears(),
      maleItems: buildLegacyItems(items, 'male'),
      femaleItems: buildLegacyItems(items, 'female')
    }
    let groupId = groupForm.id
    if (groupForm.id) {
      await contestGroupApi.update(payload)
    } else {
      const groupRes = await contestGroupApi.createBatch([payload])
      groupId = groupRes.data?.[0]?.id
    }
    if (!groupId) {
      throw new Error('组别保存失败，未返回组别ID')
    }
    await contestGroupItemApi.createBatch(items.map(item => ({
      contestGroupId: groupId,
      signupType: item.signupType,
      genderScope: item.genderScope,
      itemName: item.itemName
    })))
    showGroupForm.value = false
    await reload()
    emit('saved')
  } catch (error) {
    console.error('保存组别失败:', error)
    alert(error?.message || '保存组别失败')
  } finally {
    loading.value = false
  }
}

async function deleteGroup(group) {
  if (isGroupUsed(group.id)) {
    alert('该组别已有报名数据，不能删除')
    return
  }
  if (!confirm(`确定删除组别「${group.name}」吗？`)) return
  loading.value = true
  try {
    await contestGroupApi.delete(group.id)
    await reload()
    emit('saved')
  } catch (error) {
    console.error('删除组别失败:', error)
    alert(error?.message || '删除组别失败')
  } finally {
    loading.value = false
  }
}

function addItemRow() {
  const contest = contests.value.find(item => Number(item.id) === Number(groupForm.contestId))
  if (!contest) return
  groupForm.items.push(createDefaultItem(contest))
}

function removeItemRow(index) {
  if (groupForm.items.length <= 1) {
    alert('至少保留一个级别')
    return
  }
  groupForm.items.splice(index, 1)
}

function createDefaultItem(contest) {
  const project = getCatalogItem(catalog.value, contest.projectCode)
  const signupType = getAllowedSignupTypeForProject(project)
  return {
    signupType,
    genderScope: signupType === 'mixed' ? 'mixed' : 'all',
    itemName: ''
  }
}

function ensureContestHasCode(contest) {
  if (!contest) return false
  if (contest.projectCode === null || contest.projectCode === undefined || contest.projectCode === '') {
    alert('这个项目还没有项目编号。请先点“补编号”，选好编号后再添加组别。')
    return false
  }
  return true
}

function getProjectCodeText(contest) {
  return contest.projectCode === null || contest.projectCode === undefined ? '未编号' : contest.projectCode
}

function getProjectStatusText(contest) {
  if (isContestUsed(contest.id)) return '已报名'
  if (contest.projectCode === null || contest.projectCode === undefined || contest.projectCode === '') return '旧项目'
  return ''
}

function getProjectEditText(contest) {
  if (contest.projectCode === null || contest.projectCode === undefined || contest.projectCode === '') return '补编号'
  return '改编号'
}

function getActiveProjectHint(contest) {
  if (activeSignupType.value) return `报名方式：${getSignupTypeLabel(activeSignupType.value)}`
  if (isContestUsed(contest.id)) return '旧项目：已经有人报名，只能查看。'
  return '旧项目：请先补编号，再添加组别。'
}

function canChangeContest(contest) {
  return contest && !isContestUsed(contest.id)
}

function canAddGroup(contest) {
  return contest && contest.projectCode !== null && contest.projectCode !== undefined && contest.projectCode !== ''
}

function isReadOnlyOldProject(contest) {
  return contest && !canAddGroup(contest) && isContestUsed(contest.id)
}

function canChangeGroup(group) {
  return group && !isGroupUsed(group.id) && canAddGroup(activeContest.value)
}

function getEditableItemsForGroup(group) {
  const configuredItems = itemsByGroup.value.get(Number(group.id)) || []
  if (configuredItems.length > 0) return configuredItems
  const contest = contests.value.find(item => Number(item.id) === Number(group.contestId))
  const project = getCatalogItem(catalog.value, contest?.projectCode)
  const signupType = getAllowedSignupTypeForProject(project)
  const items = []
  splitLevels(group.maleItems).forEach(itemName => {
    items.push({ signupType, genderScope: 'male', itemName })
  })
  splitLevels(group.femaleItems).forEach(itemName => {
    const existing = items.find(item => item.itemName === itemName)
    if (existing && existing.genderScope === 'male') {
      existing.genderScope = 'all'
    } else {
      items.push({ signupType, genderScope: 'female', itemName })
    }
  })
  return items
}

function getGroupLevelSummary(group) {
  const items = getEditableItemsForGroup(group)
  if (items.length > 0) {
    return items.map(item => `${getGenderScopeLabel(item.genderScope)} ${item.itemName}`).join('；')
  }
  return '暂无级别'
}

function splitLevels(value) {
  return String(value || '')
    .split(/[,，、]/)
    .map(item => item.trim())
    .filter(Boolean)
}

function normalizedGroupItems() {
  const seen = new Set()
  const contest = contests.value.find(item => Number(item.id) === Number(groupForm.contestId))
  const project = getCatalogItem(catalog.value, contest?.projectCode)
  const allowedSignupType = getAllowedSignupTypeForProject(project)
  return groupForm.items
    .map(item => ({
      signupType: allowedSignupType,
      genderScope: allowedSignupType === 'mixed' ? 'mixed' : item.genderScope,
      itemName: String(item.itemName || '').trim()
    }))
    .filter(item => item.itemName)
    .filter(item => {
      const key = `${item.signupType}|${item.genderScope}|${item.itemName}`
      if (seen.has(key)) return false
      seen.add(key)
      return true
    })
}

function buildLegacyItems(items, side) {
  return items
    .filter(item => item.genderScope === side || item.genderScope === 'all' || item.genderScope === 'mixed')
    .map(item => item.itemName)
    .filter(Boolean)
    .join(',')
}

function buildYears() {
  if (groupForm.startDate && groupForm.endDate) {
    return `${groupForm.startDate} 至 ${groupForm.endDate}`
  }
  return '-'
}

function parseYears(value) {
  const parts = String(value || '').split('至').map(item => item.trim())
  return { start: parts[0] && parts[0] !== '-' ? parts[0] : '', end: parts[1] || '' }
}

function isGroupUsed(groupId) {
  return usedGroupIds.value.has(Number(groupId))
}

function isContestUsed(contestId) {
  return usedContestIds.value.has(Number(contestId))
}
</script>

<template>
  <div v-if="visible" class="config-editor-overlay" @click.self="close">
    <section class="config-editor" role="dialog" aria-modal="true" aria-label="手动设置项目">
      <header class="config-editor-head">
        <div>
          <h2>手动设置项目</h2>
          <p>先选左边的项目，再在右边添加组别和级别。已经有人报名的内容不能改。</p>
        </div>
        <button type="button" class="icon-btn" @click="close">×</button>
      </header>

      <div class="config-editor-body">
        <aside class="project-pane">
          <div class="pane-head">
            <h3>比赛项目</h3>
            <button type="button" class="small-btn primary" @click="openAddProject">添加项目</button>
          </div>
          <button
            v-for="contest in contests"
            :key="contest.id"
            type="button"
            class="project-row"
            :class="{ active: Number(activeContestId) === Number(contest.id) }"
            @click="selectContest(contest)"
          >
            <span>{{ getProjectCodeText(contest) }}</span>
            <strong>{{ contest.name }}</strong>
            <em v-if="getProjectStatusText(contest)">{{ getProjectStatusText(contest) }}</em>
          </button>
          <p v-if="!contests.length" class="empty-tip">暂无项目配置</p>
        </aside>

        <main class="config-pane">
          <form v-if="showProjectForm" class="editor-form" @submit.prevent="saveProject">
            <h3>{{ projectForm.id ? '选择项目编号' : '添加项目' }}</h3>
            <div class="project-code-picker">
              <span>{{ projectForm.id ? '项目编号和名称' : '可以一次选择多个项目' }}</span>
              <div class="project-code-grid">
                <button
                  v-for="item in catalog"
                  :key="item.code"
                  type="button"
                  class="project-code-option"
                  :class="{ selected: isProjectCodeSelected(item) }"
                  :disabled="isProjectCodeDisabled(item)"
                  @click="toggleProjectCode(item)"
                >
                  <strong>{{ item.code }}</strong>
                  <span>{{ item.name }}</span>
                  <em>{{ getSignupTypeLabel(getAllowedSignupTypeForProject(item)) }}</em>
                </button>
              </div>
            </div>
            <p class="form-hint">
              {{ projectForm.id ? '直接点一个项目，名称系统会自动填。' : '直接点项目，可多选；再点一次可取消。灰色的是已经有了，不能重复添加。' }}
            </p>
            <div class="form-actions">
              <button type="button" class="small-btn" @click="showProjectForm = false">取消</button>
              <button type="submit" class="small-btn primary" :disabled="loading">
                {{ projectForm.id ? '保存' : `保存${projectForm.projectCodes.length ? ` ${projectForm.projectCodes.length} 个` : ''}` }}
              </button>
            </div>
          </form>

          <template v-else-if="activeContest">
            <div class="active-project-head">
              <div>
                <h3>{{ getProjectCodeText(activeContest) }} - {{ activeContest.name }}</h3>
                <p>{{ getActiveProjectHint(activeContest) }}</p>
              </div>
              <div class="project-actions">
                <span v-if="isReadOnlyOldProject(activeContest)" class="used-tag">只看</span>
                <template v-else>
                  <button
                    type="button"
                    class="small-btn"
                    :disabled="!canChangeContest(activeContest)"
                    :title="canChangeContest(activeContest) ? '' : '已经有人报名，不能修改'"
                    @click="openEditProject(activeContest)"
                  >
                    {{ getProjectEditText(activeContest) }}
                  </button>
                  <button
                    type="button"
                    class="small-btn danger"
                    :disabled="!canChangeContest(activeContest)"
                    :title="canChangeContest(activeContest) ? '' : '已经有人报名，不能删除'"
                    @click="deleteProject(activeContest)"
                  >
                    删除项目
                  </button>
                  <button
                    type="button"
                    class="small-btn primary"
                    :disabled="!canAddGroup(activeContest)"
                    :title="canAddGroup(activeContest) ? '' : '请先补编号'"
                    @click="openAddGroup(activeContest)"
                  >
                    添加组别
                  </button>
                </template>
              </div>
            </div>

            <form v-if="showGroupForm" class="editor-form group-form" @submit.prevent="saveGroup">
              <h3>{{ groupForm.id ? '修改组别' : '添加组别' }}</h3>
              <div class="form-grid">
                <label>
                  <span>组别名称</span>
                  <input v-model="groupForm.name" type="text" placeholder="如 少年组" />
                </label>
                <label>
                  <span>出生日期从</span>
                  <input v-model="groupForm.startDate" type="date" />
                </label>
                <label>
                  <span>出生日期到</span>
                  <input v-model="groupForm.endDate" type="date" />
                </label>
              </div>

              <div class="item-editor">
                <div class="item-editor-head">
                  <strong>级别/重量</strong>
                  <button type="button" class="small-btn" @click="addItemRow">加一行</button>
                </div>
                <div v-for="(item, index) in groupForm.items" :key="index" class="item-row">
                  <span class="readonly-pill">{{ getSignupTypeLabel(item.signupType) }}</span>
                  <select v-model="item.genderScope" :disabled="item.signupType === 'mixed'">
                    <option v-for="scope in getAllowedGenderScopes(item.signupType)" :key="scope" :value="scope">
                      {{ getGenderScopeLabel(scope) }}
                    </option>
                  </select>
                  <input v-model="item.itemName" type="text" placeholder="如 48-55KG、初级、团体竞技" />
                  <button type="button" class="small-btn danger" @click="removeItemRow(index)">删除</button>
                </div>
              </div>

              <div class="form-actions">
                <button type="button" class="small-btn" @click="showGroupForm = false">取消</button>
                <button type="submit" class="small-btn primary" :disabled="loading">保存组别</button>
              </div>
            </form>

            <div class="group-list">
              <div v-for="group in activeGroups" :key="group.id" class="group-row">
                <div>
                  <strong>{{ group.name }}</strong>
                  <span>{{ group.years || '-' }}</span>
                </div>
                <p>{{ getGroupLevelSummary(group) }}</p>
                <div class="row-actions">
                  <span v-if="isGroupUsed(group.id)" class="used-tag">已报名</span>
                  <template v-if="canAddGroup(activeContest)">
                    <button
                      type="button"
                      class="small-btn"
                      :disabled="!canChangeGroup(group)"
                      :title="canChangeGroup(group) ? '' : '不能修改'"
                      @click="openEditGroup(group)"
                    >
                      修改
                    </button>
                    <button
                      type="button"
                      class="small-btn danger"
                      :disabled="!canChangeGroup(group)"
                      :title="canChangeGroup(group) ? '' : '不能删除'"
                      @click="deleteGroup(group)"
                    >
                      删除
                    </button>
                  </template>
                </div>
              </div>
              <p v-if="!activeGroups.length" class="empty-tip">该项目暂无组别</p>
            </div>
          </template>

          <p v-else class="empty-tip">请选择或新增一个竞赛项目</p>
        </main>
      </div>
    </section>
  </div>
</template>

<style scoped>
.config-editor-overlay {
  position: fixed;
  inset: 0;
  z-index: 1200;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 1rem;
  background: rgba(15, 23, 42, 0.5);
}

.config-editor {
  width: min(1120px, 100%);
  max-height: min(760px, calc(100vh - 2rem));
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 14px;
  overflow: hidden;
  box-shadow: 0 22px 52px rgba(15, 23, 42, 0.22);
}

.config-editor-head {
  padding: 1rem 1.15rem;
  border-bottom: 1px solid rgba(148, 163, 184, 0.22);
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 1rem;
}

.config-editor-head h2,
.config-editor-head p,
.pane-head h3,
.active-project-head h3,
.editor-form h3 {
  margin: 0;
}

.config-editor-head p,
.active-project-head p,
.form-hint,
.empty-tip,
.group-row span {
  color: #64748b;
}

.icon-btn {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  border: 1px solid rgba(148, 163, 184, 0.35);
  background: #fff;
  color: #334155;
  cursor: pointer;
  font-size: 1.45rem;
  line-height: 1;
}

.config-editor-body {
  min-height: 0;
  flex: 1;
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr);
}

.project-pane {
  border-right: 1px solid rgba(148, 163, 184, 0.22);
  padding: 0.9rem;
  overflow-y: auto;
}

.pane-head,
.active-project-head,
.form-actions,
.item-editor-head,
.row-actions,
.project-actions {
  display: flex;
  align-items: center;
  gap: 0.65rem;
}

.pane-head,
.active-project-head,
.item-editor-head {
  justify-content: space-between;
}

.project-row {
  width: 100%;
  min-height: 48px;
  margin-top: 0.55rem;
  border: 1px solid rgba(148, 163, 184, 0.28);
  border-radius: 10px;
  background: #fff;
  display: grid;
  grid-template-columns: 58px minmax(0, 1fr) auto;
  gap: 0.55rem;
  align-items: center;
  text-align: left;
  padding: 0.55rem 0.7rem;
  cursor: pointer;
}

.project-row.active {
  border-color: #2563eb;
  background: #eff6ff;
}

.project-row span,
.readonly-pill,
.used-tag {
  border-radius: 999px;
  background: #f1f5f9;
  color: #475569;
  padding: 0.22rem 0.52rem;
  font-size: 0.78rem;
  font-weight: 700;
  text-align: center;
}

.project-row em,
.used-tag {
  color: #b45309;
  background: #fffbeb;
  font-style: normal;
}

.config-pane {
  min-width: 0;
  overflow-y: auto;
  padding: 1rem;
}

.editor-form {
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 10px;
  padding: 0.9rem;
  background: #f8fafc;
  margin-bottom: 0.9rem;
}

.editor-form label {
  display: grid;
  gap: 0.35rem;
  color: #334155;
  font-weight: 700;
}

.project-code-picker {
  display: grid;
  gap: 0.55rem;
  color: #334155;
  font-weight: 700;
}

.project-code-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.55rem;
}

.project-code-option {
  min-height: 48px;
  border: 1px solid rgba(148, 163, 184, 0.34);
  border-radius: 8px;
  background: #fff;
  color: #1f2937;
  display: grid;
  grid-template-columns: 34px minmax(0, 1fr) auto;
  gap: 0.5rem;
  align-items: center;
  padding: 0.55rem 0.65rem;
  text-align: left;
  cursor: pointer;
}

.project-code-option strong {
  height: 28px;
  border-radius: 6px;
  display: grid;
  place-items: center;
  background: #eef2ff;
  color: #3730a3;
}

.project-code-option span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.project-code-option em {
  border-radius: 999px;
  background: #f1f5f9;
  color: #64748b;
  padding: 0.18rem 0.48rem;
  font-size: 0.76rem;
  font-style: normal;
}

.project-code-option.selected {
  border-color: #2563eb;
  background: #eff6ff;
}

.project-code-option:disabled {
  cursor: not-allowed;
  opacity: 0.48;
}

.editor-form input,
.editor-form select {
  height: 38px;
  border: 1px solid rgba(148, 163, 184, 0.42);
  border-radius: 8px;
  background: #fff;
  padding: 0 0.65rem;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.75rem;
  margin-top: 0.75rem;
}

.form-actions {
  justify-content: flex-end;
  margin-top: 0.8rem;
}

.small-btn {
  min-height: 34px;
  border: 1px solid rgba(148, 163, 184, 0.35);
  border-radius: 8px;
  background: #fff;
  color: #334155;
  font-weight: 700;
  padding: 0.35rem 0.7rem;
  cursor: pointer;
}

.small-btn.primary {
  border-color: #2563eb;
  background: #2563eb;
  color: #fff;
}

.small-btn.danger {
  border-color: #ef4444;
  background: #fff5f5;
  color: #dc2626;
}

.small-btn:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.item-editor {
  margin-top: 0.85rem;
  display: grid;
  gap: 0.6rem;
}

.item-row {
  display: grid;
  grid-template-columns: 86px 120px minmax(0, 1fr) auto;
  gap: 0.6rem;
  align-items: center;
}

.group-list {
  display: grid;
  gap: 0.65rem;
  margin-top: 0.9rem;
}

.group-row {
  border: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 10px;
  padding: 0.85rem;
  display: grid;
  grid-template-columns: 180px minmax(0, 1fr) auto;
  gap: 0.8rem;
  align-items: center;
}

.group-row p {
  margin: 0;
  color: #334155;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

@media (max-width: 860px) {
  .config-editor-body,
  .form-grid,
  .project-code-grid,
  .group-row,
  .item-row {
    grid-template-columns: 1fr;
  }

  .project-pane {
    border-right: 0;
    border-bottom: 1px solid rgba(148, 163, 184, 0.22);
  }
}
</style>
