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
  { code: 14, name: '跆拳道舞', signupTypes: ['team'] },
  { code: 15, name: '电子竞速', signupTypes: ['individual'] }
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

export function getDisplayGenderScopeLabel(scope, signupType = 'individual', projectCode = null, hasGenderRule = false) {
  if (scope === 'male') return '男子组'
  if (scope === 'female') return '女子组'
  if (scope === 'mixed' || signupType === 'mixed') return '混双'
  if (signupType === 'team' && Number(projectCode) === 11 && scope === 'all') return '混团'
  if (signupType === 'team' && scope === 'all' && hasGenderRule) return '混合组'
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
  if (text.includes('混团')) return 'all'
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

export function normalizeTeamMemberRules(source = {}) {
  return {
    minMembers: normalizeRuleNumber(source.minMembers),
    maxMembers: normalizeRuleNumber(source.maxMembers),
    minMale: normalizeRuleNumber(source.minMale),
    maxMale: normalizeRuleNumber(source.maxMale),
    minFemale: normalizeRuleNumber(source.minFemale),
    maxFemale: normalizeRuleNumber(source.maxFemale)
  }
}

export function hasTeamMemberRule(source = {}) {
  const rules = normalizeTeamMemberRules(source)
  return Object.values(rules).some(value => value !== null)
}

export function hasTeamGenderRule(source = {}) {
  const rules = normalizeTeamMemberRules(source)
  return [rules.minMale, rules.maxMale, rules.minFemale, rules.maxFemale].some(value => value !== null)
}

export function formatTeamMemberRule(source = {}) {
  const rules = normalizeTeamMemberRules(source)
  const parts = []
  appendRulePart(parts, '人数', rules.minMembers, rules.maxMembers)
  appendRulePart(parts, '男', rules.minMale, rules.maxMale)
  appendRulePart(parts, '女', rules.minFemale, rules.maxFemale)
  return parts.join('；')
}

export function inferTeamMemberRules({ projectCode, signupType, genderScope, itemName } = {}) {
  if (signupType !== 'team') return {}
  const code = Number(projectCode)
  const scope = normalizeGenderScope(genderScope)
  const level = String(itemName || '')
  if (code === 9 && scope === 'all' && (level.includes('混合团体竞技') || (level.includes('2名男子') && level.includes('女子仅报一人')))) {
    return { minMembers: 3, maxMembers: 4, minMale: 2, maxMale: 2, minFemale: 1, maxFemale: 2 }
  }
  if (code === 11 && scope === 'male') {
    return { minMembers: 3, maxMembers: 3, minMale: 3, maxMale: 3, minFemale: 0, maxFemale: 0 }
  }
  if (code === 11 && scope === 'female') {
    return { minMembers: 3, maxMembers: 3, minMale: 0, maxMale: 0, minFemale: 3, maxFemale: 3 }
  }
  if (code === 11 && scope === 'all') {
    return { minMembers: 3, maxMembers: 3 }
  }
  return {}
}

export function mergeTeamMemberRules(explicitRules = {}, inferredRules = {}) {
  const explicit = normalizeTeamMemberRules(explicitRules)
  const inferred = normalizeTeamMemberRules(inferredRules)
  return {
    minMembers: explicit.minMembers ?? inferred.minMembers,
    maxMembers: explicit.maxMembers ?? inferred.maxMembers,
    minMale: explicit.minMale ?? inferred.minMale,
    maxMale: explicit.maxMale ?? inferred.maxMale,
    minFemale: explicit.minFemale ?? inferred.minFemale,
    maxFemale: explicit.maxFemale ?? inferred.maxFemale
  }
}

export function isTeamMemberRuleSatisfied(ruleSource = {}, members = []) {
  const rules = normalizeTeamMemberRules(ruleSource)
  if (!Object.values(rules).some(value => value !== null)) return true
  const total = members.length
  const male = members.filter(member => member.gender === '男').length
  const female = members.filter(member => member.gender === '女').length
  return isRuleCountInRange(total, rules.minMembers, rules.maxMembers) &&
    isRuleCountInRange(male, rules.minMale, rules.maxMale) &&
    isRuleCountInRange(female, rules.minFemale, rules.maxFemale)
}

export function validateTeamMemberRules(ruleSource = {}) {
  const rules = normalizeTeamMemberRules(ruleSource)
  const errors = []
  validateRuleRange(errors, '总人数', rules.minMembers, rules.maxMembers)
  validateRuleRange(errors, '男子人数', rules.minMale, rules.maxMale)
  validateRuleRange(errors, '女子人数', rules.minFemale, rules.maxFemale)
  if (rules.maxMembers !== null) {
    if (rules.minMale !== null && rules.minMale > rules.maxMembers) errors.push('男子最少不能大于总人数最多')
    if (rules.minFemale !== null && rules.minFemale > rules.maxMembers) errors.push('女子最少不能大于总人数最多')
    if (rules.minMale !== null && rules.minFemale !== null && rules.minMale + rules.minFemale > rules.maxMembers) {
      errors.push('男子最少和女子最少之和不能大于总人数最多')
    }
  }
  if (rules.minMembers !== null && rules.maxMale !== null && rules.maxFemale !== null && rules.maxMale + rules.maxFemale < rules.minMembers) {
    errors.push('男子最多和女子最多之和不能小于总人数最少')
  }
  return errors
}

function normalizeRuleNumber(value) {
  if (value === null || value === undefined || value === '') return null
  const number = Number(value)
  if (!Number.isInteger(number)) return null
  return number
}

function appendRulePart(parts, label, min, max) {
  if (min === null && max === null) return
  if (min !== null && max !== null && min === max) {
    parts.push(`${label}：${min}人`)
  } else if (min !== null && max !== null) {
    parts.push(`${label}：${min}-${max}人`)
  } else if (min !== null) {
    parts.push(`${label}：不少于${min}人`)
  } else {
    parts.push(`${label}：不超过${max}人`)
  }
}

function isRuleCountInRange(value, min, max) {
  if (min !== null && value < min) return false
  return max === null || value <= max
}

function validateRuleRange(errors, label, min, max) {
  if (min !== null && min < 0) errors.push(`${label}最少不能为负数`)
  if (max !== null && max < 0) errors.push(`${label}最多不能为负数`)
  if (min !== null && max !== null && min > max) errors.push(`${label}最少不能大于最多`)
}

export function buildContestDisplayGroups(groups, contests, groupItems = [], { includeEmpty = false } = {}) {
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
    const displayCells = collectDisplayCells(group, groupItems, contestInfo)
    const existingRow = contestGroup.rows.find(row => canMergeDisplayRow(row, group, displayCells))
    const row = existingRow || {
      id: group.id,
      ids: [],
      contestId: group.contestId,
      name: group.name,
      years: group.years || '-',
      cellMap: new Map()
    }

    appendUnique(row.ids, group.id)
    displayCells.forEach(cell => appendDisplayCell(row, cell, group.years))
    if (!existingRow) {
      contestGroup.rows.push(row)
    }
  })

  if (includeEmpty) {
    for (const contest of contests || []) {
      const contestId = String(contest.id)
      if (!contestGroups.has(contestId)) {
        contestGroups.set(contestId, {
          key: `contest-${contestId}`,
          title: contest.name,
          contestId: contest.id,
          projectCode: contest.projectCode,
          rows: []
        })
      }
    }
  }

  return Array.from(contestGroups.values()).map(contest => ({
    ...contest,
    rows: contest.rows.map(formatDisplayRow)
  }))
}

