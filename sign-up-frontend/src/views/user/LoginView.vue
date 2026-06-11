<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuth } from '../../composables/useAuth'
import { userApi } from '../../utils/api'
import { getIdCardBirthdate, getIdCardError, normalizeIdCard } from '../../utils/idCard'

const route = useRoute()
const router = useRouter()

const { loginWithTestAccount } = useAuth()

const authMode = ref('login')
const role = ref('user')
const errorText = ref('')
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
  nickname: '',
  idCard: '',
  phone: '',
  password: '',
  confirmPassword: '',
})

const roleLabel = computed(() => roleOptions.find((item) => item.id === role.value)?.label || '用户')
const registerIdCard = computed(() => normalizeIdCard(registerForm.value.idCard))
const registerBirthdate = computed(() => getIdCardBirthdate(registerIdCard.value))
const registerGender = computed(() => {
  const card = registerIdCard.value
  if (/^\d{17}[\dX]$/.test(card)) return Number(card.charAt(16)) % 2 === 1 ? '男' : '女'
  if (/^\d{15}$/.test(card)) return Number(card.charAt(14)) % 2 === 1 ? '男' : '女'
  return ''
})

function switchAuthMode(mode) {
  authMode.value = mode
  errorText.value = ''
}

function switchRole(nextRole) {
  role.value = nextRole
  errorText.value = ''
}

function goBack() {
  if (window.history.length > 1) {
    router.back()
    return
  }
  router.push('/')
}

async function handleLogin() {
  errorText.value = ''

  const result = await loginWithTestAccount({
    account: loginForm.value.account,
    password: loginForm.value.password,
    role: role.value,
  })

  if (!result.ok) {
    errorText.value = result.message
    return
  }

  const defaultRedirect = result.user.role === 'user' ? '/' : '/admin'
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : defaultRedirect
  router.push(redirect)
}

async function handleRegister() {
  errorText.value = ''
  
  const { realName, nickname, phone, password, confirmPassword } = registerForm.value
  const idCard = registerIdCard.value

  if (!realName.trim()) {
    errorText.value = '请输入真实姓名'
    return
  }

  const idCardError = getIdCardError(idCard)
  if (idCardError) {
    errorText.value = idCardError
    return
  }
  
  if (!phone) {
    errorText.value = '请输入手机号'
    return
  }
  
  if (!/^1[3-9]\d{9}$/.test(phone)) {
    errorText.value = '请输入正确的手机号格式'
    return
  }
  
  if (!nickname) {
    errorText.value = '请输入昵称'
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
    const res = await userApi.register({ realName: realName.trim(), nickname: nickname.trim(), idCard, phone: phone.trim(), password })
    localStorage.setItem('token', res.data.token)
    localStorage.setItem('user', JSON.stringify(res.data.user))
    
    router.push('/')
  } catch (error) {
    console.error('注册失败:', error)
    errorText.value = error.message || '注册失败，请稍后重试'
  }
}
</script>

<template>
  <main class="login-page">
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级">←</button>
    <div class="ambient ambient-left" aria-hidden="true"></div>
    <div class="ambient ambient-right" aria-hidden="true"></div>

    <section class="shell">
      <aside class="brand-panel glass">
        <p class="brand-kicker">Boyue Sports</p>
        <h1>博樾赛事管理系统</h1>
        <p class="brand-copy">
          当前已开放调试特判账号，便于前端联调。后续接入正式用户体系后将移除该特判。
        </p>

        <div class="test-account">
          <p>报名方测试账号：<strong>test</strong> 或 <strong>18555555555</strong></p>
          <p>编排方测试账号：<strong>organizer</strong> 或 <strong>organizer001</strong></p>
          <p>管理员测试账号：<strong>admin</strong> 或 <strong>admin001</strong></p>
          <p>测试密码：<strong>123456</strong></p>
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
          <p class="auth-note" v-else>创建新账号后可用于赛事报名与管理。</p>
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
            <input v-model="loginForm.account" type="text" placeholder="请输入手机号 / 用户名" autocomplete="username" />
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

          <p class="error-text" v-if="errorText">{{ errorText }}</p>
          <button type="submit" class="primary-btn">{{ roleLabel }}登录</button>
        </form>

        <form v-else class="form" @submit.prevent="handleRegister">
          <label class="field">
            <span>真实姓名</span>
            <input v-model="registerForm.realName" type="text" placeholder="请输入真实姓名" autocomplete="name" />
          </label>

          <label class="field">
            <span>昵称</span>
            <input v-model="registerForm.nickname" type="text" placeholder="请输入昵称" autocomplete="name" />
          </label>

          <label class="field">
            <span>身份证号</span>
            <input v-model="registerForm.idCard" type="text" placeholder="请输入身份证号" autocomplete="off" />
          </label>

          <div class="derived-row" v-if="registerBirthdate && registerGender">
            <span>性别：{{ registerGender }}</span>
            <span>出生日期：{{ registerBirthdate }}</span>
          </div>

          <label class="field">
            <span>手机号</span>
            <input v-model="registerForm.phone" type="tel" placeholder="请输入手机号" autocomplete="tel" />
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
          <button type="submit" class="primary-btn">提交注册</button>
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
  padding: 2rem;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  min-height: 640px;
}

.brand-kicker {
  font-size: 0.78rem;
  color: #9a3412;
  letter-spacing: 0.18em;
  text-transform: uppercase;
  font-weight: 560;
}

.brand-panel h1 {
  margin-top: 1rem;
  font-family: 'SF Pro Display', 'PingFang SC', 'Helvetica Neue', sans-serif;
  font-size: clamp(2rem, 4vw, 2.9rem);
  line-height: 1.2;
  font-weight: 700;
  color: #0f172a;
}

.brand-copy {
  margin-top: 1rem;
  color: #475569;
  line-height: 1.8;
  max-width: 34ch;
}

.test-account {
  margin-top: 1rem;
  border: 1px dashed rgba(255, 106, 0, 0.4);
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.9);
  padding: 0.9rem;
  color: #7c2d12;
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
  grid-template-columns: repeat(2, 1fr);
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

.field input {
  border: 1px solid rgba(255, 106, 0, 0.2);
  background: rgba(255, 255, 255, 0.9);
  border-radius: 14px;
  height: 46px;
  padding: 0 0.8rem;
  outline: none;
}

.field input:focus {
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

@media (max-width: 980px) {
  .shell {
    grid-template-columns: 1fr;
  }

  .brand-panel,
  .auth-panel {
    min-height: auto;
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
