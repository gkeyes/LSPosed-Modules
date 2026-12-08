# 微信 8.0.80（3220）撤回链路逆向记录

目标机：微信 8.0.80 / versionCode **3220**（注意与公开实现的 3202 不是同一个构建），LSPosed 2.2.2，API 102。

## 一、实测结论：三层各有一个坑

| 层 | 做法 | 结果 |
| --- | --- | --- |
| `Application#attach` 里装 hook | 按类名加载目标类 | ❌ 251 个方法全部安装成功，运行时 0 次触发 |
| 同上 + 扫描定位 | 用 DEX 现场定位 | ❌ 同样 0 次触发 |
| `Application#onCreate` 之后再定位 | 用运行时 ClassLoader | ✅ 立即命中 |

原因：微信运行的是 **Tinker 热修包**（`/data/data/com.tencent.mm/tinker/patch-<id>/`，含 `tinker_classN.apk`）。`attach` 阶段加载到的目标是 base.apk 里的旧副本，hook 挂在了不会被执行的类上。这是「装上了、状态正常、就是不生效」最常见的成因。

判定方法：把目标类的**全部方法**插桩，做一次操作看有没有任何调用。本项目就是用这一步否掉前两版实现的。

## 二、撤回链路（3220 实测）

```
对方撤回
  └─ sysmsg 下发
       ├─ ja.d(String xml, String root, String) -> Map      ← 解析，键 .sysmsg.revokemsg.*
       ├─ w41.u.j7(String, Map, NetScene) -> q0             ← 分发（doRevokeMsg 的唯一调用者）
       └─ w41.u.c(String talker, long svrId, NetScene, String replaceMsg, String, String)
             ├─ g9.U3(talker, svrId)          找原消息
             ├─ MessageInfo#setType(...)      改成撤回类型
             ├─ MessageInfo#a1(content)       改成撤回文案
             └─ g9.Sd(msgId, msg, true)       落库

自己撤回
  └─ UI 撤回 → NetScene(594 /cgi-bin/micromsg-bin/revokemsg)
       ├─ modelsimple.d1.onGYNetEnd → d1.J(String, String, MessageInfo, String)
       └─ 本地也有 dm.run() 之类直接改对象再 g9.Sd 的路径
```

关键常量：撤回状态的类型是 **268445456 / 268445458 / 285222674**（`0x10002710` / `0x10002712` / `0x11002712`），**不是 10000**。

`10000` 是普通系统提示消息（「你已添加了…」），拿它当撤回判据会两个方向都错：拦不到撤回，又会误伤系统提示。

`MessageInfo#v3()` 只是给 flags 置 `| 4`（撤回标记位），`v3()` 的实现是 `l1(F | 4)`。

## 三、为什么不能只 hook 一个方法

- `setType(int)` 这种三行 setter 会被 ART 内联，hook 它本身不可靠
- 撤回有多个入口：对方撤回走 `u.c`，自己撤回走 `d1.J` 或本地直改，离线补拉又是一条
- 每个构建都会重命名：3220 是 `w41.u`，3202 是 `c61.t`，8.0.69 是 `iy0.u`

所以最终形态是「语义层拦 `u.c` / `d1.J`」+「消息层拒绝撤回类型和撤回文案」+「存储层拒绝撤回行写入」，四层各自独立，任一层生效都能保住消息。

## 四、和公开实现的差异

参考 `Xposed-Modules-Repo/io.github.yylsping.wechatantirecall`（libxposed API 102）：

- 它按 `(versionName, versionCode)` 查表，表里只有 8.0.69/3022 和 8.0.80/3202；3220 会 `findVersionSpec == null` 直接不装 hook
- 它明确**不拦自己撤回**：`isSend != 0` 时 `return chain.proceed()`，注释是 *self revoke … native handling preserved*
- 它的拦法是「跳过本地覆写 → 750 ms 后插一条新消息 + 可点击『一条消息』span 跳回原文」，不改渲染器

本项目按字符串/形状现场定位，不查表；自己撤回和对方撤回都拦；没有引入可点击 span 那套 UI 改动。

## 五、复核方法

```bash
# 1. 定位（桌面）
python3 tools/dexscan.py wechat-8.0.80-3220.apk --out hits.json

# 2. 看某个方法的调用目标
python3 tools/dexscan.py wechat.apk --dump-invokes 'Lw41/u;->c(...)V'

# 3. 真机：把目标类全类插桩，做一次操作，看 logcat 有没有任何一次调用
adb logcat -s WxNoRevoke:* | grep TRACE
```

第 3 步是判断「hook 到底挂没挂对类」的唯一可靠手段——安装日志、LSPosed 状态、模块自检全部通过也不代表 hook 在运行时会被调用。
