# 构建与测试

## 使用前提与结果边界

所有命令从项目根目录执行；使用仓库 Wrapper，不依赖全局 Gradle。Windows 使用 `gradlew.bat` 替代 `./gradlew`，并按 shell 设置环境变量。

本指南列出 V1.0.0 的操作命令。执行结果和待验项见 [V1.0 验收记录](../platform-support/v1.0-validation.md)。既有构建和测试结果见 [V0.3 验证记录](../platform-support/v0.3-validation.md)，初始化记录见 [V0.1 验证记录](../platform-support/v0.1-validation.md)。依赖和 Gradle/Node/Kotlin Native 工具下载可能需要网络和磁盘空间。

## 1. 准备环境

| 用途 | 要求 |
|---|---|
| Gradle daemon / JVM toolchain | 已安装并可发现的 JDK 21；不使用 Foojay 自动下载 |
| JVM 输出 | bytecode 17，不等于可以用 JDK 17 运行本工程构建 |
| Android | Android SDK Platform 37；设备/模拟器 API ≥24，用于 instrumentation test |
| Desktop | 当前 OS 的图形会话与打包工具；本机 OS 验证本机产物 |
| Web | 支持 WasmGC 的浏览器；共享浏览器测试用 Chrome Headless |
| iOS | macOS + 与 Kotlin/CMP 兼容的完整 Xcode、iOS SDK；当前 Apple Silicon 模拟器与 arm64 设备，最低 iOS 15.0 |

依赖基线为 Kotlin 2.4.21、Compose Multiplatform 1.12.2、AGP 9.3.1、Gradle 9.5.0、Material3 1.9.0、Activity Compose 1.13.0。静态检查工具为 ktlint 1.8.0 与 Detekt 2.0.0-alpha.7，以 CLI fat jar 运行，首次使用需要下载（见第 9 节）。依赖/插件版本见 `gradle/libs.versions.toml`，`build-logic` 与主构建共用这份目录；Wrapper 和 daemon 的版本选择在各自 properties 中，Apple 原生设置在 Xcode 工程中。不要将本机 JDK/SDK 绝对路径提交到可分发配置。

macOS / Linux 的 shell 示例（先将占位路径替换为实际安装路径）：

```sh
export JAVA_HOME="/path/to/installed/jdk-21"
java -version
./gradlew --version
```

`JAVA_HOME`、Android Studio 的 Gradle JDK 与 daemon JVM criteria 可能不同。`gradle/gradle-daemon-jvm.properties` 选择 daemon 21，模块 `jvmToolchain` 也选择 21；应检查 `--version` 实际输出，而不是仅看 shell 的 `java -version`。IDE 同样选择可用的 JDK 21。不将 Android Studio JBR 的存在视为版本匹配。


Android SDK 本机路径通过 IDE、环境或未提交的 `local.properties` 配置。Xcode 首次启动、许可和组件安装由开发者完成；完整 Xcode 不只是签名工具，还提供 Apple SDK、编译链接和模拟器环境。

## 2. Android

```sh
./gradlew :apps:androidApp:assembleDebug :apps:androidApp:assembleDebugAndroidTest \
  :apps:terminalAndroidApp:assembleDebug :apps:terminalAndroidApp:assembleDebugAndroidTest \
  :apps:workbenchAndroidApp:assembleDebug :apps:workbenchAndroidApp:assembleDebugAndroidTest
./gradlew :apps:androidApp:connectedDebugAndroidTest :apps:terminalAndroidApp:connectedDebugAndroidTest \
  :apps:workbenchAndroidApp:connectedDebugAndroidTest
```

第二条需要连接可用设备或启动模拟器；可先用 `adb devices` 检查。Showcase、Terminal 和 Workbench 的安装 ID 分别为 `io.github.jiangwz.krossforge.showcase`、`io.github.jiangwz.krossforge.terminal` 和 `io.github.jiangwz.krossforge.workbench`，与各自的 Android namespace 区分。仅构建测试 APK 不代表仪器测试已运行。

