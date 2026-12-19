// SPDX-License-Identifier: AGPL-3.0-only
import {request} from 'node:https'
import {must, strictJSON, exact} from './validate.mjs'
import {APP_IDENTITY, PUBLIC_BASE_URL, modelListingURL, requestModelListing,
  resolveAdapterOptions, resolveListedCatalog, clientIdentityHeaders} from '../generated/deepseek.mjs'

export const provider='deepseek-account', model='deepseek-flash', runtime='0.3.0-rc.2'
export const imageScope='screen:session', dailyScope='daily:deepseek-flash'
const listingURL='https://api.deepseek.com/models'
const messagesURL='https://api.deepseek.com/anthropic/v1/messages'
const freshMS=15000, getMS=8000
must(PUBLIC_BASE_URL==='https://api.deepseek.com/anthropic' &&
     modelListingURL(PUBLIC_BASE_URL)===listingURL && APP_IDENTITY.version===runtime)

export const signed = ctx => ({...clientIdentityHeaders(null,runtime),'x-dsh-auth-token':ctx.grant.token})
function noCache(h, start) {
  const at=Date.parse(h.date)
  const now=Date.now()
  must(Number.isFinite(at) && at>=start-3000 && at<=now+2000 && now-at<freshMS)
  must(!('age' in h) && !('warning' in h) && !('location' in h) && !('content-range' in h))
  if ('expires' in h) must(Date.parse(h.expires)>now)
  for (const key of ['x-cache','cf-cache-status','x-proxy-cache','x-cache-status','cache-status']) {
    if (key in h) must(/^(?:miss|bypass|dynamic|none)$/i.test(h[key]))
  }
  return at
}

// One non-pooled direct connection per operation, no redirect/follow-up path.
// Hold ALL bytes (including the auth header) until the secure socket is ready.
// Call guard again with no await before request.end. No query/body in diagnostics.
function roundtrip(ctx,url,init,guard,count) {
  const get=url===listingURL
  must(get ? init.method==='GET' && init.body===undefined : url===messagesURL &&
    init.method==='POST' && typeof init.body==='string' && Buffer.byteLength(init.body)<=131072)
  must(init.redirect==='error' && init.headers['x-dsh-auth-token']===ctx.grant.token)
  const start=Date.now(), signal=init.signal
  const headers={...init.headers,connection:'close','accept-encoding':'identity',
    'cache-control':'no-store, no-cache, max-age=0',pragma:'no-cache'}
  guard()
  signal.throwIfAborted()
  return new Promise((resolve,reject)=>{
    let done=false, sent=false, req, bytes=0, parts=[]
    const finish=()=>{
      signal.removeEventListener('abort',stop)
      for (const buf of parts) buf.fill(0)
      parts=[]
    }
    function stop() {
      if (done) return
      done=true
      finish()
      req?.destroy()
      reject(Error('transport'))
    }
    req=request(url,{method:init.method,headers,agent:false,rejectUnauthorized:true,
      minVersion:'TLSv1.2',servername:'api.deepseek.com',maxHeaderSize:16384,signal},res=>{
      res.on('error',stop).on('aborted',stop)
      try {
        must(sent && !done && res.statusCode===200 && res.socket?.authorized===true)
        const h=res.headers
        const at=noCache(h,start)
        must((h['content-encoding']??'identity')==='identity')
        const mime=String(h['content-type']).split(';')[0].trim().toLowerCase()
        must(mime===(get?'application/json':'text/event-stream'))
        if ('content-length' in h) must(/^\d+$/.test(h['content-length']) && Number(h['content-length'])<=131072)
        res.on('data',b=>{
          if (done) return
          bytes+=b.length
          if (bytes>131072) return stop()
          parts.push(Buffer.from(b))
        })
        res.on('end',()=>{
          if (done) return
          let buf
          try {
            signal.throwIfAborted()
            must(res.complete===true && bytes>0 && (!h['content-length'] || bytes===Number(h['content-length'])))
            buf=Buffer.concat(parts)
            const text=new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(buf)
            must(text.charCodeAt(0)!==0xfeff)
            if (!get) must(/\r?\n\r?\n$/.test(text))
            done=true
            finish()
            resolve({text,at,expires:'expires' in h?Date.parse(h.expires):Infinity})
          } catch {stop()} finally {buf?.fill(0)}
        })
      } catch { stop() }
    })
    req.on('error',stop).on('upgrade',(_,socket)=>{socket.destroy();stop()})
    req.on('socket',socket=>{
      if (done) return
      socket.once('secureConnect',()=>{
        if (done) return
        try {
          must(!sent && socket.authorized===true && socket.encrypted===true && !socket.destroyed)
          signal.throwIfAborted()
          guard()
          sent=true
          count()
          req.end(init.body)
        } catch { stop() }
      })
    })
    signal.addEventListener('abort',stop,{once:true})
    if (signal.aborted) stop()
  })
}

