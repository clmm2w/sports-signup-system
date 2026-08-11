import { eventApi } from '../utils/api'
import { useDownloadProgress } from './useDownloadProgress'

export function useOrderBook() {
  const {
    active: orderBookExporting,
    percent: orderBookExportProgress,
    label: orderBookExportProgressLabel,
    start: startOrderBookProgress,
    onDownloadProgress: updateOrderBookProgress,
    finish: finishOrderBookProgress,
    fail: failOrderBookProgress,
  } = useDownloadProgress('正在生成')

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
        match = contentDisposition.match(/filename="([^"]+)"/)
        if (!match) {
          match = contentDisposition.match(/filename=([^;]+)/)
        }
        if (match) {
          fileName = decodeURIComponent(match[1])
        }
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
    // Give Safari/Edge enough time to hand the Blob URL off to the download manager.
    window.setTimeout(() => window.URL.revokeObjectURL(url), 60000)
  }

  async function getBlobErrorMessage(error) {
    const blob = error?.response?.data || error?.original?.response?.data
    if (blob instanceof Blob) return parseBlobMessage(blob)
    return error?.message || ''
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

  function normalizeExportFormat(format) {
    const text = String(format || 'docx').trim().toLowerCase()
    if (text === 'pdf') return 'pdf'
    if (text === 'word' || text === 'docx') return 'docx'
    return ''
  }

  async function exportGeneratedOrderBook(eventId, showToast, format = 'docx') {
    const normalizedFormat = normalizeExportFormat(format)
    if (!normalizedFormat) {
      showToast('请选择有效的导出格式', 'error')
      return
    }
    if (orderBookExporting.value) return

    startOrderBookProgress()
    try {
      const id = normalizeEventId(eventId)
      const response = await eventApi.exportGeneratedOrderBook(id, normalizedFormat, updateOrderBookProgress)
      const errorMessage = await getDownloadErrorMessage(response)
      if (errorMessage) {
        failOrderBookProgress()
        showToast(errorMessage, 'error')
        return
      }
      const fileName = parseFileName(response, `秩序册.${normalizedFormat === 'pdf' ? 'pdf' : 'docx'}`)
      downloadBlob(response, fileName)
      finishOrderBookProgress()
      showToast('导出成功', 'success')
    } catch (error) {
      failOrderBookProgress()
      console.error('导出秩序册失败:', error)
      const message = await getBlobErrorMessage(error)
      const status = error.response?.status || error.original?.response?.status
      if (status === 404) {
        showToast(message || '该赛事暂无审核通过的报名信息', 'warning')
      } else {
        showToast(message || '导出秩序册失败，请稍后重试', 'error')
      }
    }
  }

  async function importOrderBook(eventId, showToast) {
    return new Promise((resolve) => {
      const input = document.createElement('input')
      input.type = 'file'
      input.accept = '.pdf,.doc,.docx'

      input.onchange = async (e) => {
        const file = e.target.files[0]
        if (!file) {
          resolve(false)
          return
        }

        const fileExtension = file.name.toLowerCase().split('.').pop()
        if (!['pdf', 'doc', 'docx'].includes(fileExtension)) {
          showToast('只支持PDF和Word文件', 'error')
          resolve(false)
          return
        }

        try {
          const id = normalizeEventId(eventId)
          const formData = new FormData()
          formData.append('file', file)

          await eventApi.uploadOrderBook(id, formData)
          showToast('导入成功', 'success')
          resolve(true)
        } catch (error) {
          console.error('导入秩序册失败:', error)
          showToast(error.message || '导入秩序册失败', 'error')
          resolve(false)
        }
      }

      input.click()
    })
  }

  async function exportOrderBook(eventId, showToast) {
    if (orderBookExporting.value) return
    startOrderBookProgress()
    try {
      const id = normalizeEventId(eventId)
      const response = await eventApi.downloadOrderBook(id, updateOrderBookProgress)

      // 获取文件名，从响应头中解析
      const fileName = parseFileName(response, '秩序册')

      // 下载文件
      downloadBlob(response, fileName)

      finishOrderBookProgress()
      showToast('导出成功', 'success')
    } catch (error) {
      failOrderBookProgress()
      console.error('导出秩序册失败:', error)
      if (error.response?.status === 404) {
        showToast('该赛事尚未导入秩序册，请先导入', 'warning')
      } else {
        showToast('导出秩序册失败，请稍后重试', 'error')
      }
    }
  }

  async function deleteOrderBook(eventId, showToast) {
    if (!confirm('确定要删除该赛事的秩序册吗？')) {
      return false
    }

    try {
      const id = normalizeEventId(eventId)
      await eventApi.deleteOrderBook(id)
      showToast('删除成功', 'success')
      return true
    } catch (error) {
      console.error('删除秩序册失败:', error)
      const errMsg = error.message || ''
      if (errMsg.includes('尚未导入') || errMsg.includes('暂无秩序册')) {
        showToast('该赛事尚未导入秩序册', 'warning')
      } else if (errMsg) {
        showToast(`删除失败: ${errMsg}`, 'error')
      } else {
        showToast('删除失败，请稍后重试', 'error')
      }
      return false
    }
  }

  return {
    exportGeneratedOrderBook,
    orderBookExporting,
    orderBookExportProgress,
    orderBookExportProgressLabel,
    importOrderBook,
    exportOrderBook,
    deleteOrderBook
  }
}
