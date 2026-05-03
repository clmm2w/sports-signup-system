import * as XLSX from 'xlsx'

/**
 * 生成Excel数据
 * @param {Object} event 赛事对象
 * @param {Array} signups 报名数据数组
 * @returns {Array} Excel数据数组
 */
function generateExcelData(event, signups) {
  const excelData = []
  const eventName = event?.name || '未知赛事'
  
  // 添加标题
  excelData.push([`${eventName} - 赛事报名信息`])
  excelData.push([])
  
  signups.forEach((signup, signupIndex) => {
    if (signupIndex > 0) excelData.push([]) // 空行分隔参赛单位
    
    // 单位信息行
    excelData.push(['参赛单位', signup.unitName || ''])
    excelData.push(['联系人', signup.unitContact || ''])
    excelData.push(['联系电话', signup.unitContactPhone || ''])
    excelData.push(['所属区域', signup.unitArea || ''])
    
    // 领队信息
    if (signup.leaders && signup.leaders.length > 0) {
      excelData.push(['领队', signup.leaders.map(l => l.name || '').join(', ')])
    }
    
    // 主教练信息
    if (signup.headCoaches && signup.headCoaches.length > 0) {
      excelData.push(['主教练', signup.headCoaches.map(c => c.name || '').join(', ')])
    }
    
    // 副教练信息
    if (signup.assistantCoaches && signup.assistantCoaches.length > 0) {
      excelData.push(['副教练', signup.assistantCoaches.map(c => c.name || '').join(', ')])
    }
    
    // 工作人员信息
    if (signup.staff && signup.staff.length > 0) {
      excelData.push(['工作人员', signup.staff.map(s => s.name || '').join(', ')])
    }
    
    excelData.push([])
    
    // 运动员表头
    excelData.push(['序号', '运动员姓名', '性别', '参赛项目', '组别', '级别'])
    
    if (signup.athletes && signup.athletes.length > 0) {
      signup.athletes.forEach((athlete, athleteIndex) => {
        excelData.push([
          athleteIndex + 1,
          athlete.name || '',
          athlete.gender || '',
          athlete.contestName || '',
          athlete.groupName || '',
          athlete.level || ''
        ])
      })
    }
  })
  
  return excelData
}

/**
 * 下载Excel文件
 * @param {Array} excelData Excel数据
 * @param {string} eventName 赛事名称
 */
function downloadExcel(excelData, eventName) {
  const ws = XLSX.utils.aoa_to_sheet(excelData)
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, '报名信息')
  
  const safeEventName = eventName.replace(/[\\/:*?"<>|]/g, '_')
  const fileName = `${safeEventName}_报名信息_${new Date().toISOString().slice(0, 10)}.xlsx`
  
  XLSX.writeFile(wb, fileName)
}

export function useSignupExport() {
  /**
   * 导出单个赛事的报名信息
   * @param {number|string} eventId 赛事ID
   * @param {Object} selectedEvent 赛事对象
   * @param {Function} getSignups 获取报名数据的函数
   * @param {Function} showToast 显示提示的函数
   */
  async function exportSingleEvent(eventId, selectedEvent, getSignups, showToast) {
    if (!eventId) {
      showToast('请先选择赛事', 'error')
      return
    }

    try {
      const res = await getSignups(eventId)
      const signups = res.data || []
      
      // 只导出审核通过的报名
      const approvedSignups = signups.filter(s => s.status === 'approved')
      
      if (approvedSignups.length === 0) {
        showToast('该赛事暂无审核通过的报名信息', 'warning')
        return
      }

      const excelData = generateExcelData(selectedEvent, approvedSignups)
      const eventName = selectedEvent?.name || '未知赛事'
      
      downloadExcel(excelData, eventName)
      showToast(`成功导出 ${approvedSignups.length} 个单位的报名信息`, 'success')
    } catch (error) {
      console.error('导出报名信息失败:', error)
      showToast('导出报名信息失败', 'error')
    }
  }

  /**
   * 导出多个赛事的报名信息
   * @param {Array} eventIds 赛事ID数组
   * @param {Array} events 所有赛事数组
   * @param {Function} getSignups 获取报名数据的函数
   * @param {Function} showToast 显示提示的函数
   */
  async function exportMultipleEvents(eventIds, events, getSignups, showToast) {
    if (eventIds.length === 0) {
      showToast('请先选择要导出的赛事', 'error')
      return
    }

    let exportedCount = 0
    let totalEmpty = 0
    
    for (const eventId of eventIds) {
      const selectedEvent = events.find(e => parseInt(e.id.replace('em-', '')) === eventId)
      
      try {
        const res = await getSignups(eventId)
        const signups = res.data || []
        
        // 只导出审核通过的报名
        const approvedSignups = signups.filter(s => s.status === 'approved')
        
        if (approvedSignups.length === 0) {
          totalEmpty++
          showToast(`赛事「${selectedEvent?.name || eventId}」暂无审核通过的报名信息`, 'warning')
          continue
        }
        
        const excelData = generateExcelData(selectedEvent, approvedSignups)
        const eventName = selectedEvent?.name || '未知赛事'
        
        downloadExcel(excelData, eventName)
        exportedCount++
      } catch (error) {
        console.error(`导出赛事「${selectedEvent?.name || eventId}」失败:`, error)
        showToast(`导出赛事「${selectedEvent?.name || eventId}」失败`, 'error')
      }
    }
    
    if (exportedCount === 0 && totalEmpty > 0) {
      showToast('所选赛事均无审核通过的报名信息', 'error')
    } else if (exportedCount > 0) {
      showToast(`成功导出 ${exportedCount} 个赛事的报名信息`, 'success')
    }
  }

  return {
    exportSingleEvent,
    exportMultipleEvents
  }
}
