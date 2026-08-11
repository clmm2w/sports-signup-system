<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, BadgeCheck, Building2, CalendarCheck2, ShieldCheck } from '@lucide/vue'
import { useAuth } from '../../composables/useAuth'
import { userApi } from '../../utils/api'
import BrandMark from '../../components/ui/BrandMark.vue'
import RegionPicker from '../../components/RegionPicker.vue'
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
  smsCode: '',
  password: '',
  confirmPassword: '',
  unitName: '',
  unitType: '学校',
  area: '',
  address: '',
  contactPerson: '',
  contactPhone: '',
})

const resetForm = ref({
  phone: '',
  smsCode: '',
  newPassword: '',
  confirmPassword: '',
})

const registerCountdown = ref(0)
const resetCountdown = ref(0)
let registerCountdownTimer = null
let resetCountdownTimer = null

const roleLabel = computed(() => roleOptions.find((item) => item.id === role.value)?.label || '用户')

function switchAuthMode(mode) {
  authMode.value = mode
  errorText.value = ''
  successText.value = ''
}

function getCountdown(purpose) {
  return purpose === 'register' ? registerCountdown.value : resetCountdown.value
}

function setCountdown(purpose, value) {
  if (purpose === 'register') {
    registerCountdown.value = value
  } else {
    resetCountdown.value = value
  }
}

function clearCountdownTimer(purpose) {
  const timer = purpose === 'register' ? registerCountdownTimer : resetCountdownTimer
  if (timer) {
    window.clearInterval(timer)
  }
  if (purpose === 'register') {
    registerCountdownTimer = null
  } else {
    resetCountdownTimer = null
  }
}

function startCountdown(purpose) {
  clearCountdownTimer(purpose)
  setCountdown(purpose, 60)
  const timer = window.setInterval(() => {
    const nextValue = getCountdown(purpose) - 1
    setCountdown(purpose, Math.max(0, nextValue))
    if (nextValue <= 0) {
      clearCountdownTimer(purpose)
    }
  }, 1000)
  if (purpose === 'register') {
    registerCountdownTimer = timer
  } else {
    resetCountdownTimer = timer
  }
}

