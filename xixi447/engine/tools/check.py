# SPDX-License-Identifier: AGPL-3.0-only
"""Rebuild and test in an empty directory from the public source list. Windows x64 only."""
from pathlib import Path as P
import hashlib, json, os, re, shutil, subprocess, sys, tempfile

if not (__debug__ and sys.flags.isolated and sys.flags.no_site and sys.dont_write_bytecode and sys.flags.utf8_mode):
    raise RuntimeError('use python -IBSX utf8 tools/check.py INPUT_DIRECTORY')
root=P(__file__).resolve().parents[1]

def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f,'sha256').hexdigest()

def read(path):
    return json.loads(path.read_bytes())

def save(path, value):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_bytes((json.dumps(value,indent=2,ensure_ascii=False)+'\n').encode())

def list_inputs():
    files={}
    for line in (root/'SOURCE.sha256').read_text('utf8').splitlines():
        match=re.fullmatch(r'([a-f0-9]{64})  ([A-Za-z0-9_./-]+)',line)
        assert match
        sha,key=match.groups()
        assert key not in files and not P(key).is_absolute() and P(key).as_posix()==key
        assert not set(P(key).parts)&{'..','generated','upstream','evidence','local-input','pending'}
        assert (root/key).resolve()==root/key
        files[key]=sha
    return files

def apply_bytes(pristine,patch):
    # Interpret every hunk, including context and removed bytes. No offset search.
    old=pristine.splitlines(True)
    lines=patch.splitlines(True)
    assert lines[:2]==[b'--- a/generated/deepseek.mjs\n',b'+++ b/generated/deepseek.mjs\n']
    n=2
    out=[]
    index=0
    hunks=0
    while n<len(lines):
        m=re.fullmatch(rb'@@ -([0-9]+)(?:,([0-9]+))? \+([0-9]+)(?:,([0-9]+))? @@\n',lines[n])
        assert m
        n+=1
        hunks+=1
        a,b,c,d=[int(x or 1) for x in m.groups()]
        start=a-1 if b else a
        assert index<=start<=len(old)
        out.extend(old[index:start])
        index=start
        first=len(out)
        assert first==(c-1 if d else c)
        while n<len(lines) and not lines[n].startswith(b'@@ '):
            line=lines[n]
            n+=1
            op,body=line[:1],line[1:]
            assert op in [b' ',b'+',b'-']
            if op!=b'+':
                assert old[index]==body
                index+=1
            if op!=b'-':
                out.append(body)
        assert index==start+b and len(out)==first+d
    assert hunks>0
    out.extend(old[index:])
    return b''.join(out),hunks

