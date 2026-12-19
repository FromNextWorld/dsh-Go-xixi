// Only the synthetic STDIN pipe is accepted. Neither branch has a click or persistence function.
import {askScreen} from './peer-protocol.mjs'
const chunks=[]
for await (const b of process.stdin) chunks.push(b)
const payload=Buffer.concat(chunks)
for (const b of chunks) b.fill(0)
try{
  const r=await askScreen({text:'合成互验',key:payload.subarray(0,16),jpeg:payload.subarray(16),port:47440})
  if(r.source!=='screen:fixture'||r.simulated!==true)throw Error('unknown')
  process.stdout.write('FIXTURE')
}catch(e){
  process.stdout.write(e.message==='UNVERIFIED'?'REJECT':'FAILED')
}finally{payload.fill(0)}
