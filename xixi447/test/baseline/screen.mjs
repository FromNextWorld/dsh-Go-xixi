// Node 22+ single-frame client. Imports only. No capture, filesystem, tracing, retries or model API.
import http from 'node:http'
import {createCipheriv, createDecipheriv, randomBytes, randomUUID, createHash} from 'node:crypto'
import {stdin, stderr} from 'node:process'
const aad = Buffer.from('xixi-screen/1|POST|/v1/screen|4148240')
const uuid = /^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/
const errors = new Map([['IMAGE_TOO_LARGE',413],['TEXT_TOO_LARGE',413],['FRAME_TOO_LARGE',413],
  ['INVALID_IMAGE',422],['BAD_REQUEST',400],['STALE',408],['SPENT',409],['TIMEOUT',504],['GO_FAILED',502]])
const fail = code => { throw new Error(code) }
function check(ok){if(!ok)fail('UNVERIFIED')}
function decode(buf){
  const raw=new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(buf)
  const msg=JSON.parse(raw)
  check(msg && typeof msg==='object' && !Array.isArray(msg) && JSON.stringify(msg)===raw)
  return msg
}
function b64(s){
  check(typeof s==='string')
  const b=Buffer.from(s,'base64')
  check(b.toString('base64')===s)
  return b
}
function verify(status,raw,key,requestNonce,id,digest){
  const env=decode(raw)
  check(Object.keys(env).length===3&&env.v===1&&env.nonce!==requestNonce)
  const iv=b64(env.nonce),box=b64(env.body)
  check(iv.length===12&&box.length>16)
  const decipher=createDecipheriv('aes-128-gcm',key,iv)
  decipher.setAAD(Buffer.from('xixi-screen/1|reply|'+requestNonce+'|'+status))
  decipher.setAuthTag(box.subarray(-16))
  const tmp=decipher.update(box.subarray(0,-16))
  try{
    const last=decipher.final()
    check(!last.length)
    const response=decode(tmp)
    check(response.v===1)
    if(status!==200){
      check(Object.keys(response).length===3&&response.ok===false&&errors.get(response.error)===status)
      return Object.freeze(response)
    }
    check(Object.keys(response).length===8&&response.ok===true&&response.requestId===id&&response.calls===1&&
      response.source==='screen:session'&&response.simulated===true&&response.finish==='stop'&&
      typeof response.text==='string'&&response.text.startsWith('隔离图样 ')&&response.text.slice(5)===digest)
    return Object.freeze(response)
  }finally{tmp.fill(0);box.fill(0)}
}
function post(port,body){
  return new Promise((resolve,reject)=>{
    let settled=false
    const stop=()=>{if(!settled){settled=true;clearTimeout(timer);req.destroy();reject(new Error('NO_REPLY'))}}
    const req=http.request({hostname:'127.0.0.1',port,method:'POST',path:'/v1/screen',agent:false,
      headers:{'Host':'127.0.0.1:'+port,'Content-Type':'application/json','Content-Length':body.length,
        'Connection':'close','Cache-Control':'no-store'}},res=>{
      const list=[]
      let n=0
      if(res.headers['content-type']!=='application/json'||res.headers['cache-control']!=='no-store'||res.headers['transfer-encoding'])return stop()
      res.on('aborted',stop).on('error',stop).on('data',b=>{n+=b.length;if(n>8192)stop();else list.push(b)})
      res.on('end',()=>{
        if(settled)return
        if(!res.complete||!n||String(n)!==res.headers['content-length'])return stop()
        clearTimeout(timer);settled=true;resolve([res.statusCode,Buffer.concat(list)])
      })
    })
    const timer=setTimeout(stop,55000)
    req.on('error',stop)
    req.end(body)
  })
}
/** Consumes the supplied key and JPEG buffers, even on refusal. Port override is for isolated loopback tests. */
export async function askScreen({text,jpeg,key,requestId=randomUUID(),port=47440}){
  let raw,body,wire,reply
  try{
    if(process.env.NODE_DEBUG||process.env.NODE_DEBUG_NATIVE||process.env.NODE_V8_COVERAGE)fail('DEBUG_DISABLED')
    if(!Buffer.isBuffer(key)||key.length!==16||!Buffer.isBuffer(jpeg)||!jpeg.length||
      typeof text!=='string'||!text.isWellFormed()||!/[\S]/u.test(text)||/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]/.test(text)||
      typeof requestId!=='string'||!uuid.test(requestId)||!Number.isInteger(port)||port<1024||port>65535)fail('BAD_REQUEST')
    if(jpeg.length>40960)fail('IMAGE_TOO_LARGE')
    if(Buffer.byteLength(text.replace(/["\\]/g,'XX').replace(/[\r\n\t]/g,'XXXXXX'))>4096)fail('TEXT_TOO_LARGE')
    const digest=createHash('sha256').update(jpeg).digest('hex').slice(0,12)
    raw=Buffer.from(JSON.stringify({v:1,requestId,issuedAt:Date.now(),kind:'screen',text,
      image:{mediaType:'image/jpeg',width:512,height:288,data:jpeg.toString('base64')}}))
    const iv=randomBytes(12),nonce=iv.toString('base64'),cipher=createCipheriv('aes-128-gcm',key,iv)
    cipher.setAAD(aad)
    wire=Buffer.concat([cipher.update(raw),cipher.final(),cipher.getAuthTag()])
    raw.fill(0);jpeg.fill(0)
    body=Buffer.from(JSON.stringify({v:1,nonce,body:wire.toString('base64')}))
    check(body.length<=98304)
    let status
    try{[status,reply]=await post(port,body)}catch{fail('NO_REPLY')}
    try{return verify(status,reply,key,nonce,requestId,digest)}
    catch{fail('UNVERIFIED')}
  }catch(e){
    const allowed=['NO_REPLY','UNVERIFIED','BAD_REQUEST','IMAGE_TOO_LARGE','TEXT_TOO_LARGE','DEBUG_DISABLED']
    fail(allowed.includes(e.message)?e.message:'UNVERIFIED')
  }finally{
    for(const buf of [raw,wire,body,reply,key,jpeg])if(Buffer.isBuffer(buf))buf.fill(0)
  }
}
/** Use only in the interactive home program. No echo, clipboard or key in argv. */
export async function readOneTimeKey(){
  if(!stdin.isTTY||stdin.isRaw||stdin.listenerCount('data')||stdin.readableEncoding)fail('TTY_REQUIRED')
  const secret=Buffer.alloc(16)
  let n=0
  stderr.write('请逐位输入手机上的 32 位演练密钥，回车确认。输入不回显。\n')
  try{
    stdin.setRawMode(true);stdin.resume()
    return await new Promise((resolve,reject)=>{
      const cleanup=()=>{clearTimeout(timer);stdin.off('data',onData);stdin.off('end',abort);stdin.off('error',abort)}
      function abort(){cleanup();secret.fill(0);reject(new Error('INPUT_CANCELLED'))}
      function onData(chunk){
        if(!Buffer.isBuffer(chunk))return abort()
        try{
          for(const b of chunk){
            if(b===13||b===10){if(n!==32)return abort();cleanup();resolve(secret);return}
            if(b===8||b===127){if(n){--n;secret[n>>1]&=n%2?240:0}continue}
            const value=b>=48&&b<=57?b-48:b>=97&&b<=102?b-87:b>=65&&b<=70?b-55:-1
            if(value<0||n===32)return abort()
            secret[n>>1]|=value<<(n%2?0:4);n++
          }
        }finally{chunk.fill(0)}
      }
      const timer=setTimeout(abort,90000)
      stdin.on('data',onData).once('end',abort).once('error',abort)
    })
  }finally{stdin.pause();stdin.setRawMode(false)}
}
