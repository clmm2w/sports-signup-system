<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import CountryCombobox from '../../../components/CountryCombobox.vue'
import { useToast } from '../../../composables/useToast'
import { athleteApi, unitApi, fileApi } from '../../../utils/api'
import { getIdCardBirthdate, getIdCardError, getIdCardGender, normalizeIdCard } from '../../../utils/idCard'
import {
  IDENTITY_TYPES,
  getFixedIssuingCountry,
  getIdentityDocumentError,
  identityTypeOptions,
  inferIdentityType,
  isMainlandIdentity,
  normalizeIdentityNumber,
} from '../../../utils/identityDocument'
import { loadXlsx } from '../../../utils/xlsxLoader'
import { getThumbnailUrl } from '../../../utils/imageUrl'

const { showToast } = useToast()

const loading = ref(false)
const athletes = ref([])
const unitList = ref([])
const athletePhotoInput = ref(null)

const athleteFilter = reactive({
  name: '',
  unitName: ''
})
const athletePageSize = ref(20)
const athleteCurrentPage = ref(1)
const athleteTotal = ref(0)
const athleteTotalPages = ref(1)
const checkedAthleteIds = ref([])

const showAthleteModal = ref(false)
const athleteModalMode = ref('add')
const athleteForm = reactive({
  id: '',
  name: '',
  identityType: IDENTITY_TYPES.MAINLAND_ID_CARD,
  issuingCountry: 'CN',
  gender: '',
  idNumber: '',
  unitId: '',
  phone: '',
  birthdate: '',
  photoUrl: ''
})
const athleteIdentityAutoDetected = computed(() => isMainlandIdentity(athleteForm.identityType) && Boolean(getIdCardGender(athleteForm.idNumber)))
const athleteIdNumberPlaceholder = computed(() => athleteForm.identityType === IDENTITY_TYPES.PASSPORT
  ? '请输入护照号码'
  : '请输入所选类型的证件号码')

onMounted(async () => {
  await loadUnits()
  await loadAthletesFromBackend()
})

async function loadUnits() {
  try {
    const res = await unitApi.getList()
    unitList.value = res.data || []
  } catch (error) {
    console.error('加载单位列表失败:', error)
  }
}

async function loadAthletesFromBackend() {
  loading.value = true
  try {
    const selectedUnit = unitList.value.find(unit => unit.name === athleteFilter.unitName)
    const athletesRes = await athleteApi.getListWithPage({
      unitId: selectedUnit?.id || undefined,
      keyword: athleteFilter.name.trim() || undefined,
      page: athleteCurrentPage.value,
      size: athletePageSize.value,
    })
    const pageData = athletesRes.data || {}
    const backendAthletes = pageData.list || []
    athleteTotal.value = Number(pageData.total || 0)
    athleteTotalPages.value = Math.max(1, Number(pageData.pages || 1))
    if (athleteCurrentPage.value > athleteTotalPages.value) {
      athleteCurrentPage.value = athleteTotalPages.value
      return await loadAthletesFromBackend()
    }

    const unitMap = new Map()
    unitList.value.forEach(u => {
      unitMap.set(u.id, u.name)
    })

    athletes.value = backendAthletes.map(athlete => ({
      id: athlete.id.toString(),
      name: athlete.name,
      gender: athlete.gender,
      identityType: athlete.identityType || inferIdentityType(athlete.idCard),
      issuingCountry: athlete.issuingCountry || '',
      idNumber: athlete.idCard || '',
      unitId: athlete.unitId,
      unit: unitMap.get(athlete.unitId) || '未知单位',
      phone: athlete.phone || '',
      birthdate: athlete.birthdate ? String(athlete.birthdate).split('T')[0] : '',
      photoUrl: athlete.photoUrl || ''
    }))
  } catch (error) {
    console.error('加载运动员列表失败:', error)
    showToast('加载运动员数据失败', 'error')
  } finally {
    loading.value = false
  }
}

const unitOptions = computed(() => {
  return unitList.value.map(u => u.name)
})

const pagedAthletes = computed(() => athletes.value)
const allAthletesChecked = computed(() => {
  if (pagedAthletes.value.length === 0) return false
  return pagedAthletes.value.every((item) => checkedAthleteIds.value.includes(item.id))
})

