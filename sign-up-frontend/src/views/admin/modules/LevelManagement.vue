<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { getBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { contestGroupApi, contestApi, eventApi } from '../../../utils/api'

const { showToast } = useToast()
const { currentUser } = useAuth()

const loading = ref(false)
const levels = ref([])
const eventList = ref([])
const contestList = ref([])

const isOrganizer = computed(() => currentUser.value?.role === 'organizer')

const levelFilter = reactive({
  eventName: '',
  groupName: '',
})
const levelPageSize = ref(20)
const levelCurrentPage = ref(1)
const checkedLevelIds = ref([])

const showLevelModal = ref(false)
const levelModalMode = ref('add')
const levelForm = reactive({
  id: '',
  eventName: '',
  groupName: '',
  levelName: '',
})

onMounted(async () => {
  await loadEvents()
  await loadContests()
  await loadLevelsFromBackend()
  applySelectedEventFilter()
})

async function loadEvents() {
  try {
    const res = isOrganizer.value 
      ? await eventApi.getMyEvents() 
      : await eventApi.getList()
    eventList.value = res.data || []
  } catch (error) {
    console.error('加载赛事列表失败:', error)
  }
}

async function loadContests() {
  try {
    const res = await contestApi.getList()
    contestList.value = res.data || []
  } catch (error) {
    console.error('加载竞技类型列表失败:', error)
  }
}

async function loadLevelsFromBackend() {
  try {
    const res = await contestGroupApi.getList()
    const backendGroups = res.data || []
    
    const eventMap = new Map()
    eventList.value.forEach(e => {
      eventMap.set(e.id, e.name)
    })
    
    const contestMap = new Map()
    contestList.value.forEach(c => {
      contestMap.set(c.id, c.name)
    })
    
    const newLevels = []
    
    backendGroups.forEach(group => {
      const eventName = eventMap.get(group.eventId)
      if (!eventName) {
        return // 跳过审核不通过的赛事对应的组别不显示
      }
      const contestName = contestMap.get(group.contestId) || '竞技'
      
      if (group.maleItems) {
        const maleLevels = group.maleItems.split('、').filter(l => l.trim())
        maleLevels.forEach(levelName => {
          newLevels.push({
            id: `lvl-${group.id}-male-${levelName}`,
            eventId: group.eventId,
            eventName,
            contestId: group.contestId,
            contestName,
            matchType: contestName,
            gender: '男',
            groupName: group.name,
            levelName: levelName.trim(),
            createdAt: new Date().toLocaleDateString(),
            creator: 'admin',
            updatedAt: new Date().toLocaleDateString(),
            updater: 'admin'
          })
        })
      }
      
      if (group.femaleItems) {
        const femaleLevels = group.femaleItems.split('、').filter(l => l.trim())
        femaleLevels.forEach(levelName => {
          newLevels.push({
            id: `lvl-${group.id}-female-${levelName}`,
            eventId: group.eventId,
            eventName,
            contestId: group.contestId,
            contestName,
            matchType: contestName,
            gender: '女',
            groupName: group.name,
            levelName: levelName.trim(),
            createdAt: new Date().toLocaleDateString(),
            creator: 'admin',
            updatedAt: new Date().toLocaleDateString(),
            updater: 'admin'
          })
        })
      }
    })
    
    levels.value = newLevels
  } catch (error) {
    console.error('加载级别列表失败:', error)
  }
}

const eventOptions = computed(() => {
  return [...new Set(levels.value.map((item) => item.eventName))]
})
const groupOptions = computed(() => {
  const base = levelForm.eventName
    ? levels.value.filter((item) => item.eventName === levelForm.eventName)
    : levels.value
  return [...new Set(base.map((item) => item.groupName))]
})

const filteredLevels = computed(() => {
  const eventName = levelFilter.eventName.trim().toLowerCase()
  const groupName = levelFilter.groupName.trim().toLowerCase()
  return levels.value.filter((item) => {
    const eventMatched = !eventName || item.eventName.toLowerCase().includes(eventName)
    const groupMatched = !groupName || item.groupName.toLowerCase().includes(groupName)
    return eventMatched && groupMatched
  })
})

const levelTotal = computed(() => filteredLevels.value.length)
const levelTotalPages = computed(() => Math.max(1, Math.ceil(levelTotal.value / levelPageSize.value)))
const pagedLevels = computed(() => {
  const start = (levelCurrentPage.value - 1) * levelPageSize.value
  return filteredLevels.value.slice(start, start + levelPageSize.value)
})
const allLevelsChecked = computed(() => {
  if (pagedLevels.value.length === 0) return false
  return pagedLevels.value.every((item) => checkedLevelIds.value.includes(item.id))
})

function updateLevels(newLevels) {
  levels.value = newLevels
}

function queryLevels() {
  levelCurrentPage.value = 1
  checkedLevelIds.value = []
}

function applySelectedEventFilter() {
  const selected = getBackofficeSelectedEvent(currentUser.value)
  if (!selected) return
  const event = eventList.value.find((item) => Number(item.id) === Number(selected.id))
    || eventList.value.find((item) => item.name === selected.name)
  if (!event) return
  levelFilter.eventName = event.name
  queryLevels()
}

function resetLevels() {
  levelFilter.eventName = ''
  levelFilter.groupName = ''
  levelCurrentPage.value = 1
  checkedLevelIds.value = []
}

function toggleCheckAllLevels() {
  const ids = pagedLevels.value.map((item) => item.id)
  if (allLevelsChecked.value) {
    checkedLevelIds.value = checkedLevelIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedLevelIds.value = [...new Set([...checkedLevelIds.value, ...ids])]
}

function toggleCheckOneLevel(id) {
  if (checkedLevelIds.value.includes(id)) {
    checkedLevelIds.value = checkedLevelIds.value.filter((item) => item !== id)
    return
  }
  checkedLevelIds.value = [...checkedLevelIds.value, id]
}

function toLevelPage(page) {
  if (page < 1 || page > levelTotalPages.value) return
  levelCurrentPage.value = page
}

function onLevelPageSizeChange() {
  levelCurrentPage.value = 1
}

function addLevel() {
  levelModalMode.value = 'add'
  levelForm.id = ''
  levelForm.eventName = ''
  levelForm.groupName = ''
  levelForm.levelName = ''
  showLevelModal.value = true
}

function editLevel(item) {
  levelModalMode.value = 'edit'
  levelForm.id = item.id
  levelForm.eventName = item.eventName || ''
  levelForm.groupName = item.groupName || ''
  levelForm.levelName = item.levelName || ''
  showLevelModal.value = true
}

function closeLevelModal() {
  showLevelModal.value = false
}

async function submitLevelForm() {
  if (!levelForm.eventName || !levelForm.groupName || !levelForm.levelName.trim()) {
    showToast('请填写完整信息', 'error')
    return
  }

  loading.value = true
  try {
    if (levelModalMode.value === 'add') {
      const newItem = {
        id: `lvl-${Date.now()}`,
        eventName: levelForm.eventName,
        matchType: '竞技',
        gender: '男',
        groupName: levelForm.groupName,
        levelName: levelForm.levelName.trim(),
        createdAt: new Date().toLocaleDateString(),
        creator: 'admin',
        updatedAt: new Date().toLocaleDateString(),
        updater: 'admin',
      }
      updateLevels([newItem, ...levels.value])
      showToast('添加成功', 'success')
    } else {
      const next = levels.value.map((item) => {
        if (item.id !== levelForm.id) return item
        return {
          ...item,
          eventName: levelForm.eventName,
          groupName: levelForm.groupName,
          levelName: levelForm.levelName.trim(),
          updatedAt: new Date().toLocaleDateString(),
          updater: 'admin',
        }
      })
      updateLevels(next)
      showToast('保存成功', 'success')
    }
    showLevelModal.value = false
  } catch (error) {
    showToast(error.message || '操作失败', 'error')
  } finally {
    loading.value = false
  }
}

async function deleteLevel(id, name) {
  if (!confirm('确定要删除该级别吗？')) return
  
  loading.value = true
  try {
    const newLevels = levels.value.filter((item) => item.id !== id)
    updateLevels(newLevels)
    checkedLevelIds.value = checkedLevelIds.value.filter((x) => x !== id)
    showToast(`已删除级别：${name}`, 'success')
  } catch (error) {
    showToast(error.message || '删除失败', 'error')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">系统管理</p>
    <h1>级别管理</h1>

    <section class="query-block level-query">
      <div class="level-query-grid">
        <label>
          <span>赛事名称</span>
          <input v-model="levelFilter.eventName" type="text" placeholder="请输入赛事名称" />
        </label>
        <label>
          <span>组别名称</span>
          <input v-model="levelFilter.groupName" type="text" placeholder="请输入组别名称" />
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="queryLevels">查询</button>
          <button class="btn btn-muted" type="button" @click="resetLevels">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split">
        <button class="btn btn-primary" type="button" @click="addLevel">新增</button>
      </div>

      <div class="table-wrap">
        <table class="data-table level-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allLevelsChecked" @change="toggleCheckAllLevels" /></th>
              <th>赛事名称</th>
              <th>比赛类型</th>
              <th>性别</th>
              <th>组别名称</th>
              <th>级别名称</th>
              <th>创建时间</th>
              <th>创建者</th>
              <th>更新时间</th>
              <th>最后更新者</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedLevels" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedLevelIds.includes(item.id)" @change="toggleCheckOneLevel(item.id)" /></td>
              <td>{{ item.eventName }}</td>
              <td>{{ item.matchType }}</td>
              <td>{{ item.gender }}</td>
              <td>{{ item.groupName }}</td>
              <td>{{ item.levelName }}</td>
              <td>{{ item.createdAt }}</td>
              <td>{{ item.creator }}</td>
              <td>{{ item.updatedAt }}</td>
              <td>{{ item.updater }}</td>
              <td class="op-col">
                <button class="text-op" type="button" @click="editLevel(item)">编辑</button>
                <button class="text-op danger" type="button" @click="deleteLevel(item.id, item.levelName)">删除</button>
              </td>
            </tr>
            <tr v-if="pagedLevels.length === 0"><td colspan="11" class="empty-cell">暂无匹配级别</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="levelPageSize" @change="onLevelPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ levelTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toLevelPage(levelCurrentPage - 1)">‹</button>
          <span class="page-no">{{ levelCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toLevelPage(levelCurrentPage + 1)">›</button>
          <span>/ {{ levelTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showLevelModal" @click.self="closeLevelModal">
      <section class="op-modal">
        <header class="op-head">
          <h3>级别管理_操作页</h3>
          <button type="button" class="modal-close" @click="closeLevelModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="op-body">
          <label class="full-row">
            <span><i>*</i>比赛名称</span>
            <select v-model="levelForm.eventName">
              <option value="">请选择</option>
              <option v-for="name in eventOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label class="full-row">
            <span><i>*</i>组别名称</span>
            <select v-model="levelForm.groupName">
              <option value="">请选择</option>
              <option v-for="name in groupOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label class="full-row">
            <span><i>*</i>级别名称</span>
            <input v-model="levelForm.levelName" type="text" />
          </label>
        </div>

        <div class="modal-actions">
          <button class="btn btn-primary" type="button" @click="submitLevelForm">{{ levelModalMode === 'edit' ? '保存' : '添加' }}</button>
          <button class="btn btn-outline" type="button" @click="closeLevelModal">取消</button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.query-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 12px; background: rgba(248, 250, 252, 0.75); padding: 1rem; }
.level-query .level-query-grid { display: grid; grid-template-columns: 1fr 1fr auto; gap: 0.85rem; align-items: end; }
.level-query .level-query-grid label { display: grid; gap: 0.35rem; }
.level-query .level-query-grid span { font-size: 0.9rem; color: #374151; }
.level-query .level-query-grid input { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; background: #fff; padding: 0 0.72rem; }
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.level-table { min-width: 1500px; }
.data-table th, .data-table td { border-bottom: 1px solid #e5e7eb; padding: 0.62rem 0.55rem; text-align: center; }
.data-table th { background: #f1f5f9; color: #334155; font-weight: 620; white-space: nowrap; }
.data-table td { color: #1f2937; }
.check-col { width: 42px; }
.op-col { white-space: nowrap; }
.text-op { border: none; background: transparent; color: #2563eb; cursor: pointer; margin-right: 0.5rem; }
.text-op:last-child { margin-right: 0; }
.text-op.danger { color: #dc2626; }
.empty-cell { padding: 1.3rem 0.8rem; color: #64748b; }
.pager { margin-top: 0.8rem; display: flex; align-items: center; justify-content: space-between; gap: 0.7rem; }
.pager-left { display: inline-flex; align-items: center; gap: 0.72rem; color: #475569; }
.pager-left select { height: 36px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 8px; padding: 0 0.55rem; }
.pager-right { display: inline-flex; align-items: center; gap: 0.5rem; color: #475569; }
.page-no { min-width: 28px; text-align: center; color: #2563eb; font-weight: 620; }
.pager-btn { width: 30px; height: 30px; border: 1px solid rgba(148, 163, 184, 0.45); border-radius: 8px; background: #fff; color: #334155; cursor: pointer; }
.btn { border: none; border-radius: 10px; padding: 0.56rem 0.92rem; color: #fff; cursor: pointer; font-weight: 600; white-space: nowrap; }
.btn-primary { background: #2563eb; }
.btn-muted { background: #64748b; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }

.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.op-modal { width: min(900px, 100%); max-height: calc(100vh - 2rem); overflow: auto; background: #fff; border-radius: 8px; border: 1px solid #e5e7eb; }
.op-head { display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.op-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.op-body { padding: 1.2rem; display: grid; grid-template-columns: 1fr; gap: 1rem; }
.op-body label { display: grid; gap: 0.35rem; }
.op-body span { color: #111827; font-size: 0.95rem; font-weight: 500; }
.op-body span i { color: #ef4444; font-style: normal; margin-right: 4px; }
.op-body input, .op-body select { border: 1px solid #d1d5db; border-radius: 6px; padding: 0 0.75rem; background: #fff; font-size: 1rem; height: 44px; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; padding: 0.8rem 1.2rem 1.2rem; }
.modal-actions .btn { min-width: 96px; height: 44px; border-radius: 6px; font-size: 1rem; }

@media (max-width: 1280px) { .level-query .level-query-grid { grid-template-columns: 1fr; } .query-actions.vertical { flex-direction: row; justify-content: flex-end; min-width: 0; } .query-actions.vertical .btn { min-width: 96px; } }
@media (max-width: 700px) { .pager { flex-direction: column; align-items: flex-start; } }
</style>
