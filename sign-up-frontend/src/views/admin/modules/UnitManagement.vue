<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useToast } from '../../../composables/useToast'
import { unitApi, coachApi, athleteApi, unitCreateRequestApi, fileApi } from '../../../utils/api'
import RegionPicker from '../../../components/RegionPicker.vue'
import { getIdCardBirthdate, getIdCardError, getIdCardGender, normalizeIdCard } from '../../../utils/idCard'
import { getThumbnailUrl } from '../../../utils/imageUrl'

const { showToast } = useToast()

const loading = ref(false)
const units = ref([])
const unitCreateRequests = ref([])

const unitFilter = reactive({
  name: '',
  type: '',
  region: '',
})
const unitPageSize = ref(20)
const unitCurrentPage = ref(1)
const unitTotal = ref(0)
const unitTotalPages = ref(1)
const checkedUnitIds = ref([])
const unitTypeOptions = ['企业', '学校', '俱乐部', '个人']

const unitMemberStore = ref({})
const showUnitEditModal = ref(false)
const showUnitMemberModal = ref(false)
const unitMemberModalMode = ref('add')
const showUnitAthleteModal = ref(false)
const unitAthleteModalMode = ref('add')
const unitLogoInput = ref(null)
const unitMemberPhotoInput = ref(null)
const unitAthletePhotoInput = ref(null)

