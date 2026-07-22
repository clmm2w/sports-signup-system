<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { projectCatalogApi } from '../../../utils/api'
import { useToast } from '../../../composables/useToast'

const { showToast } = useToast()

const loading = ref(false)
const saving = ref(false)
const projects = ref([])
const modalVisible = ref(false)
const modalMode = ref('add')
const projectForm = reactive({
  code: null,
  name: '',
  signupType: 'individual',
  referenced: false
})

const signupTypeOptions = [
  { label: '个人', value: 'individual' },
  { label: '团队', value: 'team' },
  { label: '混双', value: 'mixed' }
]

const modalTitle = computed(() => (modalMode.value === 'add' ? '新增项目' : '编辑项目'))
const nextCode = computed(() => {
  const codes = projects.value.map(item => Number(item.code)).filter(Number.isFinite)
  return codes.length ? Math.max(...codes) + 1 : 0
})

function getSignupTypeLabel(type) {
  return signupTypeOptions.find(item => item.value === type)?.label || '个人'
}

async function loadProjects() {
  loading.value = true
  try {
    const res = await projectCatalogApi.getList()
    projects.value = res.data || []
  } catch (error) {
    showToast(error.message || '加载项目目录失败', 'error')
  } finally {
    loading.value = false
  }
}

function resetForm() {
  projectForm.code = null
  projectForm.name = ''
  projectForm.signupType = 'individual'
  projectForm.referenced = false
}

function openAddModal() {
  modalMode.value = 'add'
  resetForm()
  modalVisible.value = true
}

function openEditModal(project) {
  modalMode.value = 'edit'
  projectForm.code = project.code
  projectForm.name = project.name || ''
  projectForm.signupType = project.signupType || 'individual'
  projectForm.referenced = Boolean(project.referenced)
  modalVisible.value = true
}

function closeModal() {
  if (saving.value) return
  modalVisible.value = false
}

async function saveProject() {
  const name = projectForm.name.trim()
  if (!name) {
    showToast('请填写项目名称', 'error')
    return
  }

  saving.value = true
  try {
    if (modalMode.value === 'add') {
      await projectCatalogApi.create({
        name,
        signupType: projectForm.signupType
      })
      showToast('项目新增成功', 'success')
    } else {
      await projectCatalogApi.update({
        code: projectForm.code,
        name,
        signupType: projectForm.signupType
      })
      showToast('项目更新成功', 'success')
    }
    modalVisible.value = false
    await loadProjects()
  } catch (error) {
    showToast(error.message || '保存项目失败', 'error')
  } finally {
    saving.value = false
  }
}

onMounted(loadProjects)
</script>

