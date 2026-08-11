<script setup>
import { reactive, ref } from 'vue'
import { Badge, Phone, UserRound } from '@lucide/vue'
import { useAuth } from '../../../composables/useAuth'
import { useToast } from '../../../composables/useToast'
import { fileApi } from '../../../utils/api'
import { getThumbnailUrl } from '../../../utils/imageUrl'

const { currentUser, updateProfile, changePassword } = useAuth()
const { showToast } = useToast()

const editProfile = ref(false)
const avatarInput = ref(null)
const profileForm = reactive({
  nickname: currentUser.value?.nickname || '',
  phone: currentUser.value?.phone || '',
  avatarUrl: currentUser.value?.avatarUrl || '',
})

const showPasswordModal = ref(false)
const passwordError = ref('')
const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: '',
})

async function saveAdminProfile() {
  if (!profileForm.nickname.trim() || !profileForm.phone.trim()) {
    showToast('请填写姓名和手机号', 'error')
    return
  }

  const result = await updateProfile({
    nickname: profileForm.nickname.trim(),
    phone: profileForm.phone.trim(),
    realName: currentUser.value?.realName || '',
    idCard: currentUser.value?.idCard || '',
    avatarUrl: profileForm.avatarUrl || currentUser.value?.avatarUrl || '',
  })
  if (!result.ok) {
    showToast(result.message || '个人信息更新失败', 'error')
    return
  }

  editProfile.value = false
  showToast('个人信息已更新', 'success')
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
      nickname: profileForm.nickname.trim() || currentUser.value?.nickname || '',
      phone: profileForm.phone.trim() || currentUser.value?.phone || '',
      realName: currentUser.value?.realName || '',
      idCard: currentUser.value?.idCard || '',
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
  <div class="panel-card">
    <p class="panel-kicker">人员管理</p>
    <h1>个人信息</h1>

    <section class="info-card">
      <div class="avatar-panel">
        <button class="admin-avatar" type="button" @click="openAvatarUpload" aria-label="上传或更换头像">
          <img v-if="currentUser?.avatarUrl" :src="getThumbnailUrl(currentUser.avatarUrl, { width: 320, height: 320 })" alt="管理员头像" decoding="async" />
          <span v-else>管理员</span>
        </button>
        <button class="avatar-action" type="button" @click="openAvatarUpload">
          {{ currentUser?.avatarUrl ? '更换头像' : '上传头像' }}
        </button>
        <input
          ref="avatarInput"
          class="hidden-file-input"
          type="file"
          accept="image/jpeg,image/png,image/webp"
          @change="handleAvatarChange"
        />
      </div>
      <div class="info-content" v-if="!editProfile">
        <p><UserRound :size="18" />{{ currentUser?.nickname || '-' }}</p>
        <p><Phone :size="18" />{{ currentUser?.phone || '-' }}</p>
        <p><Badge :size="18" />{{ currentUser?.username || '-' }}</p>
      </div>
      <div class="edit-form" v-else>
        <label><span>姓名</span><input v-model="profileForm.nickname" type="text" /></label>
        <label><span>手机号</span><input v-model="profileForm.phone" type="text" /></label>
        <label><span>登录账号（不可修改）</span><input type="text" :value="currentUser?.username || ''" readonly /></label>
      </div>
      <div class="actions">
        <button class="btn btn-primary" type="button" v-if="!editProfile" @click="editProfile = true">修改资料</button>
        <button class="btn btn-primary" type="button" v-else @click="saveAdminProfile">保存资料</button>
        <button class="btn btn-warn" type="button" @click="openPasswordModal">修改密码</button>
      </div>
    </section>

    <div class="modal-mask" v-if="showPasswordModal" @click.self="closePasswordModal">
      <section class="password-modal">
        <h3>修改密码</h3>
        <label><span>登录账号（只读）</span><input type="text" :value="currentUser?.username || ''" readonly /></label>
        <label><span>旧密码</span><input v-model="passwordForm.oldPassword" type="password" /></label>
        <label><span>新密码</span><input v-model="passwordForm.newPassword" type="password" /></label>
        <label><span>确认新密码</span><input v-model="passwordForm.confirmPassword" type="password" /></label>
        <p class="modal-error" v-if="passwordError">{{ passwordError }}</p>
        <div class="modal-actions">
          <button class="btn btn-primary" type="button" @click="savePassword">保存</button>
          <button class="btn btn-muted" type="button" @click="closePasswordModal">取消</button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.info-card { margin-top: 1.2rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 14px; background: rgba(255, 255, 255, 0.85); padding: 1.1rem; display: grid; grid-template-columns: 90px 1fr auto; gap: 1rem; align-items: center; }
.avatar-panel { display: grid; justify-items: center; gap: 0.45rem; }
.admin-avatar { width: 90px; height: 90px; border-radius: 14px; border: 1px solid rgba(59, 130, 246, 0.26); background: linear-gradient(145deg, #eff6ff, #dbeafe); color: #1d4ed8; font-weight: 620; display: grid; place-items: center; cursor: pointer; overflow: hidden; padding: 0; }
.admin-avatar img { width: 100%; height: 100%; object-fit: cover; display: block; }
.avatar-action { border: 1px solid rgba(37, 99, 235, 0.24); background: #eff6ff; color: #1d4ed8; border-radius: 999px; height: 28px; padding: 0 0.75rem; font-size: 0.82rem; font-weight: 620; cursor: pointer; }
.avatar-action:hover { background: #dbeafe; }
.hidden-file-input { display: none; }
.info-content p { font-size: 1.03rem; color: #1f2937; font-weight: 600; }
.info-content p + p { margin-top: 0.45rem; }
.edit-form { display: grid; gap: 0.7rem; }
.edit-form label { display: grid; gap: 0.34rem; }
.edit-form span { color: #4b5563; font-size: 0.9rem; }
.edit-form input { height: 40px; border-radius: 10px; border: 1px solid rgba(148, 163, 184, 0.36); padding: 0 0.75rem; }
.actions { display: flex; gap: 0.6rem; }
.btn { border: none; border-radius: 10px; padding: 0.56rem 0.92rem; color: #fff; cursor: pointer; font-weight: 600; white-space: nowrap; }
.btn-primary { background: #2563eb; }
.btn-warn { background: #f59e0b; }
.btn-muted { background: #64748b; }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.password-modal { width: min(460px, 100%); padding: 1.15rem; display: grid; gap: 0.72rem; background: rgba(255, 255, 255, 0.95); border: 1px solid rgba(148, 163, 184, 0.26); border-radius: 14px; }
.password-modal h3 { font-size: 1.18rem; font-weight: 700; margin: 0; }
.password-modal label { display: grid; gap: 0.34rem; }
.password-modal span { color: #475569; font-size: 0.9rem; }
.password-modal input { height: 40px; border-radius: 10px; border: 1px solid rgba(148, 163, 184, 0.36); padding: 0 0.75rem; background: #fff; }
.password-modal input[readonly] { background: #f8fafc; }
.modal-error { color: #b91c1c; font-size: 0.9rem; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }

@media (max-width: 980px) { .info-card { grid-template-columns: 1fr; } .actions { flex-wrap: wrap; } }
</style>
