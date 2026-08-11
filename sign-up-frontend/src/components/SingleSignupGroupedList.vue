<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  items: {
    type: Array,
    default: () => []
  },
  checkedIds: {
    type: Array,
    default: () => []
  },
  loading: {
    type: Boolean,
    default: false
  },
  hasEvent: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['toggle-all', 'toggle-one', 'edit'])
const expandedProjectKey = ref('')

function textOrFallback(value, fallback) {
  const text = String(value ?? '').trim()
  return text || fallback
}

function getOrCreate(map, key, factory) {
  if (!map.has(key)) map.set(key, factory())
  return map.get(key)
}

const groupedItems = computed(() => {
  const projects = new Map()

  props.items.forEach((item) => {
    const projectName = textOrFallback(item.matchType, '未归类项目')
    const groupName = textOrFallback(item.contestGroupName, '未设置组别')
    const levelName = textOrFallback(item.levelName, '未设置级别')
    const projectKey = `${item.contestId || projectName}`
    const groupKey = `${item.contestGroupId || groupName}`

    const project = getOrCreate(projects, projectKey, () => ({
      key: projectKey,
      name: projectName,
      count: 0,
      items: [],
      groups: new Map()
    }))
    project.count += 1
    project.items.push(item)

    const group = getOrCreate(project.groups, groupKey, () => ({
      key: `${projectKey}-${groupKey}`,
      name: groupName,
      count: 0,
      levels: new Map()
    }))
    group.count += 1

    const level = getOrCreate(group.levels, levelName, () => ({
      key: `${projectKey}-${groupKey}-${levelName}`,
      name: levelName,
      items: []
    }))
    level.items.push(item)
  })

  return Array.from(projects.values()).map((project) => ({
    ...project,
    groups: Array.from(project.groups.values()).map((group) => ({
      ...group,
      levels: Array.from(group.levels.values())
    }))
  }))
})

const expandedProject = computed(() => (
  groupedItems.value.find((project) => project.key === expandedProjectKey.value) || null
))
const showDelegation = computed(() => props.items.some(item => item.delegationEnabled))

const expandedProjectAllChecked = computed(() => {
  const projectItems = expandedProject.value?.items || []
  return projectItems.length > 0 && projectItems.every((item) => props.checkedIds.includes(item.id))
})

watch(() => props.items, () => {
  expandedProjectKey.value = ''
})

function toggleProject(projectKey) {
  expandedProjectKey.value = expandedProjectKey.value === projectKey ? '' : projectKey
}

function toggleExpandedProjectSelection() {
  emit('toggle-all', (expandedProject.value?.items || []).map((item) => item.id))
}

function signupTypeLabel(type) {
  if (type === 'team') return '团队'
  if (type === 'mixed') return '混双'
  return '个人'
}
</script>

<template>
  <div class="signup-grouped-list">
    <div v-if="items.length" class="grouped-list-toolbar">
      <p><strong>{{ groupedItems.length }} 个比赛项目</strong><span>点击项目查看组别、级别和参赛人员</span></p>
      <span class="page-count">{{ items.length }} 条</span>
    </div>

    <div v-if="items.length" class="project-list">
      <section
        v-for="project in groupedItems"
        :key="project.key"
        class="project-group"
        :class="{ 'is-open': expandedProjectKey === project.key }"
      >
        <button
          class="project-summary"
          type="button"
          :aria-expanded="expandedProjectKey === project.key"
          @click="toggleProject(project.key)"
        >
          <span class="summary-chevron" aria-hidden="true"></span>
          <span class="hierarchy-label">比赛项目</span>
          <strong>{{ project.name }}</strong>
          <span class="count-badge">{{ project.count }} 条</span>
        </button>

        <div v-if="expandedProjectKey === project.key" class="project-content">
          <div class="project-selection-bar">
            <label class="project-check">
              <input
                type="checkbox"
                :checked="expandedProjectAllChecked"
                @change="toggleExpandedProjectSelection"
              />
              <span>全选“{{ project.name }}”</span>
            </label>
            <span>{{ project.groups.length }} 个组别 · {{ project.count }} 条报名</span>
          </div>

          <details v-for="group in project.groups" :key="group.key" class="division-group" open>
            <summary class="division-summary">
              <span class="summary-chevron" aria-hidden="true"></span>
              <span class="hierarchy-label">组别</span>
              <strong>{{ group.name }}</strong>
              <span class="division-count">{{ group.count }} 条</span>
            </summary>

            <div class="division-content">
              <section v-for="level in group.levels" :key="level.key" class="level-group">
                <header class="level-heading">
                  <span>级别</span>
                  <strong>{{ level.name }}</strong>
                  <small>{{ level.items.length }} 条</small>
                </header>

                <div class="level-table-wrap">
                  <table class="level-table">
                    <thead>
                      <tr>
                        <th class="check-column"><span class="sr-only">选择</span></th>
                        <th>所属单位</th>
                        <th v-if="showDelegation">参赛队伍</th>
                        <th>报名类型</th>
                        <th>性别</th>
                        <th>运动员号码</th>
                        <th>参赛人/队伍</th>
                        <th>成员</th>
                        <th class="operation-column">操作</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="item in level.items" :key="item.id">
                        <td class="check-column">
                          <input
                            type="checkbox"
                            :checked="checkedIds.includes(item.id)"
                            :aria-label="`选择 ${item.athlete || item.unit}`"
                            @change="emit('toggle-one', item.id)"
                          />
                        </td>
                        <td class="unit-cell">{{ item.unit }}</td>
                        <td v-if="showDelegation" class="delegation-cell">{{ item.delegationName || '—' }}</td>
                        <td><span class="type-tag" :class="item.signupType">{{ signupTypeLabel(item.signupType) }}</span></td>
                        <td>{{ item.gender || '—' }}</td>
                        <td class="number-cell">{{ item.athleteNumber || '—' }}</td>
                        <td class="participant-cell">{{ item.athlete }}</td>
                        <td class="members-cell">{{ item.memberNames || '—' }}</td>
                        <td class="operation-column">
                          <button class="edit-button" type="button" @click="emit('edit', item)">编辑</button>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </section>
            </div>
          </details>
        </div>
      </section>
    </div>

    <div v-else class="grouped-empty" role="status">
      <strong>{{ loading ? '正在加载参赛数据…' : (hasEvent ? '暂无匹配数据' : '请先选择赛事') }}</strong>
      <span v-if="!loading">{{ hasEvent ? '可以调整上方筛选条件后重新查询' : '选择赛事后将按项目、组别和级别展示报名信息' }}</span>
    </div>
  </div>
