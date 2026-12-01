# 微信输入法双栏九键：下一宿主版本适配指南

给接手下一个微信输入法版本的维护者。**要移植的是一个行为，不是一批混淆类名：普通九键增加 0 个键；只有微信输入法自己已经显示「中文拼音九键＋侧候选栏」时，才在侧栏放 12 个键。** 输入法自己决定在哪块屏幕用哪种模板。模块不判断内外屏，不缩放九键，不代管输入或候选数据。

**从这里开始：**复制[适配记录模板](wetype-porting-record-template.md)，填入新宿主的包名、版本名、完整版本码和样本来源。然后按「身份 → 布局 → 动作和候选 → 对照测试 → 发布」推进。拿不到新版样本、不能证明存在可用侧栏，或不能保留原生候选时，先停在记录表里，不要发布一个仅改版本号的 APK。

| 已验证的起点 | 具体版本 |
| --- | --- |
| 宿主 | Android 微信输入法 `com.tencent.wetype` **4.0.2（宿主 versionCode 60201）**，已核对的单 APK 分发，目标进程 `com.tencent.wetype:hld` |
| 模块 | `local.wetype.gridfont` **3.0.1-60201（模块 versionCode 16）**，现代 libxposed API 102，静态作用域仅 `com.tencent.wetype` |
| 可回看的证据 | [正式 Release][release] · [固定源码 aee1d771][tree] · [GitHub Actions 原始作业][job]。新版模块当时有 56 项合成测试通过；不是 3.0.1 真机验证，也不是对未来宿主的兼容承诺。 |

## 1. 先证明“是哪个宿主”，再找 UI

在有权使用的分发样本上记录包名、`versionName`、**完整** `longVersionCode`、输入法服务和真实进程、单 APK 或拆分分发、宿主 APK 的 SHA-256 与签名证书摘要。它们回答不同问题：证书相同不代表内部布局相同；商店显示的版本名相同，也不代表拿到了同一构建。以下命令只读已取得的文件，不连设备、不安装、不构建：

```sh
sha256sum -- "$HOST_APK"
apkanalyzer manifest print "$HOST_APK"
apksigner verify --print-certs "$HOST_APK"
```

60201 的[运行时身份检查][build]分两道：模块解析宿主类之前，先核包名、进程、已编译 Manifest 的 SHA-256，以及四个主 DEX 条目的数量、大小和 CRC；绑定输入视图前，再从 PackageManager 核版本名与完整版本码。**不是运行时校验整包 SHA 或宿主证书。** 离线样本摘要用于取证，模块的发布证书又是另一件事。新目标如果把服务、DEX 或资源移到 split，不要放宽检查；先确认必需文件及加载位置，不支持的分发就明确排除。发布到仓库的只应是必要的版本事实、代码与合成夹具，不上传宿主 APK、DEX、反编译导出或设备日志。

仍按「一个模块构建锁一个宿主构建」适配。可新建 `modules/wetype-<宿主版本码>/` 和独立命名空间，保留旧标签和旧工作流基线；不要在 60201 上加通配、`>=` 比较，或把新旧探测器打进同一个包轮流试。模块包名与原正式签名保留，模块版本码独立递增。

## 2. 新版要重找什么：60201 对照表

下表是**定位路标，不是新版接口规范**。`H` 指 `com.tencent.wetype.plugin.hld.`。每项填「新版资源或完整签名 → 谁创建/调用它 → 什么条件下失效」，不要只记一个同名方法。入口和根的实现看 [Module60201][entry]、[Scene60201][scene]；侧栏、按键和候选分别看 [SlotBoard][slot]、[HostKeys][keys]、[Wide60201][wide]。

