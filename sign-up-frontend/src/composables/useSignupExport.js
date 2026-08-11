let xlsxModule = null
import { FALLBACK_PROJECT_CATALOG, getCatalogItem, getProjectCodeForExport, normalizeProjectCode } from '../utils/projectCatalog'
import { getDownloadPercent } from '../utils/downloadProgress'
import { useDownloadProgress } from './useDownloadProgress'

const TAEKWONDO_POOMSAE_CODES = new Set([0, 8, 10, 11])
const TAEKWONDO_KYORUGI_CODES = new Set([1, 9])
// 仅用于识别是否采用跆拳道专用工作簿格式，不用于过滤导出项目。
const TAEKWONDO_FORMAT_PROJECT_CODES = new Set([0, 1, 8, 9, 10, 11, 12, 13, 14, 15])
const TAEKWONDO_TEAM_HEADERS = ['项目', '组别', '级别', '队员', '性别']
const TAEKWONDO_TEAM_WIDTHS = [9.17, 9.17, 14.17, 9.17, 9.17]
const TAEKWONDO_ATHLETE_SUMMARY_HEADERS = [
  '姓名',
  '身份证',
  '性别',
  '出生年月',
  '组别',
  '个人竞技级别',
  '个人竞技',
  '团体竞技级别',
  '团体竞技',
  '品势级别',
  '混双',
  '团品',
  '击破',
  '体适能',
  '跆舞'
]
const TAEKWONDO_OFFICIAL_HEADERS = [
  '领队',
  '主教练',
  '助理教练',
  '工作人员'
]
const TAEKWONDO_ATHLETE_SUMMARY_WIDTHS = [14, 22, 8, 12, 14, 16, 22, 16, 22, 14, 18, 18, 18, 18, 18]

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
  const includeDelegation = signups.some(signup => signup.delegationEnabled)
  const detailHeaders = includeDelegation
    ? [...DETAIL_HEADERS.slice(0, 2), '参赛队伍', ...DETAIL_HEADERS.slice(2)]
    : DETAIL_HEADERS
  const summaryHeaders = includeDelegation
    ? [...SUMMARY_HEADERS.slice(0, 2), '参赛队伍', ...SUMMARY_HEADERS.slice(2)]
    : SUMMARY_HEADERS
  const detailRows = buildDetailRows(signups, includeDelegation)
  const summaryRows = buildSummaryRows(signups, includeDelegation)

  const detailSheet = createSheet(XLSX, {
    title: `${eventName} - 报名明细`,
    subtitle: buildSubtitle(event, signups),
    headers: detailHeaders,
    rows: detailRows.length ? detailRows : [['暂无审核通过的报名信息']],
    columnWidths: includeDelegation
      ? [8, 22, 20, 14, 14, 16, 12, 12, 18, 28, 16, 10, 10, 18, 18, 16, 22, 22, 22]
      : [8, 22, 14, 14, 16, 12, 12, 18, 28, 16, 10, 10, 18, 18, 16, 22, 22, 22],
    filterRow: 4,
    merges: [
      { s: { r: 0, c: 0 }, e: { r: 0, c: detailHeaders.length - 1 } },
      { s: { r: 1, c: 0 }, e: { r: 1, c: detailHeaders.length - 1 } }
    ]
  })

  const summarySheet = createSheet(XLSX, {
    title: `${eventName} - 单位汇总`,
    subtitle: `共 ${summaryRows.length} 个参赛单位，${detailRows.length} 条报名项目`,
    headers: summaryHeaders,
    rows: summaryRows.length ? summaryRows : [['暂无审核通过的报名信息']],
    columnWidths: includeDelegation
      ? [8, 24, 20, 14, 14, 16, 12, 10, 10, 10, 12, 12, 22, 22, 22]
      : [8, 24, 14, 14, 16, 12, 10, 10, 10, 12, 12, 22, 22, 22],
    filterRow: 4,
    merges: [
      { s: { r: 0, c: 0 }, e: { r: 0, c: summaryHeaders.length - 1 } },
      { s: { r: 1, c: 0 }, e: { r: 1, c: summaryHeaders.length - 1 } }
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
  const usedSheetNames = new Set(['总表'])
  const teamSignups = signups.flatMap((signup, index) => (
    splitSignupByDelegation(signup).map(teamSignup => ({
      signup: teamSignup,
      teamName: teamSignup.teamName || signup.unitName || `参赛单位${index + 1}`
    }))
  ))
  const extraProjectColumns = buildTaekwondoExtraProjectColumns(teamSignups)
  const summaryHeaders = [
    '序号',
    '参赛单位',
    ...TAEKWONDO_ATHLETE_SUMMARY_HEADERS,
    ...extraProjectColumns.map(column => column.label),
    ...TAEKWONDO_OFFICIAL_HEADERS
  ]
  const summaryRows = buildTaekwondoSummaryRows(teamSignups, extraProjectColumns)
  const summarySheet = createSheet(XLSX, {
    title: `${eventName} - 报名总表`,
    subtitle: `共 ${teamSignups.length} 个参赛单位，${summaryRows.length} 名运动员`,
    headers: summaryHeaders,
    rows: summaryRows.length ? summaryRows : [['暂无审核通过的报名信息']],
    columnWidths: [
      8,
      24,
      ...TAEKWONDO_ATHLETE_SUMMARY_WIDTHS,
      ...extraProjectColumns.map(() => 18),
      22,
      22,
      22,
      22
    ],
    filterRow: 4,
    merges: [
      range(0, 0, 0, summaryHeaders.length - 1),
      range(1, 0, 1, summaryHeaders.length - 1)
    ]
  })

  XLSX.utils.book_append_sheet(wb, summarySheet, '总表')
  teamSignups.forEach(({ signup, teamName }) => {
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

function splitSignupByDelegation(signup) {
  if (!signup.delegationEnabled) {
    return [{ ...signup, teamName: signup.unitName }]
  }
  const groups = new Map()
  ;(signup.athletes || []).forEach(athlete => {
    const delegationNo = Number(athlete.delegationNo) || 1
    if (!groups.has(delegationNo)) groups.set(delegationNo, [])
    groups.get(delegationNo).push(athlete)
  })
  return Array.from(groups.entries())
    .sort(([left], [right]) => left - right)
    .map(([delegationNo, athletes]) => ({
      ...signup,
      athletes,
      teamName: athletes[0]?.delegationName || `${signup.unitName || ''}${delegationShortName(delegationNo)}`
    }))
}

function delegationShortName(delegationNo) {
  const names = ['一', '二', '三', '四', '五', '六', '七', '八', '九', '十']
  return `${names[delegationNo - 1] || delegationNo}队`
}

function createTaekwondoTeamSheet(XLSX, eventName, teamName, signup) {
  const peopleRows = buildTaekwondoPeopleRows(signup)
  const athleteRows = buildTaekwondoTeamRows(signup)
  const columnCount = TAEKWONDO_TEAM_HEADERS.length
  const lastColumnIndex = columnCount - 1
  const dividerRowIndex = 3 + peopleRows.length
  const headerRowIndex = dividerRowIndex + 1
  const data = [
    [eventName],
    [`队伍名称：${teamName}`],
    ['姓名', '身份', '联系电话'],
    ...peopleRows,
    ['参赛队员信息'],
    TAEKWONDO_TEAM_HEADERS,
    ...(athleteRows.length ? athleteRows : [Array(columnCount).fill('')])
  ]
  const ws = XLSX.utils.aoa_to_sheet(data)
  ws['!cols'] = TAEKWONDO_TEAM_WIDTHS.map(width => ({ wch: width }))
  ws['!rows'] = data.map((_, index) => {
    if (index === 0 || index === 1 || index === dividerRowIndex) return { hpt: 22 }
    return { hpt: 20 }
  })
  ws['!merges'] = [
    range(0, 0, 0, lastColumnIndex),
    range(1, 0, 1, lastColumnIndex),
    range(2, 2, 2, lastColumnIndex),
    ...peopleRows.map((_, index) => range(3 + index, 2, 3 + index, lastColumnIndex)),
    range(dividerRowIndex, 0, dividerRowIndex, lastColumnIndex)
  ]

  applyTaekwondoSheetStyle(XLSX, ws, data.length, columnCount, dividerRowIndex, headerRowIndex)
  return ws
}

function applyTaekwondoSheetStyle(XLSX, ws, rowCount, columnCount, dividerRowIndex, headerRowIndex) {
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
    for (let col = 0; col < columnCount; col++) {
      const cellRef = XLSX.utils.encode_cell({ r: row, c: col })
      if (!ws[cellRef]) {
        ws[cellRef] = { t: 's', v: '' }
      }
      ws[cellRef].s = { ...baseStyle }
    }
  }

  ;[0, 1, dividerRowIndex].forEach(row => {
    for (let col = 0; col < columnCount; col++) {
      const cellRef = XLSX.utils.encode_cell({ r: row, c: col })
      ws[cellRef].s = { ...grayStyle }
    }
  })

  for (let col = 0; col < columnCount; col++) {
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
    return (signup.athletes || []).some(athlete => {
      const projectCode = normalizeProjectCode(athlete?.projectCode)
      if (projectCode !== null && TAEKWONDO_FORMAT_PROJECT_CODES.has(projectCode)) return true
      if (containsTaekwondo(athlete?.contestName)) return true
      const catalogItem = getCatalogItem(FALLBACK_PROJECT_CATALOG, athlete?.projectCode)
      return containsTaekwondo(catalogItem?.name)
    })
  })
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

function buildTaekwondoTeamRows(signup) {
  return (signup.athletes || [])
    .map(athlete => [
      getTaekwondoProjectLabel(athlete),
      athlete.groupName || '',
      normalizeTaekwondoLevel(athlete.level),
      getTaekwondoParticipantNames(athlete),
      getTaekwondoParticipantGenders(athlete)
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
  return getDynamicProjectLabel(athlete)
}

function getTaekwondoParticipantNames(athlete) {
  const memberNames = getMemberNames(athlete.members)
  if (memberNames) return memberNames
  return athlete.name || athlete.participantName || ''
}

function getTaekwondoParticipantGenders(athlete) {
  const memberGenders = (athlete.members || [])
    .map(member => member.gender || '')
    .filter(Boolean)
    .join('、')
  if (memberGenders) return memberGenders
  return athlete.gender || ''
}

function buildTaekwondoExtraProjectColumns(teamSignups) {
  const columnsByKey = new Map()

  teamSignups.forEach(({ signup }) => {
    const entries = signup.athletes || []
    entries.forEach(entry => {
      if (getTaekwondoSummaryCategory(entry)) return
      const key = getDynamicProjectKey(entry)
      if (!columnsByKey.has(key)) {
        columnsByKey.set(key, {
          key,
          label: getDynamicProjectLabel(entry)
        })
      }
    })
  })

  const labelCounts = new Map()
  columnsByKey.forEach(column => {
    labelCounts.set(column.label, (labelCounts.get(column.label) || 0) + 1)
  })
  return Array.from(columnsByKey.values()).map(column => {
    if (labelCounts.get(column.label) === 1) return column
    const code = column.key.startsWith('code:') ? column.key.slice(5) : ''
    return {
      ...column,
      label: code ? `${column.label}（${code}）` : column.label
    }
  })
}

function buildTaekwondoSummaryRows(teamSignups, extraProjectColumns = []) {
  const athletesByKey = new Map()

  teamSignups.forEach(({ signup, teamName }) => {
    const entries = signup.athletes || []
    entries.forEach(entry => {
      getTaekwondoEntryAthletes(entry).forEach(athlete => {
        const key = getTaekwondoAthleteKey(athlete, teamName)
        if (!athletesByKey.has(key)) {
          athletesByKey.set(key, createTaekwondoSummaryAthlete(teamName, athlete))
        }
        const summaryAthlete = athletesByKey.get(key)
        addUniqueText(summaryAthlete.teamNames, teamName)
        mergeTaekwondoAthleteInfo(summaryAthlete, athlete)
        addTaekwondoOfficials(summaryAthlete, signup)
        addUniqueText(summaryAthlete.groups, entry.groupName)
        addTaekwondoProject(summaryAthlete, entry, athlete)
      })
    })
  })

  return Array.from(athletesByKey.values()).map((athlete, index) => [
    index + 1,
    joinUniqueText(athlete.teamNames),
    athlete.name,
    athlete.idCard,
    athlete.gender,
    athlete.birthMonth,
    joinUniqueText(athlete.groups),
    joinUniqueText(athlete.individualCompetitionLevels),
    joinUniqueText(athlete.individualCompetition),
    joinUniqueText(athlete.teamCompetitionLevels),
    joinUniqueText(athlete.teamCompetition),
    joinUniqueText(athlete.poomsaeLevels),
    joinUniqueText(athlete.mixed),
    joinUniqueText(athlete.teamPoomsae),
    joinUniqueText(athlete.breaking),
    joinUniqueText(athlete.fitness),
    joinUniqueText(athlete.dance),
    ...extraProjectColumns.map(column => (
      joinUniqueText(athlete.extraProjects.get(column.key) || [])
    )),
    joinUniqueText(athlete.leaders),
    joinUniqueText(athlete.headCoaches),
    joinUniqueText(athlete.assistantCoaches),
    joinUniqueText(athlete.staff)
  ])
}

function getTaekwondoEntryAthletes(entry) {
  if (normalizeSignupType(entry.signupType) !== 'individual' && entry.members?.length) {
    return entry.members
  }
  return [{
    athleteId: entry.id,
    name: entry.name || entry.participantName || '',
    gender: entry.gender || '',
    birthdate: entry.birthdate || '',
    idCard: entry.idCard || ''
  }]
}

function getTaekwondoAthleteKey(athlete, teamName) {
  const athleteId = athlete.athleteId ?? athlete.id
  if (athleteId !== null && athleteId !== undefined && athleteId !== '') {
    return `athlete:${athleteId}`
  }
  const idCard = String(athlete.idCard || '').trim().toUpperCase()
  if (idCard) return `id-card:${idCard}`
  return `profile:${teamName}|${athlete.name || ''}|${athlete.gender || ''}|${athlete.birthdate || ''}`
}

function createTaekwondoSummaryAthlete(teamName, athlete) {
  return {
    teamNames: new Set(teamName ? [teamName] : []),
    name: athlete.name || '',
    idCard: athlete.idCard || '',
    gender: athlete.gender || '',
    birthMonth: getBirthMonth(athlete.birthdate, athlete.idCard),
    groups: new Set(),
    individualCompetitionLevels: new Set(),
    individualCompetition: new Set(),
    teamCompetitionLevels: new Set(),
    teamCompetition: new Set(),
    poomsaeLevels: new Set(),
    mixed: new Set(),
    teamPoomsae: new Set(),
    breaking: new Set(),
    fitness: new Set(),
    dance: new Set(),
    extraProjects: new Map(),
    leaders: new Set(),
    headCoaches: new Set(),
    assistantCoaches: new Set(),
    staff: new Set()
  }
}

function mergeTaekwondoAthleteInfo(summaryAthlete, athlete) {
  if (!summaryAthlete.name && athlete.name) summaryAthlete.name = athlete.name
  if (!summaryAthlete.idCard && athlete.idCard) summaryAthlete.idCard = athlete.idCard
  if (!summaryAthlete.gender && athlete.gender) summaryAthlete.gender = athlete.gender
  if (!summaryAthlete.birthMonth) {
    summaryAthlete.birthMonth = getBirthMonth(athlete.birthdate, athlete.idCard)
  }
}

function addTaekwondoProject(summaryAthlete, entry, athlete) {
  const level = normalizeTaekwondoLevel(entry.level)
  const projectEntry = formatTaekwondoProjectEntry(entry)
  const category = getTaekwondoSummaryCategory(entry)

  switch (category) {
    case 'poomsae':
      addUniqueText(summaryAthlete.poomsaeLevels, level || projectEntry)
      return
    case 'individualCompetition':
      addTaekwondoCompetition(
        summaryAthlete.individualCompetitionLevels,
        summaryAthlete.individualCompetition,
        entry,
        athlete,
        true
      )
      return
    case 'teamCompetition':
      addTaekwondoCompetition(
        summaryAthlete.teamCompetitionLevels,
        summaryAthlete.teamCompetition,
        entry,
        athlete,
        false
      )
      return
    case 'mixed':
      addUniqueText(summaryAthlete.mixed, projectEntry)
      return
    case 'teamPoomsae':
      addUniqueText(summaryAthlete.teamPoomsae, projectEntry)
      return
    case 'breaking':
      addUniqueText(summaryAthlete.breaking, projectEntry)
      return
    case 'fitness':
      addUniqueText(summaryAthlete.fitness, projectEntry)
      return
    case 'dance':
      addUniqueText(summaryAthlete.dance, projectEntry)
      return
    default: {
      const projectKey = getDynamicProjectKey(entry)
      if (!summaryAthlete.extraProjects.has(projectKey)) {
        summaryAthlete.extraProjects.set(projectKey, new Set())
      }
      addUniqueText(summaryAthlete.extraProjects.get(projectKey), projectEntry)
    }
  }
}

function getTaekwondoSummaryCategory(entry) {
  const code = normalizeProjectCode(entry.projectCode)
  if (code === 0 || code === 8) return 'poomsae'
  if (code === 1) return 'individualCompetition'
  if (code === 9) return 'teamCompetition'
  if (code === 10) return 'mixed'
  if (code === 11) return 'teamPoomsae'
  if (code === 12) return 'breaking'
  if (code === 13) return 'fitness'
  if (code === 14) return 'dance'

  const contestName = String(entry.contestName || '')
  if (contestName.includes('混双')) return 'mixed'
  if (contestName.includes('团体品势') || contestName.includes('团品')) return 'teamPoomsae'
  if (contestName.includes('击破')) return 'breaking'
  if (contestName.includes('体适能')) return 'fitness'
  if (contestName.includes('跆拳道舞') || contestName.includes('跆舞')) return 'dance'
  if (isTaekwondoPoomsae(entry)) {
    return normalizeSignupType(entry.signupType) === 'team' ? 'teamPoomsae' : 'poomsae'
  }
  if (isTaekwondoKyorugi(entry)) {
    return normalizeSignupType(entry.signupType) === 'individual'
      ? 'individualCompetition'
      : 'teamCompetition'
  }
  return null
}

function getDynamicProjectKey(entry) {
  const code = normalizeProjectCode(entry.projectCode)
  if (code !== null) return `code:${code}`
  return `name:${getDynamicProjectLabel(entry).toLowerCase()}`
}

function getDynamicProjectLabel(entry) {
  const contestName = String(entry.contestName || '').trim()
  if (contestName) return contestName.replace(/^跆拳道/, '') || contestName
  const code = normalizeProjectCode(entry.projectCode)
  const catalogItem = getCatalogItem(FALLBACK_PROJECT_CATALOG, code)
  if (catalogItem?.name) return catalogItem.name.replace(/^跆拳道/, '')
  return code === null ? '其他项目' : `项目${code}`
}

function addTaekwondoCompetition(levelTarget, entryTarget, entry, athlete, includeGender) {
  addUniqueText(levelTarget, normalizeTaekwondoLevel(entry.level))
  addUniqueText(entryTarget, formatTaekwondoCompetitionEntry(entry, athlete, includeGender))
}

function addTaekwondoOfficials(summaryAthlete, signup) {
  addPeople(summaryAthlete.leaders, signup.leaders)
  addPeople(summaryAthlete.headCoaches, signup.headCoaches)
  addPeople(summaryAthlete.assistantCoaches, signup.assistantCoaches)
  addPeople(summaryAthlete.staff, signup.staff)
}

function addPeople(target, people) {
  const peopleList = people || []
  peopleList.forEach(person => {
    const name = person.name || ''
    const phone = person.phone ? `(${person.phone})` : ''
    addUniqueText(target, `${name}${phone}`)
  })
}

function formatTaekwondoCompetitionEntry(entry, athlete, includeGender) {
  const groupName = String(entry.groupName || '').trim()
  const gender = String(athlete.gender || '').trim()
  const level = normalizeTaekwondoLevel(entry.level)
  const parts = [groupName]
  if (includeGender && gender && !groupName.includes(gender)) parts.push(gender)
  if (level && !groupName.includes(level)) parts.push(level)
  return parts.filter(Boolean).join('') || '已报名'
}

function formatTaekwondoProjectEntry(entry) {
  const groupName = String(entry.groupName || '').trim()
  const level = normalizeTaekwondoLevel(entry.level)
  if (groupName && level && groupName.includes(level)) return groupName
  return [groupName, level].filter(Boolean).join('') || '已报名'
}

function getBirthMonth(birthdate, idCard) {
  if (birthdate) {
    const birthdateText = String(birthdate).trim()
    const match = birthdateText.match(/^(\d{4})-(\d{2})/)
    if (match) return `${match[1]}-${match[2]}`
  }

  const idCardText = String(idCard || '').trim()
  if (/^\d{17}[\dXx]$/.test(idCardText)) {
    return `${idCardText.slice(6, 10)}-${idCardText.slice(10, 12)}`
  }
  if (/^\d{15}$/.test(idCardText)) {
    return `19${idCardText.slice(6, 8)}-${idCardText.slice(8, 10)}`
  }
  return ''
}

function addUniqueText(target, value) {
  const text = String(value || '').trim()
  if (text) target.add(text)
}

function joinUniqueText(values) {
  return Array.from(values).join('、')
}

function normalizeTaekwondoLevel(level) {
  return String(level || '').replace(/KG/g, 'kg').replace(/Kg/g, 'kg')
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

function buildDetailRows(signups, includeDelegation = false) {
  const rows = []
  let index = 1

  signups.forEach(signup => {
    const teamInfo = getTeamInfo(signup)
    const athletes = signup.athletes || []
    athletes.forEach(athlete => {
      const row = [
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
      ]
      if (includeDelegation) row.splice(2, 0, athlete.delegationName || '')
      rows.push(row)
    })
  })

  return rows
}

function buildSummaryRows(signups, includeDelegation = false) {
  let rowIndex = 0
  return signups.flatMap(signup => {
    const groups = includeDelegation ? splitSignupByDelegation(signup) : [{ ...signup, teamName: '' }]
    return groups.map((teamSignup, teamIndex) => {
    const athletes = teamSignup.athletes || []
    const participantKeys = new Set()
    const athleteKeys = new Set()

    athletes.forEach(athlete => {
      participantKeys.add(athlete.participantId || `${athlete.signupType || 'individual'}-${athlete.participantName || athlete.name || rowIndex}`)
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
    const row = [
      ++rowIndex,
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
      teamIndex === 0 ? teamInfo.leaders : '',
      teamIndex === 0 ? teamInfo.coaches : '',
      teamIndex === 0 ? teamInfo.staff : ''
    ]
    if (includeDelegation) row.splice(2, 0, teamSignup.teamName || '')
    return row
    })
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
  const {
    active: signupExporting,
    label: signupExportProgressLabel,
    start: startSignupExport,
    onDownloadProgress: updateSignupDownload,
    setProcessing: setSignupProcessing,
    finish: finishSignupExport,
    fail: failSignupExport,
  } = useDownloadProgress('正在读取报名信息')

  async function exportSingleEvent(eventId, selectedEvent, getSignups, showToast) {
    if (!eventId) {
      showToast('请先选择赛事', 'error')
      return
    }
    if (signupExporting.value) return

    startSignupExport()
    try {
      const res = await getSignups(eventId, updateSignupDownload)
      const signups = res.data || []
      const approvedSignups = signups.filter(s => s.status === 'approved')

      if (approvedSignups.length === 0) {
        failSignupExport()
        showToast('该赛事暂无审核通过的报名信息', 'warning')
        return
      }

      setSignupProcessing(85)
      const XLSX = await loadXlsx()
      setSignupProcessing(92)
      const eventName = selectedEvent?.name || '未知赛事'
      const workbook = buildSignupWorkbook(XLSX, selectedEvent, approvedSignups)

      setSignupProcessing(98)
      downloadWorkbook(XLSX, workbook, eventName)
      finishSignupExport()
      showToast(`成功导出 ${approvedSignups.length} 个单位的报名信息`, 'success')
    } catch (error) {
      failSignupExport()
      console.error('导出报名信息失败:', error)
      showToast('导出报名信息失败', 'error')
    }
  }

  async function exportMultipleEvents(eventIds, events, getSignups, showToast) {
    if (eventIds.length === 0) {
      showToast('请先选择要导出的赛事', 'error')
      return
    }
    if (signupExporting.value) return

    startSignupExport()
    let exportedCount = 0
    let totalEmpty = 0

    for (const [index, eventId] of eventIds.entries()) {
      const selectedEvent = events.find(e => parseInt(e.id.replace('em-', '')) === eventId)

      try {
        const res = await getSignups(eventId, (event) => {
          const currentPercent = getDownloadPercent(event)
          if (currentPercent !== null) {
            setSignupProcessing(((index + currentPercent / 100) / eventIds.length) * 85)
          }
        })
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
      setSignupProcessing(((index + 1) / eventIds.length) * 95)
    }

    finishSignupExport()
    if (exportedCount === 0 && totalEmpty > 0) {
      showToast('所选赛事均无审核通过的报名信息', 'error')
    } else if (exportedCount > 0) {
      showToast(`成功导出 ${exportedCount} 个赛事的报名信息`, 'success')
    }
  }

  return {
    signupExporting,
    signupExportProgressLabel,
    exportSingleEvent,
    exportMultipleEvents
  }
}
