# KrossForge — Agent 开发规则

## 当前范围与长期依据

当前工程版本为 **1.0.0，Phase 4 双产品工程验收已完成**。五个 Foundation 模块以 `v1.0.0` 的 ABI 为兼容性基线。进度以 [实施计划](docs/architecture/v1.0-terminal-plan.md) 与 [V1.0 验收记录](docs/platform-support/v1.0-validation.md) 为准。后续任务先阅读：

1. `README.md`
2. `docs/architecture/overview.md`、`docs/architecture/module-boundaries.md`
3. `docs/adr/0001-v01-platform-foundation.md`、`docs/adr/0002-scoped-localization-and-host-effects.md`、`docs/adr/0003-unified-app-logging.md`
4. `docs/adr/0011-github-explorer-and-client-architecture.md`、`docs/guides/development-handoff.md`
5. 改构建、静态检查、架构规则或 CI 时，再读 `docs/adr/0010-engineering-toolchain-and-ci.md`、`docs/guides/developer-guide.md`、`docs/guides/static-analysis.md`、`docs/guides/ci.md`；平台要求与已知缺口见 `docs/platform-support/compatibility.md`。

涉及新产品装配、跨模块公共 API、外部协议或已有数据格式时，参照 [ADR 0008](docs/adr/0008-product-composition-and-contracts.md)。

原始《项目开发需求与架构设计 V1.0》的项目需求部分保留于 `docs/architecture/requirements-v1.0.md`。它是长期目标，不是已实现清单。OmniFrame 参考规范原文未随本快照分发，未提供其独立仓库；取舍见 `docs/architecture/omniframe-review.md`。当前明确指令和已接受 ADR 优先于归档中的旧版本、候选技术和模板规则。没有 `omni.kmp.feature` 插件，也不使用 OmniFrame 名称替换 KrossForge。

## 模块与命名

- 项目名保持 **KrossForge**，基础包名 `io.github.jiangwz.krossforge`。
- 保留既有 namespace。不要据包名推断托管账号或域名所有权。
- 开发分支为 `master`。未经明确授权不提交、推送、建仓或更改可见性。
- Android namespace：`io.github.jiangwz.krossforge.android`；Showcase Application ID / iOS bundle ID：`io.github.jiangwz.krossforge.showcase`。未来产品可有独立 ID。
- Showcase 的三个 Gradle 客户端宿主 `apps/androidApp`、`apps/desktopApp`、`apps/webApp` 依赖 `products/showcase`，后者组合 `foundation/core/{logging,preferences,security}`、`foundation/presentation/{appframe,designsystem}` 与 `products/explorer/{domain,data}`。第二产品的 `apps/terminal{Android,Desktop,Web}App` 仅依赖 `products/terminal/app` 作为产品入口，由其装配 `products/terminal/{domain,data}` 与 Foundation，详见 [V1.0 实施计划](docs/architecture/v1.0-terminal-plan.md)。
- `apps/iosApp` 是 Xcode 宿主，链接 Showcase 导出的静态 `KrossForgeShared`（Debug/Release 需保留 `-lsqlite3` 链接参数），不是 Gradle 模块。`apps/terminalIosApp` 单独链接 `KrossForgeTerminalShared` 和 `-lsqlite3`。Terminal 的 Android Application ID、iOS 和 macOS Bundle ID 均为 `io.github.jiangwz.krossforge.terminal`。Desktop 是 JVM 工程，覆盖 macOS/Windows/Linux，不创建重复 Native desktop targets。
- 只创建有真实调用方的模块；不预建 Domain/Data/Feature/能力空模块。Foundation 不包含产品业务，也不依赖 `products` 或 `apps`。新增模块的路径必须能被 `checkArchitecture` 归类；需要放行新的依赖方向或受限制品时，先改模块边界文档、`ArchitectureRules` 与其单元测试，不绕过或降低检查。
- `build-logic` 是 included build（Convention Plugins、`checkArchitecture`、`qualityCheck`），不计入主构建模块总数，与主构建共用 `gradle/libs.versions.toml`。Android 与 Web 宿主目前没有可提取的重复配置，未迁移到 Convention Plugins。

## 架构与实现

