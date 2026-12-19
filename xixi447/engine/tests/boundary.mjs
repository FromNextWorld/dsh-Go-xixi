// SPDX-License-Identifier: AGPL-3.0-only
// A local cross-end contract oracle after hypothetical authentication, NOT a
// GCM implementation or a claim about running the Android/home consumers.
import {randomUUID} from 'node:crypto'
import {inspectScreen,strictJSON,must,exact} from '../src/validate.mjs'
const id=randomUUID()
const base={v:1,requestId:id,ok:true,source:'screen:session',simulated:false,calls:1,finish:'stop'}
const digest='隔离图样 0123456789ab'
const fixture={...base,source:'screen:fixture',simulated:true,text:digest}
const frame=(a='选9不算，参考图。',b='【选2】',c='合成。')=>'吐槽：'+a+'\n选择：'+b+'\n首评：'+c
const wire=(text,fields={})=>Buffer.from(JSON.stringify({...base,text,...fields}))
const table=[]
function probe(label,expected,fn) {
  let accepted=true
  try{fn()}catch{accepted=false}
  if (accepted!==expected) throw Error(label)
  table.push({case:label,accepted})
}
const state={authenticated:true,current:true,consumed:false,revoked:false,issuedAtDeltaMs:0,ageMs:500,
  elapsedMs:100,originalLeftAtReceiptMs:10000,validOptions:[1,2],exercise:false}
function receive(bytes,context={}) {
  const c={...state,...context}
  must(c.authenticated===true && c.current===true && c.consumed===false && c.revoked===false)
  must(Number.isSafeInteger(c.issuedAtDeltaMs) && Math.abs(c.issuedAtDeltaMs)<=30000 &&
    Number.isSafeInteger(c.ageMs) && c.ageMs>=0 && c.ageMs<=600000 &&
    Number.isSafeInteger(c.elapsedMs) && c.elapsedMs>=0 && c.elapsedMs<45000 && c.elapsedMs<c.originalLeftAtReceiptMs)
  const s=new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(bytes)
  const v=strictJSON(s)
  must(exact(v,['v','requestId','ok','source','simulated','calls','finish','text']) && v.v===1 &&
    v.requestId===id && v.ok===true && v.calls===1 && v.finish==='stop')
  if (c.exercise) return must(v.source==='screen:fixture' && v.simulated===true && v.text===digest)
  must(v.source==='screen:session' && v.simulated===false)
  const choice=inspectScreen(v.text)
  // A number can be considered only against trusted current options.
  if (choice!==null) must(Array.isArray(c.validOptions) && c.validOptions.includes(choice))
  return choice
}
probe('onlyLineTwoSelects',true,()=>must(receive(wire(frame()))===2))
probe('nonSelecting',true,()=>must(receive(wire(frame('选1','【观望】')),{validOptions:[]})===null))
probe('unknownOptionsObserve',true,()=>receive(wire(frame('无选项','【观望】')),{validOptions:null}))
for(const [k,validOptions] of Object.entries({unknown:null,empty:[],onlyFirst:[1],stale:[1,3]})) {
  probe(k+'Reject',false,()=>receive(wire(frame()),{validOptions}))
}
for (const [key,n] of [['one',1],['high',99]])probe(key,true,()=>receive(wire(frame('合成','【选'+n+'】')),{validOptions:[n]}))
for(const [key,choice] of Object.entries({zero:'【选0】',padded:'【选02】',spaced:'【选 2】',over:'【选100】',
  fullwidth:'【选２】',bare:'2',double:'【选1】【选2】',blank:'',signed:'【选+2】',extra:'【观望】多余'})){
  probe(key,false,()=>receive(wire(frame('选1',choice))))
}
for (const [key,char] of Object.entries({Cc:'\t',Cf:'\u200d',Cs:'\ud800',Co:'\ue000',opaque:'\u{f0000}',
  ls:'\u2028',ps:'\u2029',fdd0:'\ufdd0',fdef:'\ufdef',fffe:'\ufffe',ffff:'\uffff',highEnd:'\u{10ffff}'})){
  probe('reject'+key,false,()=>receive(wire(frame('合'+char+'成'))))
}
for(const [k,t] of Object.entries({cr:frame().replace('\n','\r\n'),leading:' '+frame(),tail:frame()+'\n',
  extraRow:frame()+'\n选1',leadingSpace:frame(' 合成'),endSpace:frame('合成\u3000'),ffa:frame().replace('：',':'),
  emptyFirst:frame(''),emptyLast:frame('合成','【选1】',''),largeFirst:frame('🟠'.repeat(41)),
  largeLast:frame('合成','【选1】','🟠'.repeat(81)),badPrefix:frame().replace('首评','评价'),digest})){
  probe(k,false,()=>receive(wire(t)))
}
probe('codePoints40and80',true,()=>receive(wire(frame('🟠'.repeat(40),'【选2】','好'.repeat(80)))))
function at(n) {
  for(let i=0;i<81;i++){
    const t=frame('🟠'.repeat(40),'【选2】','🔹'.repeat(80-i)+'好'.repeat(i))
    if(Buffer.byteLength(t)===n)return t
  }
  throw Error('size')
}
const a=at(512),b=at(513)
probe('bytes512',true,()=>receive(wire(a)))
probe('bytes513',false,()=>receive(wire(b)))
const text=wire(frame()).toString()
const bad={bom:Buffer.concat([Buffer.from([239,187,191]),wire(frame())]),
  invalidUTF8:Buffer.concat([Buffer.from(text.slice(0,-2)),Buffer.from([192,175]),Buffer.from('"}')]),
  escapedDuplicate:Buffer.from(text.replace('"ok":','"\\u006fk":false,"ok":')),
  escapedForbidden:Buffer.from(text.replace('参考','\\u200b参考')),
  extraKey:wire(frame(),{extra:1}),otherId:wire(frame(),{requestId:randomUUID()}),
  simulatedSession:wire(frame(),{simulated:true}),wrongBoolean:wire(frame(),{simulated:0}),wrongCalls:wire(frame(),{calls:2}),
  untrustedSource:wire(frame(),{source:'game'}),wrongFinish:wire(frame(),{finish:'partial'})}
