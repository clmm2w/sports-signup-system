<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import {
  AlertTriangle,
  CheckCircle2,
  Download,
  Eye,
  Printer,
  Search,
  UploadCloud,
  UsersRound,
  X,
} from '@lucide/vue'
import EventStaffPanel from './EventStaffPanel.vue'
import { badgeApi } from '../utils/api'
import { useToast } from '../composables/useToast'

const props = defineProps({
  event: { type: Object, required: true },
  badgeExporting: { type: Boolean, default: false },
  badgeExportLabel: { type: String, default: '导出全部名牌' },
  badgeExportTask: { type: Object, default: null },
})

const emit = defineEmits(['export', 'download'])
const { showToast } = useToast()

const STAFF_TEMPLATE = 'event_staff'
const roles = [
  { key: 'athlete', label: '运动员' },
  { key: 'coach', label: '教练员' },
  { key: 'leader', label: '领队' },
  { key: 'staff', label: '代表队工作人员' },
  { key: STAFF_TEMPLATE, label: '主办方人员' },
]

const loading = ref(false)
const loadError = ref('')
const downloadingKit = ref(false)
const uploadingRole = ref('')
const applyingDefaults = ref(false)
const templateStatuses = ref([])
const showStaffManager = ref(false)
const selectedExportRole = ref('')
const showPreview = ref(false)
const previewRole = ref('athlete')
const previewLoading = ref(false)
const noMatchingCandidates = ref(false)
const previewUrl = ref('')
const candidates = ref([])
const selectedPersonKey = ref('')
const candidateKeyword = ref('')
let templateRequest = 0
let previewRequest = 0
let active = true

const eventId = computed(() => Number(String(props.event?.id || '').replace('em-', '')))
const statusMap = computed(() => new Map(templateStatuses.value.map(item => [item.role, item])))
const missingRequired = computed(() => templateStatuses.value.filter(
  item => Number(item.participantCount || 0) > 0 && !item.configured
))
const templatesLoaded = computed(() => !loading.value && !loadError.value && roles.every(role => statusMap.value.has(role.key)))
const currentTask = computed(() => Number(props.badgeExportTask?.eventId) === eventId.value ? props.badgeExportTask : null)
const totalPeople = computed(() => templateStatuses.value.reduce(
  (sum, item) => sum + Number(item.participantCount || 0),
  0
))
const readyToExport = computed(() => templatesLoaded.value && totalPeople.value > 0 && !missingRequired.value.length)
const exportRole = computed(() => roles.find(role => role.key === selectedExportRole.value))
const roleExportIssue = computed(() => {
  const role = exportRole.value
  if (!templatesLoaded.value || !role) return ''
  const status = statusFor(role.key)
  if (!Number(status.participantCount)) return '该角色暂无可制牌人员'
  if (!status.configured) return `请先配置${role.label}背景`
  return ''
})
const readyToExportRole = computed(() => templatesLoaded.value && exportRole.value && !roleExportIssue.value)

function templateLabel(role) {
  return roles.find(item => item.key === role)?.label || role
}

function statusFor(role) {
  return statusMap.value.get(role) || {
    role,
    participantCount: 0,
    configured: false,
  }
}

