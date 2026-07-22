import { isCountryCode } from './countries'
import { getIdCardError, normalizeIdCard } from './idCard'

export const IDENTITY_TYPES = Object.freeze({
  MAINLAND_ID_CARD: 'MAINLAND_ID_CARD',
  HONG_KONG_ID_CARD: 'HONG_KONG_ID_CARD',
  MACAU_ID_CARD: 'MACAU_ID_CARD',
  HOME_RETURN_PERMIT: 'HOME_RETURN_PERMIT',
  PASSPORT: 'PASSPORT',
  LEGACY_UNKNOWN: 'LEGACY_UNKNOWN',
})

export const identityTypeOptions = [
  { value: IDENTITY_TYPES.MAINLAND_ID_CARD, label: '大陆居民身份证' },
  { value: IDENTITY_TYPES.HONG_KONG_ID_CARD, label: '香港身份证' },
  { value: IDENTITY_TYPES.MACAU_ID_CARD, label: '澳门身份证' },
  { value: IDENTITY_TYPES.HOME_RETURN_PERMIT, label: '港澳居民来往内地通行证' },
  { value: IDENTITY_TYPES.PASSPORT, label: '护照' },
]

export function inferIdentityType(value) {
  const number = normalizeIdCard(value)
  if (/^\d{15}$/.test(number) || /^\d{17}[\dX]$/.test(number)) return IDENTITY_TYPES.MAINLAND_ID_CARD
  if (/^[A-Z]{1,2}\d{6}[0-9A]$/.test(number)) return IDENTITY_TYPES.HONG_KONG_ID_CARD
  if (/^[157]\d{7}$/.test(number)) return IDENTITY_TYPES.MACAU_ID_CARD
  if (/^[HM]\d{8}$/.test(number)) return IDENTITY_TYPES.HOME_RETURN_PERMIT
  return IDENTITY_TYPES.LEGACY_UNKNOWN
}

export function getFixedIssuingCountry(identityType) {
  if (identityType === IDENTITY_TYPES.HONG_KONG_ID_CARD) return 'HK'
  if (identityType === IDENTITY_TYPES.MACAU_ID_CARD) return 'MO'
  if (identityType === IDENTITY_TYPES.MAINLAND_ID_CARD || identityType === IDENTITY_TYPES.HOME_RETURN_PERMIT) return 'CN'
  return ''
}

export function normalizeIdentityNumber(identityType, value) {
  if (identityType === IDENTITY_TYPES.PASSPORT) {
    return String(value || '').trim().toUpperCase().replace(/\s+/g, '')
  }
  return normalizeIdCard(value)
}

export function getIdentityDocumentError(identityType, issuingCountry, value) {
  const number = normalizeIdentityNumber(identityType, value)
  if (!number) return '证件号不能为空'

  if (identityType === IDENTITY_TYPES.PASSPORT) {
    if (!isCountryCode(issuingCountry)) return '请选择列表中的签发国家或地区'
    return /^[A-Z0-9]{3,30}$/.test(number) ? '' : '护照号应为3至30位字母或数字'
  }

  const inferredType = inferIdentityType(number)
  if (inferredType !== identityType) return '证件号与证件类型不匹配'
  return getIdCardError(number)
}

export function isMainlandIdentity(identityType) {
  return identityType === IDENTITY_TYPES.MAINLAND_ID_CARD
}