<template>
  <div class="panel-card">
    <div class="page-head">
      <div>
        <p class="panel-kicker">系统管理</p>
        <h1>项目管理</h1>
      </div>
      <button class="btn btn-primary" type="button" @click="openAddModal">新增项目</button>
    </div>

    <div class="summary-row">
      <div class="summary-item">
        <span>项目总数</span>
        <strong>{{ projects.length }}</strong>
      </div>
    </div>

    <div class="table-wrap">
      <table class="data-table">
        <thead>
          <tr>
            <th>编号</th>
            <th>项目名称</th>
            <th>报名类型</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-if="loading">
            <td colspan="4" class="empty-cell">加载中...</td>
          </tr>
          <tr v-else-if="projects.length === 0">
            <td colspan="4" class="empty-cell">暂无项目</td>
          </tr>
          <template v-else>
            <tr v-for="project in projects" :key="project.code">
              <td class="code-cell">{{ project.code }}</td>
              <td>{{ project.name }}</td>
              <td>
                <span class="type-badge">{{ getSignupTypeLabel(project.signupType) }}</span>
              </td>
              <td>
                <button class="btn btn-muted" type="button" @click="openEditModal(project)">编辑</button>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
    </div>

    <div v-if="modalVisible" class="modal-overlay" @click.self="closeModal">
      <div class="modal-card">
        <div class="modal-head">
          <h2>{{ modalTitle }}</h2>
          <button class="close-btn" type="button" @click="closeModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </div>

        <div class="form-grid">
          <label class="form-field">
            <span>项目编号</span>
            <input
              :value="modalMode === 'add' ? `保存后自动生成：${nextCode}` : projectForm.code"
              type="text"
              disabled
            />
          </label>
          <label class="form-field">
            <span>项目名称</span>
            <input v-model="projectForm.name" type="text" placeholder="请输入项目名称" />
          </label>
          <label class="form-field">
            <span>报名类型</span>
            <select v-model="projectForm.signupType" :disabled="modalMode === 'edit' && projectForm.referenced">
              <option v-for="option in signupTypeOptions" :key="option.value" :value="option.value">
                {{ option.label }}
              </option>
            </select>
          </label>
        </div>

        <p v-if="modalMode === 'edit' && projectForm.referenced" class="form-note">
          该项目已被赛事引用，只能修改项目名称。
        </p>

        <div class="modal-actions">
          <button class="btn btn-muted" type="button" @click="closeModal">取消</button>
          <button class="btn btn-primary" type="button" :disabled="saving" @click="saveProject">
            {{ saving ? '保存中...' : '保存' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.panel-card {
  min-height: calc(100vh - 62px - 2rem);
  border: 1px solid rgba(148, 163, 184, 0.24);
  background: rgba(255, 255, 255, 0.82);
  border-radius: 16px;
  box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07);
  padding: 1.25rem;
}
.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
}
.panel-kicker {
  font-size: 0.82rem;
  color: #64748b;
  margin-bottom: 0.45rem;
  text-transform: uppercase;
  letter-spacing: 0.08em;
}
.panel-card h1 {
  font-size: 1.6rem;
  color: #0f172a;
}
.summary-row {
  display: grid;
  grid-template-columns: minmax(0, 180px);
  gap: 0.75rem;
  margin-top: 1rem;
}
.summary-item {
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fff;
  padding: 0.8rem 1rem;
}
.summary-item span {
  display: block;
  color: #64748b;
  font-size: 0.85rem;
}
.summary-item strong {
  display: block;
  margin-top: 0.3rem;
  color: #0f172a;
  font-size: 1.35rem;
}
.table-wrap {
  margin-top: 1rem;
  overflow-x: auto;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fff;
}
.data-table {
  width: 100%;
  border-collapse: collapse;
  min-width: 760px;
}
.data-table th,
.data-table td {
  padding: 0.85rem 1rem;
  border-bottom: 1px solid #e5e7eb;
  text-align: left;
  color: #334155;
}
.data-table th {
  background: #f8fafc;
  color: #0f172a;
  font-weight: 700;
}
.data-table tr:last-child td {
  border-bottom: none;
}
.code-cell {
  width: 100px;
  font-weight: 700;
  color: #0f172a;
}
.type-badge {
  display: inline-flex;
  align-items: center;
  min-height: 28px;
  border-radius: 999px;
  padding: 0.2rem 0.7rem;
  font-size: 0.84rem;
  font-weight: 650;
}
.type-badge {
  background: #e0f2fe;
  color: #075985;
}
.empty-cell {
  text-align: center;
  color: #94a3b8;
}
.btn {
  border: none;
  border-radius: 8px;
  padding: 0.56rem 0.92rem;
  color: #fff;
  cursor: pointer;
  font-weight: 650;
  white-space: nowrap;
}
.btn:disabled {
  cursor: not-allowed;
  opacity: 0.7;
}
.btn-primary {
  background: #2563eb;
}
.btn-muted {
  background: #64748b;
}
.modal-overlay {
  position: fixed;
  inset: 0;
  z-index: var(--z-modal);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 1rem;
  background: rgba(15, 23, 42, 0.42);
}
.modal-card {
  width: min(520px, 100%);
  border-radius: 12px;
  background: #fff;
  box-shadow: 0 24px 60px rgba(15, 23, 42, 0.22);
}
.modal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  border-bottom: 1px solid #e5e7eb;
  padding: 1rem 1.1rem;
}
.modal-head h2 {
  margin: 0;
  color: #0f172a;
  font-size: 1.18rem;
}
.close-btn {
  width: 34px;
  height: 34px;
  border: none;
  border-radius: 50%;
  background: #f1f5f9;
  color: #334155;
  cursor: pointer;
  font-size: 1.3rem;
  line-height: 1;
}
.form-grid {
  display: grid;
  gap: 0.85rem;
  padding: 1rem 1.1rem 0;
}
.form-field {
  display: grid;
  gap: 0.35rem;
  color: #334155;
  font-weight: 650;
}
.form-field input,
.form-field select {
  height: 40px;
  border: 1px solid #cbd5e1;
  border-radius: 8px;
  padding: 0 0.7rem;
  color: #0f172a;
  font-size: 0.95rem;
}
.form-field input:disabled,
.form-field select:disabled {
  background: #f8fafc;
  color: #64748b;
}
.form-note {
  margin: 0.8rem 1.1rem 0;
  color: #92400e;
  font-size: 0.9rem;
}
.modal-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.65rem;
  padding: 1rem 1.1rem 1.1rem;
}
@media (max-width: 720px) {
  .page-head {
    align-items: stretch;
    flex-direction: column;
  }
  .summary-row {
    grid-template-columns: 1fr;
  }
}
</style>
