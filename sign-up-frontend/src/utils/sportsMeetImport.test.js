import {test} from 'node:test'
import assert from 'node:assert/strict'
import XLSX from 'xlsx'
import {parseSportsMeetStudents} from './sportsMeetImport.js'
const units = [{id:1,name:'商学院'}]
const sheet = rows => XLSX.utils.aoa_to_sheet([['姓名','性别','学号','学院'],...rows])
test('preserves text and accepts exact integer student numbers', () => {
  const result = parseSportsMeetStudents(XLSX,sheet([['甲','男','000123','商学院'],['乙','女',234,'商学院']]),units,[])
  assert.deepEqual(result.map(s=>s.studentNo),['000123','234'])
})
test('preserves number format leading zeros across workbook round trip', () => {
  const ws=sheet([['甲','男',123,'商学院']]); ws.C2.z='000000'
  const wb=XLSX.utils.book_new(); XLSX.utils.book_append_sheet(wb,ws,'学生名单')
  const read=XLSX.read(XLSX.write(wb,{type:'buffer',bookType:'xlsx'}),{type:'buffer',cellNF:true})
  assert.equal(parseSportsMeetStudents(XLSX,read.Sheets['学生名单'],units,[])[0].studentNo,'000123')
})
test('rejects potentially rounded long numeric IDs',()=>assert.throws(()=>parseSportsMeetStudents(XLSX,sheet([['甲','男',1234567890123456,'商学院']]),units,[]),/第2行学号可能/))
test('rejects duplicates before mutating existing students',()=>{
  const existing=[{studentNo:'123'}]
  assert.throws(()=>parseSportsMeetStudents(XLSX,sheet([['甲','男','456','商学院'],['乙','男','123','商学院']]),units,existing),/第3行学号重复/)
  assert.equal(existing.length,1)
})
test('reports unknown colleges and empty templates',()=>{
  assert.throws(()=>parseSportsMeetStudents(XLSX,sheet([['甲','男','123','外语学院']]),units,[]),/第2行学院/)
  assert.throws(()=>parseSportsMeetStudents(XLSX,sheet([]),units,[]),/只有表头/)
})
test('accepts reordered and padded headers but rejects formulas',()=>{
  const ws=XLSX.utils.aoa_to_sheet([[' 学号 ','学院','姓名','性别'],['001','商学院','甲','男']])
  assert.equal(parseSportsMeetStudents(XLSX,ws,units,[])[0].studentNo,'001')
  ws.A2.f='1+1'
  assert.throws(()=>parseSportsMeetStudents(XLSX,ws,units,[]),/第2行包含公式/)
})
