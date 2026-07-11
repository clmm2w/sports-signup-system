export const FALLBACK_PROJECT_CATALOG = [
  { code: 0, name: '跆拳道品势(PK)', signupTypes: ['individual'] },
  { code: 1, name: '跆拳道竞技(个人)', signupTypes: ['individual'] },
  { code: 2, name: '中国跤', signupTypes: ['individual'] },
  { code: 3, name: '国际跤', signupTypes: ['individual'] },
  { code: 4, name: '拳击', signupTypes: ['individual'] },
  { code: 5, name: '柔道', signupTypes: ['individual'] },
  { code: 6, name: '柔术', signupTypes: ['individual'] },
  { code: 7, name: '空手道', signupTypes: ['individual'] },
  { code: 8, name: '跆拳道品势(个人)', signupTypes: ['individual'] },
  { code: 9, name: '跆拳道竞技(团体)', signupTypes: ['team'] },
  { code: 10, name: '混双', signupTypes: ['mixed'] },
  { code: 11, name: '跆拳道品势(团体)', signupTypes: ['team'] },
  { code: 12, name: '跆拳道击破', signupTypes: ['individual'] },
  { code: 13, name: '跆拳道幼儿体适能', signupTypes: ['individual'] },
  { code: 14, name: '跆拳道舞', signupTypes: ['team'] }
]

export async function loadProjectCatalog(contestApi) {
  try {
    const res = await contestApi.getProjectCatalog()
    if (Array.isArray(res.data) && res.data.length > 0) {
      return res.data.map(item => ({
        code: Number(item.code),
        name: item.name,
        signupTypes: item.signupTypes || ['individual']
      }))
    }
  } catch (error) {
    console.error('加载项目目录失败，使用本地目录:', error)
  }
  return FALLBACK_PROJECT_CATALOG
}

export function normalizeProjectCode(value) {
  if (value === null || value === undefined || value === '') return null
  if (typeof value === 'number' && Number.isInteger(value)) return value
  const text = String(value).trim()
  const match = text.match(/^\d+/)
  if (!match) return null
  return Number(match[0])
}

export function normalizeProjectName(value) {
  return String(value || '')
    .trim()
    .replaceAll('（', '(')
    .replaceAll('）', ')')
    .replace(/\s+/g, '')
}

export function getCatalogItem(catalog, code) {
  const normalizedCode = normalizeProjectCode(code)
  return (catalog || FALLBACK_PROJECT_CATALOG).find(item => Number(item.code) === normalizedCode) || null
}

export function getCatalogItemByName(catalog, name) {
  const normalizedName = normalizeProjectName(name)
  if (!normalizedName) return null
  return (catalog || FALLBACK_PROJECT_CATALOG).find(item => normalizeProjectName(item.name) === normalizedName) || null
}

export function getProjectCodeForExport(projectCode, contestName, catalog = FALLBACK_PROJECT_CATALOG) {
  const normalizedCode = normalizeProjectCode(projectCode)
  if (getCatalogItem(catalog, normalizedCode)) return normalizedCode
  if (normalizedCode !== null) return normalizedCode
  const item = getCatalogItemByName(catalog, contestName)
  return item ? item.code : ''
}

export function getSignupTypeLabel(type) {
  if (type === 'team') return '团队'
  if (type === 'mixed') return '混双'
  return '个人'
}

export function getGenderScopeLabel(scope) {
  if (scope === 'male') return '男子'
  if (scope === 'female') return '女子'
  if (scope === 'mixed') return '混双'
  return '不限'
}

export function parseSignupType(value) {
  const text = String(value || '').trim().toLowerCase()
  if (!text) return ''
  if (text.includes('team') || text.includes('团体') || text.includes('团队')) return 'team'
  if (text.includes('mixed') || text.includes('混双')) return 'mixed'
  if (text.includes('individual') || text.includes('个人')) return 'individual'
  return ''
}

export function parseGenderScope(value, defaultScope = 'all') {
  const text = String(value || '').trim()
  if (text.includes('混双')) return 'mixed'
  if (text.includes('男')) return 'male'
  if (text.includes('女')) return 'female'
  if (text.includes('不分') || text.includes('不限') || text.includes('混合')) return 'all'
  return defaultScope
}

export function getAllowedGenderScopes(signupType) {
  if (signupType === 'mixed') return ['mixed']
  return ['male', 'female', 'all']
}

