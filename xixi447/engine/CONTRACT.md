# 447 私有进程合同 v1（引擎修订 448）

Android 仅从本修订成对取 [out/host.cjs](out/host.cjs) 和 [out/NOTICE.txt](out/NOTICE.txt)，校验 [重建锁](repro.lock.json) 的 products。脚本含冻结的 2.1.1 账号目录解析及 Messages 模块，运行时只要官方 Node 24、内置库和受信 CA，无 npm、插件、监听端口或用户数据目录。以只读脚本绝对路径启动 Node，清空 NODE_OPTIONS、NODE_DEBUG、代理、TLS 覆盖、加载器、诊断、编译缓存等环境，仅用签名核验后的本应用资源，独占匿名 stdin/stdout，stderr 不重定向到日志。不要经命令行或环境传授权，不向插件、蓝窗或 Screen440 暴露管道或授权帧。

## 每次独立批准一个新子进程

每行一个紧凑 UTF-8 JSON，末尾 LF，最长 65536 字节（不含 LF），拒绝重复键。无 banner，一问一答，先读上一答再发下一帧。字段按下表精确给出，不限顺序。所有 ID（含 accountId）均小写 UUID v4，互异。accountId 是 Android 当前登录世代的随机别名，重新登录、换号、撤销或改渠道必须先关旧管道并销毁旧进程，绝不沿用。通道异常、超时、EOF、失焦撤权均按失败收口，不重提。程序不输出错误详情。

1. Android 先在私有层验证本次官方账号凭据和用户批准，创建 sessionId、grantId 和 accountId。第一行仅 `v=1 op=open sessionId grantId accountId scope provider=deepseek-account model=deepseek-flash untilMs token` 共十键。scope 为 `screen:session` 或 `daily:deepseek-flash`，互斥，单进程仅一题，untilMs 为不晚于凭据失效的 Unix 毫秒，距今至多 600000。token 只收该账号专用授权中 x-dsh-auth-token 的值，非 API key、网页 Cookie 或外部登录态。只答 `{"v":1,"state":"opened"}`，仅为本地开通。未获授权不启动、不发。当前联验只能独立合成出口，禁止真 token，禁止用交付生产文件试连。
2. 屏幕两次 `v=1 op=preflight sessionId requestId`，先随机号（开放收图前），再本题号（实际交图前）。每次均等新 GET，回 441 九键 `v sessionId requestId state provider model runtime image calls`，只认 ready、image=true、calls=0。denied 即关闭，不得传图。单次 GET 最长 8 秒。日常文字跳过此步。
3. **只由 Android 信任层产生** `v=1 op=arm sessionId requestId grantId accountId textSha256 imageSha256` 八键，绑定这次审定的原题 UTF-8 及 Screen440 已核 JPEG 原字节各自小写 SHA-256。日常文字 imageSha256 固定空串。只答 `{"v":1,"state":"armed"}`。不得转发来访者自报的摘要或授权。批准后尽快提交，超期作废。
4. 屏幕 submit 与 441 相同，`v=1 op=submit sessionId requestId kind=screen text history=[] memory image`，image 仅 `mediaType=image/jpeg width=512 height=288 data`（标准 Base64）。512×288、SOF0、单图、≤40960 字节，text 和 memory 各按 BowlJson 转义后 ≤4096 字节，整行 ≤63052 字节。文字为 441 原七键，去掉 kind/image，memory ≤12288 字节，history 为 0 至 4 个 `requestId text answer`，由 Android 私有层核过历史。两路均先回 queued，再异步重取远端目录，严格重核后至多一次模型出口。
5. `v=1 op=lookup|cancel sessionId requestId` 只查本题或取消。建议 200 ms 查一次。屏幕从第二次预检开始严格小于 45 秒，日常文字提交后至多 60 秒，任何更短期限优先。submit、lookup、cancel 回原 17 键 `v sessionId requestId state inputSha256 hostSessionId userMessageId assistantMessageId text host provider model hostVerified modelVerified finish calls runtime`。host=go-screen 或 go-daily，runtime=0.3.0-rc.2，两个 Verified 恒 false，hostSessionId 和消息号是进程内关联 UUID。仅匹配本题、completed、finish=stop、calls=1 才可继续核验。其余 queued、failed、cancelled、not_found、conflict 绝不交答或补投。取消、失效和关闭都无法追回已出站内容。
6. 关闭 stdin 并销毁进程即撤回。也可发 `v=1 op=revoke sessionId grantId`，答 `{"v":1,"state":"closed"}` 后结束。非法帧或顺序错误可回 `{"v":1,"state":"denied"}` 后终止。Android 必须在送 submit 前登记单题已消耗，跨进程中断只查原号、无答即未知；新进程不能恢复旧号或复用批准。任何疑问停在未发/未知，禁止重试。