export async function current(ctx,signal) {
  const grant=ctx.grant, generation=++ctx.sequence
  const begin=Date.now(), mono=performance.now()
  const timed=AbortSignal.any([signal,AbortSignal.timeout(getMS)])
  let called=false, stamp, expires, issued=0
  const guard=()=>{
    timed.throwIfAborted()
    ctx.live()
    must(ctx.grant===grant && generation===ctx.sequence &&
      performance.now()-mono<getMS && Date.now()>=begin && Date.now()-begin<getMS)
  }
  guard()
  // This callback can only receive the just-completed, authenticated HTTP 200.
  // A cached/provider projection cannot be supplied via the pipe or this API.
  const get=async (url,init)=>{
    guard()
    must(url===listingURL && !called)
    called=true
    const result=await roundtrip(ctx,url,init,guard,()=>{issued++})
    guard()
    stamp=result.at
    expires=result.expires
    return {ok:true,status:200,text:async()=>result.text}
  }
  const screen=grant.scope===imageScope
  function decode(text) {
    const raw=strictJSON(text)
    must(raw && Array.isArray(raw.data) && raw.data.length<=2048)
    // Refuse conflicting metadata. No local view, timestamp or image flag
    // supplied by a caller can serve as evidence for the remote capability.
    for (const k of ['error','cached','cache','source','stale','until','expiresAt','expires_at','session','grant','account','accountId','authorized','provider']) {
      must(!Object.hasOwn(raw,k))
    }
    const rows=raw.data.filter(m=>m?.id===model)
    must(rows.length===1)
    const row=rows[0]
    const mods=row.input_modalities
    must(Array.isArray(mods) && new Set(mods).size===mods.length &&
      mods.every(m=>m==='text'||m==='image') && mods.includes('text') && (!screen || mods.includes('image')))
    must(!Object.hasOwn(row,'inputModalities') && !Object.hasOwn(row,'provider') && !Object.hasOwn(row,'account'))
    return raw
  }
  const listing=await requestModelListing(listingURL,signed(ctx),timed,get,decode)
  guard()
  must(called && issued===1 && listing.skipped===0)
  const entry=listing.entries.find(e=>e.id===model)
  must(entry?.capabilities.usable===true && entry.capabilities.facts.inputModalities.includes('text') &&
    (!screen || entry.capabilities.facts.inputModalities.includes('image')))
  const catalog=resolveListedCatalog({listing:[entry],supported:[{id:model}],overrides:Object.create(null),
    routeMaxTokens:1024,clientVersion:runtime})
  must(catalog.offered.length===1 && catalog.problems.length===0 && !catalog.refusals.size && !catalog.overrideErrors.length)
  const selected=catalog.offered[0]
  must(selected.id===model && (!screen || selected.inputModalities.includes('image')))
  const connection=resolveAdapterOptions({baseURL:PUBLIC_BASE_URL,models:[selected],maxTokens:selected.maxTokens??1024,
    thinking:'disabled',maxInlineRequestImageBytes:54616,inlineImageOffloadByteQuantum:54616,
    maxImagesPerRequest:1,imageOffloadCountQuantum:1,streamIdleTimeoutMs:35000,
    retryPolicy:{mode:'normal',maxRetries:0},fileUploadMaxRetries:0})
  const recheck=()=>{
    ctx.live()
    signal.throwIfAborted()
    const now=Date.now()
    must(grant===ctx.grant && ctx.sequence===generation && now>=begin &&
      now<expires && now-stamp<freshMS && now-begin<freshMS && performance.now()-mono<freshMS &&
      connection.models.length===1 && connection.models[0].id===model &&
      (!screen || connection.models[0].inputModalities.includes('image')))
  }
  recheck()
  return {connection,recheck}
}

export function deliver(ctx, url, init, recheck, count) {
  must(url===messagesURL && init.method==='POST')
  return roundtrip(ctx,url,init,recheck,count).then(({text})=>new Response(text))
}
export function exactRequest(body,options,image) {
  const payload=strictJSON(body)
  must(exact(payload,['model','stream','messages','max_tokens','thinking','system','tools']) &&
    payload.model===model && payload.stream===true && payload.system===options.system &&
    payload.max_tokens===options.maxTokens && payload.thinking?.type==='disabled' &&
    Array.isArray(payload.tools) && !payload.tools.length)
  const expected=options.messages.map(({role,content})=>({role,content:[...content]}))
  if (image) expected.at(-1).content.push({type:'image',source:{type:'base64',media_type:'image/jpeg',data:image.data}})
  must(JSON.stringify(payload.messages)===JSON.stringify(expected))
  return true
}
