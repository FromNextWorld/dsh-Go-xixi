"""Offline Android 34 build. No network, updater, account, credential or device access."""
import os,json,re,zipfile,hashlib,sys,subprocess,struct
from pathlib import Path as P
if not __debug__:raise RuntimeError('assertions required')
X=P(__file__).resolve().parents[1];os.chdir(X)
S=X/'src'
out=P(os.environ['XX447_OUT']).resolve()
deps=P(os.environ['XX447_DEPS']).resolve()
work=out/'work';work.mkdir(parents=True,exist_ok=True)
os.environ.update(TEMP=str(work),TMP=str(work))
J=P(os.environ['JAVA_HOME'])/'bin';T=P(os.environ['ANDROID_BUILD_TOOLS']);A=P(os.environ['ANDROID_JAR'])
java=[J/'java.exe','-XX:-UsePerfData','-XX:ActiveProcessorCount=2','-Dfile.encoding=UTF-8','-Xmx512m','-Djava.io.tmpdir='+str(work)]
javac=[J/'javac.exe','-J-XX:-UsePerfData','-J-XX:ActiveProcessorCount=2','-J-Dfile.encoding=UTF-8','-encoding','UTF-8','-g:none']
def sha(data):return hashlib.sha256(data).hexdigest()
def h(path):return sha(path.read_bytes())
def run(*args,cwd=work):
    proc=subprocess.run([str(a) for a in args],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=160,cwd=cwd,creationflags=subprocess.CREATE_NO_WINDOW|subprocess.BELOW_NORMAL_PRIORITY_CLASS)
    if proc.returncode:raise RuntimeError(proc.stdout.decode('utf-8','replace')[-2000:])
    return proc.stdout.decode('utf-8','replace').replace('\r\n','\n')
def put(z,name,raw,deflate=True):
    info=zipfile.ZipInfo(name,(2000,1,1,0,0,0));info.create_system=0
    z.writestr(info,raw,compress_type=zipfile.ZIP_DEFLATED if deflate else zipfile.ZIP_STORED,compresslevel=5)
def generate():
    facts=json.loads(P('runtime.lock.json').read_bytes())
    for f,meta in facts['files'].items():assert h(deps/f)==meta['sha256'],f
    for f,checksum in facts['upstream'].items():assert h(P('upstream')/f)==checksum,f
    assets={'host.cjs':P('engine/out/host.cjs'),'boot.mjs':P('boot.mjs'),'dns.mjs':P('upstream/dns.mjs')}
    assets['argon.cjs']=P('argon/argon.cjs')
    data={n:h(p) for n,p in assets.items()}
    pins=json.loads(P('bridge.lock.json').read_bytes())
    extra=json.loads(P('argon/argon.lock.json').read_bytes());assert set(extra)=={'argon.cjs'} and 'argon.cjs' not in pins
    pins.update(extra);assert data==pins
    (work/'RuntimeLock.java').write_bytes(('package io.xixi.go447.local;\nfinal class RuntimeLock {'+''.join(f'static final String {n.split(".")[0].upper()}="{v}";' for n,v in data.items())+'}\n').encode())
    target=os.environ.get('XX447_CREATOR','')
    assert re.fullmatch(r'[-.\w]{0,80}',target)
    (work/'CreateDestination.java').write_bytes(('package io.xixi.go447;\nfinal class CreateDestination {static final String ID="'+target+'";}\n').encode())
    return facts,assets
def dependencies():
    m={};abi=set()
    for f in sorted(deps.glob('*.so')):
        b=f.read_bytes()
        assert b[:6]==b'\x7fELF\x02\x01' and struct.unpack_from('<H',b,18)[0]==183
        sections=[struct.unpack_from('<IIQQQQIIQQ',b,i*64+struct.unpack_from('<Q',b,40)[0]) for i in range(struct.unpack_from('<H',b,60)[0])]
        dy=next(z for z in sections if z[1]==6)
        sp=sections[dy[6]][4]
        symbols=[(k,b[sp+j:sp+j+128].split(b'\0')[0].decode()) for k,j in struct.iter_unpack('<QQ',b[dy[4]:dy[4]+dy[5]]) if k in (1,14)]
        m[f.name]=[v for k,v in symbols if k==1]
        abi.update(v for k,v in symbols if k==14)
    assert not set(sum(m.values(),[]))-abi
    return m
