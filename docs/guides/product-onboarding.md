# 新产品接入指南

本指南面向在 **KrossForge** 多产品工程底座中接入新业务产品（含计划中的 V1.1 **Workbench：AI / LLM 接口工作台**）的开发者与协作 Agent，沉淀了 `Showcase`（`Explorer`）与第二产品 `Terminal` 落地后的完整架构规范与 6 端工程清单。

前置阅读：[架构概览](../architecture/overview.md)、[模块边界与依赖规则](../architecture/module-boundaries.md)、[ADR 0008](../adr/0008-product-composition-and-contracts.md)、[ADR 0012](../adr/0012-v10-terminal-product-and-api-stability.md)。

---

## 1. 接入前提与架构边界

1. **产品零耦合**：新产品（及其客户端宿主）与现有 `Showcase` / `Explorer`、`Terminal` 之间保持**零项目依赖边**。禁止读取其他产品的 Domain/Data 接口、状态、数据库或凭据槽位，禁止在 `apps/` 侧引入跨产品汇总容器（除非通过独立 ADR 评审）。
2. **Foundation 产品无关性与 API 冻结红线**：五个 Foundation 模块（`:foundation:core:{logging,preferences,security}`、`:foundation:presentation:{appframe,designsystem}`）不包含任何产品业务或默认存储标识，且已通过 Kotlin 内置 `abiValidation` 生成黄金 `.api` / `.klib.api` 基线并纳入 `./gradlew qualityCheck`。**新产品不得以修改或放宽 Foundation 公共契约为前提**。
3. **不预建空模块**：只在有真实调用方与职责划分时按产品域建立模块；不要建立万能 `core:model`、全局事件总线、全局 `startKoin` 容器或跨页面 MVI 基类。

---

## 2. 目录结构、Gradle 组名与模块注册

推荐按三层产品目录与独立客户端宿主组织代码（以 `<domain>` 代表小写产品域，`<Product>` 代表大驼峰应用名称）：

```text
apps/
  <domain>AndroidApp/          Android 应用宿主（Gradle：AGP 9 application）
  <domain>DesktopApp/          桌面 JVM 宿主（Gradle：`krossforge.jvm`，覆盖 macOS/Windows/Linux）
  <domain>WebApp/              Web/Wasm 宿主（Gradle：`wasmJs { binaries.executable() }`）
  <domain>IosApp/              独立 Xcode SwiftUI 宿主（非 Gradle 模块，链接静态 Framework）
products/
  <domain>/
    domain/                    纯 Kotlin 领域层（模型、校验规则、端口，启用 explicitApi）
    data/                      数据与平台适配层（Ktor、SQLDelight/AppPreferences、SecureStorage 包装、Koin 模块，启用 explicitApi）
    app/                       产品装配与共享 UI（AppFrame、独立 Koin 隔离容器、Navigation、ViewModel、UI、静态 iOS Framework）
```

在根目录 [`settings.gradle.kts`](../../settings.gradle.kts) 注册上述 6 个 Gradle 子项目后，根 [`build.gradle.kts`](../../build.gradle.kts) 会自动根据项目路径分配产品域 Gradle `group`：

```kotlin
val baseGroup = "io.github.jiangwz.krossforge"
val parentPath = path.substringBeforeLast(':')
group = if (parentPath.startsWith(":products:")) baseGroup + parentPath.replace(':', '.') else baseGroup
```

例如 `:products:<domain>:domain` 的坐标自动变为 `io.github.jiangwz.krossforge.products.<domain>:domain`，从组件标识层避免多个产品使用同名 `domain` / `data` / `app` 子模块时被 Gradle 依赖解析替换冲突。

---

## 3. Convention Plugins 与唯一构建产物命名

所有共享库模块统一使用 [`build-logic`](../../build-logic) 提供的 Convention Plugins，版本统一引用 [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml)：

| 插件 ID | 适用范围 | 提供能力 | 模块脚本需自备配置 |
|---|---|---|---|
| `krossforge.kmp.library` | `:products:<domain>:{domain,data}` 等纯逻辑库 | Kotlin Multiplatform + AGP 9 Android KMP 库、JVM（bytecode 17）、`iosArm64` / `iosSimulatorArm64`、`wasmJs`（Karma + Chrome Headless）、JDK 21 toolchain、`explicitApi()` 严格模式、唯一产物命名；对 `:foundation:*` 开启 `abiValidation` | Android `namespace`、生产与测试依赖；Data 另配 SQLDelight `nonWebMain` 驱动 |
| `krossforge.kmp.compose` | `:products:<domain>:app`、Presentation 层 | 在 `krossforge.kmp.library` 基础上启用 Compose Multiplatform、Kotlin Compose 编译器及 `wasmJs { binaries.executable() }`（供浏览器测试运行器） | Android `namespace` + `androidResources { enable = true }`、`compose.resources { packageOfResClass = ... }`、iOS 静态 Framework 导出 |
| `krossforge.jvm` | `:apps:<domain>DesktopApp` | Kotlin JVM、JDK 21 toolchain、JVM 17 bytecode | `mainClass` 与 `compose.desktop` 打包参数 |