`ShowcaseTest` 与 `AndroidSecureStorageTest` 分别覆盖中、英、日文切换、计数/重置、Activity recreation（含跨重建容器与平台资源存活）、有效主题与系统栏、配置监听使用最新主题、不改进程 Locale、动态 `LocalConfiguration` 语言更新和语言切换后保持滚动，以及 Explorer 列表筛选/收藏/导航详情、搜索历史下拉、下拉刷新、Token 弹窗草稿校验、系统返回、横屏/窄屏软键盘适配、多 `service` AndroidKeyStore 隔离与首帧日志去重。配置测试使用局部 Configuration 拷贝与受控伪仓库，不修改设备系统设置；滚动测试使用受控窄短窗口。Activity recreation 不等于进程死亡或所有平台状态恢复验证。

## 3. 共享逻辑测试

优先运行不需要 Apple SDK 或浏览器的 JVM 测试（涵盖全部 14 个共享模块）：

```sh
./gradlew jvmTest :products:terminal:data:verifyCommonMainTerminalDatabaseMigration :products:workbench:data:verifyCommonMainWorkbenchDatabaseMigration
```

回归覆盖日志级别与过滤、`AppPreferences` 命名空间隔离、`SecureStorage`（内存与 JNA 绑定布局）、AppFrame 文案与首帧上报、Design System 窗口断点、Terminal 巡检与凭据隔离、Workbench 单次 Ktor 请求、响应解析与诊断计时、Explorer 领域规则/分页、Ktor `MockEngine`、SQLDelight 真实 SQLite 持久化、`ViewModel` 状态流及 Showcase 多语言/启动会话。Workbench Data 使用独立的空库夹具验证 v1 到 v2 的迁移。JVM 进程测试会在隔离临时目录启动 Java 子进程并中止测试进程，使用合成槽位，不访问系统凭据。浏览器测试需要支持 Web Locks 和同源弹窗。Workbench Data 的 JVM 测试用 JDK 自带的 keytool 生成临时回环证书，仅测试客户端信任。Wasm 测试通过 Karma 同源路由核对 Cookie、缓存策略、跳转和断连，不依赖外部模型。测试数量以本次任务报告为准，不能把 `NO-SOURCE` 当作执行成功。

单独验证 Workbench 实测模式的发送与重开流程时，可运行以下命令。子进程在独立用户目录使用临时证书和本地 HTTPS 服务，验证重复发送只产生一次 POST、响应结束前模型已收到首段、重开仓库后仅保留摘要。无需真实凭据或外部模型。

```sh
./gradlew :products:workbench:app:jvmTest --tests '*LoopbackTest' --rerun
```

本地需要确认两个窗口的可见状态时，可在已安装 Chrome 的桌面环境执行以下命令。测试运行器为本次 Chrome 测试进程允许弹窗，使用隔离的测试存储。默认 CI 仍使用 Chrome Headless。

```sh
WORKBENCH_VISIBLE_CHROME=1 ./gradlew :products:workbench:data:wasmJsBrowserTest --rerun
```

共享模块的 Android KMP host test 任务名为 `testAndroidHostTest`；不可把旧 Android library 的任务名直接套用：

```sh
./gradlew testAndroidHostTest
```

升级插件或更改测试配置后，可先检查实际任务列表：

```sh
./gradlew :foundation:presentation:designsystem:tasks --all
./gradlew :products:showcase:tasks --all
```

Host tests 与 `connectedDebugAndroidTest` 是不同层次，不互相替代。不要为执行共享 JVM 测试先要求全平台 `check`。

### Explorer 模块级回归要点

1. **Explorer Domain & Data**（无需真实网络或 PAT）：
   - `GitHubApiClientTest`：核对 `/search/repositories` 与 `/repos/{owner}/{repo}` 映射、限流头解析、`If-None-Match` / `304 Not Modified`、超时与取消传播。
   - `DefaultExplorerRepositoryTest`：核对列表缓存回退、筛选保存、收藏同步、`partialIssue` 局部降级与 `401` 自动清理 Token 且不泄密。
   - `SqlDelightExplorerLocalDataSourceTest` / `BrowserExplorerTest`：分别覆盖非 Web SQLite 表迁移读写与 Web `AppPreferences` JSON 缓存 / `InMemorySecureStorage`。
