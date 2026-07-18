let xlsxModule = null
import { FALLBACK_PROJECT_CATALOG, getCatalogItem, getProjectCodeForExport, normalizeProjectCode } from '../utils/projectCatalog'

const TAEKWONDO_PROJECT_CODES = new Set([0, 1, 8, 9, 10, 11, 12, 13, 14])
const TAEKWONDO_POOMSAE_CODES = new Set([0, 8, 10, 11])
const TAEKWONDO_KYORUGI_CODES = new Set([1, 9])
const TAEKWONDO_HEADERS = ['项目', '组别', '级别', '队员', '性别', '证件号']

const DETAIL_HEADERS = [
  '序号',
  '参赛单位',
  '所属区域',
  '联系人',
  '联系电话',
  '报名类型',
  '参赛号码',
  '参赛人/队伍名称',
  '成员名单',
  '运动员姓名',
  '性别',
  '项目编号',
  '参赛项目',
  '组别',
  '级别',
  '领队',
  '教练',
  '工作人员'
]

const SUMMARY_HEADERS = [
  '序号',
  '参赛单位',
  '所属区域',
  '联系人',
  '联系电话',
  '报名项目数',
  '个人项',
  '团队项',
  '混双项',
  '参赛人/队伍数',
  '运动员人数',
  '领队',
  '教练',
  '工作人员'
]

async function loadXlsx() {
  if (!xlsxModule) {
    const module = await import('xlsx-js-style')
    xlsxModule = module.default || module
  }
  return xlsxModule
}

function buildWorkbook(XLSX, event, signups) {
  const wb = XLSX.utils.book_new()
  const eventName = event?.name || '未知赛事'
  const detailRows = buildDetailRows(signups)
  const summaryRows = buildSummaryRows(signups)

  const detailSheet = createSheet(XLSX, {
    title: `${eventName} - 报名明细`,
    subtitle: buildSubtitle(event, signups),
    headers: DETAIL_HEADERS,
    rows: detailRows.length ? detailRows : [['暂无审核通过的报名信息']],
    columnWidths: [8, 22, 14, 14, 16, 12, 12, 18, 28, 16, 10, 10, 18, 18, 16, 22, 22, 22],
    filterRow: 4,
    merges: [
      { s: { r: 0, c: 0 }, e: { r: 0, c: DETAIL_HEADERS.length - 1 } },
      { s: { r: 1, c: 0 }, e: { r: 1, c: DETAIL_HEADERS.length - 1 } }
    ]
  })

  const summarySheet = createSheet(XLSX, {
    title: `${eventName} - 单位汇总`,
    subtitle: `共 ${summaryRows.length} 个参赛单位，${detailRows.length} 条报名项目`,
    headers: SUMMARY_HEADERS,
    rows: summaryRows.length ? summaryRows : [['暂无审核通过的报名信息']],
    columnWidths: [8, 24, 14, 14, 16, 12, 10, 10, 10, 12, 12, 22, 22, 22],
    filterRow: 4,
    merges: [
      { s: { r: 0, c: 0 }, e: { r: 0, c: SUMMARY_HEADERS.length - 1 } },
      { s: { r: 1, c: 0 }, e: { r: 1, c: SUMMARY_HEADERS.length - 1 } }
    ]
  })

  XLSX.utils.book_append_sheet(wb, detailSheet, '报名明细')
  XLSX.utils.book_append_sheet(wb, summarySheet, '单位汇总')
  wb.Props = {
    Title: `${eventName} 报名信息`,
    Subject: '赛事报名信息导出',
    Author: 'Sports Registration System',
    CreatedDate: new Date()
  }

  return wb
}

function buildSignupWorkbook(XLSX, event, signups) {
  if (isTaekwondoExport(event, signups)) {
    return buildTaekwondoWorkbook(XLSX, event, signups)
  }
  return buildWorkbook(XLSX, event, signups)
}

function buildTaekwondoWorkbook(XLSX, event, signups) {
  const wb = XLSX.utils.book_new()
  const eventName = event?.name || signups.find(signup => signup.eventName)?.eventName || '未知赛事'
  const usedSheetNames = new Set()

  signups.forEach((signup, index) => {
    const teamName = signup.unitName || `参赛单位${index + 1}`
    const sheetName = uniqueSheetName(teamName, usedSheetNames)
    const sheet = createTaekwondoTeamSheet(XLSX, eventName, teamName, signup)
    XLSX.utils.book_append_sheet(wb, sheet, sheetName)
  })

  wb.Props = {
    Title: `${eventName} 报名信息`,
    Subject: '跆拳道赛事报名信息导出',
    Author: 'Sports Registration System',
    CreatedDate: new Date()
  }

  return wb
}

