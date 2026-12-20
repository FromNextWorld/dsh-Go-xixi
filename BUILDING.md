# 构建、验签与回退

## 输入

以临时的干净源码副本为工作区，在其根目录执行。使用 [DEPENDENCIES.json](DEPENDENCIES.json) 所列 Windows x64 工具。Python 3.13 须有 cryptography、pywin32 和 Pillow。另备 JDK 17、Android 34 的 android.jar 与 build-tools 34、Node 26.5.1。Node 26 只用于离线测试。手机运行时是锁定的 ARM64 Node 24。

设置以下进程环境变量，不改系统路径。各目录不要混入其他 APK 的凭据、属性文件或配置。

|变量|指向|
|---|---|
|JAVA_HOME|JDK 根目录|
|ANDROID_JAR|platforms/android-34/android.jar|
|ANDROID_BUILD_TOOLS|build-tools 34 所在目录，需有 aapt.exe、zipalign.exe、core-lambda-stubs.jar、lib/d8.jar 和 lib/apksigner.jar|
|XX447_SDK|隔离工具根，含 flutter、gradle-9.3.1、sdk、pub、gradle-home、android-home、home。sdk 下有 Android 34、35、36 平台，build-tools 36.0.0、NDK 28.2.13676358、CMake 3.22.1 和 platform-tools|
|XX447_DEPS|只读、已校验的发行运行时抽取目录|
|XX447_OUT|本次专属写入目录。保留其 build.json 与 work/app.jar 做同源验证|
|XX447_CREATOR|可选非秘密路由代号，缺省留空，创作协商关闭。即使配置也须双方支持协议且本人分别核准窗口和单次创作|

Flutter 3.47.7、Dart 3.13.5、Gradle 9.3.1、AGP 9.1.0、Kotlin 2.4.0。pubspec.lock 固定 Dart 依赖。gradle-artifacts.json 记录本次专属 Gradle 缓存中的公开组件散列，其范围包括构建插件和工具。离线需要预热完成的缓存及 Flutter Android arm64 AOT 引擎。全新环境由使用者按各 SDK 许可安装，先预缓存 Flutter Android 组件。仅在缺少公开依赖的准备阶段可加 --online-deps，完成后换新副本离线重跑。

## 离线准备 sqlite3 原生库

`app/pubspec.lock` 锁定 sqlite3 3.9.1。Flutter 的 `pub get --offline` 和 Gradle 的 `--offline` 只约束各自的依赖解析。sqlite3 的 Dart 构建钩子另有共享输出目录，缺少目标库时仍可能尝试联网。不要把锁文件里的包摘要当作原生库摘要。

1. 使用与本次构建一致的 Flutter、Dart、锁文件和 Android arm64 目标。在隔离的 `XX447_SDK` 下准备 pub 缓存。按 `assemble.py` 使用的 `PUB_CACHE`、用户目录和项目位置核对实际解析到的 sqlite3 包版本。
2. 在这份包的钩子源码及其原生依赖表中确认 Android arm64 对应的文件名和 SHA-256。只从已验证的同版本、同目标构建缓存取该文件。用当前构建的钩子输入确定共享输出目录，再按钩子的缓存布局确定完整目标文件名。工作副本或工具版本改变后重新定位。不要沿用另一副本的绝对路径。
3. 在调用总装前预置单个文件。下例的 `$ExpectedHash` 来自上述原生依赖表，`$CachedLibrary` 和 `$HookTarget` 分别是现有缓存文件和本次共享目录内的目标文件。目标目录仅供本次构建使用。

```powershell
$ErrorActionPreference = 'Stop'
if ($ExpectedHash -notmatch '^[0-9a-fA-F]{64}$') { throw 'Missing native digest' }
if ((Get-FileHash -LiteralPath $CachedLibrary -Algorithm SHA256).Hash -ne $ExpectedHash) {
    throw 'Cached library mismatch'
}
if (-not (Test-Path -LiteralPath $HookTarget)) {
    [void][IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($HookTarget))
    [IO.File]::Copy($CachedLibrary, $HookTarget, $false)
}
if ((Get-FileHash -LiteralPath $HookTarget -Algorithm SHA256).Hash -ne $ExpectedHash) {
    throw 'Hook cache mismatch'
}
```

