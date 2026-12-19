# 源码、许可及边界

## 基线

* [DSH Go v2.1.1](https://github.com/ccch1mneyyy/dsh-Go/tree/5815d911024b79c2ae8234094698cca5196dbc97) 固定提交 `5815d911024b79c2ae8234094698cca5196dbc97`。原始字节、归档来源、公开发行包、内部 rootfs 和每个选取文件均按 [上游锁](upstream.lock.json) 核对。标签 PAX 注释核 commit，发行包另核完整字节散列。实际构建以发行模块为准。标签里的 companion 补丁用于核来源，不能在打过补丁的发行模块上重复套用。
* [LICENSE](LICENSE) 原样保留标签中的 AGPL-3.0 全文。项目新增宿主、补丁、脚本及本目录文档沿用 AGPL-3.0-only，修改日期 2026-12-20。原 MIT、ISC 归属及许可全文保留在 [NOTICE](out/NOTICE.txt)。[上游第三方声明](https://github.com/ccch1mneyyy/dsh-Go/blob/5815d911024b79c2ae8234094698cca5196dbc97/THIRD_PARTY_NOTICES.md) 和 [美术范围](https://github.com/ccch1mneyyy/dsh-Go/blob/5815d911024b79c2ae8234094698cca5196dbc97/ASSETS.md) 亦在提取清单。未选取品牌图、吉祥物、字体、桌宠、宣传素材、模型或用户数据。
* 已锁 `@deepseek-ai` 的 dsh-llm、dsh-llm-deepseek、dsh-llm-deepseek-account、dsh-deepseek-account、dsh-timeout、dsh-brand、dsh-error、dsh-util-values 均为 0.3.0-rc.2，原包声明 MIT。eventsource-parser 3.1.1 为 MIT，semver 7.8.6 为 ISC。选取的运行源来自上述原模块和 companion 集成。对照导入的 84 项按 [original.lock.json](original.lock.json) 校验，用于确认未修改适配器实际运行。依赖版本和工具指纹见 [重建锁](repro.lock.json)。工具、Windows 系统库、运行时和原发行存档不随本目录分发。

## 本项目修改

* 保留本项目已有的私有管道、账号绑定、授权、目录有效性、实时发送前复核、消息序列化和三行校验。入口为 [host](src/host.mjs)、[gate](src/gate.mjs)、[transport](src/transport.mjs)、[validate](src/validate.mjs)。[imports](src/imports.mjs) 和 [request](src/request.inc.js) 与原模块选段形成独立的适配器。去除文件、会话、插件、补投和无目录兜底，保持上游多模态内联、目录解码与流翻译。本次新接入的单帧验证在 gate 与 request 两处执行。
* [single-frame.mjs](src/single-frame.mjs) 是本修订按 [ITU-T T.81](https://www.itu.int/rec/T-REC-T.81/en) [附录 B、C、F](https://www.w3.org/Graphics/JPEG/itu-t81.pdf) 与 [JFIF 1.02](https://www.w3.org/Graphics/JPEG/jfif3.pdf) 独立编写的受限语法验证器。按标记长度逐段解析，构造 16 位规范 Huffman 前缀表，去除熵数据字节填充，按采样因子逐 MCU 验证每个 DC 预测值、AC 游程和末尾对齐位。拒绝有 EOI 的截断扫描和额外扫描数据。无像素重建、图片缓存、文件读写或第三方 JPEG 源码。
* [patterns.mjs](tests/patterns.mjs) 由本修订在系数域独立生成。每块先写零 DC，再按总字节预算分派单位幅值 AC，最后 EOB。精确边界由有效系数编码生成，无元数据填充。另构造真实的四扫描渐进图。所有样本当次在内存生成，未携带历史图像。独立对照使用 [decode.py](tests/decode.py) 通过 [SHCreateMemStream](https://learn.microsoft.com/en-us/windows/win32/api/shlwapi/nf-shlwapi-shcreatememstream) 与系统 [GDI+](https://learn.microsoft.com/en-us/windows/win32/gdiplus/-gdiplus-image-flat) 解码、抽样读像素及再编码，由 [interop.mjs](tests/interop.mjs) 收回内存检查。
* [observe.mjs](tests/observe.mjs) 按 [Node 24 fsPromises.watch](https://nodejs.org/docs/latest-v24.x/api/fs.html#fspromiseswatchfilename-options) 独立编写。递归监视整个重建目录，错误、队列溢出、未识别事件及额外变化使测试失败。前后在单独目录校准创建、更改、删除及同一轮写删，另在实际工作目录注入瞬时写删验证仪器确实报错。Windows 的 rename 通知可表示创建或删除，长探针同时查实际存在性，短探针按两次通知及最终不存在判断。该机制没有声称能审计整个操作系统的全部写入。
* [JPEG 判例](tests/jpeg-tests.mjs)、[复验编排](tests/replay.mjs)、[干净构建](tools/check.py) 为本修订新写。[进程用例](tests/driver.cjs)、[模拟出口](tests/mock.cjs)、[演练投影](tests/offline.cjs)、[时间和格式对照](tests/boundary.mjs)、[未改原模块对照](tests/original.mjs) 沿用本项目明确来源的验收逻辑，限制子进程读取路径并加强逐请求凭据关联检查。旧版三项本地实现、旧宿主、旧补丁和旧合成样本均未引入，不能用旧缓存复验。
* 依赖清单是对本次选取内容的描述。标签全文、原 APK、引擎运行时或其他产品的许可与发布工作需在其各自交付范围内核对。