for(const [k,v] of Object.entries(bad))probe(k,false,()=>receive(v))
probe('nestedDuplicate',false,()=>strictJSON('{"data":[{"ok":true,"\\u006fk":true}]}'))
probe('fixtureOnly',true,()=>receive(wire(digest,fixture),{exercise:true}))
probe('fixtureNotLive',false,()=>receive(wire(digest,fixture)))
probe('fixtureFalse',false,()=>receive(wire(digest,{...fixture,simulated:false}),{exercise:true}))
probe('wrongDigest',false,()=>receive(wire(digest,{...fixture,text:digest+'f'}),{exercise:true}))
for (const [k,x] of Object.entries({badAuth:{authenticated:false},notCurrent:{current:false},spent:{consumed:true},
  revoked:{revoked:true},past:{issuedAtDeltaMs:-30001},future:{issuedAtDeltaMs:30001},
  tooOld:{ageMs:600001},negativeAge:{ageMs:-1},timeLimit:{elapsedMs:45000,originalLeftAtReceiptMs:50000},
  shortGrant:{elapsedMs:300,originalLeftAtReceiptMs:300}}))probe(k,false,()=>receive(wire(frame()),x))
for (const v of [-30000,30000])probe('receipt'+v,true,()=>receive(wire(frame()),{issuedAtDeltaMs:v}))
for (const ageMs of [0,600000])probe('age'+ageMs,true,()=>receive(wire(frame()),{ageMs}))
probe('separateReceiptAndReply',true,()=>receive(wire(frame()),{issuedAtDeltaMs:29999,elapsedMs:44999,
  ageMs:74998,originalLeftAtReceiptMs:50000}))
process.stdout.write(JSON.stringify({oracleOnly:true,authenticationImplementedHere:false,
  actions:0,cases:table.length,accepted:table.filter(t=>t.accepted).length,table}))
