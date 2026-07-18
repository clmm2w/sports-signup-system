<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuth } from '../../composables/useAuth'
import { userApi } from '../../utils/api'
import {
  getRegistrationHomePath,
  getSafePostLoginRedirect,
  isUnitAdminUser,
} from '../../utils/authNavigation'

const route = useRoute()
const router = useRouter()

const { currentUser, loginWithTestAccount, logout } = useAuth()

const authMode = ref('login')
const role = ref('user')
const errorText = ref('')
const successText = ref('')
const roleOptions = [
  { id: 'user', label: '报名方' },
  { id: 'organizer', label: '编排方' },
  { id: 'admin', label: '管理员' },
]

const loginForm = ref({
  account: '',
  password: '',
  remember: true,
})

const registerForm = ref({
  realName: '',
  phone: '',
  password: '',
  confirmPassword: '',
  unitName: '',
  unitType: '学校',
  area: '',
  address: '',
  contactPerson: '',
  contactPhone: '',
})

const roleLabel = computed(() => roleOptions.find((item) => item.id === role.value)?.label || '用户')

function switchAuthMode(mode) {
  authMode.value = mode
  errorText.value = ''
  successText.value = ''
}

function switchRole(nextRole) {
  role.value = nextRole
  errorText.value = ''
  successText.value = ''
}

function goBack() {
  router.replace(getRegistrationHomePath(currentUser.value))
}

async function handleLogin() {
  errorText.value = ''
  successText.value = ''

  const result = await loginWithTestAccount({
    account: loginForm.value.account,
    password: loginForm.value.password,
    role: role.value,
  })

  if (!result.ok) {
    errorText.value = result.message
    return
  }

  const roleError = getWebLoginRoleError(result.user, role.value)
  if (roleError) {
    logout()
    errorText.value = roleError
    return
  }

  const rawRedirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
  const redirect = getSafePostLoginRedirect(rawRedirect, result.user)
  router.replace(redirect)
}

async function handleRegister() {
  errorText.value = ''
  successText.value = ''
  
  const {
    realName,
    phone,
    password,
    confirmPassword,
    unitName,
    unitType,
    area,
    address,
    contactPerson,
    contactPhone,
  } = registerForm.value

  if (!realName.trim()) {
    errorText.value = '请输入负责人姓名'
    return
  }
  
  if (!phone.trim()) {
    errorText.value = '请输入手机号'
    return
  }
  
  if (!/^1[3-9]\d{9}$/.test(phone.trim())) {
    errorText.value = '请输入正确的手机号格式'
    return
  }

  if (!unitName.trim()) {
    errorText.value = '请输入单位名称'
    return
  }

  if (!unitType.trim()) {
    errorText.value = '请选择单位类型'
    return
  }

  if (!area.trim()) {
    errorText.value = '请输入地区'
    return
  }

  if (!address.trim()) {
    errorText.value = '请输入详细地址'
    return
  }

  const finalContactPerson = contactPerson.trim() || realName.trim()
  const finalContactPhone = contactPhone.trim() || phone.trim()

  if (!/^1[3-9]\d{9}$/.test(finalContactPhone)) {
    errorText.value = '请输入正确的联系电话'
    return
  }
  
  if (!password) {
    errorText.value = '请输入密码'
    return
  }
  
  if (password.length < 6) {
    errorText.value = '密码长度不能少于6位'
    return
  }
  
  if (password !== confirmPassword) {
    errorText.value = '两次输入的密码不一致'
    return
  }

  try {
    await userApi.registerUnitApplicant({
      realName: realName.trim(),
      phone: phone.trim(),
      password,
      unitName: unitName.trim(),
      unitType: unitType.trim(),
      area: area.trim(),
      address: address.trim(),
      contactPerson: finalContactPerson,
      contactPhone: finalContactPhone,
    })

    successText.value = '单位账号已创建，单位已自动通过审核，可直接登录报名'
    loginForm.value.account = phone.trim()
    authMode.value = 'login'
  } catch (error) {
    console.error('单位注册申请失败:', error)
    errorText.value = error.message || '单位注册申请失败，请稍后重试'
  }
}

