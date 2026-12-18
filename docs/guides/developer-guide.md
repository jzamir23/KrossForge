# 开发者指南

面向在 KrossForge 中新增或修改代码的开发者与 Agent。先读 [README](../../README.md)、[架构概览](../architecture/overview.md)和[模块边界](../architecture/module-boundaries.md)；新增产品业务与宿主遵循[新产品接入指南](product-onboarding.md)；构建与测试命令见[构建与测试](build-and-test.md)，静态检查见[静态检查指南](static-analysis.md)，持续集成见[持续集成](ci.md)。

## 1. 日常流程

1. 修改后先运行受影响模块的测试，命令见[构建与测试](build-and-test.md)。
2. 提交前运行 `./gradlew qualityCheck`（架构边界、三语文案、5 个 Foundation 模块 `checkKotlinAbi`、ktlint、Detekt 与检查器单元测试，不含各平台测试）。ktlint 失败时先 `./gradlew ktlintFormat`，再审阅 `git diff`；Detekt 的新增发现要修复，不要写入基线；Foundation 黄金 ABI 只在经评审的契约升级时运行对应模块的 `updateKotlinAbi`。缺少目标时转到能生成完整 ABI 的环境执行，并按[回归步骤](build-and-test.md#质量检查)验证。
3. 改动涉及依赖、平台 target 或 Wasm 编译范围时，读 `build/reports/architecture/architecture-report.txt` 确认模块分层与依赖符合预期。
4. 涉及公共 API、导航路由契约或已有本地存储格式时，先对照 [ADR 0008](../adr/0008-product-composition-and-contracts.md) 与 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md) 的兼容性要求。
5. 源码注释、构建配置注释与提交描述使用简体中文；命令、文件名与 API 名称保留原文。

## 2. 构建逻辑

`build-logic` 是通过 `pluginManagement { includeBuild("build-logic") }` 接入的 included build，**不计入主构建的模块总数**，与主构建共用 `gradle/libs.versions.toml`。

| 插件 id | 应用于 | 提供 | 模块仍需自己写 |
|---|---|---|---|
| `krossforge.kmp.library` | KMP 库 | Kotlin Multiplatform + Android KMP 库插件；Android（含 host 测试）、JVM、iOS arm64 与模拟器 arm64、wasmJs（Karma + Chrome Headless）；`explicitApi()`；`klibUniqueName` 对齐与 Foundation `abiValidation`；JDK 21 toolchain 与 JVM 17 字节码；compileSdk/minSdk 取自 Version Catalog | Android `namespace`、依赖、资源配置 |
| `krossforge.kmp.compose` | 使用 Compose 的 KMP 库 | 在上面基础上加入 Compose Multiplatform 与 Kotlin Compose 插件，以及 wasmJs 可执行产物（浏览器测试运行器需要） | 同上，加 Compose 依赖 |
| `krossforge.jvm` | 纯 JVM 模块（桌面宿主或独立 JVM 工具/服务） | Kotlin JVM、JDK 21 toolchain、JVM 17 字节码 | 入口类、依赖、打包配置 |
| `krossforge.architecture` | 仅根项目 | `checkArchitecture` | — |
| `krossforge.quality` | 仅根项目 | `ktlintCheck`、`ktlintFormat`、`detekt`、`detektBaseline`、`checkLocalizedStrings`、`qualityCheck` | — |

`apps/androidApp`（AGP 应用）与 `apps/webApp` 各只有一份，不套用 convention 插件，仍在自身脚本里配置。需要关闭 `explicitApi()` 的产品模块（如 Showcase）在自己的脚本里显式设置。

修改 build-logic 后运行 `./gradlew :build-logic:convention:test checkArchitecture`。单元测试覆盖架构规则和 Gradle、Kotlin 插件的取数逻辑。升级 Kotlin、AGP 或 Gradle 后，再看本仓库的架构报告，核对 Android 依赖、Wasm source set 闭包与分层是否仍完整。

## 3. 新增模块

只创建有真实调用方的模块；不预建 Domain、Data 或能力的空模块。步骤：

1. 路径必须能被归类，否则 `checkArchitecture` 以 `module-classification` 失败：`:foundation:core:*`、`:foundation:presentation:*`、`:products:<产品>`、`:products:<领域>:domain` / `:data` / `:app`、`:apps:*`（名称以 `Gateway` 或 `Server` 结尾的视为服务端宿主，不得依赖 UI）。
2. 在 `settings.gradle.kts` 的 `include(...)` 里加入。
3. 在模块的 `build.gradle.kts` 中应用对应的 convention 插件，写 Android `namespace` 与依赖。
4. 运行 `./gradlew checkArchitecture`，按报错调整依赖。
5. 确需放行新的依赖方向、受限制品或新的层时，**先**更新[模块边界](../architecture/module-boundaries.md)、`ArchitectureRules` 与对应单元测试，再让检查通过；不要通过绕过检查或降低规则来换取绿灯。

