# OmniFrame 参考方案评审

## 结论与范围

评审依据是原始需求附带的 OmniFrame 参考规范，原文未随本快照分发。评审时没有独立仓库可供源码核查。以下结论只针对该规范，不能推断其实际实现或测试质量。

沿用六端视角、产品与 Foundation 分离、端口适配、单向状态流、显式 API、Design System Token 和分平台验证。V0.1 初始五模块，加入共享日志后为六个；V0.3 工程化增加 `build-logic` included build，并通过 GitHub Explorer 客户端闭环整合为当前十个 Gradle 模块（[ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)，新增 `:foundation:core:preferences`、`:foundation:core:security` 与 `:products:explorer:{domain,data}`）。下文按现行工程区分已有实现与取舍。模块清单见[模块边界](module-boundaries.md)。

## 逐项处置

| 参考建议 | 处置 | KrossForge 决定与理由 |
|---|---|---|
| 六端目标、共享 Kotlin/UI、轻宿主 | 采纳 | Android/iOS/Web 各有入口，桌面三端共用 JVM 宿主。目标配置不代表六端都已运行。 |
| Foundation 无业务、单向依赖 | 已采用 | 产品依赖 Foundation，Explorer Data 已实现 Explorer Domain 的端口。Showcase 作为组合根装配实现。 |
| 所有实体放 `core:model` | 否决 | User/Tenant 等属于具体领域，按实际共享契约拆分，避免公共模型演变为业务耦合中心。 |
| JDK 21 强制适用于所有 Android 项目 | 调整 | JDK 21 是本工程 daemon/toolchain 基线，不是 Android 通用硬要求；分别核对 Gradle、AGP、Kotlin 兼容性。JVM bytecode 为 17。 |
| 固定旧版 Gradle/Kotlin/AGP 基线 | 调整 | 使用已核对组合 Kotlin 2.4.21、CMP 1.12.2、AGP 9.3.1、Gradle 9.5.0。原 AGP 9.5.1 超出 Kotlin 官方兼容范围，原 Gradle 9.6 不沿用。 |
| minSdk 24 就无需脱糖 | 否决 | 语言特性脱糖与 Java API core library desugaring 是不同问题；是否需要取决于实际 API 和最低平台支持，不能从 minSdk 24 推导出豁免。当前不预装无需求的脱糖配置。 |
| Xcode 仅管签名/TestFlight | 否决 | Xcode 提供 Apple SDK、编译器、链接器与模拟器工具，是 iOS framework/宿主构建所需，不只是证书管理。Command Line Tools 不能代替完整 iOS SDK 环境。 |
| Version Catalog、配置缓存、并行构建 | 已采用 | 工程已配置 catalog 和对应 Gradle 开关。性能收益需要针对实际项目测量冷构建、增量构建与配置缓存复用。 |
| Convention Plugins 与完整模块树 | Convention Plugins 已采用；完整模块树否决 | V0.3 按真实重复提取，当前十模块工程由三个插件分别服务五个 KMP 库、两个 Compose 模块与一个 JVM 宿主模块（`:apps:desktopApp`），Android 与 Web 宿主没有重复配置，未迁移。仍不预建无调用方的空模块，取舍见 [ADR 0010](../adr/0010-engineering-toolchain-and-ci.md) 与 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)。 |
| Foundation 显式 API | 已采用 | 四个 Foundation 模块和 Explorer Domain/Data 均启用 `explicitApi()`。公开类型涉及的依赖通过 `api` 暴露。 |
| Feature 实现零耦合 | 调整 | 禁止直接依赖其他 Feature 实现，但允许领域契约/API、组合根回调与受控导航结果；不能把所有交互都转为全局事件流。 |
| Feature 一律禁止 `expect/actual` | 调整 | 服务接口优先用于需替换/测试的能力；平台 UI 入口和局部平台声明按职责放置，不为禁用语法而扭曲模块归属。 |
| Decompose Component 统一 MVI | 改用 Compose Navigation + ViewModel | Explorer 已采用页面级 `StateFlow` 与类型安全 Compose Navigation 2.10.0（含 Web `bindToBrowserNavigation`），保持局部 UDF 与轻量 ViewModel，不强加通用 MVI 基类。 |
| 所有一次性事件用 Channel | 否决 | 明确生命周期、订阅空窗、丢失、取消、重复、确认与幂等；必要时转为状态。Channel 本身不保证端到端 exactly-once。 |
| 响应式断点与语义主题 tokens | 采纳并限界 | Showcase 按 600/840 dp 分类。Medium/Expanded 在扣除边距与间距后，按列宽是否满足当前字体缩放下的最小可读宽度决定单双列。车载输入与夜间显示需在目标设备验收。 |
| 所有交互原子组件再加 `focusable()` | 否决 | Button 等已有交互/焦点语义；重复焦点节点可能破坏导航。TV/车机按实际控件、D-pad/旋钮、焦点恢复及可访问性验证。 |
| 默认按键声音、焦点放大 | 调整并延后 | 由产品、人机规范、系统音效策略及用户设置决定，避免重复播音；不能强加到所有触摸/桌面场景。 |
| 统一资源与 i18n | 按需采纳 | Showcase 已用 Compose Resources 实现中、英、日文，不改变系统语言；见 [ADR 0002](../adr/0002-scoped-localization-and-host-effects.md)。尚未建立通用图片或宿主原生文案的本地化框架。 |
| Detekt、CI、跨平台测试底座 | 已采用，三层 CI 已全绿 | 已有共享领域、数据适配、控制器与宿主测试。V0.3 加入 ktlint 1.8.0 与 Detekt 2.0.0-alpha.7（CLI，`light` 分析模式）和自动架构检查，并提供三个 GitHub Actions 工作流。**提交 `22c92a3` 已跑通 `CI`4/4、`Platforms`4/4 与 `Package`4/4；逐平台实机交互与凭据持久结果仍以验证记录为准**。 |
| 每次先全平台 `check` | 调整 | 从改动相关 target 验证，再扩大范围。无完整 Xcode 时不要求先跑会触发 Apple 任务的全平台检查。提交前的快速检查是 `./gradlew qualityCheck`，它不含各平台测试；根 `check` 会连带触发各目标测试。 |

