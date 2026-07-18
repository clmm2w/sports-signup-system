import { getIdCardBirthdate, getIdCardError, normalizeIdCard } from './idCard.js'

const birthdateHeaders = ['出生日期', '生日']
const optionalPhoneHeaders = ['联系电话（选填）', '联系电话(选填)', '联系电话']

function hasContent(row) {
  return row.some((cell) => String(cell || '').trim() !== '')
}

function normalizeHeaderRow(row) {
  return row.map((item) => String(item || '').trim())
}

function isValidUserAthleteImportHeader(headers) {
  const hasOldBirthdateHeader = headers.some((value) => birthdateHeaders.includes(value))
  const hasGenericIdHeader = headers.some((value) => value === '证件号')
  const hasRequiredHeaders = headers[0] === '姓名'
    && headers[1] === '性别'
    && headers[2] === '身份证号'
  const phoneHeader = headers[3]
  const hasValidOptionalPhoneHeader = !phoneHeader || optionalPhoneHeaders.includes(phoneHeader)

  return hasRequiredHeaders && hasValidOptionalPhoneHeader && !hasOldBirthdateHeader && !hasGenericIdHeader
}

export function parseUserAthleteImportWorkbook(XLSX, workbook, options = {}) {
  const {
    unitId,
    normalizeGender,
    resolveUnitIdBySheetName,
  } = options
  const sheetNames = workbook.SheetNames || []
  const errors = []
  const records = []
  const phoneRows = new Map()
  let nonEmptySheetCount = 0

  if (!sheetNames.length) {
    return { errors: ['文件中没有可用工作表'], records }
  }

  sheetNames.forEach((sheetName) => {
    const sheet = workbook.Sheets[sheetName]
    const rows = XLSX.utils.sheet_to_json(sheet, { header: 1, raw: true, defval: '' })
    if (!rows.some(hasContent)) return
    nonEmptySheetCount += 1

    const actualHeaders = normalizeHeaderRow(rows[0] || [])
    if (!isValidUserAthleteImportHeader(actualHeaders)) {
      errors.push(`【${sheetName}】表头不匹配，请下载最新模板后填写`)
      return
    }

    const dataRows = rows.slice(1).filter(hasContent)
    if (!dataRows.length) return

    dataRows.forEach((row, rowIndex) => {
      const lineNo = rowIndex + 2
      const rowLabel = `【${sheetName}】第${lineNo}行`
      const name = String(row[0] || '').trim()
      const gender = normalizeGender(row[1])
      const idNumber = normalizeIdCard(row[2])
      const phone = String(row[3] || '').trim()
      const idCardError = getIdCardError(idNumber)
      const idBirthdate = getIdCardBirthdate(idNumber)

      if (!name) errors.push(`${rowLabel}：姓名不能为空`)
      if (!gender) errors.push(`${rowLabel}：性别仅支持男/女`)
      if (!idNumber) errors.push(`${rowLabel}：身份证号不能为空`)
      if (idNumber && idCardError) errors.push(`${rowLabel}：${idCardError}`)
      if (idNumber && !idCardError && !idBirthdate) errors.push(`${rowLabel}：批量导入仅支持大陆居民身份证`)
      if (phone) {
        if (phoneRows.has(phone)) {
          errors.push(`${rowLabel}：联系电话与${phoneRows.get(phone)}重复，多个运动员不能共用同一手机号`)
        } else {
          phoneRows.set(phone, rowLabel)
        }
      }

      if (name && gender && idNumber && !idCardError && idBirthdate) {
        records.push({
          name,
          gender,
          birthdate: idBirthdate,
          idCard: idNumber,
          phone,
          unitId: resolveUnitIdBySheetName?.(sheetName) || unitId,
        })
      }
    })
  })

  if (!nonEmptySheetCount) {
    errors.push('模板内容为空')
  } else if (!records.length && !errors.length) {
    errors.push('没有可导入的数据行')
  }

  return { errors, records }
}