### 唯一 `archivesName` 与 KLib `unique_name`

`KmpLibraryConventionPlugin` 会自动按模块路径生成 `krossforge-<path>`（例如 `krossforge-products-terminal-domain`）用于：
- `BasePluginExtension.archivesName`（JAR / AAR 文件名前缀）；
- JVM 与 JS `moduleName`；
- Native 与 Wasm KLib 的 `unique_name`（统一为 `<group>:krossforge-<path>`，Wasm 通过 `main` 编译传入 `-Xir-module-name` 与 Native 对齐）。

产品装配层（`:products:<domain>:app`）不作为外部 SDK 分发时，可在其 `build.gradle.kts` 显式关闭严格 API 模式并导出静态 iOS Framework：

```kotlin
import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
    id("krossforge.kmp.compose")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    explicitApi = ExplicitApiMode.Disabled
    android {
        namespace = "io.github.jiangwz.krossforge.<domain>.app"
        androidResources { enable = true }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KrossForge<Product>Shared"
            isStatic = true
            binaryOption("bundleId", "io.github.jiangwz.krossforge.<domain>.shared")
            linkerOpts("-lsqlite3") // 若 Data 使用 SQLDelight
        }
    }
}

compose.resources {
    packageOfResClass = "io.github.jiangwz.krossforge.<domain>.app.resources"
}
```

> **Foundation API 冻结校验**：`updateKotlinAbi` 会生成 `api/jvm/*.api`、`api/android/*.api` 与 `api/*.klib.api`；`checkKotlinAbi` 校验当前实现与基线一致。两项任务均要求 KGP 能生成全部目标的 ABI。缺少 Apple 目标时，推断可能把仅 Wasm 可见的工厂提升为公共声明，因此禁止推断。遇到目标缺失时，改用能生成全部目标的环境复核，不得据此刷新基线。

---

## 4. 复用 `:foundation:presentation:appframe`

产品入口（如 `TerminalApp`）直接组合 `:foundation:presentation:appframe` 处理局部语言、主题与首帧日志协调，不得重写多语言预读或重启全局 Locale：

1. **主题与系统栏同步**：通过 `rememberSaveable` 保存 `ThemeMode.name`，使用 `ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.System` 防御恢复；计算 `darkTheme` 后通过 `SideEffect { onDarkThemeChanged(dark) }` 回传给 Android 宿主更新系统栏。
2. **显式多语文案预读与局部作用域**：
   - 使用 `LanguageMode.entries.firstOrNull { it.name == raw } ?: LanguageMode.System` 与 `resolveAppLanguage(mode, systemLanguageTag())` 计算目标语言。
   - 调用 `rememberPreparedTextResources(Res.allStringResources, requested, startup.logger, "<ProductTag>")`，通过 `SideEffect { onTextResourceStateChanged(resources.hostState) }` 通知 Web 宿主更新 `#app.lang` 与失败重试提示。
   - 当 `resources.displayedLanguage == null` 时提前 `return`（Web 保持 `#loading` 遮罩；切换语言失败时保留上一套已显示语言）。
   - 用 `CompositionLocalProvider(LocalAppLanguage provides displayed)` 包裹业务 UI；UI 文本统一调用 `scopedStringResource(Res.allStringResources, resource)`，非 Composable 读取先经 `localizedResource(Res.allStringResources, resource, language)`。
3. **三语文案键与占位符**：在 `values/` 下维护英文 `strings.xml`、中文 `zh_strings.xml`（`zh_` 前缀）与日文 `ja_strings.xml`（`ja_` 前缀），并在 `commonTest` 验证 `Res.allStringResources.keys == base + base.map { "zh_$it" } + base.map { "ja_$it" }`。键集合只能证明翻译齐全。`qualityCheck` 中的 `checkLocalizedStrings` 按产品读取 XML，分别比较参数编号、类型与出现次数，允许 `%1$s` 和 `%2$d` 在译文里换序。
4. **启动首帧日志**：宿主创建进程/加载会话级 `AppStartupSession(logger, displayName, tag, publishHostReady)`，根内容修饰 `Modifier.reportFirstDraw(startup, platformName)`；Web 宿主必须传入 `::notifyHostReady` 确保先成功转换到 Ready 再打印日志。

