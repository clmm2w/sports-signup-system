<script setup>
import { computed, reactive, ref, onMounted } from 'vue'
import { useToast } from '../../../composables/useToast'
import { userApi } from '../../../utils/api'

const { showToast } = useToast()

const loading = ref(false)
const accounts = ref([])
const accountFilter = reactive({
  username: '',
})
const accountPageSize = ref(20)
const accountCurrentPage = ref(1)
const accountTotal = ref(0)
const accountTotalPages = ref(1)
const checkedAccountIds = ref([])

// 弹窗相关状态
const showAccountModal = ref(false)
const accountModalMode = ref('add')
const accountForm = reactive({
  id: '',
  username: '',
  phone: '',
  role: '',
  enabled: true,
})

const roleOptions = ['裁判员', '检录员']

onMounted(() => {
  loadAccounts()
})

async function loadAccounts() {
  loading.value = true
  try {
    const response = await userApi.getListWithPage({
      keyword: accountFilter.username.trim() || undefined,
      page: accountCurrentPage.value,
      size: accountPageSize.value,
    })
    const pageData = response.data || {}
    accounts.value = (pageData.list || []).map(user => ({
      id: user.id?.toString() || `acc-${Date.now()}`,
      username: user.username || '',
      phone: user.phone || '',
      role: user.role || '',
      enabled: user.enabled === true || user.enabled === '是' ? '是' : '否',
      createdAt: user.createdAt ? new Date(user.createdAt).toLocaleString() : new Date().toLocaleString(),
      updatedAt: user.updatedAt ? new Date(user.updatedAt).toLocaleString() : new Date().toLocaleString(),
    }))
    accountTotal.value = Number(pageData.total || 0)
    accountTotalPages.value = Math.max(1, Number(pageData.pages || 1))
    if (accountCurrentPage.value > accountTotalPages.value) {
      accountCurrentPage.value = accountTotalPages.value
      return await loadAccounts()
    }
  } catch (error) {
    console.error('加载账号失败:', error)
  } finally {
    loading.value = false
  }
}

const pagedAccounts = computed(() => accounts.value)
const allAccountsChecked = computed(() => {
  if (pagedAccounts.value.length === 0) return false
  return pagedAccounts.value.every((item) => checkedAccountIds.value.includes(item.id))
})

function updateAccounts(newAccounts) {
  accounts.value = newAccounts
}

async function queryAccounts() {
  accountCurrentPage.value = 1
  checkedAccountIds.value = []
  await loadAccounts()
}

async function resetAccounts() {
  accountFilter.username = ''
  accountCurrentPage.value = 1
  checkedAccountIds.value = []
  await loadAccounts()
}

function toggleCheckAllAccounts() {
  const ids = pagedAccounts.value.map((item) => item.id)
  if (allAccountsChecked.value) {
    checkedAccountIds.value = checkedAccountIds.value.filter((id) => !ids.includes(id))
    return
  }
  checkedAccountIds.value = [...new Set([...checkedAccountIds.value, ...ids])]
}

function toggleCheckOneAccount(id) {
  if (checkedAccountIds.value.includes(id)) {
    checkedAccountIds.value = checkedAccountIds.value.filter((item) => item !== id)
    return
  }
  checkedAccountIds.value = [...checkedAccountIds.value, id]
}

async function toAccountPage(page) {
  if (page < 1 || page > accountTotalPages.value) return
  accountCurrentPage.value = page
  checkedAccountIds.value = []
  await loadAccounts()
}

async function onAccountPageSizeChange() {
  accountCurrentPage.value = 1
  checkedAccountIds.value = []
  await loadAccounts()
}

function openNewAccountModal() {
  accountModalMode.value = 'add'
  accountForm.id = ''
  accountForm.username = ''
  accountForm.phone = ''
  accountForm.role = ''
  accountForm.enabled = true
  showAccountModal.value = true
}

function openEditAccountModal(account) {
  accountModalMode.value = 'edit'
  accountForm.id = account.id
  accountForm.username = account.username
  accountForm.phone = account.phone
  accountForm.role = account.role
  accountForm.enabled = account.enabled === '是' || account.enabled === true
  showAccountModal.value = true
}

function closeAccountModal() {
  showAccountModal.value = false
}

