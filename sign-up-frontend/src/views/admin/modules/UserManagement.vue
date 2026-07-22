<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useToast } from '../../../composables/useToast'
import { userApi, unitApi } from '../../../utils/api'

const { showToast } = useToast()

const loading = ref(false)
const users = ref([])
const units = ref([])

async function loadUsers() {
  loading.value = true
  try {
    const response = await userApi.getList()
    users.value = response.data.map(user => ({
      id: `u-${user.id}`,
      username: user.username,
      name: user.nickname || user.username,
      phone: user.phone || '',
      type: user.role === 'organizer' ? '编排方' : user.role === 'admin' ? '管理员' : '报名方',
      userType: user.userType || (user.role === 'user' && user.unitId ? 'unit_admin' : user.role === 'user' ? 'athlete' : ''),
      userTypeLabel: getUserTypeLabel(user.userType || (user.role === 'user' && user.unitId ? 'unit_admin' : user.role === 'user' ? 'athlete' : '')),
      enabled: user.enabled === 1 || user.enabled === true ? '是' : '否',
      createdAt: user.createdAt ? new Date(user.createdAt).toLocaleString('zh-CN') : new Date().toLocaleString('zh-CN'),
      updatedAt: user.updatedAt ? new Date(user.updatedAt).toLocaleString('zh-CN') : new Date().toLocaleString('zh-CN'),
      unitId: user.unitId ? `unit-${user.unitId}` : null,
      _rawUnitId: user.unitId
    }))
  } catch (error) {
    console.error('加载用户列表失败:', error)
    showToast('加载用户列表失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadUnits() {
  try {
    const response = await unitApi.getList()
    units.value = response.data.map(unit => ({
      id: `unit-${unit.id}`,
      name: unit.name,
      region: unit.area || '测试',
      type: unit.type || '企业',
      updatedAt: unit.updatedAt ? new Date(unit.updatedAt).toLocaleString('zh-CN') : new Date().toLocaleString('zh-CN'),
      _rawId: unit.id
    }))
  } catch (error) {
    console.error('加载单位列表失败:', error)
  }
}

onMounted(() => {
  loadUsers()
  loadUnits()
})

const userFilters = reactive({
  username: '',
  name: '',
  phone: '',
  type: '',
})
const userPageSize = ref(20)
const userCurrentPage = ref(1)
const userTypeOptions = ['编排方', '报名方', '管理员']
const signupUserTypeOptions = [
  { label: '运动员', value: 'athlete' },
  { label: '单位管理员', value: 'unit_admin' },
]
const checkedUserIds = ref([])

const showUserEditModal = ref(false)
const showUserUnitBindModal = ref(false)
const showUserPasswordModal = ref(false)
const showAddUserModal = ref(false)
const userUnitKeyword = ref('')
const userEditForm = reactive({
  id: '',
  username: '',
  name: '',
  phone: '',
  type: '报名方',
  userType: 'athlete',
  enabled: true,
  unitId: '',
})
const userPasswordForm = reactive({
  userId: '',
  username: '',
  newPassword: '',
  confirmPassword: '',
})
const addUserForm = reactive({
  username: '',
  password: '',
  confirmPassword: '',
  name: '',
  phone: '',
  role: 'user',
  userType: 'athlete',
})
const pendingUnitId = ref('')

const filteredUsers = computed(() => {
  const username = userFilters.username.trim().toLowerCase()
  const name = userFilters.name.trim().toLowerCase()
  const phone = userFilters.phone.trim()

  return users.value.filter((item) => {
    const usernameMatched = !username || item.username.toLowerCase().includes(username)
    const nameMatched = !name || item.name.toLowerCase().includes(name)
    const phoneMatched = !phone || item.phone.includes(phone)
    const typeMatched = !userFilters.type || item.type === userFilters.type
    return usernameMatched && nameMatched && phoneMatched && typeMatched
  })
})

const userTotal = computed(() => filteredUsers.value.length)
const userTotalPages = computed(() => Math.max(1, Math.ceil(userTotal.value / userPageSize.value)))
const pagedUsers = computed(() => {
  const start = (userCurrentPage.value - 1) * userPageSize.value
  return filteredUsers.value.slice(start, start + userPageSize.value)
})
const allUsersChecked = computed(() => {
  if (pagedUsers.value.length === 0) return false
  return pagedUsers.value.every((item) => checkedUserIds.value.includes(item.id))
})

const selectedUserUnit = computed(() => {
  if (!userEditForm.unitId) return null
  return units.value.find((item) => item.id === userEditForm.unitId) || null
})

const bindModalUnits = computed(() => {
  const keyword = userUnitKeyword.value.trim().toLowerCase()
  if (!keyword) return units.value
  return units.value.filter((item) => item.name.toLowerCase().includes(keyword))
})

function updateUsers(newUsers) {
  users.value = newUsers
}

function getUserTypeLabel(userType) {
  if (userType === 'unit_admin') return '单位管理员'
  if (userType === 'athlete') return '运动员'
  return '-'
}

function queryUsers() {
  userCurrentPage.value = 1
  checkedUserIds.value = []
}

function resetUsers() {
  userFilters.username = ''
  userFilters.name = ''
  userFilters.phone = ''
  userFilters.type = ''
  userCurrentPage.value = 1
  checkedUserIds.value = []
}

function toggleCheckAllUsers() {
  const ids = pagedUsers.value.map((item) => item.id)
  if (allUsersChecked.value) {
    checkedUserIds.value = checkedUserIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedUserIds.value = [...new Set([...checkedUserIds.value, ...ids])]
}

function toggleCheckOneUser(id) {
  if (checkedUserIds.value.includes(id)) {
    checkedUserIds.value = checkedUserIds.value.filter((item) => item !== id)
    return
  }
  checkedUserIds.value = [...checkedUserIds.value, id]
}

function toUserPage(page) {
  if (page < 1 || page > userTotalPages.value) return
  userCurrentPage.value = page
}

function onUserPageSizeChange() {
  userCurrentPage.value = 1
}

function addUser() {
  addUserForm.username = ''
  addUserForm.password = ''
  addUserForm.confirmPassword = ''
  addUserForm.name = ''
  addUserForm.phone = ''
  addUserForm.role = 'user'
  addUserForm.userType = 'athlete'
  showAddUserModal.value = true
}

function closeAddUserModal() {
  showAddUserModal.value = false
}

async function submitAddUser() {
  if (!addUserForm.username.trim() || !addUserForm.password || !addUserForm.confirmPassword || !addUserForm.name.trim() || !addUserForm.phone.trim()) {
    showToast('请完整填写注册信息', 'error')
    return
  }
  if (addUserForm.password !== addUserForm.confirmPassword) {
    showToast('两次输入的密码不一致', 'error')
    return
  }

  try {
    await userApi.create({
      username: addUserForm.username.trim(),
      password: addUserForm.password,
      nickname: addUserForm.name.trim(),
      phone: addUserForm.phone.trim(),
      role: addUserForm.role,
      userType: addUserForm.role === 'user' ? addUserForm.userType : null
    })
    showAddUserModal.value = false
    showToast('创建成功', 'success')
    loadUsers()
  } catch (error) {
    showToast(error.message || '创建失败', 'error')
  }
}

function editUser(user) {
  userEditForm.id = user.id
  userEditForm.username = user.username
  userEditForm.name = user.name
  userEditForm.phone = user.phone
  userEditForm.type = user.type
  userEditForm.userType = user.userType || 'athlete'
  userEditForm.enabled = user.enabled === '是'
  userEditForm.unitId = user.unitId || ''
  showUserEditModal.value = true
}

function closeUserEditModal() {
  showUserEditModal.value = false
}

async function saveUserEdit() {
  if (!userEditForm.name.trim() || !userEditForm.phone.trim()) {
    showToast('请填写姓名和手机号', 'error')
    return
  }

  try {
    const userId = userEditForm.id.replace('u-', '')
    await userApi.updateInfo({
      id: userId,
      nickname: userEditForm.name.trim(),
      phone: userEditForm.phone.trim(),
      role: userEditForm.type === '编排方' ? 'organizer' : (userEditForm.type === '管理员' ? 'admin' : 'user'),
      userType: userEditForm.type === '报名方' ? userEditForm.userType : null,
      enabled: userEditForm.enabled ? 1 : 0,
      unitId: userEditForm.unitId ? userEditForm.unitId.replace('unit-', '') : null
    })
    showUserEditModal.value = false
    showToast('用户信息已保存', 'success')
    loadUsers()
  } catch (error) {
    showToast(error.message || '保存失败', 'error')
  }
}

function openUserUnitBindModal() {
  pendingUnitId.value = userEditForm.unitId
  userUnitKeyword.value = ''
  showUserUnitBindModal.value = true
}

function closeUserUnitBindModal() {
  showUserUnitBindModal.value = false
}

function chooseBindUnit(id) {
  pendingUnitId.value = id
}

function confirmBindUnit() {
  userEditForm.unitId = pendingUnitId.value
  showUserUnitBindModal.value = false
}

function unbindUserUnit() {
  userEditForm.unitId = ''
  pendingUnitId.value = ''
}

function changeUserPassword(user) {
  userPasswordForm.userId = user.id
  userPasswordForm.username = user.username
  userPasswordForm.newPassword = ''
  userPasswordForm.confirmPassword = ''
  showUserPasswordModal.value = true
}

function closeUserPasswordModal() {
  showUserPasswordModal.value = false
}

async function saveUserPassword() {
  if (!userPasswordForm.newPassword || !userPasswordForm.confirmPassword) {
    showToast('请填写新密码和确认密码', 'error')
    return
  }
  if (userPasswordForm.newPassword !== userPasswordForm.confirmPassword) {
    showToast('两次输入密码不一致', 'error')
    return
  }
  try {
    const userId = userPasswordForm.userId.replace('u-', '')
    await userApi.resetPassword(userId, userPasswordForm.newPassword)
    showUserPasswordModal.value = false
    showToast(`已修改 ${userPasswordForm.username} 的密码`, 'success')
  } catch (error) {
    showToast(error.message || '修改密码失败', 'error')
  }
}

async function deleteUser(id, name) {
  if (!confirm(`确定要删除用户 ${name} 吗？`)) return
  try {
    const userId = id.replace('u-', '')
    await userApi.delete(userId)
    showToast(`已删除用户：${name}`, 'success')
    loadUsers()
  } catch (error) {
    showToast(error.message || '删除失败', 'error')
  }
}

async function deleteBatchUsers() {
  if (checkedUserIds.value.length === 0) return
  if (!confirm(`确定要删除选中的 ${checkedUserIds.value.length} 个用户吗？`)) return
  try {
    const ids = checkedUserIds.value.map(id => id.replace('u-', ''))
    await userApi.deleteBatch(ids)
    showToast(`已删除 ${ids.length} 个用户`, 'success')
    checkedUserIds.value = []
    loadUsers()
  } catch (error) {
    showToast(error.message || '批量删除失败', 'error')
  }
}
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">系统管理</p>
    <h1>用户管理</h1>

    <section class="query-block">
      <div class="query-grid">
        <label><span>用户名</span><input v-model="userFilters.username" type="text" placeholder="请输入用户名" /></label>
        <label><span>姓名</span><input v-model="userFilters.name" type="text" placeholder="请输入姓名" /></label>
        <label><span>手机号</span><input v-model="userFilters.phone" type="text" placeholder="请输入手机号" /></label>
        <label>
          <span>用户类型</span>
          <select v-model="userFilters.type">
            <option value="">请选择</option>
            <option v-for="type in userTypeOptions" :key="type" :value="type">{{ type }}</option>
          </select>
        </label>
        <div class="query-actions">
          <button class="btn btn-primary" type="button" @click="queryUsers">查询</button>
          <button class="btn btn-muted" type="button" @click="resetUsers">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions"><button class="btn btn-primary" type="button" @click="addUser">添加用户</button><button class="btn btn-danger" type="button" @click="deleteBatchUsers" v-if="checkedUserIds.length > 0">批量删除</button></div>
      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allUsersChecked" @change="toggleCheckAllUsers" /></th>
              <th>用户名</th><th>姓名</th><th>手机号</th><th>系统角色</th><th>报名账号类型</th><th>是否启用</th><th>注册时间</th><th>更新时间</th><th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedUsers" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedUserIds.includes(item.id)" @change="toggleCheckOneUser(item.id)" /></td>
              <td>{{ item.username }}</td><td>{{ item.name }}</td><td>{{ item.phone }}</td><td>{{ item.type }}</td><td>{{ item.userTypeLabel }}</td><td>{{ item.enabled }}</td><td>{{ item.createdAt }}</td><td>{{ item.updatedAt }}</td>
              <td class="op-col">
                <button class="text-op" type="button" @click="editUser(item)">编辑</button>
                <button class="text-op" type="button" @click="changeUserPassword(item)">修改密码</button>
                <button class="text-op danger" type="button" @click="deleteUser(item.id, item.username)">删除</button>
              </td>
            </tr>
            <tr v-if="pagedUsers.length === 0"><td colspan="10" class="empty-cell">暂无匹配用户</td></tr>
          </tbody>
        </table>
      </div>
      <div class="pager">
        <div class="pager-left">
          <select v-model.number="userPageSize" @change="onUserPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ userTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toUserPage(userCurrentPage - 1)">‹</button>
          <span class="page-no">{{ userCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toUserPage(userCurrentPage + 1)">›</button>
          <span>/ {{ userTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showUserEditModal" @click.self="closeUserEditModal">
      <section class="user-edit-modal">
        <header class="user-edit-head">
          <h3>用户管理_详情页</h3>
          <button type="button" class="modal-close" @click="closeUserEditModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="user-edit-scroll">
          <div class="user-edit-grid">
            <label><span>用户名</span><input type="text" :value="userEditForm.username" disabled /></label>
            <label><span class="required">姓名</span><input v-model="userEditForm.name" type="text" /></label>
            <label><span class="required">手机号</span><input v-model="userEditForm.phone" type="text" /></label>
            <label>
              <span class="required">系统角色</span>
              <select v-model="userEditForm.type"><option value="报名方">报名方</option><option value="编排方">编排方</option><option value="管理员">管理员</option></select>
            </label>
            <label v-if="userEditForm.type === '报名方'">
              <span class="required">报名账号类型</span>
              <select v-model="userEditForm.userType">
                <option v-for="type in signupUserTypeOptions" :key="type.value" :value="type.value">{{ type.label }}</option>
              </select>
            </label>
            <label>
              <span>是否启用</span>
              <button type="button" class="switch-btn" :class="{ on: userEditForm.enabled }" @click="userEditForm.enabled = !userEditForm.enabled">
                <span class="switch-dot" />
              </button>
            </label>
          </div>

          <section class="binding-section">
            <div class="binding-head">
              <h4>关联单位</h4>
              <button class="btn btn-primary" type="button" @click="openUserUnitBindModal">单位绑定</button>
            </div>

            <article v-if="selectedUserUnit" class="bound-unit-card">
              <h5>单位名称</h5>
              <p class="unit-main">{{ selectedUserUnit.name }}</p>
              <div class="unit-extra-grid">
                <div><strong>地区</strong><span>{{ selectedUserUnit.region }}</span></div>
                <div><strong>单位类型</strong><span>{{ selectedUserUnit.type }}</span></div>
              </div>
              <button class="text-op danger" type="button" @click="unbindUserUnit">取消绑定</button>
            </article>
            <p v-else class="empty-bind">暂未绑定单位</p>
          </section>
        </div>

        <div class="modal-actions">
          <button class="btn btn-primary" type="button" @click="saveUserEdit">保存</button>
          <button class="btn btn-outline" type="button" @click="closeUserEditModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showUserUnitBindModal" @click.self="closeUserUnitBindModal">
      <section class="bind-unit-modal">
        <header class="user-edit-head">
          <h3>用户管理_关联单位</h3>
          <button type="button" class="modal-close" @click="closeUserUnitBindModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <label class="bind-search">
          <input v-model="userUnitKeyword" type="text" placeholder="请选择" />
        </label>

        <div class="bind-unit-list">
          <button
            v-for="unit in bindModalUnits"
            :key="unit.id"
            type="button"
            class="bind-unit-item"
            :class="{ active: pendingUnitId === unit.id }"
            @click="chooseBindUnit(unit.id)"
          >
            {{ unit.name }}
          </button>
          <p v-if="bindModalUnits.length === 0" class="empty-bind">没有匹配单位</p>
        </div>

        <div class="modal-actions">
          <button class="btn btn-primary" type="button" @click="confirmBindUnit">确定</button>
          <button class="btn btn-muted" type="button" @click="closeUserUnitBindModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showUserPasswordModal" @click.self="closeUserPasswordModal">
      <section class="simple-modal">
        <header class="simple-modal-head">
          <h3>用户管理_修改密码</h3>
          <button type="button" class="modal-close" @click="closeUserPasswordModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>
        <div class="simple-modal-body">
          <label><span>用户名</span><input type="text" :value="userPasswordForm.username" disabled /></label>
          <label><span>新密码</span><input v-model="userPasswordForm.newPassword" type="password" placeholder="请输入新密码" /></label>
          <label><span>确认密码</span><input v-model="userPasswordForm.confirmPassword" type="password" placeholder="请确认密码" /></label>
        </div>
        <div class="modal-actions roomy-actions">
          <button class="btn btn-primary" type="button" @click="saveUserPassword">保存</button>
          <button class="btn btn-outline" type="button" @click="closeUserPasswordModal">取消</button>
        </div>
      </section>
    </div>

    <div class="modal-mask" v-if="showAddUserModal" @click.self="closeAddUserModal">
      <section class="register-modal">
        <header class="simple-modal-head">
          <h3>Register</h3>
          <button type="button" class="modal-close" @click="closeAddUserModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>
        <div class="simple-modal-body register-body">
          <label><input v-model="addUserForm.username" type="text" placeholder="请输入用户名" /></label>
          <label><input v-model="addUserForm.password" type="password" placeholder="请输入密码" /></label>
          <label><input v-model="addUserForm.confirmPassword" type="password" placeholder="请确认密码" /></label>
          <label><input v-model="addUserForm.name" type="text" placeholder="姓名" /></label>
          <label><input v-model="addUserForm.phone" type="text" placeholder="手机号" /></label>
          <label>
            <span class="required">系统角色</span>
            <select v-model="addUserForm.role">
              <option value="user">报名方</option>
              <option value="organizer">编排方</option>
              <option value="admin">管理员</option>
            </select>
          </label>
          <label v-if="addUserForm.role === 'user'">
            <span class="required">报名账号类型</span>
            <select v-model="addUserForm.userType">
              <option v-for="type in signupUserTypeOptions" :key="type.value" :value="type.value">{{ type.label }}</option>
            </select>
          </label>
        </div>
        <div class="modal-actions roomy-actions single-cta">
          <button class="btn btn-register" type="button" @click="submitAddUser">注册</button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.panel-card p { margin-top: 0.55rem; color: #475569; }
.query-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.2); border-radius: 12px; background: rgba(248, 250, 252, 0.75); padding: 1rem; }
.query-grid { display: grid; grid-template-columns: 1fr 1fr 1fr auto; gap: 0.85rem; align-items: end; }
.query-grid label { display: grid; gap: 0.35rem; }
.query-grid span { font-size: 0.9rem; color: #374151; }
.query-grid input, .query-grid select { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; background: #fff; padding: 0 0.72rem; }
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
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
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.btn-register { background: #6475e7; }
.btn-danger { background: #dc2626; }
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.modal-mask ~ .modal-mask { z-index: var(--z-modal-nested); }
.user-edit-modal { width: min(1040px, 100%); max-height: calc(100vh - 2rem); display: flex; flex-direction: column; overflow: hidden; background: #fff; border-radius: 8px; border: 1px solid #e5e7eb; }
.user-edit-head { flex: 0 0 auto; display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.user-edit-head h3 { margin: 0; font-size: 1.08rem; color: #0f172a; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.user-edit-scroll { min-height: 0; flex: 1; overflow: auto; }
.user-edit-grid { padding: 1.2rem; display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 1rem 1.4rem; }
.user-edit-grid label { display: grid; gap: 0.35rem; }
.user-edit-grid span { color: #111827; font-size: 0.92rem; font-weight: 550; }
.user-edit-grid input, .user-edit-grid select { height: 40px; border: 1px solid #d1d5db; border-radius: 6px; padding: 0 0.72rem; background: #fff; }
.user-edit-grid input:disabled { background: #f3f4f6; color: #9ca3af; }
.switch-btn { width: 48px; height: 28px; border: none; border-radius: 999px; background: #cbd5e1; position: relative; cursor: pointer; transition: background var(--duration-fast) ease; margin-top: 4px; }
.switch-btn.on { background: #22c55e; }
.switch-dot { width: 22px; height: 22px; border-radius: 50%; background: #fff; position: absolute; top: 3px; left: 3px; transition: transform 180ms var(--ease-in-out); box-shadow: 0 1px 3px rgba(15, 23, 42, 0.24); }
.switch-btn.on .switch-dot { transform: translateX(20px); }
.binding-section { padding: 0 1.2rem 1rem; }
.binding-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.8rem; }
.binding-head h4 { margin: 0; color: #111827; }
.bound-unit-card { width: 360px; max-width: 100%; border: 2px solid #bfdbfe; border-radius: 8px; background: #f8fafc; padding: 1rem; display: grid; gap: 0.5rem; }
.bound-unit-card h5 { margin: 0; font-size: 1.5rem; color: #111827; }
.bound-unit-card .unit-main { margin: 0; color: #111827; font-size: 1.05rem; }
.unit-extra-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0.7rem; margin-top: 0.4rem; }
.unit-extra-grid strong { display: block; color: #111827; margin-bottom: 0.24rem; }
.unit-extra-grid span { color: #1f2937; }
.empty-bind { margin: 0; color: #64748b; }
.bind-unit-modal { width: min(500px, 100%); background: #fff; border: 1px solid #e5e7eb; border-radius: 8px; overflow: hidden; }
.bind-search { display: block; padding: 1rem 1.2rem 0.6rem; }
.bind-search input { width: 100%; height: 44px; border-radius: 6px; border: 1px solid #60a5fa; padding: 0 0.72rem; }
.bind-unit-list { margin: 0.4rem 1.2rem 1rem; border: 1px solid #e5e7eb; border-radius: 6px; max-height: 290px; overflow: auto; padding: 0.3rem; }
.bind-unit-item { width: 100%; border: none; background: transparent; text-align: left; padding: 0.55rem 0.45rem; border-radius: 4px; color: #374151; cursor: pointer; }
.bind-unit-item:hover { background: #f1f5f9; }
.bind-unit-item.active { background: #dbeafe; color: #1d4ed8; font-weight: 600; }
.simple-modal { width: min(600px, 100%); background: #fff; border: 1px solid #d1d5db; border-radius: 4px; overflow: hidden; }
.simple-modal-head { display: flex; align-items: center; justify-content: space-between; padding: 0.95rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.simple-modal-head h3 { margin: 0; font-size: 2rem; color: #111827; }
.simple-modal-body { padding: 1rem 1.2rem 0.2rem; display: grid; gap: 0.75rem; }
.simple-modal-body label { display: grid; gap: 0.35rem; }
.simple-modal-body span { color: #111827; font-size: 0.9rem; }
.simple-modal-body input, .simple-modal-body select { height: 48px; border-radius: 6px; border: 1px solid #d1d5db; padding: 0 0.8rem; font-size: 1.02rem; }
.simple-modal-body input:disabled { background: #f3f4f6; color: #9ca3af; }
.register-modal { width: min(600px, 100%); background: #fff; border: 1px solid #d1d5db; border-radius: 4px; overflow: hidden; }
.register-body { padding-top: 1.2rem; gap: 0.95rem; }
.single-cta { justify-content: stretch; }
.single-cta .btn { width: 100%; }
.modal-actions { display: flex; justify-content: flex-end; gap: 0.6rem; }
.user-edit-modal > .modal-actions { flex: 0 0 auto; padding: .85rem 1.2rem 1rem; border-top: 1px solid #e5e7eb; background: #fff; }
.roomy-actions { padding: 0.8rem 1.2rem 1.2rem; }
.required::before { content: '*'; color: #dc2626; margin-right: 4px; }

@media (max-width: 1280px) { .query-grid { grid-template-columns: 1fr 1fr; } .query-actions { grid-column: 1 / -1; justify-content: flex-end; } }
@media (max-width: 980px) { .info-card { grid-template-columns: 1fr; } .actions { flex-wrap: wrap; } .user-edit-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 700px) { .query-grid, .user-edit-grid, .unit-extra-grid { grid-template-columns: 1fr; } .query-actions { justify-content: flex-start; } .pager { flex-direction: column; align-items: flex-start; } .modal-mask { padding: .5rem; align-items: end; } .user-edit-modal, .simple-modal, .register-modal, .bind-unit-modal { max-height: calc(100vh - 1rem); border-radius: 18px 18px 12px 12px; } .user-edit-grid { padding: 1rem; } .binding-section { padding-inline: 1rem; } .binding-head { align-items: flex-start; gap: .75rem; } .user-edit-modal > .modal-actions { padding: .75rem 1rem calc(.75rem + env(safe-area-inset-bottom)); } }
@media (prefers-reduced-motion: reduce) { .switch-dot { transition: none; } }
</style>