## 已采用的依赖与候选技术

采用范围以模块的生产依赖和 source set 为准。版本见 [Version Catalog](../../gradle/libs.versions.toml)。

| 技术 | 采用范围或触发下一次评估的条件 |
|---|---|
| Ktor 与序列化 | 已采用 | Explorer Data 按 Android / iOS / JVM / Wasm 选择 Android / Darwin / CIO / JS 引擎，结合 `kotlinx-serialization-json` 1.13.0 直连 `https://api.github.com`。 |
| SQLite / SQLDelight | 已采用（非 Web） | SQLDelight 2.4.1（`AndroidSqliteDriver` / `NativeSqliteDriver` / `sqlite-driver` + `sqlite-jdbc`）在非 Web 端缓存仓库、详情与本地收藏；Web 端通过 `BrowserExplorerLocalDataSource` 写入 `AppPreferences`。 |
| Multiplatform Settings | 已采用 | 由 `:foundation:core:preferences` 隔离封装为 `AppPreferences`，保存主题、语言、筛选及 Web 本地缓存；不替代设备安全存储，严禁存放凭据。 |
| Koin | 已采用（局部隔离容器） | `ShowcaseApp` 通过 `ShowcaseScopeViewModel` 在宿主 `ViewModelStoreOwner` 内保留局部 `KoinApplication` 与 `koinViewModel` 生命周期，在 `onCleared()` 关闭；测试覆写路径经 `DisposableEffect` 释放，全程不注册全局 `startKoin`。 |
| Compose Navigation | 已采用 | 采用 `org.jetbrains.androidx.navigation:navigation-compose:2.10.0` 管理类型安全路由（`HomeRoute` / `ExplorerListRoute` / `ExplorerDetailRoute`），并在 Wasm 绑定浏览器历史栈。 |
| Coil 3 | 已采用 | `coil-compose` + 无参 `KtorNetworkFetcherFactory()` 在 `ShowcaseApp` 配置 `SingletonImageLoader` 加载仓库所有者与贡献者头像。 |
| SKIE | 延后 | 当前 SwiftUI 仅桥接 `UIViewController`，没有直接消费 Kotlin suspend/Flow/业务模型的需求，仍不引入额外互操作插件。 |
| coroutines / datetime / io | 已采用 | 协程配合 `StateFlow` 与取消传播；日期处理采用 `kotlinx-datetime` 0.8.0（搭配 Kotlin stdlib `Instant` / `Clock`）；网络响应体使用 `kotlinx.io` 与字节限额校验。 |

## 原规范遗漏的验收项

1. **平台与架构分开记账**：macOS 构建不能代替 Windows/Linux 包与运行验证；iOS 当前只含 arm64 设备和 Apple Silicon 模拟器。Web 验证 WasmGC 浏览器、首屏加载和部署约束。
2. **状态恢复与副作用**：区分页面重组、Activity recreation、进程重建、浏览器刷新和桌面重启；`rememberSaveable` 不是通用持久化。
3. **安全与异常边界**：协程取消不吞掉，日志脱敏，凭据与普通设置分离；重试需幂等及超时边界，资源释放有拥有者。
4. **交互与可访问性**：键盘、鼠标、触摸、焦点顺序、读屏、缩放及不同安全区域分别验证；明暗配色不自动满足车载/金融规范。
5. **发布与权属**：桌面包在对应 OS 验证，Apple 签名与分发另验；仓库 URL、许可证和账号归属须确认。namespace 是命名选择，不是所有权证明。

## 官方依据与验证边界

版本选择依据以下官方来源；文档记录兼容性决策，不代替本机编译测试：

- [Kotlin Multiplatform compatibility guide](https://www.jetbrains.com/help/kotlin-multiplatform-dev/multiplatform-compatibility-guide.html)
- [Compose compatibility and versioning](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-compatibility-and-versioning.html)
- [Android KMP library plugin](https://developer.android.com/kotlin/multiplatform/plugin)
- [AGP 9.3 release notes](https://developer.android.com/build/releases/agp-9-3-0-release-notes)
- [Compose Multiplatform 1.12.2 release](https://github.com/JetBrains/compose-multiplatform/releases/tag/v1.12.2)

客户端架构与工程化验证见 [V0.3 验证记录](../platform-support/v0.3-validation.md)，初始化与历史平台适配见 [V0.1 验证记录](../platform-support/v0.1-validation.md)。