function createTaekwondoTeamSheet(XLSX, eventName, teamName, signup) {
  const peopleRows = buildTaekwondoPeopleRows(signup)
  const athleteRows = buildTaekwondoAthleteRows(signup)
  const dividerRowIndex = 3 + peopleRows.length
  const headerRowIndex = dividerRowIndex + 1
  const data = [
    [eventName],
    [`队伍名称：${teamName}`],
    ['姓名', '身份', '联系电话'],
    ...peopleRows,
    ['参赛队员信息'],
    TAEKWONDO_HEADERS,
    ...(athleteRows.length ? athleteRows : [['', '', '', '', '', '']])
  ]
  const ws = XLSX.utils.aoa_to_sheet(data)
  ws['!cols'] = [9.17, 9.17, 14.17, 9.17, 9.17, 19.17].map(width => ({ wch: width }))
  ws['!rows'] = data.map((_, index) => {
    if (index === 0 || index === 1 || index === dividerRowIndex) return { hpt: 22 }
    return { hpt: 20 }
  })
  ws['!merges'] = [
    range(0, 0, 0, 5),
    range(1, 0, 1, 5),
    range(2, 2, 2, 5),
    ...peopleRows.map((_, index) => range(3 + index, 2, 3 + index, 5)),
    range(dividerRowIndex, 0, dividerRowIndex, 5)
  ]

  applyTaekwondoSheetStyle(XLSX, ws, data.length, dividerRowIndex, headerRowIndex)
  return ws
}

function applyTaekwondoSheetStyle(XLSX, ws, rowCount, dividerRowIndex, headerRowIndex) {
  const grayFill = { fgColor: { rgb: 'D3D3D3' } }
  const border = thinBorder('000000')
  const baseStyle = {
    alignment: { horizontal: 'center', vertical: 'center', wrapText: true },
    border
  }
  const grayStyle = {
    ...baseStyle,
    fill: grayFill
  }

  for (let row = 0; row < rowCount; row++) {
    for (let col = 0; col < 6; col++) {
      const cellRef = XLSX.utils.encode_cell({ r: row, c: col })
      if (!ws[cellRef]) {
        ws[cellRef] = { t: 's', v: '' }
      }
      ws[cellRef].s = { ...baseStyle }
    }
  }

  ;[0, 1, dividerRowIndex].forEach(row => {
    for (let col = 0; col < 6; col++) {
      const cellRef = XLSX.utils.encode_cell({ r: row, c: col })
      ws[cellRef].s = { ...grayStyle }
    }
  })

  for (let col = 0; col < 6; col++) {
    const cellRef = XLSX.utils.encode_cell({ r: headerRowIndex, c: col })
    ws[cellRef].s = { ...baseStyle }
  }
}

function createSheet(XLSX, { title, subtitle, headers, rows, columnWidths, filterRow, merges }) {
  const data = [
    [title],
    [subtitle],
    [],
    headers,
    ...rows
  ]
  const ws = XLSX.utils.aoa_to_sheet(data)
  ws['!cols'] = columnWidths.map(width => ({ wch: width }))
  ws['!rows'] = [
    { hpt: 28 },
    { hpt: 20 },
    { hpt: 8 },
    { hpt: 24 }
  ]
  ws['!merges'] = merges
  ws['!autofilter'] = {
    ref: XLSX.utils.encode_range({
      s: { r: filterRow - 1, c: 0 },
      e: { r: data.length - 1, c: headers.length - 1 }
    })
  }
  ws['!freeze'] = { xSplit: 0, ySplit: filterRow, topLeftCell: `A${filterRow + 1}`, activePane: 'bottomLeft', state: 'frozen' }

  applySheetStyle(XLSX, ws, data.length, headers.length)
  return ws
}

