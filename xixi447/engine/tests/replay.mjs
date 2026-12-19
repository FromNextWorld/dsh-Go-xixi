// SPDX-License-Identifier: AGPL-3.0-only
// Offline integration: keep inputs in RAM and collect only counts, case IDs and status.
import {strict as assert} from 'node:assert'
import {spawn} from 'node:child_process'
import {join,dirname} from 'node:path'
import {writeFileSync,readFileSync,mkdirSync,unlinkSync} from 'node:fs'
import {createHash} from 'node:crypto'
import {makeSet} from './patterns.mjs'
import {observed} from './observe.mjs'
import {interop as roundTrip} from './interop.mjs'

const root=dirname(import.meta.dirname)
const at=(...p)=>join(root,...p)
const hash=f=>createHash('sha256').update(readFileSync(f)).digest('hex')
const lock=JSON.parse(readFileSync(at('repro.lock.json')))
assert.equal(hash(process.execPath),lock.tools.node.sha256)
assert.equal(hash(process.argv[2]),lock.tools.python.sha256)
for (const [file,value] of Object.entries({...lock.inputs,...lock.products})) assert.equal(hash(at(file)),value)
const put=(name,v)=>writeFileSync(at('evidence',name+'.json'),JSON.stringify(v,null,2)+'\n')
const sum=(rows,key)=>rows.reduce((a,b)=>a+b[key],0)
const frameSet=makeSet()
const probes=JSON.stringify(frameSet)
async function tests(dir) {
  const env={SYSTEMROOT:process.env.SYSTEMROOT,WINDIR:process.env.WINDIR,SYSTEMDRIVE:process.env.SYSTEMDRIVE,
    TEMP:dir,TMP:dir,HOME:dir,USERPROFILE:dir,LOCALAPPDATA:dir,APPDATA:dir,NODE_DISABLE_COMPILE_CACHE:'1'}
  async function run(script,input='',extra=[]) {
    const restrict=script==='driver.cjs'?[]:['--permission','--allow-fs-read='+root]
    const proc=spawn(process.execPath,[...restrict,at('tests',script),...extra],
      {cwd:dir,env,windowsHide:true,stdio:['pipe','pipe','pipe'],timeout:150000})
    const out=[],err=[]
    proc.stdout.on('data',b=>out.push(b))
    proc.stderr.on('data',b=>err.push(b))
    proc.stdin.on('error',()=>{})
    const done=new Promise((ok,fail)=>{proc.once('error',fail);proc.once('close',ok)})
    proc.stdin.end(input)
    const code=await done
    if (code!==0 || err.length) {
      // Only a small identifying stage and source line may leave the test harness.
      let stage=''
      try {
        const detail=JSON.parse(Buffer.concat(err))
        if (/^[a-zA-Z0-9_-]{1,60}$/.test(detail.stage)) stage=detail.stage
        if (/^[a-zA-Z0-9_-]{1,60}$/.test(detail.running)) stage+=' '+detail.running
      } catch {}
      const loc=Buffer.concat(err).toString().match(/(?:driver|original|boundary|jpeg-tests|mock)\.[cm]js:\d+/g)
      throw Error('failed '+script+' '+stage+' '+(loc||[]).join(','))
    }
    const text=Buffer.concat(out).toString()
    for (const data of Object.values(frameSet)) assert(!text.includes(data.slice(0,100)))
    return JSON.parse(text)
  }
  const interop=roundTrip()
  const jpeg=await run('jpeg-tests.mjs')
  const boundary=await run('boundary.mjs')
  const original=await run('original.mjs',probes,[at('generated','reference')])
  const rows=await run('driver.cjs',probes)
  const states={}
  for (const r of rows) states[r.state]=(states[r.state]??0)+1
  assert.equal(rows.length,126)
  assert.equal(new Set(rows.map(r=>r.case)).size,126)
  assert.equal(sum(rows,'GET'),233)
  assert.equal(sum(rows,'POST'),37)
  assert.equal(sum(rows,'images'),35)
  assert.equal(sum(rows,'stderrBytes'),0)
  assert.equal(sum(rows,'unexpected'),0)
  assert.deepEqual(states,{completed:8,denied:77,failed:31,cancelled:3,revoked:4,interrupted:1,not_found:1,expired:1})
  assert(boundary.cases===78 && boundary.accepted===13 && boundary.actions===0)
  assert(original.verifiedImports===68 && original.files===0 && original.tool===0 && original.terminal===1)
  assert(jpeg.cases===90 && jpeg.accepted===8)
  return {jpeg,boundary,original,rows,states,interop}
}
mkdirSync(at('generated','native'),{recursive:true})
// A same-tick write under the subject's actual cwd must fail the instrument.
await assert.rejects(observed(root,async dir=>{
  const probe=join(dir,'negative.probe')
  writeFileSync(probe,Uint8Array.of(5,6),{flag:'wx'})
  unlinkSync(probe)
}),/unexpected change false [1-9][0-9]* .*rename-scratch/)
const {result,monitor}=await observed(root,tests)
monitor.negativeControlRejected=true
const {jpeg,boundary,original,rows,states,interop}=result
const summary={host:lock.products['out/host.cjs'],synthetic:true,processCases:rows.length,states,
  GET:sum(rows,'GET'),POST:sum(rows,'POST'),images:sum(rows,'images'),stderrBytes:sum(rows,'stderrBytes'),
  unexpected:sum(rows,'unexpected'),boundaryCases:boundary.cases,boundaryAccepted:boundary.accepted,
  originalImports:original.verifiedImports,jpegCases:jpeg.cases,jpegAccepted:jpeg.accepted,monitor}
for (const [key,result] of Object.entries({summary,rows,jpeg,boundary,original,interop})) put(key,result)
process.stdout.write(JSON.stringify(summary)+'\n')
