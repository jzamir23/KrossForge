# KrossForge

> 公开初始快照保留双产品 V1.0 工程基线与 Workbench Phase 1 实现。文档中的历史提交短号、PR 编号和验收结果来自原工程，不代表本快照的 Git 历史或新一轮 CI 结果。设备标识、原始证据和专用服务地址已替换为[占位符](SECURITY.md)。

**Kotlin Multiplatform Application Foundation** — 面向 Android、iOS、macOS、Windows、Linux、Web 的模块化应用基础工程。

**V1.0.0 已完成 Phase 4 双产品工程验收**。Showcase 内置 [GitHub Explorer](docs/adr/0011-github-explorer-and-client-architecture.md)，[Terminal](docs/adr/0012-v10-terminal-product-and-api-stability.md) 独立提供设备与服务诊断。两个产品共用 Foundation，拥有各自的宿主、数据库与凭据槽位。

**开发中 · Workbench（Phase 4 跨平台验收）**　面向开发者的 AI / LLM 接口工作台，首版聚焦流式响应、错误与耗时诊断、手动对比两次结果。参见[需求与验收标准](docs/architecture/v1.1-workbench-requirements.md)、[ADR 0013](docs/adr/0013-workbench-request-diagnostics.md)、[实施计划](docs/architecture/v1.1-workbench-plan.md)和[验收记录](docs/platform-support/v1.1-workbench-validation.md)。共享模块已有单次 Ktor 请求、响应解析、诊断计时、指标对比、凭据隔离和请求历史。默认打开离线样例。服务页管理真实本地配置与凭据。选择“进入实测”后，显式发送或重试会向所选 HTTPS 服务提交输入，可能产生费用。可停止接收、复用会话原文、对比和清除历史。可用 `./gradlew :apps:workbenchDesktopApp:run` 试用。

## KrossForge Terminal

Terminal 是独立的设备与服务诊断应用。添加服务地址后，可以手动探测或按 15、30、60 秒间隔前台巡检。总览分别显示本机网络和目标状态，详情展示最近 50 条记录与统计。复制摘要时排除目标名称、URL、备注和凭据。

公网目标必须使用 HTTPS。调试私网 HTTP 时，请勿发送敏感信息。目标和备注保存在本地，凭据请填入独立的 Bearer Token 输入框。浏览器只在当前会话保留凭据。平台限制和验收结果见 [Terminal 实施计划](docs/architecture/v1.0-terminal-plan.md)。

```sh
./gradlew :apps:terminalAndroidApp:assembleDebug
./gradlew :apps:terminalDesktopApp:run
./gradlew :apps:terminalWebApp:wasmJsBrowserDevelopmentRun
open apps/terminalIosApp/KrossForgeTerminal.xcodeproj
```

## GitHub 开源项目浏览器

在 Showcase 首页点击入口进入 **GitHub Explorer**（`HomeRoute` → `ExplorerListRoute` → `ExplorerDetailRoute`），基于 `https://api.github.com` 只读检索公开仓库并展示仓库详情、最新 Releases、贡献者与头像：

| 平台 | 网络、缓存与可选 PAT 凭据 |
|---|---|
| Android / iOS | Ktor 客户端（Android / Darwin 引擎）全端直连 GitHub REST API；SQLDelight SQLite 持久化列表缓存、详情 ETag 与收藏；可选 PAT 经 AndroidKeyStore / iOS Keychain 保存。 |
| Desktop/JVM（macOS / Windows / Linux） | Ktor CIO 引擎直连；SQLDelight `sqlite-driver` + `sqlite-jdbc` 持久化；可选 PAT 经 JNA 5.19.1 对接系统凭据库（不可用时降级为会话内存并提示）。 |
| Web/Wasm | Ktor JS 引擎直连 CORS 接口；不编入 SQLite 或设备密钥库，经 `AppPreferences`（`StorageSettings` 加不可写内存回退）本地缓存，可选 PAT 仅存于会话内存（`SessionMemory`）。 |

客户端仅支持只读 `GET`（列表搜索与详情页，含可选 `ghp_` / `github_pat_` PAT 提高限额；收到 `401` 自动清除已存 Token 并在 UI 提示；部分子端点失败时保留主数据并降级提示）。

## 跨平台核心能力

**屏幕适配以实际效果为验收标准，不限定布局方式。** 可按场景组合约束、比例、固定 dp/sp、内容自适应或平台专用布局；下述尺寸只是当前 Showcase 的实现基线，不是后续所有页面的强制规则。