async function requestSmsCode(purpose, rawPhone) {
  errorText.value = ''
  successText.value = ''
  const phone = rawPhone.trim()
  if (!/^1[3-9]\d{9}$/.test(phone)) {
    errorText.value = '请输入正确的手机号格式'
    return
  }
  if (getCountdown(purpose) > 0) return

  startCountdown(purpose)
  try {
    await userApi.sendSmsCode({ phone, purpose })
    successText.value = '验证码已发送，请注意查收短信'
  } catch (error) {
    errorText.value = error.message || '验证码发送失败，请稍后重试'
  }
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
    smsCode,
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

  if (!/^\d{6}$/.test(smsCode.trim())) {
    errorText.value = '请输入6位短信验证码'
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
    errorText.value = '请选择地区'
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
      smsCode: smsCode.trim(),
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

async function handleResetPassword() {
  errorText.value = ''
  successText.value = ''
  const { phone, smsCode, newPassword, confirmPassword } = resetForm.value

  if (!/^1[3-9]\d{9}$/.test(phone.trim())) {
    errorText.value = '请输入正确的手机号格式'
    return
  }
  if (!/^\d{6}$/.test(smsCode.trim())) {
    errorText.value = '请输入6位短信验证码'
    return
  }
  if (!newPassword) {
    errorText.value = '请输入新密码'
    return
  }
  if (newPassword.length < 6) {
    errorText.value = '密码长度不能少于6位'
    return
  }
  if (newPassword !== confirmPassword) {
    errorText.value = '两次输入的密码不一致'
    return
  }

  try {
    await userApi.resetPasswordBySms({
      phone: phone.trim(),
      smsCode: smsCode.trim(),
      newPassword,
    })
    loginForm.value.account = phone.trim()
    loginForm.value.password = ''
    authMode.value = 'login'
    successText.value = '密码重置成功，请使用新密码登录'
  } catch (error) {
    errorText.value = error.message || '密码重置失败，请稍后重试'
  }
}

onBeforeUnmount(() => {
  clearCountdownTimer('register')
  clearCountdownTimer('reset_password')
})

function isWebUnitAdmin(user) {
  return isUnitAdminUser(user)
}

function getWebLoginRoleError(user, selectedRole) {
  const roleMismatchMessage = '账号、密码或登录角色不正确，请核对后重试'
  if (selectedRole === 'user') {
    if (isWebUnitAdmin(user)) return ''
    if (user?.userType === 'unit_applicant') return ''
    if (user?.userType === 'athlete') return ''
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
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级"><ArrowLeft :size="20" /></button>
    <div class="ambient ambient-left" aria-hidden="true"></div>
    <div class="ambient ambient-right" aria-hidden="true"></div>

    <section class="shell">
      <aside class="brand-panel glass">
        <div class="brand-content">
          <BrandMark />
          <p class="brand-kicker">EVENT ACCESS · 赛事通行证</p>
          <h1>报名信息清楚，<br>上场更从容。</h1>
          <p class="brand-description">一个账号完成单位管理、赛事报名与审核跟进。</p>
          <div class="credential-preview" aria-hidden="true">
            <div class="credential-edge"></div>
            <div class="credential-copy">
              <span>BOYUE / ACCESS</span>
              <strong>参赛单位通行证</strong>
              <small>REGISTRATION VERIFIED</small>
            </div>
            <BadgeCheck :size="34" />
          </div>
          <ul class="brand-benefits">
            <li><Building2 :size="18" /><span>统一维护单位与运动员</span></li>
            <li><CalendarCheck2 :size="18" /><span>集中跟进赛事报名状态</span></li>
            <li><ShieldCheck :size="18" /><span>清晰区分报名与审核结果</span></li>
          </ul>
        </div>
      </aside>

      <section class="auth-panel glass">
        <div class="auth-head">
          <div class="mode-switch" role="tablist" aria-label="账号操作">
            <button
              type="button"
              class="mode-btn"
              role="tab"
              :aria-selected="authMode === 'login' || authMode === 'reset'"
              :class="{ active: authMode === 'login' || authMode === 'reset' }"
              @click="switchAuthMode('login')"
            >
              登录
            </button>
            <button
              type="button"
              class="mode-btn"
              role="tab"
              :aria-selected="authMode === 'register'"
              :class="{ active: authMode === 'register' }"
              @click="switchAuthMode('register')"
            >
              注册账号
            </button>
          </div>

          <p class="auth-note" v-if="authMode === 'login'">当前：{{ roleLabel }}登录</p>
          <p class="auth-note" v-else-if="authMode === 'register'">注册单位账号后，系统会自动创建单位并通过审核。</p>
          <p class="auth-note" v-else>通过手机号验证后设置新的登录密码。</p>
        </div>

        <form v-if="authMode === 'login'" class="form" @submit.prevent="handleLogin">
          <div class="role-switch" role="tablist" aria-label="登录角色">
            <button
              v-for="item in roleOptions"
              :key="item.id"
              type="button"
              class="role-btn"
              role="tab"
              :aria-selected="role === item.id"
              :class="{ active: role === item.id }"
              @click="switchRole(item.id)"
            >
              {{ item.label }}登录
            </button>
          </div>

          <label class="field">
            <span>账号</span>
            <input v-model="loginForm.account" type="text" placeholder="请输入证件号 / 手机号 / 用户名" autocomplete="username" />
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
            <button type="button" class="text-btn" @click="switchAuthMode('reset')">忘记密码？</button>
          </div>

          <p class="success-text" v-if="successText">{{ successText }}</p>
          <p class="error-text" v-if="errorText">{{ errorText }}</p>
          <button type="submit" class="primary-btn">{{ roleLabel }}登录</button>
        </form>

        <form v-else-if="authMode === 'register'" class="form" @submit.prevent="handleRegister">
          <label class="field">
            <span>负责人姓名</span>
            <input v-model="registerForm.realName" type="text" placeholder="请输入负责人姓名" autocomplete="name" />
          </label>

          <div class="sms-row">
            <label class="field">
              <span>手机号</span>
              <input v-model="registerForm.phone" type="tel" placeholder="请输入负责人手机号" autocomplete="tel" inputmode="numeric" />
            </label>
            <button
              type="button"
              class="sms-btn"
              :disabled="registerCountdown > 0"
              :aria-disabled="registerCountdown > 0"
              @click="requestSmsCode('register', registerForm.phone)"
            >
              {{ registerCountdown > 0 ? `${registerCountdown} 秒后重新获取` : '获取验证码' }}
            </button>
          </div>

          <label class="field">
            <span>短信验证码</span>
            <input v-model="registerForm.smsCode" type="text" placeholder="请输入6位验证码" inputmode="numeric" maxlength="6" autocomplete="one-time-code" />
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
            <RegionPicker v-model="registerForm.area" placeholder="请选择地区" />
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

        <form v-else class="form" @submit.prevent="handleResetPassword">
          <div class="sms-row">
            <label class="field">
              <span>手机号</span>
              <input v-model="resetForm.phone" type="tel" placeholder="请输入注册手机号" autocomplete="tel" inputmode="numeric" />
            </label>
            <button
              type="button"
              class="sms-btn"
              :disabled="resetCountdown > 0"
              :aria-disabled="resetCountdown > 0"
              @click="requestSmsCode('reset_password', resetForm.phone)"
            >
              {{ resetCountdown > 0 ? `${resetCountdown} 秒后重新获取` : '获取验证码' }}
            </button>
          </div>

          <label class="field">
            <span>短信验证码</span>
            <input v-model="resetForm.smsCode" type="text" placeholder="请输入6位验证码" inputmode="numeric" maxlength="6" autocomplete="one-time-code" />
          </label>

          <label class="field">
            <span>新密码</span>
            <input v-model="resetForm.newPassword" type="password" placeholder="请输入6位及以上新密码" autocomplete="new-password" />
          </label>

          <label class="field">
            <span>确认新密码</span>
            <input v-model="resetForm.confirmPassword" type="password" placeholder="请再次输入新密码" autocomplete="new-password" />
          </label>

          <p class="error-text" v-if="errorText">{{ errorText }}</p>
          <button type="submit" class="primary-btn">重置密码</button>
          <button type="button" class="text-btn back-login-btn" @click="switchAuthMode('login')">返回登录</button>
        </form>
      </section>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  --accent-red: #ff3b30;
  --accent-orange: #2166f3;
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
  border: 1px solid rgba(33, 102, 243, 0.38);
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
  background: rgba(33, 102, 243, 0.12);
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
  background: rgba(33, 102, 243, 0.38);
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
  background: linear-gradient(90deg, transparent 0%, rgba(33, 102, 243, 0.74) 30%, rgba(255, 59, 48, 0.82) 70%, transparent 100%);
  transform: skewX(-20deg);
}

.glass {
  background: rgba(255, 255, 255, 0.74);
  border: 1px solid rgba(33, 102, 243, 0.16);
  box-shadow: 0 16px 40px rgba(15, 23, 42, 0.08);
  backdrop-filter: blur(10px);
  border-radius: 24px;
  transition: transform 0.22s ease, box-shadow 0.22s ease, border-color 0.22s ease;
}

@media (hover: hover) and (pointer: fine) {
  .glass:hover {
    transform: translateY(-2px);
    border-color: rgba(33, 102, 243, 0.3);
    box-shadow: 0 20px 44px rgba(33, 102, 243, 0.14);
  }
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
  border: 1px solid rgba(33, 102, 243, 0.08);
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
  background: linear-gradient(90deg, transparent, rgba(33, 102, 243, 0.9), rgba(255, 59, 48, 0.78), transparent);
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
  transition: background-color var(--duration-fast) ease, color var(--duration-fast) ease, box-shadow var(--duration-fast) ease;
}

.mode-btn.active {
  background: #ffffff;
  color: #9a3412;
  box-shadow: 0 6px 16px rgba(33, 102, 243, 0.18);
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
  border: 1px solid rgba(33, 102, 243, 0.2);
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
  border: 1px solid rgba(33, 102, 243, 0.2);
  background: rgba(255, 255, 255, 0.9);
  border-radius: 14px;
  height: 46px;
  padding: 0 0.8rem;
  outline: none;
}

.field input:focus,
.field select:focus {
  border-color: rgba(33, 102, 243, 0.6);
  box-shadow: 0 0 0 3px rgba(33, 102, 243, 0.14);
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

<style scoped>
/* Arena pass redesign. This second block deliberately supersedes the legacy
   orange glass treatment while preserving all authentication behavior. */
.login-page {
  --accent-red: var(--coral);
  --accent-orange: var(--brand);
  min-height: 100vh;
  overflow: auto;
  padding: clamp(1rem, 4vw, 3rem);
  display: grid;
  place-items: center;
  background:
    radial-gradient(circle at 12% 8%, rgba(33,102,243,.12), transparent 28%),
    radial-gradient(circle at 92% 90%, rgba(184,242,56,.14), transparent 24%),
    linear-gradient(90deg, rgba(33,102,243,.035) 1px, transparent 1px),
    linear-gradient(rgba(33,102,243,.035) 1px, transparent 1px),
    var(--canvas);
  background-size: auto, auto, 40px 40px, 40px 40px, auto;
}

.back-up {
  top: 1rem;
  left: 1rem;
  width: 44px;
  height: 44px;
  border: 1px solid var(--line);
  background: rgba(255,255,255,.88);
  color: var(--ink);
  box-shadow: var(--shadow-card);
  backdrop-filter: blur(16px);
  transition: transform var(--duration-press) var(--ease-out), background var(--duration-fast) ease;
}

.back-up:hover { background: #fff; }
.ambient { display: none; }

.shell {
  width: min(1080px, 100%);
  min-height: min(720px, calc(100vh - 4rem));
  margin: 0 auto;
  grid-template-columns: minmax(0,.92fr) minmax(420px,1.08fr);
  gap: 0;
  border: 1px solid var(--line);
  border-radius: 28px;
  background: #fff;
  box-shadow: 0 28px 90px rgba(16,24,40,.13);
  overflow: hidden;
}

.shell::before { display: none; }
.glass { border: 0; border-radius: 0; background: #fff; box-shadow: none; backdrop-filter: none; transform: none !important; }
.brand-panel { position: relative; min-height: 100%; padding: clamp(1.6rem,4vw,3.25rem); display: flex; align-items: center; overflow: hidden; background: #101828; color: #fff; }
.brand-panel::before { content: ''; position: absolute; width: 310px; height: 310px; top: -120px; right: -110px; border: 72px solid rgba(33,102,243,.36); border-radius: 50%; }
.brand-panel::after { content: ''; position: absolute; right: -40px; bottom: 54px; width: 180px; height: 16px; border-radius: 99px; background: var(--finish); transform: rotate(-16deg); }
.brand-content { position: relative; z-index: 1; width: 100%; text-align: left; }
.brand-content :deep(.brand-mark) { color: #fff; }.brand-content :deep(.brand-copy small) { color: rgba(255,255,255,.58); }
.brand-kicker { margin: 3.4rem 0 0; color: #9bc2ff; font: 760 .68rem/1 var(--font-data); letter-spacing: .12em; text-transform: uppercase; }
.brand-content h1 { margin: 1rem 0 0; color: #fff; font-size: clamp(2rem,4vw,3.35rem); line-height: 1.06; letter-spacing: -.055em; }
.brand-description { max-width: 380px; margin: 1.15rem 0 0; color: rgba(255,255,255,.66); font-size: .95rem; line-height: 1.7; }
.brand-line { display: none; }
.credential-preview { position: relative; margin-top: 2rem; min-height: 112px; border: 1px solid rgba(255,255,255,.17); border-radius: 16px; padding: 1rem 1rem 1rem 1.65rem; display: flex; align-items: center; gap: 1rem; background: rgba(255,255,255,.08); box-shadow: inset 0 1px rgba(255,255,255,.1); }.credential-edge { position: absolute; left: 0; top: 0; bottom: 0; width: 7px; background: linear-gradient(var(--brand) 0 55%,var(--finish) 55% 78%,var(--coral) 78%); }.credential-copy { min-width: 0; flex: 1; display: grid; gap: .28rem; }.credential-copy span,.credential-copy small { color: rgba(255,255,255,.58); font: 700 .58rem/1 var(--font-data); letter-spacing: .1em; }.credential-copy strong { font-size: 1rem; }.credential-preview > svg { color: var(--finish); }
.brand-benefits { margin: 1.65rem 0 0; padding: 0; display: grid; gap: .72rem; list-style: none; }.brand-benefits li { display: flex; align-items: center; gap: .65rem; color: rgba(255,255,255,.72); font-size: .82rem; }.brand-benefits svg { color: #9bc2ff; }

.auth-panel { min-height: 100%; padding: clamp(1.4rem,4vw,3rem); background: #fff; }
.auth-head { margin-bottom: 1.3rem; }
.mode-switch { min-height: 50px; border: 1px solid var(--line-soft); border-radius: 14px; padding: 4px; background: var(--surface-soft); }
.mode-btn { min-height: 40px; border-radius: 11px; color: var(--text-muted); font-weight: 680; }
.mode-btn.active { background: #fff; color: var(--ink); box-shadow: 0 3px 12px rgba(16,24,40,.08); }
.auth-note { color: var(--text-muted); }
.role-switch { gap: .45rem; padding: 4px; border: 1px solid var(--line-soft); border-radius: 14px; background: #f7f8fa; }
.role-btn { min-height: 42px; border: 0; border-radius: 10px; background: transparent; color: var(--text-muted); font-size: .85rem; font-weight: 680; }
.role-btn.active { border: 1px solid #bcd0f4; background: var(--brand-soft); color: var(--brand); box-shadow: none; }
.field { gap: .42rem; }.field > span { color: var(--text-secondary); font-size: .8rem; font-weight: 680; }
.field input,.field select { min-height: 48px; border: 1px solid #cbd2dc; border-radius: 12px; padding: 0 .85rem; background: #fff; color: var(--ink); transition: border-color 160ms ease, box-shadow 160ms ease; }.field input:focus,.field select:focus { border-color: var(--brand); box-shadow: 0 0 0 4px var(--focus-ring); outline: none; }
.sms-row { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: end; gap: .55rem; }
.sms-btn { min-height: 48px; border: 1px solid #bcd0f4; border-radius: 12px; padding: 0 .85rem; background: var(--brand-soft); color: var(--brand); font-size: .82rem; font-weight: 720; white-space: nowrap; cursor: pointer; transition: background var(--duration-fast) ease, color var(--duration-fast) ease, opacity var(--duration-fast) ease; }
.sms-btn:hover:not(:disabled) { background: var(--brand); color: #fff; }
.sms-btn:disabled { border-color: #d1d5db; background: #d1d5db; color: #6b7280; cursor: not-allowed; opacity: 1; }
.back-login-btn { justify-self: center; padding: .15rem .5rem; }
.form-row { align-items: flex-start; }.check { color: var(--text-secondary); }.check input { accent-color: var(--brand); }.help-text { max-width: 260px; color: var(--text-muted); line-height: 1.45; text-align: right; }
.primary-btn { min-height: 50px; border: 0; border-radius: 12px; background: var(--brand); color: #fff; font-weight: 740; box-shadow: 0 9px 22px rgba(33,102,243,.22); transition: transform var(--duration-press) var(--ease-out), background var(--duration-fast) ease, box-shadow var(--duration-fast) ease; }.primary-btn:hover { background: var(--brand-strong); box-shadow: 0 12px 28px rgba(33,102,243,.28); }.primary-btn:active { transform: scale(.97); }
.error-text,.success-text { border-radius: 10px; padding: .7rem .8rem; font-size: .82rem; }.error-text { color: #9f2924; background: #fff1f0; }.success-text { color: #176b3a; background: #effbea; }

@media (max-width: 860px) { .shell { min-height: auto; grid-template-columns: 1fr; }.brand-panel { min-height: auto; padding: 1.4rem; }.brand-panel::after,.brand-benefits,.credential-preview,.brand-description { display: none; }.brand-kicker { margin-top: 2rem; }.brand-content h1 { margin-top: .65rem; font-size: 2rem; }.auth-panel { padding: 1.35rem; } }
@media (max-width: 540px) { .login-page { display: block; padding: 4.5rem .5rem .75rem; }.shell { border-radius: 20px; }.brand-panel { padding: 1rem; }.brand-kicker { margin-top: 1.2rem; }.brand-content h1 { font-size: 1.65rem; }.role-switch { grid-template-columns: repeat(3,1fr); }.role-btn { padding-inline: .3rem; font-size: .76rem; }.form-row { gap: .65rem; flex-direction: column; }.help-text { max-width: none; text-align: left; }.sms-row { grid-template-columns: 1fr; }.sms-btn { width: 100%; }.auth-panel { padding: 1rem; } }
@media (prefers-reduced-motion: reduce) { .glass { transition: border-color var(--duration-fast) ease, box-shadow var(--duration-fast) ease; }.glass:hover { transform: none; }.back-up,.primary-btn { transition: none; } }
</style>