- 按实际需求遵循 Clean Architecture：Domain 定义模型、规则与端口；Data 实现依赖 Domain，组合根装配实现。不要让 Domain 依赖 Ktor、SQLDelight、Compose 或具体平台。
- 不建万能 `core:model`、全局事件总线、全局 DI 容器或 MVI 基类。不同 Feature 的实现不直接耦合；经明确契约、组合根或导航结果通信。
- V0.1 Showcase 保留局部不可变状态与 `rememberSaveable`；Explorer 列表与详情页面使用页面级 `StateFlow` + 不可变状态 + 明确意图，由 Koin `koinViewModel` 注入，不引入通用 MVI 基类；`ShowcaseApp` 通过 `AppPreferences` 持久化主题与语言选择（`rememberSaveable` 仅负责进程内轻量 UI 恢复，不保存凭据）。
- `products/explorer/domain` 定义 GitHub 仓库搜索/详情/收藏模型、分页与筛选规则及 `ExplorerRepository` / `ExplorerTokenStore` / `ExplorerSearchHistoryStore` 端口，仅允许 Kotlin stdlib、`kotlinx-coroutines-core` 与 `kotlinx-datetime`；`products/explorer/data` 实现全 6 端只读直连 `https://api.github.com`（Ktor 3.6.2）。
- 非 Web 端（Android / iOS / Desktop JVM）通过 SQLDelight 2.4.1 (`ExplorerDatabase.sq`) 持久化仓库列表缓存、详情 ETag 与本地收藏，并通过 `:foundation:core:security` 保存可选 GitHub PAT（`ghp_` / `github_pat_`）；Web (`wasmJs`) 不编入 SQLite 或设备密钥库，缓存走 `:foundation:core:preferences`（`StorageSettings` 加不可写内存回退），可选 Token 仅保留会话内存 (`SessionMemory`)。
- `:foundation:core:security` 实现跨平台 `SecureStorage`：iOS device-only Keychain、Android AndroidKeyStore AES-GCM（基于 `(service, account)` 摘要隔离别名与 `noBackup` 密文文件）、桌面 JVM 用 JNA 5.19.1 调 macOS Keychain / Windows Credential Manager / Linux Secret Service、Web 使用 `InMemorySecureStorage`。不可用则仅在会话内存中使用并提示，不回退到明文存储。
- 收到 `401` 时自动删除已存 GitHub Token 并在 UI 提示重输，网络/限流失败不清空既有缓存与 Token；详情主接口成功而 Releases/Contributors 部分失败时保留主数据并降级提示，缺失值不补零。
- 客户端组合根装配于 `products/showcase`：生产路径由 `ShowcaseScopeViewModel` 跨配置变更持有局部 `KoinApplication` 与 `ExplorerDataPlatform` 并在宿主 `onCleared()` 关闭，测试覆写路径经 `DisposableEffect` 释放（不注册全局 `startKoin`）；通过 `navigation-compose` 2.10.0 类型安全路由串联 `HomeRoute` → `ExplorerListRoute` → `ExplorerDetailRoute`（Wasm 端绑定 `bindToBrowserNavigation()`）；头像经 Coil 3.6.3 `SingletonImageLoader` + 无参 `KtorNetworkFetcherFactory()` 加载。
- UI、业务规则、数据访问职责保持清晰。简单展示状态不需要 UseCase / Repository。真实业务与异步状态按实际领域需求引入。
- 平台服务优先接口/适配器；不要机械禁止合理的 `expect/actual` 或平台 UI 桥接。平台 API 留在对应 source set / 宿主。
- 共享中、英、日文案由 `LocalAppLanguage` / `appStringResource` 在根节点作用域内显式选择。`composeResources/values/` 中的英文基准键、`zh_` 中文键与 `ja_` 日文键必须对应，格式占位符一致；Web 按同一组基准键仅预读实际请求的语言。不要恢复全局 `Locale.setDefault`、`AppleLanguages` 写入、Navigator 拦截或以语言为 key 重建整页。普通 `stringResource` / `getString` 不会自动跟随此局部语言，非 Composable 读取需先调用 `localizedResource`。
- 系统栏等平台副作用由宿主拥有；Android 通过 `onDarkThemeChanged` 接收共享入口提交后的有效主题。Web 只将 Compose 挂载到独立 `#app`，不得清空包含启动提示的 body。Web 文案先显式预读，失败原地重试且保留旧文案；通过 `onTextResourceStateChanged` 告知宿主，不把共享产品与 DOM hook 隐式绑定。`#app.lang` 跟随实际显示语言，而非尚未加载成功的请求语言。
- Kotlin 应用日志统一使用组合根注入的 `AppLogger`。Kermit 只留在 `foundation/core/logging`，不要在产品层直接调用 Kermit 或平台日志；Web 前置 JS 故障兜底例外。不得记录凭据、用户输入、个人敏感信息、完整 URL 查询参数或未审查的异常正文。
- 启动日志在非零尺寸的共享正文首次绘制后，于 `LaunchedEffect` 中记录。宿主持有启动会话去重，不用 `rememberSaveable` 持久化；Web 必须先成功提交 Ready。验收 iOS 日志需要实际运行并检查进程存活，不只看 Framework 编译或 `simctl launch` 返回 PID。
- Foundation 开启 `explicitApi()`；公共签名涉及的库用 `api`，内部依赖用 `implementation`。
- Compose 注意状态提升、生命周期、取消、安全区、滚动、键盘/鼠标/触摸和状态恢复。Material 控件已有焦点行为，不重复添加 `focusable()`。
- 自适应以实际适配效果验收，不限定百分比、`weight`、约束布局、固定 dp/sp、内容固有尺寸或混合方式。根据可用窗口宽高、密度、字体缩放、内容和平台交互选择方案；必要时允许平台专用布局，不为统一写法重做已经适配良好的页面。
- 优先复用 Design System Token 管理有共享意义的尺寸；局部固定宽高或尺寸常量可按场景使用，但不得造成非预期遮挡、裁切或内容不可达。当前 Showcase 的 600/840 dp、4% 边距、1200 dp 上限等仅是当前基线，不是所有页面的强制算法，可按验证结果调整。
- 字号优先使用 Typography/sp；使用自适应字号时需保持可读性、合理边界和用户字体缩放，不重复应用 fontScale。通过重排、换行、滚动或适当的平台差异保证内容与操作可达，同时兼顾安全区、键盘、触摸目标和焦点。不得把某种布局写法或单平台编译通过当作多平台适配完成。
- 协程遵守结构化并发，不吞取消、不阻塞 UI、不用 `GlobalScope`；资源有明确拥有者。凭据与普通设置分离，不承诺 Web 与设备安全区同等安全。

