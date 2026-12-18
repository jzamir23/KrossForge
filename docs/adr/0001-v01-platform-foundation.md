# ADR 0001：V0.1 最小跨平台基础工程

- 状态：接受（架构与配置决策；不代表构建验收通过）
- 日期：2026-11-16
- 范围：V0.1

> 下文的五模块与项目版本号对应 V0.1 初始化阶段。其后采用的共享日志见 [ADR 0003](0003-unified-app-logging.md)，当前十模块客户端全栈与 GitHub Explorer 架构见 [ADR 0011](0011-github-explorer-and-client-architecture.md)。

## 背景

[原始需求](../architecture/requirements-v1.0.md) 要求长期可扩展的六端基础架构，同时明确禁止空模块与无效抽象。OmniFrame 输入提供了较完整的企业级模板，但其 JDK、脱糖、Xcode、安全存储和模块通信等硬性结论不能照搬，详见 [评审](../architecture/omniframe-review.md)。

当前首要任务是建立真实宿主、共享 UI 和最小 Design System，而非一次实现 Domain、Data、网络、数据库、DI、导航和完整 MVI。

## 决策

### 1. 初始化时只建立五个实际 Gradle 模块

共享日志出现真实调用方后扩至六个有效模块，见 [ADR 0003](0003-unified-app-logging.md)。

- `:apps:androidApp`：原 Android app 移动并换包后的入口。
- `:apps:desktopApp`：面向 macOS、Windows、Linux 的单个 JVM 入口。
- `:apps:webApp`：wasmJs 浏览器入口。
- `:products:showcase`：四类 target 的共享 UI 与 iOS framework。
- `:foundation:presentation:designsystem`：四类 target 的主题 tokens 与窗口分类，开启 `explicitApi()`。

另有原生 SwiftUI 宿主 `apps/iosApp/KrossForge.xcodeproj`，通过 `ComposeUIViewController` 使用 `KrossForgeShared` 静态 framework。配置 arm64 设备、Apple Silicon 模拟器及 iOS 15.0，不承诺 Intel 模拟器支持。

### 2. 采用已核对的兼容工具链组合

| 配置 | 决策 |
|---|---|
| Kotlin | 2.4.21 |
| Compose Multiplatform | 1.12.2 |
| AGP | 9.3.1，替代超出 Kotlin 官方兼容范围的原 9.5.1 |
| Gradle Wrapper | 9.5.0，替代原 9.6；保留发行包校验和 |
| JDK | daemon/toolchain 21；使用本地已安装 JDK，不启用 Foojay 自动下载 |
| JVM bytecode | 17，与 JDK 运行时分离 |
| Material3 | 稳定 1.9.0，不采用 CMP 默认的 1.12.0-alpha03 |
| Android | compile/target 37、min 24、Activity Compose 1.13.0 |

依赖/插件版本与共享参数使用 Version Catalog。Wrapper、daemon JVM 选择及 Xcode 原生参数保留其原生配置位置，不为形式上的“全都在 catalog”而重复硬编码。JDK 21 是项目选择，不是 Android 全行业最低要求；minSdk 24 也不消除按实际 API 评估脱糖的必要性。

Node/Yarn/Binaryen 下载由 Kotlin 插件管理；settings 使用 `PREFER_SETTINGS` 和按模块限定的 Ivy 仓库，兼容插件临时添加仓库的实现，同时以中央配置为准。Wasm 库的 browser test 需要 webpack 打包 Skiko，故共享 target 也声明 executable binaries；正式 Web 入口仍单独归属宿主。

macOS `jpackage` 拒绝以 0 开头的 app-version，因此单独配置 `macosPackage=1.0.0`。它是打包兼容映射，不改变项目 `0.1.0` 版本，不表示 V1.0 已完成。Android minSdk 24 对应的 adaptive icon 必须带 `-v26` 资源限定。测试依赖显式采用 Espresso 3.7.0，避免 Compose 传递引入 3.5.0 后在 API 37 调用已移除的 InputManager 反射接口。

### 3. 保持轻量状态与单向边界

Showcase 用不可变 `ShowcaseState`、回调及 `rememberSaveable` 展示主题和计数；没有完整 MVI，不构造包装计数器的 UseCase。Design System 提供 System/Light/Dark 所需主题基础、语义 tokens 及 600/840 dp 分类；主题选择状态仍属于产品。