function isWebUnitAdmin(user) {
  return isUnitAdminUser(user)
}

function getWebLoginRoleError(user, selectedRole) {
  const roleMismatchMessage = '账号、密码或登录角色不正确，请核对后重试'
  if (user?.userType === 'athlete') {
    return '运动员账号请在小程序登录'
  }
  if (selectedRole === 'user') {
    if (isWebUnitAdmin(user)) return ''
    if (user?.userType === 'unit_applicant') return ''
    return roleMismatchMessage
  }
  if (selectedRole === 'organizer' && user?.role !== 'organizer') {
    return roleMismatchMessage
  }
  if (selectedRole === 'admin' && user?.role !== 'admin') {
    return roleMismatchMessage
  }
  if (!['admin', 'organizer'].includes(user?.role) && !isWebUnitAdmin(user)) {
    return roleMismatchMessage
  }
  return ''
}

</script>

<template>
  <main class="login-page">
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级">←</button>
    <div class="ambient ambient-left" aria-hidden="true"></div>
    <div class="ambient ambient-right" aria-hidden="true"></div>

    <section class="shell">
      <aside class="brand-panel glass">
        <div class="brand-content">
          <p class="brand-kicker">Boyue Sports</p>
          <h1>博樾赛事管理系统</h1>
          <span class="brand-line" aria-hidden="true"></span>
        </div>
      </aside>

      <section class="auth-panel glass">
        <div class="auth-head">
          <div class="mode-switch">
            <button
              type="button"
              class="mode-btn"
              :class="{ active: authMode === 'login' }"
              @click="switchAuthMode('login')"
            >
              登录
            </button>
            <button
              type="button"
              class="mode-btn"
              :class="{ active: authMode === 'register' }"
              @click="switchAuthMode('register')"
            >
              注册账号
            </button>
          </div>

          <p class="auth-note" v-if="authMode === 'login'">当前：{{ roleLabel }}登录</p>
          <p class="auth-note" v-else>注册单位账号后，系统会自动创建单位并通过审核。</p>
        </div>

        <form v-if="authMode === 'login'" class="form" @submit.prevent="handleLogin">
          <div class="role-switch" role="tablist" aria-label="登录角色">
            <button
              v-for="item in roleOptions"
              :key="item.id"
              type="button"
              class="role-btn"
              :class="{ active: role === item.id }"
              @click="switchRole(item.id)"
            >
              {{ item.label }}登录
            </button>
          </div>

          <label class="field">
            <span>账号</span>
            <input v-model="loginForm.account" type="text" placeholder="请输入身份证号 / 手机号 / 用户名" autocomplete="username" />
          </label>

          <label class="field">
            <span>密码</span>
            <input
              v-model="loginForm.password"
              type="password"
              placeholder="请输入登录密码"
              autocomplete="current-password"
            />
          </label>

          <div class="form-row">
            <label class="check">
              <input v-model="loginForm.remember" type="checkbox" />
              <span>记住我</span>
            </label>
            <span class="help-text">忘记密码请联系管理员或单位管理员重置</span>
          </div>

          <p class="success-text" v-if="successText">{{ successText }}</p>
          <p class="error-text" v-if="errorText">{{ errorText }}</p>
          <button type="submit" class="primary-btn">{{ roleLabel }}登录</button>
        </form>

        <form v-else class="form" @submit.prevent="handleRegister">
          <label class="field">
            <span>负责人姓名</span>
            <input v-model="registerForm.realName" type="text" placeholder="请输入负责人姓名" autocomplete="name" />
          </label>

          <label class="field">
            <span>手机号</span>
            <input v-model="registerForm.phone" type="tel" placeholder="请输入负责人手机号" autocomplete="tel" />
          </label>

          <label class="field">
            <span>单位名称</span>
            <input v-model="registerForm.unitName" type="text" placeholder="请输入单位名称" autocomplete="organization" />
          </label>

          <label class="field">
            <span>单位类型</span>
            <select v-model="registerForm.unitType">
              <option value="学校">学校</option>
              <option value="俱乐部">俱乐部</option>
              <option value="机构">机构</option>
              <option value="其他">其他</option>
            </select>
          </label>

          <label class="field">
            <span>地区</span>
            <input v-model="registerForm.area" type="text" placeholder="请输入地区" autocomplete="address-level2" />
          </label>

          <label class="field">
            <span>详细地址</span>
            <input v-model="registerForm.address" type="text" placeholder="请输入详细地址" autocomplete="street-address" />
          </label>

          <label class="field">
            <span>联系人</span>
            <input v-model="registerForm.contactPerson" type="text" placeholder="默认使用负责人姓名" autocomplete="name" />
          </label>

          <label class="field">
            <span>联系电话</span>
            <input v-model="registerForm.contactPhone" type="tel" placeholder="默认使用负责人手机号" autocomplete="tel" />
          </label>

          <label class="field">
            <span>密码</span>
            <input
              v-model="registerForm.password"
              type="password"
              placeholder="请输入6位及以上密码"
              autocomplete="new-password"
            />
          </label>

          <label class="field">
            <span>确认密码</span>
            <input
              v-model="registerForm.confirmPassword"
              type="password"
              placeholder="请再次输入密码"
              autocomplete="new-password"
            />
          </label>

          <p class="error-text" v-if="errorText">{{ errorText }}</p>
          <button type="submit" class="primary-btn">注册并创建单位</button>
        </form>
      </section>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  --accent-red: #ff3b30;
  --accent-orange: #ff6a00;
  position: relative;
  min-height: 100vh;
  overflow: hidden;
  background: linear-gradient(180deg, #f8f7f6 0%, #efeeec 100%);
  padding: 2rem 1rem;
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
  line-height: 1;
  display: grid;
  place-items: center;
  padding: 0;
  cursor: pointer;
}