依赖表、来源文件和目标文件必须三方一致。缺件、摘要不同或无法定位时停止，不覆盖已有文件。保持外网断开，用下文默认命令重建并确认钩子命中缓存。仅通过摘要校验不能证明离线总装成功。

## 运行时

xixi447/official.lock.json 仅列十个运行时、许可和清单输入。xixi447/runtime.lock.json 锁定公开 arm64 发行件、rootfs、Node、依赖库及声明。默认构建只读这些选定文件。无可用缓存时可将已在本地核验的 v2.1.1 官方 arm64 发行件交给以下可选准备命令。它只读取白名单数据，拒绝覆盖不同字节的依赖。不将发行件、原 DEX、原 Flutter AOT 库、界面或品牌资源放入净源码树。

```powershell
python -IBX utf8 xixi447/tools/import_runtime.py $PublicApk
```

已备好 official 子树时，运行同一脚本而不传参数可重新生成所需私有 ELF 文件和许可。内置宿主及其版权声明使用 xixi447/engine/out 下的两件锁定文本。需要从源码再生宿主时，见 [引擎重建](xixi447/engine/README.md)。其准备器只读取指定的本地公开标签归档和发行件中的锁定模块。日常重建不会下载这些归档。原始源码库及含受限品牌的归档均不属于待推内容。

## 命令

使用预热参考缓存时可先运行 python -IBX utf8 xixi447/tools/check_inputs.py --archives，复核 Gradle 组件、归档、工具、Dart 锁及运行时散列。仅保留解压工具的机器可省去 --archives。

```powershell
python -IBX utf8 xixi447/tools/assemble.py
```

入口依次调用 javac、D8、aapt、zipalign 生成独立对照件和共享 JAR，按清单暂存 ELF 与引擎，执行 tooling/check_runtime_bundle.py arm64、flutter pub get --offline --enforce-lockfile 和 Gradle :app:assembleArm64Release --offline。Android 原生层从源码编译，Flutter 通过 assemble 的 android_aot_bundle_release_android-arm64 目标编译 lib/main.dart。参数等价于上游 tooling/build-apk.sh 的 arm64 release，不带 companion、Star、预览构建或测试包，不调用上游签名配置。编译输出为 XX447_OUT 下 work/Flutter-unsigned.apk。work/XixiGo447-unsigned.apk 是对照件，不作为完整应用交付。

在原 Windows 用户会话中单独签发。首次为自己的独立发行身份初始化时才使用 sign.py --create-new。现有身份不可覆盖，也不可复制其他应用私钥。秘密留在当前用户的访问控制和 DPAPI 保护下，不从参数或配置读取密码。更换签名身份将无法覆盖既有安装。下列示例中的 SignedApk 为尚不存在的完整输出文件路径。

```powershell
python -IBX utf8 xixi447/tools/sign.py "$env:XX447_OUT/work/Flutter-unsigned.apk" $SignedApk
python -IBX utf8 xixi447/tools/verify_apk.py $SignedApk
python -IBX utf8 xixi447/test/lab.py $SignedApk "$env:XX447_OUT/loopback.json"
python -IBX utf8 xixi447/test/migration.py $SignedApk "$env:XX447_OUT/migration.json"
python -IBX utf8 xixi447/test/vectors.py "$env:XX447_OUT/protocol"
python -IBX utf8 xixi447/test/receipts.py "$env:XX447_OUT/protocol/vectors.json" "$env:XX447_OUT/protocol/additional.json"
node xixi447/test/baseline/selftest.mjs
```

JDK 17 的文件写入拦截只用于看屏测试。Node 限权并预加载模拟目录与消息层，运行从签后文件读取的宿主。JVM 运行同源 JAR，未模拟 Android Keystore 的硬件保证。测试不用账号、真实端点、设备或真实图像。测试端只可报告演练、结构通过或拒绝，永不执行点击。旧客户端自测与调整演练来源的对照分开。完整的桌面桥和其验收程序在别处单独管理。

## 离线回归与产物比较