function applySheetStyle(XLSX, ws, rowCount, columnCount) {
  const titleStyle = {
    font: { bold: true, sz: 16, color: { rgb: '1F2937' } },
    alignment: { horizontal: 'center', vertical: 'center' }
  }
  const subtitleStyle = {
    font: { sz: 11, color: { rgb: '64748B' } },
    alignment: { horizontal: 'center', vertical: 'center' }
  }
  const headerStyle = {
    font: { bold: true, color: { rgb: 'FFFFFF' } },
    fill: { fgColor: { rgb: '2563EB' } },
    alignment: { horizontal: 'center', vertical: 'center', wrapText: true },
    border: thinBorder('93C5FD')
  }
  const bodyBorder = thinBorder('E5E7EB')

  setRowStyle(XLSX, ws, 1, columnCount, titleStyle)
  setRowStyle(XLSX, ws, 2, columnCount, subtitleStyle)
  setRowStyle(XLSX, ws, 4, columnCount, headerStyle)

  for (let row = 5; row <= rowCount; row++) {
    const fill = row % 2 === 0 ? { fgColor: { rgb: 'F8FAFC' } } : undefined
    for (let col = 1; col <= columnCount; col++) {
      const cellRef = XLSX.utils.encode_cell({ r: row - 1, c: col - 1 })
      if (!ws[cellRef]) continue
      ws[cellRef].s = {
        alignment: { vertical: 'center', wrapText: true },
        border: bodyBorder,
        ...(fill ? { fill } : {})
      }
    }
  }
}

function setRowStyle(XLSX, ws, row, columnCount, style) {
  for (let col = 1; col <= columnCount; col++) {
    const cellRef = XLSX.utils.encode_cell({ r: row - 1, c: col - 1 })
    if (!ws[cellRef]) {
      ws[cellRef] = { t: 's', v: '' }
    }
    ws[cellRef].s = style
  }
}

function thinBorder(color) {
  return {
    top: { style: 'thin', color: { rgb: color } },
    right: { style: 'thin', color: { rgb: color } },
    bottom: { style: 'thin', color: { rgb: color } },
    left: { style: 'thin', color: { rgb: color } }
  }
}

function range(startRow, startCol, endRow, endCol) {
  return {
    s: { r: startRow, c: startCol },
    e: { r: endRow, c: endCol }
  }
}

function isTaekwondoExport(event, signups) {
  if (containsTaekwondo(event?.name)) return true
  return signups.some(signup => {
    if (containsTaekwondo(signup.eventName)) return true
    return (signup.athletes || []).some(isTaekwondoProject)
  })
}

function isTaekwondoProject(athlete) {
  const code = normalizeProjectCode(athlete?.projectCode)
  if (code !== null && TAEKWONDO_PROJECT_CODES.has(code)) return true
  return containsTaekwondo(athlete?.contestName)
}

function isTaekwondoPoomsae(athlete) {
  const code = normalizeProjectCode(athlete?.projectCode)
  if (TAEKWONDO_POOMSAE_CODES.has(code)) return true
  return String(athlete?.contestName || '').includes('品势')
}

function isTaekwondoKyorugi(athlete) {
  const code = normalizeProjectCode(athlete?.projectCode)
  if (TAEKWONDO_KYORUGI_CODES.has(code)) return true
  return String(athlete?.contestName || '').includes('竞技')
}

function containsTaekwondo(value) {
  return String(value || '').includes('跆拳道')
}

function uniqueSheetName(rawName, usedNames) {
  const base = sanitizeSheetName(rawName) || '参赛单位'
  let name = base.slice(0, 31)
  let index = 2
  while (usedNames.has(name)) {
    const suffix = `_${index++}`
    name = `${base.slice(0, 31 - suffix.length)}${suffix}`
  }
  usedNames.add(name)
  return name
}

function sanitizeSheetName(name) {
  return String(name || '')
    .replace(/[\\/?*:[\]]/g, '_')
    .trim()
}

function buildTaekwondoPeopleRows(signup) {
  const rows = [
    buildPeopleRow(signup.leaders, '领队'),
    buildPeopleRow(signup.headCoaches, '主教练')
  ]
  if (hasPeople(signup.staff)) {
    rows.push(buildPeopleRow(signup.staff, '工作人员'))
  }
  return rows
}

function hasPeople(list) {
  return Array.isArray(list) && list.some(item => item?.name || item?.phone)
}

function buildPeopleRow(list, role) {
  const people = list || []
  return [
    people.map(item => item.name || '').filter(Boolean).join('、'),
    role,
    people.map(item => item.phone || '').filter(Boolean).join('、')
  ]
}

