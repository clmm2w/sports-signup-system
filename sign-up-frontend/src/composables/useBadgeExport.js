import { badgeApi } from '../utils/api'

function normalizeEventId(eventId) {
  return typeof eventId === 'string' ? eventId.replace('em-', '') : eventId
}

function parseFileName(response, fallback) {
  let fileName = fallback
  const contentDisposition = response.headers?.get?.('content-disposition') ||
    response.headers?.['content-disposition'] ||
    response.headers?.['Content-Disposition']

  if (contentDisposition) {
    let match = contentDisposition.match(/filename\*=UTF-8''([^;]+)/)
    if (match) {
      fileName = decodeURIComponent(match[1])
    } else {
      match = contentDisposition.match(/filename="([^"]+)"/) || contentDisposition.match(/filename=([^;]+)/)
      if (match) fileName = decodeURIComponent(match[1])
    }
  }
  return fileName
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
      const json = JSON.parse(text)
      return json.message || text
    } catch {
      return text
    }
  } catch {
    return ''
  }
}

async function getDownloadErrorMessage(response) {
  const blob = response?.data
  if (!(blob instanceof Blob)) return ''
  const contentType = String(response.headers?.['content-type'] || blob.type || '').toLowerCase()
  if (contentType.includes('application/json') || contentType.includes('text/plain')) {
    return await parseBlobMessage(blob)
  }
  return ''
}

async function getBlobErrorMessage(error) {
  const blob = error?.response?.data || error?.original?.response?.data
  if (blob instanceof Blob) return parseBlobMessage(blob)
  return error?.message || ''
}

export function useBadgeExport() {
  async function exportBadges({ eventId, signupIds = [], roles = undefined }, showToast) {
    const normalizedEventId = normalizeEventId(eventId)
    if (!normalizedEventId) {
      showToast('请先选择赛事', 'error')
      return
    }

    try {
      const response = await badgeApi.exportBadges({
        eventId: Number(normalizedEventId),
        signupIds: signupIds.map(id => Number(id)).filter(Number.isFinite),
        roles
      })
      const errorMessage = await getDownloadErrorMessage(response)
      if (errorMessage) {
        showToast(errorMessage, 'error')
        return
      }
      const fileName = parseFileName(response, '名牌.zip')
      downloadBlob(response, fileName)
      showToast('名牌导出成功', 'success')
    } catch (error) {
      console.error('导出名牌失败:', error)
      const message = await getBlobErrorMessage(error)
      showToast(message || '导出名牌失败，请稍后重试', 'error')
    }
  }

  return {
    exportBadges
  }
}
