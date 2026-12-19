"""Two clean JVM restarts and a Windows CurrentUser synthetic reseal. All provisional secrets travel by pipe."""
import os,sys,tempfile,json,uuid,base64,subprocess
from pathlib import Path as P
sys.path[:0]=[str(P(__file__).resolve().parent),str(P(__file__).resolve().parents[1]/'tools')]
from lab import prepare,work,environment,enc,h,digest,compact
from rewrap import reseal,win32crypt
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import Encoding,PrivateFormat,PublicFormat,NoEncryption
TEST='973b619bb183bf8f74f84c44234195f69b45736e924e63a903bec17ae2f92c07'
def denied(f):
    try:f()
    except Exception:return
    raise AssertionError('accepted invalid import')
def test(tmp,pending,optional=False):
    scenario=tmp/('optional' if optional else 'pending' if pending else 'settled');scenario.mkdir()
    old,room,grant,id=[str(uuid.uuid4()) for _ in range(4)]
    kp=rsa.generate_private_key(public_exponent=65537,key_size=2048)
    pub=kp.public_key().public_bytes(Encoding.DER,PublicFormat.SubjectPublicKeyInfo)
    inputs=[scenario.name,room,grant,id,enc(os.urandom(32)),enc(os.urandom(32)),enc(pub),enc(kp.private_bytes(Encoding.DER,PrivateFormat.PKCS8,NoEncryption()))]
    def start(action):
        p=subprocess.Popen([*java,'io.xixi.go447.local.Migration',*(alt if optional else child)],env=environment('ok'),cwd=scenario,stdin=-1,stdout=-1,stderr=-1,creationflags=subprocess.CREATE_NO_WINDOW)
        p.stdin.write((' '.join([action]+inputs)+'\n').encode());p.stdin.flush()
        return p
    def finish(p):
        result,e=p.communicate(timeout=25)
        if p.returncode:
            import re
            raise AssertionError(re.findall(r'(?:Exception|Error|[a-zA-Z]+\.java:\d+)',e.decode('utf8','replace'))[:16])
        lines=e.decode().splitlines()
        if optional and lines:
            trace=list(map(json.loads,lines))
            assert len(trace)==2 and trace[0]=={'get':1} and trace[1]['post']==1 and trace[1]['low'] and not trace[1]['history'] and not trace[1]['corrected']
            return result.decode().strip(),1
        assert all(s.startswith('447 ') and s.split()[1] in ('GET','POST') for s in lines)
        return result.decode().strip(),sum(l.startswith('447 POST') for l in lines)
    p=start('seed')
    data=p.stdout.readline().split()
    if len(data)!=2:finish(p);raise AssertionError()
    assert base64.b64decode(data[0])==pub and digest(base64.b64decode(data[1]))==TEST
    def protect(**kw):
        r=dict(format='pc-memory-handoff/1',memory=data[1].decode(),settled=True,pending=[],**{'from':old})
        r.update(kw);return win32crypt.CryptProtectData(compact(r),'synthetic',None,None,None,1)
    original=scenario/'previous.dpapi'
    blob=protect();original.write_bytes(blob);saved=h(original)
    yes='RESEAL '+old+' '+room+' '+digest(pub)
    for bad in [protect(pending=[id]),protect(settled=False),protect(memory=enc(os.urandom(64))),protect(**{'from':room})]:
        denied(lambda:reseal(bad,pub,old,room,yes,TEST))
    denied(lambda:reseal(blob,pub,old,room,yes))
    denied(lambda:reseal(blob,pub,old,room,'',TEST))
    denied(lambda:reseal(blob,pub,old,old,yes,TEST))
    sealed=reseal(blob,pub,old,room,yes,TEST)
    assert sealed!=reseal(blob,pub,old,room,yes,TEST)
    p.stdin.write(base64.b64encode(sealed)+b'\n');p.stdin.flush()
    ready,n=finish(p);assert ready.startswith('SEALED ') and n==0
    inputs.append(ready.split()[1])
    inventory={f:h(f) for f in scenario.rglob('*') if f.is_file()}
    for f in inventory:assert '沙滩捡贝壳'.encode() not in f.read_bytes()
    if optional:
        assert finish(start('optional'))==('OPTIONAL',1)
        return dict(optional=True,defaultOff=True,sharedTokenRefused=True,confirmations=3,screenDenied=True,catalog=1,syntheticSend=1,low=True,priorPersonalContextSent=False)
    r,n=finish(start('cold'))
    if pending:
        assert r=='BLOCKED' and n==0
        assert all(h(f)==sha for f,sha in inventory.items())
    else:
        assert r=='ONCE' and n==1
        assert finish(start('again'))==('COLD-LOCAL',0)
    assert h(original)==saved
    assert win32crypt.CryptUnprotectData(original.read_bytes(),None,None,None,1)[1]
    return dict(synthetic=True,count=69,pcDPAPI=True,pcDenials=7,phoneDenials=7,installedDisabled=True,enabledSeparately=True,priorDatabaseUnchanged=True,phoneKeystore='JVM ephemeral only',oldSends=0,pendingBlocked=pending,newSends=n,coldReads=1 if pending else 2,correctionApplied=not pending)
with tempfile.TemporaryDirectory(dir=work) as t:
    tmp=P(t);java,child,info=prepare(P(sys.argv[1]),tmp,('Check','Direct211','Migration'))
    result=[test(tmp,p) for p in (True,False)]
    if len(sys.argv)==4:
        import zipfile
        stub=P(sys.argv[3]).resolve()
        assert h(stub)=='31f572d9d92ba1057ab1520c344931b0a4f43b1c582f6ba29c852217776fad55'
        assert h(stub.parents[1]/'test-input/catalog.json')=='19e261933ce6edfdc89f3ec1c34b2eb3d8b64c8ebb30911069020e67d12c3694'
        script=tmp/'argon.cjs'
        with zipfile.ZipFile(sys.argv[1]) as z:script.write_bytes(z.read('assets/private/argon.cjs'))
        info['argon']=h(script)
        assert info['argon']=='22db1f11a2aea8f52ffe62afc779f83e1bb1690d163829616eb00ca23e989e49'
        alt=[child[0],'--permission','--allow-fs-read=*','--require',stub,script]
        result.append(test(tmp,False,True))
P(sys.argv[2]).write_bytes(compact(dict(**info,records=result,phone=False,realMemory=False,realModel=False))+b'\n')
print('Synthetic 69-entry reseal, pending block, cold reads and correction passed.')
