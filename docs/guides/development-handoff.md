# 开发交接与后续建议

当前项目版本为 **1.0.0**，已完成 [Phase 4 工程验收](../platform-support/v1.0-validation.md)。先读 [README](../../README.md)、[模块边界](../architecture/module-boundaries.md) 与 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)；新增产品遵循[新产品接入指南](product-onboarding.md)；改构建、规则或 CI 时再读 [开发者指南](developer-guide.md)、[静态检查指南](static-analysis.md)、[持续集成](ci.md) 与 [ADR 0010](../adr/0010-engineering-toolchain-and-ci.md)。[原始需求 V1.0](../architecture/requirements-v1.0.md) 是长期目标，不是已实现清单。

当前主构建共 23 个有效 Gradle 模块，包含九个宿主与十四个共享模块。三个 iOS 工程由 Xcode 构建。Terminal 入口为 `products/terminal/app`，独立宿主位于 `apps/terminal*App`。各平台测试与限制见 [V1.0 实施计划](../architecture/v1.0-terminal-plan.md)。产品隔离与公共 API 决策见 [ADR 0012](../adr/0012-v10-terminal-product-and-api-stability.md)。

编辑页保存凭据时传入用户确认的目标快照，检测到过期编辑时提示重新打开。浏览器历史仅携带路由及 UUID，凭据不进入路由或可恢复状态。目标与历史订阅会立即响应本实例写入，订阅期间每 5 秒重读一次共享存储，宿主销毁时关闭平台并取消巡检。

## V0.3.0 已验收的工程基线（提交 `22c92a3`）

- **当时的十个有效 Gradle 模块**：Android、Desktop、Web 三个应用模块；Logging、Preferences、Security、Design System、Explorer Domain、Explorer Data、Showcase 七个共享模块。iOS 是原生 Xcode 宿主，链接静态 `KrossForgeShared`（附带 `-lsqlite3`），不计入 Gradle 模块；`build-logic` 是 included build，同样不计入。
- **Showcase 与客户端全栈**：保留主题、中英日共享文案与自适应布局，首页切换为持久化主题/语言（`AppPreferences`），并提供进入 **GitHub Explorer**（`HomeRoute` → `ExplorerListRoute` → `ExplorerDetailRoute`）的 Compose Navigation 2.10.0 路由（Wasm 通过 `bindToBrowserNavigation()` 绑定浏览器历史栈）。
- **DI、网络与本地缓存**：`ShowcaseApp` 通过 `ShowcaseScopeViewModel` 跨配置变更保留 `explorerDataModule` 与 `showcaseExplorerModule` 的局部 `KoinApplication`（在宿主 `onCleared()` 关闭；测试覆写路径经 `DisposableEffect` 释放）；Ktor 3.6.2 全 6 端直连 `https://api.github.com`；非 Web 端采用 SQLDelight 2.4.1（`AndroidSqliteDriver` / `NativeSqliteDriver` / `sqlite-driver` + `sqlite-jdbc`）持久化列表缓存、详情 ETag 与本地收藏，Web 端写入 `AppPreferences`；搜索历史通过 Domain `ExplorerSearchHistoryStore` 与 `PreferencesSearchHistoryStore` 隔离在 Data 层；头像由 Coil 3.6.3 + 无参 `KtorNetworkFetcherFactory()` 加载。
- **凭据安全边界**：`SecureStorage` 位于 `:foundation:core:security`。可选 GitHub PAT（`ghp_` / `github_pat_`）在 Android/iOS/Desktop 经系统安全存储持久化，在 Web 退化为会话内存（`SessionMemory`）。收到 `401` 自动清除已存 PAT 并提示重输；部分子端点失败保留主数据并通过 `partialIssue` 降级提示。

### V0.3 验证边界与缺口

