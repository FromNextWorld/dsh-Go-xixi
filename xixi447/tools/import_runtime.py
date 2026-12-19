"""Optional offline dependency preparation. Extract only the locked ELF binaries, data and license files."""
import sys,hashlib,json,os,zipfile,tarfile
from pathlib import Path as P
X=P(__file__).resolve().parents[1]
deps=P(os.environ['XX447_DEPS'])
facts=json.loads((X/'runtime.lock.json').read_bytes())
official=json.loads((X/'official.lock.json').read_bytes())
def sha(b):return hashlib.sha256(b).hexdigest()
def save(p,b,expected):
    if sha(b)!=expected:raise ValueError('wrong digest for '+p.name)
    if p.exists():
        if sha(p.read_bytes())!=expected:raise ValueError('refusing to replace an existing dependency')
        return
    p.parent.mkdir(parents=True,exist_ok=True)
    with p.open('xb') as f:f.write(b)
if len(sys.argv)==2:
    package=P(sys.argv[1])
    if sha(package.read_bytes())!=facts['apkSHA256']:raise ValueError('wrong public artifact')
    with zipfile.ZipFile(package) as z:
        for n,h in official.items():
            path='assets/runtime/'+n.split('/assets/runtime/')[1] if '/assets/runtime/' in n else 'lib/'+n.split('/jniLibs/')[1]
            save(deps/'official'/n,z.read(path),h)
root=deps/'official/runtime/out/arm64-v8a/assets/runtime/rootfs-arm64-v8a.tar.xz'
if sha(root.read_bytes())!=facts['rootfsSHA256']:raise ValueError('wrong base')
wanted={v['path']:(k,v['sha256']) for k,v in facts['files'].items()}
with tarfile.open(root,mode='r|xz') as tx:
    for m in tx:
        name=m.name.removeprefix('./')
        if name in wanted:
            if not m.isfile():raise ValueError('not a regular file')
            k,pin=wanted.pop(name)
            save(deps/k,tx.extractfile(m).read(),pin)
if wanted:raise ValueError('incomplete rootfs')
print('Verified and materialized isolated runtime inputs')