async function queryAthletes() {
  athleteCurrentPage.value = 1
  checkedAthleteIds.value = []
  await loadAthletesFromBackend()
}

async function resetAthletes() {
  athleteFilter.name = ''
  athleteFilter.unitName = ''
  athleteCurrentPage.value = 1
  checkedAthleteIds.value = []
  await loadAthletesFromBackend()
}

function toggleCheckAllAthletes() {
  const ids = pagedAthletes.value.map((item) => item.id)
  if (allAthletesChecked.value) {
    checkedAthleteIds.value = checkedAthleteIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedAthleteIds.value = [...new Set([...checkedAthleteIds.value, ...ids])]
}

function toggleCheckOneAthlete(id) {
  if (checkedAthleteIds.value.includes(id)) {
    checkedAthleteIds.value = checkedAthleteIds.value.filter((item) => item !== id)
    return
  }
  checkedAthleteIds.value = [...checkedAthleteIds.value, id]
}

async function toAthletePage(page) {
  if (page < 1 || page > athleteTotalPages.value) return
  athleteCurrentPage.value = page
  checkedAthleteIds.value = []
  await loadAthletesFromBackend()
}

async function onAthletePageSizeChange() {
  athleteCurrentPage.value = 1
  checkedAthleteIds.value = []
  await loadAthletesFromBackend()
}

function addAthlete() {
  athleteModalMode.value = 'add'
  athleteForm.id = ''
  athleteForm.name = ''
  athleteForm.identityType = IDENTITY_TYPES.MAINLAND_ID_CARD
  athleteForm.issuingCountry = 'CN'
  athleteForm.gender = ''
  athleteForm.idNumber = ''
  athleteForm.unitId = ''
  athleteForm.phone = ''
  athleteForm.birthdate = ''
  athleteForm.photoUrl = ''
  showAthleteModal.value = true
}

async function removeAthletes() {
  if (!checkedAthleteIds.value.length) {
    showToast('请先勾选运动员', 'error')
    return
  }

  if (!confirm(`确定要处理选中的 ${checkedAthleteIds.value.length} 名运动员吗？无关联记录的误录档案会删除；有报名或认领记录的档案将移出单位并保留历史。`)) return

  loading.value = true
  try {
    const idsToDelete = checkedAthleteIds.value.map(id => parseInt(id))
    await athleteApi.deleteBatch(idsToDelete)
    checkedAthleteIds.value = []
    await loadAthletesFromBackend()
    showToast('处理完成：相关档案已删除或移出单位，历史记录已保留', 'success')
  } catch (error) {
    showToast(error.message || '删除失败', 'error')
  } finally {
    loading.value = false
  }
}

function downloadAthleteTemplate() {
  const templateUrl = `${window.location.origin}/files/运动员导入模板.xlsx`
  const link = document.createElement('a')
  link.href = templateUrl
  link.download = '运动员导入模板.xlsx'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  showToast('模板下载已触发', 'success')
}

function importAthletes() {
  const input = document.createElement('input')
  input.type = 'file'
  input.accept = '.xlsx,.xls'
  input.onchange = async (e) => {
    const file = e.target.files[0]
    if (!file) return

    loading.value = true
    try {
      const arrayBuffer = await file.arrayBuffer()
      const XLSX = await loadXlsx()
      const workbook = XLSX.read(arrayBuffer, { type: 'array' })
      const expectedHeaders = ['运动员名称', '所属单位', '性别', '联系方式', '身份证号', '头像']
      const hasContent = (row) => row.some((cell) => String(cell || '').trim() !== '')

      const getCell = (row, keys) => {
        for (const key of keys) {
          const value = row[key]
          if (value !== undefined && value !== null && String(value).trim() !== '') {
            return String(value).trim()
          }
        }
        return ''
      }

      const athletesToImport = []
      const importErrors = []
      let nonEmptySheetCount = 0

      if (!workbook.SheetNames.length) {
        showToast('导入失败：文件中没有可用工作表', 'error')
        loading.value = false
        return
      }

      for (const sheetName of workbook.SheetNames) {
        const sheet = workbook.Sheets[sheetName]
        const rows = XLSX.utils.sheet_to_json(sheet, { header: 1, raw: true, defval: '' })
        if (!rows.some(hasContent)) continue
        nonEmptySheetCount += 1

        const actualHeaders = (rows[0] || []).map((item) => String(item || '').trim())
        const hasBirthdateHeader = actualHeaders.some((value) => ['出生日期', '生日'].includes(value))
        const hasGenericIdHeader = actualHeaders.some((value) => value === '证件号')
        const isExpectedTemplate = expectedHeaders.every((header, index) => actualHeaders[index] === header)
        if (!isExpectedTemplate || hasBirthdateHeader || hasGenericIdHeader) {
          importErrors.push(`【${sheetName}】表头不匹配，请下载最新模板后填写`)
          continue
        }

        const jsonData = XLSX.utils.sheet_to_json(sheet, { defval: '' })
        for (const [index, row] of jsonData.entries()) {
          const rowNumber = index + 2
          const rowLabel = `【${sheetName}】第 ${rowNumber} 行`
          const unitName = getCell(row, ['所属单位', '单位名称', '单位'])
          const unit = unitList.value.find(u => u.name === unitName)
          if (!unit) {
            importErrors.push(`${rowLabel}所属单位不存在：${unitName || '空'}`)
            continue
          }

          const name = getCell(row, ['运动员名称', '姓名', '名称'])
          const gender = getCell(row, ['性别'])
          const idCard = normalizeIdCard(getCell(row, ['身份证号', '身份证']))
          const phone = getCell(row, ['联系方式', '手机号', '联系电话', '电话'])
          const idBirthdate = getIdCardBirthdate(idCard)
          const idCardError = getIdCardError(idCard)
          const missingFields = []
          if (!name) missingFields.push('运动员名称')
          if (!gender) missingFields.push('性别')
          if (!idCard) missingFields.push('身份证号')

          if (missingFields.length > 0) {
            importErrors.push(`${rowLabel}缺少：${missingFields.join('、')}`)
            continue
          }
          if (idCardError) {
            importErrors.push(`${rowLabel}：${idCardError}`)
            continue
          }
          if (!idBirthdate) {
            importErrors.push(`${rowLabel}：批量导入仅支持大陆居民身份证`)
            continue
          }

          athletesToImport.push({
            name,
            gender,
            idCard,
            unitId: unit.id,
            phone,
            birthdate: idBirthdate
          })
        }
      }

      if (!nonEmptySheetCount) {
        showToast('导入失败：模板内容为空', 'error')
        loading.value = false
        return
      }

      if (importErrors.length > 0) {
        showToast(`导入失败：${importErrors.slice(0, 3).join('；')}`, 'error')
        loading.value = false
        return
      }

      if (athletesToImport.length === 0) {
        showToast('未找到有效的导入数据，请检查Excel格式', 'error')
        loading.value = false
        return
      }

      await athleteApi.batchCreate(athletesToImport)
      showToast(`成功导入 ${athletesToImport.length} 名运动员：仅创建档案，运动员可在小程序注册后申请认领。`, 'success')
      await loadAthletesFromBackend()
    } catch (error) {
      console.error('导入失败:', error)
      showToast(error.message || '导入失败', 'error')
    } finally {
      loading.value = false
    }
  }
  input.click()
}

function editAthlete(item) {
  const identityType = item.identityType || inferIdentityType(item.idNumber)
  const idNumber = normalizeIdentityNumber(identityType, item.idNumber)
  const idGender = isMainlandIdentity(identityType) ? getIdCardGender(idNumber) : ''
  const idBirthdate = isMainlandIdentity(identityType) ? getIdCardBirthdate(idNumber) : ''
  athleteModalMode.value = 'edit'
  athleteForm.id = item.id
  athleteForm.name = item.name || ''
  athleteForm.identityType = identityType
  athleteForm.issuingCountry = item.issuingCountry || getFixedIssuingCountry(identityType)
  athleteForm.gender = idGender || item.gender || ''
  athleteForm.idNumber = idNumber
  athleteForm.unitId = item.unitId || ''
  athleteForm.phone = item.phone || ''
  athleteForm.birthdate = idBirthdate || item.birthdate || ''
  athleteForm.photoUrl = item.photoUrl || ''
  showAthleteModal.value = true
}

function closeAthleteModal() {
  showAthleteModal.value = false
}

function handleAthleteIdCardInput(event) {
  const idCard = normalizeIdentityNumber(athleteForm.identityType, event.target.value)
  athleteForm.idNumber = idCard
  if (!isMainlandIdentity(athleteForm.identityType)) return
  const gender = getIdCardGender(idCard)
  const birthdate = getIdCardBirthdate(idCard)
  if (gender) {
    athleteForm.gender = gender
    athleteForm.birthdate = birthdate
  }
}

function handleAthleteIdentityTypeChange() {
  athleteForm.idNumber = ''
  athleteForm.issuingCountry = getFixedIssuingCountry(athleteForm.identityType)
  athleteForm.gender = ''
  athleteForm.birthdate = ''
}

async function saveAthleteDetail() {
  if (!athleteForm.name.trim() || !athleteForm.gender || !athleteForm.idNumber.trim() || !athleteForm.unitId) {
    showToast('请完整填写必填项', 'error')
    return
  }
  const idCard = normalizeIdentityNumber(athleteForm.identityType, athleteForm.idNumber)
  const idCardError = getIdentityDocumentError(athleteForm.identityType, athleteForm.issuingCountry, idCard)
  if (idCardError) {
    showToast(idCardError, 'error')
    return
  }
  const idBirthdate = isMainlandIdentity(athleteForm.identityType) ? getIdCardBirthdate(idCard) : ''
  const birthdate = athleteForm.birthdate || idBirthdate
  if (athleteForm.birthdate && idBirthdate && athleteForm.birthdate !== idBirthdate) {
    showToast('出生日期与证件号不一致', 'error')
    return
  }
  if (!birthdate) {
    showToast('请填写出生日期', 'error')
    return
  }

  loading.value = true
  try {
    if (athleteModalMode.value === 'add') {
      const data = {
        name: athleteForm.name.trim(),
        gender: athleteForm.gender,
        identityType: athleteForm.identityType,
        issuingCountry: athleteForm.issuingCountry || getFixedIssuingCountry(athleteForm.identityType),
        idCard,
        unitId: parseInt(athleteForm.unitId),
        phone: athleteForm.phone.trim(),
        birthdate,
        photoUrl: athleteForm.photoUrl || ''
      }
      await athleteApi.create(data)
      showToast('档案已创建：未创建登录账号，运动员可在小程序注册后申请认领。', 'success')
    } else {
      const data = {
        id: parseInt(athleteForm.id),
        name: athleteForm.name.trim(),
        gender: athleteForm.gender,
        identityType: athleteForm.identityType,
        issuingCountry: athleteForm.issuingCountry || getFixedIssuingCountry(athleteForm.identityType),
        idCard,
        unitId: parseInt(athleteForm.unitId),
        phone: athleteForm.phone.trim(),
        birthdate,
        photoUrl: athleteForm.photoUrl || ''
      }
      await athleteApi.update(data)
      showToast('保存成功', 'success')
    }
    showAthleteModal.value = false
    await loadAthletesFromBackend()
  } catch (error) {
    showToast(error.message || '操作失败', 'error')
  } finally {
    loading.value = false
  }
}

function openAthletePhotoUpload() {
  athletePhotoInput.value?.click()
}

async function handleAthletePhotoChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  const formData = new FormData()
  formData.append('file', file)
  formData.append('scope', 'athletes')

  try {
    const response = await fileApi.uploadImage(formData)
    athleteForm.photoUrl = response.data.url
    showToast('运动员头像上传成功', 'success')
  } catch (error) {
    console.error('运动员头像上传失败:', error)
    showToast(error.message || '运动员头像上传失败', 'error')
  } finally {
    event.target.value = ''
  }
}

