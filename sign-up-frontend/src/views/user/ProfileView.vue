<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowLeft, Badge, Building2, Check, Phone, UserRound } from '@lucide/vue'
import RegionPicker from '../../components/RegionPicker.vue'
import { useAuth } from '../../composables/useAuth'
import { getRegistrationHomePath } from '../../utils/authNavigation'
import { useToast } from '../../composables/useToast'
import { userApi, unitApi, unitBindingApi, unitCreateRequestApi, fileApi } from '../../utils/api'
import { getIdCardBirthdate, getIdCardError, getIdCardGender } from '../../utils/idCard'
import { getThumbnailUrl } from '../../utils/imageUrl'
import {
  IDENTITY_TYPES,
  getFixedIssuingCountry,
  getIdentityDocumentError,
  inferIdentityType,
  isMainlandIdentity,
  normalizeIdentityNumber,
} from '../../utils/identityDocument'

const router = useRouter()
const { currentUser, isAuthenticated, refreshCurrentUser, updateProfile, updateUnit, unbindUnit, clearLocalUnit, changePassword, logout } = useAuth()
const { showToast } = useToast()

const editProfile = ref(false)
const showPasswordModal = ref(false)
const showUnitModal = ref(false)
const isEditingUnit = ref(false)
const passwordError = ref('')
const unitStateLoading = ref(false)
const unitCreateRequests = ref([])
const unitBindings = ref([])
const avatarInput = ref(null)

const profileForm = reactive({
  realName: '',
  nickname: '',
  phone: '',
  identityType: '',
  issuingCountry: '',
  idCard: '',
  gender: '',
  birthdate: '',
  avatarUrl: '',
})

const unitForm = reactive({
  name: '',
  contactPerson: '',
  contactPhone: '',
  type: '个人',
  region: '',
  address: '',
})

const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const user = computed(() => currentUser.value)
const isAthleteAccount = computed(() => user.value?.role === 'user' && user.value?.userType === 'athlete')
const activeUnitBindings = computed(() => unitBindings.value.filter(item => item.status === 'active'))
const latestUnitCreateRequest = computed(() => unitCreateRequests.value[0] || null)
const profileIdentityAutoDetected = computed(() => isMainlandIdentity(profileForm.identityType) && Boolean(getIdCardGender(profileForm.idCard)))

if (user.value) {
  profileForm.realName = user.value.realName || ''
  profileForm.nickname = user.value.nickname || ''
  profileForm.phone = user.value.phone || ''
  profileForm.identityType = user.value.identityType || inferIdentityType(user.value.idCard)
  profileForm.issuingCountry = user.value.issuingCountry || getFixedIssuingCountry(profileForm.identityType)
  profileForm.idCard = user.value.idCard || ''
  profileForm.gender = user.value.gender || ''
  profileForm.birthdate = user.value.birthdate || ''
  profileForm.avatarUrl = user.value.avatarUrl || ''
}

onMounted(() => {
  loadUnitState()
})

function saveCurrentUser(nextUser) {
  currentUser.value = nextUser
  localStorage.setItem('boyue_auth_user', JSON.stringify(nextUser))
}

async function loadUnitState() {
  if (!currentUser.value) return
  unitStateLoading.value = true
  try {
    const [requestResponse, bindingResponse] = await Promise.all([
      unitCreateRequestApi.getMy(),
      unitBindingApi.getMy(),
    ])
    unitCreateRequests.value = requestResponse.data || []
    unitBindings.value = bindingResponse.data || []

    const bindings = activeUnitBindings.value
    let activeBinding = bindings.find(item => Number(item.unitId) === Number(currentUser.value?.unitId))
    if (isAthleteAccount.value && !activeBinding && bindings.length > 0) {
      await unitBindingApi.select(bindings[0].id)
      await refreshCurrentUser()
      activeBinding = bindings[0]
    } else if (!isAthleteAccount.value && !activeBinding && bindings.length > 0) {
      activeBinding = bindings[0]
    }
    if (activeBinding?.unitId) {
      const unitResponse = await unitApi.getDetail(activeBinding.unitId)
      if (!unitResponse.data?.id) {
        clearLocalUnit(isAthleteAccount.value ? 'athlete' : 'unit_applicant')
        return
      }
      saveCurrentUser({
        ...currentUser.value,
        unitId: activeBinding.unitId,
        userType: isAthleteAccount.value ? 'athlete' : 'unit_admin',
        unit: unitResponse.data,
      })
    } else if (currentUser.value.unitId || currentUser.value.unit) {
      clearLocalUnit(isAthleteAccount.value ? 'athlete' : 'unit_applicant')
    }
  } catch (error) {
    console.error('获取单位状态失败:', error)
  } finally {
    unitStateLoading.value = false
  }
}

