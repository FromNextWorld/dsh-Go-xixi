# 447 私有进程引擎 · 修订 448

本目录是独立 `FromNextWorld/dsh-Go` 的 `xixi447/engine/` 候选。2026-12-20 基于公开 DSH Go v2.1.1 修改。保留 [AGPL-3.0 全文](LICENSE) 和 [随附组件声明](out/NOTICE.txt)。[来源和分工](SOURCES.md) 列明修改、上游模块、许可和排除项。

## 集成

按 [管道合同](CONTRACT.md) 将本修订的 [生产脚本](out/host.cjs) 和 [许可声明](out/NOTICE.txt) 一起复制到受信资源，先按 [重建锁](repro.lock.json) 校验两者。运行脚本只引用 Node 内置 crypto 和 https。测试、原应用、补丁、生成器和第三方素材均不进入运行资源。正式账号批准和一次性管道归 Android 可信层，每题独立开进程。脚本不含演练切换或普通插件接口。开发和验收只使用下方离线入口，禁止对生产脚本试连。

只接受获准渠道 `deepseek-account`、模型 `deepseek-flash`。每次看图在两次预检及提交后分别等待同源目录，发出请求前再次检查有效性。不得把内置机型表、历史会话、附件、缓存或 503 后的替代路径当作授权。格式校验不产生执行权限。家端负责核当轮可选项和消费状态。此引擎单独通过不等于设备、登录、目录、答复、配对、互通或发布已获实测。

## 干净重建与离线复验

验证平台为 Windows x64，使用标准系统 GDI+、SHCreateMemStream 和系统目录。无需 npm 安装、全局 Node 包、Git 仓库、网络服务、登录或用户目录。准备 [重建锁](repro.lock.json) 逐项给出的 CPython 3.13.14 x64、Node 24.22.3 x64 和 esbuild 0.28.2 win32-x64。校验和对应可执行文件本体。Python 使用标准库，关闭用户站点、环境变量、字节码缓存和 site 初始化。另备下列四个只读输入，名称相对于任选的独立输入目录，示例用 `inputs`。将公开发行文件原样放入，不安装也不重签。

| 相对文件 | 公开来源及校验 |
|---|---|
| `v211.tgz` | [上游标签存档](https://github.com/ccch1mneyyy/dsh-Go/archive/refs/tags/v2.1.1.tar.gz)，核 archiveSHA256 和 PAX commit |
| `official.release` | [上游原始 arm64 发行包](https://github.com/ccch1mneyyy/dsh-Go/releases/download/v2.1.1/dsh-go-2.1.1-arm64.apk) 的未修改字节，核 apkSHA256、apkRootFS |
| `node.exe` | [Node 运行时](https://nodejs.org/dist/v24.22.3/win-x64/node.exe)，核 tools.node |
| `esbuild.exe` | [esbuild 平台包](https://registry.npmjs.org/@esbuild/win32-x64/-/win32-x64-0.28.2.tgz) 中的 `package/esbuild.exe`，核 tools.esbuild |

本目录下运行，示例输入放在同级的 `../inputs`。本机使用匹配的 [Python](https://www.python.org/downloads/release/python-31314/) 解释器。缺件、内容漂移或工具散列不符即停止。

```powershell
python -IBSX utf8 tools/check.py ../inputs
```

[验证入口](tools/check.py) 只复制 [SOURCE.sha256](SOURCE.sha256) 的 24 个源码、测试和锁文件到全新临时目录。既不复制本目录现成宿主、声明、补丁、样本或缓存，也不读取其他工程。临时工作区使用独立的 HOME、TEMP、APPDATA，子进程环境按白名单重建。按下列顺序执行。

1. [提取器](tools/prepare.py) 离线读取 [上游锁](upstream.lock.json) 与 [原模块对照锁](original.lock.json)，核对 88 个公开构建输入和 84 个原模块对照文件。两集合有交集。只提取列明的源码、元信息、补丁和许可。
2. [构建器](tools/build.py) 从已锁发行模块抽取逐段核算的实现，结合本目录源码生成 `generated/deepseek.mjs`、[补丁](patches/private-engine.diff)、宿主和声明。验四项 SHA-256。补丁基底是发行模块 `opt/dsh/node_modules/@deepseek-ai/dsh-llm-deepseek/lib/index.js`。把该文件的原字节置为 `generated/deepseek.mjs`，再按补丁逐段应用并逐字节与生成模块比较。独立复核可在空目录按上述方式放置基底后执行 `git -c core.autocrlf=false apply --check --whitespace=nowarn PATH_TO_DIFF`，移除 `--check` 实际应用，散列应等于重建锁对应值。工具会自动复核，无需手工生成第二份。
3. [离线复验](tests/replay.mjs) 在目录监测前后校准，并注入一个必须被拒绝的同轮写删负对照。另一路 GDI+ 经内存流解码六张新图并回编码。JPEG 直接测试 90 项，真实私有生产子进程 126 项，跨端契约判例 78 项。未修改原适配器另走合成账号与拦截出口。宿主进程禁止文件写入、子进程、网络和附加模块，其读取限于本次测试与交付目录。所有 HTTP 调用在模拟层终止。测试期间不要编辑临时目录。
4. 成功后核对 `evidence/recheck/verified.json` 的记录散列，查看同目录 `summary.json`、`rows.json`、`boundary.json`、`original.json`、`jpeg.json`、`interop.json` 和 `build-meta.json`。重建成品在同目录 `out/` 及 `patches/`。输出记录含新生成的合成题号和计数，不含凭据、题图或聊天正文。重复运行会更新这组本地记录，合成随机号和系统目录事件计数可变。

## 更新与停用

版本更新需重新锁上游及工具、按新行号复核抽取范围、审查组件许可和剔除项，独立复跑全部测试后同步替换脚本、声明及集成散列。遇到异常关闭管道并撤销授权，禁用看图入口，保留记录以便复核。不得回落旧版本、换模型、重投原题、使用附件或转为文字。旧候选及旧本地测试实现均不属于本目录发布集合。