function collectDisplayCells(group, groupItems, contestInfo) {
  const configuredItems = (groupItems || []).filter(item => Number(item.contestGroupId) === Number(group.id))
  if (configuredItems.length > 0) {
    const cellMap = new Map()
    configuredItems.forEach(item => {
      const signupType = item.signupType || 'individual'
      const genderScope = normalizeGenderScope(item.genderScope)
      const key = getDisplayCellKey(signupType, genderScope, contestInfo)
      if (!cellMap.has(key)) {
        const hasGenderRule = hasTeamGenderRule(item)
        cellMap.set(key, {
          key,
          order: getDisplayCellOrder(signupType, genderScope, contestInfo),
          title: getDisplayGenderScopeLabel(genderScope, signupType, contestInfo?.projectCode, hasGenderRule),
          items: [],
          itemDetails: []
        })
      }
      const target = cellMap.get(key)
      if (target.title === '不限' && hasTeamGenderRule(item)) {
        target.title = getDisplayGenderScopeLabel(genderScope, signupType, contestInfo?.projectCode, true)
      }
      splitConfigItems(item.itemName).forEach(level => appendDisplayItem(target, level, item))
    })
    return Array.from(cellMap.values()).filter(cell => cell.items.length > 0).sort(compareDisplayCells)
  }

  const maleItems = splitConfigItems(group.maleItems)
  const femaleItems = splitConfigItems(group.femaleItems)
  if (isMixedContest(contestInfo)) {
    const items = []
    ;[...maleItems, ...femaleItems].forEach(item => appendUnique(items, item))
    return items.length ? [{ key: 'mixed', order: 30, title: '混双', items, itemDetails: items.map(name => ({ name, ruleText: '' })) }] : []
  }

  const cells = []
  if (maleItems.length > 0) {
    cells.push({ key: 'male', order: 10, title: '男子组', items: maleItems, itemDetails: maleItems.map(name => ({ name, ruleText: '' })) })
  }
  if (femaleItems.length > 0) {
    cells.push({ key: 'female', order: 20, title: '女子组', items: femaleItems, itemDetails: femaleItems.map(name => ({ name, ruleText: '' })) })
  }
  return cells
}