function formatSize(size) {
  const bytes = Number(size)
  if (!Number.isFinite(bytes) || bytes <= 0) return '-'
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

function formatTime(value) {
  if (!value) return '-'
  const date = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN')
}

async function requireBlob(blob, emptyMessage, expectedType = '') {
  if (!(blob instanceof Blob) || blob.size === 0) throw new Error(emptyMessage)
  if (blob.type.includes('json') || blob.type.startsWith('text/')) {
    const text = await blob.text()
    try {
      const payload = JSON.parse(text)
      throw new Error(payload.message || emptyMessage)
    } catch (error) {
      if (error instanceof SyntaxError) throw new Error(text || emptyMessage)
      throw error
    }
  }
  if (expectedType && blob.type && !blob.type.includes(expectedType)) {
    throw new Error(emptyMessage)
  }
  return blob
}

async function loadTemplates() {
  if (!eventId.value) return
  const request = ++templateRequest
  loading.value = true
  loadError.value = ''
  try {
    const response = await badgeApi.getTemplates(eventId.value)
    if (request === templateRequest) templateStatuses.value = response.data || []
  } catch (error) {
    if (request === templateRequest) loadError.value = error.message || '加载名牌模板失败'
  } finally {
    if (request === templateRequest) loading.value = false
  }
}

async function downloadKit() {
  if (downloadingKit.value) return
  downloadingKit.value = true
  try {
    const response = await badgeApi.downloadTemplateKit()
    const blob = await requireBlob(response.data, '设计指引文件为空', 'zip')
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = '名牌模板设计指引.zip'
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 30000)
    showToast('设计指引已下载，请按定位叠层制作角色背景', 'success')
  } catch (error) {
    showToast(error.message || '下载设计指引失败', 'error')
  } finally {
    downloadingKit.value = false
  }
}

async function applyDefaults() {
  if (applyingDefaults.value || uploadingRole.value || !templatesLoaded.value) return
  const id = eventId.value
  const role = missingRequired.value[0] || templateStatuses.value.find(item => !item.configured)
  if (!role) return
  applyingDefaults.value = true
  try {
    await badgeApi.applyDefaultTemplates(id)
    if (!active || eventId.value !== id) return
    await loadTemplates()
    if (!active || eventId.value !== id || loadError.value) return
    showToast('未配置的角色已使用默认模板', 'success')
    await openPreview(role.role)
  } catch (error) {
    if (active && eventId.value === id) showToast(error.message || '应用默认模板失败', 'error')
  } finally {
    applyingDefaults.value = false
  }
}

function openUpload(role) {
  document.getElementById(`badge-template-file-${role}`)?.click()
}

async function inspectImage(file) {
  if (!/\.(png|jpe?g)$/i.test(file.name)) {
    throw new Error('只支持PNG或JPG图片')
  }
  if (file.size > 20 * 1024 * 1024) {
    throw new Error('模板不能超过20MB')
  }
  const bitmap = await createImageBitmap(file)
  try {
    const ratio = bitmap.width / bitmap.height
    const target = 90 / 130
    const difference = Math.abs(ratio - target) / target
    if (difference > 0.01) {
      throw new Error(
        `当前为 ${bitmap.width}×${bitmap.height}（比例 ${ratio.toFixed(4)}），`
        + `需要90×130mm比例（${target.toFixed(4)}），误差不能超过1%`
      )
    }
    if (bitmap.width < 1063 || bitmap.height < 1535) {
      throw new Error(`当前为 ${bitmap.width}×${bitmap.height}，最低需要1063×1535像素`)
    }
  } finally {
    bitmap.close()
  }
}

async function onFileChange(role, event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file || uploadingRole.value || applyingDefaults.value) return
  const selectedEventId = eventId.value
  uploadingRole.value = role
  try {
    await inspectImage(file)
    const formData = new FormData()
    formData.append('file', file)
    await badgeApi.uploadTemplate(selectedEventId, role, formData)
    if (!active || eventId.value !== selectedEventId) return
    await loadTemplates()
    if (!active || eventId.value !== selectedEventId) return
    showToast(`${templateLabel(role)}模板已保存`, 'success')
    await openPreview(role)
  } catch (error) {
    showToast(error.message || '上传名牌模板失败', 'error')
  } finally {
    uploadingRole.value = ''
  }
}

function revokePreviewUrl() {
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value)
  previewUrl.value = ''
}

