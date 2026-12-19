"""Recreate public build inputs offline. Supply the published tag archive and original arm64 APK."""
from pathlib import Path as P
import hashlib,json,sys,tarfile,zipfile,lzma
if not __debug__:raise RuntimeError('assertions required')
root=P(__file__).resolve().parents[1]
up=root/'upstream'
ref=root/'generated'/'reference'
def sha(data):return hashlib.sha256(data).hexdigest()
def verified(path,expect):
    with path.open('rb') as stream:assert hashlib.file_digest(stream,'sha256').hexdigest()==expect
    return path
def put(folder,rel,content,expect):
    path=(folder/rel).resolve()
    assert path.is_relative_to(root.resolve()) and path.is_relative_to(folder.resolve())
    assert sha(content)==expect,rel
    if path.exists():assert path.read_bytes()==content,rel
    else:
        path.parent.mkdir(parents=True,exist_ok=True)
        with path.open('xb') as out:out.write(content)
pins=json.loads(verified(root/'upstream.lock.json','e52e14d85c6fc71c85339083896dc9fd6d9f71b265db3651834886f305479cc8').read_bytes())
orig=json.loads(verified(root/'original.lock.json','309cfa63c4a64b4730a83a3773b6cb678f6f71dd38cdf8e0a0d570ebcd6c01e6').read_bytes())
tag=verified(P(sys.argv[1]),pins['archiveSHA256'])
apk=verified(P(sys.argv[2]),pins['apkSHA256'])
todo={k:v for k,v in pins['files'].items() if k.startswith('tag/')}
with tarfile.open(tag,'r|gz',bufsize=1048576) as arc:
    assert arc.pax_headers.get('comment')==pins['commit']
    for m in arc:
        key='tag/'+m.name.partition('/')[2]
        if key in todo and m.isfile():
            put(up,key,arc.extractfile(m).read(),todo.pop(key))
            if not todo:break
assert not todo
prefix=pins['modulesPath']
todo={prefix+k[8:]:k for k in pins['files'] if k.startswith('modules/')}
with zipfile.ZipFile(apk) as z:
    path='assets/runtime/rootfs-arm64-v8a.tar.xz'
    put(up,'runtime-manifest.json',z.read('assets/runtime/manifest.json'),pins['files']['runtime-manifest.json'])
    with z.open(path) as raw:assert hashlib.file_digest(raw,'sha256').hexdigest()==pins['apkRootFS']
    with z.open(path) as raw,lzma.LZMAFile(raw) as fs,tarfile.open(fileobj=fs,mode='r|',bufsize=1048576) as arc:
        for m in arc:
            if not m.isfile() or (m.name not in todo and m.name not in orig):continue
            b=arc.extractfile(m).read()
            if m.name in todo:
                key=todo.pop(m.name)
                put(up,key,b,pins['files'][key])
            if m.name in orig:put(ref,m.name,b,orig.pop(m.name))
            if not todo and not orig:break
assert not todo and not orig
print('Verified tag commit, APK, rootfs, selected modules and 84 reference files.')
