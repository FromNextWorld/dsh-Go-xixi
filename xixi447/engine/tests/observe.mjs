// SPDX-License-Identifier: AGPL-3.0-only
// Independent 448 test instrument. Uses the recursive OS event stream, not polling.
// A control is a fixed two-byte non-content marker. Never write a request, image or response.
import {watch} from 'node:fs/promises'
import {writeFileSync,appendFileSync,unlinkSync,readdirSync,existsSync,mkdirSync,mkdtempSync,rmdirSync} from 'node:fs'
import {strict as assert} from 'node:assert'
import {join,relative,resolve} from 'node:path'
import {randomUUID} from 'node:crypto'
import {setTimeout as wait} from 'node:timers/promises'

export async function observed(root,work) {
  const empty=mkdtempSync(join(root,'generated','observe-'))
  const calibration=mkdtempSync(join(root,'generated','calibration-'))
  const nested=join(calibration,'nested')
  mkdirSync(nested)
  const signal=new AbortController()
  const feed=watch(root,{recursive:true,signal:signal.signal,maxQueue:32768,overflow:'error'})
  let failed=false, unplanned=0, control=null
  const kinds=new Set()
  const consume=(async()=>{
    try {
      for await (const entry of feed) {
        if (!entry.filename || !['rename','change'].includes(entry.eventType)) {failed=true;continue}
        const name=relative(root,resolve(root,entry.filename))
        const counters=control?.get(name)
        if (!counters) {
          unplanned++
          const where=resolve(root,name)
          const category=where===empty?'cwd':where===calibration?'control':where===nested?'nested':
            where.startsWith(empty)?'scratch':name.split(/[\\/]/)[0]
          const known=['local-input','tools','tests','src','upstream','out','patches','evidence','generated','cwd','nested','scratch','control']
          kinds.add(entry.eventType+'-'+(known.includes(category)?category:'other'))
        }
        else counters[entry.eventType]++
      }
      if (!signal.signal.aborted) failed=true
    } catch (e) {
      if (!signal.signal.aborted || e.name!=='AbortError') failed=true
    }
  })()
  async function until(ok) {
    const deadline=performance.now()+3500
    while(!failed && performance.now()<deadline && !ok()) await wait(8)
    assert(!failed && ok(),'notification missing')
  }
  async function calibrate() {
    const held=join(nested,randomUUID()+'.probe'), quick=join(calibration,randomUUID()+'.probe')
    const long={rename:0,change:0}, short={rename:0,change:0}
    const parent={rename:0,change:0}
    control=new Map([[relative(root,held),long],[relative(root,quick),short],
      [relative(root,calibration),parent],[relative(root,nested),parent]])
    writeFileSync(held,Uint8Array.of(1),{flag:'wx'})
    await until(()=>long.rename>0 && existsSync(held))
    await wait(40)
    const old=long.change
    appendFileSync(held,Uint8Array.of(2))
    await until(()=>long.change>old)
    const moves=long.rename
    unlinkSync(held)
    await until(()=>long.rename>moves && !existsSync(held))
    // No yield between open/write/close and deletion. An end-state snapshot would miss it.
    writeFileSync(quick,Uint8Array.of(3,4),{flag:'wx'})
    unlinkSync(quick)
    await until(()=>short.rename>=2 && !existsSync(quick))
    await wait(80)
    control=null
    assert.equal(parent.rename,0)
    return {nested:long,sameTick:short,knownParentChanges:parent.change,creation:true,append:true,deletion:true,transient:true}
  }
  let result, before, after
  try {
    before=await calibrate()
    result=await work(empty)
    after=await calibrate()
    await wait(80)
    assert.equal(readdirSync(nested).length,0)
    assert.deepEqual(readdirSync(calibration),['nested'])
    assert.equal(readdirSync(empty).length,0)
  } finally {
    signal.abort()
    await consume
    rmdirSync(nested)
    rmdirSync(calibration)
    rmdirSync(empty)
  }
  assert(!failed && unplanned===0,'observer error or unexpected change '+failed+' '+unplanned+' '+[...kinds].join(','))
  return {result,monitor:{recursive:true,root:'project',before,after,unplanned,failed,residual:0}}
}
