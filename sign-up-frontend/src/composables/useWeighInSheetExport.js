import { eventApi } from '../utils/api'
import { useDownloadProgress } from './useDownloadProgress'

export function useWeighInSheetExport() {
  const {
    active: weighInSheetExporting,
    label: weighInSheetExportProgressLabel,
    start,
    onDownloadProgress,
    finish,
    fail,
  } = useDownloadProgress('正在生成称重表')

  function parseFileName(response, fallback) {
    const contentDisposition = response.headers?.get?.('content-disposition') ||
      response.headers?.['content-disposition'] ||
      response.headers?.['Content-Disposition']
    if (!contentDisposition) return fallback

    const encoded = contentDisposition.match(/filename\*=UTF-8''([^;]+)/)
    if (encoded) return decodeURIComponent(encoded[1])
    const plain = contentDisposition.match(/filename="([^"]+)"/) ||
      contentDisposition.match(/filename=([^;]+)/)
    return plain ? decodeURIComponent(plain[1]) : fallback
  }

  function downloadBlob(response, fileName) {
    const url = window.URL.createObjectURL(response.data)
    const link = document.createElement('a')
    link.href = url
    link.download = fileName
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
  }

  async function readErrorMessage(error) {
    const blob = error?.response?.data || error?.original?.response?.data
    if (!(blob instanceof Blob)) return error?.message || ''
    try {
      return (await blob.text()).trim()
    } catch {
      return error?.message || ''
    }
  }

  async function exportWeighInSheet(eventId, event, showToast) {
    if (weighInSheetExporting.value) return
    if (!eventId) {
      showToast('请先选择赛事', 'error')
      return
    }

    start()
    try {
      const response = await eventApi.exportWeighInSheet(eventId, onDownloadProgress)
      downloadBlob(response, parseFileName(response, `${event?.name || '赛事'}_称重表.xlsx`))
      finish()
      showToast('称重表导出成功', 'success')
    } catch (error) {
      fail()
      console.error('导出称重表失败:', error)
      const status = error?.response?.status || error?.original?.response?.status
      const message = await readErrorMessage(error)
      if (status === 404) {
        showToast(message || '该赛事暂无可导出的称重运动员', 'warning')
      } else if (status === 409) {
        showToast(message || '称重运动员资料不完整，请补全后重试', 'warning')
      } else {
        showToast(message || '导出称重表失败，请稍后重试', 'error')
      }
    }
  }

  return {
    exportWeighInSheet,
    weighInSheetExporting,
    weighInSheetExportProgressLabel,
  }
}