2. **设备端安全存储**：逐目标核对 `SecureStorage` 实现（AndroidKeyStore AES-GCM `noBackup`、iOS device-only Keychain、桌面 JVM JNA 5.19.1、Wasm 会话内存），存储不可用时降级会话内存并提示，绝不回退明文或 `AppPreferences`。
3. **Showcase ViewModel**：验证初始缓存先显、后继刷新合并、`loadNextPage()` 并发互斥、收藏联动与 `partialIssue` 展示，详见 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)。

## 4. Desktop（macOS / Windows / Linux）

```sh
./gradlew :apps:desktopApp:compileKotlin :apps:terminalDesktopApp:compileKotlin :apps:workbenchDesktopApp:compileKotlin
./gradlew :apps:desktopApp:run
./gradlew :apps:terminalDesktopApp:run
./gradlew :apps:workbenchDesktopApp:run
./gradlew :apps:desktopApp:packageDistributionForCurrentOS :apps:terminalDesktopApp:packageDistributionForCurrentOS :apps:workbenchDesktopApp:packageDistributionForCurrentOS
```

验证本机运行时，请分别启动 Gradle 的 `run` 和当前系统的分发包。Showcase 进入 Explorer 列表，Terminal 检查目标增删、探测状态与重启后的本地记录。Workbench 回放两个样例并交换 A/B，确认首段相差 100 ms，断流结果无用量时显示“—”。使用合成服务检查本地保存、重启和删除。桌面 ViewModel 使用 Swing 提供的 `Dispatchers.Main`；分发包使用裁剪后的 JRE，还要能初始化 SQLite。已支持联网的产品需验证 HTTPS 查询。有足够多的结果时，滚动或拖拽右侧滑块应能查看后续条目。

`run` 打开窗口，关闭窗口后结束。窗口可拖动验证 Compact/Medium/Expanded 分类、实际单/双列、主题与计数交互。当前默认窗口 1100 × 800 dp，只是初始窗口大小，不锁死内容。建议检查 320/390/600/640/720/840/1100/2560 宽度：600 dp 虽属于 Medium，但面板空间不足时仍单列；超宽窗口内容居中且最大 1200 dp。设备大字体应检查回退、换行、滚动与最小触摸目标，不能只依据字体倍率单元测试判定原生 UI 体验通过。

打包配置提供 DMG、MSI、DEB，但 `packageDistributionForCurrentOS` 仅针对当前 OS，不是跨 OS 打包器。各 OS 按插件要求安装原生打包工具；产物分别在 `apps/desktopApp/build/compose/binaries/`、`apps/terminalDesktopApp/build/compose/binaries/` 和 `apps/workbenchDesktopApp/build/compose/binaries/` 下查找。macOS 打包或运行不能证明 Windows/Linux 通过，签名、公证和安装体验也应另验。macOS `jpackage` 不接受首段为 0 的版本号，因此 `macosPackage` 独立设为 `1.0.0`；项目 SemVer 当前也为 `1.0.0`。核对提交或 SHA256 以区分同名历史安装包。

## 5. Web / Kotlin Wasm

```sh
./gradlew :apps:webApp:wasmJsBrowserDevelopmentRun
./gradlew :apps:terminalWebApp:wasmJsBrowserDevelopmentRun
./gradlew :apps:workbenchWebApp:wasmJsBrowserDevelopmentRun
./gradlew :apps:webApp:wasmJsBrowserDistribution :apps:terminalWebApp:wasmJsBrowserDistribution :apps:workbenchWebApp:wasmJsBrowserDistribution
```

前三条分别启动开发服务器，验证完一套后停止再运行下一套。第四条生成三个可部署的浏览器分发。根据任务输出定位产物，在静态 HTTP 服务中验证，不把直接打开本地文件作为部署验收。检查浏览器 WasmGC 支持、控制台错误、加载、窗口变化及交互；浏览器刷新不承诺恢复本次 UI 状态。

Workbench Web 分发应包含 `fonts/NotoSansSC-Regular.woff2` 和 `fonts/NotoSansSC-OFL.txt`。用空缓存加载页面，只放行同源请求，检查首屏、语言切换和样例回放时的实际画布，确认中日英文字可读、英文界面下的中文样例也正常显示。检查网络记录，三语内置样例不应请求外部字体。另模拟字体 404、截断和超时，核对启动失败提示、原地重试与首次成功日志。用户输入中的生僻字或 Emoji 可能超出字体覆盖范围，需要单独观察缺字和外部字体请求。

