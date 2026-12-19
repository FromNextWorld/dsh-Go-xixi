// SPDX-License-Identifier: AGPL-3.0-only
// Independent validation of test inputs via Windows GDI+ and a second entropy encoder.
import {strict as assert} from 'node:assert'
import {spawnSync} from 'node:child_process'
import {join,dirname} from 'node:path'
import {makeSet} from './patterns.mjs'
import {verifySingleFrame} from '../src/single-frame.mjs'

const root=dirname(import.meta.dirname)
export function interop() {
const wd=join(root,'generated','native')
const sys=process.env.SYSTEMROOT
const {status,stdout,stderr}=spawnSync(process.argv[2],
  ['-IBSX','utf8',join(import.meta.dirname,'decode.py')],
  {input:JSON.stringify(makeSet()),windowsHide:true,timeout:30000,cwd:wd,
    env:{SYSTEMROOT:sys,SYSTEMDRIVE:process.env.SYSTEMDRIVE,WINDIR:sys,PATH:join(sys,'System32'),
      TEMP:wd,TMP:wd,USERPROFILE:wd,HOME:wd,LOCALAPPDATA:wd,APPDATA:wd,PSModuleAnalysisCachePath:'NUL'}})
assert.equal(status,0,'independent decoder')
assert.equal(stderr.length,0)
const {info,image}=JSON.parse(stdout)
stdout.fill(0)
const decoded={}
for(const key of ['a','b','small','progressive','max','over']) {
  const [w,h,check]=info[key]
  assert(w===(key==='small'?504:512) && h===288 && check>0)
  decoded[key]={w,h,readPixels:true}
}
assert.notEqual(info.a[2],info.b[2])
verifySingleFrame({width:512,height:288,mediaType:'image/jpeg',data:image})
const raw=Buffer.from(image,'base64')
let escapes=0
for(let i=1;i<raw.length;i++) if(raw[i-1]===255 && raw[i]===0) escapes++
assert(escapes>0)
const check={decoded,differentPixels:true,independentEncoder:'Windows GDI+',accepted:true,
  bytes:raw.length,stuffing:escapes,stderrBytes:stderr.length}
raw.fill(0)
return check
}