function buildTaekwondoAthleteRows(signup) {
  return (signup.athletes || [])
    .filter(isTaekwondoProject)
    .map(athlete => [
      getTaekwondoProjectLabel(athlete),
      athlete.groupName || '',
      normalizeTaekwondoLevel(athlete.level),
      getTaekwondoParticipantNames(athlete),
      getTaekwondoParticipantGenders(athlete),
      getTaekwondoParticipantIdCards(athlete)
    ])
}

function getTaekwondoProjectLabel(athlete) {
  const code = normalizeProjectCode(athlete?.projectCode)
  if (code === 10) return '混双品势'
  if (code === 11) return '团体品势'
  if (isTaekwondoPoomsae(athlete)) return '个人品势'
  if (code === 12) return '击破'
  if (code === 13) return '幼儿体适能'
  if (code === 14) return '跆拳道舞'
  if (isTaekwondoKyorugi(athlete)) {
    return normalizeSignupType(athlete.signupType) === 'team' ? '团体竞技' : '个人竞技'
  }
  const catalogItem = getCatalogItem(FALLBACK_PROJECT_CATALOG, code)
  if (catalogItem?.name) return catalogItem.name.replace(/^跆拳道/, '')
  if (athlete?.contestName) return athlete.contestName
  if (normalizeSignupType(athlete.signupType) === 'team') return '团体竞技'
  return '个人竞技'
}

function normalizeTaekwondoLevel(level) {
  return String(level || '').replace(/KG/g, 'kg').replace(/Kg/g, 'kg')
}

function getTaekwondoParticipantNames(athlete) {
  const memberNames = getMemberNames(athlete.members)
  if (memberNames) return memberNames
  return athlete.name || athlete.participantName || ''
}

function getTaekwondoParticipantGenders(athlete) {
  const memberGenders = joinMemberField(athlete.members, 'gender')
  if (memberGenders) return memberGenders
  return athlete.gender || ''
}

function getTaekwondoParticipantIdCards(athlete) {
  const memberIdCards = joinMemberField(athlete.members, 'idCard')
  if (memberIdCards) return memberIdCards
  return athlete.idCard || ''
}

function joinMemberField(members, field) {
  if (!members || members.length === 0) return ''
  return members.map(member => member[field] || '').filter(Boolean).join('、')
}

function buildSubtitle(event, signups) {
  const parts = []
  if (event?.gameStart || event?.gameEnd) {
    parts.push(`比赛时间：${formatRange(event.gameStart, event.gameEnd)}`)
  } else if (event?.date) {
    parts.push(`比赛日期：${formatDate(event.date)}`)
  }
  if (event?.location) {
    parts.push(`地点：${event.location}`)
  }
  parts.push(`导出时间：${formatDateTime(new Date())}`)
  parts.push(`参赛单位：${signups.length}`)
  return parts.join('    ')
}

function buildDetailRows(signups) {
  const rows = []
  let index = 1

  signups.forEach(signup => {
    const teamInfo = getTeamInfo(signup)
    const athletes = signup.athletes || []
    athletes.forEach(athlete => {
      rows.push([
        index++,
        signup.unitName || '',
        signup.unitArea || '',
        signup.unitContact || '',
        signup.unitContactPhone || '',
        getSignupTypeLabel(athlete.signupType),
        athlete.participantNumber || athlete.athleteNumber || '',
        athlete.participantName || athlete.name || '',
        getMemberNames(athlete.members),
        getAthleteName(athlete),
        getGenderText(athlete),
        getProjectCodeForExport(athlete.projectCode, athlete.contestName, FALLBACK_PROJECT_CATALOG),
        athlete.contestName || '',
        athlete.groupName || '',
        athlete.level || '',
        teamInfo.leaders,
        teamInfo.coaches,
        teamInfo.staff
      ])
    })
  })

  return rows
}

function buildSummaryRows(signups) {
  return signups.map((signup, index) => {
    const athletes = signup.athletes || []
    const participantKeys = new Set()
    const athleteKeys = new Set()

    athletes.forEach(athlete => {
      participantKeys.add(athlete.participantId || `${athlete.signupType || 'individual'}-${athlete.participantName || athlete.name || index}`)
      if (athlete.members && athlete.members.length) {
        athlete.members.forEach(member => {
          if (member.athleteId || member.name) {
            athleteKeys.add(member.athleteId || member.name)
          }
        })
      } else if (athlete.id || athlete.name) {
        athleteKeys.add(athlete.id || athlete.name)
      }
    })

    const teamInfo = getTeamInfo(signup)
    return [
      index + 1,
      signup.unitName || '',
      signup.unitArea || '',
      signup.unitContact || '',
      signup.unitContactPhone || '',
      athletes.length,
      athletes.filter(item => normalizeSignupType(item.signupType) === 'individual').length,
      athletes.filter(item => normalizeSignupType(item.signupType) === 'team').length,
      athletes.filter(item => normalizeSignupType(item.signupType) === 'mixed').length,
      participantKeys.size,
      athleteKeys.size,
      teamInfo.leaders,
      teamInfo.coaches,
      teamInfo.staff
    ]
  })
}

