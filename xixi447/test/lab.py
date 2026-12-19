"""A signed-APK JS process plus JVM and loopback adapters. No accounts, phones, model or OS click APIs."""
import os,sys,subprocess,hashlib,zipfile,shutil,json,re,time,threading,socket,http.client,concurrent.futures,tempfile
from pathlib import Path as P
here=P(__file__).resolve().parent
sys.path.insert(0,str(here))
from fixtures import *
X=here.parent
out=P(os.environ['XX447_OUT'])
work=out/'work'
jdk=P(os.environ['JAVA_HOME'])/'bin'
jar=work/'app.jar'
node=shutil.which('node')
def h(p):return digest(p.read_bytes())
def prepare(apk,lab,tests=('ScreenLab',)):
    info=json.loads((out/'build.json').read_bytes())
    assert all(h(X/n)==sha for n,sha in info['input'].items())
    assert h(jar)==info['classes']
    signature=json.loads(apk.with_suffix('.signature.json').read_bytes())
    assert h(apk)==signature['apk_sha256'] and all(signature['verified'].values())
    script=lab/'host.cjs'
    with zipfile.ZipFile(apk) as z:
        b=z.read('assets/private/host.cjs')
        assert digest(b)==info['private']['host.cjs']==h(X/'engine/out/host.cjs')
        for n in ['offline.cjs','mock.cjs','ScreenLab','trace.cjs']:
            assert not any(n in i for i in z.namelist())
        script.write_bytes(b)
    subprocess.run([jdk/'javac.exe','-J-XX:-UsePerfData','-encoding','UTF-8','-cp',str(jar)+os.pathsep+os.environ['ANDROID_JAR'],'-d',lab,*[here/(c+'.java') for c in tests]],check=True)
    java=[jdk/'java.exe','-XX:-UsePerfData','-XX:ActiveProcessorCount=2','-Xmx164m','-Dfile.encoding=UTF-8','-cp',str(lab)+os.pathsep+str(jar)]
    launcher=[node,'--permission','--allow-fs-read=*','--require',here/'trace.cjs','--require',X/'engine/tests/offline.cjs',script]
    return java,launcher,dict(apk=h(apk),classes=h(jar),host=h(script),preload=h(X/'engine/tests/offline.cjs'),mock=h(X/'engine/tests/mock.cjs'))
def environment(mode):
    return dict({k:v for k,v in os.environ.items() if k.upper() in ('TEMP','TMP','WINDIR','SYSTEMROOT','COMSPEC','SYSTEMDRIVE')},XIXI_CASE=mode)
class Lab:
    def __init__(self,mode='ok',wait=45000,ready=True):
        self.p=subprocess.Popen([*java,'io.xixi.go447.local.ScreenLab',str(wait),*child],stdout=-1,stdin=-1,stderr=-1,cwd=lab,env=environment(mode),creationflags=subprocess.CREATE_NO_WINDOW)
        self.trace=[]
        def drain():
            for line in self.p.stderr:
                if re.fullmatch(rb'447 [A-Za-z]+ [0-9]+ [0-9]+\s*',line):self.trace.append(line.decode().strip().split()[1:])
                elif line.startswith(b'WARNING:'):continue
                else:self.trace.append(['unexpected'])
        self.reader=threading.Thread(target=drain,daemon=True);self.reader.start()
        status=self.p.stdout.readline().strip().split()
        if not (len(status)==2 and status[0]==(b'READY' if ready else b'NOTREADY')):
            self.p.kill()
            raise AssertionError((mode,'startup',self.trace,status[1:] if status and status[0]==b'NOTREADY' else []))
        self.key=bytes.fromhex(status[1].decode()) if ready else None
    def send(self,cmd):
        self.p.stdin.write(cmd.encode()+b'\n');self.p.stdin.flush()
    def stop(self,name,posts=None,gets=None):
        self.send('stop')
        done=self.p.stdout.readline().strip()
        assert self.p.wait(timeout=6)==0 and done==b'DONE 0 false',(name,done[:30])
        self.reader.join(2)
        count=lambda op:sum(r[0]==op for r in self.trace)
        assert count('forbidden')==count('unexpected')==0 and count('POST')<=1,(name,self.trace)
        if posts is not None:assert count('POST')==posts,(name,self.trace)
        if gets is not None:assert count('GET')==gets,(name,self.trace)
        cases[name]=self.trace
        self.key=None
    def req(self,raw,path='/v1/screen',headers=None,method='POST'):
        conn=http.client.HTTPConnection('127.0.0.1',47440,timeout=8)
        try:
            conn.request(method,path,raw,dict({'Content-Type':'application/json'},**(headers or {})))
            resp=conn.getresponse();return resp.status,resp.read()
        except (OSError,http.client.HTTPException):return 0,b''
        finally:conn.close()
    def wait_post(self):
        for _ in range(160):
            if any(row[0]=='POST' for row in self.trace):return
            time.sleep(.025)
        raise AssertionError(self.trace)