---

## 5. 组合根、独立 Koin 隔离容器与并发/路由规范

结合 Showcase 与 Terminal 经验，组合根应严格遵守以下约束：

- **局部隔离 Koin 容器**：禁止调用全局 `startKoin`。由产品 `ScopeViewModel`（在宿主 `LocalViewModelStoreOwner` 中创建，若为无 Owner 测试场景提供基于 `DisposableEffect` 清理的局部 Owner）持有 `koinApplication { modules(...) }`，并在 Data 模块中用 `single(createdAtStart = true) { platform } onClose { it?.close() }` 绑定平台实例；重写 `onCleared()` 调用 `context.close()` 级联释放 HTTP 引擎、数据库驱动与观察协程，组成 UI 时用 `KoinIsolatedContext(context = model.context)` 注入依赖。
- **Compose Navigation 路由规范**：
  - `@Serializable` 路由类（如 `internal data object Overview`、`internal data class Detail(val id: String)`）**严禁使用 `private`**（桌面端 Kotlin/JVM `kotlinx-serialization` 反射访问内部构造器会触发运行时首屏崩溃），必须声明为 `internal`。
  - 路由参数仅携带目标 ID/UUID 等非敏感索引，严禁将 Token、完整带查询密钥的 URL 放入路由或 `rememberSaveable`。
  - Web 端需等主数据进入稳定可渲染状态后再通过 `LaunchedEffect(nav) { onNavHostReady(nav) }` 绑定 `bindToBrowserNavigation()`，避免冷启动深链接早于 `NavHost`。
- **主状态与生命周期并发**：
  - 看板/列表主流通过 `.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), Loading)` 暴露为 `StateFlow`（不要加会重发 Loading 的 `onStart`），防止横竖屏切换首帧退回 Loading 卸载 `NavHost`。
  - 前台轮询、巡检与可重复的 UI 状态订阅可由 `lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED)` 驱动。Workbench 等单次计费调用由产品作用域持有，不能因重新订阅而重启。需要互斥的后台任务使用 `Mutex`（如 `patrolGate.withLock`）等待前一次异步取消完全清理后再启动下一轮，防止键切换竞态撞锁。
  - 短暂用户提示（如 Snackbar）使用带自增事件 ID 的状态对象（参考 `NoticeEvent(id, notice)` / `NoticeState`），避免不同操作通知互相覆盖或过期回调误清最新通知。
- **跨目标异常捕获边界**：Kotlin/Wasm 中 JS 互操作异常（`kotlin.js.JsException`）直接继承 `Throwable` 而非 `Exception`。向 UI 降级错误的包装函数应仅重新抛出 `CancellationException` 与 `Error`（避免使用 `it !is Exception` 漏掉 `JsException`），不将平台异常正文直接展示给用户或写入日志。

---

## 6. 存储隔离与多槽位 `SecureStorage`

1. **`AppPreferences`**：必须显式传入通过校验的命名空间（Web 端使用 `createAppPreferences(namespace = "krossforge.<domain>")`，禁止包含冒号 `:`；JVM 节点总路径不超过 128 字符，每段不超过 80 字符）；绝不在偏好存储保存凭据。
2. **`SecureStorage`**：
   - **设备端槽位**：Android、iOS 和桌面装配必须定义产品专属 `service = "io.github.jiangwz.krossforge.<domain>.security"`；若支持多目标/多服务商凭据，按不可变 UUID 构造槽位键（如 `account = "endpoint-$uuid"` 或 `"provider-$uuid"`），重命名条目不得改写 `account`。
   - **Web 会话**：Web 使用无参 `createSecureStorage()`，为每个槽位保留独立的内存实例，刷新后不承诺恢复。
   - **桌面 macOS 身份**：`jvmMain` 显式构造产品级 `MacKeychainIdentity(appBundleName, executableName, signingIdentifier)`，与宿主 `build.gradle.kts` 的 `bundleID`、`packageName` 保持一致，并与 Showcase/Terminal 隔离。
   - **完整载荷上限**：Terminal 的 Token 限 1–512 个可见 ASCII 字符。Windows 存储适配器检查最终 UTF-8 载荷，上限为 2560 字节。计入 URL、分隔符和可选的 `#代际编号\n`。例如 2100 字节 URL 加一个换行和 512 字节 Token 已达 2613 字节。写入失败时 Terminal 返回 `SessionOnly`，仅保留会话副本，不能提示已持久化或回退明文落盘。地址可编辑时须校验绑定地址与代际，解锁后清理失效槽位。
