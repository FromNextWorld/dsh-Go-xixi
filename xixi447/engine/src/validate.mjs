// SPDX-License-Identifier: AGPL-3.0-only
export function must(value) { if (!value) throw Error('rejected') }
export const uuid = v => typeof v === 'string' && /^[a-f0-9]{8}-[a-f0-9]{4}-4[0-9a-f]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(v)
export const hex = v => typeof v === 'string' && /^[a-f0-9]{64}$/.test(v)
export const exact = (v, names) => v !== null && typeof v === 'object' && !Array.isArray(v) &&
  Object.keys(v).length === names.length && names.every(k => Object.hasOwn(v,k))
export const plain = v => typeof v === 'string' && v.isWellFormed() &&
  /[^\s\u0085\u200b]/u.test(v) && !/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]/u.test(v)
export const bowl = v => plain(v) && Buffer.byteLength(v.replace(/["\\]/g,'XX').replace(/[\t\n\r]/g,'XXXXXX')) <= 4096
export function strictJSON(s) {
  // Compare lexical keys (including escaped aliases) with the decoded tree.
  // Duplicate keys never survive JSON.parse. Reject them even below arrays.
  const tree = JSON.parse(s)
  let count = 0, lexical = 0
  function visit(value,depth) {
    must(depth <= 20)
    if (value === null || typeof value !== 'object') return
    if (Array.isArray(value)) { for (const item of value) visit(item,depth+1); return }
    const keys = Object.keys(value)
    count += keys.length
    for (const k of keys) {
      must(k !== '__proto__' && k !== 'prototype' && k !== 'constructor')
      visit(value[k],depth+1)
    }
  }
  visit(tree,0)
  for (const token of s.matchAll(/"(?:[^"\\]|\\.)*"([ \t\r\n]*:)?/g)) if (token[1]) lexical++
  must(count === lexical)
  return tree
}
export async function inspectEvents(source, model) {
  // The stock translator records its configured model in replay state. Bind the
  // actual first frame as well and consume to EOF to detect trailing events.
  const events = []
  let started=false, ended=false, stop=false, open=false, index=0
  for await (const event of source) {
    must(!ended && events.length < 4096)
    if (event.type === 'ping') continue
    const msg = event.message
    switch (event.type) {
    case 'message_start':
      must(!started && msg?.model === model && msg.type==='message' && msg.role==='assistant' &&
        plain(msg.id) && msg.id.length<=256 && Array.isArray(msg.content) && !msg.content.length &&
        msg.stop_reason == null && Number.isSafeInteger(msg.usage?.input_tokens))
      started=true
      break
    case 'content_block_start':
      must(started && !stop && !open && index < 32 && event.index===index &&
        event.content_block?.type==='text' && typeof event.content_block.text==='string')
      open=true
      break
    case 'content_block_delta':
      must(open && event.index===index && event.delta?.type==='text_delta')
      break
    case 'content_block_stop':
      must(open && event.index===index)
      open=false
      index++
      break
    case 'message_delta':
      must(started && !open && index && !stop && event.delta?.stop_reason==='end_turn' &&
        event.delta.stop_sequence==null && Number.isSafeInteger(event.usage?.output_tokens) &&
        event.usage.output_tokens>0)
      stop=true
      break
    case 'message_stop':
      must(stop)
      ended=true
      break
    default: must(false)
    }
    events.push(event)
  }
  must(ended)
  return events
}
// Only validate what the engine actually knows. No range or action grant is
// inferred from pixels, the question, the commentary or the model's number.
export function inspectScreen(answer) {
  must(typeof answer==='string' && answer.isWellFormed() && Buffer.byteLength(answer)<=512)
  const lines=answer.split('\n')
  must(lines.length===3)
  for (const line of lines) {
    must(!/[\p{Cc}\p{Cf}\p{Cs}\p{Co}\u2028\u2029\ufdd0-\ufdef]/u.test(line))
    for (const ch of line) must((ch.codePointAt(0)&65535)<65534)
  }
  for (const [i,prefix,max] of [[0,'吐槽：',40],[2,'首评：',80]]) {
    must(lines[i].startsWith(prefix))
    const body=lines[i].slice(prefix.length)
    must(body.length>0 && [...body].length<=max && !/^\p{White_Space}|\p{White_Space}$/u.test(body))
  }
  const choice=/^选择：【(?:观望|选([1-9][0-9]?))】$/u.exec(lines[1])
  must(choice)
  return choice[1]===undefined?null:Number(choice[1])
}
export function validateAnswer(answer, q, packet) {
  if (q.image) inspectScreen(answer)
  const text=answer.trim()
  must(plain(text) && answer.length<=2000 && Buffer.byteLength(answer)<=8000 &&
    text!==q.text.trim() && text!==q.memory.trim() && !answer.includes(packet) &&
    !(q.memory.trim().length>=16 && answer.includes(q.memory.trim())) &&
    !/(?:^|\n)\s*(?:\x60{3}(?:json|tool)|[\[{]\s*["{]|<\s*(?:tool_call|function_call|action|tool_use)\b)/iu.test(text) &&
    !/"(?:tool_calls?|action|function_call|tool_use|arguments)"\s*:/iu.test(text) &&
    !/data:image\/|\/9j\/[A-Za-z0-9+/]{20}/.test(answer))
  return answer
}
