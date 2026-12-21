# 模块边界与依赖规则

## 当前二十三模块的边界

本表记录生产构建脚本的直接项目依赖。所有者在组合根通过 Koin 装配具体适配器，ViewModel 仅依赖 Domain 端口。

| 模块 | 项目依赖 | 应包含 | 不应包含 |
|---|---|---|---|
| `:apps:androidApp` | `:products:showcase`（`androidTest` 另依赖 `:foundation:core:security`） | Activity、Android 配置、宿主生命周期与平台信息 | 通用组件和共享业务规则 |
| `:apps:desktopApp` | `:products:showcase` | JVM 主函数、窗口、当前 OS 分发配置 | 为三个桌面 OS 复制共享页面 |
| `:apps:webApp` | `:products:showcase` | wasmJs 入口、浏览器历史绑定、宿主挂载与启动状态 | 把浏览器特有 API 泄漏到通用 UI |
| `:products:showcase` | `:foundation:core:logging`、`:foundation:core:preferences`、`:foundation:core:security`、`:foundation:presentation:appframe`、`:foundation:presentation:designsystem`、`:products:explorer:domain`、`:products:explorer:data` | 组合根（`KoinIsolatedContext`）、Compose Navigation 路由、ViewModel、Coil 配置、共享 UI 与 iOS Framework | 系统凭据库具体实现、HTTP DTO、SQLDelight Schema、直接调用平台日志 |
| `:products:explorer:domain` | 无项目依赖 | 仓库/详情/收藏/TokenStatus/Issue 模型、分页与输入规则、`ExplorerRepository` / `ExplorerTokenStore` / `ExplorerSearchHistoryStore` 端口 | Compose、Ktor、SQLDelight、Koin、序列化、系统凭据与具体平台 API |
| `:products:explorer:data` | `:products:explorer:domain`、`:foundation:core:logging`、`:foundation:core:preferences`、`:foundation:core:security` | GitHub REST API Ktor 客户端、DTO 映射、SQLDelight（`nonWebMain`）/ `AppPreferences`（`wasmJs`）缓存、`PreferencesSearchHistoryStore` 与 `explorerDataModule` | 页面状态、Compose UI、硬编码凭据、主动轮询 |
| `:apps:terminalAndroidApp`、`:apps:terminalDesktopApp`、`:apps:terminalWebApp` | `:products:terminal:app` | 独立应用标识、窗口、系统栏、本地网络权限请求和浏览器路由 | Showcase、Explorer 或其他宿主 |
| `:products:terminal:app` | `:products:terminal:{domain,data}`、`:foundation:core:logging`、`:foundation:presentation:{appframe,designsystem}` | 局部 Koin、前台巡检生命周期、总览/编辑/详情与静态 Framework | 平台存储实现、探测协议和其他产品 |
| `:products:terminal:domain` | 无项目依赖 | 监控目标、URL 与阈值校验、网络与探测状态、诊断统计、仓库与凭据端口 | HTTP 引擎、平台网络 API、数据库 |
| `:products:terminal:data` | `:products:terminal:domain`、`:foundation:core:preferences`、`:foundation:core:security` | 受控 HTTP 探测、可取消的定时巡检、本机网络观察、目标凭据隔离、SQLDelight 和浏览器存储、局部 Koin 装配 | 页面状态、导航、Explorer 数据或凭据 |
| `:apps:workbenchAndroidApp`、`:apps:workbenchDesktopApp`、`:apps:workbenchWebApp` | `:products:workbench:app` | 独立入口、窗口、系统栏、浏览器挂载和路由 | 其他产品或请求实现 |
| `:products:workbench:app` | `:products:workbench:{domain,data}`、`:foundation:core:logging`、`:foundation:presentation:{appframe,designsystem}` | 局部 Koin、调试、对比、历史、服务页面和静态 Framework | HTTP 协议、平台凭据和数据库实现 |
| `:products:workbench:domain` | 无项目依赖 | 服务配置、凭据状态、历史与请求执行端口、响应状态、阶段计时、诊断结果与 A/B 差值 | JSON、HTTP 引擎和平台 API |
| `:products:workbench:data` | `:products:workbench:domain`、`:foundation:core:preferences`、`:foundation:core:security` | 服务与历史事务、SQLDelight、Web 同源锁、设备凭据协调、Ktor 单次 POST、取消与超时、解压后字节限量、SSE 分帧与响应映射 | UI 状态、跨产品业务依赖 |
| `:foundation:presentation:appframe` | `:foundation:core:logging` | 跨产品 UI 无关壳层：`ThemeMode`、`LanguageMode`、`AppLanguage`、`LocalAppLanguage`、`systemLanguageTag`、`scopedStringResource`、`AppTextResourceState` / `rememberPreparedTextResources`、`AppStartupSession` / `reportFirstDraw` | 具体产品文案、业务路由、Domain/Data 逻辑或网络请求 |
| `:foundation:presentation:designsystem` | 无项目依赖 | 主题 tokens、排版、间距、形状、窗口分类、列表与普通滚动容器的纵向滚动条 | Showcase、Explorer 等产品语义 |
| `:foundation:core:logging` | 无项目依赖 | `AppLogger` 和级别、Kermit 与平台 writer 装配 | Compose 状态、启动事件策略、日志上传或业务模型 |
| `:foundation:core:preferences` | 无项目依赖 | `AppPreferences` 接口、强校验命名空间/节点路径的 `multiplatform-settings` 平台适配与不可写环境内存回退 | 凭据/Token 明文落盘、业务域规则、产品默认存储名 |
| `:foundation:core:security` | 无项目依赖 | `SecureStorage` 接口、必填作用域（`service`/`account`/`MacKeychainIdentity`）、AndroidKeyStore AES-GCM `noBackup`、iOS Keychain、Desktop JNA、Wasm 会话内存与线程安全包装 | 业务网络请求、UI 提示逻辑、回退明文落盘、产品默认标识 |

