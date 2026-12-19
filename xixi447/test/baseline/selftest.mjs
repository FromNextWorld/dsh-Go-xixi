// Standalone client-only self-test. No phone, game window, existing port, real identity or file.
import {askScreen} from './screen.mjs'
import {createServer} from 'node:http'
import {once} from 'node:events'
import {randomBytes,randomUUID,createCipheriv,createDecipheriv,createHash} from 'node:crypto'
function check(x){if(!x)throw Error('TEST_FAILED')}
function image(){
  // One baseline 512x288 JPEG constructed in memory. Zero coefficients, runtime quantizer.
  const seg=(n,a)=>Buffer.from([255,n,(a.length+2)>>8,(a.length+2)&255,...a])
  return Buffer.concat([Buffer.from([255,216]),
    seg(224,[74,70,73,70,0,1,1,0,0,1,0,1,0,0]),
    seg(219,[0,...Array(64).fill(1+randomBytes(1)[0]%63)]),
    seg(192,[8,1,32,2,0,3,1,17,0,2,17,0,3,17,0]),
    ...[0,16].map(t=>seg(196,[t,1,...Array(15).fill(0),0])),
    seg(218,[3,1,0,2,0,3,0,0,63,0]),Buffer.alloc(1728),Buffer.from([255,217])])
}
const text='《盛世天下 女帝篇》画面右边有什么？'
const modes=['synthetic','legacy','error','tag','nonce','status','id','simulated','source','calls','finish','image','extra','duplicate','noReply']
async function attempt(mode){
  const jpeg=image(), id=randomUUID(), secret=randomBytes(16), key=Buffer.from(secret)
  const digest=createHash('sha256').update(jpeg).digest('hex')
  let requests=0, verified=false
  const srv=createServer(async(req,res)=>{
    try{
      check(++requests===1&&req.method==='POST'&&req.url==='/v1/screen'&&req.headers.host==='127.0.0.1:'+srv.address().port)
      const chunks=[]
      for await(const part of req)chunks.push(part)
      const raw=Buffer.concat(chunks)
      check(raw.length===+req.headers['content-length']&&raw.length<=98304)
      const e=JSON.parse(raw)
      const box=Buffer.from(e.body,'base64')
      const dec=createDecipheriv('aes-128-gcm',secret,Buffer.from(e.nonce,'base64'))
      dec.setAAD(Buffer.from('xixi-screen/1|POST|/v1/screen|4148240'));dec.setAuthTag(box.subarray(-16))
      const b=Buffer.concat([dec.update(box.subarray(0,-16)),dec.final()])
      const q=JSON.parse(b);b.fill(0)
      const bytes=Buffer.from(q.image.data,'base64')
      check(q.v===1&&q.kind==='screen'&&q.requestId===id&&Math.abs(q.issuedAt-Date.now())<30000&&
        q.text===text&&Object.keys(q).length===6&&Object.keys(q.image).length===4&&q.image.width===512&&
        q.image.height===288&&q.image.mediaType==='image/jpeg'&&createHash('sha256').update(bytes).digest('hex')===digest)
      bytes.fill(0);verified=true
      if(mode==='noReply'){res.destroy();return}
      const status=mode==='error'?422:200
      const out=mode==='error'?{v:1,ok:false,error:'INVALID_IMAGE'}:{v:1,requestId:id,ok:true,source:'screen:session',
        simulated:true,calls:1,finish:'stop',text:'隔离图样 '+digest.slice(0,12)}
      if(mode==='legacy')out.source='screen:fixture'
      if(mode==='id')out.requestId=randomUUID()
      if(mode==='simulated')out.simulated=false
      if(mode==='source')out.source='other'
      if(mode==='calls')out.calls=2
      if(mode==='finish')out.finish='length'
      if(mode==='image')out.text='unexpected'
      if(mode==='extra')out.extra=true
      const iv=randomBytes(12)
      const cipher=createCipheriv('aes-128-gcm',secret,iv)
      cipher.setAAD(Buffer.from('xixi-screen/1|reply|'+(mode==='nonce'?'changed':e.nonce)+'|'+status))
      const json=mode==='duplicate'?'{"v":1,'+JSON.stringify(out).slice(1):JSON.stringify(out)
      const seal=Buffer.concat([cipher.update(json),cipher.final(),cipher.getAuthTag()])
      if(mode==='tag')seal[seal.length-1]^=1
      const result=Buffer.from(JSON.stringify({v:1,nonce:iv.toString('base64'),body:seal.toString('base64')}))
      res.writeHead(mode==='status'?409:status,{'Content-Type':'application/json','Content-Length':result.length,
        'Cache-Control':'no-store','Connection':'close'});res.end(result)
    }catch{res.destroy()}
  })
  srv.listen(0,'127.0.0.1');await once(srv,'listening')
  try{
    const a=await askScreen({text,jpeg,key,requestId:id,port:srv.address().port}).catch(e=>e.message)
    check(verified&&requests===1&&!key.some(Boolean)&&!jpeg.some(Boolean))
    check(mode==='synthetic'?a.ok&&a.simulated===true&&a.requestId===id:
      mode==='error'?a.ok===false&&a.error==='INVALID_IMAGE':mode==='noReply'?a==='NO_REPLY':a==='UNVERIFIED')
  }finally{secret.fill(0);srv.close();await once(srv,'close')}
}
try{
  for(const mode of modes)await attempt(mode)
  process.stdout.write('PASS '+modes.length+' · 仅本机合成演练，未连接手机或模型。\n')
}catch{process.stderr.write('客户端自测未通过。\n');process.exitCode=1}
