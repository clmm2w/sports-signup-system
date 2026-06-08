<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import RegionPicker from '../../components/RegionPicker.vue'
import { useAuth } from '../../composables/useAuth'
import { useToast } from '../../composables/useToast'
import { athleteApi, coachApi, signupApi, signupDetailApi, signupCoachApi, eventApi, contestGroupApi } from '../../utils/api'
import { getIdCardBirthdate, getIdCardError, normalizeIdCard } from '../../utils/idCard'
import * as XLSX from 'xlsx'
import athleteTemplateUrl from '../../assets/files/运动员批量导入模板.xlsx?url'

const router = useRouter()
const { currentUser, updateUnit } = useAuth()
const { showToast } = useToast()

const activeTab = ref('athlete')
const showUnitModal = ref(false)
const showAthleteModal = ref(false)
const showTeamModal = ref(false)
const athleteMode = ref('add')
const teamMode = ref('add')
const athleteImportInput = ref(null)

const unitForm = reactive({
  name: '',
  contactPerson: '',
  contactPhone: '',
  type: '个人',
  area: '',
  address: '',
})

const athleteForm = reactive({
  id: '',
  name: '',
  gender: '男',
  birthDate: '',
  idNumber: '',
  phone: '',
})

const teamForm = reactive({
  id: '',
  name: '',
  role: '教练',
  phone: '',
  idNumber: '',
})

const athleteFilter = reactive({ gender: '', keyword: '' })
const teamFilter = reactive({ role: '', keyword: '' })

const loading = ref(false)
const athletes = ref([])
const teamMembers = ref([])
const signupList = ref([])

const showDetailModal = ref(false)
const currentSignup = ref(null)
const detailData = ref({ coaches: [], athletes: [] })

const unit = computed(() => currentUser.value?.unit || null)

