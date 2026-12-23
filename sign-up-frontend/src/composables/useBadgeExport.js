import { computed, ref } from 'vue'
import { badgeApi } from '../utils/api'

const STORAGE_KEY = 'badge_export_task_id'
const ACTIVE_STATUSES = new Set(['queued', 'running'])
const POLL_INTERVAL = 2000

const badgeExportTask = ref(null)
const submitting = ref(false)
let pollTimer = null
let restoreStarted = false
let toastHandler = null
let consecutivePollErrors = 0
const downloadedTaskIds = new Set()
const autoDownloadTaskIds = new Set()

const badgeExporting = computed(() => submitting.value || ACTIVE_STATUSES.has(badgeExportTask.value?.status))

const STAGE_LABELS = {
  queued: '名牌导出排队中',
  preparing: '正在准备名牌',
  downloading_photos: '正在下载照片',
  rendering: '正在生成名牌',
  uploading: '正在上传压缩包，请稍候',
  completed: '名牌已生成',
  failed: '名牌生成失败',
  expired: '名牌文件已过期'
}

const badgeExportLabel = computed(() => {
  const task = badgeExportTask.value
  if (!task) return '导出全部名牌'
  if (task.status === 'succeeded') return '再次下载名牌'
  if (task.status === 'failed' || task.status === 'expired') return '重新导出名牌'
  const stage = STAGE_LABELS[task.stage] || '正在生成名牌'
  return `${stage} ${Number(task.progress || 0)}%`
})

function normalizeEventId(eventId) {
  const value = typeof eventId === 'string' ? eventId.replace('em-', '') : eventId
  const number = Number(value)
  return Number.isFinite(number) && number > 0 ? number : null
}

function normalizeRequest({ eventId, signupIds = [], roles, eventStaffRoleId }) {
  return {
    eventId: normalizeEventId(eventId),
    signupIds: signupIds.map(Number).filter(Number.isFinite),
    roles,
    eventStaffRoleId,
  }
}

function saveTask(task) {
  badgeExportTask.value = task || null
  if (task?.id) localStorage.setItem(STORAGE_KEY, task.id)
}

function clearPollTimer() {
  if (pollTimer) window.clearTimeout(pollTimer)
  pollTimer = null
}

function nativeDownload(url) {
  const link = document.createElement('a')
  link.href = url
  link.rel = 'noopener'
  document.body.appendChild(link)
  link.click()
  link.remove()
}

async function downloadTask(task, force = false) {
  if (!task?.id || task.status !== 'succeeded') return
  if (!force && downloadedTaskIds.has(task.id)) return
  const response = await badgeApi.getDownloadUrl(task.id)
  if (!response.data?.url) throw new Error('未获取到名牌下载地址')
  downloadedTaskIds.add(task.id)
  nativeDownload(response.data.url)
  toastHandler?.('名牌已生成，正在下载', 'success')
}

function finishPolling(task) {
  clearPollTimer()
  if (task.status === 'succeeded') {
    if (autoDownloadTaskIds.delete(task.id)) {
      downloadTask(task).catch(error => {
        console.error('下载名牌失败:', error)
        toastHandler?.(error.message || '下载名牌失败，请重试', 'error')
      })
    }
    return
  }
  localStorage.removeItem(STORAGE_KEY)
  if (task.status === 'failed') {
    toastHandler?.(task.errorMessage || '名牌生成失败，请重试', 'error')
  }
}

async function pollTask(taskId) {
  clearPollTimer()
  try {
    const response = await badgeApi.getExport(taskId)
    const task = response.data
    consecutivePollErrors = 0
    saveTask(task)
    if (!ACTIVE_STATUSES.has(task.status)) {
      finishPolling(task)
      return
    }
  } catch (error) {
    consecutivePollErrors += 1
    console.error('查询名牌导出进度失败:', error)
    if (consecutivePollErrors === 5) {
      toastHandler?.('暂时无法查询名牌进度，任务仍会在后台继续', 'error')
    }
  }
  const nextPollDelay = consecutivePollErrors >= 5 ? 10000 : POLL_INTERVAL
  pollTimer = window.setTimeout(() => pollTask(taskId), nextPollDelay)
}

async function restoreLastTask() {
  if (restoreStarted) return
  restoreStarted = true
  const taskId = localStorage.getItem(STORAGE_KEY)
  if (!taskId) return
  try {
    const response = await badgeApi.getExport(taskId)
    saveTask(response.data)
    if (ACTIVE_STATUSES.has(response.data?.status)) {
      pollTask(taskId)
    } else {
      finishPolling(response.data)
    }
  } catch {
    localStorage.removeItem(STORAGE_KEY)
  }
}

export function useBadgeExport() {
  restoreLastTask()

  async function exportBadges(request, showToast) {
    if (submitting.value) return
    toastHandler = showToast
    const payload = normalizeRequest(request)
    if (!payload.eventId) {
      showToast('请先选择赛事', 'error')
      return
    }

    submitting.value = true
    try {
      const response = await badgeApi.createExport(payload)
      const task = response.data
      saveTask(task)
      if (task.status === 'succeeded') {
        await downloadTask(task, true)
        return
      }
      autoDownloadTaskIds.add(task.id)
      showToast(`已提交后台生成，共 ${task.totalBadges || 0} 张名牌`, 'success')
      pollTask(task.id)
    } catch (error) {
      console.error('提交名牌导出失败:', error)
      showToast(error.message || '提交名牌导出失败，请稍后重试', 'error')
    } finally {
      submitting.value = false
    }
  }

  async function downloadCurrentBadges(showToast) {
    toastHandler = showToast
    try {
      await downloadTask(badgeExportTask.value, true)
    } catch (error) {
      showToast(error.message || '下载名牌失败，请重试', 'error')
    }
  }

  return {
    exportBadges,
    downloadCurrentBadges,
    badgeExportTask,
    badgeExporting,
    badgeExportLabel
  }
}
