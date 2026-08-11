import { ref } from 'vue'
import { eventUnitParticipationApi } from '../utils/api'
import { useDownloadProgress } from './useDownloadProgress'

const INCOMPLETE_SIGNUP_STATES = new Set(['incomplete', 'missed', 'draft', 'withdrawn', 'rejected'])

export function isIncompleteSignupUnit(row) {
  return INCOMPLETE_SIGNUP_STATES.has(row?.formalSignupStatus)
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

export function useIncompleteSignupUnitExport() {
  const exportingIncompleteSignupUnits = ref(false)
  const {
    label: incompleteSignupExportLabel,
    start: startExportProgress,
    onDownloadProgress: updateExportProgress,
    finish: finishExportProgress,
    fail: failExportProgress,
  } = useDownloadProgress('正在生成')

  async function exportIncompleteSignupUnits(event, showToast) {
    if (!event?.id) {
      showToast('请先选择赛事', 'warning')
      return
    }
    if (exportingIncompleteSignupUnits.value) return

    exportingIncompleteSignupUnits.value = true
    startExportProgress()
    try {
      const response = await eventUnitParticipationApi.exportIncompleteSignupUnits(Number(event.id), updateExportProgress)
      const blob = response?.data
      const contentType = String(response?.headers?.get?.('content-type') ||
        response?.headers?.['content-type'] || blob?.type || '').toLowerCase()
      if (!(blob instanceof Blob) || blob.size === 0) {
        throw new Error('导出的单位名单为空')
      }
      if (contentType.includes('text/plain') || contentType.includes('application/json')) {
        throw new Error(await parseBlobMessage(blob) || '导出未完成报名单位名单失败')
      }

      const fallbackName = `${event.name || '赛事'}_未完成报名单位名单.docx`
      downloadBlob(response, parseFileName(response, fallbackName))
      finishExportProgress()
      showToast('未完成报名单位名单导出成功', 'success')
    } catch (error) {
      failExportProgress()
      console.error('导出未完成报名单位名单失败:', error)
      const message = await getBlobErrorMessage(error)
      showToast(message || '导出未完成报名单位名单失败，请稍后重试', 'error')
    } finally {
      exportingIncompleteSignupUnits.value = false
    }
  }

  return {
    exportingIncompleteSignupUnits,
    incompleteSignupExportLabel,
    exportIncompleteSignupUnits
  }
}
