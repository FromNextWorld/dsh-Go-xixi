"""Synthetic, inert interoperability data. Does not read or generate a credential, image, or network request."""
import hashlib,json,sys
from pathlib import Path
target=Path(sys.argv[1])
target.mkdir(exist_ok=True)
sid="505f565b-12e7-44d1-a7c4-e2833ad0d5c8"
phrase="吐槽：这杯酒看着就不对劲，先留后手！\n选择：【选2】\n首评：这局要是硬喝，怕不是直接领盒饭？"
formal=dict(v=1,requestId=sid,ok=True,source="screen:session",simulated=False,calls=1,finish="stop",text=phrase)
fixture=dict(formal,source="screen:fixture",simulated=True,text="隔离图样 0123456789ab")
cases=[]
def example(name,value,expect='reject',**ctx):
    cases.append(dict(name=name,expect=expect,allowAction=False,logAsReal=False,context=ctx or {"current":True},body=value))
example('formal-shape-only',formal,'valid-structure-only')
example('fixture',fixture,'fixture-only')
for name,changes in [
 ('session-as-fixture',dict(simulated=True)),('wrong-origin',dict(source='screen:unknown')),
 ('fixture-as-real',dict(source='screen:fixture')),('fake-model',dict(text=fixture['text'])),
 ('flag-number',dict(simulated=0)),('reply-id',dict(requestId='20892246-41f3-46db-bcde-06d8f95679ee')),
 ('double',dict(calls=2)),('version-type',dict(v='1')),('finish',dict(finish='length')),
 ('extra',dict(debug=False)),('empty',dict(text=" ")),('extra-line',dict(text=phrase+'\n结束')),
 ('ambiguous',dict(text=phrase.replace('选2】','选2】【选1】'))),('plain-digit',dict(text=phrase.replace('【选2】','2'))),
 ('control',dict(text=phrase.replace('这局','这\u200b局'))),('too-many-bytes',dict(text=phrase+'测'*4096))]:
    example(name,dict(formal,**changes))
example('missing',{k:v for k,v in formal.items() if k!='simulated'})
example('bad-digest',dict(fixture,text='隔离图样 ffffffffffff'))
example('fixture-formal-text',dict(fixture,text=phrase))
example('stale',formal,issuedAtDeltaMs=-31000)
example('replay',formal,used=True)
example('revoked',formal,revoked=True)
def compact(v):return json.dumps(v,ensure_ascii=False,separators=(',',':'))
data=dict(name='Screen440-home-protocol-e12b134e',synthetic=True,execution=False,formalLogging=False,requestId=sid,
          imageHashPrefix='0123456789ab',cases=cases,malformed=[
          dict(raw=compact(formal).replace('{"v":1','{"v":1,"v":1'),expect='reject'),
          dict(rawHex=compact(formal).encode().replace('吐'.encode(),b'\xff').hex(),expect='reject')])
(target/'vectors.json').write_bytes((compact(data)+'\n').encode())
(target/'PROTOCOL.md').write_bytes("""# Screen440-home-protocol-e12b134e · 447 家端互验

全为离线构造。不可执行、不可作为真实回执、不可落正式日志。外部执行许可始终为 false。首个样本只验正式结构，第二个仅作演练。digest 前缀为占位符，不对应实际图。另有非法 UTF-8 与重复键原始载荷。使用 vectors.json 内的原始 body 核验，context 指当前题、过期、已消费或撤销状态。

只收 POST http://127.0.0.1:47440/v1/screen，JSON 严格 UTF-8。AES-128-GCM，12 字节随机 nonce，尾部 16 字节标签，标准 Base64，外封仅 v=1、nonce、body。请求 AAD 为 xixi-screen/1|POST|/v1/screen|4148240，回执 AAD 为 xixi-screen/1|reply|<请求 nonce 的 Base64>|<十进制 HTTP 状态>，响应换新 nonce。每次单独批准，最长十分钟。已认证第一题即消耗，不重试。

请求仅 v=1、requestId、issuedAt（整型 Unix 毫秒，容差 30 秒）、kind=screen、text、image。image 仅 mediaType=image/jpeg、width=512、height=288、data=标准 Base64。单扫描 SOF0 JPEG 最高 40960 字节。

只有 HTTP 200 且认证、上下文、当期题号全部匹配才核八键。来源 screen:session 配布尔 false，须完全符合本轮三行。演练仅 screen:fixture 配布尔 true 且原图摘要前 12 位完全匹配，只显示演练。任何字段混搭、非终态、重复、额外、非法、超时或旧号都拒绝。错误永不转答。样例不提供任何执行能力。
""".encode())
checks=''.join(hashlib.sha256((target/f).read_bytes()).hexdigest()+'  '+f+'\n' for f in ('PROTOCOL.md','vectors.json'))
(target/'SHA256SUMS.txt').write_bytes(checks.encode())
print(len(cases)+2,checks)
