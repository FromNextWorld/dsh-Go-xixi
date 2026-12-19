// SPDX-License-Identifier: AGPL-3.0-only
// Process tests: synthetic inputs via stdin, no test secrets, images or text in output.
'use strict'
const {readFileSync}=require('node:fs')
const {join}=require('node:path')
const {fork}=require('node:child_process')
const {randomBytes,randomUUID:u,createHash}=require('node:crypto')
const {createInterface}=require('node:readline')
const {setTimeout:sleep}=require('node:timers/promises')
const sha=x=>createHash('sha256').update(x).digest('hex')
const samples=JSON.parse(readFileSync(0,'utf8'))
const flags=['--permission','--allow-fs-read='+__dirname,'--allow-fs-read='+join(__dirname,'..','out'),'--require',join(__dirname,'mock.cjs')]
const host=join(__dirname,'..','out','host.cjs')
const rows=[]
let running='', stage='', child
function ok(x){if(!x)throw Error('test failure')}
const timeout=(promise,ms)=>Promise.race([promise,new Promise((_,reject)=>setTimeout(()=>reject(Error('timeout')),ms).unref())])
const revoked=(p)=>({v:1,op:'revoke',sessionId:p.sessionId,grantId:p.grantId})
const scope='screen:session', provider='deepseek-account', model='deepseek-flash',runtime='0.3.0-rc.2'
const req=(p,op,id=p.requestId)=>({v:1,op,sessionId:p.sessionId,requestId:id})
const content=data=>({mediaType:'image/jpeg',height:288,width:512,data})
const bytes=data=>Buffer.from(data,'base64')
const secret=()=>randomBytes(32).toString('hex')
const sameKeys=(x,k)=>Object.keys(x).sort().join(' ')===k.split(' ').sort().join(' ')
const pres='v sessionId requestId state provider model runtime image calls'
const fields='v sessionId requestId state inputSha256 hostSessionId userMessageId assistantMessageId text host provider model hostVerified modelVerified finish calls runtime'
function bind(p,s) {
  return {...req(p,'arm'),accountId:p.accountId,grantId:p.grantId,textSha256:sha(s.text),imageSha256:s.image?sha(bytes(s.image.data)):''}
}
const valid=(p,x)=>x.v===1 && x.sessionId===p.sessionId && x.provider===provider && x.model===model && x.runtime===runtime
function reply(p,x,s) {
  ok(valid(p,x) && sameKeys(x,fields) && x.requestId===s.requestId &&
     x.host===(s.image?'go-screen':'go-daily') && x.hostVerified===false && x.modelVerified===false && [0,1].includes(x.calls))
  if(x.state==='completed') {
    ok(x.inputSha256===sha(s.text) && x.finish==='stop' && x.calls===1 && x.assistantMessageId &&
      new Set([x.hostSessionId,x.userMessageId,x.assistantMessageId]).size===3)
  } else ok(x.finish==='' && !x.text && !x.assistantMessageId)
}
function setup(name,mode,kind,which,old) {
  running=name;stage='setup'
  const p={v:1,op:'open',sessionId:u(),grantId:u(),accountId:u(),scope:kind==='daily'?'daily:deepseek-flash':scope,
    token:secret(),provider,model,untilMs:Date.now()+120000}
  const opening={...p};p.requestId=old||u()
  const s={...req(p,'submit'),text:'合成题-'+u(),history:[],memory:'合成资料-'+u()}
  if (kind!=='daily')Object.assign(s,{kind:'screen',image:content(samples[which])})
  else s.history=Array.from({length:4},()=>({requestId:u(),text:'合成上一题-'+u(),answer:'合成上一答-'+u()}))
  const messages=[],traces=[]
  let stderr=0, closed=false
  const proc=child=fork(host,[],{stdio:['pipe','pipe','pipe','ipc'],execArgv:mode==='fixture'?[...flags.slice(0,-1),join(__dirname,'offline.cjs')]:flags,windowsHide:true,
    env:{...process.env,XIXI_CASE:mode}})
  const over=new Promise(resolve=>proc.on('close',(code,signal)=>{closed=true;resolve({code,signal})}))
  proc.on('message',e=>traces.push(e))
  proc.stderr.on('data',b=>stderr+=b.length)
  proc.stdin.on('error',()=>{})
  const output=createInterface({input:proc.stdout,crlfDelay:Infinity})
  output.on('line',s=>messages.push(s))
  const lines=output[Symbol.asyncIterator]()
  let reads=0
  async function read(){
    const v=await timeout(lines.next(),12000)
    ok(!v.done)
    reads++
    const r=JSON.parse(v.value)
    for(const t of [p.token,s.text,s.memory,s.image?.data].filter(x=>x && x.length>10))ok(!v.value.includes(t))
    return r
  }
  function send(q) {proc.stdin.write((typeof q==='string'?q:JSON.stringify(q))+'\n')}
  async function ask(q){stage=q.op||'wire';send(q);return read()}
  async function wait(op,n=1){
    const end=Date.now()+4000
    while(traces.filter(t=>t.op===op).length<n && !closed && Date.now()<end) await sleep(5)
    ok(traces.filter(t=>t.op===op).length===n)
  }
  async function finish(result,gets,posts,{kill=false,abort=false}={}){
    stage='finish-'+result
    if(!closed && kill)proc.kill('SIGKILL')
    else if(!closed)proc.stdin.end()
    const outcome=await timeout(over,3000)
    ok((kill || outcome.code===0) && stderr===0 && messages.length===reads)
    const listings=traces.filter(e=>e.op==='GET'),calls=traces.filter(e=>e.op==='POST')
    const aborts=traces.filter(e=>e.op==='abort').length
    stage='counts-'+result+'-'+listings.length+'-'+calls.length+'-'+aborts
    ok(listings.length===gets && calls.length===posts && !traces.some(e=>e.op==='forbidden'))
    ok([...listings,...calls].every(e=>e.auth===sha(p.token)))
    if (abort)ok(aborts>=1)
    for(const event of calls) {
      ok(event.id===s.requestId && event.text===sha(s.text) && event.memory===sha(s.memory) &&
        event.count===s.history.length*2+1 && event.tools===0 && event.images===(s.image?1:0) &&
        event.bytes===(s.image?bytes(s.image.data).length:0) && event.img===(s.image?sha(bytes(s.image.data)):''))
    }
    rows.push({case:name,requestId:p.requestId,state:result,GET:gets,POST:posts,images:calls[0]?.images||0,
      bytes:calls[0]?.bytes||0,exact:posts?true:null,authBound:gets?true:null,aborts,stderrBytes:stderr,unexpected:0})
  }
  async function start(){ok((await ask(opening)).state==='opened')}
  async function preflight(n,expected='ready',id=n===1?u():p.requestId){
    const t=Date.now(),x=await ask(req(p,'preflight',id))
    ok(valid(p,x) && sameKeys(x,pres) && x.requestId===id && x.state===expected && x.calls===0 && x.image===(expected==='ready'))
    if (mode==='wait2' && n===2)ok(Date.now()-t>=150)
    return id
  }
  async function prepare() {await start();if(kind!=='daily'){await preflight(1);await preflight(2)}}
  async function arm(){ok((await ask(bind(p,s))).state==='armed')}
  async function submit(){
    const x=await ask(s);reply(p,x,s);ok(x.state==='queued' && x.inputSha256===sha(s.text) && !x.calls)
    return x
  }
  async function settle(expect,calls) {
    let x
    for(let i=0;i<350;i++){
      x=await ask(req(p,'lookup'));reply(p,x,s)
      if(x.state!=='queued')break
      await sleep(15)
    }
    stage='settle-'+String(x.state)+'-'+String(x.calls)
    ok(x.state===expect && x.calls===calls)
    if(expect==='completed'){
      const fixture=s.image?'隔离图样 '+sha(bytes(s.image.data)).slice(0,12):'隔离文字 '+sha(s.text).slice(0,12)
      const answer=s.image && mode!=='fixture'?'吐槽：'+fixture+'\n选择：【观望】\n首评：仅供合成校验。':fixture
      ok(mode==='format'?/^吐槽：[^\n]+\n选择：【选2】\n首评：[^\n]+$/.test(x.text):x.text===answer)
    }
    const replay=await ask(s)
    ok(JSON.stringify(replay)===JSON.stringify(x))
    const conflict=await ask({...s,memory:'合成异文'})
    ok(conflict.state==='conflict' && !conflict.text)
    if(s.image) ok((await ask({...s,image:content(samples.b)})).state==='conflict')
  }
  return {p,s,opening,start,preflight,prepare,arm,submit,settle,ask,send,read,finish,wait}
}
async function normal(name,mode='ok',state='completed',get=3,post=1,kind='screen',which='a') {
  const t=setup(name,mode,kind,which)
  await t.prepare()
  if(name==='limit40960') {t.s.text='t'.repeat(4096);t.s.memory='m'.repeat(4096);ok(Buffer.byteLength(JSON.stringify(t.s))===63052)}
  await t.arm()
  const start=Date.now()
  await t.submit()
  if (mode==='wait3') {
    ok((await t.ask(req(t.p,'lookup'))).state==='queued')
    t.send(t.s);t.send({...t.s,image:content(samples.b)});t.send({...t.s,requestId:u()})
    ok((await t.read()).state==='queued' && (await t.read()).state==='conflict' && (await t.read()).state==='conflict')
  }
  await t.settle(state,post)
  if(mode==='wait3')ok(Date.now()-start>=150)
  ok((await t.ask(req(t.p,'lookup',u()))).state==='not_found')
  ok((await t.ask(revoked(t.p))).state==='closed')
  await t.finish(state,get,post)
}
async function run(){
  await normal('limit40960','ok','completed',3,1,'screen','max')
  await normal('daily','ok','completed',1,1,'daily')
  await normal('dailyTextOnly','textOnly','completed',1,1,'daily')
  await normal('parallelSubmits','wait3')
  await normal('awaitCurrent','wait2')
  await normal('threeLines','format')
  await normal('androidOnlyFixture','fixture')
  await normal('sameBytesNewGrant')
  for (const mode of ['503','unauth','redirect','304','missing','missingApi','alias','unknown','textOnly','other','unavailable',
    'duplicate','ambiguous','malformed','duplicateKey','nontext','upgrade','empty','fake','cached','expired','noDate','future','expiredHeader','unreachable','badTLS']) {
    const t=setup(mode,mode,'screen','a')
    await t.start();await t.preflight(1,'denied')
    await t.finish('denied',mode==='badTLS'?0:1,0)
  }
  for(const mode of ['503second','withdraw2','stale2','samePreflightId']){
    const t=setup(mode,mode,'screen','a')
    await t.start();const id=await t.preflight(1)
    await t.preflight(2,'denied',mode==='samePreflightId'?id:t.p.requestId)
    await t.finish('denied',mode==='samePreflightId'?1:2,0)
  }
  for (const mode of ['503third','text3','switched','stale3','cache3','expireAtSocket']) await normal(mode,mode,'failed',3,0)
  for (const mode of ['http503','throw','badMime','postRedirect','wrongModel','noModel','truncated','length','tool','action','echo','leak',
    'eventError','long','badUsage','refusal','interrupted','secondStop','longStream','wrongChoice','extraLine','escapedControl','doubleKey','bomSSE','fixtureInFormal']) await normal(mode,mode,'failed')
  const invalid={missingCredential:{token:''},apiKey:{token:'sk-'+secret()},old:{untilMs:1},futureGrant:{untilMs:Date.now()+800000},
    provider:{provider:'other'},model:{model:'other'},plugin:{scope:'ordinary-plugin'},other:{endpoint:'forbidden'},
    injected:{cached:true},account:{accountId:''}}
  for(const [name,fields] of Object.entries(invalid)){
    const t=setup('open-'+name,'ok','screen','a')
    ok((await t.ask({...t.opening,...fields})).state==='denied')
    await t.finish('denied',0,0)
  }
  for(const name of ['noOpen','badUTF','dupOp','tooLong','notArmed','newSession','armWrongAccount','armWrongGrant','beforeSecond','notScreen','cancelBefore','foreignId','stolen','dailyImage','newAccount']){
    const t=setup(name,'ok',name==='dailyImage'?'daily':'screen','a')
    const {p,s}=t
    let q=s,get=0
    if (name==='noOpen') q=t.s
    else if(name==='tooLong')q='x'.repeat(65537)
    else if(name==='badUTF')q='\ufeff{}'
    else if(name==='dupOp')q=JSON.stringify(t.opening).replace('"op":','"\\u006fp":"open","op":')
    else if(name==='beforeSecond'){await t.start();await t.preflight(1);get=1;q=bind(p,s)}
    else {
      await t.prepare();get=name==='dailyImage'?0:2
      if(name==='armWrongAccount')q={...bind(p,s),accountId:u()}
      else if(name==='armWrongGrant')q={...bind(p,s),grantId:u()}
      else if(name==='newAccount')q={...t.opening,accountId:u(),token:secret()}
      else if(name!=='notArmed'){
        await t.arm()
        if(name==='cancelBefore')ok((await t.ask(req(p,'cancel'))).state==='not_found')
        if(name==='dailyImage')q={...s,image:content(samples.a),kind:'screen'}
        if(name==='foreignId')q={...s,requestId:u()}
        if(name==='newSession')q={...s,sessionId:u()}
        if(name==='notScreen')q={...s,kind:'daily'}
        if(name==='stolen')q={...s,text:'合成换题'}
      }
    }
    ok((await t.ask(q)).state==='denied')
    await t.finish('denied',get,0)
  }
  for (const name of ['wrongImage','progressive','small','over','extra','history','nonCanonical','badEOI','trailing','zero','dimensions','tampered','textOver','extraImage','mime']){
    const t=setup(name,'ok','screen',['progressive','small','over'].includes(name)?name:'a')
    const s=t.s, image=s.image
    await t.prepare()
    if(name==='badEOI')image.data=bytes(image.data).subarray(0,-2).toString('base64')
    if(name==='tampered')image.data=Buffer.concat([bytes(image.data).subarray(0,900),bytes(image.data).subarray(937)]).toString('base64')
    if(name==='trailing')image.data=Buffer.concat([bytes(image.data),Buffer.from([0])]).toString('base64')
    if(name==='zero')image.data=''
    if(name==='textOver')s.text='x'.repeat(4097)
    await t.arm()
    if(name==='wrongImage')image.data=samples.b
    if(name==='extra')s.extra={}
    if(name==='history')s.history.push({requestId:u(),text:'合成',answer:'合成'})
    if(name==='extraImage')s.image2=content(samples.b)
    if(name==='mime')image.mediaType='image/png'
    if(name==='nonCanonical')image.data+='='
    if(name==='dimensions')image.width=513
    ok((await t.ask(s)).state==='denied')
    await t.finish('denied',2,0)
  }
  for (const [name,mode,post] of [['cancelPending','pending',0],['revokePending','pending',0],
    ['cancelSocket','stalledSocket',0],['revokeSocket','stalledSocket',0],['cancelSent','slow',1],
    ['revokeSent','slow',1],['interruptedSent','slow',1],['expiredInFlight','slow',1],['switchPending','pending',0]]) {
    const t=setup(name,mode,'screen','a')
    if(name==='expiredInFlight')t.opening.untilMs=Date.now()+1300
    await t.prepare();await t.arm();await t.submit()
    if(post)await t.wait('POST')
    else if(mode==='pending')await t.wait('GET',3)
    else await t.wait('connecting')
    let final,kill=false
    if(name.startsWith('cancel')) {
      const x=await t.ask(req(t.p,'cancel'));ok(x.state==='cancelled' && !x.text)
      await t.settle('cancelled',post)
      final='cancelled'
    } else if(name.startsWith('revoke')){
      ok((await t.ask(revoked(t.p))).state==='closed')
      final='revoked'
    } else if(name==='switchPending') {
      ok((await t.ask({...t.opening,accountId:u(),token:secret()})).state==='denied')
      final='denied'
    } else if(name==='expiredInFlight') {
      await sleep(1450)
      final='expired'
    } else {kill=true;final='interrupted'}
    await t.finish(final,3,post,{kill,abort:!kill && final!=='expired'})
    if(kill) {
      const cold=setup('coldLookup','ok','screen','a',t.p.requestId)
      await cold.start()
      ok((await cold.ask(req(cold.p,'lookup'))).state==='not_found')
      ok((await cold.ask(t.s)).state==='denied')
      await cold.finish('not_found',0,0)
    }
  }
  for (const name of ['lateArm','lateLookup','nestedDuplicateImage','escapedDuplicateImage','badRawUTF8']) {
    const t=setup(name,name,'screen','a')
    await t.prepare()
    let r
    if (name==='lateArm')r=await t.ask(bind(t.p,t.s))
    else {
      await t.arm()
      if (name==='lateLookup') {
        await t.submit()
        r=await t.ask(req(t.p,'lookup'))
      } else if(name==='badRawUTF8'){
        child.stdin.write(Buffer.from([123,34,120,34,58,34,192,175,34,125,10]))
        r=await t.read()
      } else r=await t.ask(JSON.stringify(t.s).replace('"width":',
          name==='nestedDuplicateImage'?'"width":512,"width":':'"wid\\u0074h":512,"width":'))
    }
    ok(r.state==='denied')
    await t.finish('denied',2,0)
  }
  const t=setup('grantRevokedDuringPreflight','hang','screen','a')
  await t.start();t.send(req(t.p,'preflight'))
  await t.wait('GET')
  ok((await t.ask(revoked(t.p))).state==='closed')
  await t.finish('revoked',1,0,{abort:true})
  const hang=setup('directoryTimeout','hang','screen','a')
  await hang.start();await hang.preflight(1,'denied')
  await hang.finish('denied',1,0,{abort:true})
}
run().then(()=>process.stdout.write(JSON.stringify(rows))).catch(e=>{
  child?.kill()
  const location=String(e.stack).match(/driver.cjs:(\d+):/g)||[]
  process.stderr.write(JSON.stringify({running,stage,location}))
  process.exitCode=1
})