async function activateCreatedUnit(request) {
  const unitId = request?.createdUnitId
  if (!unitId) return false

  const unitResponse = await unitApi.getDetail(unitId)
  if (!unitResponse.data?.id) return false

  saveCurrentUser({
    ...currentUser.value,
    unitId: unitResponse.data.id,
    userType: 'unit_admin',
    unit: unitResponse.data,
  })
  return true
}

function getCreateRequestStatusText(status) {
  if (status === 'approved') return '已通过'
  if (status === 'rejected') return '未通过'
  return '审核中'
}

function getCreateRequestStatusHint(request) {
  if (!request) return ''
  if (request.status === 'approved') return '单位已自动通过审核，请点“刷新状态”读取单位信息。'
  if (request.status === 'rejected') return request.rejectReason ? `原因：${request.rejectReason}` : '管理员未通过，可以修改资料后重新提交。'
  return '申请已提交，系统会自动创建并绑定单位。'
}

function formatDateTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

function goBack() {
  router.replace(getRegistrationHomePath(currentUser.value))
}

function startEditProfile() {
  const idCard = user.value?.idCard || ''
  profileForm.realName = user.value?.realName || ''
  profileForm.nickname = user.value?.nickname || ''
  profileForm.phone = user.value?.phone || ''
  profileForm.identityType = user.value?.identityType || inferIdentityType(idCard)
  profileForm.issuingCountry = user.value?.issuingCountry || getFixedIssuingCountry(profileForm.identityType)
  profileForm.idCard = idCard
  profileForm.gender = getIdCardGender(idCard) || user.value?.gender || ''
  profileForm.birthdate = getIdCardBirthdate(idCard) || user.value?.birthdate || ''
  profileForm.avatarUrl = user.value?.avatarUrl || ''
  editProfile.value = true
}

function handleProfileIdCardInput() {
  if (!isMainlandIdentity(profileForm.identityType)) return
  const birthdate = getIdCardBirthdate(profileForm.idCard)
  const gender = getIdCardGender(profileForm.idCard)
  if (gender) {
    profileForm.birthdate = birthdate
    profileForm.gender = gender
  }
}

function openAvatarUpload() {
  avatarInput.value?.click()
}

async function handleAvatarChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  const formData = new FormData()
  formData.append('file', file)
  formData.append('scope', 'users')

  try {
    const response = await fileApi.uploadImage(formData)
    const avatarUrl = response.data.url
    profileForm.avatarUrl = avatarUrl
    const result = await updateProfile({
      realName: profileForm.realName.trim() || user.value?.realName || '',
      nickname: profileForm.nickname.trim() || user.value?.nickname || '',
      identityType: profileForm.identityType || user.value?.identityType || '',
      issuingCountry: profileForm.issuingCountry || user.value?.issuingCountry || '',
      idCard: normalizeIdentityNumber(profileForm.identityType, profileForm.idCard || user.value?.idCard || ''),
      gender: profileForm.gender || user.value?.gender || '',
      birthdate: profileForm.birthdate || user.value?.birthdate || '',
      phone: profileForm.phone.trim() || user.value?.phone || '',
      avatarUrl,
    })
    if (!result.ok) {
      showToast(result.message || '头像保存失败', 'error')
      return
    }
    showToast('头像已更新', 'success')
  } catch (error) {
    console.error('头像上传失败:', error)
    showToast(error.message || '头像上传失败', 'error')
  } finally {
    event.target.value = ''
  }
}