export function getAllowedSignupTypeForProject(project) {
  return (project?.signupTypes && project.signupTypes[0]) || 'individual'
}

export function buildContestDisplayGroups(groups, contests) {
  const contestMap = new Map()
  const contestInfoMap = new Map()
  ;(contests || []).forEach(contest => {
    contestMap.set(String(contest.id), contest.name)
    contestInfoMap.set(String(contest.id), contest)
  })

  const contestGroups = new Map()
  ;(groups || []).forEach(group => {
    const contestId = String(group.contestId)
    const contestInfo = contestInfoMap.get(contestId)
    const contestName = contestMap.get(contestId) || '竞技'
    const title = contestName

    if (!contestGroups.has(contestId)) {
      contestGroups.set(contestId, {
        key: `contest-${contestId}`,
        title,
        contestId: contestInfo?.id,
        projectCode: contestInfo?.projectCode,
        rows: []
      })
    }

    const contestGroup = contestGroups.get(contestId)
    const maleItems = splitConfigItems(group.maleItems)
    const femaleItems = splitConfigItems(group.femaleItems)
    const existingRow = contestGroup.rows.find(row => canMergeDisplayRow(row, group, maleItems, femaleItems))
    const row = existingRow || {
      id: group.id,
      ids: [],
      contestId: group.contestId,
      name: group.name,
      years: group.years || '-',
      maleYears: '',
      femaleYears: '',
      maleList: [],
      femaleList: []
    }

    appendUnique(row.ids, group.id)
    appendGroupSide(row, 'male', maleItems, group.years)
    appendGroupSide(row, 'female', femaleItems, group.years)
    if (!existingRow) {
      contestGroup.rows.push(row)
    }
  })

  return Array.from(contestGroups.values()).map(contest => ({
    ...contest,
    rows: contest.rows.map(formatDisplayRow)
  }))
}

function canMergeDisplayRow(row, group, maleItems, femaleItems) {
  if (row.name !== group.name) return false
  const years = group.years || '-'
  const hasMaleConflict = maleItems.length > 0 && row.maleList.length > 0 && row.maleYears !== years
  const hasFemaleConflict = femaleItems.length > 0 && row.femaleList.length > 0 && row.femaleYears !== years
  return !hasMaleConflict && !hasFemaleConflict
}

function appendGroupSide(row, side, items, years) {
  const itemListKey = side === 'male' ? 'maleList' : 'femaleList'
  const yearsKey = side === 'male' ? 'maleYears' : 'femaleYears'
  items.forEach(item => appendUnique(row[itemListKey], item))
  if (items.length > 0) {
    appendYear(row, yearsKey, years)
  }
}

function appendYear(row, key, years) {
  const value = years || row.years || '-'
  const existing = row[key] ? row[key].split('；') : []
  if (!existing.includes(value)) {
    row[key] = existing.concat(value).join('；')
  }
}

function appendUnique(list, value) {
  if (value !== null && value !== undefined && value !== '' && !list.includes(value)) {
    list.push(value)
  }
}

function splitConfigItems(items) {
  if (!items) return []
  return String(items)
    .split(/[,，、;；\n\r]+/)
    .map(item => item.trim())
    .filter(Boolean)
}

function formatDisplayRow(row) {
  const male = row.maleList.join('、')
  const female = row.femaleList.join('、')
  const maleYears = row.maleYears || row.years
  const femaleYears = row.femaleYears || row.years
  return {
    ...row,
    male,
    female,
    maleYears,
    femaleYears,
    years: maleYears === femaleYears ? maleYears : `男：${maleYears} / 女：${femaleYears}`
  }
}

export function downloadEventConfigTemplate(XLSX, catalog = FALLBACK_PROJECT_CATALOG) {
  const workbook = XLSX.utils.book_new()
  const headers = ['项目编号', '竞赛项目', '项目组别', '开始年龄段', '结束年龄段', '报名类型', '性别范围', '级别名称']
  const rows = [headers, ...buildTemplateExampleRows(catalog)]
  const configSheet = XLSX.utils.aoa_to_sheet(rows)
  configSheet['!cols'] = [10, 24, 16, 14, 14, 12, 12, 18].map(wch => ({ wch }))
  XLSX.utils.book_append_sheet(workbook, configSheet, '填写示例')

  const catalogSheet = XLSX.utils.aoa_to_sheet([
    ['项目编号', '标准项目名称', '允许报名类型'],
    ...catalog.map(item => [item.code, item.name, (item.signupTypes || []).map(getSignupTypeLabel).join('、')])
  ])
  catalogSheet['!cols'] = [10, 26, 18].map(wch => ({ wch }))
  XLSX.utils.book_append_sheet(workbook, catalogSheet, '项目编号说明')

  XLSX.writeFile(workbook, '竞赛项目模板.xlsx')
}