- **全端补齐验证（2026-12-10，提交 `22c92a3`）**：
  - 本机质量与全端共享单测：`./gradlew qualityCheck` 通过（10 模块 / 14 项目依赖 / 8 Wasm 闭包，Detekt 基线保持 3 条，`:build-logic:convention:test` 20/20）；7 模块单测 `jvmTest` **65/65**（含三语 `VersionBadgeTest`，在 macOS / Windows 11 / Debian 13 均实跑通过）、`testAndroidHostTest` **52/52**、`iosSimulatorArm64Test` **51/51**、`wasmJsBrowserTest` **53/53**、Node `bootstrap.test.cjs` **18/18**。
  - Android：`GT6-CAR`（设备报告 `release=16` / `SDK 33`，`2000x1200 @ 320dpi`）与 `Pixel_10_Pro(AVD)`（Android 17 / API 37）均通过 **17/17** `connectedDebugAndroidTest`，双端安装最新 Debug APK 冷启动单条首帧日志并截屏确认 `V0.3.0` 徽标；`GT6-CAR` 完成真机实网列表截图、`401` 失效令牌自动清理与 `AndroidKeyStore` 跨重启 PAT 恢复/清理（`PID 3819 → 14357`，恢复 `29 / 30` 认证配额）。
  - iOS：`iPhone 17 Pro`（iOS 26.4.1）模拟器构建、冷启动存活（PID `71810`）、OSLog 单条首帧日志与 `V0.3.0` 截图通过；`iPhone 13 Pro`（iOS 27.2.1）真机签名构建、`codesign --verify --deep --strict`、`devicectl` 安装与存活、无新增崩溃报告、`idevicesyslog` 单条首帧日志通过，并补验真机手工实网列表/详情（`orphytype/glint`、`whereareme/FireFlyCCW`）与 device-only Keychain 跨重启 PAT 恢复/清理（`PID 48230 → 48266`）（`idevicescreenshot` 因 iOS 27 无 `screenshotr` 服务受限）。
  - macOS Desktop：产出 `.app`（`ad-hoc` 签名及 234 资源校验通过）与 91 MB `KrossForge-1.0.0.dmg`（`hdiutil verify VALID`）；`.app` 输出单条首帧日志、生成 `explorer.db`，并补验已打包 `.app` GUI 手工列表/详情（`badoo/Reaktive`、`realm/realm-kotlin`）与 `login.keychain-db` 跨重启 PAT 恢复/清理（`PID 8892 → 20108`）。
  - Windows 11 x64（`$WINDOWS_HOST`）：产出 `KrossForge-0.3.0.msi` 并以管理员 `msiexec /i /qn` 完成常规静默安装（写入 `Program Files` 与卸载注册表 `KrossForge | 0.3.0`）；交互 **Session 1** 下完成 Credential Manager 双进程读写清理、已安装 `KrossForge.exe` 10 秒存活、单条首帧日志、SQLite 创建、stderr 零 Skiko 报错，并截取交互桌面确认新版图标与 `V0.3.0`；已安装应用库完成匿名搜索（详情遇同 IP `RateLimited`）。
  - Linux 桌面（Codex 云端 Debian 13 x86-64）：产出并解包 `krossforge_0.3.0_amd64.deb`，Xvfb 下输出单条首帧日志、创建 SQLite 并截取 `V0.3.0` 首页与 Explorer 跳转画面；`bwrap` 隔离用户总线与 GNOME Keyring 跨进程读写清理通过；打包运行时完成匿名搜索与 `JetBrains/kotlin` 详情请求。
  - Web / Wasm：生产分发通过；Chrome 实跑首页 `V0.3.0`、单条首帧日志、`ExplorerListRoute` 实网列表（20 条）与 `ExplorerDetailRoute/SnapKit/Masonry` 详情头像截图；Safari 27.2 在配额重置后实测 `ready=true`、`#app.lang="zh-Hans"`、单条首帧日志、0 告警/0 错误/0 rejection，并完成 `ExplorerListRoute`（20 条）与 `ExplorerDetailRoute/JetBrains/kotlin` 实网详情。
  - 云端 CI 与打包（提交 `22c92a3`）：`CI`**4/4**、`Platforms`**4/4**、手动 `Package`**4/4** 全绿，生成并上传 4 份未签名分发产物。
