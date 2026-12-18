# KrossForge — 项目开发需求与架构设计 V1.0

> 本文档保留历史需求，供了解项目背景。全文不在项目的 Apache-2.0 源码授权范围内，详见[许可与贡献](../../README.md#许可与贡献)。

## 1. 项目基本信息

| 项目属性 | 内容 |
|---|---|
| 项目名称 | KrossForge |
| 英文定位 | Kotlin Multiplatform Application Foundation |
| 项目性质 | 开源、模块化、可复用的 Kotlin 跨平台应用架构底座 |
| 推荐基础包名 | `io.github.jiangwz.krossforge` |
| 开发语言 | Kotlin |
| 核心框架 | Kotlin Multiplatform + Compose Multiplatform |
| 架构模式 | Clean Architecture + Hexagonal Architecture + MVI/UDF |
| 工程模式 | Modular Monolith + Gradle Convention Plugins |
| 首个版本 | V0.1.0 |
| 最终目标 | 可长期维护和扩展的跨平台技术基础工程 |

注：基础包名中的 `jiangwz` 暂作为 GitHub 用户名，初始化前须确认实际 GitHub 用户名。各产品的 Application ID 与框架 Namespace 应独立管理。

## 2. 项目目标

建立一个有技术深度、工程规范完善、可长期维护的 Kotlin Multiplatform 项目。

本项目不是开发一款固定业务 App，而是打造一套通用的跨平台应用架构。

未来可以基于该项目扩展：

- Commerce：电商类应用
- Finance：金融与交易类应用
- Terminal：终端设备、Android TV、车载 Launcher
- Enterprise：企业管理类应用
- Desktop：专业桌面客户端
- 其他需要跨平台的应用

### 核心原则

1. Foundation 不依赖任何具体业务。
2. 业务模块依赖 Foundation，而不是反向依赖。
3. 尽可能共享 Kotlin 业务逻辑和 UI。
4. 平台特有能力通过接口和适配器实现。
5. 保持模块低耦合、可测试、可替换。
6. 避免过度封装和不必要的抽象。
7. 优先保证工程可以构建、运行和测试。
8. 使用成熟稳定的依赖版本，兼顾前沿技术。
9. 所有核心架构决策必须形成文档。
10. 支持 AI Coding Agent 持续参与维护。

## 3. 目标平台

必须考虑以下六个平台：

| 平台 | 目标实现 |
|---|---|
| Android | Kotlin + Compose Multiplatform |
| iOS | Kotlin Multiplatform + Compose Multiplatform |
| macOS | Compose Desktop |
| Windows | Compose Desktop |
| Linux | Compose Desktop |
| Web | Compose Multiplatform Web / Kotlin/Wasm |

### 平台设计要求

- Android、iOS、Desktop 优先实现共享 UI。
- 桌面端适配窗口大小、鼠标、键盘及响应式布局。
- 移动端适配触摸、导航及生命周期。
- Web 优先验证 Compose Web/Wasm 技术方案。
- Web 实现应保持可替换性，未来可以扩展 React/Next.js。
- 不强制所有平台共享完全相同的 UI。
- 通过 `expect/actual` 或接口适配平台差异。
- Android/iOS/桌面/Web 的平台支持与构建验证要分别记录。

## 4. 核心技术栈

| 分类 | 推荐技术 |
|---|---|
| 编程语言 | Kotlin |
| 跨平台 | Kotlin Multiplatform |
| UI | Compose Multiplatform |
| 架构 | Clean Architecture |
| 端口适配 | Hexagonal Architecture |
| UI 状态管理 | MVI + UDF |
| 异步编程 | Kotlin Coroutines |
| 响应式数据流 | Flow / StateFlow |
| 依赖注入 | Koin |
| HTTP 网络 | Ktor Client |
| 序列化 | Kotlinx Serialization |
| 数据库 | SQLDelight |
| 图片加载 | Coil 3 |
| 日志 | Kermit 或可替换的日志接口 |
| 导航 | Compose Navigation |
| 构建工具 | Gradle Kotlin DSL |
| 依赖管理 | Version Catalog |
| 构建规范 | Convention Plugins |
| 测试 | kotlin.test + 平台集成测试 |
| 代码质量 | Detekt / ktlint |
| CI/CD | GitHub Actions |
| 架构文档 | Markdown + ADR |
| AI Agent 规范 | AGENTS.md + Skills |

### 依赖版本要求

- 初始化时核对官方稳定版本与兼容关系。
- 优先使用兼容的 Kotlin、Compose、Gradle、AGP、KSP 组合。
- 不随意引入 Alpha、Beta 或 RC 版本。
- 如果某目标平台必须使用预览技术，需要单独说明。
- 不使用已经弃用的 API 或不受维护的库。
- 所有版本统一维护在 `libs.versions.toml` 中。

## 5. 核心架构设计

采用以下分层：

```text
Application Layer
        ↓
Presentation Layer
        ↓
Domain Layer
        ↓
Repository Interfaces
        ↑
Data / Infrastructure Adapters
        ↓
Platform Services / Backend
```

这是逻辑分层示意，不表示所有源码模块都必须按这条单向链路直接依赖。实际 Gradle 依赖应由接口、模块边界和组合根决定。

### 5.1 Application Layer

负责：

- 各平台应用入口
- 应用初始化
- 依赖注入装配
- 顶层导航
- 平台生命周期集成
- 全局错误处理

### 5.2 Presentation Layer

采用 MVI/UDF 思想，主要包含：

- UiState
- UiIntent / UiAction
- UiEffect
- ViewModel
- Screen
- Reusable Components
- Navigation

核心数据流：

```text
User Action
    ↓
Intent
    ↓
ViewModel / Reducer
    ↓
UseCase
    ↓
Repository
    ↓
StateFlow
    ↓
Compose UI
```

要求：

- UI 状态使用不可变数据模型。
- 使用 StateFlow 暴露持续状态。
- 一次性事件使用合适的 Effect 机制。
- 避免重复状态源和无意义的重组。
- 简单页面允许使用轻量 ViewModel，无需强制完整 MVI 模板。

### 5.3 Domain Layer

负责：

- Domain Model
- UseCase
- Business Rules
- Repository Contracts
- 业务错误定义

要求：

- 不依赖 Compose。
- 不依赖 Ktor、SQLDelight 等实现细节。
- 尽量不依赖具体平台 API。
- 核心业务逻辑可以独立测试。

### 5.4 Data Layer

负责：

- Repository Implementation
- Remote DataSource
- Local DataSource
- 数据转换
- 缓存策略
- 数据同步

要求：

- Repository 接口与实现分离。
- 网络、数据库和缓存采用明确的边界。
- 使用统一错误处理策略。
- 明确协程取消、重试与超时行为。

### 5.5 Platform Adapter Layer

处理平台特有能力：

- 文件访问
- 安全存储
- 权限管理
- 设备信息
- 通知
- 生物识别
- 系统服务
- 硬件接口

例如：

```text
SecureStorage (Contract)
        │
        ├── Android Keystore Adapter
        ├── iOS Keychain Adapter
        ├── macOS Adapter
        ├── Windows Adapter
        ├── Linux Adapter
        └── Web Adapter
```

不同平台可以有不同的安全保证，不允许假设所有适配器具有相同的安全级别。

## 6. 项目模块与目录设计

目标结构：

```text
KrossForge/
│
├── apps/
│   ├── androidApp/
│   ├── iosApp/
│   ├── desktopApp/
│   └── webApp/
│
├── foundation/
│   ├── core/
│   │   ├── common/
│   │   ├── coroutine/
│   │   ├── logging/
│   │   └── platform/
│   │
│   ├── data/
│   │   ├── network/
│   │   ├── persistence/
│   │   ├── preferences/
│   │   └── sync/
│   │
│   ├── presentation/
│   │   ├── state/
│   │   ├── navigation/
│   │   ├── designsystem/
│   │   └── adaptive/
│   │
│   └── capabilities/
│       ├── auth/
│       ├── security/
│       ├── permissions/
│       ├── files/
│       └── notifications/
│
├── products/
│   ├── showcase/
│   ├── commerce/
│   ├── finance/
│   └── terminal/
│
├── tooling/
│   ├── build-logic/
│   ├── quality/
│   └── scripts/
│
├── docs/
│   ├── architecture/
│   ├── adr/
│   ├── platform-support/
│   └── guides/
│
├── .agents/
│   └── skills/
│
├── AGENTS.md
├── gradle/
│   └── libs.versions.toml
├── settings.gradle.kts
└── build.gradle.kts
```

注意：这是长期目标结构。首个版本只创建实际使用的模块，不允许为了目录完整而生成空模块或无效抽象。

## 7. 包名规范

基础包名：

`io.github.jiangwz.krossforge`

各模块采用对应的子包：

```text
io.github.jiangwz.krossforge.core
io.github.jiangwz.krossforge.core.network
io.github.jiangwz.krossforge.core.logging
io.github.jiangwz.krossforge.presentation.state
io.github.jiangwz.krossforge.presentation.designsystem
io.github.jiangwz.krossforge.capabilities.security
io.github.jiangwz.krossforge.showcase
```

要求：

- Namespace 与 Application ID 分开管理。
- 未来 Commerce、Finance、Terminal 可以采用独立的 Application ID。
- 不将固定业务名称写入通用 Foundation 包名。
- 公共 API 应保持清晰、简洁、稳定。

## 8. Showcase 示例工程

首个示例产品是：

**KrossForge Showcase**

它不是电商或金融 App，而是用于演示和检验基础架构的技术应用。

计划提供：

- Design System 展示
- 自适应布局
- MVI 状态流
- 网络请求与错误处理
- Repository 数据流
- 本地数据缓存
- 页面导航
- 平台信息展示
- 生命周期与状态恢复
- 跨平台文件/系统能力示例

Showcase 需要真实调用 Foundation 的模块，不应大量使用没有实际意义的占位代码。

## 9. 扩展性设计

未来各产品使用相同基础架构：

```text
KrossForge Foundation
        │
        ├── Commerce Application
        │
        ├── Finance Application
        │
        ├── Terminal Application
        │
        └── Other Applications
```

各产品应拥有独立的业务模块、依赖组合和平台配置。

Foundation 提供通用工程能力，不直接包含购物车、订单、资产交易、车机 Launcher 等业务规则。

优先采用静态模块组合；暂不开发复杂动态插件系统。

## 10. 开发阶段

### V0.1 — 跨平台基础工程

目标：

- 初始化 Git/Gradle 项目。
- 建立兼容版本管理。
- 配置 Android、iOS、Desktop、Web 入口。
- 实现共享 Compose 页面。
- 实现基础 Design System。
- 实现基本自适应布局。
- 保证目标平台具备对应构建配置。

验收：

- Android Debug 构建成功。
- iOS 在具备 Xcode 环境时能够构建。
- Desktop 在支持的环境中能够启动。
- Web 可构建并在受支持浏览器中运行。
- 平台无法实际验证时明确说明原因，不得标记为已通过。

### V0.2 — 核心架构

目标：

- Clean Architecture 基础分层。
- MVI/UDF 状态抽象。
- Koin 依赖注入。
- Ktor 网络模块。
- Repository 示例。
- 数据持久化。
- 统一异常处理。
- 核心单元测试。

验收：

- Showcase 有完整的数据请求与状态更新流程。
- 业务逻辑可独立测试。
- 核心模块不依赖具体 UI 实现。
- 不产生循环模块依赖。

### V0.3 — 工程化

目标：

- Gradle Convention Plugins。
- Detekt / ktlint。
- CI/CD。
- 跨平台测试矩阵。
- 安全存储接口。
- 架构约束检查。
- 平台兼容性文档。
- 开发者文档。

### V1.0 — 可复用架构底座

目标：

- 完善 Showcase。
- 验证至少两种不同业务场景的装配能力。
- 提供模块接入指南。
- 提供架构决策文档。
- 提供 CI 构建与测试报告。
- 固化稳定公共接口。

## 11. 开发质量要求

### 代码

- 优先使用惯用 Kotlin。
- 使用结构化并发。
- 避免 GlobalScope。
- 正确处理取消、异常和线程调度。
- 避免不必要的 `!!`、类型强转和可变共享状态。
- 保持 API 和模块依赖边界清晰。

### 架构

- 不为了设计模式而设计模式。
- 不引入没有实际价值的 Repository、UseCase 或 Adapter。
- 不把 UI、Domain、Data 混杂到单一大型模块中。
- 不引入业务无关的复杂基础设施。
- 重大架构变更必须记录 ADR。

### 性能

- 避免主线程阻塞。
- 控制 Compose 重组和不必要的分配。
- 合理处理桌面与移动端生命周期差异。
- 关注启动时间、内存使用和数据库性能。
- Web 端单独评估加载性能与兼容性。

### 安全

- 日志不输出 Token、密码及个人敏感信息。
- 凭据存储使用平台安全机制。
- 不把密钥硬编码进源码。
- 金融场景后续单独扩展审计、风控、强认证和交易安全能力。

## 12. AI Coding Agent 协作规范

在项目根目录维护：

```text
AGENTS.md
docs/architecture/overview.md
docs/architecture/module-boundaries.md
docs/adr/
docs/guides/build-and-test.md
docs/guides/agent-handoff.md
```

Agent 开发要求：

1. 修改前阅读 `AGENTS.md` 和相关架构文档。
2. 先检查项目结构，再做修改。
3. 优先修改最小必要范围。
4. 不自行替换已经确定的核心技术路线。
5. 不擅自引入重型框架。
6. 修改 Gradle 配置后执行相关构建验证。
7. 不删除已有功能来绕过构建问题。
8. 保留必要的测试和文档。
9. 不宣称未经验证的构建或测试已经通过。
10. 完成阶段性任务后更新开发交接记录。

## 13. 当前开发指令

请基于以上规范，开始构建 **KrossForge V0.1**。

具体要求：

1. 首先检查当前工作目录、现有文件、Git 状态及本机开发环境。
2. 如果项目尚未初始化，创建 Kotlin Multiplatform 多模块工程。
3. 优先核对最新稳定的 Kotlin、Compose Multiplatform、Gradle、AGP 版本兼容组合。
4. 创建实际需要的 App 入口及最小 Foundation 模块。
5. 实现一套可共享的 Compose UI 和自适应示例页面。
6. 建立统一 Version Catalog 和基础构建规范。
7. 添加 README、AGENTS.md、架构说明和构建指南。
8. 在本机环境允许的情况下进行构建、测试和启动验证。
9. 给出各目标平台的实际验证结果。
10. 记录未完成事项和下一阶段开发计划。

### 执行原则

- 优先保证 V0.1 工程可运行，不要一次性实现所有 Foundation 模块。
- 允许为了平台兼容性调整实现细节，但必须说明原因。
- 遇到技术选型不确定时，优先查阅官方文档。
- 不使用未经验证的依赖版本。
- 每完成一个阶段，说明修改内容、验证结果及已知问题。
- 后续所有开发必须基于同一套项目架构持续演进。

**最终目标：将 KrossForge 建设为一个真正可以长期演进、跨六个平台、适用于多种产品类型的 Kotlin Multiplatform 应用基础工程，而不只是一个简单的 Compose Demo。**

> 本快照保留 KrossForge 项目需求部分。附带的外部参考规范未收录，相关设计取舍见[架构评审](omniframe-review.md)。
