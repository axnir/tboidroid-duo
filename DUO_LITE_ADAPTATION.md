# Retroid Pocket Duo Lite 适配说明

本分支已同步 TboiDroid Duo v0.3.0（上游 `3b38d1c`），并在此基础上针对 **Retroid Pocket Duo Lite + GammaOS Next Lite** 做了三项适配：双屏显示、ABXY 按键、简体中文界面。本地适配改动全部位于 Android 层（清单 / Java / 资源 / 面板脚本），不涉及 native 代码。

---

## 1. 双屏不显示的根因与修复

### 现象

在 RP Duo Lite 上，主屏正常，下屏只剩黑色 `PanelBack` 背景；系统日志出现：

```
WindowManager: GammaOS: presentations of uid 10163 on display 1 hidden
```

### 根因

GammaOS 的 `WindowManagerService` 对副屏上的 `TYPE_PRESENTATION`(2037) / `TYPE_APPLICATION_OVERLAY`(2030) 窗口有两项策略：

1. `gammaPresentationWindowChanged()`：只有所属进程 `hasVisibleActivities()` 为真时才放行副屏窗口；
2. `gammaPresentationsFollowProcess(uid, shown)`：可见性按 **UID** 而非进程跟踪。同一 UID 下**任意一个进程**从「有可见 Activity」变成「没有」，就把该 UID 的全部 Presentation 隐藏。

上游把 `Launcher` 放在主进程，`IsaacActivity` 与 `PanelBack` 放在 `:game` 进程。从主界面点 Play 时，主进程的 `Launcher` 结束，触发 `onProcessActivityVisibilityChanged(uid, false)`，把 `:game` 进程的副屏面板一起隐藏。AYN Thor 没有这套策略，所以上游未遇到。

对照 `Azahar-RF-GP`：它同样使用 `Presentation` 显示副屏，但清单里没有任何 `android:process`，全应用单进程，因此不会触发隐藏。

### 修复

`android/AndroidManifest.xml`：

```xml
<activity android:name=".Launcher" android:process=":game" ... />
```

让 `Launcher`、`IsaacActivity`、`PanelBack` 三者同在 `:game` 进程，UID 可见性不再跨进程抖动。

没有选择「删掉 `:game` 改成全应用单进程」，因为 `IsaacActivity.onDestroy()` 依赖 `killProcess(myPid())` 重置原生游戏状态（原生层不支持同进程二次 `NativeBridge.start()`）。把 Launcher 拉进 `:game` 既保住了该语义，也保留了 `PanelBack` 与 `IsaacActivity` 之间的按键转发引用。

### 与 GammaOS 副屏设置的关系

- `persist.gammaos.secondary_display.packages` 白名单只影响 **Activity 的启动位置**（`adjustLaunchDisplayForGammaSecondaryPackages`），不豁免 Presentation 的隐藏策略；本修复不依赖白名单。
- GammaOS Next Lite 的「游戏内 XMB 覆盖层」（`gammaos-nano --overlay`，由 `sys.gammaos.nano.show_overlay` 控制、长按电源键唤出）是系统级全屏覆盖层，会盖住下屏。它属于设备设置，不在本 App 可写权限内（SELinux `persist_gammaos_prop`）；不要在游戏内长按电源键唤出它。

---

## 2. ABXY 按键适配

### 现象与冲突

以撒的键位按 Xbox 语义硬编码，且「射击方向」与「菜单确认/取消」共用同一组位（`ControlsView.java`）：

| 游戏内位 | 射击方向 | 菜单作用 |
|---|---|---|
| `BTN_A` | 向下 | **确认** |
| `BTN_B` | 向右 | 取消/返回 |
| `BTN_X` | 向左 | 丢弃 |
| `BTN_Y` | 向上 | 地图 |

RP Duo Lite 是任天堂排布（右 A、下 B、上 X、左 Y），GammaPad 默认（不开启 `persist.gammaos.gamepad.abxy_swap`）按**按键标签**发系统键码。因此单一静态映射无法同时满足：

- 射击要按物理位置（右→向右、下→向下、上→向上、左→向左）；
- 菜单确认要按物理 A（右位）。

上游的 `abxyByPosition` 只认 AYN 掌机的系统设置 `temp_abxy_layout_mode=1`，GammaOS 没有该设置。

### 修复

`android/java/org/tboi/recomp/ControlsView.java`：