iOS Xcode 宿主链接 Showcase 导出的静态 `KrossForgeShared`，通过构建脚本调用 `:products:showcase:embedAndSignAppleFrameworkForXcode`（Debug 与 Release `OTHER_LDFLAGS` 附带 `-lsqlite3`）；它不是 Gradle 子项目。Terminal 的独立 Xcode 工程通过 `:products:terminal:app:embedAndSignAppleFrameworkForXcode` 链接静态 `KrossForgeTerminalShared` 和 `-lsqlite3`。Workbench 工程通过 `:products:workbench:app:embedAndSignAppleFrameworkForXcode` 链接 `KrossForgeWorkbenchShared` 和 `-lsqlite3`。三个 Swift 宿主分别调用各自产品的 UIKit 入口。

`build-logic` 是经 `pluginManagement { includeBuild("build-logic") }` 接入的 included build，提供 Convention Plugins（含基于项目路径生成的唯一 `archivesName` / `moduleName`）、架构检查和静态检查任务。它不是上表的应用或产品模块，不参与产品依赖图，与主构建共用 `gradle/libs.versions.toml`，所以不计入“二十三模块”。使用方式见[开发者指南](../guides/developer-guide.md#2-构建逻辑)。

`:products:<领域>:<模块>` 的 Gradle 组名带有产品域。不同产品可以各自定义 `domain`、`data` 和 `app`，Gradle 按 `group:name` 解析它们。验证同名模块时，需同时检查依赖解析结果和 KLib 清单中的 `unique_name`。详见 [ADR 0012](../adr/0012-v10-terminal-product-and-api-stability.md)。

五个 Foundation 模块及 Domain/Data 模块均启用 `explicitApi()`。`products/explorer/data` 与 `products/showcase` 的公开签名分别涉及 Domain、`AppLogger`、`AppPreferences`、`SecureStorage` 与 `AppFrame`，因此用 `api(...)` 向调用方公开对应依赖（`explorer:data` 公开 `:products:explorer:domain`、`:foundation:core:{logging,preferences,security}` 与 `koin-core`；`appframe` 公开 `:foundation:core:logging`；`showcase` 按需通过 `api` / `implementation` 声明 `appframe` 与 `navigation-compose` 等）。Kermit、Multiplatform Settings、JNA、SQLDelight 驱动、SQLite JDBC 与 Ktor 引擎都各自隔离在所属模块。可从 [Showcase](../../products/showcase/build.gradle.kts) 与 [Explorer Data](../../products/explorer/data/build.gradle.kts) 的构建脚本核对。

## 状态与平台边界

- 宿主提供平台信息，`ShowcaseApp` 持有 saveable UI 状态，`ShowcaseScreen` 接收状态与回调，Design System 不感知产品状态。
- 共享文案语言是根节点作用域内的选择：平台读取 `systemLanguageTag`、Web 共享文案预读状态机及 `LocalAppLanguage` 均由 `:foundation:presentation:appframe` 提供；平台实现只读取宿主语言，不修改进程 Locale、持久化系统偏好或 Navigator。新增的非 Composable 字符串读取使用 `getString(localizedResource(resource, language), ...)`，不假设普通 `getString` 自动跟随 UI。
- Android Window / 系统栏由 Android 宿主处理，共享入口只在提交后回调有效主题。Web 启动状态、脚本加载、错误提示及独立挂载容器属于 Web 宿主。文案预读通过 `:foundation:presentation:appframe` 的 `rememberPreparedTextResources` 协调并通过 `onTextResourceStateChanged` 显式回调阶段、实际显示语言与重试入口；Web 宿主同步 `#app.lang`。不能把 HTML 全局 hook 作为共享文案切换的隐含依赖。
- 各宿主组合根创建 `AppLogger` 与启动会话（`AppStartupSession` / Showcase 兼容别名 `ShowcaseStartup`）；共享正文首帧信号触发启动日志，生命周期及去重机制由 `appframe` 协调而业务是否接受就绪由宿主判定。Web 宿主只有接受 Ready 才允许记录成功；Kotlin/Wasm 初始化之前的错误仍由 JS 处理。详见 [ADR 0003](../adr/0003-unified-app-logging.md)。
- 计数与主题属于当前页面展示逻辑，不是独立业务领域。没有真实业务规则前，不引入 UseCase、Repository、DI 或统一 MVI 基类。
- Foundation 的 Design System 可以使用 Compose。Explorer Domain 的生产代码只使用 Kotlin 标准库、`kotlinx-coroutines-core` 与 `kotlinx-datetime`。HTTP、序列化 DTO、系统凭据实现与 SQLite 驱动均留在 Data 与对应 Foundation Core 模块，业务端口使用领域类型。
- 平台能力按需求选择接口/适配器或少量 `expect/actual`。有测试、替换和安全边界的服务优先接口；语言层平台声明不做一律禁止。当前 iOS 入口与 `ExplorerPlatformBridge` 放在 Showcase 的各目标 source set 是合理的平台 UI 桥接，不必上提到通用 Foundation。

## GitHub Explorer 接入与安全边界

按 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)，Explorer 客户端直接通过固定 HTTPS 端点消费 GitHub REST API。共享 UI 只消费领域快照，本地筛选或切页不造假数据；Domain 不持有凭据或上游 DTO。