3. **SQLDelight 迁移与 API 24 兼容**：
   - 数据模块只在 `nonWebMain` 引入 SQLDelight 驱动（`wasmJsMain` 通过 `architecture-report` 校验彻底不含 SQLite）。
   - 自首个正式 Schema 起即编写 `1.sqm` 与后续 `2.sqm`... 并开启 `verifyMigrations = true`（确保 `./gradlew :products:<domain>:data:verifyCommonMain<Db>Migration` 可验证完整升级链路）。
   - 为兼容 `minSdk = 24`（Android 内置 SQLite 3.9+），**不要使用需要 SQLite 3.24+ 的 `ON CONFLICT DO UPDATE` 语法**，也不要使用会触发隐式删除引发外键级联删除的 `INSERT OR REPLACE`；应在事务内采用原地 `UPDATE` + `INSERT OR IGNORE`。

---

## 7. 6 端独立宿主接入清单

### Android（`apps/<domain>AndroidApp`）
- 独立 `applicationId` 与 `namespace`，`compileSdk` / `targetSdk = 37`、`minSdk = 24`；
- 如无云备份凭据/私有诊断需求，配置 `android:allowBackup="false"`；按需配置 `networkSecurityConfig`；
- `MainActivity` 使用 `enableEdgeToEdge` + `SystemBarStyle.auto { resolvedDarkTheme }` 接收 `onDarkThemeChanged` 保持安全区图标对比度；
- 位图只放 `mipmap-nodpi`，API 26+ Adaptive Icon 放 `drawable-v26` 并为 API 24/25 配 `values/launcher_icons.xml` 别名；
- 若访问局域网或需申请 Android 17 `ACCESS_LOCAL_NETWORK` 等运行时权限，确保失败回退并在 `onDestroy` 取消挂起请求。

### Desktop（`apps/<domain>DesktopApp`）
- 应用 `id("krossforge.jvm")`，`compose.desktop.application` 配置独立 `packageName`、`macOS.bundleID`、`macOS.packageVersion = libs.versions.macosPackage.get()` 及图标（`.icns` / `.ico` / `.png`）；
- jlink 运行时显式保留 `"java.instrument"`、`"java.management"`、`"java.prefs"`、`"java.sql"`、`"jdk.crypto.ec"`、`"jdk.unsupported"`；
- `main()` 启动前开启 `System.setProperty("java.net.useSystemProxies", "true")`；macOS 打包后实际启动二进制确认输出 `AppStartupSession` 首帧日志且进程稳定存活。

