# 微信防撤回（WeChat Anti-Recall）

LSPosed 模块（libxposed API 102），作用域只有微信。撤回发生时消息保留在原处，并可选弹一条 Toast 提示。

- 适配并实测：微信 **8.0.80（versionCode 3220）**，LSPosed 2.2.2，Android 15/16
- 已实测拦截：**自己撤回**（消息气泡保留，不再变「你撤回了一条消息」）
- 对方撤回：同一套消息层与存储层拦点已覆盖，实测记录待补
- 其他微信版本：不保证。模块会按本机 APK 现场定位方法，定位不到就退化为「只装数据库兜底」，不会乱拦

## 为什么它需要现场定位

微信每个构建都会重命名撤回链路上的类和方法：本机 3220 里 doRevokeMsg 是 `w41.u->c`，而公开实现（如 wechatantirecall 的 3202 版本）里同一个方法是 `c61.t`。写死名字必然在别的构建上失效。

模块自带一个约 600 行的纯 Java DEX 解析器，在微信进程里按**字符串字面量 + 方法形状**定位：

| 层 | 目标 | 依据 |
| --- | --- | --- |
| 解析层 | `sdk.platformtools.ja->d(String,String,String)Map` | 日志串 `MicroMsg.SDK.XmlParser` + `[ %s ]` |
| 分发层 | `w41.u->j7(String,Map,NetScene)` | `doRevokeMsg` 的唯一调用者，按字节码反查 |
| 语义层 | `w41.u->c(String,long,NetScene,String,String,String)` | 日志串 `doRevokeMsg xmlSrvMsgId=%d talker=%s isGet=%s` |
| 自我撤回 | `modelsimple.d1->J(String,String,MessageInfo,String)` | 类内 `MicroMsg.NetSceneRevokeMsg` + 形状 |
| 消息对象 | `MessageInfo#setType(int)` / `#a1(String)` | 撤回专用类型 268445456/268445458/285222674 与撤回文案 |
| 存储层 | `g9.Sd(long,MessageInfo,boolean)` | 从 `g9.a(MessageInfo,boolean,boolean)` 锚点按形状定位 |
| 渲染/监听 | `ui.chatting.RevokeMsgListener#callback` | 类名未混淆 |

定位结果按 `(versionCode, APK 大小, APK 修改时间)` 缓存到微信自己的缓存目录，升级微信后自动重扫。首次扫描约 7 秒（182 MB、18 个 dex），之后每次启动约 30 ms。

## 关键坑：Tinker 热修包

微信会下载 Tinker 热修（`/data/data/com.tencent.mm/tinker/patch-*`）。如果在 `Application#attach` 阶段按类名加载目标类，拿到的是 **base.apk 里的旧类副本**，hook 全部挂空——现象是「安装成功、状态正常、运行时一次都不触发」。本模块在 `Application#onCreate` 之后再定位，用运行时真实的 ClassLoader，hook 才落到实际执行的类上。

## 构建

没有用 Gradle：`aapt2 + javac + d8(r8.jar) + zipalign + apksigner`，一条 `build.sh` 出包。

```bash
export ANDROID_JAR=$ANDROID_HOME/platforms/android-29/android.jar
export R8_JAR=$ANDROID_HOME/build-tools/35.0.0/lib/r8.jar     # 或任意 r8.jar
export KEYSTORE=/path/to/release.jks KS_PASS=... KEY_ALIAS=...
bash build.sh          # 产物在 dist/
```

不设 `KEYSTORE` 时输出未签名包。`libs/libxposed-api-102.jar` 是官方 API stub（Apache-2.0），仅供编译；运行期由 LSPosed 提供。

## 使用

LSPosed 里启用模块，作用域只有微信（`staticScope=true`，不能也不需要再加作用域），然后强行停止微信再打开。模块没有桌面图标，设置页从 LSPosed 的模块条目进入。

## 验证方式

`tools/dexscan.py` 是同一套定位算法的桌面版，可以直接对着微信 APK 复核：

```bash
python3 tools/dexscan.py <wechat.apk> --dump-invokes 'Lw41/u;->c(Ljava/lang/String;JLcom/tencent/mm/modelbase/p0;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V'
```

真机判定以「撤回后消息是否还在」为准；模块自带的拦截记录会写到 `[self]` / `[peer]` / `[storage]` 条目。
