<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { getBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { contestGroupApi, contestApi, eventApi } from '../../../utils/api'

const { showToast } = useToast()
const { currentUser } = useAuth()

const loading = ref(false)
const groups = ref([])
const eventList = ref([])
const contestList = ref([])

const isOrganizer = computed(() => currentUser.value?.role === 'organizer')

const groupFilter = reactive({
  eventName: '',
  groupName: '',
})
const groupPageSize = ref(20)
const groupCurrentPage = ref(1)
const checkedGroupIds = ref([])

const showGroupModal = ref(false)
const groupModalMode = ref('add')
const groupForm = reactive({
  id: '',
  eventName: '',
  matchType: '',
  mode: '',
  groupName: '',
  gender: '',
  ageStartDate: '',
  ageEndDate: '',
})

onMounted(async () => {
  await loadEvents()
  await loadContests()
  await loadGroupsFromBackend()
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

async function loadGroupsFromBackend() {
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
    
    const formattedGroups = []
    backendGroups.forEach(group => {
      const eventName = eventMap.get(group.eventId)
      if (!eventName) {
        return // 跳过审核不通过的赛事对应的组别不显示
      }
      formattedGroups.push({
        id: group.id.toString(),
        eventId: group.eventId,
        eventName,
        contestId: group.contestId,
        contestName: contestMap.get(group.contestId) || '未知竞技类型',
        matchType: contestMap.get(group.contestId) || '竞技',
        groupName: group.name,
        gender: '男',
        ageStartDate: group.years?.split('至')[0]?.trim() || '',
        ageEndDate: group.years?.split('至')[1]?.trim() || '',
        creator: 'admin',
        updatedAt: group.updatedAt ? new Date(group.updatedAt).toLocaleString() : new Date().toLocaleString(),
        updater: 'admin'
      })
    })
    
    groups.value = formattedGroups
  } catch (error) {
    console.error('加载组别列表失败:', error)
  }
}

const eventOptions = computed(() => {
  return [...new Set(groups.value.map((item) => item.eventName))]
})
const matchTypeOptions = ['竞技', '品势']
const modeOptions = ['个人', '团体']
const genderOptions = ['男', '女']

const filteredGroups = computed(() => {
  const eventName = groupFilter.eventName.trim().toLowerCase()
  const groupName = groupFilter.groupName.trim().toLowerCase()
  return groups.value.filter((item) => {
    const eventMatched = !eventName || item.eventName.toLowerCase().includes(eventName)
    const groupMatched = !groupName || item.groupName.toLowerCase().includes(groupName)
    return eventMatched && groupMatched
  })
})

const groupTotal = computed(() => filteredGroups.value.length)
const groupTotalPages = computed(() => Math.max(1, Math.ceil(groupTotal.value / groupPageSize.value)))
const pagedGroups = computed(() => {
  const start = (groupCurrentPage.value - 1) * groupPageSize.value
  return filteredGroups.value.slice(start, start + groupPageSize.value)
})
const allGroupsChecked = computed(() => {
  if (pagedGroups.value.length === 0) return false
  return pagedGroups.value.every((item) => checkedGroupIds.value.includes(item.id))
})

function updateGroups(newGroups) {
  groups.value = newGroups
}

function queryGroups() {
  groupCurrentPage.value = 1
  checkedGroupIds.value = []
}

function applySelectedEventFilter() {
  const selected = getBackofficeSelectedEvent(currentUser.value)
  if (!selected) return
  const event = eventList.value.find((item) => Number(item.id) === Number(selected.id))
    || eventList.value.find((item) => item.name === selected.name)
  if (!event) return
  groupFilter.eventName = event.name
  queryGroups()
}

function resetGroups() {
  groupFilter.eventName = ''
  groupFilter.groupName = ''
  groupCurrentPage.value = 1
  checkedGroupIds.value = []
}

function toggleCheckAllGroups() {
  const ids = pagedGroups.value.map((item) => item.id)
  if (allGroupsChecked.value) {
    checkedGroupIds.value = checkedGroupIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedGroupIds.value = [...new Set([...checkedGroupIds.value, ...ids])]
}

function toggleCheckOneGroup(id) {
  if (checkedGroupIds.value.includes(id)) {
    checkedGroupIds.value = checkedGroupIds.value.filter((item) => item !== id)
    return
  }
  checkedGroupIds.value = [...checkedGroupIds.value, id]
}

function toGroupPage(page) {
  if (page < 1 || page > groupTotalPages.value) return
  groupCurrentPage.value = page
}

function onGroupPageSizeChange() {
  groupCurrentPage.value = 1
}

function addGroup() {
  groupModalMode.value = 'add'
  groupForm.id = ''
  groupForm.eventName = ''
  groupForm.matchType = ''
  groupForm.mode = ''
  groupForm.groupName = ''
  groupForm.gender = ''
  groupForm.ageStartDate = ''
  groupForm.ageEndDate = ''
  showGroupModal.value = true
}

function editGroup(item) {
  groupModalMode.value = 'edit'
  groupForm.id = item.id
  groupForm.eventName = item.eventName || ''
  groupForm.matchType = item.matchType || ''
  groupForm.mode = item.mode || '个人'
  groupForm.groupName = item.groupName || ''
  groupForm.gender = item.gender || ''
  groupForm.ageStartDate = item.ageStartDate || '2010-01-01'
  groupForm.ageEndDate = item.ageEndDate || '2011-12-31'
  showGroupModal.value = true
}

function closeGroupModal() {
  showGroupModal.value = false
}

async function submitGroupForm() {
  if (!groupForm.eventName || !groupForm.groupName.trim() || !groupForm.ageStartDate || !groupForm.ageEndDate) {
    showToast('请填写完整信息', 'error')
    return
  }

  loading.value = true
  try {
    const event = eventList.value.find(e => e.name === groupForm.eventName)
    if (!event) {
      showToast('请选择有效的赛事', 'error')
      loading.value = false
      return
    }
    
    if (groupModalMode.value === 'add') {
      const data = {
        eventId: event.id,
        contestId: 1,
        name: groupForm.groupName.trim(),
        years: `${groupForm.ageStartDate} 至 ${groupForm.ageEndDate}`,
        maleItems: '男子项目',
        femaleItems: '女子项目',
      }
      await contestGroupApi.create(data)
      showToast('新增成功', 'success')
    } else {
      const data = {
        id: parseInt(groupForm.id),
        eventId: event.id,
        contestId: 1,
        name: groupForm.groupName.trim(),
        years: `${groupForm.ageStartDate} 至 ${groupForm.ageEndDate}`,
        maleItems: '男子项目',
        femaleItems: '女子项目',
      }
      await contestGroupApi.update(data)
      showToast('保存成功', 'success')
    }
    showGroupModal.value = false
    await loadGroupsFromBackend()
  } catch (error) {
    showToast(error.message || '操作失败', 'error')
  } finally {
    loading.value = false
  }
}

async function deleteGroup(id, name) {
  if (!confirm('确定要删除该组别吗？')) return
  
  loading.value = true
  try {
    const numericId = parseInt(id)
    await contestGroupApi.delete(numericId)
    const newGroups = groups.value.filter((item) => item.id !== id)
    updateGroups(newGroups)
    checkedGroupIds.value = checkedGroupIds.value.filter((x) => x !== id)
    showToast(`已删除组别：${name}`, 'success')
  } catch (error) {
    showToast(error.message || '删除失败', 'error')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">基础信息管理</p>
    <h1>组别管理</h1>

    <section class="query-block group-query">
      <div class="group-query-grid">
        <label>
          <span>赛事名称</span>
          <input v-model="groupFilter.eventName" type="text" placeholder="请输入赛事名称" />
        </label>
        <label>
          <span>组别名称</span>
          <input v-model="groupFilter.groupName" type="text" placeholder="请输入组别名称" />
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="queryGroups">查询</button>
          <button class="btn btn-muted" type="button" @click="resetGroups">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split">
        <button class="btn btn-primary" type="button" @click="addGroup">新增</button>
      </div>

      <div class="table-wrap">
        <table class="data-table group-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allGroupsChecked" @change="toggleCheckAllGroups" /></th>
              <th>赛事名称</th>
              <th>组别名称</th>
              <th>竞技类型</th>
              <th>性别</th>
              <th>创建者</th>
              <th>更新时间</th>
              <th>最后更新者</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedGroups" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedGroupIds.includes(item.id)" @change="toggleCheckOneGroup(item.id)" /></td>
              <td>{{ item.eventName }}</td>
              <td>{{ item.groupName }}</td>
              <td>{{ item.matchType }}</td>
              <td>{{ item.gender }}</td>
              <td>{{ item.creator }}</td>
              <td>{{ item.updatedAt }}</td>
              <td>{{ item.updater }}</td>
              <td class="op-col">
                <button class="text-op" type="button" @click="editGroup(item)">编辑</button>
                <button class="text-op danger" type="button" @click="deleteGroup(item.id, item.groupName)">删除</button>
              </td>
            </tr>
            <tr v-if="pagedGroups.length === 0"><td colspan="9" class="empty-cell">暂无匹配数据</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="groupPageSize" @change="onGroupPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ groupTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toGroupPage(groupCurrentPage - 1)">‹</button>
          <span class="page-no">{{ groupCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toGroupPage(groupCurrentPage + 1)">›</button>
          <span>/ {{ groupTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showGroupModal" @click.self="closeGroupModal">
      <section class="group-op-modal">
        <header class="group-op-head">
          <h3>组别管理_操作页</h3>
          <button type="button" class="modal-close" @click="closeGroupModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="group-op-body">
          <label class="full-row">
            <span><i>*</i>比赛名称</span>
            <select v-model="groupForm.eventName">
              <option value="">请选择</option>
              <option v-for="name in eventOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label>
            <span><i>*</i>比赛类型</span>
            <select v-model="groupForm.matchType">
              <option value="">请选择</option>
              <option v-for="name in matchTypeOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label>
            <span><i>*</i>组别名称</span>
            <input v-model="groupForm.groupName" type="text" placeholder="请输入" />
          </label>

          <label>
            <span><i>*</i>比赛模式</span>
            <select v-model="groupForm.mode">
              <option value="">请选择</option>
              <option v-for="name in modeOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label>
            <span><i>*</i>性别</span>
            <select v-model="groupForm.gender">
              <option value="">请选择</option>
              <option v-for="name in genderOptions" :key="name" :value="name">{{ name }}</option>
            </select>
          </label>

          <label>
            <span><i>*</i>年龄段开始日期</span>
            <input v-model="groupForm.ageStartDate" type="date" />
          </label>

          <label>
            <span><i>*</i>年龄段结束日期</span>
            <input v-model="groupForm.ageEndDate" type="date" />
          </label>
        </div>

        <div class="modal-actions">
          <button class="btn btn-primary" type="button" @click="submitGroupForm">{{ groupModalMode === 'edit' ? '保存' : '添加' }}</button>
          <button class="btn btn-outline" type="button" @click="closeGroupModal">取消</button>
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
.group-query .group-query-grid { display: grid; grid-template-columns: 1fr 1fr auto; gap: 0.85rem; align-items: end; }
.group-query .group-query-grid label { display: grid; gap: 0.35rem; }
.group-query .group-query-grid span { font-size: 0.9rem; color: #374151; }
.group-query .group-query-grid input {
  height: 42px;
  border: 1px solid rgba(148, 163, 184, 0.45);
  border-radius: 12px;
  background: linear-gradient(180deg, #ffffff 0%, #f8fafc 100%);
  padding: 0 0.82rem;
  box-shadow: inset 0 1px 2px rgba(15, 23, 42, 0.05);
  transition: border-color 0.2s ease, box-shadow 0.2s ease, background 0.2s ease;
}
.group-query .group-query-grid input:focus {
  outline: none;
  border-color: #60a5fa;
  background: #fff;
  box-shadow: 0 0 0 3px rgba(37, 99, 235, 0.12);
}
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.group-table { min-width: 1320px; }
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
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.5); }

.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.group-op-modal { width: min(900px, 100%); max-height: calc(100vh - 2rem); overflow: auto; background: #fff; border-radius: 8px; border: 1px solid #e5e7eb; }
.group-op-head { display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.group-op-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; color: #6b7280; cursor: pointer; line-height: 1; }
.group-op-body { padding: 1.2rem; display: grid; grid-template-columns: 1fr 1fr; gap: 1rem 1.2rem; }
.group-op-body label { display: grid; gap: 0.35rem; }
.group-op-body label.full-row { grid-column: 1 / -1; }
.group-op-body span { font-size: 0.95rem; color: #111827; font-weight: 500; line-height: 1.3; }
.group-op-body span i { color: #ef4444; font-style: normal; margin-right: 4px; }
.group-op-body input, .group-op-body select { height: 44px; border: 1px solid #d1d5db; border-radius: 6px; padding: 0 0.75rem; font-size: 1rem; color: #374151; background: #fff; }
.group-op-body input[type="date"] { font-family: inherit; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; padding: 0.8rem 1.2rem 1.2rem; }
.modal-actions .btn { min-width: 96px; height: 44px; border-radius: 6px; font-size: 1rem; }

@media (max-width: 1280px) { .group-query .group-query-grid { grid-template-columns: 1fr; } .query-actions.vertical { flex-direction: row; justify-content: flex-end; min-width: 0; } .query-actions.vertical .btn { min-width: 96px; } .group-op-body { grid-template-columns: 1fr; } }
@media (max-width: 700px) { .query-grid { grid-template-columns: 1fr; } .query-actions { justify-content: flex-start; } .pager { flex-direction: column; align-items: flex-start; } }
</style>