def main(inputs):
    # File names below are relative to one independent input directory.
    lf=root/'repro.lock.json'
    assert digest(lf)=='a3acec82fe83273ed4ddb441c9e55994b6bfb40bc5a7e6b6263a9219227e3a98'
    lock=read(lf)
    files=list_inputs()
    pins=read(root/'upstream.lock.json')
    py=P(sys.executable).resolve()
    tag,release,node,esbuild=(inputs/file for file in ('v211.tgz','official.release','node.exe','esbuild.exe'))
    for tool,path in [('python',py),('esbuild',esbuild),('node',node)]:
        assert digest(path)==lock['tools'][tool]['sha256'],tool
    assert sys.version_info[:3]==(3,13,14) and sys.platform=='win32'
    assert digest(tag)==pins['archiveSHA256'] and digest(release)==pins['apkSHA256']
    assert pins['commit']==lock['commit']
    assert all(files[f]==digest(root/f)==sha for f,sha in lock['inputs'].items())
    root_work=root/'generated'
    root_work.mkdir(exist_ok=True)
    assert root_work.resolve()==root_work
    # The source list deliberately omits every generated product. Their expected
    # hashes are pinned in the lock. Never copy an existing build, diff or cache.
    target=root/'evidence'/'recheck'
    assert target.resolve()==target
    with tempfile.TemporaryDirectory(prefix='clean-',dir=root_work) as tmp:
        work=P(tmp).resolve()
        assert work.parent==root_work and not list(work.iterdir())
        for name,sha in files.items():
            assert name not in lock['products'] and digest(root/name)==sha,name
            dest=work/name
            dest.parent.mkdir(parents=True,exist_ok=True)
            shutil.copyfile(root/name,dest)
            assert digest(dest)==sha
        assert all(not (work/key).exists() for key in lock['products'])
        home=work/'generated'/'empty-home'
        home.mkdir(parents=True)
        env={key:os.environ[key] for key in ('SYSTEMROOT','WINDIR','SYSTEMDRIVE')}
        env.update({key:str(home) for key in ['TEMP','TMP','HOME','USERPROFILE','APPDATA','LOCALAPPDATA']})
        env.update(NODE_DISABLE_COMPILE_CACHE='1',PATH=str(P(env['SYSTEMROOT'])/'System32'))
        def launch(*args):
            subprocess.run(args,check=True,cwd=work,env=env,timeout=300)
        launch(py,'-IBSX','utf8','tools/prepare.py',tag,release)
        launch(py,'-IBSX','utf8','tools/build.py',esbuild)
        products={file:digest(work/file) for file in lock['products']}
        assert products==lock['products']
        original=work/'upstream/modules/@deepseek-ai/dsh-llm-deepseek/lib/index.js'
        rebuilt,count=apply_bytes(original.read_bytes(),(work/'patches/private-engine.diff').read_bytes())
        assert rebuilt==(work/'generated/deepseek.mjs').read_bytes()
        meta=read(work/'evidence/build-meta.json')
        bundled=meta['outputs']['out/host.cjs']['inputs']
        assert bundled['src/single-frame.mjs']['bytesInOutput']>0
        assert not any('tests/' in k or '441/' in k for k in meta['inputs'])
        launch(node,'--no-global-search-paths','tests/replay.mjs',py)
        assert products=={file:digest(work/file) for file in products}
        assert all(digest(work/f)==sha for f,sha in files.items())
        assert all(digest(work/'upstream'/f)==sha for f,sha in pins['files'].items())
        assert all(digest(work/'generated/reference'/f)==sha for f,sha in read(work/'original.lock.json').items())
        assert not any(home.iterdir())
        report=read(work/'evidence/summary.json')
        assert report['monitor']['negativeControlRejected'] and report['monitor']['unplanned']==0
        records={}
        for key in ('build','build-meta','regions','rows','original','boundary','jpeg','interop','summary'):
            path=work/'evidence'/(key+'.json')
            records[path.name]=digest(path)
            dest=target/path.name
            dest.parent.mkdir(parents=True,exist_ok=True)
            shutil.copyfile(path,dest)
            assert digest(dest)==records[path.name]
        for f in ('out/host.cjs','out/NOTICE.txt','patches/private-engine.diff'):
            dest=target/f
            dest.parent.mkdir(parents=True,exist_ok=True)
            shutil.copyfile(work/f,dest)
            assert digest(dest)==products[f]
        result=dict(revision=448,commit=lock['commit'],sourceManifest=digest(root/'SOURCE.sha256'),
                    sourceFiles=len(files),emptyRoot=True,prebuiltInputs=0,publicPins=len(pins['files']),
                    referencePins=len(read(work/'original.lock.json')),privateHome=False,isolatedPython=True,
                    products=products,hunksApplied=count,jpegBytes=bundled['src/single-frame.mjs']['bytesInOutput'],
                    records=records)
    save(target/'verified.json',result)
    print('Verified clean rebuild. See evidence/recheck/verified.json')

if __name__=='__main__':
    if len(sys.argv)!=2:raise SystemExit('usage: python -IBSX utf8 tools/check.py INPUT_DIRECTORY')
    main(P(sys.argv[1]).resolve(strict=True))