// 加载运动员数据
async function loadAthletes() {
  if (!unit.value) return
  
  loading.value = true
  try {
    const response = await athleteApi.getList({ unitId: unit.value.id })
    athletes.value = response.data.map(item => ({
      id: item.id,
      name: item.name,
      gender: item.gender,
      birthDate: item.birthdate ? item.birthdate.split('T')[0] : '',
      idNumber: item.idCard,
      phone: item.phone || ''
    }))
  } catch (error) {
    console.error('加载运动员数据失败:', error)
    showToast('加载运动员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

// 加载团队成员数据
async function loadTeamMembers() {
  if (!unit.value) return
  
  loading.value = true
  try {
    const response = await coachApi.getList({ unitId: unit.value.id })
    teamMembers.value = response.data.map(item => ({
      id: item.id,
      name: item.name,
      role: item.role || '教练',
      phone: item.phone || '',
      idNumber: item.idNumber || ''
    }))
  } catch (error) {
    console.error('加载团队成员数据失败:', error)
    showToast('加载团队成员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadSignupInfo() {
  if (!unit.value) return
  
  loading.value = true
  try {
    const [signupRes, eventRes] = await Promise.all([
      signupApi.getByUnitId(unit.value.id),
      eventApi.getList()
    ])
    
    const signups = signupRes.data || []
    const events = eventRes.data || []
    
    const eventMap = new Map()
    events.forEach(e => eventMap.set(e.id, e))
    
    signupList.value = signups.map(s => ({
      id: s.id,
      eventId: s.eventId,
      eventName: eventMap.get(s.eventId)?.name || '未知赛事',
      status: s.status,
      createdAt: s.createdAt ? new Date(s.createdAt).toLocaleString('zh-CN') : ''
    }))
  } catch (error) {
    console.error('加载报名信息失败:', error)
    showToast('加载报名信息失败', 'error')
  } finally {
    loading.value = false
  }
}

function getSignupStatusLabel(status) {
  switch (status) {
    case 'approved': return '已通过'
    case 'rejected': return '已驳回'
    default: return '待审核'
  }
}

async function withdrawSignup(item) {
  if (!confirm(`确定要撤回「${item.eventName}」的报名吗？此操作不可恢复。`)) return

  loading.value = true
  try {
    await signupApi.delete(parseInt(item.id))
    signupList.value = signupList.value.filter(s => s.id !== item.id)
    showToast('报名已撤回', 'success')
  } catch (error) {
    console.error('撤回报名失败:', error)
    showToast('撤回失败，请重试', 'error')
  } finally {
    loading.value = false
  }
}

async function viewFullDetail(item) {
  currentSignup.value = item
  loading.value = true
  try {
    const [coachRes, detailRes, contestGroupRes] = await Promise.all([
      signupCoachApi.getBySignupId(parseInt(item.id)),
      signupDetailApi.getBySignupId(parseInt(item.id)),
      contestGroupApi.getList()
    ])
    
    const coaches = coachRes.data || []
    const athletes = detailRes.data || []
    const contestGroups = contestGroupRes.data || []
    
    const coachMap = new Map()
    try {
      const allCoaches = await coachApi.getList({ unitId: unit.value.id })
      allCoaches.data?.forEach(c => coachMap.set(c.id, c))
    } catch (e) {
      console.error('加载教练列表失败', e)
    }
    
    const coachList = []
    coaches.forEach(sc => {
      const coach = coachMap.get(sc.coachId)
      coachList.push({
        id: sc.id,
        coachId: sc.coachId,
        name: coach?.name || '未知',
        role: coach?.role || '未知',
        idCard: coach?.idNumber || '未知',
        phone: coach?.phone || '未知'
      })
    })
    
    const athleteMap = new Map()
    try {
      const allAthletes = await athleteApi.getList({ unitId: unit.value.id })
      allAthletes.data?.forEach(a => athleteMap.set(a.id, a))
    } catch (e) {
      console.error('加载运动员列表失败', e)
    }
    
    const athleteList = []
    athletes.forEach(sd => {
      const athlete = athleteMap.get(sd.athleteId)
      const group = contestGroups.find(g => g.id === sd.contestGroupId)
      athleteList.push({
        id: sd.id,
        athleteId: sd.athleteId,
        name: athlete?.name || '未知',
        idCard: athlete?.idCard || '未知',
        gender: athlete?.gender || '未知',
        phone: athlete?.phone || '未知',
        groupName: group?.name || '未知',
        level: sd.item || '未知'
      })
    })
    
    detailData.value = {
      coaches: coachList,
      athletes: athleteList
    }
    showDetailModal.value = true
  } catch (error) {
    console.error('加载详情失败:', error)
    showToast('加载详情失败', 'error')
  } finally {
    loading.value = false
  }
}

function closeDetailModal() {
  showDetailModal.value = false
  currentSignup.value = null
  detailData.value = { coaches: [], athletes: [] }
}

onMounted(() => {
  if (unit.value) {
    loadAthletes()
    loadTeamMembers()
    loadSignupInfo()
  }
})

function goBack() {
  if (window.history.length > 1) {
    router.back()
    return
  }
  router.push('/profile')
}

function openUnitModal() {
  if (!unit.value) return
  unitForm.name = unit.value.name || ''
  unitForm.contactPerson = unit.value.contactPerson || ''
  unitForm.contactPhone = unit.value.contactPhone || ''
  unitForm.type = unit.value.type || '个人'
  unitForm.area = unit.value.area || ''
  unitForm.address = unit.value.address || ''
  showUnitModal.value = true
}

async function saveUnit() {
  if (!unitForm.name.trim() || !unitForm.contactPerson.trim() || !unitForm.contactPhone.trim() || !unitForm.area.trim()) {
    showToast('请完整填写单位信息（含所属地区）', 'error')
    return
  }

  try {
    const result = await updateUnit({
      name: unitForm.name.trim(),
      contactPerson: unitForm.contactPerson.trim(),
      contactPhone: unitForm.contactPhone.trim(),
      type: unitForm.type,
      area: unitForm.area.trim(),
      address: unitForm.address.trim(),
    })
    
    if (result.ok) {
      showUnitModal.value = false
      showToast('单位信息已更新', 'success')
    } else {
      showToast(result.message, 'error')
    }
  } catch (error) {
    console.error('保存单位信息失败:', error)
    showToast('保存单位信息失败，请重试', 'error')
  }
}

const filteredAthletes = computed(() => {
  return athletes.value.filter((item) => {
    const genderMatch = !athleteFilter.gender || item.gender === athleteFilter.gender
    const keyword = athleteFilter.keyword.trim()
    const keywordMatch = !keyword || item.name.includes(keyword) || item.idNumber.includes(keyword)
    return genderMatch && keywordMatch
  })
})

const filteredTeam = computed(() => {
  return teamMembers.value.filter((item) => {
    const roleMatch = !teamFilter.role || item.role === teamFilter.role
    const keyword = teamFilter.keyword.trim()
    const keywordMatch = !keyword || item.name.includes(keyword) || item.phone.includes(keyword)
    return roleMatch && keywordMatch
  })
})

function resetAthleteFilter() {
  athleteFilter.gender = ''
  athleteFilter.keyword = ''
}

function resetTeamFilter() {
  teamFilter.role = ''
  teamFilter.keyword = ''
}

function openAthleteModal(mode, item = null) {
  athleteMode.value = mode

  if (mode === 'edit' && item) {
    athleteForm.id = item.id
    athleteForm.name = item.name
    athleteForm.gender = item.gender
    athleteForm.birthDate = item.birthDate
    athleteForm.idNumber = item.idNumber
    athleteForm.phone = item.phone || ''
  } else {
    athleteForm.id = ''
    athleteForm.name = ''
    athleteForm.gender = '男'
    athleteForm.birthDate = ''
    athleteForm.idNumber = ''
    athleteForm.phone = ''
  }

  showAthleteModal.value = true
}

function normalizeDateValue(value) {
  if (value === null || value === undefined || value === '') return ''

  if (typeof value === 'number') {
    const parsed = XLSX.SSF.parse_date_code(value)
    if (!parsed) return ''
    const yyyy = String(parsed.y).padStart(4, '0')
    const mm = String(parsed.m).padStart(2, '0')
    const dd = String(parsed.d).padStart(2, '0')
    return `${yyyy}-${mm}-${dd}`
  }

  let text = String(value).trim().replace(/[./]/g, '-')
  text = text.split(' ')[0]
  if (/^\d{4}-\d{1,2}-\d{1,2}$/.test(text)) {
    const [y, m, d] = text.split('-')
    return `${y}-${m.padStart(2, '0')}-${d.padStart(2, '0')}`
  }

  return ''
}

function normalizeGender(value) {
  const raw = String(value || '').trim()
  if (!raw) return '男'
  if (['男', 'male', 'Male', 'M', 'm'].includes(raw)) return '男'
  if (['女', 'female', 'Female', 'F', 'f'].includes(raw)) return '女'
  return ''
}

function openAthleteImport() {
  athleteImportInput.value?.click()
}

function exportAthleteTemplate() {
  const link = document.createElement('a')
  link.href = athleteTemplateUrl
  link.setAttribute('download', '运动员批量导入模板.xlsx')
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)

  showToast('模板已导出', 'success')
}

async function handleAthleteImportChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  try {
    const buffer = await file.arrayBuffer()
    const workbook = XLSX.read(buffer, { type: 'array' })
    const firstSheetName = workbook.SheetNames[0]
    if (!firstSheetName) {
      showToast('导入失败：文件中没有可用工作表', 'error')
      return
    }

    const sheet = workbook.Sheets[firstSheetName]
    const rows = XLSX.utils.sheet_to_json(sheet, { header: 1, raw: true, defval: '' })

    if (!rows.length) {
      showToast('导入失败：模板内容为空', 'error')
      return
    }

    const expectedHeaders = ['姓名', '性别', '出生日期', '身份证号', '联系电话']
    const actualHeaders = rows[0].map((item) => String(item || '').trim())
    const headerOk = expectedHeaders.every((h, i) => h === actualHeaders[i])

    if (!headerOk) {
      showToast('导入失败：表头不匹配，请先导出模板后填写', 'error')
      return
    }

    const dataRows = rows.slice(1).filter((row) => row.some((cell) => String(cell || '').trim() !== ''))
    if (!dataRows.length) {
      showToast('导入失败：没有可导入的数据行', 'error')
      return
    }

    const errors = []
    const records = []

    dataRows.forEach((row, rowIndex) => {
      const lineNo = rowIndex + 2
      const name = String(row[0] || '').trim()
      const gender = normalizeGender(row[1])
      const birthDate = normalizeDateValue(row[2])
      const idNumber = normalizeIdCard(row[3])
      const phone = String(row[4] || '').trim()
      const idCardError = getIdCardError(idNumber)
      const idBirthdate = getIdCardBirthdate(idNumber)

      if (!name) errors.push(`第${lineNo}行：姓名不能为空`)
      if (!gender) errors.push(`第${lineNo}行：性别仅支持男/女`)
      if (!birthDate) errors.push(`第${lineNo}行：出生日期格式错误，应为YYYY-MM-DD`)
      if (!idNumber) errors.push(`第${lineNo}行：身份证号不能为空`)
      if (idNumber && idCardError) errors.push(`第${lineNo}行：${idCardError}`)
      if (birthDate && idBirthdate && birthDate !== idBirthdate) errors.push(`第${lineNo}行：出生日期与身份证号不一致`)

      if (name && gender && birthDate && idNumber && !idCardError && (!idBirthdate || birthDate === idBirthdate)) {
        records.push({
          name,
          gender,
          birthdate: birthDate,
          idCard: idNumber,
          phone,
          unitId: unit.value?.id,
        })
      }
    })

    if (errors.length) {
      showToast(`导入失败：${errors[0]}`, 'error')
      return
    }

    loading.value = true
    try {
      await athleteApi.batchCreate(records)
      await loadAthletes()
      showToast(`导入完成：共${records.length}条数据`, 'success')
    } catch (apiError) {
      console.error('批量导入失败:', apiError)
      showToast('导入失败：保存到数据库时出错', 'error')
    } finally {
      loading.value = false
    }
  } catch (error) {
    console.error('导入失败:', error)
    showToast('导入失败：文件解析异常，请检查文件格式', 'error')
  } finally {
    event.target.value = ''
  }
}

async function saveAthlete() {
  if (!athleteForm.name.trim() || !athleteForm.idNumber.trim() || !athleteForm.birthDate) {
    showToast('请完整填写必填项后再提交', 'error')
    return
  }
  const idNumber = normalizeIdCard(athleteForm.idNumber)
  const idCardError = getIdCardError(idNumber)
  if (idCardError) {
    showToast(idCardError, 'error')
    return
  }
  const idBirthdate = getIdCardBirthdate(idNumber)
  if (idBirthdate && athleteForm.birthDate !== idBirthdate) {
    showToast('出生日期与身份证号不一致', 'error')
    return
  }

  if (!unit.value) {
    showToast('请先绑定单位', 'error')
    return
  }

  loading.value = true
  try {
    const athleteData = {
      unitId: unit.value.id,
      name: athleteForm.name.trim(),
      idCard: idNumber,
      gender: athleteForm.gender,
      birthdate: athleteForm.birthDate
    }

    if (athleteMode.value === 'add') {
      await athleteApi.create(athleteData)
    } else {
      await athleteApi.update({ ...athleteData, id: athleteForm.id })
    }

    showAthleteModal.value = false
    await loadAthletes()
    showToast(athleteMode.value === 'add' ? '运动员新增成功' : '运动员信息已更新', 'success')
  } catch (error) {
    console.error('保存运动员数据失败:', error)
    showToast('保存运动员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

async function removeAthlete(id) {
  loading.value = true
  try {
    await athleteApi.delete(id)
    await loadAthletes()
    showToast('运动员已删除', 'success')
  } catch (error) {
    console.error('删除运动员数据失败:', error)
    showToast('删除运动员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

function openTeamModal(mode, item = null) {
  teamMode.value = mode

  if (mode === 'edit' && item) {
    teamForm.id = item.id
    teamForm.name = item.name
    teamForm.role = item.role
    teamForm.phone = item.phone
    teamForm.idNumber = item.idNumber || ''
  } else {
    teamForm.id = ''
    teamForm.name = ''
    teamForm.role = '教练'
    teamForm.phone = ''
    teamForm.idNumber = ''
  }

  showTeamModal.value = true
}

async function saveTeamMember() {
  if (!teamForm.name.trim() || !teamForm.role) {
    showToast('请完整填写成员信息后再提交', 'error')
    return
  }

  if (!unit.value) {
    showToast('请先绑定单位', 'error')
    return
  }

  loading.value = true
  try {
    const memberData = {
      unitId: unit.value.id,
      name: teamForm.name.trim(),
      role: teamForm.role,
      phone: teamForm.phone || '',
      idNumber: teamForm.idNumber || ''
    }

    if (teamMode.value === 'add') {
      await coachApi.create(memberData)
    } else {
      await coachApi.update({ ...memberData, id: teamForm.id })
    }

    showTeamModal.value = false
    await loadTeamMembers()
    showToast(teamMode.value === 'add' ? '成员新增成功' : '成员信息已更新', 'success')
  } catch (error) {
    console.error('保存团队成员数据失败:', error)
    showToast('保存团队成员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

async function removeTeamMember(id) {
  loading.value = true
  try {
    await coachApi.delete(id)
    await loadTeamMembers()
    showToast('成员已删除', 'success')
  } catch (error) {
    console.error('删除团队成员数据失败:', error)
    showToast('删除团队成员数据失败', 'error')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <main class="unit-page">
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级">←</button>

    <section class="container" v-if="unit">
      <header class="summary-card glass">
        <div class="summary-avatar">单位</div>
        <div class="summary-main">
          <h1>{{ unit.name }}</h1>
          <p>联系人：{{ unit.contactPerson || '-' }} / {{ unit.contactPhone || '-' }}</p>
        </div>
        <button class="summary-edit" type="button" @click="openUnitModal">修改资料</button>
      </header>

      <section class="tab-card glass">
        <button type="button" :class="['tab-btn', { active: activeTab === 'athlete' }]" @click="activeTab = 'athlete'">普通运动员</button>
        <button type="button" :class="['tab-btn', { active: activeTab === 'team' }]" @click="activeTab = 'team'">团队管理</button>
        <button type="button" :class="['tab-btn', { active: activeTab === 'signup' }]" @click="activeTab = 'signup'">报名信息</button>
      </section>

      <section class="table-card glass" v-if="activeTab === 'athlete'">
        <div class="table-tools">
          <select v-model="athleteFilter.gender">
            <option value="">请选择性别</option>
            <option value="男">男</option>
            <option value="女">女</option>
          </select>
          <input v-model="athleteFilter.keyword" type="text" placeholder="输入姓名、身份证号搜索" />
          <button class="tool-btn" type="button" @click="resetAthleteFilter">重置</button>
          <p>共计{{ filteredAthletes.length }}名运动员</p>
          <button class="add-btn" type="button" @click="openAthleteModal('add')">＋ 新增运动员</button>
        </div>

        <table class="data-table">
          <thead>
            <tr>
              <th>姓名</th>
              <th>性别</th>
              <th>出生日期</th>
              <th>身份证号</th>
              <th>联系电话</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in filteredAthletes" :key="item.id">
              <td>{{ item.name }}</td>
              <td><span class="tag blue">{{ item.gender }}</span></td>
              <td>{{ item.birthDate }}</td>
              <td>{{ item.idNumber }}</td>
              <td>{{ item.phone || '-' }}</td>
              <td>
                <button class="row-btn edit" type="button" @click="openAthleteModal('edit', item)">编辑</button>
                <button class="row-btn delete" type="button" @click="removeAthlete(item.id)">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
      </section>

      <section class="table-card glass" v-if="activeTab === 'team'">
        <div class="table-tools">
          <select v-model="teamFilter.role">
            <option value="">选择职务类型</option>
            <option value="教练">教练</option>
            <option value="领队">领队</option>
            <option value="工作人员">工作人员</option>
          </select>
          <input v-model="teamFilter.keyword" type="text" placeholder="输入姓名、联系电话搜索" />
          <button class="tool-btn" type="button" @click="resetTeamFilter">重置</button>
          <p>共计{{ filteredTeam.length }}名成员</p>
          <button class="add-btn" type="button" @click="openTeamModal('add')">＋ 新增成员</button>
        </div>

        <table class="data-table">
          <thead>
            <tr>
              <th>姓名</th>
              <th>职务</th>
              <th>身份证号</th>
              <th>联系电话</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in filteredTeam" :key="item.id">
              <td>{{ item.name }}</td>
              <td><span class="tag blue">{{ item.role }}</span></td>
              <td>{{ item.idNumber || '-' }}</td>
              <td>{{ item.phone || '-' }}</td>
              <td>
                <button class="row-btn edit" type="button" @click="openTeamModal('edit', item)">编辑</button>
                <button class="row-btn delete" type="button" @click="removeTeamMember(item.id)">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
      </section>

      <section class="table-card glass" v-if="activeTab === 'signup'">
        <div class="table-tools">
          <p>共计{{ signupList.length }}条报名记录</p>
        </div>

        <table class="data-table" v-if="signupList.length > 0">
          <thead>
            <tr>
              <th>赛事名称</th>
              <th>报名状态</th>
              <th>报名时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in signupList" :key="item.id">
              <td>{{ item.eventName }}</td>
              <td>
                <span :class="['tag', item.status === 'approved' ? 'green' : item.status === 'rejected' ? 'red' : 'blue']">
                  {{ getSignupStatusLabel(item.status) }}
                </span>
              </td>
              <td>{{ item.createdAt }}</td>
              <td>
                <button class="row-btn edit" type="button" @click="viewFullDetail(item)">查看详情</button>
                <button class="row-btn delete" type="button" @click="withdrawSignup(item)">撤回</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty-tip">暂无报名信息</div>
      </section>
    </section>

    <div class="modal-mask" v-if="showDetailModal" @click.self="closeDetailModal">
      <section class="detail-modal">
        <header class="detail-head">
          <h3>报名详情</h3>
          <button type="button" class="modal-close" @click="closeDetailModal">×</button>
        </header>

        <div class="detail-body">
          <div class="detail-summary">
            <div class="summary-item">
              <span class="summary-label">比赛名称</span>
              <span class="summary-value">{{ currentSignup?.eventName }}</span>
            </div>
            <div class="summary-item">
              <span class="summary-label">报名状态</span>
              <span :class="['tag', currentSignup?.status === 'approved' ? 'green' : currentSignup?.status === 'rejected' ? 'red' : 'blue']">
                {{ getSignupStatusLabel(currentSignup?.status) }}
              </span>
            </div>
          </div>

          <div class="detail-section">
            <h4 class="section-title">教练/领队信息</h4>
            <div v-if="detailData.coaches.length === 0" class="empty-tip">暂无教练/领队信息</div>
            <div v-else class="detail-table-wrap">
              <table class="detail-table">
                <thead>
                  <tr>
                    <th>姓名</th>
                    <th>角色</th>
                    <th>身份证号</th>
                    <th>联系电话</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="coach in detailData.coaches" :key="coach.id">
                    <td>{{ coach.name }}</td>
                    <td>{{ coach.role }}</td>
                    <td>{{ coach.idCard }}</td>
                    <td>{{ coach.phone }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>

          <div class="detail-section">
            <h4 class="section-title">运动员信息</h4>
            <div v-if="detailData.athletes.length === 0" class="empty-tip">暂无运动员信息</div>
            <div v-else class="detail-table-wrap">
              <table class="detail-table">
                <thead>
                  <tr>
                    <th>姓名</th>
                    <th>性别</th>
                    <th>身份证号</th>
                    <th>联系电话</th>
                    <th>项目组别</th>
                    <th>级别</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="athlete in detailData.athletes" :key="athlete.id">
                    <td>{{ athlete.name }}</td>
                    <td>{{ athlete.gender }}</td>
                    <td>{{ athlete.idCard }}</td>
                    <td>{{ athlete.phone }}</td>
                    <td>{{ athlete.groupName }}</td>
                    <td>{{ athlete.level }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>

        <div class="modal-actions roomy-actions">
          <button class="btn btn-outline" type="button" @click="closeDetailModal">关闭</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showUnitModal" @click.self="showUnitModal = false">
      <section class="unit-modal glass">
        <h3>修改资料</h3>

        <label>
          <span>单位名称</span>
          <input v-model="unitForm.name" type="text" />
        </label>

        <p class="modal-note">注：单位类型选择为个人时，单位名称请设置为“张三（个人）”</p>

        <label>
          <span>联系人</span>
          <input v-model="unitForm.contactPerson" type="text" />
        </label>

        <label>
          <span>联系电话</span>
          <input v-model="unitForm.contactPhone" type="text" />
        </label>

        <label>
          <span>单位类型</span>
          <select v-model="unitForm.type">
            <option>个人</option>
            <option>学校</option>
            <option>俱乐部</option>
            <option>其他</option>
          </select>
        </label>

        <label>
          <span>所属地区</span>
          <RegionPicker v-model="unitForm.area" />
        </label>

        <label>
          <span>详细地址</span>
          <input v-model="unitForm.address" type="text" />
        </label>
        <p class="modal-note">注：请设置正确的地址，该地址可作为证书邮寄地址</p>

        <div class="modal-actions">
          <button class="tool-btn" type="button" @click="saveUnit">提交数据</button>
          <button class="row-btn delete" type="button" @click="showUnitModal = false">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showAthleteModal" @click.self="showAthleteModal = false">
      <section class="member-modal glass">
        <div class="member-modal-head">
          <h3>{{ athleteMode === 'add' ? '新增运动员' : '编辑运动员信息' }}</h3>
          <div class="head-actions">
            <button class="export-btn" type="button" @click="exportAthleteTemplate">导出模板</button>
            <button class="import-btn" type="button" @click="openAthleteImport">批量导入（Excel）</button>
            <input
              ref="athleteImportInput"
              type="file"
              accept=".xlsx,.xls,.csv"
              class="hidden-file-input"
              @change="handleAthleteImportChange"
            />
          </div>
        </div>
        <div class="avatar-upload">＋<br />头像</div>

        <div class="form-grid">
          <label>
            <span>* 姓名</span>
            <input v-model="athleteForm.name" type="text" placeholder="请输入运动员姓名" />
          </label>

          <label>
            <span>* 性别</span>
            <select v-model="athleteForm.gender">
              <option>男</option>
              <option>女</option>
            </select>
          </label>

          <label>
            <span>* 出生日期</span>
            <input v-model="athleteForm.birthDate" type="date" />
          </label>

          <label>
            <span>* 身份证号</span>
            <input v-model="athleteForm.idNumber" type="text" placeholder="请输入运动员身份证号" />
          </label>

          <label>
            <span>联系电话</span>
            <input v-model="athleteForm.phone" type="text" placeholder="请输入联系电话" />
          </label>
        </div>

        <div class="modal-actions">
          <button class="row-btn muted" type="button" @click="showAthleteModal = false">取消</button>
          <button class="tool-btn" type="button" @click="saveAthlete">确定</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showTeamModal" @click.self="showTeamModal = false">
      <section class="member-modal glass">
        <h3>{{ teamMode === 'add' ? '新增成员' : '编辑成员信息' }}</h3>
        <div class="avatar-upload">＋<br />头像</div>

        <div class="form-grid">
          <label>
            <span>* 姓名</span>
            <input v-model="teamForm.name" type="text" placeholder="请输入成员姓名" />
          </label>

          <label>
            <span>* 职务</span>
            <select v-model="teamForm.role">
              <option>教练</option>
              <option>领队</option>
              <option>工作人员</option>
            </select>
          </label>

          <label>
            <span>身份证号</span>
            <input v-model="teamForm.idNumber" type="text" placeholder="请输入身份证号" />
          </label>

          <label>
            <span>* 联系电话</span>
            <input v-model="teamForm.phone" type="text" placeholder="请输入联系电话" />
          </label>
        </div>

        <div class="modal-actions">
          <button class="row-btn muted" type="button" @click="showTeamModal = false">取消</button>
          <button class="tool-btn" type="button" @click="saveTeamMember">确定</button>
        </div>
      </section>
    </div>
  </main>
</template>

<style scoped>
.unit-page {
  min-height: 100vh;
  background:
    radial-gradient(circle at 10% 8%, rgba(255, 106, 0, 0.14) 0%, transparent 34%),
    linear-gradient(180deg, #f8f8f9 0%, #eeeff2 100%);
  padding: 1rem;
}

.back-up {
  position: fixed;
  top: 1.05rem;
  left: 1.05rem;
  z-index: 30;
  width: 42px;
  height: 42px;
  border: 1px solid rgba(255, 106, 0, 0.38);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.92);
  color: #9a3412;
  font-size: 1.18rem;
  font-weight: 700;
  display: grid;
  place-items: center;
  cursor: pointer;
}

.container {
  width: min(1280px, 100%);
  margin: 0 auto;
  display: grid;
  gap: 1rem;
}

.glass {
  background: rgba(255, 255, 255, 0.86);
  border: 1px solid rgba(255, 106, 0, 0.16);
  border-radius: 14px;
  box-shadow: 0 10px 22px rgba(15, 23, 42, 0.07);
}

.summary-card {
  padding: 1rem;
  display: grid;
  grid-template-columns: 88px 1fr auto;
  gap: 1rem;
  align-items: center;
}

.summary-avatar {
  width: 88px;
  height: 88px;
  border: 1px solid rgba(255, 106, 0, 0.24);
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #c2410c;
  background: linear-gradient(145deg, #fff2e8, #fff8f3);
}

.summary-main h1 { font-size: 1.45rem; margin: 0; }
.summary-main p { margin: 0.3rem 0 0; color: #475569; }

.summary-edit {
  border: none;
  background: transparent;
  color: #2563eb;
  cursor: pointer;
  font-size: 1.08rem;
}

.tab-card { padding: 0.62rem 1rem 0; }

.tab-btn {
  border: none;
  background: transparent;
  padding: 0.72rem 1.08rem;
  color: #374151;
  cursor: pointer;
  border-bottom: 2px solid transparent;
}

.tab-btn.active {
  color: #2563eb;
  border-bottom-color: #3b82f6;
}

.table-card { padding: 0.95rem; }

.table-tools {
  display: grid;
  grid-template-columns: 180px 300px auto auto 1fr auto;
  gap: 0.62rem;
  align-items: center;
  margin-bottom: 0.9rem;
}

.table-tools select,
.table-tools input {
  height: 40px;
  border: 1px solid rgba(148, 163, 184, 0.5);
  border-radius: 8px;
  padding: 0 0.7rem;
}

.table-tools p {
  color: #475569;
  font-size: 0.98rem;
}

.tool-btn {
  border: none;
  background: #2f8cf0;
  color: #fff;
  border-radius: 8px;
  height: 40px;
  padding: 0 1rem;
  cursor: pointer;
}

.add-btn {
  border: none;
  background: #ff4d4f;
  color: #fff;
  border-radius: 8px;
  height: 40px;
  padding: 0 1rem;
  cursor: pointer;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
}

.data-table th,
.data-table td {
  border: 1px solid #e5e7eb;
  padding: 0.82rem 0.66rem;
  text-align: center;
}

.data-table th { font-size: 1rem; font-weight: 600; }
.data-table td { font-size: 0.98rem; color: #334155; }

.tag {
  display: inline-block;
  border-radius: 8px;
  padding: 0.18rem 0.45rem;
}

.tag.green {
  color: #166534;
  background: rgba(34, 197, 94, 0.12);
  border: 1px solid rgba(34, 197, 94, 0.35);
}

.tag.red {
  color: #991b1b;
  background: rgba(239, 68, 68, 0.12);
  border: 1px solid rgba(239, 68, 68, 0.35);
}

.empty-tip {
  text-align: center;
  padding: 2rem;
  color: #64748b;
}

.tag.blue {
  color: #2563eb;
  background: rgba(59, 130, 246, 0.12);
  border: 1px solid rgba(59, 130, 246, 0.35);
}

.row-btn {
  border: none;
  border-radius: 8px;
  padding: 0.38rem 0.6rem;
  cursor: pointer;
}

.row-btn.edit {
  color: #2563eb;
  background: rgba(59, 130, 246, 0.1);
}

.row-btn.delete {
  color: #fff;
  background: #ef4444;
}

.row-btn.muted {
  color: #475569;
  background: #eef2f7;
}

.detail-modal {
  width: min(900px, 100%);
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  max-height: calc(100vh - 2rem);
  overflow: auto;
}

.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.9rem 1.2rem;
  border-bottom: 1px solid #e5e7eb;
}

.detail-head h3 {
  margin: 0;
  font-size: 1.2rem;
  color: #0f172a;
  font-weight: 600;
}

.modal-close {
  border: none;
  background: transparent;
  font-size: 1.8rem;
  line-height: 1;
  color: #6b7280;
  cursor: pointer;
}

.detail-body {
  padding: 1.2rem;
}

.detail-summary {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0.8rem;
  margin-bottom: 1.5rem;
  padding-bottom: 1rem;
  border-bottom: 1px solid #e5e7eb;
}

.summary-item {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.summary-label {
  font-size: 0.9rem;
  color: #64748b;
}

.summary-value {
  font-weight: 600;
  color: #1f2937;
}

.detail-section {
  margin-bottom: 1.2rem;
}

.section-title {
  font-size: 1rem;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 0.6rem;
  padding-left: 0.3rem;
  border-left: 3px solid #2563eb;
}

.detail-table-wrap {
  overflow: auto;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
}

.detail-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.9rem;
}

.detail-table th {
  background: #f1f5f9;
  color: #334155;
  font-weight: 600;
  padding: 0.5rem 0.6rem;
  border-bottom: 1px solid #e5e7eb;
  text-align: center;
}

.detail-table td {
  padding: 0.45rem 0.6rem;
  border-bottom: 1px solid #e5e7eb;
  text-align: center;
  color: #1f2937;
}

.detail-table tr:hover td {
  background: #f8fafc;
}

.modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.6rem;
}

.roomy-actions {
  padding: 0.8rem 1.2rem 1.2rem;
}

.btn {
  border: none;
  border-radius: 10px;
  padding: 0.56rem 0.92rem;
  color: #fff;
  cursor: pointer;
  font-weight: 600;
  white-space: nowrap;
}

.btn-outline {
  background: #fff;
  color: #2563eb;
  border: 1px solid rgba(37, 99, 235, 0.45);
}

.modal-mask {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.62);
  display: grid;
  place-items: center;
  z-index: 60;
  padding: 1rem;
}

.unit-modal,
.member-modal {
  width: min(760px, 100%);
  padding: 1.1rem;
  display: grid;
  gap: 0.72rem;
}

.member-modal { width: min(620px, 100%); }

.unit-modal h3,
.member-modal h3 {
  font-size: 1.18rem;
  margin: 0;
}

.member-modal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.8rem;
}

.head-actions {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
}

.hidden-file-input {
  display: none;
}

.import-btn,
.export-btn {
  border-radius: 8px;
  height: 34px;
  padding: 0 0.8rem;
  font-size: 0.9rem;
  cursor: pointer;
}

.import-btn {
  border: 1px solid rgba(37, 99, 235, 0.42);
  background: rgba(239, 246, 255, 0.96);
  color: #1d4ed8;
}

.export-btn {
  border: 1px solid rgba(249, 115, 22, 0.4);
  background: rgba(255, 247, 237, 0.96);
  color: #c2410c;
}

.import-btn:hover {
  background: rgba(219, 234, 254, 1);
}

.export-btn:hover {
  background: rgba(255, 237, 213, 1);
}

.unit-modal label,
.member-modal label {
  display: grid;
  gap: 0.35rem;
}

.unit-modal span,
.member-modal span {
  color: #475569;
  font-size: 0.9rem;
}

.unit-modal input,
.unit-modal select,
.member-modal input,
.member-modal select {
  height: 40px;
  border-radius: 10px;
  border: 1px solid rgba(255, 106, 0, 0.24);
  padding: 0 0.75rem;
}

.modal-note {
  color: #6b7280;
  font-size: 0.9rem;
  margin-top: -0.1rem;
}

.avatar-upload {
  width: 120px;
  height: 120px;
  border: 1px dashed #cbd5e1;
  border-radius: 10px;
  display: grid;
  place-items: center;
  color: #6b7280;
  margin-bottom: 0.2rem;
  line-height: 1.4;
}

.form-grid {
  display: grid;
  gap: 0.72rem;
}

.modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.6rem;
  margin-top: 0.2rem;
}

@media (max-width: 1100px) {
  .table-tools {
    grid-template-columns: 1fr 1fr;
  }

  .table-tools p,
  .add-btn {
    grid-column: 1 / -1;
  }
}

@media (max-width: 860px) {
  .summary-card {
    grid-template-columns: 1fr;
    justify-items: start;
  }
}
</style>
