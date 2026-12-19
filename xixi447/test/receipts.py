import sys,os,tempfile,subprocess,json,hashlib,base64
from pathlib import Path as P
inputs=P(sys.argv[1]);out=P(sys.argv[2])
original=inputs.read_bytes();sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(original)=='09e3f89e354822a9262f0909f1ca57e32fb7fad1653dc7583ddbbc6aebaf09b5'
v=json.loads(original);cases=[];tests=[]
def compact(o):return json.dumps(o,ensure_ascii=False,separators=(',',':')).encode()
def case(name,item,ok='reject',**context):
    raw=item if isinstance(item,bytes) else compact(item)
    tests.append(dict(requestId=v['requestId'],imageHashPrefix=v['imageHashPrefix'],raw=base64.b64encode(raw).decode(),context=context))
    cases.append(dict(name=name,expect=ok,context=context,rawHex=raw.hex(),execution=False,logging=False))
for c in v['cases']:case(c['name'],c['body'],c['expect'],**c['context'])
for i,c in enumerate(v['malformed']):case('wire-'+str(i),c['raw'].encode() if 'raw' in c else bytes.fromhex(c['rawHex']))
assert len(cases)==26
a=v['cases'][0]['body'];good='valid-structure-only'
for m in ['0','01','1 2','１','100','²','12.0','+1','1】或【选2','2】\n选择：【选2']:
    case('bad-choice-'+str(len(cases)),dict(a,text=a['text'].replace('选2','选'+m)))
for t in ['\r\n','\r','\n\n','\u2028','\u2029']:case('separator-'+str(len(cases)),dict(a,text=a['text'].replace('\n',t)))
for t in ['\0','\u200d','\u0085','\u3000','\ue000','\uffff','\ufffe','\ufddf','\U0001ffff','\u00a0','\ufeff',' ']:
    case('forbidden-'+hex(ord(t)),dict(a,text=a['text'].replace('吐槽：','吐槽：'+t)))
case('unpaired-escape',compact(a).replace('这'.encode(),b'\\ud800'))
case('escaped-control',compact(a).replace('这'.encode(),b'\\u200b'))
case('duplicate-escaped',compact(a).replace(b'"v":1',b'"v":1,"\\u0076":1'))
case('nested-duplicate',compact(a).replace(b'"v":1',b'"v":{"x":1,"\\u0078":1}'))
case('bom',b'\xef\xbb\xbf'+compact(a))
for k,t in [('calls',True),('ok',1),('v',1.0),('simulated',None),('source','screen:Session'),('finish','stop ')]:
    case('wrong-'+k,dict(a,**{k:t}))
for line in [0,2]:
    for length in (0,1,40 if line==0 else 80,41 if line==0 else 81):
        parts=a['text'].split('\n');parts[line]=parts[line][:3]+'🍎'*length
        case('codepoints-'+str(line)+'-'+str(length),dict(a,text='\n'.join(parts)),good if length and length<=(40 if line==0 else 80) else 'reject')
for n in [44999,45000,45001,600000,-1,31000]:
    case('age-'+str(n),a,good if 0<=n<45000 else 'reject',ageMs=n)
for n in [999,1000,1001]:case('consent-'+str(n),a,good if n<1000 else 'reject',ageMs=n,remainingAtAcceptMs=1000)
for n in [-30001,-30000,30000,30001]:case('clock-'+str(n),a,good if abs(n)<=30000 else 'reject',issuedAtDeltaMs=n,ageMs=44999)
for k in ['sameFrame','current','authorized']:case(k,a,**{k:False})
case('midflight-revoke',a,revoked=True,ageMs=10)
case('number-in-comment',dict(a,text=a['text'].replace('这杯酒','我选1？这杯酒')),options=1)
case('zero-options',a,options=0)
case('watch',dict(a,text=a['text'].replace('选2','观望')),good,options=0)
case('max',dict(a,text=a['text'].replace('选2','选99')),good,options=99)
case('over',dict(a,text=a['text'].replace('选2','选99')),options=98)
jdk=P(os.environ['JAVA_HOME'])/'bin';jar=P(os.environ['XX447_OUT'])/'work/app.jar'
with tempfile.TemporaryDirectory(dir=jar.parent) as tmp:
    subprocess.run([jdk/'javac.exe','-J-XX:-UsePerfData','-encoding','UTF-8','-cp',jar,'-d',tmp,P(__file__).with_name('Receipt.java')],check=True)
    got=subprocess.check_output([jdk/'java.exe','-XX:-UsePerfData','-cp',tmp+os.pathsep+str(jar),'io.xixi.go447.local.Receipt'],input=b'\n'.join(map(compact,tests))+b'\n').decode().splitlines()
assert len(cases)==len(got)
for o,c in zip(got,cases):assert o==c['expect'],(c['name'],o,c['expect'])
report=dict(inputSHA256=sha(original),original=26,delta=len(cases)-26,passed=len(got),clicks=0,logs=0,realResponses=0,consumer='offline JVM only',requestId=v['requestId'],imageHashPrefix=v['imageHashPrefix'],extension=cases[26:])
out.write_bytes(compact(report)+b'\n')
print('Original',26,'delta',len(got)-26,'passed. Inert vectors',sha(out.read_bytes()))
