const ISO_ALPHA2_CODES = `
AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ
CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK FM FO FR
GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ID IE IL IM IN IO IQ IR IS IT JE JM JO JP
KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR MS MT
MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO RS RU RW
SA SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TC TD TF TG TH TJ TK TL TM TN TO TR TT TV TW TZ UA UG
UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW
`.trim().split(/\s+/)

const COMMON_ALIASES = {
  AU: ['澳洲'],
  BN: ['文莱'],
  CD: ['刚果金', '民主刚果'],
  CG: ['刚果布'],
  CI: ['象牙海岸'],
  CN: ['中国大陆', '大陆'],
  CZ: ['捷克'],
  GB: ['英国', '联合王国'],
  HK: ['中国香港', '香港'],
  KR: ['韩国', '南韩'],
  KP: ['朝鲜', '北韩'],
  LA: ['老挝'],
  MO: ['中国澳门', '澳门'],
  MM: ['缅甸'],
  NZ: ['纽西兰'],
  RU: ['俄罗斯'],
  SG: ['新加坡'],
  TW: ['中国台湾', '台湾'],
  US: ['美国', '美利坚'],
  VA: ['梵蒂冈'],
  VN: ['越南'],
}

const zhNames = new Intl.DisplayNames(['zh-CN'], { type: 'region' })
const enNames = new Intl.DisplayNames(['en'], { type: 'region' })

export const countries = ISO_ALPHA2_CODES.map((code) => {
  const zhName = zhNames.of(code) || code
  const enName = enNames.of(code) || code
  const aliases = COMMON_ALIASES[code] || []
  return {
    code,
    zhName,
    enName,
    aliases,
    label: `${zhName}（${enName}）· ${code}`,
    searchText: [code, zhName, enName, ...aliases].join(' ').toLocaleLowerCase(),
  }
}).sort((left, right) => left.zhName.localeCompare(right.zhName, 'zh-CN'))

const countryCodeSet = new Set(ISO_ALPHA2_CODES)

export function isCountryCode(value) {
  return countryCodeSet.has(String(value || '').trim().toUpperCase())
}

export function getCountryByCode(value) {
  const code = String(value || '').trim().toUpperCase()
  return countries.find((country) => country.code === code) || null
}

export function searchCountries(value) {
  const keyword = String(value || '').trim().toLocaleLowerCase()
  if (!keyword) return countries
  return countries
    .filter((country) => country.searchText.includes(keyword))
    .map((country) => {
      const names = [country.zhName, country.enName, ...country.aliases].map((name) => name.toLocaleLowerCase())
      let score = 4
      if (country.code.toLocaleLowerCase() === keyword) score = 0
      else if (names.includes(keyword)) score = 1
      else if (country.code.toLocaleLowerCase().startsWith(keyword)) score = 2
      else if (names.some((name) => name.startsWith(keyword))) score = 3
      return { country, score }
    })
    .sort((left, right) => left.score - right.score || left.country.zhName.localeCompare(right.country.zhName, 'zh-CN'))
    .map(({ country }) => country)
}
