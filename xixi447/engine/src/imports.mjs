// SPDX-License-Identifier: AGPL-3.0-only
// Imports for the extracted 2.1.1 companion entry. No framework, plugin or storage graph.
import {createHash} from 'node:crypto'
import {MAX_TIMER_DELAY_MS, idleWatchdog, timeoutOf} from '../upstream/modules/@deepseek-ai/dsh-timeout/lib/index.js'
import {brandString} from '../upstream/modules/@deepseek-ai/dsh-brand/lib/index.js'
import {HarnessError} from '../upstream/modules/@deepseek-ai/dsh-error/lib/index.js'
import {EventSourceParserStream} from '../upstream/modules/eventsource-parser/dist/stream.js'
import valid from '../upstream/modules/semver/functions/valid.js'
import gte from '../upstream/modules/semver/functions/gte.js'
import {strictJSON, must, inspectEvents} from '../src/validate.mjs'
import {verifySingleFrame} from '../src/single-frame.mjs'
const version = '0.3.0-rc.2'
const semver = {valid,gte}
const assertNever = () => { throw Error('unsupported') }
const providerError = () => new LlmError('upstream rejected', 'SERVER')
