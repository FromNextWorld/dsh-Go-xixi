// SPDX-License-Identifier: AGPL-3.0-only
// Run with Node and a JDK 17 on PATH. The child emits synthetic JSON to a pipe only.
'use strict'
const { mkdtempSync, rmSync } = require('node:fs')
const { join, resolve } = require('node:path')
const { tmpdir } = require('node:os')
const { execFileSync } = require('node:child_process')

const out = mkdtempSync(join(tmpdir(), 'preference-test-'))
const src = resolve(__dirname, '../../src')
const options = { windowsHide: true, encoding: 'utf8', timeout: 60000, stdio: ['ignore', 'pipe', 'inherit'] }
try {
  const sources = ['solo/BowlJson', 'daily/DailyInbox', 'daily/DailyPair', 'daily/MemoryPack',
    'daily/MemorySearch', 'daily/RecallContext', 'daily/MemoryPins', 'daily/Target211',
    'private/Argon', 'screen/ScreenPin'].map(name => join(src, name + '.java'))
  execFileSync('javac', ['-encoding', 'UTF-8', '-proc:none', '-classpath', out, '-d', out,
    ...sources, join(__dirname, 'Offline.java'), join(__dirname, 'Matrix.java')], options)
  const lines = execFileSync('java', ['-Dfile.encoding=UTF-8', '-cp', out,
    'io.xixi.go447.local.Matrix'], options).trim().split(/\r?\n/).map(line => JSON.parse(line))
  const report = lines.pop()
  function check(label, pass) {
    report.checks++
    if (!pass) report.failures.push(label)
  }
  check('both channels', lines.length === 2 && lines[0].alternate === false && lines[1].alternate === true)
  for (const { alternate, frames } of lines) {
    const [fresh, next, back, last] = frames
    const history = frame => frame.history.map(turn => turn.text)
    const label = alternate ? 'alternate ' : 'standard '
    check(label + 'current correction', fresh.text.includes('星棉茶'))
    check(label + 'old claim', !JSON.stringify(frames).includes('我喜欢雾铃茶。'))
    check(label + 'stale reply', !JSON.stringify(frames).includes('你喜欢雾铃茶。'))
    check(label + 'no backfill', !history(fresh).includes('窗前有朵云。'))
    check(label + 'order and question', history(fresh).join('|') === '我喜欢纸鲸球。|我喜欢雾铃茶吗？')
    check(label + 'recent correction', history(next).includes(fresh.text))
    check(label + 'no duplicate', !next.memory.includes(fresh.text))
    check(label + 'reversal', !JSON.stringify([back, last]).includes(fresh.text) && history(last).includes(back.text))
    check(label + 'scope', [next, last].every(frame => frame.memory.includes('我喜欢云朵茶。') === !alternate))
  }
  console.log((report.checks - report.failures.length) + '/' + report.checks + ' preference checks passed')
  if (report.failures.length) {
    console.error(report.failures.join(', '))
    process.exitCode = 1
  }
} finally {
  rmSync(out, { recursive: true, force: true })
}