function getTeamInfo(signup) {
  return {
    leaders: joinPeople(signup.leaders),
    coaches: joinPeople(signup.headCoaches),
    staff: joinPeople(signup.staff)
  }
}

function joinPeople(list) {
  if (!list || list.length === 0) return ''
  return list
    .map(item => {
      const name = item.name || ''
      const phone = item.phone ? `(${item.phone})` : ''
      return `${name}${phone}`.trim()
    })
    .filter(Boolean)
    .join('、')
}

function getSignupTypeLabel(type) {
  if (type === 'team') return '团队'
  if (type === 'mixed') return '混双'
  return '个人'
}

function normalizeSignupType(type) {
  if (type === 'team' || type === 'mixed') return type
  return 'individual'
}

function getMemberNames(members) {
  if (!members || members.length === 0) return ''
  return members.map(member => member.name || '').filter(Boolean).join('、')
}

function getAthleteName(athlete) {
  if (normalizeSignupType(athlete.signupType) === 'individual') {
    return athlete.name || athlete.participantName || ''
  }
  return ''
}

function getGenderText(athlete) {
  if (normalizeSignupType(athlete.signupType) !== 'individual') {
    return getSignupTypeLabel(athlete.signupType)
  }
  return athlete.gender || ''
}

function formatRange(start, end) {
  const startText = formatDateTime(start)
  const endText = formatDateTime(end)
  if (startText && endText) return `${startText} - ${endText}`
  return startText || endText || ''
}

function formatDate(value) {
  if (!value) return ''
  return String(value).replace('T', ' ').slice(0, 10)
}

function formatDateTime(value) {
  if (!value) return ''
  if (value instanceof Date) {
    const pad = (number) => String(number).padStart(2, '0')
    return `${value.getFullYear()}-${pad(value.getMonth() + 1)}-${pad(value.getDate())} ${pad(value.getHours())}:${pad(value.getMinutes())}`
  }
  return String(value).replace('T', ' ').slice(0, 16)
}

function downloadWorkbook(XLSX, workbook, eventName) {
  const safeEventName = eventName.replace(/[\\/:*?"<>|]/g, '_')
  const fileName = `${safeEventName}_报名信息_${new Date().toISOString().slice(0, 10)}.xlsx`
  XLSX.writeFile(workbook, fileName, { bookType: 'xlsx', cellStyles: true })
}

export function useSignupExport() {
  async function exportSingleEvent(eventId, selectedEvent, getSignups, showToast) {
    if (!eventId) {
      showToast('请先选择赛事', 'error')
      return
    }

    try {
      const res = await getSignups(eventId)
      const signups = res.data || []
      const approvedSignups = signups.filter(s => s.status === 'approved')

      if (approvedSignups.length === 0) {
        showToast('该赛事暂无审核通过的报名信息', 'warning')
        return
      }

      const XLSX = await loadXlsx()
      const eventName = selectedEvent?.name || '未知赛事'
      const workbook = buildSignupWorkbook(XLSX, selectedEvent, approvedSignups)

      downloadWorkbook(XLSX, workbook, eventName)
      showToast(`成功导出 ${approvedSignups.length} 个单位的报名信息`, 'success')
    } catch (error) {
      console.error('导出报名信息失败:', error)
      showToast('导出报名信息失败', 'error')
    }
  }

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
        const approvedSignups = signups.filter(s => s.status === 'approved')

        if (approvedSignups.length === 0) {
          totalEmpty++
          showToast(`赛事「${selectedEvent?.name || eventId}」暂无审核通过的报名信息`, 'warning')
          continue
        }

        const XLSX = await loadXlsx()
        const eventName = selectedEvent?.name || '未知赛事'
        const workbook = buildSignupWorkbook(XLSX, selectedEvent, approvedSignups)

        downloadWorkbook(XLSX, workbook, eventName)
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
