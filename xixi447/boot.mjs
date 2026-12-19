// Uses the same direct resolver as the pinned arm64 build. There is no user preload path.
import {installLookup} from './dns.mjs'
installLookup({resolvConf:'resolv.conf',hostsFile:'hosts',watch:false,cache:false})