function buildTemplateExampleRows(catalog) {
  return (catalog || FALLBACK_PROJECT_CATALOG).flatMap(item => {
    const signupType = getAllowedSignupTypeForProject(item)
    const base = {
      code: item.code,
      name: item.name,
      groupName: getExampleGroupName(item.code),
      startDate: getExampleDates(item.code)[0],
      endDate: getExampleDates(item.code)[1],
      levelName: getExampleLevelName(item.code)
    }
    if (signupType === 'team') {
      return [
        toTemplateRow(base, signupType, '男子', `${base.levelName}-男子`),
        toTemplateRow(base, signupType, '女子', `${base.levelName}-女子`),
        toTemplateRow(base, signupType, '不限', `${base.levelName}-不限`)
      ]
    }
    if (signupType === 'mixed') {
      return [toTemplateRow(base, signupType, '混双', base.levelName)]
    }
    return [
      toTemplateRow(base, signupType, '男子', getExampleLevelName(item.code, 'male')),
      toTemplateRow(base, signupType, '女子', getExampleLevelName(item.code, 'female'))
    ]
  })
}

function toTemplateRow(base, signupType, genderScope, levelName) {
  return [
    base.code,
    base.name,
    base.groupName,
    base.startDate,
    base.endDate,
    getSignupTypeLabel(signupType),
    genderScope,
    levelName
  ]
}

function getExampleGroupName(code) {
  if (code === 0 || code === 8) return '小学组'
  if (code === 10) return '少年混双组'
  return '少年组'
}

function getExampleDates(code) {
  if (code === 0 || code === 8) return ['2014-01-01', '2018-12-31']
  return ['2011-01-01', '2015-12-31']
}

function getExampleLevelName(code, genderScope = 'all') {
  if (code === 0) return 'PK赛'
  if (code === 8) return '初级'
  if (code === 9) return '团体竞技'
  if (code === 10) return '混双'
  if (genderScope === 'female') return '46-52KG'
  return '48-55KG'
}