async function saveAccount() {
  if (!accountForm.username.trim()) {
    showToast('请填写用户名', 'error')
    return
  }
  if (!accountForm.role) {
    showToast('请选择角色', 'error')
    return
  }

  if (accountModalMode.value === 'add') {
    const id = `acc-${Date.now()}`
    const newAccounts = [
      {
        id,
        username: accountForm.username.trim(),
        phone: accountForm.phone,
        role: accountForm.role,
        enabled: accountForm.enabled ? '是' : '否',
        createdAt: new Date().toLocaleString(),
        updatedAt: new Date().toLocaleString(),
      },
      ...accounts.value,
    ]
    updateAccounts(newAccounts)
    accountTotal.value += 1
    accountTotalPages.value = Math.max(1, Math.ceil(accountTotal.value / accountPageSize.value))
    showAccountModal.value = false
    showToast('账号已添加', 'success')
    return
  }

  const newAccounts = accounts.value.map((item) => {
    if (item.id !== accountForm.id) return item
    return {
      ...item,
      username: accountForm.username.trim(),
      phone: accountForm.phone,
      role: accountForm.role,
      enabled: accountForm.enabled ? '是' : '否',
      updatedAt: new Date().toLocaleString(),
    }
  })
  updateAccounts(newAccounts)
  showAccountModal.value = false
  showToast('账号信息已保存', 'success')
}

function addAccount() {
  openNewAccountModal()
}

function importAccountTemplate() {
  showToast('导入模板功能已触发', 'success')
}

function importAccounts() {
  showToast('导入账号功能已触发', 'success')
}

function editAccount(account) {
  openEditAccountModal(account)
}