在仓库根目录运行。第一条需要临时将 JDK 17 的 bin 加到当前进程的 PATH。第二条只用 Python 3.13 标准库。

```powershell
node xixi447/test/preferences/trace.cjs
python -IBX utf8 xixi447/test/offline_checks.py
```

前者在临时目录编译实际的检索、收件箱和上下文代码，模拟连接、存储与回复，检查两种文字通道的请求及摘要。后者使用合成反汇编文本、最小结构夹具和模拟的外部工具调用，另核对版本字段。两组都不需要应用包、设备或在线服务。

### DEX

比较前先核对两份构建的 DEX 条目清单。将同名条目分别取出，逐对把文件路径传给下面的命令。使用本地可信的 Android build-tools，`$ToolHash` 来自独立核验过的工具清单。程序不下载工具。

```powershell
python -IBX utf8 xixi447/tools/dex_check.py $OldDex $NewDex --dexdump $Dexdump --tool-sha256 $ToolHash
```

默认要求类集合和符号内容都一致。已审阅的差异可通过重复传入 `--expect-change 'Lsample/Cloud;'` 指定完整类集合，多出或缺少变更均返回失败。工具保留类成员、文本、指令和方法内偏移，忽略物理地址、原始编码、已解析的池下标和源文件序号。仅支持普通小端 DEX 035、037、038、039、040。也可对两份同版本 `dexdump -d` 的原始输出使用 `--dump-count N` 代替工具参数，N 为独立确认的每份类数。此模式只检查文本。声明某类可变仍需人工审查类内差异。

### ARM64 ELF

用两份构建中取出的同名共享库作为输入。默认要求逐字节一致。对 JNI 可明确允许 GNU build ID 描述符变化。AOT 模式允许跨版本差异，输出两版代码和只读数据段摘要，并要求新库的代码段与同次未剥离产物一致。建议同时传入同次剥离产物及版本，分别核对整文件和新旧版本字面量。

```powershell
python -IBX utf8 xixi447/tools/elf_check.py $OldJni $NewJni --ignore-build-id
python -IBX utf8 xixi447/tools/elf_check.py $OldApp $NewApp --aot-source $Unstripped --stripped $Stripped --version '2.1.1-xixi.2+44702' --previous-version '2.1.1-xixi.1+44701'
```

比较命令成功返回 0。非零时停止并排查输入、工具版本或内容差异。单个文件的静态比较不覆盖整包清单、运行行为或真机验收。

## 启用和迁移

校验包、证书、版本和唯一的 arm64-v8a ABI，保留原安装与原电脑资料。仅在获得安装授权后，由本人从应用抽屉进入。原蓝窗使用已批准的 100.64/10 私网 VPN 路由和配对传输。Android 安装本身不需要旧直连、官方应用或额外插件 APK。私网须事先可用。电脑端使用独立配置，核对两端身份和在途状态后重新配对，旧授权、账号、对话和存储不会自动迁移。

关闭旧端自动收发并查清所有未决号码。由新应用生成与当前配对关联的导入公钥，人工比对完整 SHA-256。电脑侧需有由原保护库在原用户上下文输出的 CurrentUser DPAPI 数据，其解封结果是严格 UTF-8 JSON，仅有 format 值 pc-memory-handoff/1、from 原配对 UUID、settled 布尔真、pending 空列表、memory 已批准原始记忆字节的标准 Base64。该格式是受控交接接口。未知原库格式需在原库端适配，不可直接导入原存储、导出旧私钥或落盘明文。

```powershell
python -IBX utf8 xixi447/tools/rewrap.py $ProtectedHandoff $PublicKey $NewSealedFile
```

核对关联后交互确认，仅创建新的 xmem 文件。密封包头 XG447A、导入公钥指纹、RSA-OAEP 与 AES-GCM 的参数在 MemoryPack.java 中给出。新应用核验后仍为关闭状态。本人再次确认，再分别批准问答、后台或屏幕。旧号仅查询，断线和未决状态不得自动重投。回退时先撤销新授权、停离页收发和创作、关闭记忆，确认未决状态后切回原电脑配置与原应用。保留新应用数据直到审计完成，不覆盖旧包、不假定跨包密钥互通。