Foundation（`logging`、`preferences`、`security`、`appframe`、`designsystem`）及各产品的 Domain / Data 须启用 `explicitApi()` 严格模式；公共签名涉及的库用 `api`，内部依赖用 `implementation`。Foundation 五个模块已启用 `abiValidation` 冻结黄金 `.api` / `.klib.api` 基线，详见[新产品接入指南](product-onboarding.md)。

## 4. 版本号

| 位置 | 说明 |
|---|---|
| `gradle/libs.versions.toml` 的 `krossforge` | 项目 SemVer；Android `versionName`、Gradle 项目版本与桌面 DEB / MSI 的 `packageVersion` 使用它 |
| `apps/androidApp`、`apps/terminalAndroidApp` 各自 `build.gradle.kts` 的 `versionCode` | 每次发布版本递增 |
| `apps/iosApp`、`apps/terminalIosApp` 各自的 `project.pbxproj` | `MARKETING_VERSION` 与 `CURRENT_PROJECT_VERSION`，Debug 与 Release 各一处 |
| `libs.versions.toml` 的 `macosPackage` | 仅为满足 `jpackage` 要求首段大于 0，不随项目版本变化 |
| 文档 | README、`AGENTS.md`、`overview.md`、`build-and-test.md`、`development-handoff.md` 中描述“当前版本”的文字；验证记录里的历史结果不改 |

## 5. 设备凭据的安全存储

跨平台重构后，安全存储接口已下沉至 Foundation Core 模块 `:foundation:core:security`，与轻量偏好存储 `:foundation:core:preferences` 严格分离（见 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)）。

**接口**：`SecureStorage`（`commonMain`）。

| 方法 / 成员 | 语义 |
|---|---|
| `read()` | 返回 `StoredSecret.Found`、`StoredSecret.Missing` 或 `StoredSecret.Unavailable`；“不可用”不等于“不存在” |
| `save(value)` / `saveForSession(value)` / `clear()` | 保存或删除当前槽位凭据；`saveForSession` 返回带会话修订号的 `StoredSecret.Found` |
| `clearIfCurrent(stored)` | 仅当存储值与修订号均未变更时清理，返回 `SecretRemoval`（防止旧请求覆盖新保存凭据） |
| `mode` | 标识当前宿主安全存储模式：`SecureStorageMode.DeviceKeystore` 或 `SessionMemory` |

`nonWebMain` 的 `SecureStorageOperations` 通过 `Mutex` 与按 `(service, account)` 索引的 `slotRevisions` 在后台 IO 调度器上串行化访问，拒绝空白与 NUL 并捕获平台异常。上层业务 `:products:explorer:data` 的 `DefaultExplorerTokenStore` 委托 `SecureStorage` 管理会话生命周期。

**创建入口与后端**：

| 平台 | 入口 | 后端 |
|---|---|---|
| Android | `createSecureStorage(context, service, account)` | AndroidKeyStore AES-GCM 密钥加密，密钥别名与 `noBackupFilesDir` 密文文件名共同绑定 `(service, account)` 的 SHA-256 摘要 |
| iOS | `createSecureStorage(service, account)` | Keychain，`kSecAttrAccessibleWhenUnlockedThisDeviceOnly`（仅本设备） |
| Desktop / JVM | `createSecureStorage(service, account, macIdentity)` | JNA 5.19.1 调用 macOS Keychain、Windows Credential Manager（`Advapi32`）或 Linux Secret Service |
| Web / Wasm | `createSecureStorage()` | 返回 `InMemorySecureStorage`（仅存活于会话内存，`mode = SecureStorageMode.SessionMemory`） |

凭据库不可用时仅在会话内存中使用并由 UI 提示用户，不回退到 `AppPreferences` 或明文文件。使用规则：

- 仅校验格式并经用户确认的 PAT（`ghp_` / `github_pat_`）才请求保存。
- 仅 `401` 才自动删除并要求重新输入，网络失败或 `403` 限流保留；用户点击“清除令牌”显式删除。
- 凭据不写日志，不放进 `rememberSaveable`，不落盘为明文；不承诺 Web 与设备安全区同等安全。

## 6. 提交前清单

- [ ] `./gradlew qualityCheck` 通过
- [ ] 受影响模块与平台的测试已运行，报告的结果是本轮实际运行的
- [ ] 用户可见文案的中、英、日三份资源键对应，格式占位符一致
- [ ] 没有记录凭据、用户输入或完整 URL 查询参数
- [ ] 过程脚本、截图与日志没有留在仓库里（统一放 scratch 目录）
- [ ] 改动涉及版本、依赖方向或平台能力时，同步了相关文档