async function saveProfile() {
  if (!profileForm.realName.trim()) {
    showToast('请填写真实姓名', 'error')
    return
  }
  const nickname = profileForm.nickname.trim() || user.value?.nickname || profileForm.realName.trim()
  const identityType = profileForm.identityType || inferIdentityType(profileForm.idCard)
  const issuingCountry = profileForm.issuingCountry || getFixedIssuingCountry(identityType)
  const idCard = normalizeIdentityNumber(identityType, profileForm.idCard)
  const idCardError = identityType === IDENTITY_TYPES.PASSPORT
    ? getIdentityDocumentError(identityType, issuingCountry, idCard)
    : getIdCardError(idCard)
  if (idCardError) {
    showToast(idCardError, 'error')
    return
  }
  const idBirthdate = isMainlandIdentity(identityType) ? getIdCardBirthdate(idCard) : ''
  const birthdate = idBirthdate || profileForm.birthdate
  if (idBirthdate && profileForm.birthdate && profileForm.birthdate !== idBirthdate) {
    showToast('出生日期与身份证号不一致', 'error')
    return
  }
  if (!profileForm.gender) {
    showToast('请选择性别', 'error')
    return
  }
  if (!birthdate) {
    showToast('请填写出生日期', 'error')
    return
  }
  const identityChanged = isAthleteAccount.value
    && normalizeIdentityNumber(user.value?.identityType, user.value?.idCard || '') !== idCard
  if (identityChanged && activeUnitBindings.value.length > 0
      && !confirm('更正证件信息后，系统会解除你与当前所有单位运动员档案的绑定；历史报名不会修改。你需要按新身份重新申请单位审核。是否继续？')) {
    return
  }

  const result = await updateProfile({
    realName: profileForm.realName.trim(),
    nickname,
    identityType,
    issuingCountry,
    idCard,
    gender: profileForm.gender,
    birthdate,
    phone: profileForm.phone.trim(),
    avatarUrl: profileForm.avatarUrl || user.value?.avatarUrl || '',
  })
  if (!result.ok) {
    showToast(result.message || '个人信息更新失败', 'error')
    return
  }
  editProfile.value = false
  if (identityChanged) {
    await loadUnitState()
    showToast('证件信息已更新，原单位关联已解除；请按新身份重新申请单位审核。', 'success')
    if (result.user?.reLoginRequired) {
      showToast('登录账号已切换为手机号，请重新登录。', 'success')
      logout()
      router.replace('/login')
    }
    return
  }
  showToast('个人信息已更新', 'success')
}

function openUnitModal(editMode) {
  isEditingUnit.value = editMode

  if (editMode && user.value?.unit) {
    unitForm.name = user.value.unit.name || ''
    unitForm.contactPerson = user.value.unit.contactPerson || ''
    unitForm.contactPhone = user.value.unit.contactPhone || ''
    unitForm.type = user.value.unit.type || '个人'
    unitForm.region = user.value.unit.area || ''
    unitForm.address = user.value.unit.address || ''
  } else {
    unitForm.name = ''
    unitForm.contactPerson = ''
    unitForm.contactPhone = ''
    unitForm.type = '个人'
    unitForm.region = ''
    unitForm.address = ''
  }

  showUnitModal.value = true
}

async function saveUnit() {
  if (!unitForm.name.trim() || !unitForm.contactPerson.trim() || !unitForm.contactPhone.trim() || !unitForm.region.trim()) {
    showToast('请完整填写单位信息（含所属地区）', 'error')
    return
  }

  const unitData = {
    name: unitForm.name.trim(),
    contactPerson: unitForm.contactPerson.trim(),
    contactPhone: unitForm.contactPhone.trim(),
    type: unitForm.type,
    area: unitForm.region.trim(),
    address: unitForm.address.trim(),
  }

  try {
    if (isEditingUnit.value && user.value?.unit?.id) {
      await unitApi.update({ ...unitData, id: user.value.unit.id })
    } else {
      const createResponse = await unitCreateRequestApi.create(unitData)
      await activateCreatedUnit(createResponse.data)
    }

    if (isEditingUnit.value) {
      const loginResponse = await userApi.login({ username: user.value.username, password: user.value.password })
      const { user: refreshedUser, unit } = loginResponse.data
      saveCurrentUser({ ...refreshedUser, unit })
    } else if (!currentUser.value?.unitId) {
      await loadUnitState()
    }

    showUnitModal.value = false
    showToast(isEditingUnit.value ? '单位信息已更新' : '新建单位已自动通过审核', 'success')
    if (!isEditingUnit.value && currentUser.value?.unitId) {
      router.replace('/unit-detail')
    }
  } catch (error) {
    console.error('保存单位信息失败:', error)
    showToast(error.message || '保存单位信息失败', 'error')
  }
}

async function selectUnitBinding(binding) {
  if (!binding?.id || Number(binding.unitId) === Number(user.value?.unitId)) return
  unitStateLoading.value = true
  try {
    await unitBindingApi.select(binding.id)
    const refreshed = await refreshCurrentUser()
    if (!refreshed.ok) throw new Error(refreshed.message)
    await loadUnitState()
    showToast(`已切换到${binding.unitName || '所选单位'}`, 'success')
  } catch (error) {
    console.error('切换代表单位失败:', error)
    showToast(error.message || '切换代表单位失败', 'error')
  } finally {
    unitStateLoading.value = false
  }
}

