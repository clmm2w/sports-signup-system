import { eventApi } from '../utils/api'

export function useOrderBook() {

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
          const id = typeof eventId === 'string' ? eventId.replace('em-', '') : eventId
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
    try {
      const id = typeof eventId === 'string' ? eventId.replace('em-', '') : eventId
      const response = await eventApi.downloadOrderBook(id)

      // 获取文件名，从响应头中解析
      let fileName = '秩序册'
      const contentDisposition = response.headers?.get?.('content-disposition') ||
        response.headers?.['content-disposition'] ||
        response.headers?.['Content-Disposition']

      if (contentDisposition) {
        // 先尝试解析 filename*=UTF-8'' 格式
        let match = contentDisposition.match(/filename\*=UTF-8''([^;]+)/)
        if (match) {
          fileName = decodeURIComponent(match[1])
        } else {
          // 再尝试解析普通 filename= 格式
          match = contentDisposition.match(/filename="([^"]+)"/)
          if (!match) {
            match = contentDisposition.match(/filename=([^;]+)/)
          }
          if (match) {
            fileName = decodeURIComponent(match[1])
          }
        }
      }

      // 下载文件
      const url = window.URL.createObjectURL(response.data)
      const link = document.createElement('a')
      link.href = url
      link.setAttribute('download', fileName)
      document.body.appendChild(link)
      link.click()
      link.remove()
      window.URL.revokeObjectURL(url)

      showToast('导出成功', 'success')
    } catch (error) {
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
      const id = typeof eventId === 'string' ? eventId.replace('em-', '') : eventId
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
    importOrderBook,
    exportOrderBook,
    deleteOrderBook
  }
}