下列 14 个共享模块的浏览器测试使用 Karma + Chrome Headless。Kotlin 插件会下载指定版本的 Node、Yarn 与生产优化工具 Binaryen；三个受限 Ivy 下载仓库统一配置在 settings，无需依赖全局 Node。`kotlin-js-store` 下生成的 Yarn 锁文件应版本管理；变更依赖后按插件报告检查差异并使用相应 upgrade-lock 任务，不通过忽略或手改锁文件掩盖不一致。

macOS 常见 Chrome 路径示例：

```sh
export CHROME_BIN="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
./gradlew wasmJsBrowserTest
```

宿主启动状态的 Node 单元测试使用 Node 内置测试库，不新增 npm 依赖；Node 需在 PATH 中可用：

```sh
node --test apps/webApp/src/jsTest/bootstrap.test.cjs apps/terminalWebApp/src/jsTest/bootstrap.test.cjs apps/workbenchWebApp/src/jsTest/bootstrap.test.cjs
```

这些测试不会随 Gradle/Karma 自动执行。真实浏览器还应验证：限制 JS 下载时 Loading 保留；当前语言文案预读与正文首次有效绘制后隐藏，并只记录一次启动成功；中、英、日文切换不改 Navigator，`#app.lang` 跟随实际成功语言；阻断 `.cvr` 时可原地重试、保留旧文案；阻断应用 JS / Wasm 下载时显示失败并能刷新恢复。Compose 必须挂载到独立 `#app`。Workbench Web 在注册内置字体后才加载文案并绘制正文。Ready 仍不保证图片和其他回退字体均已加载。详细人工步骤见 [跨平台人工验收指南](manual-acceptance.md)。

其他 OS 将 `CHROME_BIN` 设置为实际 Chrome 可执行文件路径。共享 Wasm 测试不是 Web 宿主端到端测试，不能替代页面运行验证。检查连续 resize 时，不应只等待分类文字变化：同一分类内尺寸也会变化，且 Compose Web 的语义坐标可能晚于 Canvas 绘制批量更新；应等待实际布局坐标稳定，再检查比例和边界。DPR 验证与系统 fontScale 验证是不同维度。

## 6. iOS

先确保完整 Xcode 已安装且开发者目录指向它：

```sh
xcode-select -p
xcodebuild -version
```

若仍指向 Command Line Tools，由开发者在 Xcode 设置或系统工具中选择正确安装；涉及管理员权限与许可确认时不要由脚本绕过。

共享模块测试与 framework 链接（Apple Silicon 模拟器）：

```sh
./gradlew iosSimulatorArm64Test \
  :foundation:core:logging:checkKotlinAbi :foundation:core:preferences:checkKotlinAbi \
  :foundation:core:security:checkKotlinAbi :foundation:presentation:appframe:checkKotlinAbi \
  :foundation:presentation:designsystem:checkKotlinAbi \
  :products:showcase:linkDebugFrameworkIosSimulatorArm64 \
  :products:terminal:app:linkDebugFrameworkIosSimulatorArm64 \
  :products:workbench:app:linkDebugFrameworkIosSimulatorArm64
```

三个 SwiftUI 宿主需要分别构建。

```sh
xcodebuild -project apps/iosApp/KrossForge.xcodeproj -scheme KrossForge -sdk iphonesimulator -configuration Debug CODE_SIGNING_ALLOWED=NO build
xcodebuild -project apps/terminalIosApp/KrossForgeTerminal.xcodeproj -scheme KrossForgeTerminal -sdk iphonesimulator -configuration Debug CODE_SIGNING_ALLOWED=NO build
xcodebuild -project apps/workbenchIosApp/KrossForgeWorkbench.xcodeproj -scheme KrossForgeWorkbench -sdk iphonesimulator -configuration Debug CODE_SIGNING_ALLOWED=NO build
```

三个宿主分别调用 Showcase、Terminal 和 Workbench 组合根的 `embedAndSignAppleFrameworkForXcode`，链接 `KrossForgeShared`、`KrossForgeTerminalShared` 和 `KrossForgeWorkbenchShared`。不要把该环境驱动任务当作普通独立 framework 命令。确保 Xcode 进程也能找到 JDK 21，GUI 启动不保证继承终端环境。