| 要证明的事 | 60201 已知事实 | 换版本的核对办法 |
| --- | --- | --- |
| 一次输入视图从哪里开始、何时结束 | `H.WxHldService.onCreateInputView()` 取**返回的根**；`onStartInputView`、`onWindowShown` 取该实例的 `A`。`onFinishInputView`、`onWindowHidden`、`onDestroy` 撤销旧绑定。 | 核对宿主实际声明的方法、返回型、字段写入及重建路径，不假设所有服务都会覆写同一个回调。60201 尚未识别服务生命周期时（`serviceKnown == false`），才可在 `H.keyboard.selfdraw.o.onLayout(...)` 执行后，从已附着的精确 S1 向上找到宿主 `ImeRootView` 作为独立入口。已收到 finish/hide 后，即使当前根为空、旧 S1 仍附着，也不能通过该回调复活它。 |
| 哪个九键真的在用 | `S1ChineseT9Keyboard` 才是目标，`S8DoublePinT9Keyboard` **继承 S1**。`H.model.N.a.p0()` 必须是此键盘，`N.a.y0()` 必须是当前根的顶部候选对象。`rl`（`0x7f0902a4`）是键盘区域，不是 S1 的固定直接父；`fj`（`0x7f0900e7`）是区域外的顶栏。 | 用宿主的 ClassLoader 比对精确类型；核对当前选中对象、根/窗口、可见的键盘和顶栏是同一代。排除缓存、过渡中两个已绘制键盘、双拼、其他模式和浮窗；浮窗状态读不到也按不接管处理。 |
| 同一九键什么时候真有侧候选 | `N.R0(0) → ya.d.m()` 选择两份 S1 模板：`r/n/ed.xml` 无侧槽；`r/n/ee.xml` 的 S1 有直接子 `FrameLayout/zd`（`0x7f0903c3`）。宿主会把共享的 `H.alternativet9.ImeAlternativeWordsPanel` 移入，也可能将它移走而保留空槽。 | 在新版分别找模板工厂、普通与双栏布局资源、面板创建/挂入/**撤下**的调用方。用实际父子关系、唯一性、可见性和布局后真实边界辨别；不要用资源名里的 `land`、一个 ID、方向、屏宽或设备型号代替。 |
| 数字区能放在哪里 | `zd` 可铺满九键；**可用的是直接原面板的侧边范围**。`o.u1(id,false)` 查原键，`j.W()` 核归属。`j.t()` 返回宿主内部的键帽矩形；模块须先 `new Rect(rect)` 复制，再使用或调整副本，绝不改原矩形。参考行是 `S1_key_2`、`S1_key_4`、`S1_key_7`、`space`（只取最后一行的纵向范围）。 | 从新版原生绘制与命中逻辑区分键帽、扩大后的热区和坐标系。核对左/右两侧都能容纳三列四行；保留未采样的第三列原键。被覆盖、裁切、变换不兼容、几何不足或有歧义，不挤压原键凑数。 |
| 按键由谁处理 | 从**当前 S1 的** `getKeyboardActionListener()` 取回 `H.key.d` 实例，按次使用，不缓存。数字及 `.` 是一次 `Q(new wa.h(label))`；退格是一次 `O(1, new s$a(target, 1, s$b.c))`，`s` 在 `H.keyboard`，`s$b.c` 是 `Last`。`H.model.i0.a.C3()` 为真时 `target=2`（编辑区），假时 `target=1`（组合/引擎）。 | 沿新版原生数字键、符号点号、退格短按释放的调用方重新核对接收器、载荷、事件阶段、目标方向与次数。不要靠方法名、字符串是否为空来猜；不写 `InputConnection`，一次调用即使抛错也不补发。 |
| 顶部候选与选后联想如何保留 | 显示 `fj` 本身不足以刷新。60201 在侧栏已由模块有效占用时，**仅在主线程、当前归属和调用方白名单同时满足时**让 `N.a2(int)` 对该次中文九键查询返回 `false`；其余调用执行原方法，不是把结果一律取反。中文 T9 的业务值为 `0`，不是枚举 ordinal `1`。`ImeCandidateView.w` 直接查询，`f/h` 等经 `D0.a/b` 查询；[完整调用方限制见代码][callers]。 | 找到新版原生顶部更新、联想与侧栏呈现分别受哪个条件控制；区分 UI 呈现和引擎分发。只允许已证明的呈现/来源选择调用路径；其余调用原样执行。原版对相关小方法的调用方作有限反优化以防内联，不拦 `w/f/h` 的候选参数。若新版不能可靠限到调用方，或必须拿到正文才能工作，就不接管。 |
| 左右换边与退出 | `H.utils.D0.c()` 读、`D0.d(boolean)` 写的是**左右偏好**，不是是否分栏；长按 `.` 只写一次，再调当前 S1 的小写 `c3()` 并请求重排。短按 `.` 只输入点号。 | 沿新版原生左右切换按钮核对偏好、目标实例和重排。换边后重新读取真实面板和键帽位置，不镜像原九键，不用偏好来推断它是否双栏。 |

## 3. 实现顺序：先允许“不挂”，再允许“挂”

1. **先得到能区分的两棵树。** 用相同尺寸、同一键盘类做单栏和原生分栏夹具。先走正式注册与 IME 入口；不用测试直接调用挂载函数。没有真实侧面板，连原键几何都不用取。只有精确键盘、顶部和侧栏的归属均成立，且能保留候选呈现，才开始试放数字区。
2. **只改自己拥有的那块视图。** 先量出侧面板与四行键帽，试放、测量并检查 12 键和键缝均在侧区内。最后才把同一个原面板置 `INVISIBLE`；保留它的父、索引、布局参数及监听器。不移走原九键，不盖满 `zd`，不自画顶部候选。任一步失败，只撤掉自己的控件；若面板仍是原对象、原父且仍处于模块设置的隐藏状态，才恢复可见。不能把宿主刚设的 `GONE` 改回 `VISIBLE`。
3. **接管不是一次性决定。** 主线程在绘制前、按键/长按、候选分流和新触摸开始时复核当前代、选中键盘和侧面板。贵的是几何采样，可以限频；模板和归属不能缓存到下一帧。同一根/同一窗口也会撤槽、换侧、移走共享面板。失效时同步撤销按钮监听、隐藏自有层，顶部立即交回宿主；若父容器正在分发触摸或执行 detach，延后移除自有子视图。刚开始的新 `DOWN` 在原数字键中心或键缝都应返回不消费，把**同一个事件**交给 Android 正常分发。若旧数字键已经收到 `DOWN` 才撤栏，放弃这次手势，不补数字，也不向原九键重放。

**验收时分三层说话：**「已注册」不等于「已挂载 12 键」，「已挂载」也不等于「一次触摸确实到达正确的原生动作」。原生引擎是否产生联想由宿主决定；不为了看见联想而改引擎开关、读取候选列表、输入历史或编辑器内容。

## 4. GitHub CI：先写能失败的测试

**历史是参照，不是新版本的成绩。** 3.0.0 的提交 `f001f1b41d35ec6c0ca58ca050c20383068491fb` 有 55 项原始用例。3.0.1 退役了 9 项针对旧的强制分栏行为的测试，保留 46 项，新增 10 项，成为[56 个具名必跑用例][inventory]。当时同一份 IME 测试做了两项反证：① 合格双栏只关模块注册，应有 12，实际 0；② 固定 3.0.0 生产代码测试普通九键，应有 0，实际 12。后一条证明**旧单栏缺陷**，不证明未来版本会拒绝 60201。

下一版在独立的 GitHub Actions 检出和干净输入目录中做以下对照。凡是表内写「0」，都先证明相同条件下的正例能给 12，以免把未启动的测试当成功。

| 必跑项 | 观察什么才算通过 |
| --- | --- |
| 新目标正例与注册反证 | 从新宿主正式入口送入其合成双栏，生产注册打开显示 12；仅在一次性副本里关闭注册，同一测试必须以指定 `AssertionError` 得出「应 12、实 0」。新旧副本不得通过换面板尺寸等条件制造反证。 |
| 新目标普通/双栏 | 相同尺寸、同一 S1、同一根。没有侧面板是 0，原 9 键和顶栏可点；宿主挂入真正的侧面板后是 12，原九键的坐标和命中不变；空槽、嵌套假面板、浮窗、双拼或遮挡仍是 0。 |
| 专版确实拒绝旧宿主 | 给**已发布 3.0.1** 一棵原本合格的 60201 双栏树，先证实 12。让未来专版面对**同一旧宿主身份、同一有效输入场景**，必须 0 挂载、0 转发、候选原路；若用旧版执行同一「应 0」断言，必须是「实 12」。另测错包、错进程、同名异指纹、版本名错、完整版本码错。归档不符应在注册前拒绝；只有 PM 版本不符时，断言不绑定 UI，不误写成从未注册。 |
| 撤回与恢复 | 同根移走整个槽、只移走共享面板（空槽仍附着）、原面板设 `GONE`、换根但旧根仍附着、隐藏再返回。撤栏后旧点击/长按无效、顶部恢复、复挂只有一组。撤栏与下一帧之间，从输入根派发真实 `DOWN/UP` 命中旧键中心和键缝，原生 S1 触摸接收方收到同一 `DOWN/UP`（`downTime` 不变），不声称键缝必对应某个原键帽；另测按下后才撤栏，双方都不补发。不能用 `performClick()` 代替触摸穿透证明。 |
| 动作与候选 | 左右两侧各点原 9 键、数字区 12 键及顶部候选/联想目标；短点与长按不串，数字/小数点一次，组合态和编辑态退格各一次且目标正确。验证显示调用方可分流，其他模式、模型、删除或引擎调用方不变。合成接收器的计数不是在真实编辑器中打过字。 |

- **身份测试与 UI 夹具分开。** [入口用例][ime-test]可注入归档检查与宿主动作替身，独立的[归档用例][archive-test]验证真实检查拒绝损坏或伪造的归档；不能把替身返回 `true` 当成真实新版 APK 通过生产指纹的证据。身份正向在已授权样本上离线核对各项元数据，不把样本复制到 CI。新旧名字不同而无法共编时，用薄适配层承接**同一行为断言**；记录两侧差异，不改旧生产代码，也不把缺类/编译失败算红。
- **检查 JUnit XML，不只看任务状态。** 红例要校验指定 selector、断言类型、预期与实得值，失败的只有目标测试任务；绿例逐个匹配必跑清单，无跳过、无错误、无缺项。比较源代码和夹具哈希，拒绝旧 XML、上次的编译产物或手工挂板。见[测试门禁][gate]和[工作流][workflow]。
- **复制 CI 时分开“新项目”和“历史项目”。** 60201 门禁的模块目录、测试包名、基线 SHA、清单、两次 sparse checkout、工作目录和签包脚本都带版本。未来要分别配置两套根目录/测试选择器，更新触发路径、新入口、签后 DEX 与元数据检查、上传文件名；绝不要全局替换 `60201`，否则历史对照会变成验证自己。

## 5. 发布、复核与人工反馈

- 在 GitHub 固定候选提交：**先测试，后 `assembleRelease`，再签名**。`testDebugUnitTest` 是 JVM 测试任务，不交付 debug APK。保留模块 `applicationId` 和[正式签名证书摘要][cert]；新模块版本码大于同包名已发行的最高值。签名材料只在 GitHub 签名步骤使用，不放进源码、文档或日志。
- 对**签过的那个 APK**核包名/版本码、非 debug/非 test-only、授权范围、`META-INF/xposed` 的单入口与静态作用域、API 102、DEX 不含旧实现/测试类、签名人与对齐；重新下载比对 APK 本体 SHA-256。签名证书摘要、APK 摘要、Actions 制品 ZIP 摘要、宿主样本摘要和 Git 提交不可混用。见[签名步骤][sign]、[签后检查][verify]。
- Actions 上传制品**不等于发布 Release**。得到发布授权后，给已验证的确切提交打标签；以非草稿、非预发布状态公开同一签名 APK 与校验文件。标题和正文区分「模块版本/版本码」与「**仅适配的宿主版本名/完整版本码及分发范围**」。从公共下载链接再验一次。技术复核者看归属/退格/候选与触摸，交付复核者看两次对照、签名和线上字节；在[记录模板](wetype-porting-record-template.md)里填结论与链接。
- 如获单独授权做真机验收，按**宿主当前呈现的布局**记录，不按手机型号分类：普通九键是否仍原样；出现原生侧栏时 12 键是否可点、原九键是否准确；选词后在宿主本来提供联想时顶栏是否可用；换边、收栏、退出再返回是否留旧键。只记现象与通过/未通过，不收集输入文字、候选、截图或设备标识。没测就写「未实机验证」。

**不出包的例子：**只能找到和旧版同名的类，却不知道谁在调用；能看见数字但原键或键缝被遮；数字正常但候选消失或退格双发；错版本也能挂板；反证是编译错误；签名不符。在这些情况下先保留宿主原状并记录断点，不靠放宽适配范围“解决”。

[release]: https://github.com/gkeyes/LSPosed-Modules/releases/tag/wetype-gridfont-16-3.0.1-60201-api102
[tree]: https://github.com/gkeyes/LSPosed-Modules/tree/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201
[job]: https://github.com/gkeyes/LSPosed-Modules/actions/runs/46470752966/job/142031623670
[build]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/main/java/local/wetype/gridfont/v60201/Build60201.java
[entry]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/main/java/local/wetype/gridfont/v60201/Module60201.java
[scene]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/main/java/local/wetype/gridfont/v60201/Scene60201.java
[slot]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/main/java/local/wetype/gridfont/v60201/SlotBoard.java
[keys]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/main/java/local/wetype/gridfont/v60201/HostKeys.java
[wide]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/main/java/local/wetype/gridfont/v60201/Wide60201.java
[callers]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/main/java/local/wetype/gridfont/v60201/Wide60201.java#L23-L67
[inventory]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/ci/required-tests.txt
[ime-test]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/test/java/local/wetype/gridfont/v60201/Ime60201Test.java
[archive-test]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/src/test/java/local/wetype/gridfont/v60201/Archive60201Test.java
[gate]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/ci/test_gate.py
[workflow]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/.github/workflows/wetype-60201.yml
[cert]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/SIGNING-CERT-SHA256.txt
[sign]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/ci/sign-release.sh
[verify]: https://github.com/gkeyes/LSPosed-Modules/blob/aee1d771f1118137232071c45e4a27fa54649442/modules/wetype-60201/ci/verify_apk.py