export function parseEventConfigWorkbook(XLSX, workbook, { eventId, catalog, existingContests = [] }) {
  const firstSheet = workbook.Sheets[workbook.SheetNames[0]]
  const jsonData = XLSX.utils.sheet_to_json(firstSheet, { defval: '' })
  const errors = []
  const contestMap = new Map()
  const mergedGroups = new Map()
  const existingCodes = new Set()
  const existingNames = new Set()

  existingContests.forEach(contest => {
    const code = normalizeProjectCode(contest.projectCode)
    if (code !== null) existingCodes.add(code)
    if (contest.name) existingNames.add(normalizeProjectName(contest.name))
  })

  jsonData.forEach((row, index) => {
    const lineNo = index + 2
    if (isBlankRow(row)) return

    const rawCode = getCell(row, ['项目编号', '编号', '项目代码'])
    const projectCode = normalizeProjectCode(rawCode)
    const project = getCatalogItem(catalog, projectCode)
    if (projectCode === null) {
      errors.push(`第${lineNo}行：项目编号不能为空`)
      return
    }
    if (!project) {
      errors.push(`第${lineNo}行：项目编号必须在 ${getCatalogCodeRange(catalog)} 范围内`)
      return
    }

    if (existingCodes.has(projectCode) || existingNames.has(normalizeProjectName(project.name))) {
      errors.push(`第${lineNo}行：该赛事已存在项目编号 ${projectCode}，请使用手动设置项目修改或先删除旧配置`)
      return
    }

    const contestName = getCell(row, ['竞赛项目', '项目', '竞赛', '项目名称'])
    if (contestName && normalizeProjectName(contestName) !== normalizeProjectName(project.name)) {
      errors.push(`第${lineNo}行：项目编号 ${projectCode} 对应的项目名称应为「${project.name}」`)
      return
    }

    const groupName = getCell(row, ['项目组别', '组别', '组', '组名'])
    if (!groupName) {
      errors.push(`第${lineNo}行：项目组别不能为空`)
      return
    }

    const levelName = getCell(row, ['级别名称', '项目级别', '级别'])
    if (!levelName) {
      errors.push(`第${lineNo}行：级别名称不能为空`)
      return
    }

    const allowedSignupType = getAllowedSignupTypeForProject(project)
    const explicitSignupType = parseSignupType(getCell(row, ['报名类型', '参赛类型', '类型'])) ||
      parseSignupType(getCell(row, ['项目级别']))
    const signupType = explicitSignupType || allowedSignupType
    if (signupType !== allowedSignupType) {
      errors.push(`第${lineNo}行：项目编号 ${projectCode} 只允许${getSignupTypeLabel(allowedSignupType)}报名`)
      return
    }

    const genderScope = allowedSignupType === 'mixed'
      ? 'mixed'
      : parseGenderScope(getCell(row, ['性别范围', '性别', '项目级别']), 'all')
    if (!getAllowedGenderScopes(allowedSignupType).includes(genderScope)) {
      errors.push(`第${lineNo}行：性别范围不支持当前报名类型`)
      return
    }

    if (!contestMap.has(projectCode)) {
      contestMap.set(projectCode, {
        eventId,
        projectCode,
        name: project.name
      })
    }

    const startDate = formatExcelDate(XLSX, getCell(row, ['开始年龄段', '开始日期', '出生开始']))
    const endDate = formatExcelDate(XLSX, getCell(row, ['结束年龄段', '结束日期', '出生结束']))
    const years = startDate && endDate ? `${startDate} 至 ${endDate}` : '-'
    const mergeKey = `${projectCode}|${groupName}|${years}`
    if (!mergedGroups.has(mergeKey)) {
      mergedGroups.set(mergeKey, {
        projectCode,
        groupName,
        years,
        maleItems: '',
        femaleItems: '',
        items: []
      })
    }

    const group = mergedGroups.get(mergeKey)
    addLevelToGroup(group, { signupType, genderScope, itemName: levelName })
  })

  if (contestMap.size === 0 && errors.length === 0) {
    errors.push('未找到竞赛项目数据，请检查Excel格式')
  }

  return {
    errors,
    contestsToCreate: Array.from(contestMap.values()),
    groupRows: Array.from(mergedGroups.values())
  }
}

function getCell(row, keys) {
  for (const key of keys) {
    const value = row[key]
    if (value !== null && value !== undefined && String(value).trim() !== '') {
      return String(value).trim()
    }
  }
  return ''
}

function getCatalogCodeRange(catalog) {
  const codes = (catalog || FALLBACK_PROJECT_CATALOG)
    .map(item => Number(item.code))
    .filter(code => Number.isFinite(code))
  if (codes.length === 0) return '有效项目编号'
  return `${Math.min(...codes)}-${Math.max(...codes)}`
}

function isBlankRow(row) {
  return Object.values(row || {}).every(value => String(value || '').trim() === '')
}

function addLevelToGroup(group, item) {
  const exists = group.items.some(existing =>
    existing.signupType === item.signupType &&
    existing.genderScope === item.genderScope &&
    existing.itemName === item.itemName
  )
  if (!exists) group.items.push(item)

  if (item.genderScope === 'male') {
    group.maleItems = appendLevel(group.maleItems, item.itemName)
  } else if (item.genderScope === 'female') {
    group.femaleItems = appendLevel(group.femaleItems, item.itemName)
  } else {
    group.maleItems = appendLevel(group.maleItems, item.itemName)
    group.femaleItems = appendLevel(group.femaleItems, item.itemName)
  }
}

function appendLevel(current, level) {
  const parts = String(current || '').split(',').map(item => item.trim()).filter(Boolean)
  if (!parts.includes(level)) parts.push(level)
  return parts.join(',')
}

function formatExcelDate(XLSX, value) {
  if (!value) return ''
  if (typeof value === 'string' && !/^\d+(\.\d+)?$/.test(value.trim())) return value.trim()
  const numericValue = typeof value === 'string' ? Number(value.trim()) : value
  const date = XLSX.SSF.parse_date_code(numericValue)
  if (!date) return ''
  const d = new Date(date.y, date.m - 1, date.d)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}