async function deleteAthlete(id, name) {
  if (!confirm(`确定要处理运动员「${name}」吗？无关联记录的误录档案会删除；有报名或认领记录的档案将移出单位并保留历史。`)) return

  loading.value = true
  try {
    await athleteApi.delete(parseInt(id))
    checkedAthleteIds.value = checkedAthleteIds.value.filter(x => x !== id)
    await loadAthletesFromBackend()
    showToast('处理完成：档案已删除或移出单位，历史记录已保留', 'success')
  } catch (error) {
    showToast(error.message || '删除失败', 'error')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">人员管理</p>
    <h1>运动员管理</h1>

    <section class="query-block athlete-query">
      <div class="athlete-query-grid">
        <label>
          <span>运动员名称</span>
          <input v-model="athleteFilter.name" type="text" placeholder="请输入运动员名称" />
        </label>
        <label>
          <span>所属单位</span>
          <select v-model="athleteFilter.unitName">
            <option value="">全部单位</option>
            <option v-for="unitName in unitOptions" :key="unitName" :value="unitName">{{ unitName }}</option>
          </select>
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="queryAthletes">查询</button>
          <button class="btn btn-muted" type="button" @click="resetAthletes">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split athlete-actions">
        <button class="btn btn-primary" type="button" @click="addAthlete">添加</button>
        <button class="btn btn-danger" type="button" @click="removeAthletes">删除</button>
        <button class="btn btn-green" type="button" @click="downloadAthleteTemplate">下载模板</button>
        <button class="btn btn-primary" type="button" @click="importAthletes">导入</button>
      </div>

      <div class="table-wrap">
        <table class="data-table athlete-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allAthletesChecked" @change="toggleCheckAllAthletes" /></th>
              <th>运动员名称</th>
              <th>所属单位</th>
              <th>性别</th>
              <th>证件号</th>
              <th>联系方式</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedAthletes" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedAthleteIds.includes(item.id)" @change="toggleCheckOneAthlete(item.id)" /></td>
              <td>{{ item.name }}</td>
              <td>{{ item.unit }}</td>
              <td>{{ item.gender }}</td>
              <td>{{ item.idNumber }}</td>
              <td>{{ item.phone }}</td>
              <td class="op-col">
                <button class="text-op" type="button" @click="editAthlete(item)">编辑</button>
                <button class="text-op danger" type="button" @click="deleteAthlete(item.id, item.name)">删除</button>
              </td>
            </tr>
            <tr v-if="pagedAthletes.length === 0"><td colspan="7" class="empty-cell">暂无匹配运动员</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="athletePageSize" @change="onAthletePageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ athleteTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toAthletePage(athleteCurrentPage - 1)">‹</button>
          <span class="page-no">{{ athleteCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toAthletePage(athleteCurrentPage + 1)">›</button>
          <span>/ {{ athleteTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showAthleteModal" @click.self="closeAthleteModal">
      <section class="athlete-modal">
        <header class="athlete-modal-head">
          <h3>运动员管理_操作页</h3>
          <button type="button" class="modal-close" @click="closeAthleteModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="athlete-photo-row">
          <button class="athlete-photo-upload" type="button" @click="openAthletePhotoUpload">
            <img v-if="athleteForm.photoUrl" :src="getThumbnailUrl(athleteForm.photoUrl, { width: 360, height: 280 })" alt="运动员头像" decoding="async" />
            <span v-else>上传头像</span>
          </button>
          <input
            ref="athletePhotoInput"
            class="hidden-file-input"
            type="file"
            accept="image/jpeg,image/png,image/webp"
            @change="handleAthletePhotoChange"
          />
        </div>

        <div class="athlete-form-grid">
          <label><span class="required">运动员名称</span><input v-model="athleteForm.name" type="text" /></label>
          <label>
            <span class="required">性别</span>
            <select v-model="athleteForm.gender" :disabled="athleteIdentityAutoDetected">
              <option value="">请选择</option>
              <option value="男">男</option>
              <option value="女">女</option>
            </select>
            <small v-if="athleteIdentityAutoDetected" class="field-hint">根据身份证自动识别</small>
          </label>
          <label>
            <span class="required">证件类型</span>
            <select v-model="athleteForm.identityType" :disabled="athleteModalMode === 'edit'" data-testid="athlete-identity-type" @change="handleAthleteIdentityTypeChange">
              <option v-for="option in identityTypeOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
            </select>
          </label>
          <label><span class="required">证件号</span><input :value="athleteForm.idNumber" type="text" :readonly="athleteModalMode === 'edit'" :placeholder="athleteIdNumberPlaceholder" @input="handleAthleteIdCardInput" /></label>
          <label v-if="athleteForm.identityType === IDENTITY_TYPES.PASSPORT" class="country-field">
            <span class="required">签发国家或地区</span>
            <CountryCombobox v-model="athleteForm.issuingCountry" />
            <small class="field-hint">可输入中文、英文、常用别名或两位代码搜索</small>
          </label>
          <label>
            <span class="required">单位名称</span>
            <select v-model="athleteForm.unitId" :disabled="athleteModalMode === 'edit'">
              <option value="">请选择</option>
              <option v-for="unit in unitList" :key="unit.id" :value="unit.id">{{ unit.name }}</option>
            </select>
          </label>
          <label><span>手机号</span><input v-model="athleteForm.phone" type="text" /></label>
          <label>
            <span>出生日期</span>
            <input v-model="athleteForm.birthdate" type="date" :disabled="athleteIdentityAutoDetected" />
            <small v-if="athleteIdentityAutoDetected" class="field-hint">根据身份证自动识别</small>
          </label>
        </div>

        <div class="modal-actions">
          <button class="btn btn-primary" type="button" @click="saveAthleteDetail">{{ athleteModalMode === 'add' ? '添加' : '保存' }}</button>
          <button class="btn btn-outline" type="button" @click="closeAthleteModal">取消</button>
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
.athlete-query .athlete-query-grid { display: grid; grid-template-columns: 1fr 1fr auto; gap: 0.85rem; align-items: end; }
.athlete-query .athlete-query-grid label { display: grid; gap: 0.35rem; }
.athlete-query .athlete-query-grid span { font-size: 0.9rem; color: #374151; }
.athlete-query .athlete-query-grid input { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; background: #fff; padding: 0 0.72rem; }
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.athlete-actions { gap: 0.55rem; flex-wrap: wrap; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.athlete-table { min-width: 960px; }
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
.btn-green { background: #16a34a; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.athlete-modal { width: min(920px, 100%); display: flex; flex-direction: column; background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; overflow: hidden; }
.athlete-modal-head { height: 56px; padding: 0 1.2rem; border-bottom: 1px solid #e5e7eb; display: flex; align-items: center; justify-content: space-between; flex-shrink: 0; }
.athlete-modal-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.athlete-photo-row { padding: 1rem 1.2rem 0; }
.athlete-photo-upload { width: 112px; height: 112px; border: 1px dashed #cbd5e1; border-radius: 8px; background: #f8fafc; color: #64748b; display: grid; place-items: center; overflow: hidden; cursor: pointer; padding: 0; }
.athlete-photo-upload img { width: 100%; height: 100%; object-fit: cover; }
.hidden-file-input { display: none; }
.athlete-form-grid { padding: 1.1rem 1.2rem 0; display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 1rem 1.2rem; flex: 1; }
.athlete-form-grid label { display: grid; gap: 0.35rem; }
.athlete-form-grid span { color: #111827; font-size: 0.95rem; font-weight: 500; }
.athlete-form-grid input, .athlete-form-grid select { height: 44px; border-radius: 6px; border: 1px solid #d1d5db; padding: 0 0.75rem; background: #fff; font-size: 1rem; }
.athlete-form-grid :is(input, select):disabled { color: #64748b; background: #f1f5f9; cursor: not-allowed; opacity: 1; }
.field-hint { color: #64748b; font-size: 0.78rem; font-weight: 400; line-height: 1.35; }
.required::before { content: '*'; color: #dc2626; margin-right: 4px; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; padding: 0.8rem 1.2rem 1.2rem; flex-shrink: 0; }
.modal-actions .btn { min-width: 96px; height: 44px; border-radius: 4px; }

@media (max-width: 1024px) { .athlete-form-grid { grid-template-columns: 1fr 1fr; } }
@media (max-width: 720px) { .athlete-form-grid { grid-template-columns: 1fr; } }
</style>
