"""Audit the warmed reference cache without invoking a build or accessing any account."""
import sys,json,os,hashlib
from pathlib import Path as P
X=P(__file__).resolve().parents[1];root=X.parent;tc=P(os.environ['XX447_SDK'])
if not __debug__:raise RuntimeError('checks required')
def sh(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def require(base,path,digest):
    f=(base/path).resolve()
    if not f.is_relative_to(base.resolve()) or not f.is_file() or sh(f)!=digest:raise ValueError('missing or changed '+str(path))
data=json.loads((root/'DEPENDENCIES.json').read_bytes())
require(root,'gradle-artifacts.json',data['gradleArtifacts'])
require(root,'app/pubspec.lock',data['dartLock'])
require(X,'engine/out/host.cjs',json.loads((X/'bridge.lock.json').read_bytes())['host.cjs'])
require(X,'argon/argon.cjs',json.loads((X/'argon/argon.lock.json').read_bytes())['argon.cjs'])
g=json.loads((root/'gradle-artifacts.json').read_bytes())
for p,pin in g.items():require(tc/'gradle-home/caches/modules-2/files-2.1',p,pin)
deps=P(os.environ['XX447_DEPS'])
for name,info in json.loads((X/'runtime.lock.json').read_bytes())['files'].items():require(deps,name,info['sha256'])
for name,pin in json.loads((X/'official.lock.json').read_bytes()).items():require(deps/'official',name,pin)
for name,pin in data['tools'].items():
    if name=='android.jar':p=P(os.environ['ANDROID_JAR'])
    elif name in ('java.exe','javac.exe'):p=P(os.environ['JAVA_HOME'])/'bin'/name
    else:
        p=P(os.environ['ANDROID_BUILD_TOOLS'])/name
        if not p.is_file():p=p.parent/'lib'/name
    require(p.parent,p.name,pin)
if '--archives' in sys.argv:
    for name,info in data['archives'].items():require(tc,name,info['sha256'])
print('Verified',len(g),'Gradle cache files, runtime, tool, Dart and engine pins.')