.back-up:hover {
  background: rgba(255, 106, 0, 0.12);
}

.ambient {
  position: absolute;
  border-radius: 999px;
  filter: blur(56px);
  opacity: 0.55;
  z-index: 0;
}

.ambient-left {
  width: 380px;
  height: 380px;
  top: -120px;
  left: -120px;
  background: rgba(255, 106, 0, 0.38);
}

.ambient-right {
  width: 460px;
  height: 460px;
  right: -160px;
  bottom: -180px;
  background: rgba(255, 59, 48, 0.25);
}

.shell {
  position: relative;
  z-index: 1;
  width: min(1100px, 100%);
  margin: 0 auto;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1rem;
}

.shell::before {
  content: '';
  position: absolute;
  left: 4%;
  top: -18px;
  width: 92%;
  height: 2px;
  background: linear-gradient(90deg, transparent 0%, rgba(255, 106, 0, 0.74) 30%, rgba(255, 59, 48, 0.82) 70%, transparent 100%);
  transform: skewX(-20deg);
}

.glass {
  background: rgba(255, 255, 255, 0.74);
  border: 1px solid rgba(255, 106, 0, 0.16);
  box-shadow: 0 16px 40px rgba(15, 23, 42, 0.08);
  backdrop-filter: blur(10px);
  border-radius: 24px;
  transition: transform 0.22s ease, box-shadow 0.22s ease, border-color 0.22s ease;
}

.glass:hover {
  transform: translateY(-2px);
  border-color: rgba(255, 106, 0, 0.3);
  box-shadow: 0 20px 44px rgba(255, 106, 0, 0.14);
}

.brand-panel {
  position: relative;
  overflow: hidden;
  padding: 2rem;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 640px;
  text-align: center;
}

.brand-panel::before {
  content: '';
  position: absolute;
  inset: 1.2rem;
  border: 1px solid rgba(255, 106, 0, 0.08);
  border-radius: 18px;
  pointer-events: none;
}

.brand-content {
  position: relative;
  display: grid;
  justify-items: center;
  gap: 1.05rem;
  transform: translateY(-0.5rem);
}