- `isDuoLite(Context)`：通过 `com.gammaos.rpduolite.frameworkres.overlay` 包识别 RP Duo Lite；
- `readPadLayout()`：`temp_abxy_layout_mode` 显式 `1` → 按位置、`0` → 按标签；未设置时 Duo Lite 默认按位置；
- `inGame`：由 `pollState()` 每帧更新。上游 v0.3.0 的 `stateBuf[18]`（`ANDROID_GAME_PAUSE`，暂停菜单/弹窗）与 `stateBuf[22]`（`ANDROID_GAME_OVER`，死亡结算页，换算为 `OVER`）负责原生状态判断；本地再叠加 `snapshot.lua` 的 `g:IsPaused()` / `p:IsDead()`，仅当 `inRun != 0 && stateBuf[18] == 0 && !snapPaused && !snapDead` 时为游玩态，因此标题页、暂停菜单、弹窗、Boss 与新楼层提示画面、房间过渡、死亡页都会被正确识别为菜单态（`readLuaModal()` 用不带 limit 的 `split` 解析 G/K 行，避免 `g:IsPaused()` 被后续字段遮蔽）；
- `padKeyBit()`：仅当 `abxyByPosition && inGame` 时使用按位置映射，其余情况使用标签映射；
- `padSays()`（TypeBox 文本输入的确认/取消）：始终走 `padKeyBitByLabel()` 按标签语义判断，避免文本输入界面在游玩态下被位置映射对调。

| 场景 | A（右） | B（下） | X（上） | Y（左） |
|---|---|---|---|---|
| 游戏内正常游玩 | 向右射击 | 向下射击 | 向上射击 | 向左射击 |
| 标题页 / 暂停菜单 / 弹窗 | **确认** | 取消 | 丢弃 | 地图 |

不修改 GammaOS 的 `abxy_swap`，所有逻辑在 App 内完成。

---

## 3. 简体中文界面

上游只自带英、西、法、德、俄五种语言的界面文本，新增简体中文：

| 文件 | 内容 |
|---|---|
| `android/res/values-zh-rCN/strings.xml` | 主菜单、导入、存档、模组、联机、Steam 账号、Mod 库、触控布局等全部 216 条，含 `steam_waiting` 复数形式 |
| `android/assets/panel/panel.js` | `WORDS`（28 项）与 `ROOM_NAME`（24 项）的 `zh` 条目 |
| `android/assets/panel/unlock.js` | `UNLOCK`（16 条角色解锁条件）的 `zh` 条目 |
| `android/assets/panel/tell.js` | `STAT`（属性变化词）的 `zh` 条目；`OURS` 加入 `'zh'` |
| `android/assets/panel/texts.js` | 道具、饰品、卡牌、药丸效果说明新增第 7 列中文（见提交 `e422fa9`） |

副屏面板根据游戏语言 `Strings.lang` 自动选择 `zh`。系统语言或游戏语言为简体中文时生效。

---

## 4. 改动文件一览

```
M  android/AndroidManifest.xml                  (Launcher 移入 :game 进程)
M  android/java/org/tboi/recomp/ControlsView.java (isDuoLite / readPadLayout / inGame / padHat)
M  android/assets/panel/panel.js                 (zh 词条)
M  android/assets/panel/unlock.js                (zh 词条)
M  android/assets/panel/tell.js                  (zh 词条、OURS 加入 'zh')
M  android/assets/panel/texts.js                 (第 7 列中文道具说明)
A  android/res/values-zh-rCN/strings.xml         (216 条中文界面文本)
```

## 5. 构建与验证

- `aapt2` 资源编译与链接通过（含 `values-zh-rCN`）；全量 Java 源码 `javac` 编译通过（仅 deprecated API 警告）；
- 全部面板 JS 通过 `node --check`；
- 中文字符串 216/216 条与上游英文一一对应，格式化占位符一致；
- 同步 v0.2.1 之前的同补丁构建 APK 已在 RP Duo Lite 上通过 `apksigner verify` 与 `cmd package compile -m verify -f`；v0.3.0 尚未在实机上复测。

构建沿用本仓库原有脚本（`android/build_android.py` / `android/package_duo.sh`），无需修改 native 层。

## 6. 已知限制

- 副屏文字使用游戏自带位图字体绘制，中文能否正常显示取决于游戏包内的中文字形。
- 本适配仅针对 RP Duo Lite（GammaOS Next Lite）验证；其他机型仍按上游默认行为运行（`isDuoLite()` 返回 false）。