- `nonWebMain` 提供真实 SQLite 持久化（`SqlDelightExplorerLocalDataSource`）与系统凭据存储适配（Android / iOS / Desktop JVM）；Token 存储不可用时退回会话内存并在 UI 提示，绝不写入 `AppPreferences`、日志、`rememberSaveable` 或 Domain 模型。
- `wasmJsMain` 不编入 SQLite 驱动与设备密钥库，本地缓存由 `BrowserExplorerLocalDataSource` 写入 `AppPreferences`，可选 PAT 经 `InMemorySecureStorage` 仅保留在内存会话中。
- 收到 `401` 时自动清理已存 Token 并在界面要求重输；网络超时、`403` 限流或其他上游故障保留 Token 与既有缓存。详情页中主信息成功但 Releases/Contributors 失败时，通过 `partialIssue` 局部提示，不以空列表或零值伪装成功。

## 组合根与资源生命周期

Explorer 与展示容器全部在 `ShowcaseApp` 完成装配与回收：

| 所有者 | 创建与使用 | 切换、取消与释放 |
|---|---|---|
| 宿主与 `ShowcaseApp` | 宿主创建 `ShowcaseStartup`；`ShowcaseApp` 通过 `AppPreferences` 持久化主题/语言，通过 `rememberSaveable` 保存计数与进程内 UI 状态 | 重建宿主时恢复持久偏好与可保存状态；设置全局 `SingletonImageLoader`（无参 `KtorNetworkFetcherFactory()`）加载网络头像 |
| `rememberShowcaseScope` / `ShowcaseScopeViewModel` | 通过 `ShowcaseScopeViewModel` 在宿主 `ViewModelStoreOwner` 内保留局部 `koinApplication`（装配 `explorerDataModule` 与 `showcaseExplorerModule`）及 `ExplorerDataPlatform`；测试覆写路径按次挂载隔离容器 | 不注册全局 `startKoin`；生产路径跨 Activity 配置变更保留数据库与 HTTP 客户端，仅在 `ShowcaseScopeViewModel.onCleared()` 关闭；覆写路径在 `DisposableEffect(koinApp)` 销毁时关闭，联动释放 `ExplorerLocalDataSource` 与 `GitHubApiClient` |
| `NavHost` 与路由 | Compose Navigation 2.10.0 管理类型安全路由 `HomeRoute` → `ExplorerListRoute` → `ExplorerDetailRoute`，Web 通过 `onNavHostReady` 调用 `bindToBrowserNavigation()` | 离开列表/详情路由弹出对应 `NavBackStackEntry` 并取消其 `viewModelScope` 内请求；Android 首页与详情均遵守系统返回行为 |
| `DefaultExplorerTokenStore` | 委托 `:foundation:core:security` 的 `SecureStorage` 在 `nonWebMain` 通过 `Mutex` + IO 调度器串行读写与修订号防误删 | `clearIfCurrent` 仅清理本次会话/修订匹配的凭据；日志只记录脱敏状态，绝不打印 Token |

