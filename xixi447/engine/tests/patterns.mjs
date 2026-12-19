// SPDX-License-Identifier: AGPL-3.0-only
// Original coefficient-domain test encoder for revision 448. No input images.
// Encode DC=0 and a chosen number of signed unit AC coefficients per block.
// The DC code is 0, AC EOB is 00, AC (run=0,size=1) is 01 followed by its sign.
// Each block costs 3+3*k bits. These codes cannot produce a stuffed FF byte.
import {strict as assert} from 'node:assert'

const be=x=>[x>>>8,x&255]
const part=(kind,payload)=>[255,kind,...be(payload.length+2),...payload]
const tail=[255,217]
const greyTable=part(219,[0,...Array(64).fill(24)])
const books=part(196,[0,1,...Array(15).fill(0),0,16,0,2,...Array(14).fill(0),0,1])
const app=part(224,[74,70,73,70,0,1,2,0,0,1,0,1,0,0])

function header(w,h,sample,progressive) {
  return [255,216,...app,...greyTable,
    ...part(progressive?194:192,[8,...be(h),...be(w),3,1,sample,0,2,17,0,3,17,0]),
    ...books,...part(218,[3,1,0,2,0,3,0,0,progressive?0:63,0])]
}
function pack(binary) {
  const length=Math.ceil(binary.length/8)
  const digits=binary.padEnd(length*8,'1')
  const buf=Buffer.alloc(length)
  for (let i=0;i<length;i++) {
    buf[i]=parseInt(digits.slice(i*8,i*8+8),2)
    assert.notEqual(buf[i],255)
  }
  return buf
}

export function pattern(goal,{w=512,h=288,x=2,y=2,phase=0}={}) {
  const head=header(w,h,x*16+y,false)
  const blocks=Math.ceil(w/(8*x))*Math.ceil(h/(8*y))*(x*y+2)
  const extra=Math.floor((goal-head.length-tail.length)*8/3)-blocks
  assert(extra>=0 && extra<=blocks*62)
  const words=[]
  let assigned=0
  for (let index=0;index<blocks;index++) {
    words.push('0')
    const cumulative=Math.floor(extra*(index+1)/blocks)
    while (assigned<cumulative) {
      const flip=((index>>>3)+phase+assigned*13)%7
      words.push(flip<3?'010':'011')
      assigned++
    }
    words.push('00')
  }
  const blob=Buffer.concat([Buffer.from(head),pack(words.join('')),Buffer.from(tail)])
  assert.equal(blob.length,goal)
  return blob
}

// A real four-scan progressive JPEG. First send the DC plane, then the three
// AC bands in non-interleaved scans. Every block represents constant grey.
function multiScan() {
  const blocks=512*288/64
  const pieces=[Buffer.from(header(512,288,17,true)),pack('0'.repeat(blocks*3))]
  for (const channel of [1,2,3]) {
    pieces.push(Buffer.from(part(218,[1,channel,0,1,63,0])),pack('00'.repeat(blocks)))
  }
  return Buffer.concat([...pieces,Buffer.from(tail)])
}

export function makeSet() {
  const entries={a:pattern(7001),b:pattern(8003,{phase:1,x:1,y:1}),
    max:pattern(40960),over:pattern(40961),small:pattern(7001,{w:504}),progressive:multiScan()}
  const result={}
  for (const [name,buf] of Object.entries(entries)) {
    result[name]=buf.toString('base64')
    buf.fill(0)
  }
  return result
}