.brand-kicker {
  margin: 0;
  font-size: 0.78rem;
  color: #9a3412;
  letter-spacing: 0.18em;
  text-transform: uppercase;
  font-weight: 560;
}

.brand-panel h1 {
  margin: 0;
  font-family: 'SF Pro Display', 'PingFang SC', 'Helvetica Neue', sans-serif;
  font-size: clamp(2.35rem, 4vw, 3.4rem);
  line-height: 1.12;
  font-weight: 700;
  color: #0f172a;
}

.brand-line {
  width: 120px;
  height: 3px;
  border-radius: 999px;
  background: linear-gradient(90deg, transparent, rgba(255, 106, 0, 0.9), rgba(255, 59, 48, 0.78), transparent);
}

.auth-panel {
  padding: 2rem;
  min-height: 640px;
}

.auth-head {
  display: grid;
  gap: 0.9rem;
  margin-bottom: 1.2rem;
}

.mode-switch {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 0.5rem;
  background: rgba(255, 243, 237, 0.95);
  border-radius: 999px;
  padding: 0.35rem;
}

.mode-btn {
  border: none;
  background: transparent;
  color: #7c2d12;
  border-radius: 999px;
  padding: 0.55rem 0.8rem;
  font-size: 0.93rem;
  cursor: pointer;
  transition: all 0.2s ease;
}

.mode-btn.active {
  background: #ffffff;
  color: #9a3412;
  box-shadow: 0 6px 16px rgba(255, 106, 0, 0.18);
  font-weight: 580;
}

.auth-note {
  color: #64748b;
  font-size: 0.92rem;
}

.form {
  display: grid;
  gap: 0.95rem;
}

.role-switch {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 0.5rem;
  margin-bottom: 0.2rem;
}

.role-btn {
  border: 1px solid rgba(255, 106, 0, 0.2);
  background: rgba(255, 255, 255, 0.78);
  border-radius: 12px;
  color: #7c2d12;
  padding: 0.65rem 0.75rem;
  cursor: pointer;
}

.role-btn.active {
  border-color: rgba(255, 59, 48, 0.45);
  color: #9f1239;
  background: rgba(255, 237, 233, 0.72);
}

.field {
  display: grid;
  gap: 0.45rem;
}

.field span {
  color: #334155;
  font-size: 0.9rem;
}

.field input,
.field select {
  border: 1px solid rgba(255, 106, 0, 0.2);
  background: rgba(255, 255, 255, 0.9);
  border-radius: 14px;
  height: 46px;
  padding: 0 0.8rem;
  outline: none;
}

.field input:focus,
.field select:focus {
  border-color: rgba(255, 106, 0, 0.6);
  box-shadow: 0 0 0 3px rgba(255, 106, 0, 0.14);
}

.form-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
}

.check {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  color: #475569;
  font-size: 0.88rem;
}

.text-btn {
  border: none;
  background: transparent;
  color: #c2410c;
  cursor: pointer;
}

.help-text {
  color: #9a3412;
  font-size: 0.84rem;
  text-align: right;
}

.derived-row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.65rem;
  color: #475569;
  font-size: 0.88rem;
}

.primary-btn {
  margin-top: 0.3rem;
  border: none;
  border-radius: 14px;
  height: 46px;
  color: #ffffff;
  background: linear-gradient(145deg, var(--accent-red), var(--accent-orange));
  font-size: 0.95rem;
  font-weight: 600;
  cursor: pointer;
}

.error-text {
  color: #b91c1c;
  font-size: 0.88rem;
}

.success-text {
  color: #15803d;
  font-size: 0.88rem;
}

@media (max-width: 520px) {
  .role-switch {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 980px) {
  .shell {
    grid-template-columns: 1fr;
  }

  .brand-panel,
  .auth-panel {
    min-height: auto;
  }

  .brand-panel {
    min-height: 240px;
  }
}

@media (max-width: 640px) {
  .login-page {
    padding: 1rem 0.7rem;
  }

  .brand-panel,
  .auth-panel {
    padding: 1.25rem;
    border-radius: 18px;
  }
}
</style>