def run():
    img=solid((3,52,88))
    # Unmodified public211 transport refuses the new source. Change only the fixture literal in a disposable copy.
    protocol=(here/'baseline/screen.mjs').read_bytes()
    assert protocol.count(b"response.source==='screen:session'")==1
    for rename,outcome in [(False,b'REJECT'),(True,b'FIXTURE')]:
        with tempfile.TemporaryDirectory(dir=work) as temp:
            dst=P(temp)
            (dst/'peer.mjs').write_bytes((here/'peer.mjs').read_bytes())
            (dst/'peer-protocol.mjs').write_bytes(protocol.replace(b"response.source==='screen:session'",b"response.source==='screen:fixture'") if rename else protocol)
            s=Lab()
            client=subprocess.run([node,dst/'peer.mjs'],cwd=temp,env=environment("ok"),input=s.key+img,capture_output=True,timeout=12)
            s.stop('protocol-source-update' if rename else 'original-client-refusal',1,3)
            assert client.returncode==0 and client.stdout==outcome and not client.stderr
    old=None
    for size in [len(img),40960]:
        s=Lab()
        j=img if size==len(img) else exact(size)
        q=msg(j);raw=wrap(s.key,q)
        if old:
            assert s.req(old)[0]==401
        else:
            for opts in [dict(path='/v1/other'),dict(method='GET'),dict(headers={'Host':'localhost:47440'}),dict(headers={'Origin':'null'})]:
                assert s.req(raw,**opts)[0]==400
            assert s.req(wrap(os.urandom(16),q))[0]==401
            bad=json.loads(raw);buf=bytearray(base64.b64decode(bad['body']));buf[-1]^=1;bad['body']=enc(buf)
            assert s.req(compact(bad))[0]==401
            assert s.req(raw.replace(b'{"v":1',b'{"v":1,"v":1'))[0]==401
        code,a=s.req(raw);assert code==200,(code,s.trace)
        b=unwrap(s.key,raw,code,a)
        assert b==dict(v=1,requestId=q['requestId'],ok=True,source='screen:fixture',simulated=True,calls=1,finish='stop',text=expected(j))
        for other,c in [(wrap(s.key,q),code),(raw,201)]:
            try:unwrap(s.key,other,c,a)
            except Exception:continue
            raise AssertionError('incorrect AAD')
        old=raw
        s.stop('fixture-'+str(size),1,3)
        assert ['POST',str(size),'1'] in s.trace
    for name,code in [('stale',408),('future',408),('missing-time',400),('precision',400),('duplicate',400),('extra',400),('extra-image',422),('progressive',422),('oversized',413),('dimensions',422),('short',422)]:
        s=Lab()
        q=msg(img)
        if name=='stale':q['issuedAt']-=31000
        if name=='future':q['issuedAt']+=31000
        if name=='missing-time':del q['issuedAt']
        if name=='precision':q['issuedAt']+=.1
        if name=='duplicate':q=compact(q).replace(b'"width":512',b'"width":512,"\\u0077idth":512')
        if name=='extra':q['files']=[]
        if name=='extra-image':q['image']['name']='anything'
        if name=='progressive':q=msg(solid((9,4,1),progressive=True))
        if name=='oversized':q=msg(exact(40961))
        if name=='dimensions':q=msg(solid((1,2,3),(511,288)))
        if name=='short':q=msg(img[:-1])
        raw=wrap(s.key,q);r,data=s.req(raw)
        assert r==code and unwrap(s.key,raw,r,data)['ok'] is False,(name,r,s.trace)
        s.stop(name,0,1)
    for mode in ['textOnly','unavailable','unknown']:
        Lab(mode,ready=False).stop(mode,0,1)
    for mode in ['stale2','stale3','http503','wrongModel','fixtureInFormal','slow']:
        s=Lab(mode,900 if mode=='slow' else 45000);raw=wrap(s.key,msg(img));code,a=s.req(raw)
        assert code==(504 if mode=='slow' else 502) and not unwrap(s.key,raw,code,a)['ok'],(mode,code,s.trace)
        s.stop(mode,0 if mode.startswith('stale') else 1,2 if mode=='stale2' else 3)
    for cmd in ['revoke','rotate','expire']:
        s=Lab('slow');raw=wrap(s.key,msg(img))
        with concurrent.futures.ThreadPoolExecutor(1) as pool:
            first=pool.submit(s.req,raw);s.wait_post()
            repeat,b=s.req(raw);assert repeat==409 and unwrap(s.key,raw,repeat,b)['error']=='SPENT'
            s.send(cmd);assert first.result()[0]==0
        s.stop(cmd,1,3)
    assert {p for p in lab.iterdir() if p.is_file()}=={lab/'host.cjs'}
if __name__=='__main__':
    cases={}
    with tempfile.TemporaryDirectory(dir=work) as t:
        lab=P(t)
        java,child,ids=prepare(P(sys.argv[1]),lab)
        run()
    record=dict(**ids,synthetic=True,actualModel=False,device=False,simulated=True,profile='JVM and signed JS with no-network preloader',loopback='127.0.0.1:47440',javaWriteViolations=0,nodeFileWritesAllowed=False,filesUploads=0,imageSessionsSaved=0,clicks=0,cases=cases)
    P(sys.argv[2]).write_bytes((json.dumps(record,indent=2)+'\n').encode())
    print('Loopback cases',len(cases),'signed host',ids['host'])