- 仍待补齐的验证缺口：Linux 容器外常规 root `dpkg -i` 安装、真实桌面 GPU 渲染与设备级 Secret Service 跨重启恢复；Windows/Linux 桌面真实应用 UI 内跨重启 PAT 恢复（双进程凭据冒烟已通过）；`iPhone 13 Pro` 远端命令行截屏（iOS 27 无 `screenshotr` 服务）；Firefox、无障碍读屏、DMG 实际安装；Android API 24–32 与 iOS 15–26.3 低版本运行；Release 签名、公证、R8 与 TestFlight 分发验证。 [V0.3 验证记录](../platform-support/v0.3-validation.md)

## 架构设计交接

- 新增产品时先确定业务端口、宿主能力和资源所有者。[产品装配设计](../adr/0008-product-composition-and-contracts.md)
- 改凭据行为时区分 Showcase UI 提示/`401` 清理策略、`DefaultExplorerTokenStore` 修订号控制，以及 `:foundation:core:security` 按 `(service, account)` 隔离的系统后端。改持久化格式（SQLDelight 表、`PreferencesSearchHistoryStore` 或 `AppPreferences` 缓存键）时检查升级与降级兼容，详见 [组合根与资源生命周期](../architecture/module-boundaries.md#组合根与资源生命周期)。

## 工程化交接

- **提交前运行 `./gradlew qualityCheck`**：汇总架构检查、三语文案键与占位符检查、5 个 Foundation 模块 `checkKotlinAbi`、ktlint、Detekt 与 `build-logic` 单元测试。`ktlintFormat` 会改写源码，运行后必须检查 `git diff`；Detekt 新增发现必须修复，不得放入 `config/detekt/baseline.xml`；仅在契约变更经评审且目标齐全时用相应模块的 `updateKotlinAbi` 更新。改动门禁或升级 Kotlin 后执行 `python3 build-logic/test_foundation_abi.py`，复核缺失目标保护与 API 变更拦截。
- **`build-logic` 是 included build**：与主构建共用 `gradle/libs.versions.toml`，升级 Kotlin 或 AGP 时优先运行 `:build-logic:convention:test checkArchitecture`。
- **Detekt 为 `light` 分析模式**：只做语法级分析，由 `DetektInputProvider` 规约扫描范围，详见[静态检查指南](static-analysis.md)。
- **CI 与门禁**：三层工作流已在 Phase 3 同步纳入 Foundation ABI 基线检查、Terminal 四端构建与 `package.yml` 产品选择参数，历史运行结果见 [V1.0 验收记录](../platform-support/v1.0-validation.md)；后续持续稳定后可由仓库管理员按需在 GitHub 配置 required status checks（不以代码改动仓库设置）。

## 继续开发时的关键陷阱

- **工具链与签名**：使用 JDK 21 daemon/toolchain、JVM 17 bytecode；`agp = 9.3.1` 与 Kotlin `2.4.21` / Gradle `9.5.0` 对齐；Coil `KtorNetworkFetcherFactory()` 在 `showcase` 中保持无参调用，避免将 `io.ktor.client.*` 直接泄漏出 Data 模块。
- **iOS**：仅 Command Line Tools 不够；静态 Framework `KrossForgeShared` 需在 Xcode 工程 Debug/Release `OTHER_LDFLAGS` 保留 `-lsqlite3`；个人 Team ID 仅放各自宿主下由 Git 忽略的 `Signing.local.xcconfig`。
- **宿主副作用**：共享语言不写全局 Locale、`AppleLanguages` 或 Navigator；Android 系统栏由宿主根据最新主题设置。Web 挂载于 `#app`，文案预读成功且正文首帧有效绘制后才提交 Ready；日志统一通过注入的 `AppLogger`，绝不记录 PAT 或未脱敏响应体。
- **Android 兼容**：`mipmap-nodpi` + `drawable-v26` 自适应图标；保留 `junit4.v2` `createAndroidComposeRule` 并关注测试前后 `SharedPreferences` 清理避免偏好污染用例独立性。

## V1.0.0 交接与后续工作

1. **回归基线**。代码提交 `c82d956` 的三层 CI 均已通过。标签 `v1.0.0` 包含[验收记录](../platform-support/v1.0-validation.md)和 5 个 Foundation 模块的 ABI 基线。
   - 两个产品共用 Design System 的 `KrossForgeLazyListScrollbar` 和 `KrossForgeColumnScrollbar`。改动时同时检查列表、编辑页和窄屏滚动容器。
   - Showcase 与 Terminal 已通过 Safari 27.2 复测，Workbench 已完成 Safari 27.2 离线三语与纯本地校验（跨源 HTTPS 流式待验，详见下文第 4 条）。三个 Web 宿主均在解包 Skiko 后处理 JS 到 Wasm 的尾调用。升级 Compose、Skiko 或压缩器时，按[Web 验收记录](../platform-support/v1.0-validation.md#web)复核压缩产物、首屏和输入后的实际画面。
   - Android 默认网络观察器已改为按网络身份处理回调。Pixel API 37 修复版的前台断网、恢复、切网及离线冷启动均通过。GT6-CAR 的 Wi-Fi 断开与恢复来自修复前的实测。发布前如需同一构建的双设备证据，需补测车机。
   - macOS 打包应用已通过 GUI 操作、Keychain 跨进程恢复与清除、SQLite 完整性检查。
   - iPhone 开发描述文件有有效期，后续真机验证需核对签名状态。Windows MSI 已安装并通过 Session 1 验收，复测窗口时需核对启动器的子进程。Codex 云端 Debian 13 已完成 DEB 解包、Xvfb 交互和隔离密钥环验收。重连时使用当前会话「Set up SSH」提供的完整环境 ID 和主机指纹，保留 `%n` 以传递原始大小写。
2. **其余平台环境与发布补验**：在真实桌面 Linux 验证常规 `dpkg -i` 安装、真实 GPU 会话与 Secret Service 跨重启恢复（并按需补验 Windows/Linux 应用 UI 内 PAT 跨重启恢复）；补充 Firefox、无障碍读屏、DMG 实际安装与低版本设备验证。
3. **发布签名与分发准备**：按目标分发渠道补齐 Android Release R8/签名、macOS 公证、Windows 代码签名与 iOS TestFlight / App Store 构建。

## 下一产品

V1.1 Workbench（AI / LLM 接口工作台）已通过设计评审和 Phase 0 传输原型验证。用户确认首版面向开发者调试接口，验证流式响应、错误和耗时，手动对比两次结果。

1. 先读[需求与验收标准](../architecture/v1.1-workbench-requirements.md)中的 A/B 示例和 W01–W15，再核对 [ADR 0013](../adr/0013-workbench-request-diagnostics.md)。
2. Phase 3 入口在 `products/workbench/app` 与 `apps/workbench*App`。默认离线，服务页始终操作真实本地配置。实测模式的调试、历史、对比共用同一个产品实例。手动发送和重试会访问完整 HTTPS 地址。真实凭据不得用于自动化。
3. Phase 2 的数据入口为 `createWorkbenchRepository`。产品实例持有一份 `WorkbenchRepository`，销毁时关闭。Android 传应用上下文，JVM 工厂为挂起函数。启动和窗口恢复时调用 `refresh`，遇到 `Pending` 禁止发送，通过 `recover` 重新核对设备槽位。显示 `StorageMode` 和 `CredentialState`，区分仅会话、未输入、需要恢复及设备保存。
   - 保存、改址、轮换和删除传入用户看到的旧 `ChatTarget`。新建时才省略旧目标。设备保存须显式选择，配置名、模型及地址只能包含非敏感内容。
   - 每次发送创建新的 UUID。复用输入先 `prepareReuse`，编辑后重新准备，确认时将该对象与对应确认传给 `send`。独立调用底层执行器会绕开数据层的历史校验。发送前主动停止显示 `NotSent.Stopped`。请求已执行但摘要保存失败时保留结果，不重发。遇到 `Unconfirmed` 提示保存结果未确认，刷新后核对，不能直接重放操作。
   - 清空后释放页面上的固定项和派生草稿。关闭、删除和清空都不能将正文写入恢复状态。跨端验收需验证生命周期、路由、日志和敏感输入清理。详见[实施记录](../architecture/v1.1-workbench-plan.md)。
4. Phase 3 已合并。Phase 4 的 Windows 双进程测试修复已随 [PR #3](https://github.com/jzamir23/KrossForge/pull/3) 合并至 `36bf9cc`。[PR #4](https://github.com/jzamir23/KrossForge/pull/4) 修复离线样例历史返回时的回放位置，已合入 `c9e94d6`。候选 `5af75dd` 的 CI、Platforms、三产品 Package 都已通过，12 份归档已核对。[PR #6](https://github.com/jzamir23/KrossForge/pull/6) 合入 `9155c91`，内置 Workbench Web 离线中文字体并支持失败重试，同时将 `pre-push` 收敛为待推送引用完整父链扫描。发送与停止热区分离修复消除连点误停与重复请求后，Chrome 159 生产包已完成离线三语、受控 HTTPS 流式与错误边界、跨服务/改址确认、双窗口并发清空及隐私哨兵验收；Safari 27.2 生产包已完成离线三语、导航与窄屏滚动回归及服务页/实测页纯本地校验（Compose Multiplatform Web 1.12.2 关闭 `Dialog` 后 `#cmp_a11y_root` 失同步已记入兼容性限制）。

   [PR #7](https://github.com/jzamir23/KrossForge/pull/7) 合入 `2a72c5d` 后，以该基线完成三端原生受控验收。iPhone 17 Pro 模拟器验证首段实绘、旋转不断流、软键盘与长文本，Pixel_10_Pro 模拟器通过流式生命周期仪器测试 2/2，覆盖首段语义、重建与前后台切换。两端退后台单次取消，恢复均未重发。macOS 打包应用验证最小化恢复不断流、五次停止与长输出。三端均验证设备凭据跨进程恢复与清除，已检查的日志、存储与诊断副本未发现合成哨兵。

   手机横屏极短高修复分两轮验证。首版在 Pixel 模拟器横屏用 Gboard 实际输入、滚至完整发送栏并留图，仪器回归 3/3。二版（`df16222`）将无界输出限制在 120 dp，双向切换滚动容器时将获焦字段移入视口，补齐宽屏双列回归，Workbench App 四端 92 项通过。

   [PR #8](https://github.com/jzamir23/KrossForge/pull/8) 合入 `26cf01e` 后已核对 Platforms、Package 和三产品 12 份归档。Windows 11 MSI 单实例验证 Credential Manager 恢复与清除。macOS 打包版双实例验证新槽写入后的中止恢复及删除与清空后历史不复活。Debian 13 解包版在 GC 后复现 libsecret 重新加载引发的阻塞，保留原生绑定的候选已完成隔离 Keyring 复测。无 Secret Service 时，设备保存受阻，手动选择会话可用，自动回退用例未通过。后续测试加固需在对应平台重新核验。

   `4bc00c3` 的 [iPhone 6s 受控验收](../platform-support/v1.1-workbench-validation.md#iphone-6s-受控验收)使用隔离宿主。已验证实屏流式首段、竖屏系统键盘及 Keychain 跨进程恢复与清除。首段前后停止通过直接调用生产 Repository 验证。长流跟随和诊断脱敏在真机进程内离屏验证。下一步补手动键入与滚动、物理旋转和按 Home 退后台。

   2026-12-29 在 `master@3b9fde6` 之上对提交 `7ab5607` 中的两项改动完成多平台补验：`LiveResult.kt`（修改，SHA-256 前缀 `359193d2`）与 `LiveOutputRegressionTest.kt`（新增，SHA-256 前缀 `98693627`）。两项改动已随本分支提交 `7ab5607` 纳入候选，**未打标签、未发布**；本次文档更新未修改代码、构建配置、测试文件、`AGENTS.md` 或 `.github/` 文件。独立静态审查无阻断项，另记录 2 条低风险非阻断建议（`withScene` 初始化移入 `try/finally`，桌面/Web 滚轮 `UserInput` 窗口下「回到最新」的实时尾块索引与中断优先级）和 1 项已声明权衡。`qualityCheck`、Workbench 数据库迁移校验、14 模块 `jvmTest` 236/236 与 Workbench 四端共享测试 400/400 全部通过。

   macOS 打包版重跑 `createDistributable` 与 `packageDmg`，外部与只读挂载包签名校验和 `hdiutil verify` 通过；W12 其余两个中断点（失效标记提交后、旧槽清理后）强杀恢复通过，W10 缩放重排流式跟随通过。Chrome 159 完成视口重排、缩放等价输入、长流暂停/「回到最新」与停止校验；Safari 27.2 完成离线样例多视口、缩放等价视口、长流暂停/「回到最新」、160 行流式测试采样 59.32 FPS 与 Wasm 线性内存稳定性采样；两者未捕获异常与外连均为 0。Web 端 `fontScale > 1` 因 CMP Web 1.12.2 固定 `fontScale = 1f` 无生产入口，Safari 外部默认信任跨源 HTTPS 流式缺少已授权公共 CA 受控服务，两项保持受阻。

   Debian 13 与 Windows 11 的全模块 `jvmTest` 均 236/236 通过，DEB、MSI 与分发构建完成；两端以解包/分发包生产类双 JVM 通过 W12 三检查点强杀恢复、W13 单条删除与全量清空及冷重启，W10 单打包窗口软件渲染缩放跟随通过。Linux 原生 GNOME Keyring 通过三检查点及 ADR 0013 无 Secret Service 路径；Windows 原生 Credential Manager 受 SSH Session 0 `1312` 阻断，改用合成文件槽验证 W12。两端的两个完整 GUI 实例同时操作、Linux root `dpkg -i` 与物理桌面/GPU、Windows 硬件 D3D 与交互桌面仍待验。

   Android `Pixel_10_Pro` 模拟器完成仪器回归 3/3、二版横屏 Gboard 实际按键输入、W01 离线全流程 `POST=0` 及受控 HTTPS 首段实绘/旋转/暂停/错误/确认/真实时钟超时；iOS `iPhone 17 Pro 模拟器（iOS 26.4.1）` 完成三产品 Keychain 与 SQLite 交叉隔离、受控 HTTPS 流式与旋转、错误/确认/超时及单场景约束，模拟器 `TrustStore` 测试 CA 已移除并核对基线。`iPhone 6s（iOS 15.8.8）` 与 `iPhone 13 Pro（iOS 27.2.1）` 正式 Bundle ID（`1.0.0` / build `4`）均签名安装并冷启动成功，捕获单条首帧日志；隔离宿主验证三语文案、11 字段剪贴板脱敏、Keychain 三产品槽位隔离与跨进程恢复及 `LiveResult` 视口重排。Android 真机与 `GT6-CAR`、真机手动键入/滚动、物理旋转、6s 实体 Home 退后台及 13 Pro 的 iOS 27 CLI 截屏仍受阻。

   仍待补齐：Android 真机与 `GT6-CAR` 车机；真机手动键入与滚动、物理机身旋转、`iPhone 6s（iOS 15.8.8）` 实体 Home 退后台、`iPhone 13 Pro（iOS 27.2.1）` 的 iOS 27 CLI 截屏；Safari 外部默认信任跨源 HTTPS 流式与 Web 端 `fontScale > 1` 入口；macOS 安装与公证、Windows 原生 Credential Manager 双进程、Windows/Linux 两个完整 GUI 实例同时操作、Linux 系统安装与物理桌面/GPU。详见[验收记录](../platform-support/v1.1-workbench-validation.md)及[实施计划](../architecture/v1.1-workbench-plan.md)。真实服务 A/B 仍需单独确认目标、凭据使用范围和费用预算。

5. 后续实现按独立 PR 推进，遵循[新产品接入指南](product-onboarding.md)，保持 V1.0.0 的 Foundation ABI 基线。
