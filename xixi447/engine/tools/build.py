"""Deterministic private build. Only byte-locked 2.1.1 release modules enter esbuild."""
import os,sys,json,hashlib,subprocess,difflib,re
from pathlib import Path as P
if not __debug__:raise RuntimeError('assertions required')
root=P(__file__).resolve().parents[1]
os.chdir(root)
def digest(b):return hashlib.sha256(b).hexdigest()
def read(path):return P(path).read_text(encoding='utf-8')
def write(path,data):
    p=P(path);p.parent.mkdir(parents=True,exist_ok=True)
    p.write_bytes(data.encode() if isinstance(data,str) else data)
def data(o):return json.dumps(o,indent=2,ensure_ascii=False)+'\n'
u=P('upstream')
lock=P('upstream.lock.json').read_bytes()
assert digest(lock)=='e52e14d85c6fc71c85339083896dc9fd6d9f71b265db3651834886f305479cc8'
pins=json.loads(lock)
required=pins['files']
assert {k:digest((u/k).read_bytes()) for k in required}==required
modules=u/'modules'
m=modules/'@deepseek-ai'
def pkg(name):return m/('dsh-'+name)/'lib/index.js'
ranges={}
def parts(path,*runs):
    lines=read(path).splitlines(True)
    out=[]
    for a,b in runs:
        chunk=''.join(lines[a-1:b])
        ranges.setdefault(path.as_posix(),[]).append([a,b,digest(chunk.encode())])
        out.append(chunk)
    return ''.join(out)
def replace(s,old,new):
    assert s.count(old)==1,old
    return s.replace(old,new)
# Build a separate host entry. Keep the actual transient JPEG conversion, serializer,
# listing decoder, version rules, observer guard, stream deadline and SSE translator.
# Do not import Cordis, SessionController, storage, the Files stack or plugin callbacks.
d=pkg('llm-deepseek')
ll=pkg('llm')
head=read('src/imports.mjs')
head+=parts(pkg('deepseek-account'),(11,39))
head+=parts(ll,(321,321),(331,354),(584,595),(613,686),(1132,1161),(1892,2029))
head=replace(head,'return launchSuffix();','return "XixiGo/447";')
head+=parts(ll.parent/'types/message.js',(111,116)).replace('export function','function')
head+=parts(ll,(407,407))+parts(ll.parent/'types/request-images.js',(3,95)).replace('export function','function')
core=parts(d,(233,235),(296,296),(355,357),(367,567),(633,636),(1587,1596),(1600,1644),
           (1703,2335),(2347,2349),(2352,2356),(2358,2358),(2364,2366),(2368,2368),
           (2400,2412),(2418,2420),(2424,2459))
core+=read('src/request.inc.js')+'\n};\n'
core+=parts(d,(2605,2821),(3115,3252))
# No built-in authorization, no endpoint overrides. Refuse unlisted rows and
# delete any serializer field that would expose a synthetic attachment handle.
core=replace(core,'(models ?? DEFAULT_MODELS).map','models.map')
core=replace(core,'\t\treturn [{\n\t\t\ttype: "text",\n\t\t\ttext: requestImageHandleText(block.attachment, version, access(block.attachment))\n\t\t}, fileId === void 0 ? {','\t\tif (fileId !== void 0) throw new Error("inline only");\n\t\ttry { return [{')
core=replace(core,'\t\t} : {\n\t\t\ttype: "image",\n\t\t\tsource: {\n\t\t\t\ttype: "file",\n\t\t\t\tfile_id: fileId\n\t\t\t}\n\t\t}];','\t\t}]; } finally { version.data.fill(0); }')
core=replace(core,'Buffer.from(version.data).toString("base64")','version.data.toString("base64")')
core=replace(core,'if (auxiliary === void 0) return fetch(url, init);','if (auxiliary === void 0) throw new Error("private only");')
core=replace(core,'return fetch(url, init);','return auxiliary.observer.dispatch(url, init);')
core=replace(core,'async function requestModelListing(url, headers, signal)', 'async function requestModelListing(url, headers, signal, load, decode)')
core=replace(core,'response = await fetch(url, {','response = await load(url, {')
core=replace(core,'body = JSON.parse(text);','body = decode(text);')
core=replace(core,'new TextDecoderStream()', 'new TextDecoderStream("utf-8", {fatal:true})')
core=replace(core,'new EventSourceParserStream({ onComment: activity })','new EventSourceParserStream({ onComment: activity, onError: "terminate", maxBufferSize: 131072 })')
core=replace(core,'raw = JSON.parse(frame.data);','raw = strictJSON(frame.data);')
core=replace(core,'if (isAttachmentError(error)) throw new LlmError(error.message, error.code, { cause: error });','')
core=re.sub(r'^\s*(?:companionChatUsage|dshGoRecall\.chatObserve)\(chat,.*$','',core,flags=re.M)
core=replace(core,'if (input.listing === void 0) {','if (!Array.isArray(input.listing) || !input.listing.length) throw new Error("listing required");\n\tif (false) {')
core=re.sub(r'\tif \(false\) \{\n\t\tconst resolution = resolveAdapterOptions.*?\n\t\}\n\tconst offered =', '\tconst offered =',core,flags=re.S)
core=replace(core,'[...offered, ...input.supported.filter((model) => !offeredIds.has(model.id)).map(withOverride)]','offered')
core+= '\nexport { APP_IDENTITY, DeepSeekAdapter, modelListingURL, requestModelListing, resolveListedCatalog, resolveAdapterOptions, clientIdentityHeaders, attributionHeaders, PUBLIC_BASE_URL };\n'
write('generated/deepseek.mjs',head+core)
# A directly applicable, reviewable unified patch against the APK JavaScript.
write('patches/private-engine.diff',''.join(difflib.unified_diff(read(d).splitlines(True),(head+core).splitlines(True),
        fromfile='a/generated/deepseek.mjs',tofile='b/generated/deepseek.mjs',n=3)))