async function handleUnbindUnit(binding = null) {
  const unitName = binding?.unitName || user.value?.unit?.name || '当前单位'
  if (confirm(`确定要取消与“${unitName}”的绑定吗？单位名册和历史报名不会被删除。`)) {
    const result = await unbindUnit(binding?.id)
    if (result.ok) {
      await loadUnitState()
      showToast('已取消绑定单位', 'success')
    } else {
      showToast(result.message || '取消绑定失败', 'error')
    }
  }
}

function goToUnitDetail() {
  router.push('/unit-detail')
}

function openPasswordModal() {
  passwordError.value = ''
  passwordForm.oldPassword = ''
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
  showPasswordModal.value = true
}

function closePasswordModal() {
  showPasswordModal.value = false
  passwordError.value = ''
}

async function savePassword() {
  passwordError.value = ''

  if (!passwordForm.oldPassword || !passwordForm.newPassword || !passwordForm.confirmPassword) {
    passwordError.value = '请完整填写旧密码、新密码、确认新密码'
    showToast(passwordError.value, 'error')
    return
  }

  if (passwordForm.newPassword.length < 6) {
    passwordError.value = '新密码至少 6 位'
    showToast(passwordError.value, 'error')
    return
  }

  if (passwordForm.newPassword !== passwordForm.confirmPassword) {
    passwordError.value = '确认新密码与新密码不一致'
    showToast(passwordError.value, 'error')
    return
  }

  const result = await changePassword({
    oldPassword: passwordForm.oldPassword,
    newPassword: passwordForm.newPassword,
  })

  if (!result.ok) {
    passwordError.value = result.message
    showToast(result.message, 'error')
    return
  }

  showPasswordModal.value = false
  showToast('密码修改成功', 'success')
}
</script>

