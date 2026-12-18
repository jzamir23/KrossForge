# ADR 0011：GitHub 开源项目浏览器与全端客户端架构闭环

- 状态：已接受
- 日期：2026-12-04
- 相关：[ADR 0001](0001-v01-platform-foundation.md)、[ADR 0002](0002-scoped-localization-and-host-effects.md)、[ADR 0003](0003-unified-app-logging.md)、[ADR 0008](0008-product-composition-and-contracts.md)、[ADR 0010](0010-engineering-toolchain-and-ci.md)

## 背景

早期演示曾内置特定账号查询与本地 JVM 伴随服务端，存在较强的前置门槛：

1. 未持有特定账号凭据或未部署本地 JVM 伴随服务时，核心业务链路无法开箱即用地完整运行。
2. 本地伴随服务仅服务于特定宿主方案（尤其 Web 端依赖本机回环代理），偏离“跨 6 端一致客户端架构基础设施（导航、轻量偏好、安全存储、本地数据库、依赖注入、图片加载与分页详情业务）”的验证目标。

经过技术可行性核验（GitHub REST API `/search/repositories` 与 `/repos/{owner}/{repo}` 及其 Releases/Contributors 端点、以及 `avatars.githubusercontent.com` 均原生返回标准 CORS 响应头，支持无认证直连或可选 PAT `Authorization` 请求），确认 **GitHub 开源项目浏览器（List → Click Item → Detail）** 可作为全 6 端一致的真实业务切片。

## 决策

1. **移除早期特定账号演示模块与伴随服务端**：
   - 删除对应的历史 Domain/Data/服务端模块、对应 Showcase UI/多语言资源以及历史专项 ADR/验收文档，全面聚焦面向 6 端的统一客户端架构。
2. **重组为 10 个 Gradle 模块**：
   - 客户端宿主（3 个）：`:apps:androidApp`、`:apps:desktopApp`、`:apps:webApp`（另加非 Gradle Xcode 宿主 `apps/iosApp` 涵盖 iOS 真机与模拟器）。
   - Foundation 层（4 个，全部保持 `explicitApi()` 严格模式）：
     - `:foundation:core:logging`（`AppLogger` 封装 Kermit）
     - `:foundation:core:preferences`（`AppPreferences` 封装 `multiplatform-settings` 1.3.0：`SharedPreferences` / `NSUserDefaults` / `java.util.prefs.Preferences` / Wasm `StorageSettings` 伴不可写环境内存回退）
     - `:foundation:core:security`（`SecureStorage` 下沉为 Foundation 能力：AndroidKeyStore AES-GCM `noBackup`、iOS device-only Keychain、Desktop JVM JNA 5.19.1 对接 macOS Keychain / Windows Credential Manager / Linux Secret Service、Wasm `InMemorySecureStorage`）
     - `:foundation:presentation:designsystem`（共享视觉规范与响应式断点）
   - 产品域与装配层（3 个）：
     - `:products:explorer:domain`（纯 Kotlin 领域模型、分页/筛选/搜索历史/输入校验规则与 `ExplorerRepository` / `ExplorerTokenStore` / `ExplorerSearchHistoryStore` 端口，仅允许 Kotlin stdlib、`kotlinx-coroutines-core` 与 `kotlinx-datetime`）
     - `:products:explorer:data`（Ktor 3.6.2 全 6 端直连 `https://api.github.com`、SQLDelight 2.4.1 `nonWebMain` 真实 SQLite 持久化缓存与收藏、Wasm 经 `AppPreferences` 本地 JSON 缓存、`PreferencesSearchHistoryStore` 与 Koin `explorerDataModule`）
     - `:products:showcase`（组合根：`KoinIsolatedContext` + `koinViewModel`、Compose Navigation 2.10.0 类型安全路由 `HomeRoute` / `ExplorerListRoute` / `ExplorerDetailRoute` 且在 Wasm 通过 `bindToBrowserNavigation()` 绑定浏览器历史栈、Coil 3.6.3 `SingletonImageLoader` + `KtorNetworkFetcherFactory`、`ExplorerListViewModel` / `ExplorerDetailViewModel`）
3. **跨平台构建与架构守卫同步收紧**：
   - 更新 `ArchitectureRules` 与 `ArchitectureRulesTest`：约束 `multiplatform-settings` 仅留 `:foundation:core:preferences`，`jna` 仅留 `:foundation:core:security`，`sqldelight` 与 `sqlite-jdbc` 仅留数据/服务端层，`koin-*` 与 UI 依赖按层隔离，`wasmJs` 主编译闭包禁止引入 `android-driver`/`native-driver`/`sqlite-driver`/`jdbc-driver` 等非 Web 产物。
   - iOS 宿主（`apps/iosApp/KrossForge.xcodeproj/project.pbxproj`）因链接静态 `KrossForgeShared` Framework，在 Debug 与 Release `OTHER_LDFLAGS` 中补充 `-lsqlite3` 以满足 SQLiter 原生链接。

## 约束与边界

- **只读与可选认证**：所有客户端仅对 `https://api.github.com` 发起只读 `GET` 请求，不开启后台自动轮询。可选 GitHub PAT（仅支持 `ghp_` / `github_pat_` 格式校验）在非 Web 端经 `SecureStorage` 保存，在 Web 端仅持有于会话内存（`SessionMemory`）并由 UI 明确提示，绝不写入 `AppPreferences` 或日志。
- **不以缺失值伪造成功**：部分详情端点（Releases / Contributors）失败时保留已成功主数据并通过 `partialIssue` 提示部分降级；收到 `401` 时自动清除本地 Token 并脱敏日志。
- **独立 Koin 容器生命周期**：`ShowcaseApp` 生产路径通过 `ShowcaseScopeViewModel` 在宿主 `ViewModelStoreOwner` 内保留 `koinApplication { ... }` 与 `KoinIsolatedContext`，仅在 `onCleared()` 关闭容器并释放 `ExplorerLocalDataSource` 与 `GitHubApiClient`（`HttpClient`）；测试覆写路径通过 `DisposableEffect` 销毁，全程不注册全局 `startKoin`。
- **工具链版本对齐**：保持 AGP `9.3.1` 与 Kotlin `2.4.21` / Gradle `9.5.0` 兼容，使用 Ktor `3.6.2`、`navigation-compose` `2.10.0`、`lifecycle-viewmodel-compose` `2.11.0`、`coil` `3.6.3`、`koin` `4.2.2`、`multiplatform-settings` `1.3.0`、`kotlinx-datetime` `0.8.0`、`sqldelight` `2.4.1`。

## 影响与迁移

- `settings.gradle.kts`、`gradle/libs.versions.toml`、`config/detekt/baseline.xml` 与 `.github/workflows/{ci,platforms}.yml` 已同步调整为 10 模块口径与最新检查路径。
- 验证记录维护于 `docs/platform-support/v0.1-validation.md`（V0.1 初始化历史）与 `docs/platform-support/v0.3-validation.md`（当前 10 模块全栈验收）。