## 版本与构建

- 依赖及插件版本统一在 `gradle/libs.versions.toml`，不使用动态版本。当前 Kotlin 2.4.21、CMP 1.12.2、Material3 稳定 1.9.0、AGP 9.3.1、Gradle 9.5.0。
- 不直接使用 `compose.material3` 默认别名：当前 CMP 默认 Material3 为 Alpha。升级必须重新核对 Kotlin/Compose/AGP/Gradle/Xcode 兼容关系及各平台依赖。
- 使用 JDK 21 daemon/toolchain、JVM 17 bytecode。Wrapper 校验和、daemon criteria 与 Xcode 参数保留各工具原生配置，不提交本机 JDK/SDK 绝对路径。
- iOS 本机 Team ID 放在对应宿主目录下由 Git 忽略的 `Signing.local.xcconfig`，由共享 `Signing.xcconfig` 可选加载；不要写进 `project.pbxproj` 或提交本机签名文件。
- AGP 9 Android app 使用 built-in Kotlin；KMP library 使用 `com.android.kotlin.multiplatform.library` 和 `kotlin { android {} }`，不添加旧 `androidTarget()` 或关闭新 DSL 的兼容开关。
- Android compile/target 37、min 24。位图只放 `mipmap-nodpi`，不创建 mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi 等密度目录；布局使用 dp/sp 与可用窗口宽度自适应，`nodpi` 不代表布局适配。
- Adaptive Icon XML 放 `drawable-v26`，Manifest 引用 `@drawable/ic_launcher` / `ic_launcher_round`；默认 drawable 别名回退到 `mipmap-nodpi` 位图，兼容 API 24/25。不要把需要 API 26 的 XML 移入无版本限定目录。
- macOS `jpackage` 要求安装包版本首段大于 0，`macosPackage` 是打包专用版本；项目 SemVer 仍以 Version Catalog 为准。
- 已引入跨平台客户端栈：Ktor `3.6.2`、`kotlinx-serialization-json`、`kotlinx-datetime` `0.8.0`、SQLDelight `2.4.1`（`nonWebMain` + 桌面 `sqlite-jdbc`）、Multiplatform Settings `1.3.0`、Koin `4.2.2`、Compose Navigation `2.10.0`、`lifecycle-viewmodel-compose` `2.11.0` 与 Coil `3.6.3`。同时保留 V0.3 `build-logic` Convention Plugins、ktlint 1.8.0 / Detekt 2.0.0-alpha.7（CLI `JavaExec` + `light` 分析模式）与 GitHub Actions 工作流（ADR 0010 / ADR 0011）；仍不引入 SKIE。升级 Kotlin/AGP 时，`build-logic` 的编译与 `:build-logic:convention:test` 一并复核。

