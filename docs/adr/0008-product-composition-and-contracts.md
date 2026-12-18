# ADR 0008：产品装配与跨边界契约的演进

- 状态：采用，与 [ADR 0011](0011-github-explorer-and-client-architecture.md) 一并作为扩展新产品时的设计依据
- 日期：2026-11-23（2026-12-07 同步为当前客户端架构实例）
- 范围：产品接入、能力归属、生命周期与兼容性。

## 背景

KrossForge 要让 Commerce、Finance、Terminal 等产品独立组合 Foundation。当前客户端架构已同时涉及三种演进契约：Compose 页面消费 Domain 模型与端口、Data 的网络编解码器与 REST API 交换 JSON、本地持久化（SQLDelight 表结构与 `AppPreferences` JSON 快照）在版本升级与配置变更期间持续读取历史数据。修改一个契约类型可能同时影响这三处；Android、iOS、Desktop 和 Web 即使共用同一 Domain 模型，也可能具备不同的缓存介质、凭据能力与容器生命周期。[原始需求](../architecture/requirements-v1.0.md)

## 产品如何接入

| 设计问题 | 决定 | 现有参照 |
|---|---|---|
| 一个页面的规则放在哪里？ | 局部选择、交互草稿与自适应布局归 Presentation；有独立业务含义、可脱离 UI 验证的规则归产品 Domain；多步流程需要编排时再按需提取 UseCase | 主题/语言交互状态归 Showcase；查询拼接、分页合并、搜索历史去重上限与 PAT 校验归 [Explorer Rules](../../products/explorer/domain/src/commonMain/kotlin/io/github/jiangwz/krossforge/explorer/domain/ExplorerRules.kt) |
| 谁选择实现与管理生命周期？ | 宿主提供生命周期和平台上下文，产品组合根装配局部容器并向 ViewModel 注入 Domain 端口；宿主配置变更时由保留容器持有持久化与网络资源 | `ShowcaseApp` 通过 `ShowcaseScopeViewModel` 在宿主 `ViewModelStoreOwner` 内保留局部 `KoinApplication`，在真正退出时关闭 `ExplorerLocalDataSource` 与 `GitHubApiClient` |
| 什么时候拆模块或复用 Foundation？ | 先把变化限制在调用方所属产品内；有跨产品复用需求或独立编译/平台隔离边界时再下沉 Foundation，特定业务规则与数据格式仍留在产品 Domain/Data | 日志（`AppLogger`）、偏好（`AppPreferences`）、安全存储（`SecureStorage`）与设计系统属于 Foundation；GitHub REST 客户端与 `ExplorerDatabase.sq` 留在 `:products:explorer:data` |
| 不同产品如何协作？ | 宿主按产品选择入口与应用标识；跨模块共享业务由拥有该语义的领域提供小契约，经组合根传递明确参数、结果或回调 | 新产品直接依赖所需 Foundation 模块，通过不同的 `service` 与 `account` 参数隔离各自 `SecureStorage` 密文与密钥别名 |

能力选择要区分**目标平台支持**、**本机配置可用**和**本次操作成功**：例如 `SecureStorage` 虽跨 6 端提供统一接口，但受限环境（如缺失密钥服务或 Web 端）可能返回 `Unavailable` 或 `SessionMemory`，上层通过 `TokenPersistenceMode` 与 UI 明确告知用户，不在静默失败时降级为明文落盘。具体模块边界和资源释放时点见[模块边界](../architecture/module-boundaries.md)。

**按职责拆分小型 Domain 端口。** 在 Explorer 中，仓库与详情拉取归 `ExplorerRepository`，敏感凭据读写与会话修订控制归 `ExplorerTokenStore`，最近搜索词读写归 `ExplorerSearchHistoryStore`，避免把存储键名或序列化格式泄漏进 `ViewModel`，也防止单一仓储接口不断膨胀。[Domain 端口定义](../../products/explorer/domain/src/commonMain/kotlin/io/github/jiangwz/krossforge/explorer/domain/ExplorerRepository.kt)

### 第二产品的装配示例

以需求中的 Terminal 为例，假设首个用例是“查看设备连接状态”。这是 V1.0 的设计示例，业务选择待实际产品需求确定。