async function loadUnits() {
  loading.value = true
  try {
    const response = await unitApi.getListWithPage({
      type: unitFilter.type || undefined,
      area: unitFilter.region.trim() || undefined,
      keyword: unitFilter.name.trim() || undefined,
      page: unitCurrentPage.value,
      size: unitPageSize.value,
    })
    const pageData = response.data || {}
    units.value = (pageData.list || []).map(unit => ({
      id: `unit-${unit.id}`,
      name: unit.name,
      region: unit.area || '',
      type: unit.type || '企业',
      contactPerson: unit.contactPerson || '',
      contactPhone: unit.contactPhone || '',
      address: unit.address || '',
      logoUrl: unit.logoUrl || '',
      updatedAt: unit.updatedAt ? new Date(unit.updatedAt).toLocaleString('zh-CN') : new Date().toLocaleString('zh-CN'),
      _rawId: unit.id
    }))
    unitTotal.value = Number(pageData.total || 0)
    unitTotalPages.value = Math.max(1, Number(pageData.pages || 1))
    if (unitCurrentPage.value > unitTotalPages.value) {
      unitCurrentPage.value = unitTotalPages.value
      return await loadUnits()
    }
  } catch (error) {
    console.error('加载单位列表失败:', error)
    showToast('加载单位列表失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadUnitCreateRequests() {
  try {
    const response = await unitCreateRequestApi.getList({ status: 'pending' })
    unitCreateRequests.value = response.data || []
  } catch (error) {
    console.error('加载新建单位申请失败:', error)
    showToast(error.message || '加载新建单位申请失败', 'error')
  }
}

onMounted(() => {
  loadUnits()
  loadUnitCreateRequests()
})

const unitModalMode = ref('add')
const unitEditForm = reactive({
  id: '',
  name: '',
  region: '',
  type: '企业',
  contactPerson: '',
  contactPhone: '',
  address: '',
  logoUrl: '',
})
const unitMemberForm = reactive({
  id: '',
  role: '',
  name: '',
  phone: '',
  idNumber: '',
  photoUrl: '',
})

const unitAthleteStore = ref({})
const unitAthleteForm = reactive({
  id: '',
  name: '',
  phone: '',
  gender: '',
  idCard: '',
  birthdate: '',
  photoUrl: '',
})
const unitAthleteIdentityAutoDetected = computed(() => Boolean(getIdCardGender(unitAthleteForm.idCard)))

const pagedUnits = computed(() => units.value)
const allUnitsChecked = computed(() => {
  if (pagedUnits.value.length === 0) return false
  return pagedUnits.value.every((item) => checkedUnitIds.value.includes(item.id))
})

const unitMembers = computed(() => {
  if (!unitEditForm.id) return []
  return unitMemberStore.value[unitEditForm.id] || []
})

const unitAthletes = computed(() => {
  if (!unitEditForm.id) return []
  return unitAthleteStore.value[unitEditForm.id] || []
})

function updateUnitMemberStore(newStore) {
  unitMemberStore.value = newStore
}

async function queryUnits() {
  unitCurrentPage.value = 1
  checkedUnitIds.value = []
  await loadUnits()
}

async function resetUnits() {
  unitFilter.name = ''
  unitFilter.type = ''
  unitFilter.region = ''
  unitCurrentPage.value = 1
  checkedUnitIds.value = []
  await loadUnits()
}

function toggleCheckAllUnits() {
  const ids = pagedUnits.value.map((item) => item.id)
  if (allUnitsChecked.value) {
    checkedUnitIds.value = checkedUnitIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedUnitIds.value = [...new Set([...checkedUnitIds.value, ...ids])]
}

function toggleCheckOneUnit(id) {
  if (checkedUnitIds.value.includes(id)) {
    checkedUnitIds.value = checkedUnitIds.value.filter((item) => item !== id)
    return
  }
  checkedUnitIds.value = [...checkedUnitIds.value, id]
}

async function toUnitPage(page) {
  if (page < 1 || page > unitTotalPages.value) return
  unitCurrentPage.value = page
  checkedUnitIds.value = []
  await loadUnits()
}

async function onUnitPageSizeChange() {
  unitCurrentPage.value = 1
  checkedUnitIds.value = []
  await loadUnits()
}

function addUnit() {
  unitModalMode.value = 'add'
  unitEditForm.id = ''
  unitEditForm.name = ''
  unitEditForm.region = ''
  unitEditForm.type = '企业'
  unitEditForm.contactPerson = ''
  unitEditForm.contactPhone = ''
  unitEditForm.address = ''
  unitEditForm.logoUrl = ''
  showUnitEditModal.value = true
}

async function editUnit(unit) {
  unitModalMode.value = 'edit'
  unitEditForm.id = unit.id
  unitEditForm.name = unit.name
  unitEditForm.region = unit.region
  unitEditForm.type = unit.type
  unitEditForm.contactPerson = unit.contactPerson || ''
  unitEditForm.contactPhone = unit.contactPhone || ''
  unitEditForm.address = unit.address || ''
  unitEditForm.logoUrl = unit.logoUrl || ''
  
  // 从后端加载成员列表
  try {
    const unitId = unit.id.replace('unit-', '')
    const response = await coachApi.getList({ unitId: parseInt(unitId, 10) })
    const members = response.data.map(member => ({
      id: `mem-${member.id}`,
      role: member.role || '',
      name: member.name,
      phone: member.phone || '',
      idNumber: member.idNumber || '',
      photoUrl: member.photoUrl || ''
    }))
    
    const newStore = {
      ...unitMemberStore.value,
      [unit.id]: members
    }
    updateUnitMemberStore(newStore)
  } catch (error) {
    console.error('加载成员列表失败:', error)
  }
  
  // 从后端加载运动员列表
  try {
    const unitId = unit.id.replace('unit-', '')
    const response = await athleteApi.getList({ unitId: parseInt(unitId, 10) })
    const athletes = response.data.map(athlete => ({
      id: `ath-${athlete.id}`,
      name: athlete.name,
      phone: athlete.phone || '',
      gender: athlete.gender || '',
      idCard: athlete.idCard || '',
      birthdate: athlete.birthdate ? String(athlete.birthdate).split('T')[0] : '',
      photoUrl: athlete.photoUrl || ''
    }))
    
    unitAthleteStore.value = {
      ...unitAthleteStore.value,
      [unit.id]: athletes
    }
  } catch (error) {
    console.error('加载运动员列表失败:', error)
  }
  
  showUnitEditModal.value = true
}

function closeUnitEditModal() {
  showUnitEditModal.value = false
}

async function saveUnitEdit() {
  if (!unitEditForm.name.trim()) {
    showToast('请填写单位名称', 'error')
    return
  }

  try {
    if (unitModalMode.value === 'add') {
      await unitApi.create({
        name: unitEditForm.name.trim(),
        area: unitEditForm.region.trim(),
        type: unitEditForm.type,
        contactPerson: unitEditForm.contactPerson.trim(),
        contactPhone: unitEditForm.contactPhone.trim(),
        address: unitEditForm.address.trim(),
        logoUrl: unitEditForm.logoUrl
      })
      showUnitEditModal.value = false
      showToast('单位已添加', 'success')
      loadUnits()
      return
    }

    const unitId = unitEditForm.id.replace('unit-', '')
    await unitApi.update({
      id: unitId,
      name: unitEditForm.name.trim(),
      area: unitEditForm.region.trim(),
      type: unitEditForm.type,
      contactPerson: unitEditForm.contactPerson.trim(),
      contactPhone: unitEditForm.contactPhone.trim(),
      address: unitEditForm.address.trim(),
      logoUrl: unitEditForm.logoUrl
    })
    showUnitEditModal.value = false
    showToast('单位信息已保存', 'success')
    loadUnits()
  } catch (error) {
    showToast(error.message || '保存失败', 'error')
  }
}

function openAddUnitMemberModal() {
  unitMemberModalMode.value = 'add'
  unitMemberForm.id = ''
  unitMemberForm.role = ''
  unitMemberForm.name = ''
  unitMemberForm.phone = ''
  unitMemberForm.idNumber = ''
  unitMemberForm.photoUrl = ''
  showUnitMemberModal.value = true
}

function openEditUnitMemberModal(member) {
  unitMemberModalMode.value = 'edit'
  unitMemberForm.id = member.id
  unitMemberForm.role = member.role || ''
  unitMemberForm.name = member.name
  unitMemberForm.phone = member.phone || ''
  unitMemberForm.idNumber = member.idNumber || ''
  unitMemberForm.photoUrl = member.photoUrl || ''
  showUnitMemberModal.value = true
}

function closeUnitMemberModal() {
  showUnitMemberModal.value = false
}

async function saveUnitMember() {
  if (!unitMemberForm.role || !unitMemberForm.name.trim()) {
    showToast('请完善成员类型和姓名', 'error')
    return
  }

  if (!unitEditForm.id) {
    showToast('请先选择或创建单位', 'error')
    return
  }

  try {
    const unitId = unitEditForm.id.replace('unit-', '')
    const memberData = {
      name: unitMemberForm.name.trim(),
      phone: unitMemberForm.phone.trim(),
      idNumber: unitMemberForm.idNumber.trim(),
      role: unitMemberForm.role,
      photoUrl: unitMemberForm.photoUrl || '',
      unitId: parseInt(unitId, 10) // 转换为数字
    }

    let realId = null
    if (unitMemberModalMode.value === 'add') {
      const response = await coachApi.create(memberData)
      realId = response.data.id // 从后端获取真实ID
      showToast('成员已添加', 'success')
    } else {
      const memberId = unitMemberForm.id.replace('mem-', '')
      await coachApi.update({ id: parseInt(memberId, 10), ...memberData }) // 转换为数字
      showToast('成员信息已更新', 'success')
    }

    const currentList = [...(unitMemberStore.value[unitEditForm.id] || [])]
    let newStore
    if (unitMemberModalMode.value === 'add') {
      currentList.push({
        id: `mem-${realId}`, // 使用真实ID
        role: unitMemberForm.role,
        name: unitMemberForm.name.trim(),
        phone: unitMemberForm.phone.trim(),
        idNumber: unitMemberForm.idNumber.trim(),
        photoUrl: unitMemberForm.photoUrl || '',
      })
    } else {
      const idx = currentList.findIndex((item) => item.id === unitMemberForm.id)
      if (idx >= 0) {
        currentList[idx] = {
          ...currentList[idx],
          role: unitMemberForm.role,
          name: unitMemberForm.name.trim(),
          phone: unitMemberForm.phone.trim(),
          idNumber: unitMemberForm.idNumber.trim(),
          photoUrl: unitMemberForm.photoUrl || '',
        }
      }
    }
    newStore = {
      ...unitMemberStore.value,
      [unitEditForm.id]: currentList,
    }
    updateUnitMemberStore(newStore)
    showUnitMemberModal.value = false
  } catch (error) {
    showToast(error.message || '保存失败', 'error')
  }
}

function deleteUnitMember(memberId) {
  if (!confirm('确定要删除该成员吗？')) return
  
  async function doDelete() {
    try {
      const id = memberId.replace('mem-', '')
      await coachApi.delete(parseInt(id, 10)) // 转换为数字
      const currentList = [...(unitMemberStore.value[unitEditForm.id] || [])]
      const newStore = {
        ...unitMemberStore.value,
        [unitEditForm.id]: currentList.filter((item) => item.id !== memberId),
      }
      updateUnitMemberStore(newStore)
      showToast('成员已删除', 'success')
    } catch (error) {
      showToast(error.message || '删除失败', 'error')
    }
  }
  
  doDelete()
}

function openAddUnitAthleteModal() {
  unitAthleteModalMode.value = 'add'
  unitAthleteForm.id = ''
  unitAthleteForm.name = ''
  unitAthleteForm.phone = ''
  unitAthleteForm.gender = ''
  unitAthleteForm.idCard = ''
  unitAthleteForm.birthdate = ''
  unitAthleteForm.photoUrl = ''
  showUnitAthleteModal.value = true
}

function openEditUnitAthleteModal(athlete) {
  const idGender = getIdCardGender(athlete.idCard)
  const idBirthdate = getIdCardBirthdate(athlete.idCard)
  unitAthleteModalMode.value = 'edit'
  unitAthleteForm.id = athlete.id
  unitAthleteForm.name = athlete.name
  unitAthleteForm.phone = athlete.phone || ''
  unitAthleteForm.gender = idGender || athlete.gender || ''
  unitAthleteForm.idCard = athlete.idCard || ''
  unitAthleteForm.birthdate = idBirthdate || (athlete.birthdate ? String(athlete.birthdate).split('T')[0] : '')
  unitAthleteForm.photoUrl = athlete.photoUrl || ''
  showUnitAthleteModal.value = true
}

function closeUnitAthleteModal() {
  showUnitAthleteModal.value = false
}

function handleUnitAthleteIdCardInput(event) {
  const idCard = event.target.value
  const gender = getIdCardGender(idCard)
  const birthdate = getIdCardBirthdate(idCard)
  if (gender) {
    unitAthleteForm.gender = gender
    unitAthleteForm.birthdate = birthdate
  }
}

async function saveUnitAthlete() {
  if (!unitAthleteForm.name.trim()) {
    showToast('请填写运动员姓名', 'error')
    return
  }
  if (!unitAthleteForm.gender) {
    showToast('请选择运动员性别', 'error')
    return
  }
  const idCard = normalizeIdCard(unitAthleteForm.idCard)
  const idCardError = getIdCardError(idCard)
  if (idCardError) {
    showToast(idCardError, 'error')
    return
  }
  const idBirthdate = getIdCardBirthdate(idCard)
  const birthdate = unitAthleteForm.birthdate || idBirthdate
  if (unitAthleteForm.birthdate && idBirthdate && unitAthleteForm.birthdate !== idBirthdate) {
    showToast('出生日期与身份证号不一致', 'error')
    return
  }
  if (!birthdate) {
    showToast('请填写出生日期', 'error')
    return
  }

  if (!unitEditForm.id) {
    showToast('请先选择或创建单位', 'error')
    return
  }

  try {
    const unitId = unitEditForm.id.replace('unit-', '')
    const athleteData = {
      name: unitAthleteForm.name.trim(),
      phone: unitAthleteForm.phone.trim(),
      gender: unitAthleteForm.gender,
      idCard,
      birthdate,
      photoUrl: unitAthleteForm.photoUrl || '',
      unitId: parseInt(unitId, 10)
    }

    let realId = null
    if (unitAthleteModalMode.value === 'add') {
      const response = await athleteApi.create(athleteData)
      realId = response.data.id
      showToast('运动员档案已创建：未创建登录账号，运动员可在小程序注册后申请认领。', 'success')
    } else {
      const athleteId = unitAthleteForm.id.replace('ath-', '')
      await athleteApi.update({ id: parseInt(athleteId, 10), ...athleteData })
      showToast('运动员信息已更新', 'success')
    }

    const currentList = [...(unitAthleteStore.value[unitEditForm.id] || [])]
    if (unitAthleteModalMode.value === 'add') {
      currentList.push({
        id: `ath-${realId}`,
        name: unitAthleteForm.name.trim(),
        phone: unitAthleteForm.phone.trim(),
        gender: unitAthleteForm.gender,
        idCard,
        birthdate,
        photoUrl: unitAthleteForm.photoUrl || '',
      })
    } else {
      const idx = currentList.findIndex((item) => item.id === unitAthleteForm.id)
      if (idx >= 0) {
        currentList[idx] = {
          ...currentList[idx],
          name: unitAthleteForm.name.trim(),
          phone: unitAthleteForm.phone.trim(),
          gender: unitAthleteForm.gender,
          idCard,
          birthdate,
          photoUrl: unitAthleteForm.photoUrl || '',
        }
      }
    }
    unitAthleteStore.value = {
      ...unitAthleteStore.value,
      [unitEditForm.id]: currentList,
    }
    showUnitAthleteModal.value = false
  } catch (error) {
    showToast(error.message || '保存失败', 'error')
  }
}

function deleteUnitAthlete(athleteId) {
  if (!confirm('确定要处理该运动员吗？无关联记录的误录档案会删除；有报名或认领记录的档案将移出单位并保留历史。')) return
  
  async function doDelete() {
    try {
      const id = athleteId.replace('ath-', '')
      await athleteApi.delete(parseInt(id, 10))
      const currentList = [...(unitAthleteStore.value[unitEditForm.id] || [])]
      unitAthleteStore.value = {
        ...unitAthleteStore.value,
        [unitEditForm.id]: currentList.filter((item) => item.id !== athleteId),
      }
      showToast('处理完成：档案已删除或移出单位，历史记录已保留', 'success')
    } catch (error) {
      showToast(error.message || '删除失败', 'error')
    }
  }
  
  doDelete()
}

function openUnitLogoUpload() {
  unitLogoInput.value?.click()
}

async function handleUnitLogoChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  const formData = new FormData()
  formData.append('file', file)
  formData.append('scope', 'units')

  try {
    const response = await fileApi.uploadImage(formData)
    unitEditForm.logoUrl = response.data.url
    showToast('单位头像上传成功', 'success')
  } catch (error) {
    console.error('单位头像上传失败:', error)
    showToast(error.message || '单位头像上传失败', 'error')
  } finally {
    event.target.value = ''
  }
}

function openUnitMemberPhotoUpload() {
  unitMemberPhotoInput.value?.click()
}

function openUnitAthletePhotoUpload() {
  unitAthletePhotoInput.value?.click()
}

async function uploadScopedImage(event, scope, onSuccess, successMessage) {
  const file = event.target.files?.[0]
  if (!file) return

  const formData = new FormData()
  formData.append('file', file)
  formData.append('scope', scope)

  try {
    const response = await fileApi.uploadImage(formData)
    onSuccess(response.data.url)
    showToast(successMessage, 'success')
  } catch (error) {
    console.error(`${successMessage}失败:`, error)
    showToast(error.message || `${successMessage}失败`, 'error')
  } finally {
    event.target.value = ''
  }
}

function handleUnitMemberPhotoChange(event) {
  uploadScopedImage(event, 'coaches', (url) => {
    unitMemberForm.photoUrl = url
  }, '成员头像上传成功')
}

function handleUnitAthletePhotoChange(event) {
  uploadScopedImage(event, 'athletes', (url) => {
    unitAthleteForm.photoUrl = url
  }, '运动员头像上传成功')
}

async function deleteUnit(id, name) {
  if (!confirm(`确定要删除单位 ${name} 吗？仅完全没有账号、运动员、报名和审核记录的空单位可以物理删除。`)) return
  try {
    const unitId = id.replace('unit-', '')
    await unitApi.delete(unitId)
    showToast(`已删除单位：${name}`, 'success')
    loadUnits()
  } catch (error) {
    showToast(error.message || '删除失败', 'error')
  }
}

async function deleteBatchUnits() {
  if (checkedUnitIds.value.length === 0) return
  if (!confirm(`确定要删除选中的 ${checkedUnitIds.value.length} 个单位吗？仅完全没有关联业务数据的空单位可以物理删除。`)) return
  try {
    const ids = checkedUnitIds.value.map(id => id.replace('unit-', ''))
    for (const id of ids) {
      await unitApi.delete(id)
    }
    showToast(`已删除 ${ids.length} 个单位`, 'success')
    checkedUnitIds.value = []
    loadUnits()
  } catch (error) {
    showToast(error.message || '批量删除失败', 'error')
  }
}

async function auditUnitCreateRequest(item, status) {
  const payload = { status }
  if (status === 'approved' && !confirm(`确定通过「${item.name}」的新建单位申请吗？`)) {
    return
  }
  if (status === 'rejected') {
    const rejectReason = window.prompt(`请输入驳回「${item.name}」的原因`, '单位信息不完整')
    if (rejectReason === null) return
    payload.rejectReason = rejectReason
  }

  try {
    await unitCreateRequestApi.audit(item.id, payload)
    await Promise.all([loadUnitCreateRequests(), loadUnits()])
    showToast(status === 'approved' ? '新建单位申请已通过' : '新建单位申请已驳回', 'success')
  } catch (error) {
    showToast(error.message || '审核失败', 'error')
  }
}
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">系统管理</p>
    <h1>单位管理</h1>

    <section class="query-block unit-query">
      <div class="unit-query-grid">
        <label>
          <span>单位名称</span>
          <input v-model="unitFilter.name" type="text" placeholder="请输入单位名称" />
        </label>
        <label>
          <span>单位类型</span>
          <select v-model="unitFilter.type">
            <option value="">请选择类型</option>
            <option v-for="type in unitTypeOptions" :key="type" :value="type">{{ type }}</option>
          </select>
        </label>
        <label>
          <span>地区</span>
          <input v-model="unitFilter.region" type="text" placeholder="请输入地区" />
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="queryUnits">查询</button>
          <button class="btn btn-muted" type="button" @click="resetUnits">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell request-shell">
      <div class="table-head-actions split request-title">
        <h2>新建单位申请审核</h2>
        <button class="btn btn-muted" type="button" @click="loadUnitCreateRequests">刷新</button>
      </div>

      <div class="table-wrap">
        <table class="data-table unit-table">
          <thead>
            <tr>
              <th>单位名称</th>
              <th>单位类型</th>
              <th>地区</th>
              <th>联系人</th>
              <th>联系电话</th>
              <th>申请人</th>
              <th>提交时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in unitCreateRequests" :key="item.id">
              <td>{{ item.name }}</td>
              <td>{{ item.type || '-' }}</td>
              <td>{{ item.area || '-' }}</td>
              <td>{{ item.contactPerson || '-' }}</td>
              <td>{{ item.contactPhone || '-' }}</td>
              <td>{{ item.nickname || item.username || '-' }}</td>
              <td>{{ item.createdAt ? new Date(item.createdAt).toLocaleString('zh-CN') : '-' }}</td>
              <td class="op-col">
                <button class="text-op" type="button" @click="auditUnitCreateRequest(item, 'approved')">通过</button>
                <button class="text-op danger" type="button" @click="auditUnitCreateRequest(item, 'rejected')">驳回</button>
              </td>
            </tr>
            <tr v-if="unitCreateRequests.length === 0"><td colspan="8" class="empty-cell">暂无待审核新建单位申请</td></tr>
          </tbody>
        </table>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split">
        <button class="btn btn-primary" type="button" @click="addUnit">添加单位</button>
        <button class="btn btn-danger" type="button" @click="deleteBatchUnits" v-if="checkedUnitIds.length > 0">批量删除</button>
      </div>

      <div class="table-wrap">
        <table class="data-table unit-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allUnitsChecked" @change="toggleCheckAllUnits" /></th>
              <th>单位名称</th>
              <th>单位地区</th>
              <th>详细地址</th>
              <th>单位类型</th>
              <th>联系人</th>
              <th>联系电话</th>
              <th>更新时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedUnits" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedUnitIds.includes(item.id)" @change="toggleCheckOneUnit(item.id)" /></td>
              <td>{{ item.name }}</td>
              <td>{{ item.region }}</td>
              <td>{{ item.address }}</td>
              <td>{{ item.type }}</td>
              <td>{{ item.contactPerson }}</td>
              <td>{{ item.contactPhone }}</td>
              <td>{{ item.updatedAt }}</td>
              <td class="op-col">
                <button class="text-op" type="button" @click="editUnit(item)">编辑</button>
                <button class="text-op danger" type="button" @click="deleteUnit(item.id, item.name)">删除</button>
              </td>
            </tr>
            <tr v-if="pagedUnits.length === 0"><td colspan="9" class="empty-cell">暂无匹配单位</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="unitPageSize" @change="onUnitPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ unitTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toUnitPage(unitCurrentPage - 1)">‹</button>
          <span class="page-no">{{ unitCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toUnitPage(unitCurrentPage + 1)">›</button>
          <span>/ {{ unitTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showUnitEditModal" @click.self="closeUnitEditModal">
      <section class="unit-detail-modal">
        <header class="unit-detail-head">
          <h3>单位管理_详情页</h3>
          <button type="button" class="modal-close" @click="closeUnitEditModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="unit-detail-scroll">
          <div class="unit-detail-form-grid add-unit-grid">
            <label>
              <span class="required">单位名称</span>
              <input v-model="unitEditForm.name" type="text" />
            </label>
            <label>
              <span>单位地区</span>
              <RegionPicker v-model="unitEditForm.region" />
            </label>
            <label>
              <span>详细地址</span>
              <input v-model="unitEditForm.address" type="text" />
            </label>
            <label>
              <span>单位类型</span>
              <select v-model="unitEditForm.type">
                <option value="">请选择</option>
                <option v-for="type in unitTypeOptions" :key="type" :value="type">{{ type }}</option>
              </select>
            </label>
            <label>
              <span>联系人</span>
              <input v-model="unitEditForm.contactPerson" type="text" />
            </label>
            <label>
              <span>联系电话</span>
              <input v-model="unitEditForm.contactPhone" type="text" />
            </label>
          </div>

          <section class="unit-logo-section add-unit-logo">
            <h4>单位头像</h4>
            <div class="unit-logo-box">
              <img v-if="unitEditForm.logoUrl" :src="getThumbnailUrl(unitEditForm.logoUrl, { width: 360, height: 280 })" alt="单位头像" decoding="async" />
              <span v-else>image</span>
            </div>
            <button class="btn btn-primary" type="button" @click="openUnitLogoUpload">上传</button>
            <input
              ref="unitLogoInput"
              class="hidden-file-input"
              type="file"
              accept="image/jpeg,image/png,image/webp"
              @change="handleUnitLogoChange"
            />
          </section>

          <section class="unit-member-block">
            <div class="unit-member-head">
              <h4>带队成员</h4>
              <button class="btn btn-primary" type="button" @click="openAddUnitMemberModal">添加成员</button>
            </div>

            <div class="unit-member-list">
              <article class="unit-member-card" v-for="member in unitMembers" :key="member.id">
                <p class="member-name">{{ member.name }}</p>
                <p class="member-role">{{ member.role }}</p>
                <div class="member-ops">
                  <button class="text-op" type="button" @click="openEditUnitMemberModal(member)">编辑</button>
                  <button class="text-op danger" type="button" @click="deleteUnitMember(member.id)">删除</button>
                </div>
              </article>
              <p v-if="unitMembers.length === 0" class="empty-bind">暂无成员</p>
            </div>
          </section>

          <section class="unit-athlete-block">
            <div class="unit-member-head">
              <h4>运动员</h4>
              <button class="btn btn-primary" type="button" @click="openAddUnitAthleteModal">添加运动员</button>
            </div>

            <div class="unit-member-list">
              <article class="unit-member-card" v-for="athlete in unitAthletes" :key="athlete.id">
                <p class="member-name">{{ athlete.name }}</p>
                <p class="member-role">{{ athlete.gender === '男' ? '男' : athlete.gender === '女' ? '女' : '' }}</p>
                <div class="member-ops">
                  <button class="text-op" type="button" @click="openEditUnitAthleteModal(athlete)">编辑</button>
                  <button class="text-op danger" type="button" @click="deleteUnitAthlete(athlete.id)">删除</button>
                </div>
              </article>
              <p v-if="unitAthletes.length === 0" class="empty-bind">暂无运动员</p>
            </div>
          </section>
        </div>

        <div class="modal-actions roomy-actions">
          <button class="btn btn-primary" type="button" @click="saveUnitEdit">{{ unitModalMode.value === 'add' ? '添加' : '保存' }}</button>
          <button class="btn btn-outline" type="button" @click="closeUnitEditModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showUnitMemberModal" @click.self="closeUnitMemberModal">
      <section class="unit-member-modal">
        <header class="unit-detail-head">
          <h3>单位管理_成员操作</h3>
          <button type="button" class="modal-close" @click="closeUnitMemberModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="unit-member-form-grid">
          <div class="unit-member-left">
            <p class="meta-label">单位名称:</p>
            <p class="meta-value">{{ unitEditForm.name }}</p>

            <p class="meta-label">队员头像:</p>
            <button class="member-avatar-box" type="button" @click="openUnitMemberPhotoUpload">
              <img v-if="unitMemberForm.photoUrl" :src="getThumbnailUrl(unitMemberForm.photoUrl, { width: 360, height: 280 })" alt="成员头像" decoding="async" />
              <span v-else>image</span>
            </button>
            <button class="btn btn-primary" type="button" @click="openUnitMemberPhotoUpload">上传</button>
            <input
              ref="unitMemberPhotoInput"
              class="hidden-file-input"
              type="file"
              accept="image/jpeg,image/png,image/webp"
              @change="handleUnitMemberPhotoChange"
            />
          </div>

          <div class="unit-member-right">
            <label>
              <span>队员类型:</span>
              <select v-model="unitMemberForm.role">
                <option value="">请选择</option>
                <option value="教练">教练</option>
                <option value="领队">领队</option>
                <option value="工作人员">工作人员</option>
              </select>
            </label>
            <label><span>队员姓名</span><input v-model="unitMemberForm.name" type="text" /></label>
            <label><span>联系方式</span><input v-model="unitMemberForm.phone" type="text" /></label>
            <label><span>身份证号码</span><input v-model="unitMemberForm.idNumber" type="text" /></label>
          </div>
        </div>

        <div class="modal-actions roomy-actions">
          <button class="btn btn-primary" type="button" @click="saveUnitMember">{{ unitMemberModalMode === 'add' ? '添加' : '保存' }}</button>
          <button class="btn btn-outline" type="button" @click="closeUnitMemberModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showUnitAthleteModal" @click.self="closeUnitAthleteModal">
      <section class="unit-member-modal">
        <header class="unit-detail-head">
          <h3>单位管理_运动员操作</h3>
          <button type="button" class="modal-close" @click="closeUnitAthleteModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="unit-member-form-grid">
          <div class="unit-member-left">
            <p class="meta-label">单位名称:</p>
            <p class="meta-value">{{ unitEditForm.name }}</p>
            <p class="meta-label">运动员头像:</p>
            <button class="member-avatar-box" type="button" @click="openUnitAthletePhotoUpload">
              <img v-if="unitAthleteForm.photoUrl" :src="getThumbnailUrl(unitAthleteForm.photoUrl, { width: 360, height: 280 })" alt="运动员头像" decoding="async" />
              <span v-else>image</span>
            </button>
            <button class="btn btn-primary" type="button" @click="openUnitAthletePhotoUpload">上传</button>
            <input
              ref="unitAthletePhotoInput"
              class="hidden-file-input"
              type="file"
              accept="image/jpeg,image/png,image/webp"
              @change="handleUnitAthletePhotoChange"
            />
          </div>

          <div class="unit-member-right">
            <label><span>运动员姓名</span><input v-model="unitAthleteForm.name" type="text" placeholder="请输入运动员姓名" /></label>
            <label>
              <span>性别</span>
              <select v-model="unitAthleteForm.gender" :disabled="unitAthleteIdentityAutoDetected">
                <option value="">请选择</option>
                <option value="男">男</option>
                <option value="女">女</option>
              </select>
              <small v-if="unitAthleteIdentityAutoDetected" class="field-hint">根据身份证自动识别</small>
            </label>
            <label><span>联系方式</span><input v-model="unitAthleteForm.phone" type="text" placeholder="请输入联系电话" /></label>
            <label><span>身份证号码</span><input v-model="unitAthleteForm.idCard" type="text" placeholder="请输入身份证号码" @input="handleUnitAthleteIdCardInput" /></label>
            <label>
              <span>出生日期</span>
              <input v-model="unitAthleteForm.birthdate" type="date" :disabled="unitAthleteIdentityAutoDetected" />
              <small v-if="unitAthleteIdentityAutoDetected" class="field-hint">根据身份证自动识别</small>
            </label>
          </div>
        </div>

        <div class="modal-actions roomy-actions">
          <button class="btn btn-primary" type="button" @click="saveUnitAthlete">{{ unitAthleteModalMode === 'add' ? '添加' : '保存' }}</button>
          <button class="btn btn-outline" type="button" @click="closeUnitAthleteModal">取消</button>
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
.unit-query .unit-query-grid { display: grid; grid-template-columns: 1fr 1fr 1fr auto; gap: 0.85rem; align-items: end; }
.unit-query .unit-query-grid label { display: grid; gap: 0.35rem; }
.unit-query .unit-query-grid span { font-size: 0.9rem; color: #374151; }
.unit-query .unit-query-grid input, .unit-query .unit-query-grid select { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; background: #fff; padding: 0 0.72rem; }
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.request-title { align-items: center; justify-content: space-between; }
.request-title h2 { margin: 0; font-size: 1.08rem; color: #0f172a; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.unit-table { min-width: 920px; }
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
.btn-danger { background: #dc2626; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.modal-mask ~ .modal-mask { z-index: var(--z-modal-nested); }
.unit-detail-modal { width: min(1100px, 100%); max-height: calc(100vh - 2rem); display: flex; flex-direction: column; overflow: hidden; background: #fff; border-radius: 8px; border: 1px solid #e5e7eb; }
.unit-detail-head { flex: 0 0 auto; display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.unit-detail-head h3 { margin: 0; font-size: 1.1rem; color: #0f172a; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.unit-detail-scroll { min-height: 0; flex: 1; overflow: auto; }
.unit-detail-form-grid { padding: 1.2rem 1.2rem 0.6rem; display: grid; grid-template-columns: 1fr 1fr; gap: 1rem 2.4rem; }
.add-unit-grid { align-items: start; }
.unit-detail-form-grid label { display: grid; gap: 0.38rem; }
.unit-detail-form-grid span { color: #111827; font-size: 0.92rem; }
.unit-detail-form-grid input, .unit-detail-form-grid select { height: 40px; border: 1px solid #d1d5db; border-radius: 6px; padding: 0 0.72rem; }
.add-unit-logo { padding: 0.4rem 1.2rem 1rem; display: grid; gap: 0.5rem; width: 250px; }
.add-unit-logo h4 { margin: 0; color: #111827; }
.unit-logo-box { height: 120px; border: 1px dashed #cbd5e1; border-radius: 8px; display: grid; place-items: center; color: #94a3b8; background: #f8fafc; overflow: hidden; }
.unit-logo-box img { width: 100%; height: 100%; object-fit: cover; display: block; }
.hidden-file-input { display: none; }
.unit-member-block { margin: 0.2rem 1.2rem; border-top: 1px solid #e5e7eb; padding-top: 0.9rem; }
.unit-member-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 0.8rem; }
.unit-member-head h4 { margin: 0; color: #111827; }
.unit-member-list { display: flex; flex-wrap: wrap; gap: 0.75rem; min-height: 120px; }
.unit-member-card { width: 190px; min-height: 120px; border: 1px solid #e5e7eb; border-radius: 8px; padding: 0.7rem; display: grid; align-content: end; justify-items: center; gap: 0.24rem; }
.member-name { margin: 0; font-size: 1.02rem; color: #111827; }
.member-role { margin: 0; color: #0ea5e9; }
.member-ops { display: inline-flex; gap: 0.7rem; }
.unit-member-modal { width: min(930px, 100%); max-height: calc(100vh - 2rem); display: flex; flex-direction: column; background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; overflow: hidden; }
.unit-member-form-grid { min-height: 0; padding: 1.2rem; display: grid; grid-template-columns: 320px 1fr; gap: 1.4rem; overflow: auto; }
.unit-member-left { display: grid; align-content: start; gap: 0.65rem; }
.meta-label { margin: 0; color: #111827; font-size: 1.05rem; }
.meta-value { margin: 0; color: #111827; font-size: 2rem; font-weight: 600; }
.member-avatar-box { width: 170px; height: 130px; border: 1px dashed #cbd5e1; border-radius: 8px; display: grid; place-items: center; color: #94a3b8; background: #f8fafc; cursor: pointer; overflow: hidden; padding: 0; }
.member-avatar-box img { width: 100%; height: 100%; object-fit: cover; display: block; }
.unit-member-right { display: grid; gap: 0.75rem; }
.unit-member-right label { display: grid; gap: 0.34rem; }
.unit-member-right span { color: #111827; font-size: 0.92rem; }
.unit-member-right input, .unit-member-right select { height: 46px; border: 1px solid #d1d5db; border-radius: 6px; padding: 0 0.75rem; font-size: 1rem; }
.unit-member-right :is(input, select):disabled { color: #64748b; background: #f1f5f9; cursor: not-allowed; opacity: 1; }
.field-hint { color: #64748b; font-size: 0.78rem; line-height: 1.35; }
.empty-bind { margin: 0; color: #64748b; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }
.roomy-actions { flex: 0 0 auto; padding: 0.8rem 1.2rem 1.2rem; border-top: 1px solid #e5e7eb; background: #fff; }
.required::before { content: '*'; color: #dc2626; margin-right: 4px; }

@media (max-width: 980px) { .info-card { grid-template-columns: 1fr; } .actions { flex-wrap: wrap; } .unit-member-form-grid { grid-template-columns: minmax(210px, 260px) minmax(0, 1fr); } }
@media (max-width: 700px) { .query-grid, .unit-detail-form-grid, .unit-member-form-grid { grid-template-columns: 1fr; } .query-actions { justify-content: flex-start; } .pager { flex-direction: column; align-items: flex-start; } .modal-mask { padding: .5rem; align-items: end; } .unit-detail-modal, .unit-member-modal { max-height: calc(100vh - 1rem); border-radius: 18px 18px 12px 12px; } .unit-detail-form-grid, .unit-member-form-grid { padding: 1rem; } .add-unit-logo { width: 100%; padding-inline: 1rem; } .unit-member-block, .unit-athlete-block { margin-inline: 1rem; } .unit-member-head { align-items: flex-start; gap: .75rem; } .unit-member-card { width: 100%; } .meta-value { font-size: 1.35rem; overflow-wrap: anywhere; } .roomy-actions { padding: .75rem 1rem calc(.75rem + env(safe-area-inset-bottom)); } }
</style>
