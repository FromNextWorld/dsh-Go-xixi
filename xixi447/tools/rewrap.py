"""Receiver-bound offline reseal. Input is the deliberately narrow CurrentUser handoff, never a phone backup."""
import os,json,base64,hashlib,uuid,sys,hmac
from pathlib import Path
from cryptography.hazmat.primitives.asymmetric import padding,rsa
from cryptography.hazmat.primitives import serialization,hashes
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
import win32crypt
PRODUCTION='5fa24887b03b5d7cd61ce8f49c71be4bfc8cdb28c3c9aa5565bbff6004a611ce'
def need(v):
    if not v:raise ValueError('refused')
def strict(pairs):
    need(len(pairs)==len(dict(pairs)))
    return dict(pairs)
def digest(b):return hashlib.sha256(b).hexdigest()
def checkid(s):
    i=uuid.UUID(s);need(i.version==4 and str(i)==s)
def reseal(blob,der,old,new,confirm,pin=PRODUCTION):
    checkid(old);checkid(new);need(old!=new)
    need(0<len(blob)<=24*1024**2 and len(der)<1024)
    pub=serialization.load_der_public_key(der)
    need(isinstance(pub,rsa.RSAPublicKey) and pub.key_size==2048 and pub.public_numbers().e==65537)
    need(pub.public_bytes(serialization.Encoding.DER,serialization.PublicFormat.SubjectPublicKeyInfo)==der)
    need(hmac.compare_digest(confirm,'RESEAL '+old+' '+new+' '+digest(der)))
    raw=win32crypt.CryptUnprotectData(blob,None,None,None,1)[1]
    src=json.loads(raw.decode('utf8'),object_pairs_hook=strict)
    need(set(src)=={'format','from','settled','pending','memory'} and src['format']=='pc-memory-handoff/1')
    need(src['from']==old and src['settled'] is True and src['pending']==[])
    body=base64.b64decode(src['memory'],validate=True)
    need(0<len(body)<=16*1024**2 and hmac.compare_digest(digest(body),pin))
    aes=os.urandom(32);iv=os.urandom(12)
    wrapped=pub.encrypt(aes,padding.OAEP(mgf=padding.MGF1(hashes.SHA1()),algorithm=hashes.SHA256(),label=None))
    header=b'XG447A\r\n'+hashlib.sha256(der).digest()+wrapped+iv
    return header+AESGCM(aes).encrypt(iv,body,header)
def main():
    if not sys.stdin.isatty():raise ValueError('requires a local person')
    source,public,target=map(Path,sys.argv[1:])
    need(target.suffix=='.xmem' and not target.exists() and source.is_file() and public.is_file())
    blob=source.read_bytes();der=public.read_bytes()
    old=input('已核无未决的原配对号 > ').strip()
    new=input('重新核准的新配对号 > ').strip()
    print('对照新应用导出的 RSA 公钥完整 SHA-256',digest(der))
    confirm=input('核对两端后键入 RESEAL、原号、新号、完整摘要，以空格相隔 > ').strip()
    envelope=reseal(blob,der,old,new,confirm)
    with target.open('xb') as f:f.write(envelope)
    print('已新建密封包。原库未改，须到新应用再次核准。')
if __name__=='__main__':
    try:main()
    except Exception:raise SystemExit('未能重封。未输出明文，不自动重试。')
