// SPDX-License-Identifier: AGPL-3.0-only
// Test preloader ONLY. Never part of host.cjs. No file writes, sockets or actual credentials.
'use strict'
const {EventEmitter}=require('node:events')
const {createHash}=require('node:crypto')
const {syncBuiltinESMExports}=require('node:module')
if (!process.permission || ['net','fs.write','child','worker','addons'].some(p=>process.permission.has(p)))
  throw Error('permission isolation required')
const mode=process.env.XIXI_CASE||'ok'
const trace=x=>{if (process.connected && process.send) process.send(x)}
const off=()=>{trace({op:'forbidden'});throw Error('offline')}
const net=require('node:net'), tls=require('node:tls'), dns=require('node:dns')
for(const [obj,key] of [[net.Socket.prototype,'connect'],[net.Server.prototype,'listen'],
  [tls,'connect'],[dns,'lookup'],[require('node:dgram'),'createSocket'],[require('node:http'),'request']])
  Object.defineProperty(obj,key,{value:off})
global.fetch=off
const sha=x=>createHash('sha256').update(x).digest('hex')
const model='deepseek-flash'
let token, gets=0, posts=0
const verify=ok=>{if(!ok)return off()}
function listing() {
  const row={id:model,input_modalities:['text','image'],api_capabilities:{anthropic_messages:{}}}
  const body={data:[row]}
  switch(mode) {
  case 'unknown':delete row.input_modalities;break
  case 'missingApi':delete row.api_capabilities;break
  case 'unavailable':row.api_capabilities.anthropic_messages=false;break
  case 'empty':body.data=[];break
  case 'missing':delete body.data;break
  case 'alias':delete row.input_modalities;row.inputModalities=['image','text'];break
  case 'textOnly':row.input_modalities=['text'];break
  case 'other':row.id='other';break
  case 'fake':body.source='cache';break
  case 'switched':if(gets===3)body.accountId='replaced';break
  case 'duplicate':body.data.push({...row});break
  case 'ambiguous':row.input_modalities=['text','image','image'];break
  case 'upgrade':row.client_requirements={'deepseek-harness':{min_version:'9.0.0'}};break
  case 'nontext':row.output_modalities=['image'];break
  case 'malformed':return '{'
  case 'duplicateKey':return JSON.stringify(body).replace('"input_modalities":','"input_modalit\\u0069es":["text"],"input_modalities":')
  case 'text3':if(gets===3)row.input_modalities=['text'];break
  case 'withdraw2':if(gets===2)row.input_modalities=['text'];break
  }
  return JSON.stringify(body)
}
function modelAnswer(raw) {
  const body=JSON.parse(raw)
  verify(body.tools?.length===0 && body.stream===true && body.model===model &&
    !/file_id|tool_use|attachmentId/.test(raw) && body.thinking?.type==='disabled')
  const current=body.messages.at(-1).content
  const packet=JSON.parse(current[0].text)
  const text=current[1].text
  const images=body.messages.flatMap(m=>m.content.filter(b=>b.type==='image'))
  let answer='隔离文字 '+sha(text).slice(0,12)
  let bytes=0, img=''
  if (images.length) {
    verify(images.length===1 && body.messages.length===1 && current.length===3 &&
      images[0].source.type==='base64' && images[0].source.media_type==='image/jpeg' &&
      body.system.includes('选择：【选2】') && body.system.includes('首评：'))
    const buf=Buffer.from(images[0].source.data,'base64')
    img=sha(buf);bytes=buf.length
    buf.fill(0)
    answer='吐槽：隔离图样 '+img.slice(0,12)+'\n选择：【观望】\n首评：仅供合成校验。'
  }
  trace({op:'POST',id:packet.requestId,img,bytes,images:images.length,text:sha(text),
    memory:sha(packet.phone_memory),count:body.messages.length,auth:sha(token),tools:body.tools.length})
  if(mode==='tool')answer='ignored'
  if(mode==='action')answer='{"action":"test"}'
  if(mode==='echo')answer=text
  if(mode==='leak')answer=packet.phone_memory
  if(mode==='long')answer='x'.repeat(2001)
  if(mode==='format')answer='吐槽：只是合成画面。\n选择：【选2】\n首评：这一局我选第二个。'
  if(mode==='wrongChoice')answer='吐槽：这里有选1。\n选择：【选02】\n首评：合成。'
  if(mode==='extraLine')answer+='\n'
  if(mode==='escapedControl')answer=answer.replace('观望','观\u200b望')
  if(mode==='doubleKey')answer='吐槽：合成。\n选择：【观望】\n首评：合成。'
  if(mode==='fixtureInFormal')answer='隔离图样 '+img.slice(0,12)
  const events=[
    {type:'message_start',message:{role:'assistant',type:'message',id:'fixture',model:mode==='wrongModel'?'other':model,content:[],stop_reason:null,usage:{input_tokens:7,output_tokens:0}}},
    {type:'content_block_start',index:0,content_block:mode==='tool'?{type:'tool_use',id:'fixture',name:'noop',input:{}}:{type:'text',text:''}},
    {type:'content_block_delta',index:0,delta:{type:'text_delta',text:answer}},
    {type:'content_block_stop',index:0},
    {type:'message_delta',delta:{stop_reason:mode==='length'?'max_tokens':mode==='refusal'?'refusal':'end_turn',stop_sequence:null},usage:{output_tokens:8}},
    {type:'message_stop'}]
  if(mode==='truncated')events.pop()
  if(mode==='noModel')delete events[0].message.model
  if(mode==='secondStop')events.push({type:'message_stop'})
  if(mode==='badUsage')delete events[4].usage
  if(mode==='eventError')events.splice(2,1,{type:'error',error:{message:'upstream '+text+packet.phone_memory}})
  if(mode==='longStream')return 'z'.repeat(131073)
  const output=events.map(x=>'event: '+x.type+'\ndata: '+JSON.stringify(x)+'\n\n').join('')
  if(mode==='bomSSE')return '\ufeff'+output
  if(mode==='doubleKey')return output.replace('"text_delta","text":','"text_delta","te\\u0078t":"test","text":')
  return output
}
function request(url,init,cb) {
  const get=init.method==='GET'
  verify(get ? url==='https://api.deepseek.com/models' : init.method==='POST' &&
    url==='https://api.deepseek.com/anthropic/v1/messages')
  const h=init.headers
  verify(h['cache-control'].includes('no-cache') && h.pragma==='no-cache' &&
    h['x-client-version']==='0.3.0-rc.2' && !h.authorization && !h['x-api-key'] &&
    h['x-client-platform']==='web' && init.rejectUnauthorized && init.agent===false)
  token??=h['x-dsh-auth-token']
  verify(token===h['x-dsh-auth-token'] && /^[a-f0-9]{64}$/.test(token))
  const req=new EventEmitter(),socket=new EventEmitter()
  socket.authorized=mode!=='badTLS';socket.encrypted=true
  let finished=false,aborted=false
  req.destroy=()=>{
    if (!finished && !aborted) trace({op:'abort',get})
    aborted=true;socket.destroyed=true
  }
  req.end=body=>{
    if (get) {
      verify(body===undefined && ++gets<=3)
      trace({op:'GET',n:gets,auth:sha(token)})
    } else verify(++posts===1)
    const payload=get?listing():modelAnswer(body)
    const unavailable=mode==='503' || mode==='503second' && gets===2 || mode==='503third' && gets===3
    const status=get?(unavailable?503:mode==='unauth'?401:mode==='redirect'?302:mode==='304'?304:200)
                    :(mode==='http503'?503:mode==='postRedirect'?307:200)
    const value=status===200?payload:'opaque-remote-error-'+(body??'catalog')
    if ((mode==='slow' && !get)||(mode==='pending' && gets===3)||(mode==='hang' && gets===1)) return
    if (mode==='throw' && !get) throw Error(value)
    if (mode==='unreachable' && get) return queueMicrotask(()=>req.emit('error',Error('offline')))
    const defer=mode==='wait2' && gets===2 ? 180 : mode==='wait3' && gets===3 ? 180 : 1
    setTimeout(()=>{
      if(aborted)return
      const res=new EventEmitter()
      res.statusCode=status;res.socket=socket
      const stale=mode==='expired'||mode==='stale2'&&gets===2||mode==='stale3'&&gets===3
      res.headers={'content-type':get?'application/json':'text/event-stream',
        'content-length':String(Buffer.byteLength(value)),date:new Date(Date.now()-(stale?60000:0)).toUTCString()}
      if(mode==='cached')res.headers.age='0'
      if(mode==='cache3'&&gets===3)res.headers['x-cache']='HIT'
      if(mode==='expiredHeader')res.headers.expires=new Date(0).toUTCString()
      if(mode==='noDate')delete res.headers.date
      if(mode==='badMime'&&!get)res.headers['content-type']='application/json'
      if(mode==='future')res.headers.date=new Date(Date.now()+120000).toUTCString()
      cb(res)
      if (aborted)return
      const data=Buffer.from(value)
      res.emit('data',data.subarray(0,13)); res.emit('data',data.subarray(13))
      res.complete=!(mode==='interrupted'&&!get)
      finished=true
      res.emit('end')
    },defer)
  }
  queueMicrotask(()=>{
    req.emit('socket',socket)
    if(!get && mode==='expireAtSocket'){
      const now=Date.now()
      Date.now=()=>now+17000
    }
    if (!get && mode==='stalledSocket') {trace({op:'connecting'});return}
    socket.emit('secureConnect')
  })
  return req
}
require('node:https').request=request
// Deterministic deadline tests. Advance only the child wall clock after an
// actual pipe reply, so the original host checks its own deadlines.
if (mode==='lateArm' || mode==='lateLookup') {
  const write=process.stdout.write.bind(process.stdout)
  let ready=0
  process.stdout.write=function(data,...args) {
    const r=JSON.parse(data)
    if ((mode==='lateArm' && r.state==='ready' && ++ready===2) ||
        (mode==='lateLookup' && r.state==='queued')) {
      const before=Date.now()
      Date.now=()=>before+(mode==='lateArm'?16000:46000)
    }
    return write(data,...args)
  }
}
syncBuiltinESMExports()
