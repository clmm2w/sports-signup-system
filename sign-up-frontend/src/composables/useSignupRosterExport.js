import { ref } from 'vue'
import { signupApi } from '../utils/api'
import { useDownloadProgress } from './useDownloadProgress'

const EXPORTABLE_ROSTER_STATUSES = new Set(['pending', 'approved', 'rejected'])

export function canExportSignupRoster(signup) {
  return Boolean(signup?.id) && EXPORTABLE_ROSTER_STATUSES.has(signup.status)
}

function parseFileName(response, fallback) {
  const contentDisposition = response.headers?.get?.('content-disposition') ||
    response.headers?.['content-disposition'] ||
    response.headers?.['Content-Disposition']
  if (!contentDisposition) return fallback

  let match = contentDisposition.match(/filename\*=UTF-8''([^;]+)/)
  if (match) return decodeURIComponent(match[1])
  match = contentDisposition.match(/filename="([^"]+)"/) || contentDisposition.match(/filename=([^;]+)/)
  return match ? decodeURIComponent(match[1]) : fallback
}

function downloadBlob(response, fileName) {
  const url = window.URL.createObjectURL(response.data)
  const link = document.createElement('a')
  link.href = url
  link.setAttribute('download', fileName)
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.URL.revokeObjectURL(url)
}

async function parseBlobMessage(blob) {
  try {
    const text = await blob.text()
    if (!text) return ''
    try {
      return JSON.parse(text).message || text
    } catch {
      return text
    }
  } catch {
    return ''
  }
}

async function getBlobErrorMessage(error) {
  const blob = error?.response?.data || error?.original?.response?.data
  if (blob instanceof Blob) return parseBlobMessage(blob)
  return error?.message || ''
}

export function useSignupRosterExport() {
  const exportingSignupId = ref(null)
  const {
    percent: rosterExportProgress,
    label: rosterExportProgressLabel,
    start: startRosterProgress,
    onDownloadProgress: updateRosterProgress,
    finish: finishRosterProgress,
    fail: failRosterProgress,
  } = useDownloadProgress('正在生成')

  function isExportingRoster(signupId) {
    return exportingSignupId.value === Number(signupId)
  }

  async function exportSignupRoster(signup, showToast) {
    if (!canExportSignupRoster(signup)) {
      showToast('当前报名状态不可导出名单', 'warning')
      return
    }

    const signupId = Number(signup.id)
    if (exportingSignupId.value !== null) return
    exportingSignupId.value = signupId
    startRosterProgress()

    try {
      const response = await signupApi.exportRoster(signupId, updateRosterProgress)
      const blob = response?.data
      const contentType = String(response?.headers?.get?.('content-type') ||
        response?.headers?.['content-type'] || blob?.type || '').toLowerCase()
      if (!(blob instanceof Blob) || blob.size === 0) {
        throw new Error('导出的报名名单为空')
      }
      if (contentType.includes('text/plain') || contentType.includes('application/json')) {
        throw new Error(await parseBlobMessage(blob) || '导出报名名单失败')
      }

      const fallbackName = `${signup.eventName || '赛事'}_报名名单.docx`
      downloadBlob(response, parseFileName(response, fallbackName))
      finishRosterProgress()
      showToast('报名名单导出成功', 'success')
    } catch (error) {
      failRosterProgress()
      console.error('导出报名名单失败:', error)
      const message = await getBlobErrorMessage(error)
      showToast(message || '导出报名名单失败，请稍后重试', 'error')
    } finally {
      exportingSignupId.value = null
    }
  }

  return {
    exportingSignupId,
    isExportingRoster,
    rosterExportProgress,
    rosterExportProgressLabel,
    exportSignupRoster
  }
}