async function loadPreview(refreshCandidates = false) {
  const request = ++previewRequest
  const role = previewRole.value
  previewLoading.value = true
  revokePreviewUrl()
  try {
    if (refreshCandidates) {
      const keyword = candidateKeyword.value.trim()
      noMatchingCandidates.value = false
      const response = await badgeApi.getPreviewCandidates(eventId.value, role, { keyword, page: 1, pageSize: 30 })
      if (request !== previewRequest) return
      candidates.value = response.data || []
      if (!candidates.value.some(item => item.personKey === selectedPersonKey.value)) {
        selectedPersonKey.value = candidates.value[0]?.personKey || ''
      }
      noMatchingCandidates.value = Boolean(keyword) && !candidates.value.length
      if (noMatchingCandidates.value) return
    }
    const response = await badgeApi.previewTemplate(
      eventId.value,
      role,
      selectedPersonKey.value || candidates.value[0]?.personKey
    )
    const blob = await requireBlob(response.data, '预览图片为空', 'png')
    if (request === previewRequest) previewUrl.value = URL.createObjectURL(blob)
  } catch (error) {
    if (request === previewRequest) showToast(error.message || '生成名牌预览失败', 'error')
  } finally {
    if (request === previewRequest) previewLoading.value = false
  }
}

async function openPreview(role) {
  if (!statusFor(role).configured) {
    showToast('请先配置该角色模板', 'warning')
    return
  }
  previewRole.value = role
  selectedPersonKey.value = ''
  candidates.value = []
  candidateKeyword.value = ''
  showPreview.value = true
  await loadPreview(true)
}

function switchPreviewRole(role) {
  if (!statusFor(role).configured || previewRole.value === role) return
  openPreview(role)
}

function closePreview() {
  previewRequest += 1
  showPreview.value = false
  revokePreviewUrl()
}

function requestFullExport() {
  if (readyToExport.value && !props.badgeExporting) emit('export', {})
}

function requestRoleExport() {
  if (readyToExportRole.value && !props.badgeExporting) emit('export', { roles: [exportRole.value.key] })
}

watch(eventId, () => {
  closePreview()
  showStaffManager.value = false
  templateStatuses.value = []
  selectedExportRole.value = ''
  loadTemplates()
}, { immediate: true })

onBeforeUnmount(() => {
  active = false
  templateRequest += 1
  closePreview()
})
</script>

