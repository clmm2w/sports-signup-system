<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import RegionPicker from '../../components/RegionPicker.vue'
import { useAuth } from '../../composables/useAuth'
import { useToast } from '../../composables/useToast'
import { userApi, unitApi } from '../../utils/api'

const router = useRouter()
const { currentUser, isAuthenticated, updateProfile, updateUnit, unbindUnit, changePassword } = useAuth()
const { showToast } = useToast()

// 页面加载时从后端获取最新用户信息
onMounted(() => {
  if (currentUser.value) {
    userApi.login({ 
      username: currentUser.value.username, 
      password: currentUser.value.password 
    }).then(response => {
      const { user, unit } = response.data
      currentUser.value = { ...user, unit }
    }).catch(err => {
      console.error('获取用户信息失败:', err)
    })
  }
})

const editProfile = ref(false)
const showPasswordModal = ref(false)
const showUnitModal = ref(false)
const isEditingUnit = ref(false)
const passwordError = ref('')

const profileForm = reactive({
  nickname: '',
  phone: '',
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

if (user.value) {
  profileForm.nickname = user.value.nickname || ''
  profileForm.phone = user.value.phone || ''
}

function goBack() {
  if (window.history.length > 1) {
    router.back()
    return
  }
  router.push('/')
}

function saveProfile() {
  if (!profileForm.nickname.trim() || !profileForm.phone.trim()) {
    showToast('请填写姓名和手机号', 'error')
    return
  }

  updateProfile({
    nickname: profileForm.nickname.trim(),
    phone: profileForm.phone.trim(),
  })
  editProfile.value = false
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
    let response
    if (isEditingUnit.value && user.value?.unit?.id) {
      // 更新单位
      response = await unitApi.update({ ...unitData, id: user.value.unit.id })
    } else {
      // 创建单位
      response = await unitApi.create(unitData)
      
      // 将新创建的单位关联到用户
      if (response.data) {
        await userApi.update({
          id: user.value.id,
          username: user.value.username,
          password: user.value.password,
          nickname: user.value.nickname,
          phone: user.value.phone,
          role: user.value.role,
          unitId: response.data.id
        })
      }
    }

    // 重新获取用户信息
    const loginResponse = await userApi.login({ username: user.value.username, password: user.value.password })
    currentUser.value = loginResponse.data.user

    showUnitModal.value = false
    showToast(isEditingUnit.value ? '单位信息已更新' : '单位已创建', 'success')
  } catch (error) {
    console.error('保存单位信息失败:', error)
    showToast('保存单位信息失败', 'error')
  }
}

async function handleUnbindUnit() {
  if (confirm('确定要取消绑定单位吗？')) {
    const result = await unbindUnit()
    if (result.ok) {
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
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级">←</button>

    <section class="container" v-if="isAuthenticated && user">
      <header class="header-card glass">
        <h1>个人信息管理</h1>
      </header>

      <section class="user-card glass">
        <div class="avatar">头像</div>

        <div class="user-meta" v-if="!editProfile">
          <p>👤 {{ user.nickname || '-' }}</p>
          <p>📞 {{ user.phone || '-' }}</p>
          <p>🪪 {{ user.username || '-' }}</p>
        </div>

        <div class="edit-form" v-else>
          <label>
            <span>姓名</span>
            <input v-model="profileForm.nickname" type="text" />
          </label>
          <label>
            <span>手机号</span>
            <input v-model="profileForm.phone" type="text" />
          </label>
          <label>
            <span>登录账号（不可修改）</span>
            <input type="text" :value="user?.username || ''" readonly />
          </label>
        </div>

        <div class="actions">
          <button class="btn btn-primary" type="button" v-if="!editProfile" @click="editProfile = true">修改资料</button>
          <button class="btn btn-primary" type="button" v-else @click="saveProfile">保存资料</button>
          <button class="btn btn-warn" type="button" @click="openPasswordModal">修改密码</button>
        </div>
      </section>

      <section class="unit-area glass">
        <div class="unit-title-row">
          <h2>单位管理</h2>
        </div>

        <article class="unit-card" v-if="user.unit">
          <p class="unit-name">{{ user.unit.name }}</p>
          <div class="unit-actions">
            <button class="link-btn" type="button" @click="goToUnitDetail">详细信息</button>
            <button class="link-btn danger" type="button" @click="handleUnbindUnit">取消绑定</button>
          </div>
        </article>

        <article class="unit-empty" v-else>
          <p>当前尚未绑定单位</p>
          <button class="btn btn-primary" type="button" @click="openUnitModal(false)">创建单位</button>
        </article>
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
        <h3>{{ isEditingUnit ? '修改资料' : '创建单位' }}</h3>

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
    radial-gradient(circle at 10% 8%, rgba(255, 106, 0, 0.14) 0%, transparent 34%),
    linear-gradient(180deg, #f8f8f9 0%, #eeeff2 100%);
  padding: 1rem;
}
.back-up { position: fixed; top: 1.05rem; left: 1.05rem; z-index: 30; width: 42px; height: 42px; border: 1px solid rgba(255, 106, 0, 0.38); border-radius: 999px; background: rgba(255, 255, 255, 0.92); color: #9a3412; font-size: 1.18rem; font-weight: 700; display: grid; place-items: center; cursor: pointer; }
.container { width: min(1200px, 100%); margin: 0 auto; display: grid; gap: 1rem; }
.glass { background: rgba(255, 255, 255, 0.84); border: 1px solid rgba(255, 106, 0, 0.16); border-radius: 16px; box-shadow: 0 10px 24px rgba(15, 23, 42, 0.08); }
.header-card { padding: 1rem 1.2rem; }
.header-card h1 { font-size: 1.4rem; font-weight: 700; }
.user-card { padding: 1.25rem; display: grid; grid-template-columns: 84px 1fr auto; gap: 1.2rem; align-items: center; }
.avatar { width: 84px; height: 84px; border-radius: 14px; border: 1px solid rgba(255, 106, 0, 0.24); background: linear-gradient(145deg, #fff2e8, #fff8f3); color: #c2410c; display: grid; place-items: center; }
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
.edit-form input { height: 40px; border-radius: 10px; border: 1px solid rgba(255, 106, 0, 0.24); padding: 0 0.75rem; }
.unit-area { padding: 1rem 1.1rem; }
.unit-title-row { margin-bottom: 0.7rem; }
.unit-title-row h2 { font-size: 1rem; color: #6b7280; font-weight: 600; }
.unit-card { border: 1px solid rgba(255, 106, 0, 0.2); border-radius: 12px; background: #fff; padding: 0.95rem 1rem; display: flex; align-items: center; justify-content: space-between; gap: 1rem; }
.unit-name { font-size: 1.05rem; font-weight: 650; color: #111827; }
.unit-actions { display: inline-flex; align-items: center; gap: 1rem; }
.link-btn { border: none; background: transparent; color: #2563eb; cursor: pointer; font-size: 0.95rem; }
.link-btn.danger { color: #ea580c; }
.unit-empty { border: 1px dashed rgba(255, 106, 0, 0.35); border-radius: 12px; background: rgba(255, 255, 255, 0.94); padding: 0.95rem 1rem; display: flex; align-items: center; justify-content: space-between; gap: 0.8rem; }
.unit-empty p { color: #475569; }
.empty { text-align: center; padding: 2rem 1rem; justify-items: center; }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: 60; padding: 1rem; }
.password-modal, .unit-modal { width: min(760px, 100%); padding: 1.15rem; display: grid; gap: 0.72rem; }
.password-modal { width: min(460px, 100%); }
.password-modal h3, .unit-modal h3 { font-size: 1.18rem; font-weight: 700; margin-bottom: 0.2rem; }
.password-modal label, .unit-modal label { display: grid; gap: 0.34rem; }
.password-modal span, .unit-modal span { color: #475569; font-size: 0.9rem; }
.password-modal input, .unit-modal input, .unit-modal select { height: 40px; border-radius: 10px; border: 1px solid rgba(255, 106, 0, 0.24); padding: 0 0.75rem; background: #fff; }
.password-modal input[readonly] { background: #f8fafc; }
.modal-note { color: #6b7280; font-size: 0.9rem; margin-top: -0.12rem; }
.modal-error { color: #b91c1c; font-size: 0.9rem; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; margin-top: 0.2rem; }
@media (max-width: 900px) { .user-card { grid-template-columns: 1fr; justify-items: start; } .actions, .unit-actions { flex-wrap: wrap; } .unit-empty { flex-direction: column; align-items: flex-start; } }
</style>