2026-11-17 按用户确认补充尺寸策略：布局使用相对空间与集中 Token，不取消 dp/sp，也不按设计稿缩放整页。水平边距为内容宽度 4% 并限制在 16–32 dp，最大内容宽度 1200 dp，列宽由 `weight` 等分；Compact 或扣除边距/间距后无法满足最小可读面板宽度时单列。最小面板宽度为 `280 dp × max(fontScale, 1)`，不重复缩放 Text；字体始终使用 Typography/sp。`ShowcaseLayout` 的纯布局决策属于产品 Presentation，不引入 Domain/UseCase。设备/浏览器缩放仍需分别验证，不将单元测试等同于原生大字体验收。

产品依赖 Foundation，Foundation 不依赖产品。未来领域实体、规则、Repository 端口定义在实际领域；Data 实现依赖领域契约，不反转为 Domain 依赖 Data。禁止 Feature 实现直接耦合，允许契约与组合根通信，拒绝万能全局事件总线。

### 4. 明确延后与待决项

- V0.2 由真实业务驱动 Domain/Data、网络、持久化、DI 和状态抽象，逐平台验证候选库。
- Navigation 与 Decompose 在下一阶段通过独立 ADR 选择默认方案；本 ADR 不锁定任一框架。
- 一次性事件机制按生命周期、丢失/重复和确认语义设计，不统一指定 Channel。
- Convention Plugins 留到 V0.3 按实际重复提取，不创建空 build-logic。
- 初始决策延后资源/i18n、安全存储、TV/车载焦点和 Swift 业务互操作。后续已按用户要求引入 Compose Resources，并扩展为中、英、日文；其局部资源选择与平台副作用边界由 [ADR 0002](0002-scoped-localization-and-host-effects.md) 补充并取代初始多语言实现。安全存储及 SKIE 等仍未引入。

### 5. 命名与来源保持诚实

保留用户指定的基础 namespace `io.github.jiangwz.krossforge`。Android namespace `.android` 与 Application ID `.showcase` 独立。不得把 namespace 描述为账号/域名归属。初始化阶段 Git 尚无提交或远端；后续实际仓库地址、分支与访问状态以 README 和 Git 记录为准，不据 namespace 杜撰仓库 URL，不擅自确定许可证。

## 备选方案与取舍

- **直接搭建全部目标模块及框架**：否决。会引入无真实调用方的端口、状态模板和构建逻辑，增加验证成本。
- **各端复制 UI**：不采用为默认。当前基础页面适合共享；未来仍允许因平台交互而分化 UI。
- **把全部逻辑放进 Foundation**：否决。通用能力与产品展示必须分离，领域不能沦为通用模型仓库。
- **跟随 Compose 默认 Material3 alpha**：不采用。当前无必须使用预览 API 的需求，显式采用稳定线。

代价是未来能力需要逐项补充 ADR、适配和测试，而不是开箱即有企业框架；收益是当前依赖和行为可以被实际理解、验证并持续演进。

## 验证与后续

本 ADR 记录配置决策，不作为构建通过证据。后续 iOS Framework、Swift 宿主和模拟器运行结果见 [V0.1 验证记录](../platform-support/v0.1-validation.md#12-本机-ios-工具链准备与验证)；Windows/Linux 仍需在对应 OS 补验。

操作步骤见 [构建与测试](../guides/build-and-test.md)。从目标模块检查开始，不要求在补齐完整 Xcode 前先通过全平台 `check`。

## 官方依据

- [Kotlin Multiplatform compatibility guide](https://www.jetbrains.com/help/kotlin-multiplatform-dev/multiplatform-compatibility-guide.html)
- [Compose compatibility and versioning](https://www.jetbrains.com/help/kotlin-multiplatform-dev/compose-compatibility-and-versioning.html)
- [Android KMP library plugin](https://developer.android.com/kotlin/multiplatform/plugin)
- [AGP 9.3 release notes](https://developer.android.com/build/releases/agp-9-3-0-release-notes)
- [Compose Multiplatform 1.12.2 release](https://github.com/JetBrains/compose-multiplatform/releases/tag/v1.12.2)
