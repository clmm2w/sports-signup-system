import { computed, ref } from 'vue'
import { userApi, unitApi } from '../utils/api'

const STORAGE_KEY = 'boyue_auth_user'

function normalizeRegionText(value) {
  const text = String(value || '').trim()
  return /^.+.+/.test(text) ? text : ''
}

function sanitizeUser(user) {
  if (!user || typeof user !== 'object') return null

  const normalized = { ...user }

  if (normalized.unit && typeof normalized.unit === 'object') {
    normalized.unit = {
      ...normalized.unit,
      area: normalizeRegionText(normalized.unit.area),
    }
  }

  return normalized
}

function loadUser() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    return sanitizeUser(JSON.parse(raw))
  } catch {
    return null
  }
}

function saveUser(user) {
  if (!user) {
    localStorage.removeItem(STORAGE_KEY)
    return
  }
  localStorage.setItem(STORAGE_KEY, JSON.stringify(user))
}

const currentUser = ref(loadUser())

const isAuthenticated = computed(() => !!currentUser.value)

async function loginWithTestAccount({ account, password, role }) {
  try {
    const response = await userApi.login({ username: account, password })
    const { user, unit, token } = response.data
    // 将token存储到localStorage
    if (token) {
      localStorage.setItem('token', token)
    }
    // 将unit信息添加到user对象中
    currentUser.value = {
      ...user,
      unit
    }
    saveUser(currentUser.value)
    return { ok: true, user: currentUser.value }
  } catch (error) {
    return { ok: false, message: error.message || '登录失败' }
  }
}

function logout() {
  currentUser.value = null
  saveUser(null)
  localStorage.removeItem('token')
}

async function updateProfile(payload) {
  if (!currentUser.value) return { ok: false, message: '用户未登录' }

  try {
    const response = await userApi.update({
      id: currentUser.value.id,
      username: currentUser.value.username,
      password: currentUser.value.password,
      nickname: payload.nickname,
      phone: payload.phone,
      role: currentUser.value.role,
      unitId: currentUser.value.unitId
    })

    currentUser.value = {
      ...currentUser.value,
      ...payload,
    }
    saveUser(currentUser.value)

    return { ok: true, message: '个人信息已更新' }
  } catch (error) {
    console.error('更新个人信息失败:', error)
    return { ok: false, message: error.message || '更新个人信息失败' }
  }
}

async function updateUnit(payload) {
  if (!currentUser.value) return { ok: false, message: '用户未登录' }

  try {
    const unitData = {
      id: currentUser.value.unit?.id,
      name: payload.name,
      type: payload.type,
      contactPerson: payload.contactPerson,
      contactPhone: payload.contactPhone,
      area: payload.area,
      address: payload.address
    }
    const response = await unitApi.update(unitData)

    currentUser.value = {
      ...currentUser.value,
      unit: {
        ...(currentUser.value.unit || {}),
        ...payload,
      },
    }
    saveUser(currentUser.value)

    return { ok: true, message: '单位信息已更新' }
  } catch (error) {
    console.error('更新单位信息失败:', error)
    return { ok: false, message: error.message || '更新单位信息失败' }
  }
}

async function unbindUnit() {
  if (!currentUser.value) return { ok: false, message: '用户未登录' }

  try {
    await userApi.update({
      id: currentUser.value.id,
      username: currentUser.value.username,
      password: currentUser.value.password,
      nickname: currentUser.value.nickname,
      phone: currentUser.value.phone,
      role: currentUser.value.role,
      unitId: null
    })

    currentUser.value = {
      ...currentUser.value,
      unit: null,
      unitId: null
    }
    saveUser(currentUser.value)

    return { ok: true, message: '单位绑定已取消' }
  } catch (error) {
    console.error('取消绑定单位失败:', error)
    return { ok: false, message: error.message || '取消绑定单位失败' }
  }
}

async function changePassword({ oldPassword, newPassword }) {
  if (!currentUser.value) {
    return { ok: false, message: '用户未登录' }
  }

  const currentPassword = currentUser.value.password || '123456'

  if (oldPassword !== currentPassword) {
    return { ok: false, message: '旧密码不正确' }
  }

  try {
    await userApi.update({
      id: currentUser.value.id,
      username: currentUser.value.username,
      password: newPassword,
      nickname: currentUser.value.nickname,
      phone: currentUser.value.phone,
      role: currentUser.value.role,
      unitId: currentUser.value.unitId
    })

    currentUser.value = {
      ...currentUser.value,
      password: newPassword,
    }
    saveUser(currentUser.value)

    return { ok: true, message: '密码修改成功' }
  } catch (error) {
    console.error('修改密码失败:', error)
    return { ok: false, message: error.message || '修改密码失败' }
  }
}

export function useAuth() {
  return {
    currentUser,
    isAuthenticated,
    loginWithTestAccount,
    logout,
    updateProfile,
    updateUnit,
    unbindUnit,
    changePassword,
  }
}