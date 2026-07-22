import fs from 'node:fs'

const [inputPath, outputPath] = process.argv.slice(2)
if (!inputPath || !outputPath) {
  throw new Error('Usage: node patch-production-signup-safety.mjs <input-js> <output-js>')
}

let source = fs.readFileSync(inputPath, 'utf8')

const replacements = [
  [
    'if(!e)return;let[t,n]=await Promise.all([de.getBySignupId(e.id),me.getBySignupId(e.id)])',
    'if(!e)return!1;let[t,n]=await Promise.all([de.getBySignupId(e.id),me.getBySignupId(e.id)])'
  ],
  [
    'Y.value=Array.from(i)}catch(e){console.error(`加载已有报名失败:`,e)}}async function ur',
    'Y.value=Array.from(i);return!0}catch(e){return console.error(`加载已有报名失败:`,e),!1}}async function ur'
  ],
  [
    'await fr(s.value.unit.id),R.value&&await lr(),t&&Jt(t),tt.value.length===0',
    'await fr(s.value.unit.id);if(R.value){let e=await lr();if(!e||z.value&&q.value.length===0){alert(`原报名数据加载失败或项目为空，为避免覆盖原数据，本次未进入编辑，请刷新页面后重试。`);return}}t&&Jt(t),tt.value.length===0'
  ]
]

for (const [before, after] of replacements) {
  const first = source.indexOf(before)
  const last = source.lastIndexOf(before)
  if (first === -1 || first !== last) {
    throw new Error(`Expected exactly one production bundle match: ${before.slice(0, 80)}`)
  }
  source = source.replace(before, after)
}

fs.writeFileSync(outputPath, source)
