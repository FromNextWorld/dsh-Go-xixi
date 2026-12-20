"""Signed artifact checks. Evidence is static DEX linkage and exact ELF/asset hashes. Does not contact a device."""
import json,hashlib,zipfile,struct,subprocess,re,sys,os
from pathlib import Path as P
if not __debug__:raise RuntimeError('checks required')
X=P(__file__).resolve().parents[1]
out=P(os.environ['XX447_OUT'])
apk=P(sys.argv[1]).resolve()
bt=P(os.environ['ANDROID_BUILD_TOOLS'])
java=P(os.environ['JAVA_HOME'])/'bin/java.exe'
def run(*args):
    return subprocess.check_output(args,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW).decode('utf8','replace')
def h(b):return hashlib.sha256(b).hexdigest()
def sh(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def text(p,s):p.write_bytes(s.replace('\r\n','\n').encode())
def verify(minSdk=None,maxSdk=None):
    argv=[java,'-XX:-UsePerfData','-Xmx768m','-jar',bt/'lib/apksigner.jar','verify','--verbose','--print-certs']
    if minSdk:argv+=['--min-sdk-version',str(minSdk)]
    if maxSdk:argv+=['--max-sdk-version',str(maxSdk)]
    return run(*argv,apk)
def dex(b):
    assert b[:4]==b'dex\n'
    def u(addr):return struct.unpack_from('<I',b,addr)[0]
    def h2(addr):return struct.unpack_from('<H',b,addr)[0]
    def var(addr):
        n=0;shift=0
        while True:
            byte=b[addr];addr+=1;n|=(byte&127)<<shift
            if byte<128:return n,addr
            shift+=7
            assert shift<=35
    def string(i):
        _,start=var(u(u(60)+4*i))
        return b[start:b.index(b'\0',start)].decode('utf8','replace')
    types=[string(u(u(68)+i*4)) for i in range(u(64))]
    def method(i):
        pos=u(92)+i*8
        return types[h2(pos)]+'->'+string(u(pos+4))
    names=set();edges=set()
    for j in range(u(96)):
        p=u(100)+32*j
        name=types[u(p)]
        names.add(name)
        if not (name.startswith('Lio/xixi/go447/') and ('/host/' not in name or 'MainActivity' in name)):continue
        a=u(p+24)
        if not a:continue
        sf,a=var(a);inf,a=var(a);dm,a=var(a);vm,a=var(a)
        for _ in range(2*(sf+inf)):_,a=var(a)
        for count in (dm,vm):
            idx=0
            for _ in range(count):
                delta,a=var(a);idx+=delta;_,a=var(a);off,a=var(a)
                if not off:continue
                src=method(idx);end=off+16+2*u(off+12)
                for at in range(off+16,end-4,2):
                    if b[at] not in (0x6e,0x6f,0x70,0x71,0x72,0x74,0x75,0x76,0x77,0x78):continue
                    i=h2(at+2)
                    if i>=u(88):continue
                    ref=method(i)
                    if ref.startswith(('Lio/xixi/go447/','Ljava/lang/ProcessBuilder;->start','Landroid/content/res/AssetManager;->open','Landroid/content/Intent;-><init>')):
                        edges.add(src+' => '+ref)
    return names,edges
def main():
    sign=json.loads(apk.with_suffix('.signature.json').read_bytes())
    assert sign['apk_sha256']==sh(apk)
    report=json.loads((out/'build.json').read_bytes())
    assert all(sh(X/n)==v for n,v in report['input'].items())
    jar=out/'work/app.jar'
    assert sh(jar)==report['classes']
    ver=verify(23);old=verify(23,23);real=verify()
    assert all(re.search('Verified using '+v+r' scheme[^\n]*: true',ver) for v in ('v1','v2','v3'))
    assert re.search('Verified using v1 scheme[^\n]*: true',old)
    for s in (real,ver,old):assert re.findall(r'Signer #\d+ certificate SHA-256 digest: ([a-f0-9]+)',s)==[sign['certificate_sha256']]
    text(apk.with_suffix('.verify.txt'),'Manifest SDK\n'+real+'\nIndependent v1\n'+old+'\nAll three\n'+ver)
    badge=run(bt/'aapt.exe','dump','badging',apk)
    man=run(bt/'aapt.exe','dump','xmltree',apk,'AndroidManifest.xml')
    assert badge.startswith("package: name='io.xixi.go447' versionCode='44702' versionName='2.1.1-xixi.2'")
    assert "sdkVersion:'26'" in badge and "targetSdkVersion:'28'" in badge and "application-debuggable" not in badge
    assert re.findall(r"native-code: ([^\r\n]+)",badge)==["'arm64-v8a'"]
    assert 'io.github.ccch1mneyyy.dsh_app' not in man and 'io.xixi.direct362' not in man
    assert 'io.xixi.go447.host.MainActivity' in man and 'xixigo447' in man and 'io.xixi.go447.host.LauncherMist' in man
    providers=re.findall(r'android:authorities[^=]*="([^"]+)"',man)
    assert len(providers)>=3 and all(x.startswith('io.xixi.go447.') for x in providers)
    for unit in ['MainActivity','TextService','local.DailyActivity','local.AccountActivity','local.MemoryActivity','local.ScreenActivity']:
        sections=[m for m in re.split(r'\r?\n\s*E: ',man) if '"io.xixi.go447.'+unit+'"' in m]
        assert len(sections)==1 and ':xixi' in sections[0] and re.search(r'android:exported[^\n]*0x0\b',sections[0]),unit
    text(apk.with_suffix('.badging.txt'),badge)
    text(apk.with_suffix('.manifest.txt'),man)
    classes=set();edges=set();hashes={};sonames=[];entries=[]
    with zipfile.ZipFile(apk) as z:
        entries=z.namelist()
        assert len(entries)==len(set(entries))
        assert not [s for s in entries if re.search(r'(^|/)(?:pets|brand|star|whale|whale_island|pet_src|tests|\.git)/|whale-girl\.zip|(?:offline|mock|trace)\.cjs$|screen440-reply-verifier|(?:\.xmem|\.dpapi|\.p12|\.jks|\.keystore|\.spki|\.apk|\.env|\.log)$',s,re.I)],'unexpected assets'
        assert {k[15:] for k in entries if k.startswith('assets/private/')}==set(report['private'])
        for n in entries:
            if n.startswith('lib/'):
                with z.open(n) as f:header=f.read(20)
                assert n.startswith('lib/arm64-v8a/') and header[:6]==b'\x7fELF\x02\x01' and header[18:20]==b'\xb7\x00',n
                sonames.append(n.split('/')[-1])
                if n.endswith('/libapp.so'):assert b'openXixi447' in z.read(n)
            if re.fullmatch(r'classes\d*\.dex',n):
                b=z.read(n)
                group,calls=dex(b);classes.update(group);edges.update(calls)
                hashes[n]=h(b)
                assert not any(t in b for t in [b'XIXI_CASE',b'ScreenLab;',b'Migration447;',b'io/xixi/go447/Direct211;'])
            elif n.startswith(('lib/','assets/private/','assets/runtime/','assets/licenses/')):
                with z.open(n) as f:hashes[n]=hashlib.file_digest(f,'sha256').hexdigest()
        assert 'libflutter.so' in sonames and 'libapp.so' in sonames and 'lib447node.so' in sonames
        assert all(hashes['assets/private/'+k]==v for k,v in report['private'].items())
        assert hashes['assets/licenses/engine.txt']==sh(X/'engine/out/NOTICE.txt')
        assert hashes['assets/licenses/argon.txt']==sh(X/'argon/NOTICE.txt')
        for n,info in json.loads((X/'runtime.lock.json').read_bytes())['files'].items():
            if n.endswith('.so'):assert hashes['lib/arm64-v8a/'+n]==info['sha256'],n
        for n,v in json.loads((X/'official.lock.json').read_bytes()).items():
            name='assets/runtime/'+n.split('/assets/runtime/')[1] if '/assets/runtime/' in n else 'lib/'+n.split('/jniLibs/')[1]
            assert hashes[name]==v,name
    with zipfile.ZipFile(jar) as j:expected={'L'+n[:-6]+';' for n in j.namelist() if n.endswith('.class')}
    missing=expected-classes
    assert not missing,sorted(missing)[:5]
    listed=[x for x in sorted(edges) if any(k in x for k in ['Account;->start','ProcessBuilder;->start','AssetManager;->open','PrivatePipe;-><init>','ScreenSession;-><init>','ScreenActivity;->open','AppRuntime;->','MainActivity;->openXixi','ScreenGo;->','host/MainActivity;','Creation;->decide','Argon;->'])]
    for fragment in ['ProcessBuilder;->start','AssetManager;->open','PrivatePipe;-><init>','ScreenSession;-><init>','ScreenActivity;->open','Argon;->','AppRuntime;->launch']:
        assert any(fragment in s for s in listed),fragment
    result=dict(**sign,targetSdk=28,minSdk=26,version='2.1.1-xixi.2+44702',staticOnly=True,providers=providers,abiFiles=sonames,selectedEntries=hashes,jar=sh(jar),jarClasses=len(expected),missingClasses=len(missing),dexClasses=len(classes),selectedDexReferences=listed,dartChannelLiteral=True,assetsChecked=len(entries))
    text(apk.with_suffix('.audit.json'),json.dumps(result,sort_keys=True,indent=2)+'\n')
    print('Final static checks',len(sonames),'arm64 ELFs,',len(classes),'DEX classes,',len(expected),'custom classes,',len(providers),'authorities.')
if __name__=='__main__':main()