1. 产品定义“已连接、断连、状态未知”的业务含义及读取契约，页面展示状态和观测时间。共享层只接收观测结果，厂商回调类型留在设备适配器内。
2. Android 宿主提供访问设备所需的服务或上下文，产品在对应 source set 装配适配器。若订阅只服务于当前页，退出时解除注册。若业务要求后台持续采集，则由宿主服务拥有订阅，页面只观察服务发布的状态。
3. 独立的产品入口直接复用 Design System、`AppLogger`、`AppPreferences` 与独立 `service` 作用域的 `SecureStorage`。无设备能力的目标可省略该入口，开发预览可显式注入替身。用替身覆盖断连、重连和页面销毁后的迟到回调，再在目标设备检查实际注册、解除和页面交互。

V1.0 的复用证据是第二种业务能够独立构建并运行，替换适配器时领域规则仍可原样测试。在这个例子中，应能从 Terminal 的构建图直接找到所用的 Foundation 模块，同时验证它可以脱离 Showcase 启动。具体哪些类型成为稳定公共 API，由这些真实调用点决定。

## 分别维护三种兼容性

### 领域语义与外部格式的所有者

- **产品 Domain** 定义模型、状态与错误的业务含义（例如 `ExplorerIssue`、`TokenPersistenceMode`），更改语义时同步评审依赖它的 Presentation 与 Data。
- **Data 的 Wire 编解码器**维护与外部服务交换的 JSON 映射及宽松容错策略（如 `GitHubWireModels` 忽略上游新增字段、不以缺值伪造成功）。
- **本地存储层**维护 `ExplorerDatabase.sq` 表结构与 `AppPreferences` 中持久化的枚举/JSON 键。后续扩展字段或更改表结构时，应通过显式 SQLite migration 或解码容错迁移旧数据，不得让应用升级后静默丢数或崩溃。

### 各边界的验收

| 边界 | 当前基线 | 后续变更怎样验收 |
|---|---|---|
| Kotlin / 宿主 API | Foundation Core/Presentation 与 Explorer Domain/Data 开启 `explicitApi()`，iOS 通过 Showcase 静态 Framework 进入共享页面 | 改签名前核查直接调用方及经 `api` 获得类型的调用方，内部实现保持 `internal`；改 iOS 入口需链接 Framework 并编译 Swift 宿主；进入 V1.0 前补齐二进制兼容检查 |
| REST API / Wire 解码 | `GitHubApiClient` 使用非宽松已知字段忽略模式解码并保留 `ETag` 与限流头，缺失字段或子端点失败按 `partialIssue` 降级 | 新增/修改 DTO 字段时用样本与异常 JSON 核对向后兼容、字节上限与取消传播 |
| 本地持久化 / `SecureStorage` | 非 Web SQLDelight 按 `ExplorerDatabase.sq` 建表；Android `SecureStorage` 以 `(service, account)` 的 SHA-256 摘要命名密文与密钥别名 | 变更表结构时补充旧库迁移与失败回滚验证；变更安全存储格式时核对多 `service` 隔离与跨冷启动读写 |

实现依据见[根装配入口](../../products/showcase/src/commonMain/kotlin/io/github/jiangwz/krossforge/showcase/ShowcaseApp.kt)、[Wire 模型](../../products/explorer/data/src/commonMain/kotlin/io/github/jiangwz/krossforge/explorer/data/GitHubWireModels.kt)、[偏好历史存储](../../products/explorer/data/src/commonMain/kotlin/io/github/jiangwz/krossforge/explorer/data/PreferencesSearchHistoryStore.kt)和[数据库模式](../../products/explorer/data/src/commonMain/sqldelight/io/github/jiangwz/krossforge/explorer/data/db/ExplorerDatabase.sq)。

## 取舍与复核

不同业务或不同生命周期职责应保留独立小端口（如 `ExplorerRepository`、`ExplorerTokenStore`、`ExplorerSearchHistoryStore`），避免用单一超级仓储或全局容器绑死后续扩展；等到出现第二个真实消费者时，再提取真正的共用 Foundation 能力。

领域规则用纯测试覆盖边界与去重规则；容器生命周期测试在 `ViewModelStore` 清空时验证 `KoinApplication` 关闭与宿主旋转保留；网络、缓存与安全存储分别以 `MockEngine`、内存/SQLite 驱动与隔离测试验证。执行入口和最新证据分别见[构建与测试](../guides/build-and-test.md)及[V0.3 验证记录](../platform-support/v0.3-validation.md)。