源码入口见[根路由](../../products/showcase/src/commonMain/kotlin/io/github/jiangwz/krossforge/showcase/ShowcaseApp.kt)、[Koin 模块](../../products/showcase/src/commonMain/kotlin/io/github/jiangwz/krossforge/showcase/explorer/ShowcaseKoinModule.kt)、[列表 ViewModel](../../products/showcase/src/commonMain/kotlin/io/github/jiangwz/krossforge/showcase/explorer/ExplorerListViewModel.kt)、[详情 ViewModel](../../products/showcase/src/commonMain/kotlin/io/github/jiangwz/krossforge/showcase/explorer/ExplorerDetailViewModel.kt)与[数据仓库实现](../../products/explorer/data/src/commonMain/kotlin/io/github/jiangwz/krossforge/explorer/data/DefaultExplorerRepository.kt)。

## 新领域的依赖方向

以下为逻辑约束（不是目录模板）。Explorer 的运行时 HTTPS 不代表模块依赖；见 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)。

```mermaid
graph TD
    Root[产品或宿主组合根] --> UI[Feature Presentation]
    Root --> Adapter[Data / 平台适配器]
    UI --> Domain[实际领域：实体、规则、端口]
    Adapter --> Domain
    UI --> Foundation[通用 Foundation 能力]
    Adapter --> Infra[按需基础设施]
```