## 注释与提交描述

- 项目维护的源码、构建配置和资源文件中的注释使用简体中文，包括 KDoc、XML 和脚本注释；代码标识符、API、命令及必要的技术术语保留原文。
- 上游或自动生成文件中的注释、许可证声明及格式要求的元数据保持原样，不为翻译而修改生成产物。
- 后续 Git 提交的标题和正文使用简体中文描述；命令、文件名、API 名称等技术标识可保留英文。未经明确要求不创建提交。

## 验证与协作边界

- 从修改目标开始验证，命令见 `docs/guides/build-and-test.md`：共享 `jvmTest` / `testAndroidHostTest`、Android `assembleDebug` / `connectedDebugAndroidTest`、Desktop 编译/当前 OS 打包与启动、Web 分发及浏览器测试。
- 修改共享逻辑时运行受影响的共享模块测试；修改构建配置时检查实际受影响 target。不要用无测试的 `NO-SOURCE` 宣称测试通过。
- 提交前运行 `./gradlew qualityCheck`（架构检查、三语文案、5 个 Foundation 模块的完整 ABI、ktlint、Detekt 与 build-logic 测试，不含各平台测试）。不得降低规则、关闭检查或把新发现写入 Detekt 基线来换取通过；`ktlintFormat` 会改写源码，运行后须查看 diff。
- GitHub Actions 在 V1.0.0 代码提交 `c82d956` 上的三层工作流均已通过，详见[验收记录](docs/platform-support/v1.0-validation.md#github-actions)。仓库管理员可在评估持续稳定性后按需启用 required status checks，不以代码改动仓库设置。真机、实机安装与凭据持久化需单独验收。
- iOS 模拟器检查 Keychain 时使用 Xcode 默认签名；`CODE_SIGNING_ALLOWED=NO` 仅用于编译检查。仅 Command Line Tools 无法验证 iOS；完整 Xcode 后再检查 framework、Swift 宿主与模拟器。不得为了 `check` 通过而删除平台 target 或跳过测试后宣称全绿。
- Windows/Linux 安装包必须在对应 OS 验证；macOS 上的 JVM 编译不能代替。区分配置、编译、测试、启动、打包、签名与分发。
- 完成阶段任务后按任务分工更新实际验证记录和交接文档；重要变更新增 ADR。只报告当轮实际运行过的命令与结果；整合测试中的新改动不得引用历史结果作为当前通过证据。模拟 HTTP 或单端宿主启动都不能代替真实账号与各目标设备的端到端验收。
- 保留用户修改；未经明确要求不提交、推送、建远程仓库或修改系统设置，不擅自选择许可证。
- 过程脚本、截图、日志和临时报告放在仓库外的任务临时目录，不写源码目录，也不通过忽略规则隐藏过程文件。标准构建输出留在各模块 `build/`。

## 公开候选的隐私约束

- 阅读 [SECURITY.md](SECURITY.md) 并使用其中的变量替代个人设备别名、设备标识、签名团队、账号、主机名、测试域名与个人绝对路径。仅提交脱敏验收结论。截图、原始日志和签名材料留在仓库外。
- 提交前按 [CONTRIBUTING.md](CONTRIBUTING.md) 检查 Git 身份、暂存区和提交说明。新二进制逐项复核，不自动批准指纹更新。不得为通过检查忽略真实命中。
- 不导入旧私库的 Git 历史、Actions 产物或缓存。自有源码采用 [Apache-2.0](LICENSE)。保留[第三方材料说明](THIRD_PARTY_NOTICES.md)与[品牌资源边界](BRANDING.md)。变更许可、仓库可见性或执行发布需单独确认。