<template>
  <main class="profile-page">
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级"><ArrowLeft :size="20" /></button>

    <section class="container" v-if="isAuthenticated && user">
      <header class="header-card glass">
        <h1>个人信息管理</h1>
      </header>

      <section class="user-card glass">
        <div class="avatar-panel">
          <button class="avatar" type="button" @click="openAvatarUpload" aria-label="上传或更换头像">
            <img v-if="user.avatarUrl" :src="getThumbnailUrl(user.avatarUrl, { width: 320, height: 320 })" alt="用户头像" decoding="async" />
            <span v-else>头像</span>
          </button>
          <button class="avatar-action" type="button" @click="openAvatarUpload">
            {{ user.avatarUrl ? '更换头像' : '上传头像' }}
          </button>
        </div>
        <input
          ref="avatarInput"
          class="hidden-file-input"
          type="file"
          accept="image/jpeg,image/png,image/webp"
          @change="handleAvatarChange"
        />

        <div class="user-meta" v-if="!editProfile">
          <p><UserRound :size="17" />{{ user.realName || user.nickname || '-' }}</p>
          <p>证件号：{{ user.idCard || '-' }}</p>
          <p>性别/生日：{{ user.gender || '-' }} · {{ user.birthdate || '-' }}</p>
          <p><Phone :size="17" />{{ user.phone || '-' }}</p>
          <p><Badge :size="17" />{{ user.username || '-' }}</p>
        </div>

        <div class="edit-form" v-else>
          <label>
            <span>真实姓名</span>
            <input v-model="profileForm.realName" type="text" />
          </label>
          <label>
            <span>证件号</span>
            <input v-model="profileForm.idCard" type="text" @input="handleProfileIdCardInput" />
            <small v-if="isAthleteAccount && activeUnitBindings.length > 0" class="form-hint">更正证件号会自动解除当前单位关联，历史报名不会变更。</small>
          </label>
          <label>
            <span>性别</span>
            <select v-model="profileForm.gender" :disabled="profileIdentityAutoDetected">
              <option value="">请选择</option>
              <option value="男">男</option>
              <option value="女">女</option>
            </select>
            <small v-if="profileIdentityAutoDetected" class="form-hint">根据身份证自动识别</small>
          </label>
          <label>
            <span>出生日期</span>
            <input v-model="profileForm.birthdate" type="date" :disabled="profileIdentityAutoDetected" />
            <small v-if="profileIdentityAutoDetected" class="form-hint">根据身份证自动识别</small>
          </label>
          <label>
            <span>手机号</span>
            <input v-model="profileForm.phone" type="text" />
          </label>
          <label>
            <span>用户名（不可修改）</span>
            <input type="text" :value="user?.username || ''" readonly />
          </label>
        </div>

        <div class="actions">
          <button class="btn btn-primary" type="button" v-if="!editProfile" @click="startEditProfile">修改资料</button>
          <button class="btn btn-primary" type="button" v-else @click="saveProfile">保存资料</button>
          <button class="btn btn-warn" type="button" @click="openPasswordModal">修改密码</button>
        </div>
      </section>

      <section class="unit-area glass">
        <div class="unit-title-row">
          <h2>{{ isAthleteAccount ? '我的关联单位' : '单位管理' }}</h2>
          <p v-if="isAthleteAccount && activeUnitBindings.length" class="unit-title-hint">
            可同时关联多个单位；当前代表单位用于运动员端操作。
          </p>
        </div>

        <div v-if="isAthleteAccount" class="binding-list">
          <article
            v-for="binding in activeUnitBindings"
            :key="binding.id"
            :class="['unit-card', 'binding-card', { current: Number(binding.unitId) === Number(user.unitId) }]"
          >
            <div class="binding-main">
              <Building2 :size="20" />
              <div>
                <p class="unit-name">{{ binding.unitName || `单位 #${binding.unitId}` }}</p>
                <span v-if="Number(binding.unitId) === Number(user.unitId)" class="current-unit-badge">
                  <Check :size="14" />当前代表单位
                </span>
              </div>
            </div>
            <button
              v-if="Number(binding.unitId) !== Number(user.unitId)"
              class="link-btn"
              type="button"
              :disabled="unitStateLoading"
              @click="selectUnitBinding(binding)"
            >
              设为当前
            </button>
            <button class="link-btn danger" type="button" :disabled="unitStateLoading" @click="handleUnbindUnit(binding)">
              取消绑定
            </button>
          </article>
          <article class="unit-empty" v-if="activeUnitBindings.length === 0">
            <div class="unit-empty-main">
              <p class="empty-title">当前尚未关联单位</p>
              <p class="empty-note">请联系单位管理员导入档案，或向单位提交加入申请。</p>
            </div>
            <button class="btn btn-muted" type="button" :disabled="unitStateLoading" @click="loadUnitState">
              {{ unitStateLoading ? '刷新中' : '刷新状态' }}
            </button>
          </article>
        </div>

        <template v-else>
          <article class="unit-card" v-if="user.unit">
            <p class="unit-name">{{ user.unit.name }}</p>
            <div class="unit-actions">
              <button class="link-btn" type="button" @click="goToUnitDetail">详细信息</button>
              <button class="link-btn danger" type="button" @click="handleUnbindUnit()">取消绑定</button>
            </div>
          </article>

          <article class="unit-empty" v-else>
            <div class="unit-empty-main">
              <p class="empty-title">当前尚未绑定单位</p>
              <div v-if="latestUnitCreateRequest" class="request-status">
                <div class="request-status-head">
                  <span :class="['status-pill', latestUnitCreateRequest.status]">
                    {{ getCreateRequestStatusText(latestUnitCreateRequest.status) }}
                  </span>
                  <strong>{{ latestUnitCreateRequest.name }}</strong>
                </div>
                <p>{{ getCreateRequestStatusHint(latestUnitCreateRequest) }}</p>
                <p class="request-time">提交时间：{{ formatDateTime(latestUnitCreateRequest.createdAt) }}</p>
              </div>
              <p v-else class="empty-note">还没有提交过单位申请。</p>
            </div>
            <div class="unit-empty-actions">
              <button class="btn btn-muted" type="button" :disabled="unitStateLoading" @click="loadUnitState">
                {{ unitStateLoading ? '刷新中' : '刷新状态' }}
              </button>
              <button
                class="btn btn-primary"
                type="button"
                :disabled="latestUnitCreateRequest?.status === 'pending'"
                @click="openUnitModal(false)"
              >
                {{ latestUnitCreateRequest?.status === 'rejected' ? '重新申请' : '申请新建单位' }}
              </button>
            </div>
          </article>
        </template>
      </section>
    </section>

    <section class="container" v-else>
      <article class="header-card glass empty">
        <h1>请先登录</h1>
        <button class="btn btn-primary" type="button" @click="router.push('/login')">去登录</button>
      </article>
    </section>

    <div class="modal-mask" v-if="showPasswordModal" @click.self="closePasswordModal">
      <section class="password-modal glass">
        <h3>修改密码</h3>

        <label>
          <span>用户名（只读）</span>
          <input type="text" :value="user?.username || ''" readonly />
        </label>

        <label>
          <span>旧密码</span>
          <input v-model="passwordForm.oldPassword" type="password" />
        </label>

        <label>
          <span>新密码</span>
          <input v-model="passwordForm.newPassword" type="password" />
        </label>

        <label>
          <span>确认新密码</span>
          <input v-model="passwordForm.confirmPassword" type="password" />
        </label>

        <p class="modal-error" v-if="passwordError">{{ passwordError }}</p>

        <div class="modal-actions">
          <button class="btn btn-primary" type="button" @click="savePassword">保存</button>
          <button class="btn btn-muted" type="button" @click="closePasswordModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showUnitModal" @click.self="showUnitModal = false">
      <section class="unit-modal glass">
        <h3>{{ isEditingUnit ? '修改资料' : '申请新建单位' }}</h3>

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
          <span>单位联系电话</span>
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
          <RegionPicker v-model="unitForm.region" />
        </label>

        <label>
          <span>详细地址</span>
          <input v-model="unitForm.address" type="text" />
        </label>
        <p class="modal-note">注：请设置正确的地址，该地址可作为证书邮寄地址</p>

        <div class="modal-actions">
          <button class="btn btn-primary" type="button" @click="saveUnit">提交数据</button>
          <button class="btn btn-muted" type="button" @click="showUnitModal = false">取消</button>
        </div>
      </section>
    </div>
  </main>
