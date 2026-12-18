# ADR 0003：统一日志与启动首帧

- 状态：接受
- 日期：2026-11-18
- 范围：V0.1，补充 [ADR 0001](0001-v01-platform-foundation.md) 与 [ADR 0002](0002-scoped-localization-and-host-effects.md)

## 决策

原始需求允许「Kermit 或可替换的日志接口」。现在共享 UI 和 Web 资源加载已有实际调用方，增加 `:foundation:core:logging`，但不引入 DI、文件持久化或日志上传。

- Kotlin 调用方仅依赖项目 `AppLogger`，用 `debug` / `info` / `warn` / `error` 和稳定 tag，消息用 lambda 延迟构造。宿主组合根用 `createPlatformAppLogger()` 创建实例，可用 `AppLogger` 测试替身；不依赖 Kermit 全局 Logger 或把后端类型传给产品。`products:showcase` 的公开 `ShowcaseStartup` 构造器使用 `AppLogger`，因此以 `api` 暴露日志模块；日志模块以 `implementation` 隔离 Kermit。
- 固定 Kermit **2.2.0**。Maven Central 的 [Kermit](https://repo.maven.apache.org/maven2/co/touchlab/kermit/2.2.0/kermit-2.2.0.module) 与 [Kermit Core](https://repo.maven.apache.org/maven2/co/touchlab/kermit-core/2.2.0/kermit-core-2.2.0.module) 元数据均有 Android、JVM、`iosArm64`、`iosSimulatorArm64` 与浏览器 `wasmJs` 变体；不是以 Kotlin/JS 或 Wasm/WASI 代替。Core 使用 Kotlin 2.3.21 标准库，本工程工具链不变，实际兼容以构建及运行验证为准。
- Android 输出到 Logcat，Desktop 输出到标准流，浏览器输出到 Console。iOS 使用 Kermit `OSLogWriter`，以固定格式 C 桥接传递已经格式化的消息，避免 Kotlin/Native `NSLog` 可变参数在 arm64 模拟器上引起的 `_NSLogv` / `EXC_BAD_ACCESS`。iOS subsystem 为 `io.github.jiangwz.krossforge`，category 为 `Kotlin`；显式公开诊断文案使 Info 可读。
- 当前 Debug/Release 最低级别均为 `Info`，保留启动日志；需要调试时由组合根把阈值改为 `Debug`，不修改全局配置。Kermit 在低于阈值时不求值消息；OS/调试器仍可能有自己的日志过滤与保存规则。禁止记录 Token、密码、用户输入、完整 URL 查询参数或任何个人敏感信息；不要直接转储异常正文或对象。Web 的可重试文案错误仅记录语言和异常类型。日志不做业务状态或审计凭证。

## 启动语义

1. `ShowcaseApp` 正文在非零尺寸上首次执行 Compose 绘制后发信号；通过 `LaunchedEffect` 执行宿主回调和日志，不在组合、布局或 draw 中直接往平台写日志。不保证 GPU 已呈现，也不保证外部字体、图片等异步资源都已下载。
2. `ShowcaseStartup` 由宿主持有，Android/iOS 每个进程一次，Desktop 每次 JVM 应用运行一次，Web 每次页面加载一次。Android Activity 重建、系统栏/窗口变化、主题/语言切换与 Compose 重组不重复；全新进程即使恢复旧 UI 也能重新报告。不保存日志标记到 `rememberSaveable` 或磁盘。
3. Web 仍须先有成功预读的正文文案，并由 `bootstrap.js` 确认已从 Loading 转换到 Ready。首次文案失败、致命 JS/Wasm 失败或迟到的 Ready 都不能打印成功；文案原地重试成功后可以正常完成启动。JS 负责 Kotlin/Wasm 入口前的失败兜底，不调用尚不可用的 Kotlin logger，也不再记录成功日志。

## 取舍与验证

没有让各宿主自己拼接消息，也不直接依赖 Kermit API 写产品日志。相比手写所有端的日志输出，复用 Kermit 的平台 writer 和过滤逻辑，保留将来只换后端、不改共享调用点的能力。只在 iOS 单独选用 writer 以提供安全且可筛选的消息输出；其他目标复用默认 writer。

具体构建、单元测试及平台运行观察见 [V0.1 验证记录](../platform-support/v0.1-validation.md)。