1. **依赖向内**：Domain 定义 Repository 等契约；Data 实现并依赖 Domain。禁止 `Domain -> Data implementation`，运行时调用方向不等于源码依赖方向。
2. **实体归属领域**：User、Tenant、Order 等不因跨页面使用就进入 `core:model`。跨领域共享需明确契约及版本责任，不能用公共模型仓库消除边界。
3. **组合根负责装配**：产品/宿主可以同时依赖契约和实现以完成装配；这不是反向依赖，也不要求 Foundation 提供理解所有产品的全局 DI 容器。
4. **禁止 Feature 实现直接耦合**：不从另一个 Feature 的实现模块读取内部状态或调用页面细节。允许依赖明确的领域契约/API、经组合根传递回调与参数，或使用有边界的导航结果。
5. **拒绝万能事件总线**：跨模块通信需有明确拥有者、类型、生命周期和失败语义。不能把所有通信塞进全局 Flow，以隐藏真实依赖。
6. **基于 Compose Navigation 管理多路由**：当前由 `NavHost` 与类型安全路由驱动首页、列表与详情切换（Web 端绑定浏览器历史栈），各路由生命周期独立释放 ViewModel。
7. **Effect 按语义设计**：持续可恢复的结果优先建模为状态；短暂事件需明确消费者、生命周期、确认和幂等性。Channel、SharedFlow 或其他机制均需分析订阅空窗、取消、丢失和重复，不能承诺统一 Channel 就能 exactly-once。

### 同一产品模块内的装配边界

Showcase 的组合根与页面共用一个 Gradle 模块，因此模块依赖图只能验证外部依赖方向。评审模块内部的调用时，从创建具体适配器的位置向页面追踪：

1. **装配入口**（`ShowcaseApp` 与 `rememberShowcaseScope`）根据宿主上下文或覆盖依赖装配局部 `KoinApplication`，向 `NavHost` 提供隔离依赖，并在 `ShowcaseScopeViewModel.onCleared()`（或覆写销毁时）关闭容器。
2. **ViewModel**（`ExplorerListViewModel` / `ExplorerDetailViewModel`）通过 Domain 接口 `ExplorerRepository` / `ExplorerTokenStore` 处理意图与 `StateFlow`，不直接持有 Ktor 客户端或 SQLDelight 驱动。
3. **展示组件**（`ExplorerListScreen` / `ExplorerDetailScreen`）只消费不可变状态，通过回调触发意图。

装配函数与页面入口保持在 Showcase 内部实现。出现第二个独立 UI 调用方或独立编译需求时，再评估拆分展示模块。

## 规则与检查的对应

`./gradlew checkArchitecture` 从实际 Gradle 项目依赖和 Kotlin source set 取数。违规时构建失败，报告写入 `build/reports/architecture/architecture-report.txt`。模块间依赖方向和成环检查包含测试 source set 的项目依赖。外部库的归属约束检查生产声明，Wasm 隔离检查 `wasmJs` 主编译。规则与测试见 [`ArchitectureRules`](../../build-logic/convention/src/main/kotlin/io/github/jiangwz/krossforge/buildlogic/architecture/ArchitectureRules.kt)。

