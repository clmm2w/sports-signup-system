import { eventApi } from '../utils/api'

const MAX_REGULATION_SIZE = 50 * 1024 * 1024

export function useEventRegulation() {
  function normalizeEventId(eventId) {
    return typeof eventId === 'string' ? eventId.replace('em-', '') : eventId
  }

  function validateRegulationFile(file) {
    if (!file) return '请选择赛事规程文件'
    if (!/\.(pdf|doc|docx)$/i.test(file.name)) return '赛事规程只支持PDF、DOC、DOCX文件'
    if (file.size > MAX_REGULATION_SIZE) return '赛事规程不能超过50MB'
    return ''
  }

  function formatFileSize(size) {
    const bytes = Number(size)
    if (!Number.isFinite(bytes) || bytes <= 0) return '-'
    if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`
    return `${(bytes / 1024 / 1024).toFixed(1)} MB`
  }

  function formatUploadedAt(value) {
    if (!value) return '-'
    const date = new Date(String(value).replace(' ', 'T'))
    return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN')
  }

  async function uploadRegulation(eventId, file) {
    const error = validateRegulationFile(file)
    if (error) throw new Error(error)
    const formData = new FormData()
    formData.append('file', file)
    const response = await eventApi.uploadRegulation(normalizeEventId(eventId), formData)
    return response.data
  }

  async function previewRegulation(eventId, fileName = '') {
    const response = await eventApi.previewRegulation(normalizeEventId(eventId))
    const blob = response.data
    if (!(blob instanceof Blob) || blob.size === 0) {
      throw new Error('赛事规程文件为空')
    }
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    const isPdf = /\.pdf$/i.test(fileName) || (!fileName && blob.type === 'application/pdf')
    if (isPdf) {
      link.target = '_blank'
      link.rel = 'noopener'
    } else {
      const fallbackExtension = blob.type === 'application/msword' ? 'doc' : 'docx'
      link.download = fileName || `赛事规程.${fallbackExtension}`
    }
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.setTimeout(() => window.URL.revokeObjectURL(url), 60000)
  }

  async function deleteRegulation(eventId) {
    await eventApi.deleteRegulation(normalizeEventId(eventId))
  }

  return {
    validateRegulationFile,
    formatFileSize,
    formatUploadedAt,
    uploadRegulation,
    previewRegulation,
    deleteRegulation,
  }
}
