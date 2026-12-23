export function parseSportsMeetStudents(xlsx, sheet, units, students) {
  if (!sheet?.['!ref']) throw Error('文件中没有学生名单')
  const range = xlsx.utils.decode_range(sheet['!ref'])
  if (range.e.r > 20000) throw Error('一次最多导入20000行，请分批导入')
  const columns = new Map()
  for (let c = range.s.c; c <= range.e.c; c++) {
    const cell = sheet[xlsx.utils.encode_cell({r: range.s.r, c})]
    const title = String(cell?.v ?? '').trim()
    if (['姓名', '性别', '学号', '学院'].includes(title)) {
      if (columns.has(title)) throw Error(`表头重复：${title}`)
      columns.set(title, c)
    }
  }
  for (const title of ['姓名', '性别', '学号', '学院']) if (!columns.has(title)) throw Error(`缺少“${title}”列，请使用学生名单模板`)
  const ids = new Set(students.map(s => s.studentNo.trim()))
  const added = []
  for (let r = range.s.r + 1; r <= range.e.r; r++) {
    const cells = ['姓名', '性别', '学号', '学院'].map(title => sheet[xlsx.utils.encode_cell({r, c: columns.get(title)})])
    if (cells.every(cell => !String(cell?.v ?? '').trim() && !cell?.f)) continue
    if (cells.some(cell => cell?.f)) throw Error(`第${r + 1}行包含公式，请粘贴为值后导入`)
    const [name, gender, , college] = cells.map(cell => String(cell?.v ?? '').trim())
    const numberCell = cells[2]
    let studentNo = String(numberCell?.v ?? '').trim()
    if (numberCell?.t === 'n') {
      if (!Number.isSafeInteger(numberCell.v) || numberCell.v < 0 || String(numberCell.v).length > 15) throw Error(`第${r + 1}行学号可能已被Excel改写，请从原始名单复制为文本后重试`)
      studentNo = xlsx.utils.format_cell(numberCell).trim()
      if (!/^\d+$/.test(studentNo)) throw Error(`第${r + 1}行学号格式无法识别，请改为文本或普通整数`)
    } else if (numberCell?.t !== 's' || numberCell?.f) {
      throw Error(`第${r + 1}行学号无效，请填写文本学号`)
    }
    if (!name || name.length > 50) throw Error(`第${r + 1}行姓名必填且不能超过50字`)
    if (!['男', '女'].includes(gender)) throw Error(`第${r + 1}行性别须填写“男”或“女”`)
    if (!studentNo || studentNo.length > 100) throw Error(`第${r + 1}行学号必填且不能超过100字`)
    const matches = units.filter(u => u.name.trim() === college)
    if (matches.length !== 1) throw Error(`第${r + 1}行学院“${college}”未唯一匹配本届参赛学院，请在赛事配置中选择该学院，并核对名称`)
    if (ids.has(studentNo)) throw Error(`第${r + 1}行学号重复：${studentNo}`)
    ids.add(studentNo)
    added.push({name, gender, studentNo, unitId: matches[0].id})
  }
  if (!added.length) throw Error('文件只有表头或空行，请填写学生后再导入')
  return added
}
