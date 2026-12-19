// SPDX-License-Identifier: AGPL-3.0-only
// Independent 448 implementation of a closed T.81 Annexes B, C, F profile.
// One interleaved YCbCr scan. No application payloads except a thumbnail-free JFIF header.
import {exact, must} from './validate.mjs'

const W=512, H=288, LIMIT=40960

// Expand canonical prefixes into a 16-bit dispatch table. Zero means no code.
// No code can consist solely of 1 bits (T.81 C.2). Symbols are distinct per table.
function dictionary(lengths, values, ac) {
  const lut=new Uint16Array(65536)
  let next=0, i=0
  for (let j=0;j<16;j++) {
    const stride=32768>>>j
    for (let k=0;k<lengths[j];k++) {
      const v=values[i++]
      must(ac ? v===0 || v===240 || ((v&15)>0 && (v&15)<=10) : v<=11)
      must(next+stride<65536)
      lut.fill(((j+1)<<8)|v,next,next+stride)
      next+=stride
    }
  }
  return lut
}

function tables(segment, collection) {
  must(segment.length>0)
  let cur=0
  while (cur<segment.length) {
    const table=segment[cur++]
    must([0,1,16,17].includes(table) && !collection.has(table) && cur+16<=segment.length)
    const counts=segment.subarray(cur,cur+16)
    cur+=16
    const size=counts.reduce((a,b)=>a+b,0)
    must(size>0 && size<=(table<16?12:162) && cur+size<=segment.length)
    const values=segment.subarray(cur,cur+size)
    must(new Set(values).size===size)
    collection.set(table,dictionary(counts,values,table>=16))
    cur+=size
  }
}

function scan(encoded, layout, selectors) {
  // Remove entropy stuffing first. A 24-bit read always has room for a 16-bit key,
  // even for the last symbol. The pad bytes never count towards available bits.
  const payload=Buffer.alloc(encoded.length+3)
  try {
    let n=0
    for (let p=0;p<encoded.length;p++) {
      const byte=encoded[p]
      payload[n++]=byte
      if (byte===255) must(encoded[++p]===0)
    }
    const end=n*8
    let cursor=0
    const look=()=> (payload.readUIntBE(cursor>>>3,3) >>> (8-(cursor&7))) & 65535
    function use(length) {
      cursor+=length
      must(cursor<=end)
    }
    function symbol(book) {
      const packed=book[look()]
      must(packed)
      use(packed>>>8)
      return packed&255
    }
    const dc=[0,0,0]
    const columns=Math.ceil(W/(8*layout.x)), rows=Math.ceil(H/(8*layout.y))
    for (let tile=0;tile<columns*rows;tile++) {
      for (let channel=0;channel<3;channel++) {
        const [low,high]=selectors[channel]
        const blocks=channel===0 ? layout.x*layout.y : 1
        for (let block=0;block<blocks;block++) {
          const len=symbol(low)
          if (len) {
            const bits=look()>>>(16-len)
            use(len)
            dc[channel]+=bits<(1<<(len-1)) ? bits+1-(1<<len) : bits
            must(dc[channel]>=-1024 && dc[channel]<=1023)
          }
          let remaining=63
          while (remaining) {
            const pair=symbol(high)
            if (pair===0) break
            remaining-=(pair>>>4)+1 // Includes F0, a run of sixteen zeros.
            must(remaining>=0)
            use(pair&15)
          }
        }
      }
    }
    const tail=end-cursor
    must(tail<8)
    if (tail) must((look()>>>(16-tail))===(1<<tail)-1)
  } finally {
    payload.fill(0)
  }
}

function inspect(raw) {
  const last=raw.length-2
  must(last>4 && raw.readUInt16BE(0)===0xffd8 && raw.readUInt16BE(last)===0xffd9)
  const quant=new Set(), huffman=new Map()
  let frame, cursor=2
  while (cursor+4<=last) {
    const marker=raw.readUInt16BE(cursor), bytes=raw.readUInt16BE(cursor+2)
    must(bytes>=2 && cursor+2+bytes<=last)
    const data=raw.subarray(cursor+4,cursor+2+bytes)
    cursor+=2+bytes
    switch (marker) {
    case 0xffe0:
      must(cursor===20 && data.length===14 && data.readUInt32BE(0)===0x4a464946 &&
        data[4]===0 && data[5]===1 && data[6]<=2 && data[7]<=2 &&
        data.readUInt16BE(8)>0 && data.readUInt16BE(10)>0 && data.readUInt16BE(12)===0)
      break
    case 0xffdb:
      must(data.length>0 && data.length%65===0)
      for (let i=0;i<data.length;i+=65) {
        const table=data[i]
        must(table<4 && !quant.has(table) && !data.subarray(i+1,i+65).includes(0))
        quant.add(table)
      }
      break
    case 0xffc0:
      must(!frame && data.length===15 && data[0]===8 && data.readUInt16BE(1)===H &&
        data.readUInt16BE(3)===W && data[5]===3 && data[6]===1 && data[9]===2 && data[12]===3 &&
        [17,18,33,34].includes(data[7]) && data[10]===17 && data[13]===17)
      frame={x:data[7]>>>4,y:data[7]&15,q:[data[8],data[11],data[14]]}
      break
    case 0xffc4:
      tables(data,huffman)
      break
    case 0xffda: {
      must(frame && frame.q.every(id=>quant.has(id)) && data.length===10 &&
        data[0]===3 && data[7]===0 && data[8]===63 && data[9]===0)
      const selectors=frame.q.map((_,i)=>{
        must(data[1+2*i]===i+1)
        const pair=data[2+2*i]
        const low=huffman.get(pair>>>4), high=huffman.get(16+(pair&15))
        must(low && high)
        return [low,high]
      })
      return scan(raw.subarray(cursor,last),frame,selectors)
    }
    default: must(false)
    }
  }
  must(false)
}

export function verifySingleFrame(image) {
  must(exact(image,['width','height','mediaType','data']) && image.width===W &&
    image.height===H && image.mediaType==='image/jpeg' && typeof image.data==='string' &&
    image.data.length<=4*Math.ceil(LIMIT/3) && image.data.length%4===0)
  const raw=Buffer.from(image.data,'base64')
  try {
    must(raw.length<=LIMIT && raw.toString('base64')===image.data)
    inspect(raw)
  } finally {
    raw.fill(0)
  }
}
