# ADR 0010：工程化工具链与持续集成

- 状态：采用，作为 V0.3 的设计依据
- 日期：2026-12-01
- 范围：构建逻辑、架构约束检查、静态检查与持续集成。不改变产品功能、公共 API、网关协议和已有数据格式。
- 关联：[ADR 0001](0001-v01-platform-foundation.md)、[ADR 0008](0008-product-composition-and-contracts.md)、[静态检查指南](../guides/static-analysis.md)、[持续集成](../guides/ci.md)、[开发者指南](../guides/developer-guide.md)

> 演进注记：下文成文于 V0.3 初始化阶段（当时工程尚为九模块、`3 KMP + 2 Compose + 2 JVM` 且尚未引入导航框架）。随后的 [ADR 0011](0011-github-explorer-and-client-architecture.md) 将工程演进为十模块客户端架构（`5 KMP + 2 Compose + 1 JVM`）并引入 Compose Navigation，相关持续集成首次云端运行结果见[持续集成](../guides/ci.md)。

## 背景

V0.2 结束时有九个 Gradle 模块。五个 KMP 库和两个 JVM 模块各自重复配置 target、工具链与 `explicitApi()`；模块边界写在[模块边界](../architecture/module-boundaries.md)里，只靠评审执行；没有统一的格式与静态检查，也没有可重复的自动回归入口。ADR 0001 约定“Convention Plugins 留到 V0.3 按实际重复提取，不创建空 build-logic”。V0.3 兑现这一约定，并把已有的文档约束变成会失败的检查。

## 决策

| 设计问题 | 决定 | 依据 |
|---|---|---|
| 重复的构建配置放在哪里？ | `build-logic` 作为 included build，经 `pluginManagement { includeBuild("build-logic") }` 接入，只提取已有的重复：`krossforge.kmp.library`（Android KMP 库、JVM、iOS arm64 与模拟器、wasmJs、`explicitApi()`、JDK 21 / JVM 17）、`krossforge.kmp.compose`（在前者之上加入 Compose 插件与 wasmJs 可执行产物）、`krossforge.jvm`（工具链与字节码目标）。Android 应用与 Web 宿主各只有一份，不抽取 | 三个插件分别有 3 个 KMP 库、2 个 Compose 库和 2 个 JVM 模块调用；没有为未来模块预建的空约定 |
| 构建逻辑的版本从哪里来？ | build-logic 与主构建共用同一份 Version Catalog；Kotlin 与 AGP 的插件 API 以 `compileOnly` 引用，运行期类由根项目声明的插件加载 | 版本只在 `libs.versions.toml` 维护一处，也避免同一插件被不同类加载器重复加载 |
| 模块边界怎么强制？ | `krossforge.architecture` 注册 `checkArchitecture`：在配置阶段末尾从实际 Gradle 项目依赖与 Kotlin source set 取数，规则集中在 `ArchitectureRules`，违规时构建失败并给出可操作的信息 | 取数不解析脚本文本，也不读文档。`model-sanity` 规则在取数落空时失败，而不是让其他规则空转。规则与[模块边界](../architecture/module-boundaries.md#规则与检查的对应)逐条对应 |
| 格式与静态检查用什么？ | ktlint 1.8.0 + Detekt 2.0.0-alpha.7，均以 CLI fat jar 经 `JavaExec` 运行。ktlint 只开卫生类规则，Detekt 以 light 模式运行，既有发现冻结为基线 | 见[静态检查指南](../guides/static-analysis.md)。两者均为宽松许可（ktlint MIT、Detekt Apache-2.0），只在构建机的独立 JVM 中运行，不进入任何模块的类路径或产物 |
| CI 如何分层？ | `ci.yml`（Linux，非纯文档 PR 与 master 推送、手动）：静态检查、JVM、Android 构建与 host 测试、Wasm 测试与分发。`platforms.yml`（仅手动）：iOS 与三系统桌面。`package.yml`（手动）：未签名安装包 | 见[持续集成](../guides/ci.md)。昂贵或必须在对应系统验证的检查不拦截 PR |
| 谁拥有安全存储接口？ | 安全存储接口在随后的 [ADR 0011](0011-github-explorer-and-client-architecture.md) 中已从单一产品下沉为 Foundation Core 模块 `:foundation:core:security` | 随着客户端底座全面覆盖多端，凭据与普通偏好分离具备跨产品通用性 |

### 2026-12-16 触发策略修订

纯文档变更不触发构建。PR 继续自动验证，合并后仅在确认 PR 检查成功且试合并与实际合并基线、来源和文件树相同的情况下复用。无法确认时运行完整检查，保留直接推送的安全网。Platforms 改为阶段验收与发布前手动触发，Package 仍为手动。保留现有检查内容与平台覆盖，详见[持续集成](../guides/ci.md)。

### CI 的约束

- **权限与供应链**：workflow 级 `permissions: contents: read`；checkout 不保留凭据；所有第三方 Action 都固定到提交 SHA（注释标明版本），不使用可移动的标签；仅 master 推送核验作业额外授予 Actions 和 PR 只读权限，使用内建令牌核对运行记录，不使用自定义密钥，不签名、不公证、不发布。
- **缓存**：`setup-gradle` 使用 `cache-provider: basic`。默认的 `enhanced` 依赖商业缓存服务，其条款未经评估，不启用。
- **Runner**：使用具体标签（`ubuntu-24.04`、`windows-2025`、`macos-26`），不使用 `*-latest`，避免镜像升级使结果漂移；Apple 作业显式选择 Xcode 26.4.1。
- **范围**：不覆盖 Android 仪器测试、真实账号与设备凭据库、Windows/Linux 桌面实机交互、签名与分发。这些仍按各验证记录在对应环境验收。

## 取舍与复核

- **没有使用 Detekt 与 ktlint 的 Gradle 插件。** Detekt 2.x 目前只有 Alpha 版本，没有验证其 Gradle 插件对 KMP + AGP 9 的适配。CLI 不进入项目类路径，升级互不牵连。代价是失去按 source set 分任务的能力，以及 Detekt 的类型解析规则：light 模式下不会运行。
- **ktlint 只管卫生类规则。** 18 条排版规则与现有风格冲突，强制开启只会造成大面积无语义改动，改由评审把关；这意味着风格一致性没有自动保证。
- **基线冻结既有发现，不掩盖新增。** 基线共 3 条既有发现（均位于早期 UI/Locale 文件），新增发现必须修复或经评审就地豁免，不得写入基线。
- **架构检查依赖 Kotlin 插件扩展与声明配置名。** 升级 Kotlin、AGP 或 Gradle 后，运行 `:build-logic:convention:test` 及 `checkArchitecture`，并核对实际架构报告里的 Android 依赖与 Wasm 闭包。新增模块若无法按路径归类，`module-classification` 会失败并提示先更新边界文档与规则。
- **V0.3 初始检查记录（后续实测见 [V1.0 验收记录](../platform-support/v1.0-validation.md)）。** 已通过 actionlint 与 shellcheck 的静态检查，镜像版本与命令均按官方文档核对；首次推送后可能出现内存、Chrome 沙箱、Windows 打包或 iOS 模拟器的环境问题，见[持续集成](../guides/ci.md)的排查清单。在观察到稳定通过之前，不把任何检查设为必需（required checks）。
- **没有升级 Kotlin、AGP、Gradle、JDK 与既有依赖**，也没有引入导航框架或 SKIE。

复核时点：升级 Kotlin / AGP / Gradle 或 Detekt；新增模块或产品；放行新的依赖方向；首次推送后观察 CI 并决定是否设为必需检查。
