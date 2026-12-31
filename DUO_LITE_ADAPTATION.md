# Retroid Pocket Duo Lite 适配说明

本分支已同步 TboiDroid Duo v0.3.6（上游 `e481fb2`，含 v0.3.2 的 Steam 云存档/被启动器改过的游戏导入、v0.3.3 的 AYN Thor 声音与触控修复、无法读取的进行中局恢复、v0.3.4 的宽屏铺满与 `MenuPad`/`PadButtons` 确认键设置、v0.3.5 的联机同版本校验/菜单重排/进行中局进度副本与 Steam Cloud 修复、以及 v0.3.6 的 `PadHeld` D-pad 与扳机分离；支持 Repentance+ v1.9.7.22 与 v1.9.7.20 双版本，APK 需同时打包 `libisaac.so` 与 `libisaac-1.9.7.22.so`），并在此基础上针对 **Retroid Pocket Duo Lite + GammaOS Next Lite** 做了三项适配：双屏显示、ABXY 按键、简体中文界面。本地适配改动全部位于 Android 层（清单 / Java / 资源 / 面板脚本），不涉及 native 代码。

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

### 修复（改用游戏自身键位表）

宿主层不再猜「现在算不算游玩态」，也不再做任何 ABXY 位置重映射；v0.3.4 上游把菜单与游玩态的手柄映射收敛到 `MenuPad` / `PadButtons` 后，本地只在 `MenuPad` 上加一道 Duo Lite 保护：

- `android/java/org/tboi/recomp/MenuPad.java`：
  - `isDuoLite()` 检测 GammaOS Next Lite 的 `com.gammaos.rpduolite.frameworkres.overlay` 包；命中时 `fixed() == true`，强制 `setting = false`、`choice = PadButtons.BY_NAME`，使 `PadButtons.menu()`、`PadButtons.play()`、`PadButtons.app()`、`PadButtons.says()` 全部恒等，A/B/X/Y 按标签透传；
  - `shown()` 在 Duo Lite 上返回 `RIGHT`（物理右 A 确认），使主菜单「控制」状态行显示「确认键：右侧」而非误导性的「下方」；
  - `choose()` 在 Duo Lite 上不写入 `menu_accept` 偏好，忽略设备里可能残留的旧设置。
- `android/java/org/tboi/recomp/Launcher.java`：`controlsPage()` 在 `MenuPad.fixed()` 时隐藏「确认键（右侧/下方）」设置行，避免误触把菜单 A/B 对调。
- `android/java/org/tboi/recomp/ControlsView.java` 与上游 v0.3.6 保持一致（仅注释说明）；v0.3.6 的 `PadHeld` 把 D-pad/扳机按键与轴状态分离，`padKeyBit(MenuPad.key(e, playing()))` 在 Duo Lite 上仍等价于按标签透传；v0.3.0 时期的 Lua 快照状态判断（`readLuaModal` / `inGame`）已随上游删除，不再需要。
- 游戏侧手动一次性设置：在游戏内 **KEY CONFIG** 页把四个射击动作的按钮槽改成任天堂位置，其余（移动、摇杆、炸弹、菜单确认/取消）保持默认：

| KEY CONFIG 行 | 右列按钮槽改绑为 |
|---|---|
| 向上射击 | X（上） |
| 向下射击 | B（下） |
| 向左射击 | Y（左） |
| 向右射击 | A（右） |

绑定由游戏自身配置持久化（实测退出重进后保留；设备上未生成 PC 常见的 `inputconfigs.dat`，存储位置由游戏内部决定）。触控虚拟面键同样按标签发位，自然跟随新绑定。

| 场景 | A（右） | B（下） | X（上） | Y（左） |
|---|---|---|---|---|
| 游戏内正常游玩 | 向右射击 | 向下射击 | 向上射击 | 向左射击 |
| 标题页 / 暂停菜单 / 弹窗 / Boss 与楼层提示 / 输入框 | **确认** | 取消 | 丢弃 | 地图 |