<template>
  <section id="badge-template-panel" class="badge-press-panel" aria-labelledby="badge-template-title">
    <header class="press-header">
      <div class="press-title-block">
        <h3 id="badge-template-title">名牌模板</h3>
        <p>成品 90 × 130 mm · 背景支持 PNG / JPG</p>
      </div>
      <div class="template-actions">
        <button
          v-if="templateStatuses.some(item => !item.configured)"
          type="button"
          class="download-guide use-default"
          title="仅补齐未配置的角色，保留已上传的背景"
          :disabled="!templatesLoaded || applyingDefaults || Boolean(uploadingRole)"
          @click="applyDefaults"
        >
          {{ applyingDefaults ? '正在应用…' : '使用默认模板' }}
        </button>
        <button
          type="button"
          class="download-guide"
          title="下载名牌尺寸、留白区域和效果示例"
          :disabled="downloadingKit"
          @click="downloadKit"
        >
          <Download :size="18" aria-hidden="true" />
          {{ downloadingKit ? '正在准备指引' : '下载设计指引' }}
        </button>
      </div>
    </header>

    <div v-if="loadError" class="panel-state" role="alert">
      {{ loadError }}
      <button type="button" class="download-guide" @click="loadTemplates">重试</button>
    </div>
    <div v-else-if="loading && !templateStatuses.length" class="panel-state" role="status">正在读取模板状态…</div>
    <div v-else class="role-plate-grid" :aria-busy="loading">
      <article
        v-for="role in roles"
        :key="role.key"
        class="role-plate"
        :class="{ ready: statusFor(role.key).configured, 'organizer-plate': role.key === STAFF_TEMPLATE }"
      >
        <div class="plate-body">
          <div class="plate-heading">
            <div>
              <p>{{ role.label }}</p>
              <strong>{{ statusFor(role.key).participantCount || 0 }} 人</strong>
            </div>
            <CheckCircle2 v-if="statusFor(role.key).configured" :size="22" aria-label="已配置" />
            <AlertTriangle v-else-if="statusFor(role.key).participantCount > 0" :size="22" aria-label="需要配置" />
          </div>

          <div v-if="statusFor(role.key).configured" class="plate-meta">
            <p :title="statusFor(role.key).fileName">{{ statusFor(role.key).fileName }}</p>
            <span>{{ statusFor(role.key).sourceWidth }}×{{ statusFor(role.key).sourceHeight }} px</span>
            <span v-if="!statusFor(role.key).defaultTemplate">{{ formatSize(statusFor(role.key).fileSize) }} · {{ statusFor(role.key).uploaderName || '未知上传人' }}</span>
            <span>{{ formatTime(statusFor(role.key).uploadedAt) }}</span>
            <span v-if="statusFor(role.key).version">版本 {{ statusFor(role.key).version }}</span>
          </div>
          <p v-else-if="statusFor(role.key).participantCount > 0" class="plate-warning">尚未配置模板</p>

          <input
            :id="`badge-template-file-${role.key}`"
            class="hidden-file"
            type="file"
            accept=".png,.jpg,.jpeg,image/png,image/jpeg"
            @change="onFileChange(role.key, $event)"
          />
          <div class="plate-actions">
            <button type="button" class="plate-upload" :disabled="Boolean(uploadingRole) || applyingDefaults" @click="openUpload(role.key)">
              <UploadCloud :size="16" />
              {{ uploadingRole === role.key ? '正在上传' : statusFor(role.key).configured ? '替换背景' : '上传背景' }}
            </button>
            <button
              type="button"
              class="plate-preview"
              :disabled="!statusFor(role.key).configured"
              @click="openPreview(role.key)"
            >
              <Eye :size="16" />预览
            </button>
            <button
              v-if="role.key === STAFF_TEMPLATE"
              type="button"
              class="plate-preview"
              aria-label="管理主办方人员"
              aria-haspopup="dialog"
              @click="showStaffManager = true"
            >
              <UsersRound :size="16" aria-hidden="true" />管理
            </button>
          </div>
        </div>
      </article>
    </div>

    <div class="press-footer">
      <div class="export-cluster">
        <div class="export-actions role-export-actions">
          <select v-model="selectedExportRole" aria-label="选择导出角色" :disabled="badgeExporting || !templatesLoaded">
            <option value="" disabled>选择导出角色</option>
            <option v-for="role in roles" :key="role.key" :value="role.key">
              {{ role.label }}（{{ statusFor(role.key).participantCount || 0 }} 人）
            </option>
          </select>
          <button type="button" class="export-secondary" :disabled="badgeExporting || !readyToExportRole" @click="requestRoleExport">
            按角色导出
          </button>
        </div>
        <p v-if="roleExportIssue" class="export-note" aria-live="polite">{{ roleExportIssue }}</p>
      </div>
      <div class="export-cluster full-export">
        <button type="button" :disabled="badgeExporting || !readyToExport" @click="requestFullExport">
          <Printer :size="18" aria-hidden="true" />导出全部名牌
        </button>
        <p v-if="templatesLoaded && missingRequired.length" class="export-note">
          待配置模板 · {{ missingRequired.map(item => `${templateLabel(item.role)} ${item.participantCount} 人`).join('、') }}
        </p>
        <p v-else-if="templatesLoaded" class="export-note">
          {{ totalPeople ? `可生成 ${totalPeople} 张名牌` : '暂无可制牌人员' }}
        </p>
      </div>
    </div>
    <div v-if="currentTask" class="press-task">
      <div aria-live="polite">
        <p class="press-task-file" :title="currentTask.fileName">{{ currentTask.fileName || '名牌导出' }}</p>
        <p v-if="currentTask.status !== 'succeeded'" class="press-task-status">{{ currentTask.errorMessage || badgeExportLabel }}</p>
      </div>
      <button
        v-if="currentTask.status === 'succeeded'"
        type="button"
        class="download-guide"
        :disabled="badgeExporting"
        @click="emit('download')"
      ><Download :size="18" aria-hidden="true" />下载上次结果</button>
    </div>

    <div v-if="showPreview" class="proof-overlay" @click.self="closePreview">
      <section class="proof-dialog" role="dialog" aria-modal="true" aria-labelledby="proof-title">
        <header>
          <h3 id="proof-title">{{ event?.name }}名牌预览</h3>
          <button type="button" class="proof-close" @click="closePreview">
            <X :size="20" /><span class="sr-only">关闭</span>
          </button>
        </header>

        <div class="proof-role-tabs">
          <button
            v-for="role in roles"
            :key="role.key"
            type="button"
            :class="{ active: previewRole === role.key }"
            :disabled="!statusFor(role.key).configured"
            @click="switchPreviewRole(role.key)"
          >
            {{ role.label }}
          </button>
        </div>

        <div class="proof-controls">
          <label>
            <span>搜索真实人员</span>
            <div class="proof-search">
              <input
                v-model="candidateKeyword"
                type="search"
                :placeholder="previewRole === STAFF_TEMPLATE ? '输入姓名或岗位' : '输入姓名或单位'"
                @keyup.enter="loadPreview(true)"
              />
              <button type="button" @click="loadPreview(true)"><Search :size="17" />查询</button>
            </div>
          </label>
          <label>
            <span>预览人员</span>
            <select v-model="selectedPersonKey" :disabled="previewLoading || noMatchingCandidates" @change="loadPreview()">
              <option value="">{{ noMatchingCandidates ? '未找到匹配人员' : candidates.length ? '自动选择首位人员' : '使用边界演示数据' }}</option>
              <option v-for="item in candidates" :key="item.personKey" :value="item.personKey">
                {{ item.label }}
              </option>
            </select>
          </label>
        </div>

        <div class="proof-stage">
          <div v-if="previewLoading" class="proof-loading">正在生成预览…</div>
          <div v-else-if="noMatchingCandidates" class="proof-loading">未找到匹配人员</div>
          <img v-else-if="previewUrl" :src="previewUrl" alt="名牌实际效果预览" />
          <div v-else class="proof-loading">暂时无法显示预览</div>
        </div>
        <footer>
          <span>屏幕预览会按比例缩小；最终文件为1063×1535 px PNG。</span>
          <button type="button" @click="closePreview">完成预览</button>
        </footer>
      </section>
    </div>
  </section>
  <EventStaffPanel
    v-if="eventId"
    :event-id="eventId"
    :open="showStaffManager"
    @close="showStaffManager = false"
    @changed="loadTemplates"
  />