| 规则 ID | 检查内容 | 对应上文的约束 |
|---|---|---|
| `module-classification` | 每个模块能按路径归入 Foundation Core、Foundation Presentation、产品（`:products:<产品>` 或 `:products:<领域>:app`）、`<领域>:domain` / `:data`、客户端或服务端宿主（`:apps:*` 中以 `Gateway` 或 `Server` 结尾的为服务端） | 新模块先归类；确需新层时先更新本文与 `ArchitectureRules` |
| `no-cycles` | 项目依赖图无环 | 模块图不出现环 |
| `layer-direction` | 依赖只能向内：Core → Core；Presentation → Core / Presentation；Domain / Data → Core 或同领域的 Domain；产品 → Core / Presentation / 同领域 Domain & Data（`:products:showcase` 绑定 `explorer` 域，`:products:<领域>:app` 绑定自身域）；客户端宿主 → Core / Presentation / 产品；服务端宿主 → Core / Domain / Data | Foundation 不依赖产品或宿主；Feature 实现之间不直接耦合；客户端宿主禁止绕过产品装配层直连 Domain / Data；JVM 网关不依赖 UI |
| `client-product-isolation` | 单一客户端宿主（`:apps:*`）直接依赖的 `Layer.PRODUCT` 模块不得超过 1 个 | 禁止单个客户端应用把多个独立产品（如 Showcase 与 Terminal）装入同一发布包 |
| `domain-purity` | Domain 的生产 source set 只声明 Kotlin 标准库、`kotlinx-coroutines-core` 与 `kotlinx-datetime` | Domain 不依赖 Ktor、SQLDelight、Compose 或具体平台 |
| `ui-library-scope` | Compose（`org.jetbrains.compose*`、`androidx.compose*`）、`org.jetbrains.androidx.navigation*`、`io.coil-kt.coil3*` 与 `androidx.activity` 只出现在 Presentation、产品装配与客户端宿主 | Domain、Data、Core 与服务端宿主没有 UI、导航与图片加载框架 |
| `restricted-artifact` | Kermit 只在 `:foundation:core:logging`；Multiplatform Settings 只在 `:foundation:core:preferences`；JNA 只在 `:foundation:core:security`；SQLDelight 与 SQLite JDBC 只在 Data 与服务端宿主；Ktor 服务端只在服务端宿主；Ktor 客户端只在 Data 与服务端宿主；Koin 只在 Data、产品与宿主 | 通过对应 Foundation/Data 边界隔离第三方库；不向产品 UI 或 Domain 泄漏 |
| `wasm-isolation` | wasmJs 主编译的 source set 闭包不含 `nonWeb`、`jvm`、`android`、`ios`、`apple`、`native`、`macos`、`linux`、`mingw`、`tvos`、`watchos`、`desktop`，也不声明 Ktor 服务端或非 JS 客户端引擎、JNA、SQLite JDBC、SQLDelight 非 Web 驱动（`android-driver`/`native-driver`/`sqlite-driver`/`jdbc-driver`）或 Compose Desktop | Wasm 不编入本地 SQLite 与设备凭据存储 |
| `explicit-api` | Foundation Core/Presentation 与产品 Domain/Data 启用 `explicitApi()` 严格模式；产品装配与宿主不强制 | 公共签名涉及的库用 `api`，内部依赖用 `implementation` |
| `model-sanity` | 取数没有落空：存在根项目、模块之间有依赖边、KMP 项目含 `commonMain` 且 wasmJs 闭包含 `commonMain` | 防止升级 Gradle、Kotlin 或 AGP 后规则空转通过 |

这些规则只管模块和依赖这一层。同一模块内页面、控制器和适配器的装配边界（见上一节）、公共 API 是否合理、取消与资源释放，仍靠评审与测试。

## 新增模块前检查

- 是否有真实调用方、明确职责及独立变化原因？只为补齐需求树的空模块不创建。
- 能否在现有模块内完成，同时保持 UI、业务与数据职责清晰？也不能以减少模块为由无限膨胀 Showcase。
- Foundation 是否反向依赖产品或宿主、模块图是否出现环，由 `layer-direction` 与 `no-cycles` 自动检查；产品互相依赖同样会被 `layer-direction` 拒绝。同一模块内的页面耦合不在其范围，仍需评审。产品依赖 Foundation 是允许的方向。
- 路径能否归类？先运行 `./gradlew checkArchitecture`。要放行新的依赖方向、受限制品或新层，先更新本文、`ArchitectureRules` 与对应单元测试，再让检查通过，不以绕过检查换取通过。
- 新依赖是否逐目标核对 Android、iOS、JVM 桌面与 wasmJs 的 API、运行时、驱动/引擎和测试支持，而不只是看存在 KMP artifact？
- 公共 API、安全承诺、取消与资源释放由谁负责？是否需要 ADR、单元测试和对应平台测试？

现阶段已按真实客户端需求落地 `:foundation:core:preferences`、`:foundation:core:security`、`:products:explorer:{domain,data}` 与 Compose Navigation / Koin / Coil 3 / SQLDelight，取舍见 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)。工程工具链与共享语言资源分别沿用 [ADR 0010](../adr/0010-engineering-toolchain-and-ci.md) 与 [ADR 0002](../adr/0002-scoped-localization-and-host-effects.md)。

阶段验证记录见 [V0.3 验证记录](../platform-support/v0.3-validation.md) 与 [V0.1 历史验证](../platform-support/v0.1-validation.md)。