</template>

<style scoped>
.profile-page {
  min-height: 100vh;
  background:
    radial-gradient(circle at 10% 8%, rgba(33, 102, 243, 0.14) 0%, transparent 34%),
    linear-gradient(180deg, #f8f8f9 0%, #eeeff2 100%);
  padding: 1rem;
}
.back-up { position: fixed; top: 1.05rem; left: 1.05rem; z-index: 30; width: 42px; height: 42px; border: 1px solid rgba(33, 102, 243, 0.38); border-radius: 999px; background: rgba(255, 255, 255, 0.92); color: #9a3412; font-size: 1.18rem; font-weight: 700; display: grid; place-items: center; cursor: pointer; }
.container { width: min(1200px, 100%); margin: 0 auto; display: grid; gap: 1rem; }
.glass { background: rgba(255, 255, 255, 0.84); border: 1px solid rgba(33, 102, 243, 0.16); border-radius: 16px; box-shadow: 0 10px 24px rgba(15, 23, 42, 0.08); }
.header-card { padding: 1rem 1.2rem; }
.header-card h1 { font-size: 1.4rem; font-weight: 700; }
.user-card { padding: 1.25rem; display: grid; grid-template-columns: 108px 1fr auto; gap: 1.2rem; align-items: center; }
.avatar-panel { display: grid; justify-items: center; gap: 0.45rem; }
.avatar { width: 84px; height: 84px; border-radius: 14px; border: 1px solid rgba(33, 102, 243, 0.24); background: linear-gradient(145deg, #fff2e8, #fff8f3); color: #c2410c; display: grid; place-items: center; cursor: pointer; overflow: hidden; padding: 0; }
.avatar img { width: 100%; height: 100%; object-fit: cover; }
.avatar-action { border: 1px solid rgba(33, 102, 243, 0.28); background: #fff7ed; color: #c2410c; border-radius: 999px; height: 28px; padding: 0 0.75rem; font-size: 0.82rem; font-weight: 620; cursor: pointer; }
.avatar-action:hover { background: #ffedd5; }
.hidden-file-input { display: none; }
.user-meta p { font-size: 1.06rem; font-weight: 620; color: #1f2937; }
.user-meta p + p { margin-top: 0.4rem; }
.actions { display: flex; gap: 0.65rem; }
.btn { border: none; border-radius: 10px; padding: 0.56rem 0.92rem; color: #fff; cursor: pointer; font-weight: 600; }
.btn-primary { background: #2563eb; }
.btn-warn { background: #f59e0b; }
.btn-muted { background: #64748b; }
.edit-form { display: grid; gap: 0.7rem; }
.edit-form label { display: grid; gap: 0.34rem; }
.edit-form span { color: #4b5563; font-size: 0.9rem; }
.edit-form input { height: 40px; border-radius: 10px; border: 1px solid rgba(33, 102, 243, 0.24); padding: 0 0.75rem; }
.edit-form :is(input, select):disabled { color: #64748b; background: #f1f5f9; cursor: not-allowed; opacity: 1; }
.form-hint { color: #64748b; font-size: 0.84rem; margin: -0.2rem 0 0; }
.unit-area { padding: 1rem 1.1rem; }
.unit-title-row { margin-bottom: 0.7rem; }
.unit-title-row h2 { font-size: 1rem; color: #6b7280; font-weight: 600; }
.unit-card { border: 1px solid rgba(33, 102, 243, 0.2); border-radius: 12px; background: #fff; padding: 0.95rem 1rem; display: flex; align-items: center; justify-content: space-between; gap: 1rem; }
.unit-name { font-size: 1.05rem; font-weight: 650; color: #111827; }
.unit-actions { display: inline-flex; align-items: center; gap: 1rem; }
.link-btn { border: none; background: transparent; color: #2563eb; cursor: pointer; font-size: 0.95rem; }
.link-btn.danger { color: #ea580c; }
.unit-empty { border: 1px dashed rgba(33, 102, 243, 0.35); border-radius: 12px; background: rgba(255, 255, 255, 0.94); padding: 0.95rem 1rem; display: flex; align-items: center; justify-content: space-between; gap: 0.8rem; }
.unit-empty-main { display: grid; gap: 0.55rem; min-width: 0; }
.empty-title { color: #111827; font-weight: 700; }
.empty-note, .request-status p { color: #475569; }
.request-status { display: grid; gap: 0.36rem; }
.request-status-head { display: flex; align-items: center; gap: 0.5rem; flex-wrap: wrap; }
.request-status-head strong { color: #111827; }
.status-pill { display: inline-flex; align-items: center; border-radius: 999px; padding: 0.2rem 0.55rem; font-size: 0.82rem; font-weight: 700; }
.status-pill.pending { background: #fff7ed; color: #c2410c; }
.status-pill.approved { background: #ecfdf5; color: #047857; }
.status-pill.rejected { background: #fef2f2; color: #b91c1c; }
.request-time { font-size: 0.86rem; }
.unit-empty-actions { display: inline-flex; align-items: center; gap: 0.6rem; flex-shrink: 0; }
.btn:disabled { opacity: 0.55; cursor: not-allowed; }
.empty { text-align: center; padding: 2rem 1rem; justify-items: center; }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: 60; padding: 1rem; }
.password-modal, .unit-modal { width: min(760px, 100%); padding: 1.15rem; display: grid; gap: 0.72rem; }
.password-modal { width: min(460px, 100%); }
.password-modal h3, .unit-modal h3 { font-size: 1.18rem; font-weight: 700; margin-bottom: 0.2rem; }
.password-modal label, .unit-modal label { display: grid; gap: 0.34rem; }
.password-modal span, .unit-modal span { color: #475569; font-size: 0.9rem; }
.password-modal input, .unit-modal input, .unit-modal select { height: 40px; border-radius: 10px; border: 1px solid rgba(33, 102, 243, 0.24); padding: 0 0.75rem; background: #fff; }
.password-modal input[readonly] { background: #f8fafc; }
.modal-note { color: #6b7280; font-size: 0.9rem; margin-top: -0.12rem; }
.modal-error { color: #b91c1c; font-size: 0.9rem; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; margin-top: 0.2rem; }
@media (max-width: 900px) { .user-card { grid-template-columns: 1fr; justify-items: start; } .actions, .unit-actions, .unit-empty-actions { flex-wrap: wrap; } .unit-empty { flex-direction: column; align-items: flex-start; } }
</style>

<style scoped>
.profile-page { min-height: 100vh; padding: 1rem; background: linear-gradient(90deg,rgba(33,102,243,.035) 1px,transparent 1px),linear-gradient(rgba(33,102,243,.035) 1px,transparent 1px),var(--canvas); background-size: 40px 40px; color: var(--ink); }
.back-up { top: 1rem; left: 1rem; width: 44px; height: 44px; border: 1px solid var(--line); background: rgba(255,255,255,.9); color: var(--ink); box-shadow: var(--shadow-card); backdrop-filter: blur(16px); }
.container { width: min(1120px,calc(100% - 5rem)); gap: 1rem; }.glass { border: 1px solid var(--line-soft); border-radius: var(--radius-panel); background: rgba(255,255,255,.96); box-shadow: var(--shadow-card); }
.header-card { position: relative; min-height: 118px; padding: 1.5rem 1.7rem; display: flex; align-items: end; overflow: hidden; background: #101828; }.header-card::before { content: ''; position: absolute; inset: 0 auto 0 0; width: 10px; background: linear-gradient(var(--brand) 0 54%,var(--finish) 54% 77%,var(--coral) 77%); }.header-card::after { content: 'PROFILE / ACCESS'; position: absolute; right: 1.2rem; top: 1.1rem; color: rgba(255,255,255,.3); font: 720 .6rem/1 var(--font-data); letter-spacing: .12em; }.header-card h1 { margin: 0; color: #fff; font-size: clamp(1.55rem,3vw,2.2rem); letter-spacing: -.04em; }
.user-card { grid-template-columns: 118px minmax(0,1fr) auto; padding: 1.3rem; }.avatar { width: 92px; height: 92px; border: 1px solid #c7d7f5; border-radius: 22px; background: var(--brand-soft); color: var(--brand); }.avatar-action { min-height: 32px; border: 1px solid var(--line); background: #fff; color: var(--brand); }
.user-meta p { display: flex; align-items: center; gap: .48rem; color: var(--text-secondary); font-size: .92rem; font-weight: 580; }.user-meta p:first-child { color: var(--ink); font-size: 1.15rem; font-weight: 740; }.user-meta svg { color: var(--brand); }
.btn { min-height: 42px; border-radius: 11px; font-weight: 680; }.btn-primary { background: var(--brand); box-shadow: 0 7px 16px rgba(33,102,243,.18); }.btn-warn { background: #fff8e7; color: #8a4b08; border: 1px solid #f2d18a; }.btn-muted { background: var(--surface-soft); color: var(--text-secondary); }
.edit-form :is(input,select),.password-modal :is(input,select),.unit-modal :is(input,select) { min-height: 44px; border: 1px solid #cbd2dc; border-radius: 11px; background: #fff; color: var(--ink); }.edit-form :is(input,select):focus,.password-modal :is(input,select):focus,.unit-modal :is(input,select):focus { border-color: var(--brand); box-shadow: 0 0 0 4px var(--focus-ring); outline: 0; }
.unit-area { padding: 1.15rem; }.unit-title-row h2 { color: var(--ink); font-size: 1.05rem; }.unit-card,.unit-empty { border-color: var(--line); border-radius: 15px; background: #f9fafc; }.link-btn { color: var(--brand); }.link-btn.danger { color: var(--danger); }.status-pill.pending { background: #fff8e7; color: #8a4b08; }.status-pill.approved { background: #effbea; color: #176b3a; }.status-pill.rejected { background: #fff1f0; color: #9f2924; }
.unit-title-row { display: flex; align-items: baseline; justify-content: space-between; gap: 1rem; }.unit-title-hint { color: var(--text-secondary); font-size: .84rem; }.binding-list { display: grid; gap: .7rem; }.binding-card { min-height: 76px; }.binding-card.current { border-color: #9bb9ee; background: var(--brand-soft); box-shadow: inset 4px 0 0 var(--brand); }.binding-main { display: flex; align-items: center; gap: .75rem; min-width: 0; }.binding-main > svg { flex: 0 0 auto; color: var(--brand); }.current-unit-badge { display: inline-flex; align-items: center; gap: .25rem; margin-top: .3rem; color: var(--brand-strong); font-size: .78rem; font-weight: 700; }.binding-card > .link-btn { margin-left: auto; }.binding-card > .link-btn + .link-btn { margin-left: 0; }.link-btn:disabled { opacity: .5; cursor: not-allowed; }
.modal-mask { background: rgba(9,16,29,.52); backdrop-filter: blur(8px); }.password-modal,.unit-modal { border: 1px solid rgba(255,255,255,.82); border-radius: 24px; background: rgba(255,255,255,.98); box-shadow: var(--shadow-material); }
@media (max-width: 900px) { .profile-page { padding: .5rem; padding-top: 4.3rem; }.container { width: 100%; }.header-card { min-height: 96px; }.user-card { grid-template-columns: 1fr; }.actions { width: 100%; }.actions .btn { flex: 1; }.header-card::after { display: none; }.unit-title-row { align-items: flex-start; flex-direction: column; }.binding-card { align-items: flex-start; flex-wrap: wrap; }.binding-card > .link-btn { margin-left: 0; } }
</style>
