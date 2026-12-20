"""Windows source build of the customized upstream Flutter target in a disposable source copy."""
from pathlib import Path as P
import subprocess,os,sys,hashlib,shutil,base64,json,zipfile
X=P(__file__).resolve().parents[1];root=X.parent;app=root/'app';android=app/'android'
dist=P(os.environ['XX447_OUT']).resolve()
tc=P(os.environ['XX447_SDK']).resolve()
if not __debug__:raise RuntimeError('checks required')
if not (app/'lib/main.dart').is_file():raise RuntimeError('use the clean source layout')
assert not (android/'key.properties').exists()
work=dist/'work';work.mkdir(parents=True,exist_ok=True)
def run(*args,cwd=root):
    subprocess.run([str(a) for a in args],cwd=cwd,check=True)
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def utf8(p,text):p.write_bytes(text.encode('utf8'))
def main():
    jdk=P(os.environ['JAVA_HOME'])
    f=tc/'flutter';sdk=tc/'sdk'
    home=tc/'home'
    gradle=tc/'gradle-9.3.1/bin/gradle.bat'
    opts=['--no-daemon','--console=plain','-Ptarget-platform=android-arm64','-Ptarget=lib/main.dart',
        '-Pbase-application-name=android.app.Application','-Pdart-defines='+base64.b64encode(b'DSH_APP_VERSION=2.1.1-xixi.2+44702').decode(),
        '-Ptree-shake-icons=false','-Ptrack-widget-creation=false','-Pdart-obfuscation=false','-Psplit-per-abi=false']
    if '--online-deps' not in sys.argv[1:]:opts+=['--offline']
    os.environ.update(ANDROID_HOME=str(sdk),ANDROID_SDK_ROOT=str(sdk),ANDROID_USER_HOME=str(tc/'android-home'),
        GRADLE_USER_HOME=str(tc/'gradle-home'),PUB_CACHE=str(tc/'pub'),FLUTTER_ROOT=str(f),FLUTTER_SUPPRESS_ANALYTICS='true',
        DART_SUPPRESS_ANALYTICS='true',FLUTTER_SKIP_UPDATE_CHECK='true',CI='true',BOT='true',DSH_MAVEN_MIRRORS='0',
        USERPROFILE=str(home),HOME=str(home),APPDATA=str(home/'AppData/Roaming'),LOCALAPPDATA=str(home/'AppData/Local'),
        TEMP=str(work),TMP=str(work),GIT_CONFIG_COUNT='1',GIT_CONFIG_KEY_0='safe.directory',GIT_CONFIG_VALUE_0=f.as_posix(),
        GRADLE_OPTS='-Duser.home='+str(home)+' -Dorg.gradle.workers.max=3 -Dorg.gradle.daemon=false -Dorg.gradle.vfs.watch=false -XX:-UsePerfData',
        PATH=os.pathsep.join(map(str,[f/'bin',jdk/'bin',gradle.parent,os.environ['PATH']])))
    # Ignore caller build-channel, Java injection and Flutter override switches.
    for name in list(os.environ):
        if name.startswith('DSH_') and name!='DSH_MAVEN_MIRRORS' or name in ('JAVA_TOOL_OPTIONS','_JAVA_OPTIONS','JDK_JAVA_OPTIONS','DART_DEFINES','FLUTTER_TOOL_ARGS'):
            os.environ.pop(name)
    py=[sys.executable,'-IBX','utf8']
    run(*py,X/'tools/build.py')
    run(*py,X/'tools/stage.py',root)
    run(*py,root/'tooling/check_runtime_bundle.py','arm64')
    prop='sdk.dir='+sdk.as_posix()+'\nflutter.sdk='+f.as_posix()+'\nflutter.buildMode=release\nflutter.versionName=2.1.1-xixi.2\nflutter.versionCode=44702\n'
    utf8(android/'local.properties',prop)
    lock=digest(app/'pubspec.lock')
    pub=['--enforce-lockfile']
    if '--online-deps' not in sys.argv[1:]:pub+=['--offline']
    run(f/'bin/flutter.bat','--no-version-check','pub','get',*pub,cwd=app)
    assert digest(app/'pubspec.lock')==lock
    run(gradle,':app:assembleArm64Release',*opts,cwd=android)
    items=list((app/'build/app/outputs/apk/arm64/release').glob('*.apk'))
    assert len(items)==1
    p=items[0]
    with zipfile.ZipFile(p) as z:
        for name in ['lib/arm64-v8a/libapp.so','lib/arm64-v8a/libflutter.so','lib/arm64-v8a/lib447node.so','assets/private/host.cjs','assets/runtime/manifest.json']:
            assert z.getinfo(name).file_size>0
    shutil.copyfile(p,work/'Flutter-unsigned.apk')
    print('Unsigned full application',digest(p))
if __name__=='__main__':main()