</template>

<style scoped>
.badge-press-panel {
  --press-ink: #14213d;
  --press-blue: #2457a7;
  --press-cyan: #55c7d9;
  --press-line: #cfdae9;
  margin-top: 1rem;
  border: 1px solid var(--press-line);
  border-radius: 15px;
  overflow: hidden;
  background: #fff;
  color: var(--press-ink);
  box-shadow: 0 14px 36px rgba(20, 33, 61, .08);
}
.press-header { padding: 1.2rem 1.25rem; display: flex; justify-content: space-between; gap: 1.5rem; align-items: center; flex-wrap: wrap; background: linear-gradient(115deg, #f9fbff 0 68%, #eaf6fa 68%); border-bottom: 1px solid var(--press-line); }
.press-title-block h3 { margin: 0; font-size: clamp(1.35rem, 2.5vw, 1.8rem); letter-spacing: -.03em; }
.press-title-block p { margin: .3rem 0 0; color: #63728a; font-size: .78rem; }
.template-actions { display: flex; flex-wrap: wrap; gap: .6rem; }
.download-guide.use-default { background: var(--press-blue); color: white; border-color: var(--press-blue); }
.download-guide.use-default:hover:not(:disabled) { background: #163f81; }
.download-guide { min-height: 42px; border: 1px solid #b7c6da; border-radius: 9px; padding: 0 .8rem; display: inline-flex; align-items: center; justify-content: center; gap: .45rem; background: #fff; color: var(--press-blue); font-weight: 650; cursor: pointer; }
.download-guide:hover:not(:disabled) { background: #eef7ff; }
.download-guide:disabled { opacity: .55; cursor: wait; }
.panel-state { padding: 2rem; display: flex; align-items: center; justify-content: center; gap: .7rem; color: #52627a; }
.role-plate-grid { padding: 1rem; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .8rem; background: #f2f5f9; }
.role-plate { min-width: 0; border: 1px solid #d7e0ec; border-radius: 11px; overflow: hidden; background: #fff; box-shadow: 0 6px 14px rgba(20, 33, 61, .04); }
.organizer-plate { grid-column: 1 / -1; border-color: #aacadb; }
.plate-body { min-width: 0; height: 100%; padding: .95rem; display: flex; flex-direction: column; gap: .65rem; }
.plate-heading { display: flex; justify-content: space-between; align-items: start; gap: .75rem; }
.plate-heading p { margin: 0; color: #53627a; font-size: .78rem; }
.plate-heading strong { display: block; margin-top: .18rem; font-size: 1.35rem; }
.role-plate.ready .plate-heading svg { color: #16936b; }
.role-plate:not(.ready) .plate-heading svg { color: #d97706; }
.plate-meta { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: .25rem .8rem; color: #67758a; font-size: .7rem; overflow-wrap: anywhere; }
.plate-meta p { grid-column: 1 / -1; margin: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: #293a55; font-weight: 650; }
.plate-warning { margin: 0; font-size: .78rem; font-weight: 650; color: #a16207; }
.hidden-file { display: none; }
.plate-actions { margin-top: auto; display: flex; flex-wrap: wrap; gap: .5rem; }
.plate-actions button { min-height: 34px; border-radius: 8px; padding: 0 .72rem; display: inline-flex; align-items: center; justify-content: center; gap: .35rem; font-weight: 650; cursor: pointer; }
.plate-upload { border: 0; background: var(--press-blue); color: #fff; }
.plate-preview { border: 1px solid #b7c6da; background: #fff; color: var(--press-blue); }
.plate-actions button:disabled { opacity: .45; cursor: not-allowed; }
.press-footer { padding: 1rem 1.15rem; display: flex; justify-content: space-between; align-items: start; gap: .8rem 1.3rem; border-top: 1px solid var(--press-line); }
.export-cluster { min-width: 0; }
.export-cluster .export-note { margin: .4rem 0 0; color: #52627a; font-size: .78rem; line-height: 1.45; }
.full-export { text-align: right; }
.export-actions { display: flex; align-items: start; gap: .55rem; }
.export-cluster button { min-height: 42px; border: 1px solid #172b4d; border-radius: 9px; padding: 0 .85rem; display: inline-flex; align-items: center; justify-content: center; gap: .5rem; background: #172b4d; color: #fff; font-weight: 720; cursor: pointer; white-space: nowrap; }
.export-cluster .export-secondary, .export-actions select { border: 1px solid #b7c6da; background: #fff; color: var(--press-blue); }
.export-actions select { min-height: 42px; min-width: 0; max-width: min(280px, 100%); border-radius: 9px; padding: 0 .55rem; color: var(--press-ink); font: inherit; text-overflow: ellipsis; }
.export-cluster button:disabled, .export-actions select:disabled { opacity: .55; cursor: not-allowed; }
.press-task { display: flex; justify-content: space-between; align-items: center; gap: .65rem; padding: .75rem 1.15rem; border-top: 1px solid var(--press-line); background: #f9fbff; }
.press-task > div { min-width: 0; }
.press-task p { margin: 0; overflow-wrap: anywhere; }
.press-task-file { font-size: .85rem; font-weight: 650; }
.press-task .press-task-status { margin-top: .2rem; color: #52627a; font-size: .78rem; }
.press-task button { flex: 0 0 auto; }
.proof-overlay { position: fixed; inset: 0; z-index: var(--z-modal, 1000); padding: 1rem; display: grid; place-items: center; background: rgba(9, 18, 35, .68); backdrop-filter: blur(7px); }
.proof-dialog { width: min(980px, 100%); max-height: calc(100vh - 2rem); overflow: auto; border: 1px solid rgba(255,255,255,.38); border-radius: 16px; background: #f4f7fb; box-shadow: 0 28px 80px rgba(0,0,0,.35); }
.proof-dialog > header { position: sticky; top: 0; z-index: 2; padding: 1rem 1.15rem; display: flex; justify-content: space-between; gap: 1rem; background: rgba(255,255,255,.94); border-bottom: 1px solid var(--press-line); backdrop-filter: blur(12px); }
.proof-dialog > header h3 { margin: 0; font-size: 1.2rem; }
.proof-close { width: 36px; height: 36px; border: 1px solid #cbd5e1; border-radius: 50%; display: grid; place-items: center; background: #fff; color: #334155; cursor: pointer; }
.proof-role-tabs { padding: .75rem 1rem 0; display: flex; gap: .4rem; overflow-x: auto; }
.proof-role-tabs button { min-height: 34px; border: 1px solid #cbd5e1; border-radius: 999px; padding: 0 .8rem; background: #fff; color: #52627a; font-weight: 650; cursor: pointer; white-space: nowrap; }
.proof-role-tabs button.active { border-color: var(--press-blue); background: var(--press-blue); color: #fff; }
.proof-role-tabs button:disabled { opacity: .38; cursor: not-allowed; }
.proof-controls { padding: .8rem 1rem; display: grid; grid-template-columns: 1.2fr 1fr; gap: .8rem; }
.proof-controls label > span { display: block; margin-bottom: .35rem; color: #5f6e84; font-size: .72rem; font-weight: 650; }
.proof-controls input,.proof-controls select { width: 100%; min-height: 40px; border: 1px solid #c7d2e1; border-radius: 8px; padding: 0 .7rem; background: #fff; color: #1e293b; }
.proof-search { display: grid; grid-template-columns: 1fr auto; }
.proof-search input { border-radius: 8px 0 0 8px; }
.proof-search button { border: 0; border-radius: 0 8px 8px 0; padding: 0 .8rem; display: inline-flex; align-items: center; gap: .35rem; background: #dce9f7; color: #244d80; font-weight: 650; cursor: pointer; }
.proof-stage { min-height: 520px; padding: 1rem; display: grid; place-items: center; background-color: #dfe5ec; background-image: linear-gradient(45deg,#d4dbe4 25%,transparent 25%),linear-gradient(-45deg,#d4dbe4 25%,transparent 25%),linear-gradient(45deg,transparent 75%,#d4dbe4 75%),linear-gradient(-45deg,transparent 75%,#d4dbe4 75%); background-size: 20px 20px; background-position: 0 0,0 10px,10px -10px,-10px 0; }
.proof-stage img { display: block; width: min(360px, 88vw); height: auto; border-radius: 3px; box-shadow: 0 18px 42px rgba(15,23,42,.28); }
.proof-loading { color: #52627a; font-weight: 650; }
.proof-dialog > footer { padding: .85rem 1rem; display: flex; justify-content: space-between; gap: 1rem; align-items: center; background: #fff; color: #64748b; font-size: .75rem; }
.proof-dialog > footer button { min-height: 38px; border: 0; border-radius: 8px; padding: 0 1rem; background: var(--press-blue); color: #fff; font-weight: 680; cursor: pointer; }
button:focus-visible,input:focus-visible,select:focus-visible { outline: 3px solid rgba(85,199,217,.45); outline-offset: 2px; }
@media (max-width: 720px) {
  .press-footer { align-items: stretch; flex-direction: column; }
  .role-plate-grid { grid-template-columns: 1fr; padding: .7rem; }
  .full-export { text-align: left; }
  .export-actions { display: grid; grid-template-columns: minmax(0, 1fr) auto; }
  .export-actions select { width: 100%; max-width: none; }
  .export-cluster button { width: 100%; justify-content: center; }
  .proof-controls { grid-template-columns: 1fr; }
  .proof-stage { min-height: 430px; }
  .proof-dialog > footer { align-items: stretch; flex-direction: column; }
}
@media (max-width: 480px) {
  .press-header { background: #f9fbff; }
}
@media (prefers-reduced-motion: reduce) {
  * { scroll-behavior: auto !important; }
}
</style>