</template>

<style scoped>
.signup-grouped-list {
  --group-blue: #2563eb;
  --group-blue-soft: #eff6ff;
  --group-ink: #0f172a;
  --group-slate: #475569;
  --group-border: #dbe4ef;
  --level-accent: #b45309;
}

.grouped-list-toolbar {
  min-height: 44px;
  display: grid;
  grid-template-columns: 1fr auto;
  align-items: center;
  gap: 1rem;
  margin-bottom: 0.75rem;
  padding: 0.65rem 0.85rem;
  border: 1px solid var(--group-border);
  border-radius: 10px;
  background: #f8fafc;
  color: var(--group-slate);
  font-size: 0.86rem;
}

.grouped-list-toolbar p { display: flex; align-items: baseline; gap: 0.65rem; margin: 0; }
.grouped-list-toolbar p span { color: #64748b; font-size: 0.8rem; }
.grouped-list-toolbar strong { color: var(--group-ink); font-weight: 650; }
.project-check { display: inline-flex; align-items: center; gap: 0.48rem; color: var(--group-ink); font-weight: 600; cursor: pointer; }
.project-check input, .check-column input { width: 16px; height: 16px; accent-color: var(--group-blue); cursor: pointer; }
.page-count { font-variant-numeric: tabular-nums; white-space: nowrap; }

.project-list { display: grid; gap: 0.85rem; }
.project-group { border: 1px solid #cbd8ea; border-radius: 12px; background: #fff; overflow: clip; }
.project-group.is-open { border-color: #93b4ee; box-shadow: 0 8px 20px rgba(37, 99, 235, 0.08); }
.project-summary, .division-summary { list-style: none; cursor: pointer; user-select: none; }
.division-summary::-webkit-details-marker { display: none; }
.project-summary {
  width: 100%;
  display: grid;
  grid-template-columns: 16px auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 0.65rem;
  min-height: 54px;
  padding: 0.78rem 0.95rem;
  border: 0;
  border-left: 4px solid var(--group-blue);
  background: linear-gradient(90deg, var(--group-blue-soft), #f8fbff 62%, #fff);
  font: inherit;
  text-align: left;
}
.project-summary strong { min-width: 0; color: var(--group-ink); font-size: 1rem; font-weight: 680; }
.hierarchy-label { color: #64748b; font-size: 0.75rem; font-weight: 650; letter-spacing: 0.04em; white-space: nowrap; }
.count-badge { padding: 0.22rem 0.55rem; border: 1px solid #bfdbfe; border-radius: 999px; background: #fff; color: #1d4ed8; font-size: 0.76rem; font-weight: 650; white-space: nowrap; }
.summary-chevron { width: 8px; height: 8px; border-right: 2px solid #64748b; border-bottom: 2px solid #64748b; transform: rotate(-45deg); transition: transform 140ms ease; }
.project-group.is-open > .project-summary .summary-chevron,
details[open] > summary .summary-chevron { transform: rotate(45deg); }

.project-content { display: grid; gap: 0.7rem; padding: 0.75rem; background: #f8fafc; }
.project-selection-bar { min-height: 40px; display: flex; align-items: center; justify-content: space-between; gap: 0.75rem; padding: 0.55rem 0.75rem; border: 1px solid var(--group-border); border-radius: 9px; background: #fff; color: #64748b; font-size: 0.78rem; }
.division-group { border: 1px solid var(--group-border); border-radius: 10px; background: #fff; overflow: clip; }
.division-summary {
  display: grid;
  grid-template-columns: 16px auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 0.6rem;
  min-height: 44px;
  padding: 0.62rem 0.8rem;
  background: #fff;
}
.division-summary strong { min-width: 0; color: #1e293b; font-size: 0.92rem; }
.division-count { color: #64748b; font-size: 0.76rem; white-space: nowrap; }
.division-content { display: grid; gap: 0.65rem; padding: 0 0.7rem 0.7rem 2rem; border-top: 1px solid #edf2f7; }
.level-group { border: 1px solid #e2e8f0; border-radius: 9px; overflow: clip; background: #fff; }
.level-heading { display: flex; align-items: baseline; gap: 0.55rem; padding: 0.52rem 0.7rem; border-bottom: 1px solid #e2e8f0; background: #fffaf0; }
.level-heading span { color: var(--level-accent); font-size: 0.74rem; font-weight: 700; letter-spacing: 0.04em; }
.level-heading strong { color: #78350f; font-size: 0.88rem; }
.level-heading small { margin-left: auto; color: #92400e; font-size: 0.74rem; }

.level-table-wrap { overflow-x: auto; }
.level-table { width: 100%; min-width: 820px; border-collapse: collapse; table-layout: auto; }
.level-table th, .level-table td { padding: 0.58rem 0.65rem; border-bottom: 1px solid #edf2f7; text-align: left; vertical-align: middle; }
.level-table th { background: #f8fafc; color: #64748b; font-size: 0.76rem; font-weight: 650; white-space: nowrap; }
.level-table td { color: #334155; font-size: 0.84rem; }
.level-table tbody tr:last-child td { border-bottom: 0; }
.level-table tbody tr:hover { background: #f8fbff; }
.check-column { width: 38px; text-align: center !important; }
.operation-column { width: 64px; text-align: center !important; white-space: nowrap; }
.unit-cell { min-width: 140px; color: var(--group-ink) !important; font-weight: 580; }
.delegation-cell { min-width: 130px; color: #1d4ed8 !important; font-weight: 650; }
.participant-cell { min-width: 110px; color: var(--group-ink) !important; font-weight: 600; }
.members-cell { min-width: 120px; max-width: 260px; color: #64748b !important; }
.number-cell { font-variant-numeric: tabular-nums; }
.type-tag { display: inline-flex; align-items: center; min-height: 24px; padding: 0.12rem 0.48rem; border-radius: 999px; background: #eef2ff; color: #4338ca; font-size: 0.74rem; font-weight: 650; white-space: nowrap; }
.type-tag.team { background: #ecfdf5; color: #047857; }
.type-tag.mixed { background: #fff7ed; color: #c2410c; }
.edit-button { border: 0; background: transparent; color: var(--group-blue); font: inherit; font-weight: 650; cursor: pointer; }
.edit-button:hover { color: #1d4ed8; text-decoration: underline; text-underline-offset: 3px; }
.edit-button:focus-visible, .project-summary:focus-visible, summary:focus-visible, input:focus-visible { outline: 2px solid var(--group-blue); outline-offset: 2px; }

.grouped-empty { min-height: 180px; display: grid; place-content: center; justify-items: center; gap: 0.4rem; padding: 1.5rem; border: 1px dashed #cbd5e1; border-radius: 10px; background: #f8fafc; text-align: center; }
.grouped-empty strong { color: #334155; }
.grouped-empty span { color: #64748b; font-size: 0.86rem; }

@media (max-width: 760px) {
  .grouped-list-toolbar p { display: grid; gap: 0.2rem; }
  .project-summary, .division-summary { grid-template-columns: 16px auto 1fr; }
  .project-summary .count-badge, .division-summary .division-count { grid-column: 3; justify-self: start; }
  .project-summary strong, .division-summary strong { grid-column: 2 / -1; grid-row: 2; }
  .project-selection-bar { align-items: flex-start; flex-direction: column; }
  .division-content { padding-left: 0.7rem; }
}

@media (prefers-reduced-motion: reduce) {
  .summary-chevron { transition: none; }
}
</style>
