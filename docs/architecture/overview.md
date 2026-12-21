# 架构概览

## 定位与文档边界

KrossForge 用 Kotlin Multiplatform + Compose Multiplatform 构建可独立装配的产品。V1.0 以 Showcase 和 Terminal 两个独立产品检验共享边界：宿主负责应用/窗口生命周期与浏览器 URL 绑定，Showcase 在 `ShowcaseApp` 通过隔离 Koin 容器与 Compose Navigation 完成页面和依赖装配，Domain 定义纯 Kotlin 模型、规则与端口，Data 经 Ktor 直连 GitHub REST API 并按平台使用 SQLDelight 或 `AppPreferences` 缓存。Foundation 提供 Design System、统一日志（`AppLogger`）、轻量偏好（`AppPreferences`）与设备安全存储（`SecureStorage`）。第二产品 Terminal 通过独立宿主和 `TerminalApp` 装配诊断看板、目标编辑与探测历史。

- [原始需求 V1.0](requirements-v1.0.md) 保留项目需求部分，不代表每项技术均已采用。
- [模块边界](module-boundaries.md) 描述当前依赖和后续扩展约束，并列出由 `checkArchitecture` 强制的规则。
- [OmniFrame 评审](omniframe-review.md) 记录采纳、调整、延后与否决。
- [ADR 0001](../adr/0001-v01-platform-foundation.md) 固化 V0.1 初始决策；[ADR 0002](../adr/0002-scoped-localization-and-host-effects.md) 记录局部语言资源与宿主副作用；[ADR 0003](../adr/0003-unified-app-logging.md) 定义统一日志及启动首帧语义。
- [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md) 定义全 6 端一致的 GitHub Explorer 与完整客户端基础栈（`preferences` / `security` / `explorer`）。
- [ADR 0008](../adr/0008-product-composition-and-contracts.md) 给出新增产品的装配方式，以及 Kotlin API、外部协议和已有数据各自的兼容要求。
- [ADR 0010](../adr/0010-engineering-toolchain-and-ci.md) 记录 V0.3 的构建逻辑、架构检查、静态检查与 CI 取舍；配套文档为[开发者指南](../guides/developer-guide.md)、[静态检查指南](../guides/static-analysis.md)、[持续集成](../guides/ci.md)与[平台兼容性](../platform-support/compatibility.md)。
- [构建与测试](../guides/build-and-test.md) 提供操作命令。阶段验证记录见 [V0.3 验证记录](../platform-support/v0.3-validation.md) 与 [V0.1 验证记录](../platform-support/v0.1-validation.md)。

## 产品、业务能力与 Foundation

| 角色 | 归属依据 | 当前实例 |
|---|---|---|
| 产品 | 选择交付给用户的业务流程，提供可独立装配的入口，由平台宿主配置发行标识 | Showcase 组合首页及 GitHub Explorer 列表/详情路由，由 Android、iOS、Desktop 和 Web 宿主启动 |
| 业务能力 | 定义一个业务领域的模型、规则和端口，供产品按需装配 | Explorer 的 Domain 定义仓库/详情/收藏模型、搜索筛选与 PAT 规则，Data 提供 GitHub API 与缓存实现 |
| Foundation | 提供跨产品通用的技术或展示能力，其接口与具体业务无关 | Design System 提供排版、主题与纵向滚动条；`logging` 提供 `AppLogger`；`preferences` 提供 `AppPreferences`；`security` 提供 `SecureStorage` |

