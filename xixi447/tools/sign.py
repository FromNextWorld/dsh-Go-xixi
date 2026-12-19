"""Local Windows release identity for io.xixi.go447 only. Never prints keytool streams."""
import hashlib,json,os,secrets,subprocess,sys,zipfile,re,tempfile
from pathlib import Path
import win32crypt,win32api,win32file,win32security,pywintypes
if not __debug__:raise RuntimeError("assertions required")
alias='xixi-go447-release'
folder=Path(os.environ['LOCALAPPDATA'])/'XixiGo447'/'release-signing-v1'
store=folder/'release.p12'
secret=folder/'release.dpapi'
pin=folder/'certificate.sha256'
jdk=Path(os.environ['JAVA_HOME'])/'bin'
tool=Path(os.environ['ANDROID_BUILD_TOOLS'])/'lib'/'apksigner.jar'
java=[jdk/'java.exe','-XX:-UsePerfData','-XX:ActiveProcessorCount=2','-Xmx512m','-jar',tool]
def run(args,private=b''):
    p=subprocess.run([str(x) for x in args],input=private,stdout=subprocess.PIPE,stderr=subprocess.PIPE,
                     creationflags=subprocess.CREATE_NO_WINDOW,timeout=150)
    if p.returncode:raise RuntimeError('Local signing tool failed. No private diagnostics recorded.')
    return p.stdout
def guard(create):
    who=win32security.GetTokenInformation(win32security.OpenProcessToken(win32api.GetCurrentProcess(),8),win32security.TokenUser)[0]
    sid=win32security.ConvertSidToStringSid(who)
    if create:
        if folder.exists():raise RuntimeError("Release directory already exists. Initialization cannot overwrite it.")
        folder.parent.mkdir(exist_ok=True)
        if folder.parent.lstat().st_file_attributes&1024:raise RuntimeError("No redirected directories")
        sa=pywintypes.SECURITY_ATTRIBUTES()
        sa.SECURITY_DESCRIPTOR=win32security.ConvertStringSecurityDescriptorToSecurityDescriptor(
            'D:P(A;OICI;FA;;;'+sid+')',1)
        win32file.CreateDirectory(str(folder),sa)
    for path in [folder.parent,folder]+([] if create else [store,secret,pin]):
        assert not path.lstat().st_file_attributes&1024
        if path==folder.parent:continue
        acl=win32security.GetFileSecurity(str(path),win32security.DACL_SECURITY_INFORMATION).GetSecurityDescriptorDacl()
        assert acl.GetAceCount()==1 and win32security.ConvertSidToStringSid(acl.GetAce(0)[2])==sid
def certificate(password):
    der=run([jdk/'keytool.exe','-J-XX:-UsePerfData','-exportcert','-alias',alias,'-storetype','PKCS12','-keystore',store],password+b'\n')
    assert der[0]==48 and len(der)>256
    return hashlib.sha256(der).hexdigest()
def create():
    guard(True)
    pw=secrets.token_hex(32).encode('ascii')
    with secret.open('xb') as f:f.write(win32crypt.CryptProtectData(pw,alias,None,None,None,1))
    assert not store.exists() and not pin.exists()
    run([jdk/'keytool.exe','-J-XX:-UsePerfData','-genkeypair','-alias',alias,'-keyalg','RSA','-keysize','3072',
         '-sigalg','SHA256withRSA','-validity','10950','-dname','CN=Xixi Go 447 Release','-storetype','PKCS12','-keystore',store],(pw+b'\n')*2)
    digest=certificate(pw)
    with pin.open('x',encoding='ascii') as f:f.write(digest)
    guard(False)
    print('Created app-specific RSA certificate',digest)
def validate(apk,expected):
    text=run([*java,'verify','--min-sdk-version','23','--verbose','--print-certs',apk]).decode('utf8','replace')
    flags={n:bool(re.search('Verified using '+n+r' scheme[^:\n]*: true',text)) for n in ('v1','v2','v3')}
    assert all(flags.values()),flags
    assert re.findall(r'Signer #\d+ certificate SHA-256 digest: ([a-f0-9]+)',text)==[expected]
    return flags
def sign(src,dst):
    guard(False)
    pw=win32crypt.CryptUnprotectData(secret.read_bytes(),None,None,None,1)[1]
    sha=certificate(pw);assert pin.read_text('ascii')==sha
    with zipfile.ZipFile(src) as z:
        assert 'assets/private/host.cjs' in z.namelist() and 'lib/arm64-v8a/lib447node.so' in z.namelist()
    toolpath=tool.parent.parent/'aapt.exe'
    badge=run([toolpath,'dump','badging',src]).decode('utf8','replace')
    assert badge.startswith("package: name='io.xixi.go447' ") and "native-code: 'arm64-v8a'" in badge
    assert 'application-debuggable' not in badge
    assert not dst.exists()
    with tempfile.TemporaryDirectory(dir=dst.parent) as td:
        first=Path(td)/'signed.apk'
        for name in [first,Path(td)/'renew.apk']:
            run([*java,'sign','--min-sdk-version','23','--ks',store,'--ks-key-alias',alias,'--ks-pass','stdin','--key-pass','stdin',
             '--v1-signing-enabled','true','--v2-signing-enabled','true','--v3-signing-enabled','true','--v4-signing-enabled','false',
             '--out',name,src],(pw+b'\n')*2)
            flags=validate(name,sha)
        first.rename(dst)
    report=dict(package='io.xixi.go447',abi='arm64-v8a',certificate_sha256=sha,verified=flags,
                second_sign_with_same_saved_identity=True,apk_sha256=hashlib.sha256(dst.read_bytes()).hexdigest(),size=dst.stat().st_size)
    dst.with_suffix('.signature.json').write_text(json.dumps(report,indent=2)+'\n',encoding='ascii')
    print(json.dumps(report))
if __name__=='__main__':
    if sys.argv[1:]==['--create-new']:create()
    elif len(sys.argv)==3:sign(Path(sys.argv[1]).resolve(),Path(sys.argv[2]).resolve())
    else:raise SystemExit('sign.py --create-new OR sign.py unsigned.apk new-name.apk')
