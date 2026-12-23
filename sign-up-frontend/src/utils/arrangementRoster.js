import { loadXlsx } from './xlsxLoader.js'

export async function buildArrangementRoster(eventId, getPage) {
  const rows = []
  const seen = new Set()
  let total
  for (let page = 1; ; page++) {
    const { data } = await getPage({ eventId, page, size: 100 })
    total ??= data.total
    if (total > 65535) throw new Error('报名明细超出 XLS 单表行数限制')
    if (!Number.isInteger(total) || data.total !== total || data.page !== page ||
        !Array.isArray(data.items) || data.items.length !== Math.min(100, total - seen.size)) {
      throw new Error('报名明细不完整，请重新导出')
    }
    for (const detail of data.items) {
      if (!detail.id || seen.has(detail.id) || Number(detail.eventId) !== Number(eventId)) {
        throw new Error('报名明细发生变化，请重新导出')
      }
      seen.add(detail.id)
      if (detail.status !== 'approved' || detail.signupType !== 'individual') continue
      rows.push([
        detail.participantNumber || detail.athleteNumber,
        detail.athleteName || detail.participantName,
        detail.athleteGender,
        detail.unitName,
        detail.contestGroupName,
        detail.item
      ])
    }
    if (seen.size === total) break
  }
  if (!rows.length) throw new Error('该赛事暂无审核通过的个人报名')
  rows.sort((a, b) => String(a[0]).localeCompare(String(b[0]), 'zh-CN', { numeric: true }))
  const XLSX = await loadXlsx()
  const sheet = XLSX.utils.aoa_to_sheet([
    ['运动员号', '姓名', '性别', '单位简称', '组别', '级别'],
    ...rows.map(row => row.map(value => String(value ?? '').trim()))
  ])
  sheet['!cols'] = [12, 16, 8, 32, 22, 22].map(wch => ({ wch }))
  const workbook = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(workbook, sheet, '运动员名单')
  return XLSX.write(workbook, { bookType: 'biff8', type: 'array' })
}
