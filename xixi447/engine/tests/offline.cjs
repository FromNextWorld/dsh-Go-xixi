/* SPDX-License-Identifier: AGPL-3.0-only
 * Android fixture projection for offline cross-team checks only.
 * Do not ship this file or mock.cjs. No fallback: only a previously accepted
 * synthetic three-line answer maps to the exact fixture, never a real reply.
 */
'use strict'
require('./mock.cjs')
const write=process.stdout.write.bind(process.stdout)
process.stdout.write=function(data,...args) {
  if (typeof data==='string' && data.startsWith('{')) {
    const x=JSON.parse(data)
    if (x.host==='go-screen' && x.state==='completed' && x.calls===1 && x.finish==='stop') {
      const match=/^吐槽：(隔离图样 [a-f0-9]{12})\n选择：【观望】\n首评：仅供合成校验。$/u.exec(x.text)
      if (match) {x.text=match[1];data=JSON.stringify(x)+'\n'}
    }
  }
  return write(data,...args)
}