- 六个平台、四类运行环境：Android、iOS、Desktop/JVM、Web/Wasm。
- 客户端基础设施：
  - `:foundation:core:logging`：统一 `AppLogger`，Kermit 2.2.0 仅在日志模块内部。
  - `:foundation:core:preferences`：`AppPreferences` 封装 `multiplatform-settings` 1.3.0，持久化主题、语言、筛选条件与 Web 本地缓存（不保存凭据）。
  - `:foundation:core:security`：`SecureStorage` 统一封装 AndroidKeyStore AES-GCM `noBackup`、iOS device-only Keychain、Desktop JNA 5.19.1 与 Wasm `InMemorySecureStorage`。
  - 装配与导航：`products/showcase` 经 `KoinIsolatedContext` + `ShowcaseScopeViewModel` + `koinViewModel` 隔离装配页面依赖并跨配置变更保留（不注册全局 `startKoin`），经 `navigation-compose` 2.10.0 实现类型安全路由（Wasm 绑定 `bindToBrowserNavigation()`），并由 Coil 3.6.3 + `KtorNetworkFetcherFactory()` 加载头像。
- 共享 Showcase：实际平台信息、System/Light/Dark 主题、System / English / 中文 / 日本語切换、计数/重置、局部 saveable 状态。
- 多语言支持：使用 `compose.components.resources` 管理 `values/strings.xml`（英文）、`values/strings-zh.xml`（`zh_` 中文键）、`values/strings-ja.xml`（`ja_` 日文键）。`LocalAppLanguage` 在当前 Showcase 根节点显式选择；System 识别中文与日语（例如 `ja-JP`），其余回退英文。手动切换不修改进程 Locale、iOS `AppleLanguages` 或浏览器 Navigator，并保留页面滚动。该选择只作用于共享文案，不自动改变原生组件、日期/数字格式或宿主标题，取舍见 [ADR 0002](docs/adr/0002-scoped-localization-and-host-effects.md)。
- Design System：语义颜色、Typography/sp、间距、形状与布局 Token；600/840 dp 分类，水平边距按内容宽度 4% 并限制在 16–32 dp，内容宽度上限 1200 dp。分栏按 `weight` 等比分配，仅在每列满足最小可读宽度时使用双列；窄窗口或大字体可回退单列，不按屏幕比例缩放字号。
- Android 位图统一放 `mipmap-nodpi`，不维护多套密度目录；API 26+ Adaptive Icon XML 放 `drawable-v26`。图片密度策略与 Compose 自适应布局独立。
- 共享单元测试与 Android Compose 交互 / Activity recreation 测试；Android 系统栏跟随应用的有效主题。Web 的 Loading / Failed 界面独立于 Compose 挂载容器，当前语言文案预读成功、正文首次有效绘制且宿主接受 Ready 后才结束 Loading；文案失败可原地重试，切换失败保留旧文案；JS/Wasm 启动失败可刷新重试。Web 宿主按实际显示语言同步 `#app.lang`（`en` / `zh-Hans` / `ja`），不改 Navigator。
- 统一 Kotlin 日志：`AppLogger` 由宿主注入，Kermit 2.2.0 作为内部后端。共享正文首次有效绘制后记录一条带平台名的 Info 日志；Android/iOS 每个进程一次、桌面每次运行一次、Web 每次页面加载一次。Web 启动失败不误报成功。查阅 [ADR 0003](docs/adr/0003-unified-app-logging.md) 与 [日志检查方式](docs/guides/build-and-test.md#7-启动日志检查)。
- iOS SwiftUI 宿主与共享 Framework 的直接集成；Desktop 的 DMG/MSI/DEB 本机打包配置。

## 验证状态

[V1.0 验收记录](docs/platform-support/v1.0-validation.md) 汇总了六端实测、449 项本地测试、三层 CI 和 Foundation 公共接口基线。标签 `v1.0.0` 标记工程验收范围。面向用户分发前仍需按渠道完成发布签名、公证和安装验证。

### V0.3 历史基线

- **质量门禁与全模块单测（2026-12-10，提交 `22c92a3`）**：`./gradlew qualityCheck`（10 模块 / 14 项目依赖 / 8 Wasm 闭包、`ktlintCheck`、`detekt`、`:build-logic:convention:test` 20/20）通过；7 个共享模块单测 `jvmTest` **65/65**（含三语 `VersionBadgeTest` 验证 `V0.3.0`）、`testAndroidHostTest` **52/52**、`iosSimulatorArm64Test` **51/51**、`wasmJsBrowserTest` **53/53**、Node `bootstrap.test.cjs` **18/18** 全部通过。
- **Android 真机与模拟器**：`GT6-CAR`（设备报告 `release=16` / `SDK 33`，`2000x1200 @ 320dpi`）与 `Pixel_10_Pro(AVD)`（Android 17 / API 37）各自通过 17/17 `connectedDebugAndroidTest`；双端冷启动均输出 1 条首帧日志并截屏确认 `V0.3.0` 徽标；`GT6-CAR` 完成实网列表截图、`401` 失效令牌自动清理与 `AndroidKeyStore` 跨重启 PAT 恢复/清理（`PID 3819 → 14357`，恢复 `29 / 30` 认证配额）。
- **iOS 模拟器与真机**：`iPhone 17 Pro`（iOS 26.4.1）模拟器构建、冷启动存活（PID `71810`）、OSLog 首帧日志与 `V0.3.0` 截图通过；`iPhone 13 Pro`（iOS 27.2.1）真机签名构建、`codesign --verify`、`devicectl` 安装及存活、无新增崩溃报告与 `idevicesyslog` 首帧日志通过，并完成手工实网列表/详情（`orphytype/glint`、`whereareme/FireFlyCCW`）及 device-only Keychain 跨重启 PAT 恢复/清理（`PID 48230 → 48266`）（`idevicescreenshot` 受 iOS 27 `screenshotr` 服务失效限制）。
- **macOS 桌面端**：生成 `.app`（`ad-hoc` 签名与 234 资源 `codesign --verify` 通过）与 `KrossForge-1.0.0.dmg`（`hdiutil verify VALID`）；`.app` 输出首帧日志、创建 SQLite 数据库，打包运行时完成匿名搜索，并完成已打包 `.app` GUI 手工列表/详情（`badoo/Reaktive`、`realm/realm-kotlin`）与 `login.keychain-db` 跨重启 PAT 恢复/清理（`PID 8892 → 20108`）。
- **Windows 桌面端**：Windows 11 x64 通过 65/65 `jvmTest`、`KrossForge-0.3.0.msi` 打包与管理员 `msiexec /i /qn` 常规安装（注册表 `KrossForge | 0.3.0`）；在交互 **Session 1** 完成 Credential Manager 跨进程读写清理、已安装 `KrossForge.exe` 10 秒存活、首帧日志、SQLite 创建、零 Skiko 报错及桌面 `V0.3.0` / 新图标截图；已安装库完成匿名搜索（详情遇同 IP `RateLimited`）。 [V0.3 验证记录](docs/platform-support/v0.3-validation.md)
- **Linux 桌面端**：Codex 云端 Debian 13 x86-64 通过 65/65 `jvmTest` 与 `krossforge_0.3.0_amd64.deb` 打包解包；Xvfb 实测首帧、`V0.3.0` 首页截图与 Explorer 跳转；`bwrap` 隔离 GNOME Keyring 跨进程读写清理通过，打包运行时完成匿名搜索与 `JetBrains/kotlin` 详情。 [V0.3 验证记录](docs/platform-support/v0.3-validation.md)
- **Web / Wasm**：`wasmJsBrowserDistribution` 通过；Chrome 生产包确认首帧日志、`#app.lang="zh-Hans"`、`V0.3.0` 首页及 `ExplorerListRoute` / `ExplorerDetailRoute`（`SnapKit/Masonry` 头像与 Releases）截图；Safari 27.2 在配额重置后确认首页 `ready=true`、`#app.lang="zh-Hans"`、1 条首帧日志、0 告警/0 错误/0 rejection，并完成 `ExplorerListRoute`（20 条）与 `ExplorerDetailRoute/JetBrains/kotlin` 实网请求。
- **云端 CI 与待验收项**：提交 `22c92a3` 的 GitHub Actions `CI`、`Platforms`与手动 `Package`均为 **4/4 通过**（并上传 4 份未签名分发产物）；剩余待补包括 Linux 容器外常规 `dpkg -i` 与真实桌面 GPU、Windows/Linux 应用 UI 内跨重启 PAT 恢复、Firefox、无障碍读屏、DMG 实际安装，以及 Release 签名/公证/R8。 [V0.3 验证记录](docs/platform-support/v0.3-validation.md)

## 工程结构

```text
apps/
  androidApp/                           Android 宿主
  iosApp/KrossForge.xcodeproj/          SwiftUI / Xcode 宿主
  desktopApp/                           macOS / Windows / Linux JVM 宿主
  webApp/                               wasmJs 浏览器宿主
  terminalAndroidApp/                   Terminal Android 宿主
  terminalDesktopApp/                   Terminal 桌面宿主
  terminalWebApp/                       Terminal 浏览器宿主
  terminalIosApp/                       Terminal SwiftUI / Xcode 宿主
  workbenchAndroidApp/                  Workbench Android 宿主
  workbenchDesktopApp/                  Workbench 桌面宿主
  workbenchWebApp/                      Workbench 浏览器宿主
  workbenchIosApp/                      Workbench SwiftUI / Xcode 宿主
products/workbench/app/                 Workbench 组合根、共享 UI 与静态 Framework
products/workbench/domain/              Workbench 请求、服务与历史契约、响应状态、诊断计时和指标对比
products/workbench/data/                Workbench Ktor 传输、SSE 解析、设备凭据、SQLite 与 Web 快照
products/terminal/app/                  Terminal 组合根、共享 UI 与静态 Framework
products/explorer/domain/               GitHub Explorer 模型、规则、Repository/Token 端口
products/explorer/data/                 Ktor 客户端、SQLDelight/AppPreferences 缓存、Koin 模块
products/terminal/domain/               监控目标、探测记录及巡检端口
products/terminal/data/                 网络状态、探测、历史与凭据管理
products/showcase/                      组合根、Navigation、ViewModel、Coil 与共享 UI
foundation/core/logging/                AppLogger 与平台日志适配
foundation/core/preferences/            AppPreferences 与 multiplatform-settings 适配
foundation/core/security/               SecureStorage 与系统凭据库（Android/iOS/Desktop/Web）
foundation/presentation/appframe/       语言作用域、文案预读、主题模式与首帧协调
foundation/presentation/designsystem/   共享主题与自适应基础
build-logic/                            Convention Plugins、架构检查与质量任务（included build）
config/detekt/                          Detekt 配置与基线
.github/                                GitHub Actions 工作流与复合 Action
```

目前有 **23 个有效 Gradle 模块**，其中 9 个是 Android、Desktop 和 Web 宿主，14 个是共享模块。Showcase 组合 Explorer，Terminal 与 Workbench 各自装配同域 Domain 与 Data，三个产品共用五个 Foundation 模块。三个 Xcode 宿主和 included build `build-logic` 不计入主构建模块总数。模块边界由 `./gradlew checkArchitecture` 检查，规则见[模块边界](docs/architecture/module-boundaries.md#规则与检查的对应)。

基础包名为 `io.github.jiangwz.krossforge`，Android namespace `.android` 与 Showcase Application ID / iOS bundle ID `.showcase` 独立管理。

## 工具链

| 项目 | 版本 |
|---|---|
| Kotlin / Compose Compiler | 2.4.21 |
| Compose Multiplatform | 1.12.2 |
| Material3 | 稳定版 1.9.0，避开 CMP 当前默认 Alpha |
| 日志后端 | Kermit 2.2.0，由 `AppLogger` 隔离 |
| 格式 / 静态检查 | ktlint 1.8.0 / Detekt 2.0.0-alpha.7，以 CLI 运行；见 [ADR 0010](docs/adr/0010-engineering-toolchain-and-ci.md) |
| AGP / Gradle Wrapper | 9.3.1 / 9.5.0 |
| JDK / JVM bytecode | JDK 21 LTS / JVM 17 |
| Android | compileSdk / targetSdk 37，minSdk 24 |
| iOS | iOS 15.0+，arm64 设备与 Apple Silicon 模拟器；兼容工具链对齐 Xcode 26.4 |

版本及插件集中维护在 [`gradle/libs.versions.toml`](gradle/libs.versions.toml)。Wrapper、daemon JVM criteria 和 Xcode 原生参数保留其原生配置位置。macOS 的 `jpackage` 要求包版本首段大于 0，因此 `macosPackage = 1.0.0` 单独维护。它与当前项目版本数值相同，旧版 DMG 也使用过这个版本，请结合提交和校验和识别产物。

## 快速开始

先安装/选择 **JDK 21**，将 `JAVA_HOME` 和 IDE 的 Gradle JDK 指向它。Android Studio 自带 JBR 不一定是 21；默认 JDK 11 不能用于本工程构建。通过 `./gradlew --version` 核实实际运行版本。Android SDK 路径放本地 `local.properties`，不要提交本机路径。

所有命令从项目根目录运行；Windows 使用 `gradlew.bat`。

```sh
# 提交前质量检查：架构边界、三语文案、Foundation ABI 基线、ktlint、Detekt 与 build-logic 单元测试（不含各平台测试）
./gradlew qualityCheck

# 共享逻辑与全客户端数据层测试
./gradlew jvmTest

# Android
./gradlew :apps:androidApp:assembleDebug
./gradlew :apps:androidApp:connectedDebugAndroidTest

# macOS / Windows / Linux，运行后关闭窗口结束
./gradlew :apps:desktopApp:run
./gradlew :apps:desktopApp:packageDistributionForCurrentOS

# Web，开发服务器需手动停止
./gradlew :apps:webApp:wasmJsBrowserDevelopmentRun
./gradlew :apps:webApp:wasmJsBrowserDistribution
```

Android APK：`apps/androidApp/build/outputs/apk/debug/`。桌面分发：`apps/desktopApp/build/compose/binaries/`。Web 分发：`apps/webApp/build/dist/wasmJs/productionExecutable/`，必须通过 HTTP(S) 服务访问，不能直接双击 `index.html`。

### iOS

安装完整 Xcode 并完成首次启动与 iOS SDK 初始化，再打开 `apps/iosApp/KrossForge.xcodeproj`，选择 **KrossForge** scheme 和 Apple Silicon iOS 模拟器运行。仅 Command Line Tools 不够。真机 Team ID 通过 Git 忽略的 `apps/iosApp/Signing.local.xcconfig` 配置，不写入共享 Xcode 工程；模拟器不需要这个文件。详见 [真机签名设置](docs/guides/build-and-test.md#真机签名仅本机)。

```sh
./gradlew :products:showcase:linkDebugFrameworkIosSimulatorArm64
xcodebuild -project apps/iosApp/KrossForge.xcodeproj -scheme KrossForge -sdk iphonesimulator -configuration Debug CODE_SIGNING_ALLOWED=NO build
```

Xcode 构建阶段自动调用共享模块的 `embedAndSignAppleFrameworkForXcode`。Framework 构建与 Swift 宿主构建是两项不同验证。macOS 上不能代替 Windows/Linux 打包验收；Web 需要 WasmGC 浏览器（Chrome 119+、Firefox 120+、Safari 18.2+），应使用当前稳定浏览器实测。

## 长期开发依据

- [Agent 规则](AGENTS.md)
- [KrossForge 原始需求 V1.0（项目部分）](docs/architecture/requirements-v1.0.md)
- [架构概览](docs/architecture/overview.md) / [模块边界](docs/architecture/module-boundaries.md)
- [产品装配与契约演进](docs/adr/0008-product-composition-and-contracts.md)（新业务接入、跨边界兼容、已有数据升级）
- [OmniFrame 参考方案总结与查漏补缺](docs/architecture/omniframe-review.md)
- [ADR 0001：V0.1 架构与工具链取舍](docs/adr/0001-v01-platform-foundation.md) / [ADR 0002：局部语言资源与宿主副作用](docs/adr/0002-scoped-localization-and-host-effects.md) / [ADR 0003：统一日志与启动首帧](docs/adr/0003-unified-app-logging.md)
- [构建与测试指南](docs/guides/build-and-test.md)
- [开发者指南](docs/guides/developer-guide.md) / [新产品接入指南](docs/guides/product-onboarding.md) / [静态检查与架构约束](docs/guides/static-analysis.md) / [持续集成](docs/guides/ci.md)
- [ADR 0010：工程化工具链与持续集成](docs/adr/0010-engineering-toolchain-and-ci.md) / [ADR 0011：GitHub 开源项目浏览器与客户端全栈闭环](docs/adr/0011-github-explorer-and-client-architecture.md)
- [平台兼容性](docs/platform-support/compatibility.md)
- [跨平台人工验收指南](docs/guides/manual-acceptance.md)
- [V0.3 验证记录](docs/platform-support/v0.3-validation.md) / [V0.1 历史验证](docs/platform-support/v0.1-validation.md) / [开发交接与后续建议](docs/guides/development-handoff.md)

## 许可与贡献

KrossForge 自有源码统一采用 [Apache License 2.0](LICENSE)，覆盖 Foundation、各产品与平台宿主的自有实现、测试、构建脚本及自动化代码。上游文件保留其原有许可，详见 [NOTICE](NOTICE) 和 [第三方材料说明](THIRD_PARTY_NOTICES.md)。[品牌图形](BRANDING.md) 单独管理，不随源码授权。

[历史需求文档](docs/architecture/requirements-v1.0.md)仅作项目背景资料，不在 Apache-2.0 源码授权范围内。原需求附带的外部参考规范未随项目分发，相关取舍见[项目评审](docs/architecture/omniframe-review.md)。

开发分支为 `master`。参见 [贡献指南](CONTRIBUTING.md) 和 [安全说明](SECURITY.md)。
