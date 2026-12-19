"""Random non-photographic JPEG fixtures. Raw bytes and keys never leave memory."""
import base64,hashlib,io,json,os,random,struct,time,uuid
from PIL import Image
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
def enc(b):return base64.b64encode(b).decode('ascii')
def compact(q):return json.dumps(q,ensure_ascii=False,separators=(',',':')).encode()
def digest(b):return hashlib.sha256(b).hexdigest()
def seg(tag,data):return bytes((255,tag))+struct.pack('>H',len(data)+2)+data
def exact(size):
 # Valid baseline 4:4:4 interleaved JPEG. Each 8x8 block uses DC(0), n +/-1 coefficients and EOB.
 # Vary amplitudes at runtime, never embed an image or its seed in an artifact.
 j=b'\xff\xd8'+seg(224,b'JFIF\x00\x01\x01\x00\x00\x01\x00\x01\x00\x00')
 j+=seg(219,b'\0'+bytes([24])*64)
 j+=seg(192,struct.pack('>BHHB',8,288,512,3)+bytes([1,17,0,2,17,0,3,17,0]))
 j+=seg(196,bytes([0,1]+[0]*15+[0]))+seg(196,bytes([16,1,1]+[0]*14+[0,1]))
 j+=seg(218,bytes([3,1,0,2,0,3,0,0,63,0]))
 blocks=64*36*3
 coeffs=((size-len(j)-2)*8-2*blocks)//3
 n,extra=divmod(coeffs,blocks)
 assert 0<n<62
 # DC '0', EOB '0', nonzero '10' followed by the random sign. No run of FF occurs.
 rng=random.Random(os.urandom(32))
 tokens=('100','101')
 bits=''.join('0'+''.join(tokens[rng.getrandbits(1)] for _ in range(n+(b<extra)))+'0' for b in range(blocks))
 bits+='1'*(-len(bits)%8)
 payload=int(bits,2).to_bytes(len(bits)//8,'big')
 assert b'\xff' not in payload
 data=j+payload+b'\xff\xd9'
 assert len(data)==size
 with Image.open(io.BytesIO(data)) as check:
  check.load();assert check.size==(512,288) and check.mode=='RGB'
 return data
def solid(color,size=(512,288),**opts):
 out=io.BytesIO();Image.new('RGB',size,color).save(out,'JPEG',quality=83,**opts);return out.getvalue()
def now():return time.time_ns()//1000000
QUESTION='《盛世天下 女帝篇》这张图上能看到什么？'
MAXTEXT='中'*1365+'?'
def msg(jpeg,text=QUESTION):
 return dict(v=1,requestId=str(uuid.uuid4()),issuedAt=now(),kind='screen',text=text,
  image=dict(mediaType='image/jpeg',width=512,height=288,data=enc(jpeg)))
def wrap(key,q):
 nonce=os.urandom(12)
 wire=AESGCM(key).encrypt(nonce,q if isinstance(q,bytes) else compact(q),b'xixi-screen/1|POST|/v1/screen|4148240')
 return compact(dict(v=1,nonce=enc(nonce),body=enc(wire)))
def unwrap(key,request,code,response):
 q=json.loads(request);e=json.loads(response)
 assert set(e)=={'v','nonce','body'} and e['v']==1 and e['nonce']!=q['nonce']
 aad=('xixi-screen/1|reply|'+q['nonce']+'|'+str(code)).encode()
 return json.loads(AESGCM(key).decrypt(base64.b64decode(e['nonce']),base64.b64decode(e['body']),aad))
def expected(jpeg):return '隔离图样 '+digest(jpeg)[:12]
