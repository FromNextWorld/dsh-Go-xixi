// SPDX-License-Identifier: AGPL-3.0-only
// Protocol tests exercise the production predicate directly. The process suite
// additionally rebinds the digest after a scan was cut and expects no outbound call.
import {strict as assert} from 'node:assert'
import {verifySingleFrame} from '../src/single-frame.mjs'
import {makeSet,pattern} from './patterns.mjs'

const samples=makeSet(), results=[]
const item=data=>({width:512,height:288,mediaType:'image/jpeg',data})
function run(name,bytes,want=false,overrides={}) {
  const data=Buffer.isBuffer(bytes)?bytes.toString('base64'):bytes
  let accepted=false
  try { verifySingleFrame({...item(data),...overrides}); accepted=true }
  catch(e) {assert.equal(e.message,'rejected',name)}
  assert.equal(accepted,want,name)
  results.push({name,bytes:Buffer.byteLength(data,'base64'),accepted})
}
for (const name in samples) run(name,samples[name],['a','b','max'].includes(name))
for (const [x,y] of [[1,1],[1,2],[2,1],[2,2]]) run('sampling'+x+y,pattern(7777,{x,y}),true)
const a=Buffer.from(samples.a,'base64')
const start=id=>{
  const index=a.indexOf(Buffer.from([255,id]))
  assert(index>=2)
  return index
}
const q=start(219), f=start(192), h=start(196), s=start(218), begin=s+14
const insert=(p,v,n=0)=>Buffer.concat([a.subarray(0,p),Buffer.from(v),a.subarray(p+n)])
const tweak=(name,offset,value)=>run(name,insert(offset,value,value.length))
assert.equal(a.readUInt16BE(-2+a.length),0xffd9)
assert.equal(Buffer.from(samples.max,'base64').length,40960)
assert.equal(Buffer.from(samples.over,'base64').length,40961)
run('noApp',insert(2,[],18),true)
run('noEOI',a.subarray(0,-2))
run('noSOI',a.subarray(2))
run('concat',Buffer.concat([a,a]))
run('suffix',insert(a.length,[0]))
run('badAlphabet',samples.a.slice(0,12)+'\n'+samples.a.slice(13))
run('badPadding',samples.a+'====')
run('urlSafe',samples.a.replaceAll('/','_'))
run('declaredWidth',a,false,{width:511})
run('declaredHeight',a,false,{height:'288'})
run('declaredType',a,false,{mediaType:'image/jpg'})
run('file',a,false,{file:'invalid'})
run('empty',Buffer.alloc(0))
run('oversize',Buffer.alloc(40962))
run('markersOnly',Buffer.from([255,216,255,217]))
tweak('wrongPrecision',f+4,[12])
tweak('grey',f+9,[1])
tweak('invalidSampling',f+11,[0])
tweak('oddSampling',f+11,[0x32])
tweak('duplicateId',f+13,[1])
tweak('wrongHeight',f+5,[1,33])
tweak('otherWidth',f+7,[2,1])
tweak('unknownQuant',f+12,[1])
tweak('invalidQuant',q+4,[16])
tweak('zeroQuant',q+5,[0])
tweak('invalidLength',q+2,[0,1])
tweak('pastEOI',q+2,[255,255])
tweak('jfifThumbnail',18,[1])
tweak('wrongJFIF',6,[0])
run('repeatSOF',insert(s,a.subarray(f,h)))
run('repeatQuant',insert(f,a.subarray(q,f)))
run('repeatDHT',insert(s,a.subarray(h,s)))
run('noDHT',insert(h,[],s-h))
run('noDQT',insert(q,[],f-q))
run('noSOF',insert(f,[],h-f))
run('noScan',insert(s,[],a.length-s-2))
run('unlistedAPP',insert(f,[255,225,0,2]))
run('comment',insert(f,[255,254,0,2]))
run('restartInterval',insert(f,[255,221,0,4,0,1]))
tweak('dcRange',h+21,[12])
tweak('acRange',s-1,[11])
tweak('acRunWithZero',s-1,[16])
tweak('acDuplicates',s-1,[0])
tweak('tableClass',h+4,[32])
tweak('missingAC',s+6,[1])
tweak('missingDC',s+6,[16])
tweak('allOnesTree',h+23,[2,0])
tweak('overfull',h+23,[3,0])
tweak('badDHTLength',h+2,[0,3])
tweak('badScanOrder',s+5,[2])
tweak('startBand',s+11,[1])
tweak('endBand',s+12,[62])
tweak('successive',s+13,[1])
run('prematureEOI',insert(begin+4,[255,217]))
run('secondScan',insert(begin+100,a.subarray(s,begin)))
run('stuffedJunk',insert(a.length-2,[255,0]))
run('strayFF',insert(a.length-2,[255]))
run('extraEntropy',insert(a.length-2,[0]))
run('restartInsideScan',insert(begin+15,[255,208]))
run('emptyScanEOI',insert(begin,[],a.length-begin-2))
for (const count of [1,2,3,9,37,64,511,1024]) {
  for (const [where,index] of [['end',a.length-2-count],['middle',900]]) {
    const edited=insert(index,[],count)
    assert.equal(edited.readUInt16BE(edited.length-2),0xffd9)
    run('keptEOI-'+where+'-'+count,edited)
  }
}
const pad=pattern(7001)
assert.equal((pad.length-begin-2)*8%3,1)
pad[pad.length-3]^=1
run('padMustBeOne',pad)
const invalid=Buffer.from(a)
invalid.fill(0x7f,begin,begin+24)
run('unknownPrefix',invalid)
const runOver=Buffer.from(a)
runOver[s-1]=0xf1
run('acOverrun',runOver)
const dc=Buffer.from(a)
dc[h+21]=11
dc[begin]=0x7f
dc[begin+1]=0xf0
run('dcOverrun',dc)
process.stdout.write(JSON.stringify({cases:results.length,accepted:results.filter(r=>r.accepted).length,results}))
