# 平台兼容性

V1.0.0 已完成 Phase 4 工程验收。各平台的证据来自不同阶段的构建，实测范围和分发前待验证项目见 [V1.0 双产品验收记录](v1.0-validation.md)。本文把各平台的官方最低要求、本工程实际配置、已有运行证据与尚未验证的缺口放在一处，供升级依赖、规划验收和排查环境问题时查阅。

- “官方最低”取自 Compose Multiplatform 1.12.2 的[兼容性页面](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html)（页面日期 2026-10-15）与 [Kotlin/Wasm 配置](https://kotlinlang.org/docs/wasm-configuration.html)。官方内容会变化，升级前重新核对，以官方为准。
- “已有证据”只记录实际运行过的结论和记录位置，不代表该平台的所有版本都可用。**没有证据的格子写“未验证”，不写“预计可用”。**
- [GitHub Actions](v1.0-validation.md#github-actions) 在 `c82d956` 上的三层工作流均通过，生成 8 份双产品归档。云端运行覆盖无凭据构建、单测与打包。实机安装、GUI 交互、签名与凭据服务验证见下文。

[Workbench Phase 4](v1.1-workbench-validation.md) 单独验收。iPhone 6s（iOS 15.8.8）在独立测试宿主验证离线样例交互，另在 `4bc00c3` 验证[受控流式首段及尾段实屏、竖屏键盘和 Keychain 冷启动恢复](v1.1-workbench-validation.md#iphone-6s-受控验收)。长流跟随在真机离屏场景验证，手动键入、滚动、物理横屏和按 Home 退后台仍待验。`9155c91` 已为 Workbench Web 内置离线中文字体 `NotoSansSC-Regular.woff2`，Chrome 159 与 Safari 27.2 生产包在阻断外网时均可正常绘制中英日界面与内置中文样例（任意动态输入中的罕见汉字或 Emoji 仍可能触发系统字体回退）。

Workbench 在 `2a72c5d` 上使用回环 HTTPS 服务与临时证书完成三端受控验收。iPhone 17 Pro 模拟器（iOS 26.4）验证首段实绘、旋转不断流、软键盘与长文本。Pixel_10_Pro 模拟器（Android 17，API 37）在默认配置下拒绝自签名证书，临时 `androidTest` 仅在测试进程内信任回环证书，验证首段语义与重建不断流。两端退后台均只取消一次，恢复不重发。macOS 26.7.3 打包应用（ad hoc 签名）在隔离用户目录验证实际窗口、最小化恢复不断流、五次停止与长输出。iOS 与 macOS 停止后正文均未出现迟到标记。三端设备凭据跨进程恢复与清除通过，已扫描的日志、存储与诊断副本均无合成哨兵命中。

在 `26cf01e` 上，Windows 11 x64 未签名 MSI 安装版已验证单实例流式、停止和 Credential Manager 跨进程恢复与清除。macOS arm64 打包版双实例已验证换钥互斥、新槽写入后中止恢复及历史删除与清空。未覆盖另外两个中断点、DMG 安装与公证。iPhone 13 Pro 和 Android 真机受控流式、公共 CA 实网及真实模型服务 A/B 仍待验。

Debian 13 x86-64 以非特权解包 DEB、Xvfb 和隔离 Keyring 验证。基线存在 GC 后重新加载 libsecret 时阻塞的问题，修复候选在默认堆和主动 Full GC 下均通过受控流式及跨进程凭据复测。无 Secret Service 时选择设备保存会被阻断，自动回退用例未通过，显式选择会话可用。系统级安装、物理桌面和 Windows/Linux 安装版双实例仍待验。详见[桌面验收与构建复核](v1.1-workbench-validation.md#桌面验收与构建复核)。

## 1. 平台与本工程配置

| 平台 | 官方最低（CMP 1.12.2） | 本工程配置 |
|---|---|---|
| Android | Android 5.0（API 21） | minSdk 24，compileSdk / targetSdk 37；位图只放 `mipmap-nodpi`，API 26+ 的 Adaptive Icon XML 放 `drawable-v26`，API 24/25 回退到位图 |
| iOS | iOS 14 | 部署目标 15.0；`iosArm64`（真机）与 `iosSimulatorArm64`（Apple Silicon 模拟器），未配置 x86-64 模拟器 |
| macOS | macOS 13 arm64 | Desktop/JVM，DMG；字节码 JVM 17，`macosPackage` 仅供 `jpackage` 使用 |
| Windows | Windows 10（x86-64、arm64） | Desktop/JVM，MSI |
| Linux | Ubuntu 20.04（x86-64、arm64） | Desktop/JVM，DEB |
| Web | 支持 WasmGC 的浏览器：Chrome/Chromium 119+、Firefox 120+、Safari 18.2+ | `wasmJs`，生产包须经 HTTP(S) 访问；直连 `https://api.github.com` CORS，缓存使用 `AppPreferences` |

官方只支持 64 位平台。桌面运行要求 JDK 11+，打包原生发行版要求 JDK 17+；本工程字节码目标为 JVM 17，构建使用 JDK 21。JNA 5.19.1 的 jar 内带有 darwin-aarch64/x86-64、linux-aarch64/x86-64、win32-aarch64/x86-64 的原生库（本机检查 jar 目录所得）。

## 2. 运行证据与缺口

V1.0 两款应用在 GT6-CAR 和 Pixel_10_Pro 上各通过 19 项仪器测试，并验证了独立冷启动、主题隔离、Terminal 凭据跨进程恢复与清除、`GT6-CAR`（API 33）Wi-Fi 断开与恢复的 `HostPanel` 实时回调（`在线 ↔ 离线 ↔ 在线`），以及 `Pixel_10_Pro`（API 37 只读实例）`ACCESS_LOCAL_NETWORK` 权限拒绝与允许双分支（允许后私网 `HEAD` 返回 200 及 `15 s` 前台自动巡检启停）和 `Wi-Fi ↔ 蜂窝` 回调。Pixel 修复版已通过蜂窝和 Wi-Fi 前台全断与恢复验证。iOS 模拟器和 iPhone 13 Pro 已验证 Terminal Keychain 跨进程恢复与清除，真机还验证了 Showcase 覆盖升级和双应用共存。

Windows 11 x64 和 Codex 云端 Debian 13 x86-64 各通过 110 项 JVM 测试和实网探测。Windows 通过 Terminal MSI 安装、交互会话首帧及 Credential Manager 跨进程读写清理。Linux 通过 DEB 解包、Xvfb 交互、SQLite 持久化和隔离 GNOME Keyring 验收。Xvfb 下 Skiko 创建 OpenGL 上下文失败后自动回退，未覆盖物理 GPU。macOS `KrossForgeTerminal.app` 已完成 ad-hoc 签名、DMG 校验以及完整 GUI 文本录入、回环探活、Keychain 跨重启恢复清除、删除与 SQLite 完整性验收（未验公证与 DMG 安装）。Chrome 159 与 Safari 27.2 均通过两种跨域探测，未捕获异常为 0。Safari 复测使用包含 Skiko 尾调用兼容处理的新生产包。详见[验收记录](v1.0-validation.md)。

### V0.3 历史证据（仅适用于表中提交）

| 平台 | 已有实际运行证据（记录位置） | 未验证 |
|---|---|---|
| Android | `GT6-CAR`（设备报告 `release=16` / `SDK 33`，横屏 `2000x1200 @ 320dpi`）与 `Pixel_10_Pro(AVD)`（Android 17 / API 37）在 `22c92a3` 各自通过 17/17 `connectedDebugAndroidTest`（含 `AndroidSecureStorageTest`、搜索历史与车机横屏 IME 适配）及 7 模块 52/52 `testAndroidHostTest`；双端冷启动 1 条首帧日志并核对 `V0.3.0` 徽标，`GT6-CAR` 完成实网列表截图（`74422f1` 亦验证 `sahat/satellizer` 详情），并补验真机真实 UI `401` 失效令牌自动清理及 `AndroidKeyStore` 跨重启 PAT 恢复/清理（`PID 3819 → 14357`，恢复 `29 / 30` 认证配额）（见 [V0.3](v0.3-validation.md) / [V0.1](v0.1-validation.md)） | API 24–32 真机；Release R8/签名与分发 |
| iOS | Xcode 26.4.1（含 CI `macos-26`）`iphonesimulator` 与 `iphoneos` 签名构建（`codesign --verify`）及 7 模块 `iosSimulatorArm64Test`（51/51）通过；`iPhone 17 Pro`（iOS 26.4.1）模拟器冷启动存活（PID `71810`）、OSLog 首帧日志与 `V0.3.0` 截图通过；`iPhone 13 Pro`（iOS 27.2.1）真机签名构建、`codesign --verify`、`devicectl` 安装及存活、`idevicesyslog` 首帧日志通过，并完成手工实网列表/详情（`orphytype/glint`、`whereareme/FireFlyCCW`）与 device-only Keychain 跨重启 PAT 恢复/清理（`PID 48230 → 48266`）（`idevicescreenshot` 受 iOS 27 `screenshotr` 服务失效限制）（详见 [V0.3](v0.3-validation.md)） | iOS 15 到 26.3 运行；远端自动化截屏（iOS 27 无 `screenshotr` 服务）；TestFlight / App Store 分发 |
| macOS | `macOS arm64` `22c92a3` 7 模块 `jvmTest` 65/65（含 `VersionBadgeTest`），打包生成 `.app`（`ad-hoc` 签名及 234 资源 `codesign --verify` 通过）与 91 MB `KrossForge-1.0.0.dmg`（`hdiutil verify VALID`）；`.app` 存活与首帧日志、24,576 字节 `explorer.db` 创建、桌面运行时匿名搜索通过，并完成已打包 `.app` GUI 手工列表/详情（`badoo/Reaktive`、`realm/realm-kotlin`）与 `login.keychain-db` 跨重启 PAT 恢复/清理（`PID 8892 → 20108`）（详见 [V0.3](v0.3-validation.md)） | DMG 实际安装、正式开发者签名与公证 |
| Windows | Windows 11 x64（`$WINDOWS_HOST`）`22c92a3` 通过 65/65 `jvmTest`、`KrossForge-0.3.0.msi` 打包与管理员 `msiexec /i /qn` 常规静默安装（写入 `Program Files` 与卸载注册表 `KrossForge \| 0.3.0`）；**交互 Session 1** 下 `DesktopCredentialSmoke` 双进程 Credential Manager 读写清理通过，已安装 `KrossForge.exe` 存活 10 秒、输出 1 条首帧日志、创建 24,576 字节 `explorer.db`、stderr 零 Skiko 报错，桌面截图核对新版 K 图标与 `V0.3.0`；已安装库完成匿名搜索（详情遇同 IP `RateLimited`；`70fb95b` 曾通过 `JetBrains/kotlin` 详情）（见 [V0.3](v0.3-validation.md)） | 正式代码签名；真实应用 UI 内 PAT 跨重启持久化恢复 |
| Linux | Codex 云端 Debian 13 x86-64 `22c92a3` 通过 65/65 `jvmTest` 与 `krossforge_0.3.0_amd64.deb` 打包解包；Xvfb 实测 1 条首帧日志、创建 24,576 字节 `explorer.db`、`V0.3.0` 首页截图与 Explorer 跳转；`bwrap` 隔离用户总线与 GNOME Keyring 跨进程读写清理通过；打包运行时通过匿名搜索与 `JetBrains/kotlin` 详情（`70fb95b` 亦验证过界面搜索/详情与 SQLite 收藏交互）（见 [V0.3](v0.3-validation.md)） | 容器外常规 root `dpkg -i` 安装、真实桌面会话 GPU 渲染与设备级 Secret Service 跨重启恢复 |
| Web | `22c92a3` 通过 7 模块 `wasmJsBrowserTest` 53/53、`bootstrap.test.cjs` 18/18 与 `wasmJsBrowserDistribution`；Chrome 生产包确认 `#loading.hidden=true`、`#app.lang="zh-Hans"`、1 条首帧日志、`V0.3.0` 首页与实时 Explorer 列表/`SnapKit/Masonry` 详情头像截图；macOS Safari 27.2 在匿名 `core` 配额重置后确认首页 `ready=true`、`#app.lang="zh-Hans"`、1 条首帧日志、0 告警/0 错误/0 rejection，并完成 `ExplorerListRoute`（20 条）与 `ExplorerDetailRoute/JetBrains/kotlin` 实网加载（详见 [V0.3](v0.3-validation.md) / [V0.1](v0.1-validation.md)） | Firefox 实测与辅助技术可访问性 |

Windows 早期在 SSH Session 0 检查凭据库曾返回 `ERROR_NO_SUCH_LOGON_SESSION`（`1312`），后续已通过交互 **Session 1** 计划任务实测 Credential Manager 双进程读写与清理通过；Linux 的凭据测试使用 `bwrap` 独立挂载空间内的标准用户总线和 GNOME Keyring 默认集合。 [V0.3 验证记录](v0.3-validation.md)

## 3. 能力与平台

| 能力 | Android | iOS | Desktop/JVM | Web/Wasm |
|---|---|---|---|---|
| 共享 Showcase（主题、中/英/日、计数） | 支持 | 支持 | 支持 | 支持 |
| GitHub Explorer（搜索、详情、Releases、Contributors） | Ktor Android 直连 `https://api.github.com` | Ktor Darwin 直连 `https://api.github.com` | Ktor CIO 直连 `https://api.github.com` | Ktor JS 直连 `https://api.github.com`（CORS） |
| 仓库列表、详情与本地收藏持久化 | SQLDelight（`AndroidSqliteDriver`） | SQLDelight（`NativeSqliteDriver`，链接 `-lsqlite3`） | SQLDelight（`sqlite-driver` + `sqlite-jdbc`） | 不编入 SQLite；写入 `AppPreferences`（`StorageSettings` + 内存回退） |
| 可选 GitHub PAT 凭据保护 | AndroidKeyStore AES-GCM，密文在 `noBackup` | Keychain，仅本设备 | macOS Keychain / Windows Credential Manager / Linux Secret Service（JNA） | `InMemorySecureStorage`（仅会话内存，不持久化） |
| 主题、语言与筛选偏好 | `AppPreferences`（`SharedPreferences`） | `AppPreferences`（`NSUserDefaults`） | `AppPreferences`（`java.util.prefs.Preferences`） | `AppPreferences`（`StorageSettings` + 内存回退） |
| 启动日志 | Logcat | OSLog | 终端输出 | 浏览器 Console |
| 分发物 | Debug APK | Xcode 工程（模拟器 / 开发签名真机） | DMG / MSI / DEB，须在对应系统打包 | 静态 Wasm 分发 |

设备安全存储不可用（Linux 没有 Secret Service、native 库缺失、凭据库被锁定等）时，PAT 仅在会话内存中使用并提示用户，不回退到 `AppPreferences` 或明文存储；见[开发者指南](../guides/developer-guide.md#5-设备凭据的安全存储)与 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)。

## 4. 构建主机要求

| 目标 | 构建主机与前置条件 |
|---|---|
| Android | JDK 21 与 Android SDK Platform 37；仪器测试需要模拟器或设备 |
| iOS Framework 与 Swift 宿主 | 仅 macOS，完整 Xcode（本机 26.4.1，仅 Command Line Tools 不够） |
| Desktop 运行与编译 | 任意系统；`compose.desktop.currentOs` 只带当前系统的原生库 |
| Desktop 打包 | `packageDistributionForCurrentOS` 只能打当前系统的包：macOS 出 DMG；Windows 出 MSI，需要 WiX 3.0+；Linux 出 DEB，需要 `fakeroot`（来源：JDK 21 `jpackage` 文档，以官方为准） |
| Web | 任意系统；浏览器测试需要 Chrome，并设置 `CHROME_BIN` |

操作命令见[构建与测试](../guides/build-and-test.md#1-准备环境)。

## 5. 已知限制

- Web 首次加载需下载应用与 Skiko 两个 Wasm。三款宿主的[生产配置](../../config/webpack.config.d/production.js)对 Webpack 单个产物和入口分别设置 9 MiB、640 KiB 告警线。Workbench 离线字体由 Gradle 另行复制，需单独检查。生产包不分发 JS 源码映射。
- 三款 iOS 宿主的最低版本均为 15.0。Xcode 26.4.1 链接模拟器宿主时仍会报告 Skiko ICU 对象的构建版本偏高，核验范围见下文。
- iOS 模拟器验证仅覆盖 Apple Silicon，未配置 x86-64 模拟器目标。真机验证范围按产品单独记录。
- Linux 的设备凭据存储要求会话总线上有 Secret Service 和已有的默认集合，应用不会自行创建集合。安全存储不可用时，Explorer 的可选 GitHub PAT 仅在会话内存中使用。Workbench 可显式选择仅本次会话。选择保存到设备后，若无法确认旧槽已清或新写入结果，Workbench 会阻断发送并提示恢复，详见 [ADR 0013](../adr/0013-workbench-request-diagnostics.md)。
- Web 没有设备级凭据库，不承诺与移动端、桌面端等同的安全强度；可选 PAT 与服务会话密钥仅保存于当前页面会话内存（`SessionMemory`），刷新后清空。
- Compose Multiplatform Web 1.12.2 在关闭 `Dialog` / `AlertDialog` 后，DOM 无障碍树（`#cmp_a11y_root`）会清空或停留在已关闭对话框节点，直至再次打开弹窗或刷新页面；不影响 Skia 画布渲染、键鼠点击、路由与数据持久化，但影响 Web 屏幕阅读器无障碍访问。
- Workbench 在 Pixel 模拟器横屏展开 Gboard 后可用高度约 116 dp，曾将编辑区挤至 0 dp 并裁切计费提示。首版改用整页共享滚动，实际输入、滚至完整发送栏的截图与仪器回归 3/3 均在首版完成。二版（`df16222`）将无界输出面板上限设为 120 dp，键盘展开与收起时跟随焦点切换滚动容器，四端 92 项测试含宽屏双列回归。二版模拟器键盘、车机横屏与各平台实机键盘仍待验。

### iOS 模拟器 ICU 链接告警

Skiko 0.150.2 的 `skiko-iosSimulatorArm64Main` KLib 内含 `default/targets/ios_simulator_arm64/included/libicu.a`。取 arm64 切片后，`libicu.icudtl_dat.o` 与三个 Debug 静态 Framework 内的同名成员逐字节一致。`vtool -show-build` 显示模拟器对象的 `LC_BUILD_VERSION` 为 `IOSSIMULATOR 18.5`，真机 arm64 对象为 `IOS 12.0`。

`otool -l` 显示两者只有 `__TEXT,__const` 非空（6,296,800 字节），`__text`、`__data` 和所有节的重定位数均为零。`nm -m` 显示唯一外部定义为 `_icudt_skiko74_dat_skiko`，`nm -u` 无输出。该成员仅提供 ICU 常量数据，未引用 iOS 18.5 API。保留链接告警，不改写上游对象或关闭其他部署版本检查。升级 Skiko 后应重新核对成员、节与符号。

本次在 iOS 26.4.1 模拟器验证三款宿主的中、英、日启动首帧与文字显示，未运行 iOS 15 模拟器。真机历史证据见 [Workbench Phase 4 验收记录](v1.1-workbench-validation.md#iphone-6s-受控验收)。

## 6. 升级时的复核清单

1. 先读官方兼容页：[Compose Multiplatform 兼容性](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html)和 [Kotlin Multiplatform 兼容性指南](https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html)（Kotlin / Gradle / AGP / Xcode 对应关系），并更新本文第 1 节。
2. 版本集中在 `gradle/libs.versions.toml`，`build-logic` 共用同一份目录；升级后先运行 `./gradlew :build-logic:convention:test checkArchitecture`。架构检查从 Gradle 的实际依赖取数，取数方式失效时 `model-sanity` 会报错，而不是空转通过。
3. Detekt 目前只有 2.x Alpha，它基于的 Kotlin 编译器版本应与项目同代；升级 Kotlin 次版本前，先核对 Detekt 的对应关系，并运行 `./gradlew qualityCheck`。详见[静态检查指南](../guides/static-analysis.md#6-升级工具)。
4. 再按[构建与测试](../guides/build-and-test.md)运行各目标的测试与构建，并把当轮实际结果记入新的验证记录。
