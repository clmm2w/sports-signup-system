import { computed, ref } from 'vue'
import { userApi, unitApi, unitBindingApi } from '../utils/api'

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
  localStorage.setItem(STORAGE_KEY, JSON.stringify(sanitizeUser(user)))
}

const currentUser = ref(loadUser())

const isAuthenticated = computed(() => !!currentUser.value)

function buildAuthenticatedUser(user, unit) {
  return sanitizeUser({
    ...user,
    unit: unit || null
  })
}

async function loginWithTestAccount({ account, password, role }) {
  try {
    const response = await userApi.login({ username: account, password })
    const { user, unit, token } = response.data
    if (token) {
      localStorage.setItem('token', token)
    }
    currentUser.value = buildAuthenticatedUser(user, unit)
    saveUser(currentUser.value)
    return { ok: true, user: currentUser.value }
  } catch (error) {
    return { ok: false, message: error.message || '登录失败' }
  }
}

async function refreshCurrentUser() {
  if (!currentUser.value) {
    currentUser.value = loadUser()
  }
  if (!currentUser.value || !localStorage.getItem('token')) {
    return { ok: false, message: '用户未登录' }
  }

  try {
    const response = await userApi.me()
    const { user, unit } = response.data
    currentUser.value = buildAuthenticatedUser(user, unit)
    saveUser(currentUser.value)
    return { ok: true, user: currentUser.value }
  } catch (error) {
    console.error('刷新登录状态失败:', error)
    return { ok: false, message: error.message || '刷新登录状态失败' }
  }
}

function logout() {
  currentUser.value = null
  saveUser(null)
  localStorage.removeItem('token')
}

function clearLocalUnit(reasonUserType = 'unit_applicant') {
  if (!currentUser.value) return

  currentUser.value = {
    ...currentUser.value,
    unit: null,
    unitId: null,
    userType: reasonUserType,
  }
  saveUser(currentUser.value)
}

async function updateProfile(payload) {
  if (!currentUser.value) return { ok: false, message: '用户未登录' }

  try {
    const response = await userApi.updateProfile(payload)
    const updatedUser = response.data

    currentUser.value = {
      ...currentUser.value,
      ...updatedUser,
    }
    saveUser(currentUser.value)

    return { ok: true, message: '个人信息已更新', user: updatedUser }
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
      address: payload.address,
      logoUrl: payload.logoUrl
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

async function unbindUnit(bindingId = null) {
  if (!currentUser.value) return { ok: false, message: '用户未登录' }

  try {
    const bindingRes = await unitBindingApi.getMy()
    const activeBindings = (bindingRes.data || []).filter(item => item.status === 'active')
    const activeBinding = bindingId
      ? activeBindings.find(item => Number(item.id) === Number(bindingId))
      : activeBindings.find(item => Number(item.unitId) === Number(currentUser.value?.unitId)) || activeBindings[0]
    if (bindingId && !activeBinding) {
      return { ok: false, message: '单位绑定不存在或已失效' }
    }
    if (activeBinding) {
      await unitBindingApi.unbind(activeBinding.id, { reason: '网页端用户解绑' })
      const refreshed = await refreshCurrentUser()
      if (refreshed.ok) {
        return { ok: true, message: '单位绑定已取消', user: refreshed.user }
      }
      return { ok: false, message: refreshed.message || '单位状态刷新失败' }
    } else {
      await userApi.update({
        id: currentUser.value.id,
        username: currentUser.value.username,
        password: currentUser.value.password,
        nickname: currentUser.value.nickname,
        phone: currentUser.value.phone,
        role: currentUser.value.role,
        userType: currentUser.value.userType,
        unitId: null
      })
    }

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

  try {
    await userApi.changePassword({ oldPassword, newPassword })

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
    refreshCurrentUser,
    logout,
    updateProfile,
    updateUnit,
    unbindUnit,
    clearLocalUnit,
    changePassword,
  }
}