function normalizeGenderScope(scope) {
  return scope && String(scope).trim() ? String(scope).trim() : 'all'
}

function getDisplayCellKey(signupType, genderScope, contestInfo) {
  if (signupType === 'mixed' || genderScope === 'mixed') return 'mixed'
  if (signupType === 'team' && Number(contestInfo?.projectCode) === 11 && genderScope === 'all') return 'team-all'
  return genderScope
}

function getDisplayCellOrder(signupType, genderScope, contestInfo) {
  if (genderScope === 'male') return 10
  if (genderScope === 'female') return 20
  if (signupType === 'mixed' || genderScope === 'mixed') return 30
  if (signupType === 'team' && Number(contestInfo?.projectCode) === 11 && genderScope === 'all') return 30
  return 40
}

function compareDisplayCells(a, b) {
  return a.order - b.order || String(a.title).localeCompare(String(b.title), 'zh-CN')
}

function isMixedContest(contestInfo) {
  return Number(contestInfo?.projectCode) === 10 || String(contestInfo?.name || '').includes('混双')
}

function canMergeDisplayRow(row, group, displayCells) {
  if (row.name !== group.name) return false
  const years = group.years || '-'
  return !displayCells.some(cell => {
    const existing = row.cellMap.get(cell.key)
    return cell.items.length > 0 && existing?.items.length > 0 && !existing.yearsList.includes(years)
  })
}

function appendDisplayCell(row, cell, years) {
  if (!row.cellMap.has(cell.key)) {
    row.cellMap.set(cell.key, {
      key: cell.key,
      title: cell.title,
      order: cell.order,
      items: [],
      itemDetails: [],
      yearsList: []
    })
  }
  const target = row.cellMap.get(cell.key)
  cell.items.forEach(item => appendUnique(target.items, item))
  ;(cell.itemDetails || cell.items.map(name => ({ name, ruleText: '' }))).forEach(item => appendUniqueDisplayItem(target.itemDetails, item))
  if (cell.items.length > 0) {
    appendUnique(target.yearsList, years || row.years || '-')
  }
}

function appendDisplayItem(cell, level, source = {}) {
  appendUnique(cell.items, level)
  appendUniqueDisplayItem(cell.itemDetails, {
    name: level,
    ruleText: formatTeamMemberRule(source)
  })
}

function appendUniqueDisplayItem(list, item) {
  if (!item || !item.name) return
  const key = `${item.name}|${item.ruleText || ''}`
  if (list.some(existing => `${existing.name}|${existing.ruleText || ''}` === key)) return
  list.push({
    name: item.name,
    ruleText: item.ruleText || ''
  })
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
  const displayCells = Array.from(row.cellMap.values())
    .sort(compareDisplayCells)
    .map(cell => ({
      ...cell,
      value: formatDisplayCellValue(cell),
      years: cell.yearsList.length ? cell.yearsList.join('；') : row.years
    }))
  if (displayCells.length === 0) {
    displayCells.push({
      key: 'empty',
      title: '项目',
      order: 99,
      items: [],
      value: '暂无级别',
      years: row.years
    })
  }
  const maleCell = displayCells.find(cell => cell.key === 'male')
  const femaleCell = displayCells.find(cell => cell.key === 'female')
  const male = maleCell?.value || ''
  const female = femaleCell?.value || ''
  const maleYears = maleCell?.years || row.years
  const femaleYears = femaleCell?.years || row.years
  return {
    ...row,
    cellMap: undefined,
    displayCells,
    male,
    female,
    maleYears,
    femaleYears,
    years: maleYears === femaleYears ? maleYears : `男：${maleYears} / 女：${femaleYears}`
  }
}

function formatDisplayCellValue(cell) {
  const details = cell.itemDetails && cell.itemDetails.length
    ? cell.itemDetails
    : cell.items.map(name => ({ name, ruleText: '' }))
  return details.map(item => item.ruleText ? `${item.name}（${item.ruleText}）` : item.name).join('、')
}

