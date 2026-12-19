// SPDX-License-Identifier: AGPL-3.0-only
// No arguments, plugin API, TCP listener, diagnostics, environment-supplied
// model, account or endpoint. Android owns this pipe and its process lifetime.
import {createGate} from './gate.mjs'
import {must,strictJSON} from './validate.mjs'

let gate, ended=false, waiting=false, frames=0, size=0
const buffer=Buffer.alloc(65536)
function end(reply) {
  if (ended) return
  ended=true
  gate?.retire()
  gate=undefined
  buffer.fill(0)
  process.stdin.pause()
  if (!reply) return process.exit(0)
  process.stdout.write(JSON.stringify(reply)+'\n',()=>process.exit(0))
  setTimeout(()=>process.exit(0),200).unref()
}
const denied=()=>end({v:1,state:'denied'})
const lost=()=>end()
process.on('uncaughtException',lost)
process.on('unhandledRejection',lost)
process.on('SIGTERM',lost)
process.on('SIGINT',lost)
process.stdout.on('error',lost)
process.stdin.on('error',lost).on('end',lost).on('close',lost)
function send(reply) {
  if (ended) return
  if (reply.state==='closed'||reply.state==='denied') return end(reply)
  if (process.stdout.writableLength>32768) return lost()
  process.stdout.write(JSON.stringify(reply)+'\n')
}
function decode(line) {
  must(++frames<=1200 && line.length>0)
  const q=strictJSON(new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(line))
  if (!gate) {
    gate=createGate(q,lost)
    send({v:1,state:'opened'})
    return
  }
  must(!waiting || q.op==='revoke')
  const reply=gate.action(q,line.length)
  if (reply instanceof Promise) {
    waiting=true
    reply.then(value=>{waiting=false;send(value)},denied)
  } else send(reply)
}
process.stdin.on('data',data=>{
  try {
    let at=0
    while (at<data.length && !ended) {
      const nl=data.indexOf(10,at)
      const next=nl<0?data.length:nl
      must(size+(next-at)<=buffer.length)
      data.copy(buffer,size,at,next)
      size+=next-at
      at=next+1
      if (nl>=0) {
        decode(buffer.subarray(0,size))
        buffer.fill(0,0,size)
        size=0
      }
    }
  } catch {denied()} finally {data.fill(0)}
})