### Web（`apps/<domain>WebApp`）
- 将新 Web 宿主纳入[根构建脚本](../../build.gradle.kts)的 Skiko Wasm 调用保护，检查解包和生产压缩后的产物，并按 [Safari 回归记录](../platform-support/v1.0-validation.md#safari-272-修复与复测)实测首屏与输入。
- 配置独立 `outputModuleName` 与 `outputFileName`（如 `krossforge-<domain>.js`）；
- `index.html` 保持 `#app` 与 `#loading` / `#text-status` 容器物理隔离，`bootstrap.js` 对接 `krossforgeTextResources` 与 `krossforgeAppReady`；
- 务必新增常驻 `apps/<domain>WebApp/src/jsTest/bootstrap.test.cjs` 验证挂载容器、脚本文案与资源失败重试；
- 如允许浏览器直连跨域服务，文档明确 Web 不透明响应限制与内存态凭据生命周期。

### iOS（`apps/<domain>IosApp`）
- 新建独立 Xcode 工程（`PRODUCT_BUNDLE_IDENTIFIER`、`SWIFT_VERSION = 5.0`、`IPHONEOS_DEPLOYMENT_TARGET = 15.0`），`Signing.xcconfig` 可选 `#include? "Signing.local.xcconfig"` 并在根目录 `.gitignore` 忽略本机签名文件；
- Run Script Build Phase 调用 `./gradlew :products:<domain>:app:embedAndSignAppleFrameworkForXcode`；
- Debug 与 Release 构建配置均保留 `-framework <FrameworkName> -ObjC -lsqlite3`；SwiftUI 顶层按 `UIViewControllerRepresentable` + `.ignoresSafeArea()` 桥接并由共享 Compose `safeDrawingPadding()` 管理安全区；
- 若涉及局域网或明文私网调试，补充 `NSLocalNetworkUsageDescription` 与 `NSAppTransportSecurity`（`NSAllowsLocalNetworking`）。

---

## 8. 架构检查与 CI 接入

1. **架构自动守卫**：[`ArchitectureRules`](../../build-logic/convention/src/main/kotlin/io/github/jiangwz/krossforge/buildlogic/architecture/ArchitectureRules.kt) 与 `ModuleClassifier` 已按 `:products:<domain>:{domain,data,app}` 与 `:apps:<Product>*App` 原生识别新产品：
   - `client-product-isolation` 强制每个客户端宿主只能装配单个产品；
   - `layer-direction` 禁止产品间交叉依赖、禁止宿主跳过装配层直连 Domain/Data；
   - `domain-purity` 将 Domain 生产依赖锁死为 Kotlin Stdlib、`kotlinx-coroutines-core` 与 `kotlinx-datetime`；
   - `restricted-artifact` 与 `wasm-isolation` 保障 Kermit、Multiplatform Settings、JNA、SQLDelight、Ktor 引擎与 Compose 各安其位且 Wasm 闭包纯净；
   - `explicit-api` 强制 Foundation 与所有产品 Domain/Data 启用严格 API 模式。
2. **工作流同步清单**：
   - [`.github/workflows/ci.yml`](../../.github/workflows/ci.yml)：`android` 增加 Android App/Test APK 构建，`web` 增加生产分发构建与 `bootstrap.test.cjs`（共享 `jvmTest`、`testAndroidHostTest`、`wasmJsBrowserTest` 与 `qualityCheck` 自动覆盖新模块）；
   - [`.github/workflows/platforms.yml`](../../.github/workflows/platforms.yml)：`apple` 增加 iOS Framework 链接与 Xcode 模拟器构建，`desktop` 增加桌面宿主编译；
   - [`.github/workflows/package.yml`](../../.github/workflows/package.yml)：扩展 `inputs.product` 选项并在三 OS / Web 矩阵产出独立命名的安装包 artifact；
   - 同步更新 [持续集成指南](ci.md) 与 [构建与测试指南](build-and-test.md)。

---

## 9. V1.1 第三产品 `Workbench`（AI / LLM 接口工作台）接入指引

V1.1 已通过 Phase 0 传输原型验证。下列接入约束依据[首版需求](../architecture/v1.1-workbench-requirements.md)和 [ADR 0013](../adr/0013-workbench-request-diagnostics.md)。模块与宿主按[实施计划](../architecture/v1.1-workbench-plan.md)分阶段创建。

1. **模块拓扑与标识**：
   - Gradle 模块：`:products:workbench:{domain,data,app}` 与 `:apps:workbench{Android,Desktop,Web}App`，Xcode 工程 `apps/workbenchIosApp`（Framework `KrossForgeWorkbenchShared`）。
   - 应用标识（Android Application ID、iOS / macOS Bundle ID）：`io.github.jiangwz.krossforge.workbench`。
2. **存储与凭据隔离**：
   - 偏好存储命名空间：`krossforge.workbench`；
   - 设备安全区：`service = "io.github.jiangwz.krossforge.workbench.security"`、按 Provider 稳定 UUID 分配 `account = "provider-<uuid>"`、独立 `MacKeychainIdentity("KrossForgeWorkbench.app", "KrossForgeWorkbench", "io.github.jiangwz.krossforge.workbench")`、Key 可设 512 字节业务上限。绑定 Provider 和地址等元数据后还须检查最终 UTF-8 载荷，Windows 超过 2560 字节时明确提示仅会话可用。
3. **传输与数据约束**：
   - `:products:workbench:domain` 保持纯 Kotlin（输入、参数、执行事件、诊断结果与对比规则，以及服务目录、单次执行和摘要存取端口）；
   - Ktor SSE 流式长连接解析、连接/读超时及流中断与取消处理、多表诊断历史 SQLDelight Schema（从 `1.sqm` 起配 `verifyMigrations = true`）全部隔离在 `:products:workbench:data` 内部，Web 端仅将非敏感配置与诊断摘要写入 `AppPreferences`。各端正文仅在内存保留，Web API Key 仅限当前会话。
4. **底座成熟度终验标准**：
   - 在 **不修改 5 个 Foundation 模块黄金 `.api` / `.klib.api` 基线（`./gradlew qualityCheck` 含全部 5 项 `checkKotlinAbi` 零基线修改全绿）** 的前提下完成 `Workbench` 四端代码接入与测试。
