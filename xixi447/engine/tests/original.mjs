// SPDX-License-Identifier: AGPL-3.0-only
// Run the UNMODIFIED Go 2.1.1 APK adapter, not the private bundle. Synthetic transport only.
import {createHash,randomUUID,randomBytes} from 'node:crypto'
import {readFileSync} from 'node:fs'
import {join,relative,sep} from 'node:path'
import {pathToFileURL,fileURLToPath} from 'node:url'
import {registerHooks} from 'node:module'
const ok=v=>{if(!v)throw Error('check')}
const sha=data=>createHash('sha256').update(data).digest('hex')
const stock=process.argv[2]
const release='opt/dsh/node_modules/@deepseek-ai/dsh-llm-deepseek/lib/index.js'
const model='deepseek-flash', provider='deepseek-account', origin='https://isolated.invalid'
let stage='boot'
async function main() {
  ok(!process.permission.has('fs.write') && !process.permission.has('net') && !process.permission.has('child'))
  const raw=readFileSync(new URL('../original.lock.json',import.meta.url))
  ok(sha(raw)==='309cfa63c4a64b4730a83a3773b6cb678f6f71dd38cdf8e0a0d570ebcd6c01e6')
  const pins=JSON.parse(raw), verified=new Set()
  for(const [name,h] of Object.entries(pins))ok(sha(readFileSync(join(stock,name)))===h)
  const synth=JSON.parse(readFileSync(0,'utf8'))
  const jpeg=Buffer.from(synth.max,'base64')
  const frame={width:512,height:288,mediaType:'image/jpeg',data:synth.max}
  ok(jpeg.length===40960)
  const q=randomUUID(), question='合成-'+randomUUID()
  const expected='隔离图样 '+sha(jpeg).slice(0,12)
  const token=randomBytes(32).toString('hex')
  const headers={'x-dsh-auth-token':token}
  let GET=0, POST=0, files=0, images=0, wire=0, dispatch=0, tool=0, terminal=0, blocked=0
  let phase='positive'
  const listed={id:model,input_modalities:['text','image'],api_capabilities:{anthropic_messages:{}}}
  globalThis.fetch=async (url,init)=>{
    ok(init.redirect==='error' && init.headers['x-dsh-auth-token']===token)
    if (url===origin+'/models' && init.method==='GET') {
      GET++
      if(phase==='get503')return new Response('',{status:503})
      return Response.json({data:[listed]})
    }
    if(url.includes('/files')){files++;throw Error('unexpected')}
    ok(url===origin+'/anthropic/v1/messages' && init.method==='POST')
    POST++
    const body=JSON.parse(init.body)
    ok(body.model===model && body.stream===true && body.messages.length===1 && body.tools.length===0)
    const blocks=body.messages[0].content
    ok(blocks[0].text===q && blocks[1].text===question && blocks.at(-1).type==='image')
    const src=blocks.at(-1).source
    ok(src.type==='base64' && src.media_type==='image/jpeg' && Buffer.from(src.data,'base64').equals(jpeg))
    images+=blocks.filter(row=>row.type==='image').length
    wire+=jpeg.length
    if(phase==='post503')return new Response('opaque failure',{status:503})
    const events=[
      {type:'message_start',message:{id:'test',type:'message',role:'assistant',model,content:[],usage:{input_tokens:2,output_tokens:0}}},
      {type:'content_block_start',index:0,content_block:{type:'text',text:''}},
      {type:'content_block_delta',index:0,delta:{type:'text_delta',text:expected}},
      {type:'content_block_stop',index:0},
      {type:'message_delta',delta:{stop_reason:'end_turn'},usage:{output_tokens:3}},
      {type:'message_stop'}]
    return new Response(events.map(e=>'event: '+e.type+'\ndata: '+JSON.stringify(e)+'\n\n').join(''),
      {headers:{'content-type':'text/event-stream'}})
  }
  registerHooks({load(url,context,next){
    if(url.startsWith('file:')) {
      const p=fileURLToPath(url), rel=relative(stock,p).split(sep).join('/')
      ok(rel.startsWith('opt/dsh/node_modules/') && pins[rel]===sha(readFileSync(p)))
      verified.add(rel)
    }
    return next(url,context)
  }})
  stage='import'
  const d=await import(pathToFileURL(join(stock,release)))
  ok(verified.has(release) && pins[release]==='34b8bffe56aea489b9c0d0d315b1bcea5dd4bcaeb493fa6c08c67949b45c1b39')
  const signal=AbortSignal.timeout(9000)
  stage='listing'
  const list=await d.requestModelListing(origin+'/models',headers,signal)
  ok(list.skipped===0 && list.entries[0].capabilities.facts.inputModalities.includes('image'))
  const supported=d.resolveAdapterOptions({}).models
  const catalog=d.resolveListedCatalog({listing:list.entries,supported,overrides:{},routeMaxTokens:1024,clientVersion:'0.3.0-rc.2'})
  ok(catalog.offered.some(m=>m.id===model && m.inputModalities.includes('image')))
  const unknown=d.parseModelListing({data:[{id:model,api_capabilities:{anthropic_messages:{}}}]})
  ok(!unknown.entries[0].capabilities.facts.inputModalities.includes('image'))
  const fallback=d.resolveListedCatalog({listing:undefined,supported,overrides:{},routeMaxTokens:1024,clientVersion:'0.3.0-rc.2'})
    .offered.some(m=>m.id===model && m.inputModalities.includes('image'))
  ok(fallback)
  const connection=d.resolveAdapterOptions({models:catalog.offered,baseURL:origin+'/anthropic',thinking:'disabled'})
  const adapter=new d.DeepSeekAdapter({options:()=>connection,resolveUserId:()=>q,
    resolveAuth:async()=>({headers,credentialHeaders:headers})})
  const options={model,provider,signal,system:'synthetic only',maxTokens:1024,tools:[],
    messages:[{role:'user',content:[{type:'text',text:q},{type:'text',text:question}]}]}
  const prepare=()=>adapter.prepareCompanionAuxiliaryCall(provider,model,signal,{
    guard(){ok(phase!=='revoked')},
    observe(e){if(e.type==='dispatch')dispatch++;if(e.type==='complete')terminal++}
  })
  async function drain(call) {
    let text='',reason
    for await (const chunk of call.stream(options,frame)){
      if(chunk.type==='text-delta')text+=chunk.text
      if(chunk.type==='tool-call-delta')tool++
      if(chunk.type==='finish')reason=chunk.reason?.kind
    }
    return {text,reason}
  }
  stage='original'
  const once=await prepare()
  const done=await drain(once)
  ok(done.text===expected && done.reason==='stop' && POST===1 && terminal===1)
  stage='replay'
  try {await drain(once)} catch {blocked++}
  ok(POST===1 && blocked===1)
  stage=phase='revoked'
  try {await drain(await prepare())} catch {blocked++}
  ok(POST===1 && blocked===2)
  stage=phase='post503'
  try {await drain(await prepare())} catch {blocked++}
  ok(POST===2 && blocked===3)
  stage=phase='get503'
  try {await d.requestModelListing(origin+'/models',headers,signal)} catch {blocked++}
  ok(blocked===4 && GET===2 && POST===2 && dispatch===2 && images===2 && wire===81920 && !files && !tool && terminal===1)
  jpeg.fill(0)
  return {release,sha256:pins[release],verifiedImports:verified.size,imports:[...verified].sort(),requestId:q,method:'DeepSeekAdapter.prepareCompanionAuxiliaryCall',
    unmodified:true,synthetic:true,GET,POST,dispatch,images,exactBytesPerPost:40960,files,tool,terminal,blocked,
    positive:'stop',samePreparedReplay:'denied',guardRevoked:'denied',post503:'one failed',get503:'exception',
    builtInFallbackImage:fallback,missingModalitiesImage:false}
}
try {process.stdout.write(JSON.stringify(await main()))}
catch(e){
  const location=String(e.stack).match(/original.mjs:(\d+):/g)||[]
  process.stderr.write(JSON.stringify({stage,location}))
  process.exitCode=1
}