`products/showcase` 与 `products/explorer` 同级表示代码的位置。判断第二个产品是否成立，要看它能否通过自己的入口独立构建和运行（见[第二产品的装配示例](../adr/0008-product-composition-and-contracts.md#第二产品的装配示例)）。

## 当前工程

[Gradle 设置](../../settings.gradle.kts) 声明二十三个业务与基础工程模块；另有 `build-logic` included build 提供 Convention Plugins 与检查任务，它不计入这二十三个模块，也不出现在下图。图中实线表示构建脚本直接声明的项目依赖，箭头指向被依赖方。三个桌面 OS 共用 Desktop/JVM 宿主。虚线表示各 Xcode 宿主分别链接静态 Framework `KrossForgeShared`、`KrossForgeTerminalShared` 和 `KrossForgeWorkbenchShared`，三者均附带 `-lsqlite3`。SwiftUI 通过 `UIViewControllerRepresentable` 调用 `MainViewController()`。Apple 目标为 `iosArm64` 和 `iosSimulatorArm64`，最低部署版本为 iOS 15.0。各模块的职责和公开依赖见[模块边界](module-boundaries.md)。

```mermaid
graph TD
    Android[apps:androidApp] --> Showcase[products:showcase]
    Desktop[apps:desktopApp] --> Showcase
    Web[apps:webApp] --> Showcase
    iOS[SwiftUI Xcode 宿主] -.-> Showcase
    Showcase --> Frame[foundation:presentation:appframe]
    Frame --> Logging
    Showcase --> Design[foundation:presentation:designsystem]
    Showcase --> Logging[foundation:core:logging]
    Showcase --> Preferences[foundation:core:preferences]
    Showcase --> Security[foundation:core:security]
    Showcase --> ExplorerData[products:explorer:data]
    Showcase --> ExplorerDomain[products:explorer:domain]
    ExplorerData --> ExplorerDomain
    ExplorerData --> Logging
    ExplorerData --> Preferences
    ExplorerData --> Security
    TAndroid[apps:terminalAndroidApp] --> Terminal[products:terminal:app]
    TDesktop[apps:terminalDesktopApp] --> Terminal
    TWeb[apps:terminalWebApp] --> Terminal
    TiOS[Terminal SwiftUI 宿主] -.-> Terminal
    Terminal --> Frame
    Terminal --> Design
    Terminal --> Logging
    Terminal --> TerminalData[products:terminal:data]
    Terminal --> TerminalDomain[products:terminal:domain]
    TerminalData --> TerminalDomain
    TerminalData --> Preferences
    TerminalData --> Security
    WAndroid[apps:workbenchAndroidApp] --> Workbench[products:workbench:app]
    WDesktop[apps:workbenchDesktopApp] --> Workbench
    WWeb[apps:workbenchWebApp] --> Workbench
    WiOS[Workbench SwiftUI 宿主] -.-> Workbench
    Workbench --> Frame
    Workbench --> Design
    Workbench --> Logging
    Workbench --> WorkbenchData
    Workbench --> WorkbenchDomain
    WorkbenchData[products:workbench:data] --> WorkbenchDomain[products:workbench:domain]
    WorkbenchData --> Preferences
    WorkbenchData --> Security
```

AppFrame 负责主题模式、语言作用域、文案预读与首帧协调。Terminal 的局部 Koin 容器随宿主释放，巡检在前台运行。独立宿主和 UI 见 [Phase 2 实施记录](v1.0-terminal-plan.md)。

## 一次操作在哪个进程完成

| 能力 | Android / iOS | Desktop/JVM | Web/Wasm |
|---|---|---|---|
| GitHub 仓库列表与详情请求 | Ktor 客户端（Android / Darwin）直连 `https://api.github.com` | Ktor CIO 直连 `https://api.github.com` | Ktor JS 直连 `https://api.github.com`（原生 CORS） |
| 仓库列表、详情与本地收藏存储 | SQLDelight 2.4.1 `AndroidSqliteDriver` / `NativeSqliteDriver` | SQLDelight `sqlite-driver` + `sqlite-jdbc` 本地文件库 | 不编入 SQLite；由 `BrowserExplorerLocalDataSource` 存写 `AppPreferences` |
| 可选 GitHub PAT 凭据 | AndroidKeyStore AES-GCM `noBackup` / iOS device-only Keychain | JNA 5.19.1 调 OS 凭据库，不可用退回会话内存 | `InMemorySecureStorage`（仅会话内存，不写 `localStorage`） |
| 主题、语言与筛选条件 | `AppPreferences`（`SharedPreferences` / `NSUserDefaults`） | `AppPreferences`（`java.util.prefs.Preferences`） | `AppPreferences`（`StorageSettings` + 内存回退） |

Explorer 只在用户触发浏览、切换筛选、翻页、下拉刷新或查看详情时发出只读 `GET`，不开启自动轮询。详情主接口复用 `If-None-Match` / `304 Not Modified`；Releases 与 Contributors 子请求部分失败时保留主信息并通过 `partialIssue` 提示。

## 已有 UI 与状态

- `ShowcaseApp` 是共享入口；宿主通过参数传入平台名称与说明，没有为平台信息建立服务层。
- `ShowcaseState` 是不可变 UI 状态，支持 `System / Light / Dark`、计数增加和重置；重置保留主题，计数达到 `Int.MAX_VALUE` 后饱和，拒绝负数。
- 首页与展示状态由 `ShowcaseState` 驱动，`ShowcaseApp` 通过 `AppPreferences` 持久化主题与语言选择，`rememberSaveable` 保存轻量的页内交互计数与当前进程内 UI 恢复；Explorer 列表页与详情页使用 `ExplorerListViewModel` / `ExplorerDetailViewModel` 发布页面级 `StateFlow`，由 `ShowcaseScopeViewModel` 跨配置变更保留 `KoinIsolatedContext` 容器并注入 Domain 端口（含 `ExplorerSearchHistoryStore`），不建通用 MVI 基类。
- 路由导航通过 Compose Navigation 2.10.0（`HomeRoute` / `ExplorerListRoute` / `ExplorerDetailRoute`）驱动，并在 Web 宿主通过 `bindToBrowserNavigation()` 与浏览器历史栈联动；头像与封面图片由 Coil 3.6.3（`KtorNetworkFetcherFactory()`）加载。
- `rememberSaveable` 不等于持久化。恢复能力取决于宿主 SaveableStateRegistry 及生命周期；不能据此承诺桌面重启、浏览器刷新或所有平台进程重建均恢复。
- Design System 提供语义化明暗颜色、Typography/sp、Spacing、Shapes 与 `KrossForgeLayout` Token。窗口分类为 `<600 dp` Compact、`600–<840 dp` Medium、`≥840 dp` Expanded；以可用窗口宽度而非设备型号或 API 版本判断。
- 页面按剩余空间用 `weight` 等分列宽；水平边距为内容宽度的 4%，限制在 16–32 dp，内容最大宽度 1200 dp，避免超宽窗口无限拉长文字。垂直间距使用逻辑 Token，不按屏幕高度缩放。
- Compact 始终单列；Medium/Expanded 还要检查实际内容宽度扣除边距与列间距后，每列是否达到 `280 dp × max(fontScale, 1)`，不足则单列。fontScale 只影响可读面板宽度判断，文字仍由 Compose 按 Typography/sp 和系统字体规则渲染，不重复缩放字号。
- 页面支持滚动、安全区域、控件换行和 Material 默认最小交互尺寸，不强制固定内容高度。分类存在不代表三套独立 UI；TV/车载、设备大字体与全量无障碍仍需专项验收。
- 文案使用 `compose.components.resources`。当前 CMP 1.12.2 没有公开的局部语言环境 provider，因此英文基准键、`zh_` 中文键、`ja_` 日文键分别放在 `values/strings.xml`、`values/strings-zh.xml`、`values/strings-ja.xml`，由 `LocalAppLanguage` / `appStringResource` 显式选择，不依赖平台的全局语言覆盖或内部 API。选择由当前 Showcase 根节点持有，互不修改其他 Composition 的语言；不以语言为 key 重建页面，保留滚动和局部状态。
- System 只读宿主语言：Android 观察当前 `LocalConfiguration`，iOS 观察 locale / 前台通知并释放 observer，Web 观察 `languagechange` 并释放监听。JVM 在重组/焦点变化时重读 `Locale.getDefault()`，不承诺 JVM 自动随 OS 语言设置变化。System 对 `zh` 显示简体中文、对 `ja` 显示日文，其他语言回退英文。手动选择不写平台偏好，也不统一修改日期/数字格式、原生组件或宿主标题。
- `ShowcaseApp` 在 `SideEffect` 中通过 `onDarkThemeChanged` 通知宿主有效主题；Android 自行同步系统栏样式，Design System 不接触 Android Window。明暗主题仍不等于已满足车载防眩光标准。
- Web 在独立 `#app` 中挂载 Compose；兄弟节点保留 Loading / Failed 与刷新入口。当前语言全量文案经公开 suspend `getString` 预读成功，再在共享正文首次非零尺寸绘制后结束 Loading；JS/Wasm 启动失败刷新重试，文案失败在原 Composition 内重试。切换期间或失败时保留上一套可用文案，取消旧请求不得覆盖新选择；成功后才切换显示语言和 `#app.lang`（`en` / `zh-Hans` / `ja`）。状态经显式 `onTextResourceStateChanged` 回调交给 Web 宿主，产品不直接依赖 DOM 全局 hook。Android/JVM/iOS 不增加异步资源门禁，保持原加载路径。Ready 不保证图片/外部字体均已下载，运行期异常不伪装为启动失败。

## 日志与启动生命周期

- 宿主用 `createPlatformAppLogger()` 装配 `AppLogger`，传入 `ShowcaseStartup`。共享 Kotlin 使用相同 API、级别、标签与消息；Kermit 2.2.0 仅在日志模块内部。Android/桌面/iOS/Web 分别输出 Logcat、标准流、OSLog、Console，默认阈值为 `Info`，不依赖全局 logger 或 DI。
- 正文第一次在非零尺寸上绘制后，`ShowcaseApp` 在 `LaunchedEffect` 中通知会话。Android/iOS 每个进程一次，桌面每次应用运行一次，Web 每次页面加载一次；去重标记不属于 saveable UI 状态。这里的首帧不是 GPU 已呈现或外部资源全部下载完成的保证。
- Web `bootstrap.js` 接受 Ready 后才记录启动成功；初始文案失败、脚本/Wasm 初始化失败或迟到的回调不会误报成功。入口前故障仍由 JS 处理。详见 [ADR 0003](../adr/0003-unified-app-logging.md)。

## 屏幕适配原则与验收

- **目标优先，方式不限。** 允许约束、比例、`weight`、固定 dp/sp、内容固有尺寸、重排及平台专用布局等方式组合。前述断点、边距与宽度数值只描述当前 Showcase，不要求其他产品照搬，也不为符合某种写法而重写可用布局。
- **按实际约束决策。** 同时考虑可用窗口宽高、像素密度/DPR、用户字体缩放、横竖屏、分屏和动态窗口；不能只根据物理分辨率或平台名称判断布局。
- **以可用性验收。** 检查非预期溢出、遮挡、裁切、文字可读性、图片比例、关键操作可达，以及安全区、键盘、滚动与焦点行为。需要时采用有意设计的横向滚动、分页或平台差异，而不是强行缩小所有内容。
- **逐平台保留证据。** 在项目声明的支持范围内建立代表性窗口/密度/字体/输入组合，分别验证 Android、iOS、桌面和浏览器；共享源码或一个平台的截图/编译不能证明六端已适配。无法实测的组合明确记录缺口，见验证记录。

## 工具链基线

| 项目 | 现行工程配置 |
|---|---|
| Kotlin / Compose Multiplatform | 2.4.21 / 1.12.2 |
| AGP / Gradle Wrapper | 9.3.1 / 9.5.0 |
| JDK daemon 与 JVM toolchain | 21；使用本机安装的 JDK，不使用 Foojay 自动下载 |
| JVM bytecode | 17，与运行构建的 JDK 版本分开管理 |
| Material3 / Activity Compose | 稳定版 1.9.0 / 1.13.0 |
| 日志后端 | Kermit 2.2.0（不暴露给产品 API） |
| 格式 / 静态检查 | ktlint 1.8.0 / Detekt 2.0.0-alpha.7，均以 CLI fat jar 经 `JavaExec` 运行（Detekt 为 `light` 分析模式），见 [ADR 0010](../adr/0010-engineering-toolchain-and-ci.md) |
| Android | compileSdk 37、targetSdk 37、minSdk 24 |

项目 SemVer 来自 Version Catalog 的 `krossforge`，当前为 `1.0.0`，已完成[双产品工程验收](../platform-support/v1.0-validation.md)。macOS 的 `macosPackage=1.0.0` 仅用于满足 `jpackage` 对安装包版本的约束。依赖、插件及共享构建参数以 [Version Catalog](../../gradle/libs.versions.toml) 为准，`build-logic` 与主构建共用这份目录。Wrapper 校验和、daemon 选择及 Apple 原生设置由各自工具配置持有。Material3 使用显式稳定版本。Node/Yarn/Binaryen 使用 Kotlin 插件管理的工具版本，受限 Ivy 仓库在 settings 集中声明。

Android namespace 为 `io.github.jiangwz.krossforge.android`，Application ID 为 `io.github.jiangwz.krossforge.showcase`，二者独立。基础 namespace 保留用户明确指定的 `io.github.jiangwz.krossforge`；不能将 namespace 当作账号或域名归属证明。开发分支为 `master`。自有源码采用 [Apache-2.0](../../LICENSE)，[第三方材料](../../THIRD_PARTY_NOTICES.md) 与[品牌图形](../../BRANDING.md) 单列。

## 原始阶段目标如何验收

| 原始设计目标 | 当前落点 | 验收依据或下一步 |
|---|---|---|
| 领域分层、Repository 与独立业务测试 | Explorer Domain 定义仓库摘要/详情/Issue/TokenStatus 与搜索筛选规则；Data 实现并经 `explorerDataModule` 提供给 Showcase | 核对上图的项目依赖与 Domain 纯度测试，以 `FakeLocalDataSource` / `MockEngine` 验证仓库与缓存一致性 |
| UDF、协程、导航与异常处理 | `ExplorerListViewModel` / `ExplorerDetailViewModel` 发布 `StateFlow`，统一处理取消、网络分类、`401` 清理与部分降级；Compose Navigation 2.10.0 驱动页间流转（含 Web 浏览器后退绑定） | 检查返回首页或重建页面时 `KoinIsolatedContext` 销毁、ViewModel 状态与 `bindToBrowserNavigation` 行为；见[模块边界](module-boundaries.md#组合根与资源生命周期) |
| 网络、DI、持久化与图片加载 | Ktor 3.6.2 按 6 端选用目标引擎；SQLDelight 2.4.1 (`nonWebMain`) + `AppPreferences` (`wasmJs`) 本地缓存；`SecureStorage` 跨端保护可选 PAT；Coil 3.6.3 加载图片 | 已完成 6 端复测与 PAT 跨重启补验：7 模块全端单测通过；Android 真机（`GT6-CAR`）与 `Pixel_10_Pro` 17/17 仪器测试与首帧截图通过；`GT6-CAR`、`iPhone 13 Pro` 与已打包 `macOS .app` 均已完成手工实网交互及设备密钥库跨进程冷重启 PAT 恢复/清理（含 `GT6-CAR` `401` 自动清理）；`iPhone 17 Pro` 模拟器、Windows 11 常规 MSI 安装与 Session 1 图形/Credential Manager 读写、Codex 云端 Linux DEB 与 Xvfb/GNOME Keyring、以及 Chrome/Safari 27.2 列表与详情实网均已实测；容器外桌面 Linux、Windows/Linux UI 内 PAT 跨重启、Firefox 与 Release 签名分发等缺口见[V0.3 验证记录](../platform-support/v0.3-validation.md) |
| V0.3 工程化与十模块重构 | `build-logic` 提供三个 Convention Plugins，`checkArchitecture` 检查 10 模块 / 14 条项目依赖与 Wasm 闭包，`ktlintCheck` 与 `detekt` 纳入 `qualityCheck` | 本机以 `./gradlew qualityCheck` 验收，详见 [ADR 0010](../adr/0010-engineering-toolchain-and-ci.md) 与 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)；**GitHub Actions（`22c92a3`）`CI`4/4、`Platforms`4/4 与手动 `Package`4/4 均已通过** |
| V1.0 多产品复用 | Showcase 和 Terminal 独立装配，共用日志、偏好、安全存储、应用框架和设计系统 | 两个产品域之间无项目依赖，5 个 Foundation 模块以 `v1.0.0` 的 15 份 ABI 文件为基线。见[架构与 ABI 复核](../platform-support/v1.0-validation.md#架构与-abi-复核) |