也可以在 Xcode 打开工程，选择已安装的 Apple Silicon iOS 模拟器并运行。上面的 `build` 命令不自动启动应用，也不运行 UI 测试；当前 scheme 没有配置 XCTest 测试项。`CODE_SIGNING_ALLOWED=NO` 仅用于这里的模拟器构建检查。验证 Keychain 时去掉该参数，使用 Xcode 默认模拟器签名，核对签名标识及界面上的凭据状态。用只接受测试值的本地端点分别验证重启后成功和清除后拒绝，避免将会话内存误判为持久凭据。

[V0.1 历史验证](../platform-support/v0.1-validation.md#12-本机-ios-工具链准备与验证)记录过 ICU 对象按 iOS Simulator 18.5 构建、宿主部署目标为 15.0 的链接警告。保留 iOS 15.0 部署目标不等于已验证低版本兼容，真机交互与设备凭据跨重启恢复需在本机实测。

### 真机签名（仅本机）

分别在 `apps/iosApp/Signing.local.xcconfig`、`apps/terminalIosApp/Signing.local.xcconfig` 和 `apps/workbenchIosApp/Signing.local.xcconfig` 中填入自己的开发团队 ID（将 `YOUR_TEAM_ID` 替换为实际值）：

```xcconfig
DEVELOPMENT_TEAM[sdk=iphoneos*] = YOUR_TEAM_ID
```

Debug 和 Release 的 Xcode 目标都使用共享 `Signing.xcconfig`，它可选加载该文件。Team ID 只作用于真机 SDK；没有本机文件也能构建模拟器。保留自动签名，并确保本机已有对应开发证书、设备已受信任。不要在 Signing & Capabilities 中改写工程的 Team，也不要把本机配置、证书或描述文件加入 Git。

## 7. 启动日志检查

- Android：冷启动后在 Logcat 筛 `KrossForge` / Info，例如 `adb logcat -s 'KrossForge:I' '*:S'`；旋转或 Activity 重建不重复打印，强停后重新启动会再记录一条。桌面：直接运行 `.app` 的可执行文件或运行 Gradle `run`，在终端查 `KrossForge` / Info。
- iOS：用 Xcode Console 查看，或用 `xcrun simctl spawn booted log stream --level info --predicate 'subsystem == "io.github.jiangwz.krossforge" AND category == "Kotlin"'`，再冷启动应用。检查进程确实存活、正文出现且没有新的崩溃报告；`launch` 返回 PID 不表示启动成功。
- Web：在开发者 Console 检查 `KrossForge` / Info。Loading 未结束或启动失败不应显示成功日志；首次文案原地重试通过后有一条，切换语言和 resize 不应重复。

以上均指 Compose 正文首次有效绘制，不代表 GPU 已呈现或外部资源已全部加载。设计取舍见 [ADR 0003](../adr/0003-unified-app-logging.md)。

## 8. 推荐验证顺序与记录

1. 检查 JDK/SDK 和目标模块任务；先跑受影响的共享 JVM 测试及模块编译。提交前再运行 `./gradlew qualityCheck`（第 9 节）。
2. 分别执行 Android 构建与设备测试、当前 Desktop 运行/打包、Web 分发与浏览器测试。
3. 有完整 Xcode 后分别检查 framework 链接、宿主构建和模拟器运行；Windows/Linux 在对应 OS 验证启动与分发包。
4. 由负责验证的任务按授权记录当轮实际运行的命令、环境、退出结果、观察及阻碍。分别记录配置、构建、测试、运行、签名和分发；未运行或整合中的项目不得标为通过，不用历史结果冒充本轮证据。

不要为掩盖环境缺失而删除 target，也不要把跳过、未执行或仍在执行的任务标成通过。中英日切换仅作用于共享文案，原生控件、日期/数字格式和宿主标题需独立验证。Explorer 已引入 Domain/Data 分层、Koin 隔离容器、SQLDelight、Coil 3 与 Compose Navigation 路由（见 [ADR 0011](../adr/0011-github-explorer-and-client-architecture.md)）。

## 9. 质量检查与持续集成

### 质量检查

提交前从根目录运行：

```sh
./gradlew qualityCheck
```

它汇总架构边界（`checkArchitecture`）、三语文案（`checkLocalizedStrings`）、5 个 Foundation 模块的黄金基线检查（`checkKotlinAbi`）、ktlint（`ktlintCheck`）、Detekt（`detekt`）与 `build-logic` 的单元测试，不运行各平台测试，不需要设备、浏览器或真实账号。单项命令：

| 命令 | 作用 |
|---|---|
| `./gradlew checkLocalizedStrings` | 检查三个产品各自的英、中、日文案键、占位符编号、类型和出现次数 |
| `./gradlew checkArchitecture` | 依赖方向、受限制品、Wasm 隔离等规则，规则表见[模块边界](../architecture/module-boundaries.md#规则与检查的对应) |
| `./gradlew ktlintCheck` / `ktlintFormat` | 检查或自动改写格式。`ktlintFormat` 会修改源码，运行后必须查看 `git diff` |
| `./gradlew detekt` | 静态分析，新增发现应修复 |
| `./gradlew detektBaseline` | 重新生成基线，只用于有意接受的历史问题，不用来放行新发现 |
| `./gradlew :build-logic:convention:test` | 架构规则与取数逻辑的单元测试 |

`./gradlew :check` 只执行根项目的检查任务及其依赖，其中包含 `qualityCheck`。`./gradlew check` 还会选中子项目里的 `check`，可能涉及各目标的测试。首次运行需要下载 ktlint 与 Detekt 的 fat jar（合计约 150 MB），之后可复用 Gradle 缓存。规则取舍、基线维护与升级方式见[静态检查指南](static-analysis.md)，日常流程见[开发者指南](developer-guide.md)。

Foundation 的 `checkKotlinAbi` 和 `updateKotlinAbi` 都要求 KGP 能生成所有目标的 ABI。若缺少目标，请在完整环境重跑。单独运行静态检查不能视为完整门禁通过。

改动 ABI 规则或升级 Kotlin 后，在 macOS 或 Linux 使用 Python 3 和 Git 跑隔离回归。先设置 `ANDROID_HOME`，临时副本不复制本机 `local.properties`。脚本在系统临时目录中创建隔离副本，结束后自动清理。需要指定位置时，可将 `TMPDIR` 指向仓库外已有的可写目录。回归覆盖完整基线再生成、目标缺失时拒绝检查与写入、内部变更放行和公共 API 变更拦截。依赖已缓存时可追加 `--offline`。

```sh
python3 build-logic/test_foundation_abi.py
```

### 与 CI 的对应

GitHub Actions 运行的是同样的 Gradle 任务（作业与超时见[持续集成](ci.md)）。V1.0.0 的三层运行结果与构建物见[验收记录](../platform-support/v1.0-validation.md#github-actions)。云端 CI 只覆盖无凭据的构建、单测与未签名出包，不替代设备仪器测试与实机安装/凭据/界面交互验收。

| CI 作业 | 本机对应 |
|---|---|
| `quality` | 本节的 `qualityCheck` 与隔离 ABI 回归 |
| `jvm` | 第 3 节全部 14 个共享模块的 `jvmTest` 与 Terminal、Workbench 数据库迁移验证 |
| `android` | 三个产品的 `assembleDebug`、`assembleDebugAndroidTest` 及全部共享模块 `testAndroidHostTest`；CI 不启动模拟器 |
| `web` | 第 5 节的 `wasmJsBrowserTest`、三套产品分发与各宿主的 `bootstrap.test.cjs` Node 测试 |
| `apple` | 第 6 节的 `iosSimulatorArm64Test`、5 个 Foundation 模块 `checkKotlinAbi`、三个产品的 framework 链接与 Swift 宿主构建 |
| `desktop` | 三个产品的桌面编译及共享 JVM 测试；安装包由手动的 `package.yml` 按 `product` 参数生成 |

### 浏览器测试使用的 Chrome

Wasm 浏览器测试通过环境变量 `CHROME_BIN` 找 Chrome：macOS 示例见第 5 节；Linux 可用 `CHROME_BIN="$(command -v google-chrome)"`，CI 的 `web` 作业就是这样设置的；Windows 设为 Chrome 可执行文件的完整路径。Ubuntu 24.04 默认限制非特权用户命名空间，可能使 Chrome 沙箱无法启动，处理方式见[持续集成](ci.md#4-首次推送后的排查清单)。