def build():
    facts,assets=generate()
    name='XixiGo447-unsigned.apk'; raw=work/'raw.apk';base=work/'base.apk'
    directory=work/('classes-'+os.urandom(8).hex());directory.mkdir()
    sources=sorted(S.rglob('*.java'))
    run(*javac,'-source','8','-target','8','-bootclasspath',str(A)+';'+str(T/'core-lambda-stubs.jar'),'-d',directory,work/'RuntimeLock.java',work/'CreateDestination.java',*sources)
    jar=work/'app.jar'
    with zipfile.ZipFile(jar,'w') as z:
        for f in sorted(directory.rglob('*.class')):put(z,f.relative_to(directory).as_posix(),f.read_bytes())
    run(*java,'-cp',T/'lib/d8.jar','com.android.tools.r8.D8','--min-api','26','--lib',A,'--output',work,jar)
    dex=(work/'classes.dex').read_bytes()
    required=[b'PrivatePipe',b'ScreenGate',b'AccountActivity',b'DailyDrive',b'io/xixi/go447/MainActivity',h(assets['host.cjs']).encode()]
    assert all(k in dex for k in required)
    assert all(k not in dex for k in [b'SoloAndroid',b'Direct211',b'Phone211',b'io.xixi.direct362',b'io.github.ccch1mneyyy',b'XIXI_CASE',b'offline.cjs'])
    run(T/'aapt.exe','package','-f','-M',S/'android/AndroidManifest.xml','-S',S/'android/res','-I',A,'-F',base)
    libs=dependencies()
    assert sorted(libs)==sorted(n for n in facts['files'] if n.endswith('.so'))
    with zipfile.ZipFile(base) as original,zipfile.ZipFile(raw,'w') as apk:
        for f in sorted(original.namelist()):put(apk,f,original.read(f),f!='resources.arsc')
        put(apk,'classes.dex',dex)
        for n,path in assets.items():put(apk,'assets/private/'+n,path.read_bytes())
        for n in libs:put(apk,'lib/arm64-v8a/'+n,(deps/n).read_bytes())
        notices=['希希随行 · modified dsh-Go v2.1.1\nGNU AGPL v3 · see accompanying source, CHANGELOG and dependency licenses.\n']
        for n,p in [('AGPL.txt',P('upstream/LICENSE')),('engine.txt',P('engine/out/NOTICE.txt')),('argon.txt',P('argon/NOTICE.txt')),('asset-terms.txt',P('upstream/ASSETS.md'))]+[(f,deps/f) for f in facts['files'] if not f.endswith('.so')]:
            notices.append(n)
            put(apk,'assets/licenses/'+n,p.read_bytes())
        put(apk,'assets/licenses/NOTICE.txt',('\n'.join(notices)+'\n\n'+P('upstream/LICENSE').read_text(encoding='utf8')).encode())
    dest=work/name
    run(T/'zipalign.exe','-f','-p','4',raw,dest)
    run(T/'zipalign.exe','-c','-p','4',dest)
    badge=run(T/'aapt.exe','dump','badging',dest)
    assert "name='io.xixi.go447' versionCode='44702'" in badge and re.findall("native-code: (.*)",badge)==["'arm64-v8a'"]
    assert 'application-debuggable' not in badge
    manifest=run(T/'aapt.exe','dump','xmltree',dest,'AndroidManifest.xml')
    assert 'io.xixi.go447' in manifest and 'direct362' not in manifest and 'io.github.ccch1mneyyy' not in manifest
    assert manifest.count('E: activity (')==5 and manifest.count('E: service (')==1 and 'E: receiver ' not in manifest and 'E: provider ' not in manifest
    with zipfile.ZipFile(dest) as apk:
        assert set(n for n in apk.namelist() if n.startswith('assets/private/'))=={'assets/private/'+n for n in assets}
        assert not any(re.search(r'(?i)star/|beta/|brand/|flutter|whale|plugin/|test/|\.p12|\.jks|\.png|\.webp|\.jpg|\.jpeg',n) for n in apk.namelist())
        assert all(sha(apk.read('assets/private/'+n))==h(p) for n,p in assets.items())
        assert all(sha(apk.read('lib/arm64-v8a/'+n))==facts['files'][n]['sha256'] for n in libs)
        inventory=sorted(apk.namelist())
    report=dict(package='io.xixi.go447',versionCode=44702,abi='arm64-v8a',unsigned_sha256=h(dest),dex=sha(dex),classes=h(jar),upstream=facts['commit'],elf=libs,entries=inventory,private={n:h(p) for n,p in assets.items()},permissions=re.findall("uses-permission: name='([^']+)'",badge),input={p.relative_to(X).as_posix():h(p) for p in sorted(S.rglob('*')) if p.is_file()},tools={p.name:h(p) for p in [T/'aapt.exe',T/'zipalign.exe',J/'javac.exe',J/'java.exe',A,T/'lib/d8.jar',T/'lib/apksigner.jar',T/'core-lambda-stubs.jar']},device=False,model=False,realAccount=False)
    for n,v in [('build.json',json.dumps(report,indent=2,sort_keys=True)+'\n'),('badging.txt',badge),('manifest.txt',manifest)]: (out/n).write_bytes(v.encode())
    print('Built',name,report['unsigned_sha256'],len(sources),'Java sources',len(libs),'ELFs')
if __name__=='__main__':build()
