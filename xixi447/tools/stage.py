"""Prepare the arm64 release flavor. Use only prechecked runtime data, never a foreign application."""
import os,zipfile,hashlib,json,shutil,sys
from pathlib import Path as P
X=P(__file__).resolve().parents[1]
src=P(sys.argv[1]).resolve()
work=P(os.environ['XX447_OUT'])/'work'
deps=P(os.environ['XX447_DEPS'])/'official'
def sha(b):return hashlib.sha256(b).hexdigest()
def put(p,b):
    p.parent.mkdir(parents=True,exist_ok=True)
    p.write_bytes(b)
def path(n):
    if n.startswith('assets/runtime/'):return 'runtime/out/arm64-v8a/'+n
    if n=='lib/arm64-v8a/libtawcroot.so':return 'runtime/out-tawcroot/jniLibs/'+n[4:]
    if n in ['lib/arm64-v8a/lib'+x+'.so' for x in ['proot','proot-loader','talloc','android-shmem']]:return 'runtime/out/arm64-v8a/jniLibs/'+n[4:]
if len(sys.argv)>2:
    package=P(sys.argv[2])
    assert sha(package.read_bytes())==json.loads((X/'runtime.lock.json').read_bytes())['apkSHA256']
    facts={}
    with zipfile.ZipFile(package) as z:
        for n in z.namelist():
            if path(n):
                b=z.read(n)
                put(deps/path(n),b)
                facts[path(n)]=sha(b)
    assert len(facts)==10
    lock=X/'official.lock.json'
    if not lock.exists():put(lock,(json.dumps(facts,sort_keys=True,indent=2)+'\n').encode())
for rel,d in json.loads((X/'official.lock.json').read_bytes()).items():
    b=(deps/rel).read_bytes()
    assert sha(b)==d
    put(src/rel,b)
android=src/'app/android/app'
report=json.loads((work.parent/'build.json').read_bytes())
assert sha((work/'app.jar').read_bytes())==report['classes']
put(android/'libs/xixi447.jar',(work/'app.jar').read_bytes())
u=work/'XixiGo447-unsigned.apk'
assert sha(u.read_bytes())==report['unsigned_sha256']
with zipfile.ZipFile(u) as z:
    for n in z.namelist():
        if n.startswith(('assets/private/','assets/licenses/')):k=n
        elif n.startswith('lib/arm64-v8a/lib447'):k='jniLibs/'+n[4:]
        else:continue
        put(android/'src/main'/k,z.read(n))
print('Checked locked rootfs, Termux binaries, private ELF, code and licenses.')
