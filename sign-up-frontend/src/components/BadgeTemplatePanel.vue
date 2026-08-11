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
  X,
} from '@lucide/vue'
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

const roles = [
  { key: 'athlete', label: '运动员', mark: 'ATH' },
  { key: 'coach', label: '教练员', mark: 'COA' },
  { key: 'leader', label: '领队', mark: 'LEA' },
  { key: 'staff', label: '工作人员', mark: 'STF' },
]

const loading = ref(false)
const downloadingKit = ref(false)
const uploadingRole = ref('')
const templateStatuses = ref([])
const showPreview = ref(false)
const previewRole = ref('athlete')
const previewLoading = ref(false)
const previewUrl = ref('')
const candidates = ref([])
const selectedPersonKey = ref('')
const candidateKeyword = ref('')

const eventId = computed(() => Number(String(props.event?.id || '').replace('em-', '')))
const statusMap = computed(() => new Map(templateStatuses.value.map(item => [item.role, item])))
const missingRequired = computed(() => templateStatuses.value.filter(
  item => Number(item.participantCount || 0) > 0 && !item.configured
))
const readyToExport = computed(() => templateStatuses.value.length === 4 && missingRequired.value.length === 0)
const hasCompletedExport = computed(() => (
  props.badgeExportTask?.status === 'succeeded'
  && Number(props.badgeExportTask?.eventId) === eventId.value
))
const configuredCount = computed(() => templateStatuses.value.filter(item => item.configured).length)
const totalPeople = computed(() => templateStatuses.value.reduce(
  (sum, item) => sum + Number(item.participantCount || 0),
  0
))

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
  loading.value = true
  try {
    const response = await badgeApi.getTemplates(eventId.value)
    templateStatuses.value = response.data || []
  } catch (error) {
    console.error('加载名牌模板失败:', error)
    showToast(error.message || '加载名牌模板失败', 'error')
  } finally {
    loading.value = false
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
  if (!file || uploadingRole.value) return
  uploadingRole.value = role
  try {
    await inspectImage(file)
    const formData = new FormData()
    formData.append('file', file)
    await badgeApi.uploadTemplate(eventId.value, role, formData)
    await loadTemplates()
    showToast(`${roles.find(item => item.key === role)?.label || role}模板已保存`, 'success')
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

async function loadCandidates() {
  if (!eventId.value || !previewRole.value) return
  try {
    const response = await badgeApi.getPreviewCandidates(eventId.value, previewRole.value, {
      keyword: candidateKeyword.value.trim(),
      page: 1,
      pageSize: 30,
    })
    candidates.value = response.data || []
    if (!candidates.value.some(item => item.personKey === selectedPersonKey.value)) {
      selectedPersonKey.value = candidates.value[0]?.personKey || ''
    }
  } catch (error) {
    candidates.value = []
    showToast(error.message || '加载预览人员失败', 'error')
  }
}

async function loadPreview() {
  previewLoading.value = true
  revokePreviewUrl()
  try {
    const response = await badgeApi.previewTemplate(
      eventId.value,
      previewRole.value,
      selectedPersonKey.value || undefined
    )
    const blob = await requireBlob(response.data, '预览图片为空', 'png')
    previewUrl.value = URL.createObjectURL(blob)
  } catch (error) {
    showToast(error.message || '生成名牌预览失败', 'error')
  } finally {
    previewLoading.value = false
  }
}

async function openPreview(role) {
  if (!statusFor(role).configured) {
    showToast('请先上传该角色模板', 'warning')
    return
  }
  previewRole.value = role
  selectedPersonKey.value = ''
  candidateKeyword.value = ''
  showPreview.value = true
  await loadCandidates()
  await loadPreview()
}

async function switchPreviewRole(role) {
  if (!statusFor(role).configured || previewRole.value === role) return
  previewRole.value = role
  selectedPersonKey.value = ''
  candidateKeyword.value = ''
  await loadCandidates()
  await loadPreview()
}

async function searchCandidates() {
  await loadCandidates()
  await loadPreview()
}

async function changeCandidate() {
  await loadPreview()
}

function closePreview() {
  showPreview.value = false
  revokePreviewUrl()
}

function requestExport() {
  if (!readyToExport.value) {
    const names = missingRequired.value.map(item => `${item.roleLabel}（${item.participantCount}人）`)
    showToast(`请先补齐：${names.join('、')}`, 'warning')
    return
  }
  emit('export')
}

function requestDownload() {
  emit('download')
}

watch(eventId, () => {
  closePreview()
  loadTemplates()
}, { immediate: true })

onBeforeUnmount(revokePreviewUrl)
</script>

<template>
  <section id="badge-template-panel" class="badge-press-panel" aria-labelledby="badge-template-title">
    <header class="press-header">
      <div class="press-title-block">
        <p class="press-kicker">名牌印前工作台 · 90 × 130 mm</p>
        <h3 id="badge-template-title">模板、预览与导出</h3>
      </div>
      <div class="press-proof" aria-label="名牌模板准备进度">
        <span>{{ configuredCount }}/4</span>
        <small>角色模板</small>
        <strong>{{ totalPeople }}</strong>
        <small>待生成名牌</small>
      </div>
    </header>

    <div class="workflow-strip" aria-label="名牌模板流程">
      <button
        type="button"
        class="workflow-step download-step"
        title="下载名牌尺寸、留白区域和效果示例"
        :disabled="downloadingKit"
        @click="downloadKit"
      >
        <span class="step-index">01</span>
        <span>
          <strong>{{ downloadingKit ? '正在准备指引' : '下载设计指引' }}</strong>
          <small>点击下载尺寸与留白规范</small>
        </span>
        <Download :size="18" aria-hidden="true" />
      </button>
      <div class="workflow-step">
        <span class="step-index">02</span>
        <span><strong>上传角色背景</strong><small>PNG/JPG，固定比例</small></span>
        <UploadCloud :size="18" aria-hidden="true" />
      </div>
      <div class="workflow-step">
        <span class="step-index">03</span>
        <span><strong>选择人员预览</strong><small>检查真实姓名与单位</small></span>
        <Eye :size="18" aria-hidden="true" />
      </div>
      <div class="workflow-step">
        <span class="step-index">04</span>
        <span><strong>批量导出</strong><small>生成PNG压缩包</small></span>
        <Printer :size="18" aria-hidden="true" />
      </div>
    </div>

    <div v-if="loading" class="panel-state">正在读取模板状态…</div>
    <div v-else class="role-plate-grid">
      <article
        v-for="role in roles"
        :key="role.key"
        class="role-plate"
        :class="{ ready: statusFor(role.key).configured, required: statusFor(role.key).participantCount > 0 }"
      >
        <div class="plate-rail">
          <span>{{ role.mark }}</span>
          <small>V{{ statusFor(role.key).version || '—' }}</small>
        </div>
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
            <span>{{ formatSize(statusFor(role.key).fileSize) }} · {{ statusFor(role.key).uploaderName || '未知上传人' }}</span>
            <span>{{ formatTime(statusFor(role.key).uploadedAt) }}</span>
          </div>
          <div v-else class="plate-empty">
            <span>{{ statusFor(role.key).participantCount > 0 ? '导出前必须上传' : '当前暂无该角色人员' }}</span>
            <small>背景会统一归一化为1063×1535 px</small>
          </div>

          <input
            :id="`badge-template-file-${role.key}`"
            class="hidden-file"
            type="file"
            accept=".png,.jpg,.jpeg,image/png,image/jpeg"
            @change="onFileChange(role.key, $event)"
          />
          <div class="plate-actions">
            <button type="button" class="plate-upload" :disabled="Boolean(uploadingRole)" @click="openUpload(role.key)">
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
          </div>
        </div>
      </article>
    </div>

    <div class="press-footer">
      <div class="export-cluster">
        <p v-if="missingRequired.length">
          待补齐：{{ missingRequired.map(item => `${item.roleLabel} ${item.participantCount}人`).join('、') }}
        </p>
        <p v-else>实际有人角色已配齐，可生成 {{ totalPeople }} 张名牌</p>
        <div class="export-actions">
          <button
            v-if="hasCompletedExport"
            type="button"
            class="export-download"
            :disabled="badgeExporting"
            @click="requestDownload"
          >
            <Download :size="18" />下载上次结果
          </button>
          <button type="button" :disabled="badgeExporting || !readyToExport" @click="requestExport">
            <Printer :size="18" />
            {{ badgeExporting ? badgeExportLabel : hasCompletedExport ? '重新生成名牌' : '导出全部名牌' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="showPreview" class="proof-overlay" @click.self="closePreview">
      <section class="proof-dialog" role="dialog" aria-modal="true" aria-labelledby="proof-title">
        <header>
          <div>
            <p>PRINT PREVIEW · 实际数据预览</p>
            <h3 id="proof-title">{{ event?.name }}名牌预览</h3>
          </div>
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
                placeholder="输入姓名或单位"
                @keyup.enter="searchCandidates"
              />
              <button type="button" @click="searchCandidates"><Search :size="17" />查询</button>
            </div>
          </label>
          <label>
            <span>预览人员</span>
            <select v-model="selectedPersonKey" @change="changeCandidate">
              <option value="">{{ candidates.length ? '自动选择首位人员' : '使用边界演示数据' }}</option>
              <option v-for="item in candidates" :key="item.personKey" :value="item.personKey">
                {{ item.label }}
              </option>
            </select>
          </label>
        </div>

        <div class="proof-stage">
          <div v-if="previewLoading" class="proof-loading">正在生成预览…</div>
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
</template>

<style scoped>
.badge-press-panel {
  --press-ink: #14213d;
  --press-blue: #2457a7;
  --press-cyan: #55c7d9;
  --press-paper: #f7f9fc;
  --press-line: #cfdae9;
  margin-top: 1rem;
  border: 1px solid var(--press-line);
  border-radius: 15px;
  overflow: hidden;
  background: #fff;
  color: var(--press-ink);
  box-shadow: 0 14px 36px rgba(20, 33, 61, .08);
}
.press-header { padding: 1.2rem 1.25rem; display: flex; justify-content: space-between; gap: 1.5rem; align-items: end; background: linear-gradient(115deg, #f9fbff 0 68%, #eaf6fa 68%); border-bottom: 1px solid var(--press-line); }
.press-kicker { margin: 0 0 .35rem; font: 750 .72rem/1.2 ui-monospace, SFMono-Regular, Menlo, monospace; letter-spacing: .1em; color: var(--press-blue); }
.press-title-block h3 { margin: 0; font-size: clamp(1.35rem, 2.5vw, 1.8rem); letter-spacing: -.03em; }
.press-proof { display: grid; grid-template-columns: auto auto; align-items: baseline; gap: .1rem .45rem; min-width: 175px; padding-left: 1.1rem; border-left: 3px solid var(--press-cyan); }
.press-proof span,.press-proof strong { font: 780 1.35rem/1 ui-monospace, SFMono-Regular, Menlo, monospace; color: var(--press-blue); }
.press-proof small { color: #63728a; font-size: .72rem; }
.workflow-strip { display: grid; grid-template-columns: repeat(4, 1fr); border-bottom: 1px solid var(--press-line); background: var(--press-paper); }
.workflow-step { min-height: 74px; border: 0; border-right: 1px solid var(--press-line); padding: .75rem; display: grid; grid-template-columns: auto 1fr auto; align-items: center; gap: .7rem; background: transparent; color: var(--press-ink); text-align: left; }
.workflow-step:last-child { border-right: 0; }
.download-step { cursor: pointer; }
.download-step:hover { background: #eef7ff; }
.step-index { font: 750 .7rem/1 ui-monospace, SFMono-Regular, Menlo, monospace; color: #8a99ad; }
.workflow-step strong,.workflow-step small { display: block; }
.workflow-step strong { font-size: .84rem; }
.workflow-step small { margin-top: .2rem; color: #718096; font-size: .68rem; }
.workflow-step svg { color: var(--press-blue); }
.panel-state { padding: 2rem; text-align: center; color: #64748b; }
.role-plate-grid { padding: 1rem; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .8rem; background: #f2f5f9; }
.role-plate { min-width: 0; border: 1px solid #d7e0ec; border-radius: 11px; display: grid; grid-template-columns: 58px 1fr; overflow: hidden; background: #fff; box-shadow: 0 6px 14px rgba(20, 33, 61, .04); }
.plate-rail { padding: .9rem .55rem; display: flex; flex-direction: column; justify-content: space-between; align-items: center; background: #e7ecf4; color: #5f6e84; }
.role-plate.ready .plate-rail { background: var(--press-blue); color: #fff; }
.plate-rail span { writing-mode: vertical-rl; font: 780 .72rem/1 ui-monospace, SFMono-Regular, Menlo, monospace; letter-spacing: .14em; }
.plate-rail small { font: 700 .64rem/1 ui-monospace, SFMono-Regular, Menlo, monospace; }
.plate-body { min-width: 0; padding: .95rem; }
.plate-heading { display: flex; justify-content: space-between; align-items: start; gap: .75rem; }
.plate-heading p { margin: 0; color: #53627a; font-size: .78rem; }
.plate-heading strong { display: block; margin-top: .18rem; font-size: 1.35rem; }
.role-plate.ready .plate-heading svg { color: #16936b; }
.role-plate:not(.ready) .plate-heading svg { color: #d97706; }
.plate-meta { min-height: 76px; margin-top: .65rem; display: grid; grid-template-columns: 1fr 1fr; gap: .25rem .8rem; color: #67758a; font-size: .7rem; }
.plate-meta p { grid-column: 1 / -1; margin: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: #293a55; font-weight: 650; }
.plate-empty { min-height: 76px; margin-top: .65rem; display: flex; flex-direction: column; justify-content: center; color: #69788d; }
.plate-empty span { font-weight: 650; color: #a16207; }
.plate-empty small { margin-top: .25rem; }
.hidden-file { display: none; }
.plate-actions { margin-top: .65rem; display: flex; gap: .5rem; }
.plate-actions button { min-height: 34px; border-radius: 8px; padding: 0 .72rem; display: inline-flex; align-items: center; justify-content: center; gap: .35rem; font-weight: 650; cursor: pointer; }
.plate-upload { border: 0; background: var(--press-blue); color: #fff; }
.plate-preview { border: 1px solid #b7c6da; background: #fff; color: var(--press-blue); }
.plate-actions button:disabled { opacity: .45; cursor: not-allowed; }
.press-footer { padding: 1rem 1.15rem; display: flex; justify-content: flex-end; gap: 1rem; align-items: center; border-top: 1px solid var(--press-line); }
.export-cluster { text-align: right; }
.export-cluster p { margin: 0 0 .45rem; color: #64748b; font-size: .72rem; }
.export-actions { display: flex; justify-content: flex-end; gap: .55rem; }
.export-cluster button { min-height: 42px; border: 0; border-radius: 9px; padding: 0 1rem; display: inline-flex; align-items: center; gap: .5rem; background: #172b4d; color: #fff; font-weight: 720; cursor: pointer; }
.export-cluster .export-download { border: 1px solid #b7c6da; background: #fff; color: var(--press-blue); }
.export-cluster button:disabled { background: #a8b2c1; cursor: not-allowed; }
.proof-overlay { position: fixed; inset: 0; z-index: var(--z-modal, 1000); padding: 1rem; display: grid; place-items: center; background: rgba(9, 18, 35, .68); backdrop-filter: blur(7px); }
.proof-dialog { width: min(980px, 100%); max-height: calc(100vh - 2rem); overflow: auto; border: 1px solid rgba(255,255,255,.38); border-radius: 16px; background: #f4f7fb; box-shadow: 0 28px 80px rgba(0,0,0,.35); }
.proof-dialog > header { position: sticky; top: 0; z-index: 2; padding: 1rem 1.15rem; display: flex; justify-content: space-between; gap: 1rem; background: rgba(255,255,255,.94); border-bottom: 1px solid var(--press-line); backdrop-filter: blur(12px); }
.proof-dialog > header p { margin: 0 0 .2rem; font: 750 .65rem/1 ui-monospace, SFMono-Regular, Menlo, monospace; letter-spacing: .1em; color: var(--press-blue); }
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
@media (max-width: 900px) {
  .workflow-strip { grid-template-columns: repeat(2, 1fr); }
  .workflow-step:nth-child(2) { border-right: 0; }
  .workflow-step:nth-child(-n+2) { border-bottom: 1px solid var(--press-line); }
}
@media (max-width: 720px) {
  .press-header,.press-footer { align-items: stretch; flex-direction: column; }
  .press-proof { border-left: 0; border-top: 3px solid var(--press-cyan); padding: .7rem 0 0; }
  .role-plate-grid { grid-template-columns: 1fr; padding: .7rem; }
  .export-cluster { text-align: left; }
  .export-actions { flex-direction: column; }
  .export-cluster button { width: 100%; justify-content: center; }
  .proof-controls { grid-template-columns: 1fr; }
  .proof-stage { min-height: 430px; }
  .proof-dialog > footer { align-items: stretch; flex-direction: column; }
}
@media (max-width: 480px) {
  .workflow-strip { grid-template-columns: 1fr; }
  .workflow-step { border-right: 0; border-bottom: 1px solid var(--press-line); }
  .workflow-step:nth-child(3) { border-bottom: 1px solid var(--press-line); }
  .press-header { background: #f9fbff; }
}
@media (prefers-reduced-motion: reduce) {
  * { scroll-behavior: auto !important; }
}
</style>
