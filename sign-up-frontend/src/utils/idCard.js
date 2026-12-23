export function normalizeIdCard(value) {
  return String(value || '').trim().toUpperCase().replace(/[\s()（）/-]/g, '')
}

function formatDate(year, month, day) {
  const date = new Date(year, month - 1, day)
  if (date.getFullYear() !== year || date.getMonth() !== month - 1 || date.getDate() !== day) return ''
  return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`
}

function isValid18DigitChecksum(card) {
  const factors = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
  const checks = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2']
  const sum = factors.reduce((total, factor, index) => total + Number(card[index]) * factor, 0)
  return checks[sum % 11] === card[17]
}

export function getIdCardBirthdate(value) {
  const card = normalizeIdCard(value)
  const match18 = card.match(/^\d{6}(\d{4})(\d{2})(\d{2})\d{3}[\dX]$/)
  if (match18) {
    return formatDate(Number(match18[1]), Number(match18[2]), Number(match18[3]))
  }

  const match15 = card.match(/^\d{6}(\d{2})(\d{2})(\d{2})\d{3}$/)
  if (match15) {
    return formatDate(Number(`19${match15[1]}`), Number(match15[2]), Number(match15[3]))
  }

  return ''
}

export function getIdCardGender(value) {
  const card = normalizeIdCard(value)
  if (getIdCardError(card)) return ''
  if (/^\d{17}[\dX]$/.test(card)) {
    return Number(card[16]) % 2 === 0 ? '女' : '男'
  }
  if (/^\d{15}$/.test(card)) {
    return Number(card[14]) % 2 === 0 ? '女' : '男'
  }
  return ''
}

export function isValidChineseIdCard(value) {
  const card = normalizeIdCard(value)
  return !getIdCardError(card)
}

export function normalizeAthleteDocumentNumber(value, identityType) {
  return identityType === 'PASSPORT'
    ? String(value || '').toUpperCase().replace(/\s+/g, '')
    : normalizeIdCard(value)
}

export function getIdCardError(value, identityType) {
  const card = normalizeAthleteDocumentNumber(value, identityType)
  if (!card) return '证件号不能为空'
  if (identityType === 'PASSPORT') {
    return /^[A-Z0-9]{3,30}$/.test(card) ? '' : '护照号应为3至30位字母或数字'
  }
  if (/^\d{15}$/.test(card) || /^\d{17}[\dX]$/.test(card)) {
    if (!getIdCardBirthdate(card)) return '身份证号中的出生日期无效'
    if (card.length === 18 && !isValid18DigitChecksum(card)) return '身份证号校验位不正确'
    return ''
  }
  if (/^[A-Z]{1,2}\d{6}[0-9A]$/.test(card)) {
    return isValidHongKongChecksum(card) ? '' : '香港身份证号校验位不正确'
  }
  if (/^[157]\d{7}$/.test(card)) return ''
  if (/^[HM]\d{8}$/.test(card)) return ''
  return '证件号格式不正确，应为大陆居民身份证、香港身份证、澳门居民身份证或港澳居民来往内地通行证'
}

export function getBirthdateForAgeGroup(athlete) {
  const idBirthdate = athlete?.identityType === 'PASSPORT' ? '' : getIdCardBirthdate(athlete?.idCard)
  return athlete?.signupBirthdate || idBirthdate || String(athlete?.birthdate || '').split('T')[0]
}

function isValidHongKongChecksum(card) {
  const body = card.slice(0, -1)
  let sum = 0
  let index = 0
  if (body.length === 7) {
    sum += 36 * 9
  } else {
    sum += letterValue(body[index++]) * 9
  }
  sum += letterValue(body[index++]) * 8
  for (let weight = 7; weight >= 2; weight -= 1) {
    sum += Number(body[index++]) * weight
  }
  const check = 11 - (sum % 11)
  const expected = check === 11 ? '0' : (check === 10 ? 'A' : String(check))
  return expected === card.at(-1)
}

function letterValue(letter) {
  return letter.charCodeAt(0) - 55
}