## 单图编码

`jpeg-512-inline` 只收 512×288、8 位、三分量 YCbCr、SOF0、单个交织扫描和规范 Base64。字节数上限 40960 包含 SOI 至 EOI。无头部元数据或仅有一个紧随 SOI 的无缩略图 JFIF 1.00 至 1.02 头，密度为正数。Y 采样因子横纵各 1 或 2，色度分量各 1×1，分量按 1、2、3 排列。不收附注、EXIF、扩展应用段、重启间隔、多扫描、渐进图或拼图。量化和 Huffman 表必须完整。按 MCU 逐块核到最后的补齐位，在收题和交原适配器时各验一次。任何失败均拒绝该题，禁止替换、重新压制或转文字提交。

## 时间与授权

登录、用户在场、官方渠道和账号来源核实、进程唯一性、当次图片批准、撤销时主动终止、冷启阻断旧号均由 Android 可信层负责。匿名管道是信任边界，字段名或随机编号不能证明身份。登录凭据值限 16 至 4096 个可见 ASCII 字符。不得把其他进程提供的自由文本当成授权。上游接口没有为本地 accountId 签发证明，引擎以该进程固定凭据向同源固定端点取本次响应。未确认的目录、304、错误、缓存迹象、时间异常、缺能力及不支持版本均失败。目录在 GET 发起和 HTTP Date 两点起算均须小于 15 秒，响应 Date 与起始时刻偏移下限为负 3 秒，与接收时刻偏移上限为正 2 秒。第二份目录必须在 arm 和 submit 时仍有效。提交后第三次请求，TLS 就绪且传输前再次同步核验。前两次只传账号请求头，不传题图。普通进程没有接入这个宿主的控制端点。

Android 在原认证收题时核 issuedAt 偏差绝对值 ≤30000 ms。原 45000 ms 是收题后处理上限，Android 应继续执行其更早截止。引擎没有收题时间字段，另从第二次预检开始算 45000 ms，同时受授权截止、墙钟、单调时钟和流等待上限约束。家端按当次请求核 current、未消费、未撤销、有效期、接收时偏差及答复时 0 至 600000 ms 年龄。若家端还在答复时按题的 issuedAt 重验 30000 ms，实际可用时长取交集，不能用 45 秒放宽。引擎不重写时间戳。

## 回答与消费

生产脚本内通过 `inspectScreen` 检查 UTF-8 正文最多 512 字节、精确三行，仅两个 LF。吐槽和首评正文各为 1 至 40 和 1 至 80 个 Unicode 码点。正文两端不得有空白。各行禁止 Cc、Cf、Cs、Co、U+2028、U+2029、U+FDD0 至 U+FDEF 和各平面末两码点。仅第二行可给出观望或 ASCII 十进制 1 至 99 的单选，不接受前导零、额外字符、改写或补值。

```text
吐槽：这是合成示例。
选择：【观望】
首评：没有看清选项，先看看。
```

Android 与家机沿原认证和限长层核验原字节、UTF-8、无 BOM、任意层无重键、恰好八键 `v requestId ok source simulated calls finish text`，成功固定 1、本题号、true、对应来源和布尔值、1、stop、原答文。正式只认 `screen:session` 与 false。家机是当前有效选项的持有方，必须依据可信列表核对第二行编号，零项或无法核实只能接受观望。引擎不从题面、吐槽、模型文字或图片推断可执行选项范围。格式通过不产生动作授权，严禁自动操作。

演练只认 `screen:fixture` 与 true 及“隔离图样 ”加原图 SHA-256 小写前 12 位。测试外壳 `tests/offline.cjs` 只转换通过三行校验的指定合成模板，`tests/mock.cjs` 在网络库入口隔离请求。二者不得进 APK。交付脚本无演练开关、串接插件或对外动作。