function deleteAccount(id, name) {
  const newAccounts = accounts.value.filter((item) => item.id !== id)
  updateAccounts(newAccounts)
  accountTotal.value = Math.max(0, accountTotal.value - 1)
  accountTotalPages.value = Math.max(1, Math.ceil(accountTotal.value / accountPageSize.value))
  checkedAccountIds.value = checkedAccountIds.value.filter((x) => x !== id)
  showToast(`已删除账号：${name}`, 'success')
}
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">系统管理</p>
    <h1>账号管理</h1>

    <section class="query-block account-query">
      <div class="account-query-grid">
        <label>
          <span>用户名</span>
          <input v-model="accountFilter.username" type="text" placeholder="请输入名称" />
        </label>
        <div class="query-actions vertical">
          <button class="btn btn-primary" type="button" @click="queryAccounts">查询</button>
          <button class="btn btn-muted" type="button" @click="resetAccounts">重置</button>
        </div>
      </div>
    </section>

    <section class="table-shell">
      <div class="table-head-actions split account-actions">
        <button class="btn btn-primary" type="button" @click="addAccount">新增</button>
        <button class="btn btn-green" type="button" @click="importAccountTemplate">导入模板</button>
        <button class="btn btn-primary" type="button" @click="importAccounts">导入</button>
      </div>

      <div class="table-wrap">
        <table class="data-table account-table">
          <thead>
            <tr>
              <th class="check-col"><input type="checkbox" :checked="allAccountsChecked" @change="toggleCheckAllAccounts" /></th>
              <th>用户名</th>
              <th>联系方式</th>
              <th>角色</th>
              <th>是否启用</th>
              <th>创建时间</th>
              <th>更新时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in pagedAccounts" :key="item.id">
              <td class="check-col"><input type="checkbox" :checked="checkedAccountIds.includes(item.id)" @change="toggleCheckOneAccount(item.id)" /></td>
              <td>{{ item.username }}</td>
              <td>{{ item.phone }}</td>
              <td>{{ item.role }}</td>
              <td>{{ item.enabled }}</td>
              <td>{{ item.createdAt }}</td>
              <td>{{ item.updatedAt }}</td>
              <td class="op-col">
                <button class="text-op" type="button" @click="editAccount(item)">编辑</button>
                <button class="text-op danger" type="button" @click="deleteAccount(item.id, item.username)">删除</button>
              </td>
            </tr>
            <tr v-if="pagedAccounts.length === 0"><td colspan="8" class="empty-cell">暂无匹配账号</td></tr>
          </tbody>
        </table>
      </div>

      <div class="pager">
        <div class="pager-left">
          <select v-model.number="accountPageSize" @change="onAccountPageSizeChange"><option :value="10">10条/页</option><option :value="20">20条/页</option><option :value="50">50条/页</option></select>
          <span>共 {{ accountTotal }} 条</span>
        </div>
        <div class="pager-right">
          <button type="button" class="pager-btn" @click="toAccountPage(accountCurrentPage - 1)">‹</button>
          <span class="page-no">{{ accountCurrentPage }}</span>
          <button type="button" class="pager-btn" @click="toAccountPage(accountCurrentPage + 1)">›</button>
          <span>/ {{ accountTotalPages }}</span>
        </div>
      </div>
    </section>

    <div class="modal-mask" v-if="showAccountModal" @click.self="closeAccountModal">
      <section class="account-modal">
        <header class="account-modal-head">
          <h3>账号管理_操作页</h3>
          <button type="button" class="modal-close" @click="closeAccountModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </header>

        <div class="account-modal-content">
          <div class="account-form-grid two-col">
            <label>
              <span class="required">用户名</span>
              <input v-model="accountForm.username" type="text" />
            </label>
            <label>
              <span>联系方式</span>
              <input v-model="accountForm.phone" type="text" />
            </label>
          </div>
          <div class="account-form-grid two-col">
            <label>
              <span class="required">角色</span>
              <select v-model="accountForm.role">
                <option value="">请选择</option>
                <option v-for="role in roleOptions" :key="role" :value="role">{{ role }}</option>
              </select>
            </label>
            <label class="toggle-label">
              <span>是否启用</span>
              <button type="button" class="switch-btn" :class="{ on: accountForm.enabled }" @click="accountForm.enabled = !accountForm.enabled">
                <span class="switch-dot"></span>
              </button>
            </label>
          </div>
        </div>

        <div class="modal-actions roomy-actions">
          <button class="btn btn-primary" type="button" @click="saveAccount">确定</button>
          <button class="btn btn-outline" type="button" @click="closeAccountModal">取消</button>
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
.account-query .account-query-grid { display: grid; grid-template-columns: 1fr auto; gap: 0.85rem; align-items: end; }
.account-query .account-query-grid label { max-width: 430px; display: grid; gap: 0.35rem; }
.account-query .account-query-grid span { font-size: 0.9rem; color: #374151; }
.account-query .account-query-grid input { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; background: #fff; padding: 0 0.72rem; }
.account-actions { gap: 0.55rem; flex-wrap: wrap; }
.query-actions { display: inline-flex; gap: 0.55rem; }
.query-actions.vertical { flex-direction: column; align-items: stretch; min-width: 104px; }
.query-actions.vertical .btn { min-width: 104px; }
.table-shell { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.9rem; }
.table-head-actions { display: flex; justify-content: flex-end; margin-bottom: 0.7rem; }
.table-head-actions.split { justify-content: flex-start; }
.table-wrap { overflow: auto; border: 1px solid #e5e7eb; border-radius: 10px; }
.data-table { width: 100%; border-collapse: collapse; min-width: 1120px; }
.account-table { min-width: 1120px; }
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
.btn-green { background: #16a34a; }

@media (max-width: 1280px) { .account-query .account-query-grid { grid-template-columns: 1fr; } .query-actions.vertical { flex-direction: row; justify-content: flex-end; min-width: 0; } .query-actions.vertical .btn { min-width: 96px; } }
@media (max-width: 700px) { .pager { flex-direction: column; align-items: flex-start; } }

/* 弹窗样式 */
.modal-mask { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.62); display: grid; place-items: center; z-index: var(--z-modal); padding: 1rem; }
.account-modal { width: min(900px, 100%); max-height: calc(100vh - 2rem); overflow: auto; background: #fff; border-radius: 8px; border: 1px solid #e5e7eb; }
.account-modal-head { display: flex; align-items: center; justify-content: space-between; padding: 0.9rem 1.2rem; border-bottom: 1px solid #e5e7eb; }
.account-modal-head h3 { margin: 0; font-size: 1.2rem; color: #0f172a; font-weight: 600; }
.modal-close { border: none; background: transparent; font-size: 1.8rem; line-height: 1; color: #6b7280; cursor: pointer; }
.account-modal-content { padding: 1.2rem; }
.account-form-grid { display: grid; gap: 1.2rem; margin-bottom: 1rem; }
.account-form-grid.two-col { grid-template-columns: 1fr 1fr; }
.account-form-grid label { display: grid; gap: 0.35rem; }
.account-form-grid span { color: #111827; font-size: 0.95rem; font-weight: 500; }
.account-form-grid input, .account-form-grid select {
  border: 1px solid #d1d5db;
  border-radius: 6px;
  padding: 0 0.75rem;
  background: #fff;
  font-size: 1rem;
  height: 44px;
}
.toggle-label {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}
.switch-btn {
  width: 60px;
  height: 32px;
  border: none;
  border-radius: 999px;
  background: #cbd5e1;
  position: relative;
  cursor: pointer;
  transition: background var(--duration-fast) ease;
}
.switch-btn.on {
  background: #2563eb;
}
.switch-dot {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: #fff;
  position: absolute;
  top: 2px;
  left: 2px;
  transition: transform 180ms var(--ease-in-out);
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.24);
}
.switch-btn.on .switch-dot {
  transform: translateX(28px);
}
.modal-actions { display: flex; justify-content: center; gap: 0.6rem; }
.roomy-actions { padding: 0.8rem 1.2rem 1.2rem; }
.required::before { content: '*'; color: #dc2626; margin-right: 4px; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }

@media (max-width: 700px) { .account-form-grid.two-col { grid-template-columns: 1fr; } }
@media (prefers-reduced-motion: reduce) { .switch-dot { transition: none; } }
</style>
