export function normalizeIdCard(value) {
  return String(value || '').trim().toUpperCase()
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

export function isValidChineseIdCard(value) {
  const card = normalizeIdCard(value)
  if (/^\d{15}$/.test(card)) return Boolean(getIdCardBirthdate(card))
  if (!/^\d{17}[\dX]$/.test(card)) return false
  return Boolean(getIdCardBirthdate(card)) && isValid18DigitChecksum(card)
}

export function getIdCardError(value) {
  const card = normalizeIdCard(value)
  if (!card) return '身份证号不能为空'
  if (!/^\d{15}$/.test(card) && !/^\d{17}[\dX]$/.test(card)) {
    return '身份证号格式不正确，应为15位或18位身份证号'
  }
  if (!getIdCardBirthdate(card)) return '身份证号中的出生日期无效'
  if (card.length === 18 && !isValid18DigitChecksum(card)) return '身份证号校验位不正确'
  return ''
}

export function getBirthdateForAgeGroup(athlete) {
  return getIdCardBirthdate(athlete?.idCard) || String(athlete?.birthdate || '').split('T')[0]
}