write('evidence/regions.json',data(ranges))
esb=P(sys.argv[1] if len(sys.argv)>1 else 'esbuild.exe').resolve()
assert digest(esb.read_bytes())=='c7bee37877d0aa6a046e52783fa0a2cf1a9ce5579d68bb3083bda99d4bff18ef'
flags=['src/host.mjs','--bundle','--platform=node','--format=cjs','--target=node24','--tree-shaking=true',
       '--charset=utf8','--legal-comments=inline','--define:process.env.NODE_DEBUG=undefined','--minify-syntax',
       '--banner:js=/* XixiGo447 private host (revision 448), modified 2026-12-20. AGPL-3.0, see NOTICE.txt */',
       '--metafile=evidence/build-meta.json','--outfile=out/host.cjs','--log-level=warning']
env={k:os.environ[k] for k in ('SYSTEMROOT','WINDIR','SYSTEMDRIVE') if k in os.environ}
env.update(TEMP=str(root/'generated'),TMP=str(root/'generated'))
subprocess.run([str(esb),*flags],env=env,check=True)
meta=json.loads(read('evidence/build-meta.json'))
assert all(k.startswith(('src/','generated/','upstream/')) for k in meta['inputs'])
ext={x['path'] for x in meta['outputs']['out/host.cjs']['imports'] if x.get('external')}
assert ext<={'node:crypto','node:https','node:stream','node:timers/promises','node:util'},ext
bundle=read('out/host.cjs')
for x in ['node:fs','node:child_process','DeepSeekFileStore','ModelListingCache','SessionController','resolveAttachments','/files','console.','file_id:', 'function prepareImages(', 'fetch(', 'NODE_OPTIONS','x-fixture','dshGoRecall']:
    assert x not in bundle,x
licenses={}
for pkgname in pins['modules']:
    licenseText=read(modules/pkgname/'LICENSE')
    licenses.setdefault(licenseText,[]).append(pkgname+' '+pins['modules'][pkgname]['version'])
notice='XixiGo447 private host (revision 448). Modified 2026-12-20. Based on '+pins['tag']+' at '+pins['commit']+'.\nThe companion patch and host adaptation are distributed with the upstream AGPL-3.0 text. No branding or character assets included.\nThe host sources include a new JPEG validator from the local project. No legacy validation or fixture code is linked. The upstream files can be extracted with tools/prepare.py.\n\n'
for text,names in licenses.items():notice+='\n'.join(names)+'\n'+text+'\n'
write('out/NOTICE.txt',notice+read(u/'tag/LICENSE'))
info=dict(engineSHA256=digest(P('out/host.cjs').read_bytes()),noticeSHA256=digest(P('out/NOTICE.txt').read_bytes()),
          lockSHA256=digest(lock),esbuild='0.28.2 windows-x64',esbuildSHA256=digest(esb.read_bytes()),flags=flags,
          external=sorted(ext),sourceInputs=len(meta['inputs']),bytes=P('out/host.cjs').stat().st_size)
write('evidence/build.json',data(info));print(info['engineSHA256'],info['bytes'],sorted(ext))