export function downloadEventConfigTemplate(XLSX, catalog = FALLBACK_PROJECT_CATALOG) {
  const workbook = XLSX.utils.book_new()
  const headers = ['项目编号', '竞赛项目', '项目组别', '开始年龄段', '结束年龄段', '报名类型', '性别范围', '级别名称', '总人数最少', '总人数最多', '男子最少', '男子最多', '女子最少', '女子最多']
  const rows = [headers, ...buildTemplateExampleRows(catalog)]
  const configSheet = XLSX.utils.aoa_to_sheet(rows)
  configSheet['!cols'] = [10, 24, 16, 14, 14, 12, 12, 28, 12, 12, 12, 12, 12, 12].map(wch => ({ wch }))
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
      if (Number(item.code) === 11) {
        return [
          toTemplateRow(base, signupType, '男子', base.levelName),
          toTemplateRow(base, signupType, '女子', base.levelName),
          toTemplateRow(base, signupType, '混团', base.levelName)
        ]
      }
      return [
        toTemplateRow(base, signupType, '男子', `${base.levelName}-男子`),
        toTemplateRow(base, signupType, '女子', `${base.levelName}-女子`),
        toTemplateRow(base, signupType, '不限', base.levelName, Number(item.code) === 9
          ? { minMembers: 3, maxMembers: 4, minMale: 2, maxMale: 2, minFemale: 1, maxFemale: 2 }
          : {})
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

function toTemplateRow(base, signupType, genderScope, levelName, explicitRules = {}) {
  const rules = mergeTeamMemberRules(explicitRules, inferTeamMemberRules({
    projectCode: base.code,
    signupType,
    genderScope: parseGenderScope(genderScope, 'all'),
    itemName: levelName
  }))
  return [
    base.code,
    base.name,
    base.groupName,
    base.startDate,
    base.endDate,
    getSignupTypeLabel(signupType),
    genderScope,
    levelName,
    rules.minMembers ?? '',
    rules.maxMembers ?? '',
    rules.minMale ?? '',
    rules.maxMale ?? '',
    rules.minFemale ?? '',
    rules.maxFemale ?? ''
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
  if (code === 11) return '太极5章'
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
    const errorCountBeforeRule = errors.length
    const explicitRules = parseTeamMemberRuleRow(row, lineNo, errors)
    if (errors.length > errorCountBeforeRule) return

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
    const rules = mergeTeamMemberRules(explicitRules, inferTeamMemberRules({
      projectCode,
      signupType,
      genderScope,
      itemName: levelName
    }))
    const ruleErrors = validateTeamMemberRules(rules)
    if (ruleErrors.length > 0) {
      errors.push(`第${lineNo}行：${ruleErrors[0]}`)
      return
    }
    addLevelToGroup(group, { signupType, genderScope, itemName: levelName, ...rules })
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

function parseTeamMemberRuleRow(row, lineNo, errors) {
  return {
    minMembers: parseRuleCell(row, ['总人数最少', '总人数下限', '最少人数', '团队人数最少'], lineNo, errors),
    maxMembers: parseRuleCell(row, ['总人数最多', '总人数上限', '最多人数', '团队人数最多'], lineNo, errors),
    minMale: parseRuleCell(row, ['男子最少', '男最少', '男生最少', '男队员最少'], lineNo, errors),
    maxMale: parseRuleCell(row, ['男子最多', '男最多', '男生最多', '男队员最多'], lineNo, errors),
    minFemale: parseRuleCell(row, ['女子最少', '女最少', '女生最少', '女队员最少'], lineNo, errors),
    maxFemale: parseRuleCell(row, ['女子最多', '女最多', '女生最多', '女队员最多'], lineNo, errors)
  }
}

function parseRuleCell(row, keys, lineNo, errors) {
  const raw = getCell(row, keys)
  if (!raw) return null
  const number = Number(raw)
  if (!Number.isInteger(number)) {
    errors.push(`第${lineNo}行：${keys[0]}必须是整数`)
    return null
  }
  return number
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
    existing.itemName === item.itemName &&
    sameTeamMemberRules(existing, item)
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

function sameTeamMemberRules(first, second) {
  const a = normalizeTeamMemberRules(first)
  const b = normalizeTeamMemberRules(second)
  return a.minMembers === b.minMembers &&
    a.maxMembers === b.maxMembers &&
    a.minMale === b.minMale &&
    a.maxMale === b.maxMale &&
    a.minFemale === b.minFemale &&
    a.maxFemale === b.maxFemale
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