这样宿主没有状态判断、没有 120ms/快照延迟窗，也不存在 Boss/楼层提示、Mod 菜单、输入框等盲区；菜单保持游戏原本的 A 确认、B 取消。若游戏键位被恢复为默认（清数据、重灌游戏数据等），射击方向会回到 Xbox 默认绑定，届时在 KEY CONFIG 重新改一次即可。不修改 GammaOS 的 `abxy_swap`，所有逻辑在 App 内完成。

---

## 3. 简体中文界面

上游只自带英、西、法、德、俄五种语言的界面文本，新增简体中文：

| 文件 | 内容 |
|---|---|
| `android/res/values-zh-rCN/strings.xml` | 主菜单、导入、存档、Steam 云存档、模组、联机、Steam 账号、Mod 库、触控布局、版本提示等全部 276 项（272 条 + 4 组复数），含 `steam_waiting` 等复数形式 |
| `android/assets/panel/panel.js` | `WORDS`（28 项）与 `ROOM_NAME`（24 项）的 `zh` 条目 |
| `android/assets/panel/unlock.js` | `UNLOCK`（16 条角色解锁条件）的 `zh` 条目 |
| `android/assets/panel/tell.js` | `STAT`（属性变化词）的 `zh` 条目；`OURS` 加入 `'zh'` |
| `android/assets/panel/texts.js` | 道具、饰品、卡牌、药丸效果说明新增第 7 列中文（见提交 `e422fa9`） |

副屏面板根据游戏语言 `Strings.lang` 自动选择 `zh`。系统语言或游戏语言为简体中文时生效。

---

## 4. 改动文件一览

```
M  android/AndroidManifest.xml                   (Launcher 移入 :game 进程；v0.3.4 新增 SavesUp 服务)
M  android/java/org/tboi/recomp/MenuPad.java     (Duo Lite 强制标签透传：忽略 temp_abxy_layout_mode 与 menu_accept，fixed() 隐藏设置行，shown() 返回右侧)
M  android/java/org/tboi/recomp/Launcher.java    (controlsPage 中 Duo Lite 隐藏「确认键」设置行)
M  android/java/org/tboi/recomp/ControlsView.java (仅注释；与上游 v0.3.6 一致，面键由 MenuPad 按标签透传)
M  android/assets/panel/panel.js                 (zh 词条)
M  android/assets/panel/unlock.js                (zh 词条)
M  android/assets/panel/tell.js                  (zh 词条、OURS 加入 'zh')
M  android/assets/panel/texts.js                 (第 7 列中文道具说明)
A  android/res/values-zh-rCN/strings.xml         (276 项中文界面文本)
```

## 5. 构建与验证

- `aapt2` 资源编译与链接通过（含 `values-zh-rCN`）；全量 Java 源码 `javac` 编译通过（仅 deprecated API 警告）；
- 全部面板 JS 通过 `node --check`；
- 中文字符串 276/276 项与上游英文一一对应，格式化占位符一致；
- 同步 v0.2.1 之前的同补丁构建 APK 已在 RP Duo Lite 上通过 `apksigner verify` 与 `cmd package compile -m verify -f`；v0.3.0 构建的同签名 APK 已在实机确认按键正常；v0.3.3 的双版本库与最终 KEY CONFIG 按键方案已由用户实机确认；v0.3.6 为最新合并基线。

构建沿用本仓库原有脚本（`android/build_android.py` / `android/package_duo.sh`），无需修改 native 层。v0.3.1 起 APK 须同时包含上游 release 的 `libisaac.so`、`libisaac-1.9.7.22.so` 与 `libopenal.so`（前两者分别对应游戏 v1.9.7.20 与 v1.9.7.22，`GameCode` 按 `isaac.segs.bin` 自动选择）。v0.3.4 起上游以 `MenuPad` / `PadButtons` 统一处理手柄确认键（`menu_accept` 偏好 + 设置行），v0.3.6 新增 `PadHeld` 分离 D-pad/扳机状态；本地适配下 Duo Lite 的 `MenuPad.fixed()` 恒为 true，忽略确认键偏好并隐藏设置行，面键始终按标签透传。

## 6. 已知限制

- 副屏文字使用游戏自带位图字体绘制，中文能否正常显示取决于游戏包内的中文字形。
- 本适配仅针对 RP Duo Lite（GammaOS Next Lite）验证；其他机型仍按上游默认行为运行（`isDuoLite()` 返回 false）。
