# 跨平台人工验收指南

本指南整理当前版本（**V0.3.0 / 客户端架构闭环**）各端的人工检查清单与故障注入步骤，**不代表所有条目均已在对应目标上通过**。最新实测证据与环境缺口见 [V0.3 验证记录](../platform-support/v0.3-validation.md) 与 [平台兼容性](../platform-support/compatibility.md)，V0.1 初始化历史见 [V0.1 验证记录](../platform-support/v0.1-validation.md)。

所有命令从项目根目录运行，先确保 `JAVA_HOME` / IDE Gradle JDK 为可发现的 **JDK 21**，通过 `./gradlew --version` 检查。不要使用项目外过程目录中的临时 JDK 作为正式工程配置。

## 一、Web

### 1. 构建并启动

```sh
./gradlew :apps:webApp:wasmJsBrowserDistribution
python3 -m http.server 8080 --bind 127.0.0.1 --directory apps/webApp/build/dist/wasmJs/productionExecutable
```

打开 **http://127.0.0.1:8080/**。第二条命令会持续运行，验收结束用 `Ctrl+C` 停止；端口占用时换一个端口。必须通过 HTTP(S) 访问，不要直接打开 `index.html`。

优先使用当前稳定 Chrome，同时补验 Firefox / Safari；要求 WasmGC 支持。可选的开发入口为 `./gradlew :apps:webApp:wasmJsBrowserDevelopmentRun`，最终验收以生产分发为准。

### 2. 正常流程

| 检查 | 操作与通过标准 |
|---|---|
| 首次启动 | 文案预读和正文首次有效绘制后 Loading 消失；Console 出现一条 `KrossForge` Info 日志，不能出现无文字的“成功”页面 |
| 多语言与状态 | 增加计数、切换主题，再切 English / 中文 / 日本語；所有页面文案完整，计数和主题保留，滚动不主动回到页顶 |
| System | 初始按浏览器首选语言选择，中文显示简体中文，日语（如 `ja-JP`）显示日文，其他语言回退英文；返回 System 使用当前可读的宿主语言。浏览器设置若需重启才能生效，应分别验收冷启动和原生 `languagechange` 行为，不假设所有浏览器都实时发送事件 |
| 语言声明 | Console 执行 `document.getElementById('app').lang`：英文为 `en`，中文为 `zh-Hans`，日文为 `ja`；切换成功后才改变，失败时保持旧语言。`html` 与启动提示可以保留独立语言声明 |
| GitHub Explorer 与路由 | 点击首页入口进入 `ExplorerListRoute` → 点击仓库进入 `ExplorerDetailRoute`，地址栏 hash 随路由变化；浏览器前进/后退正常联动且状态一致，头像由 Coil 加载；主题/语言/筛选/最近 5 条搜索历史在刷新后保留于 `AppPreferences`，缓存与无本地 SQLite 共存 |
| 会话 PAT 与错误处理 | 输入有效 `ghp_` / `github_pat_` PAT 后界面明确提示仅存于会话内存（`SessionMemory`，刷新即清空，不落盘）；遇 `401` 自动清除已存 PAT 并提示重输；遇 `403` 限流或子端点部分失败时保留已成功主数据并展示降级提示 |
| 不污染宿主 | 手动切换前后查看 `navigator.language`、`navigator.languages`，值不应被应用修改 |
| 窗口与缩放 | 检查 320 / 390 / 600 / 640 / 720 / 840 / 1100 / 2560 宽度，至少组合短窗口（如 480 高）与正常高度；检查浏览器缩放 100% / 150% / 200%、滚动与键盘 Tab / Enter，无操作不可达、意外遮挡或横向溢出 |
| 无障碍 | 在目标浏览器读屏工具中检查应用区域语言与可见文字；失败提示可读，重试按钮可通过键盘触达。DOM lang 正确不等于读屏已实测通过 |

### 3. 文案资源故障与原地重试

使用 Chrome DevTools 的 **Network request blocking**（可通过 Command Menu 搜索打开），启用阻断并开启 Network 的 Preserve log / Disable cache。不要只在 Console 人工调用失败通知代替真实下载失败。

**每个用例从刷新页面开始。** Compose Resources 有自己的内存和 CacheStorage 成功缓存，仅勾选 Disable cache 不保证已加载的资源会重新发起请求。首次加载只预读当前语言；测试切换失败时，选择本会话尚未成功加载的另一种语言。

#### A. 首次文案失败

1. 增加阻断模式 `*.cvr*`，然后刷新页面。
2. 应看到明确的文案加载失败提示，以及当前语言的重试按钮（`Retry text` / `重试文案` / `テキストを再読み込み`）；不能隐藏 Loading 或展示空白文字页面。
3. 保持阻断，点击一次重试：应再次失败，不自动无限循环请求。
4. 解除阻断，点击文案重试：应在**当前页面内**恢复，无需刷新整个应用。
5. Console 可保留资源加载失败诊断；失败期间不应出现启动成功日志，原地恢复后才出现一条。

#### B. 切换语言失败

1. 刷新后先让 System 当前语言正常显示，不要提前切到另一种语言。
2. 在 Network 找到 `.cvr` 路径：英文为 `strings.commonMain.cvr`，中文为 `strings-zh.commonMain.cvr`，日文为 `strings-ja.commonMain.cvr`。
3. 阻断尚未加载的目标语言，例如日文用 `*strings-ja.commonMain.cvr*`；提示应使用当前仍在显示的语言。
4. 增加计数并切换到被阻断语言：应保留旧文案、计数、主题和页面可操作性，同时显示失败提示。选择控件表示请求目标，提示说明实际仍显示旧文案；此时 `#app.lang` 必须仍为旧语言。
5. 在失败状态继续增加计数，解除阻断并点击提示区域的重试：成功后切换文案和 `#app.lang`，计数不丢失，不重建整页。
6. 重新刷新建立独立用例，使用限速让目标资源仍在加载时改回原语言；迟到请求的成功/失败不得覆盖当前选择。

若目标语言已成功缓存，使用新的浏览器会话，或先清除该站点的测试缓存，再阻断目标语言。持续解析失败可能来自缓存或部署版本不一致，应使用整页刷新并核对 HTML / JS / Wasm / `.cvr` 是否为同一批产物；不要依赖清除内部库缓存的隐藏 API。

### 4. JS / Wasm 启动失败

分别阻断 `*krossforge.js*`、`*.wasm*` 后刷新，应显示启动失败和整页刷新入口，且不显示启动成功日志；解除阻断后点击刷新恢复。此类重试与文案原地重试不同：不能在半初始化 Wasm 运行时上重复创建应用。

Ready 包含 **当前语言全量文案预读 + 非零尺寸的共享正文首次绘制**，仍不承诺所有图片（含 Coil `SingletonImageLoader` 加载的网络头像）或外部 fallback 字体已加载。中文字体在当前实现中可能请求外部字体服务，不应把在线验收当作离线支持。

### 5. 自动检查入口

```sh
node --test apps/webApp/src/jsTest/bootstrap.test.cjs
./gradlew :foundation:core:logging:jvmTest :foundation:core:preferences:jvmTest :foundation:core:security:jvmTest :foundation:presentation:designsystem:jvmTest :products:explorer:domain:jvmTest :products:explorer:data:jvmTest :products:showcase:jvmTest
./gradlew :foundation:core:logging:wasmJsBrowserTest :foundation:core:preferences:wasmJsBrowserTest :foundation:core:security:wasmJsBrowserTest :foundation:presentation:designsystem:wasmJsBrowserTest :products:explorer:domain:wasmJsBrowserTest :products:explorer:data:wasmJsBrowserTest :products:showcase:wasmJsBrowserTest
```

Node 需在 PATH 中，浏览器测试需可用 Chrome，必要时按 [构建指南](build-and-test.md) 设置 `CHROME_BIN`。这些测试与实际页面、Safari/Firefox、读屏和故障注入验收互不替代。

## 二、iOS

### 1. 环境准备

- 需要 macOS、完整且与 Kotlin/CMP 基线兼容的 Xcode（当前工程对齐 Xcode 26.4），以及已安装的 iOS SDK / Simulator Runtime。
- 当前只配置 `iosArm64` 和 `iosSimulatorArm64`：使用 arm64 真机或 Apple Silicon 模拟器，不包含 Intel 模拟器。
- 先在 Xcode 完成首次启动、许可和组件安装，并在 Xcode Settings → Locations 选择 Command Line Tools。不要仅凭 `/Library/Developer/CommandLineTools` 存在认为具备 iOS 构建环境。

```sh
xcode-select -p
xcodebuild -version
xcrun simctl list devices available
```

若第二条仍提示需要完整 Xcode，先完成安装/选择，不能继续宣称 iOS 构建通过。管理员授权、许可和系统目录选择由开发者操作，不由工程脚本绕过。

### 2. 分开验证 Framework 与 Swift 宿主

```sh
./gradlew :products:showcase:linkDebugFrameworkIosSimulatorArm64
xcodebuild -project apps/iosApp/KrossForge.xcodeproj -scheme KrossForge -destination 'generic/platform=iOS Simulator' -configuration Debug CODE_SIGNING_ALLOWED=NO build
```

第一条验证共享 Framework，第二条验证 Swift 宿主及资源接线；两条均成功也不代表已经运行应用。宿主构建会调用 `embedAndSignAppleFrameworkForXcode`。如果 Xcode GUI 构建找不到 Java，需为其构建环境提供可发现的 JDK 21；GUI 不保证继承终端的 `JAVA_HOME`，不要将本机路径提交到工程。

### 3. 实际运行

```sh
open apps/iosApp/KrossForge.xcodeproj
```

在 Xcode 选择 **KrossForge** scheme、已安装的 Apple Silicon iPhone 模拟器，按 Run；再选择 iPad 模拟器重复。当前 scheme 没有 XCTest 测试项，不能把空 `xcodebuild test` 当作测试通过。共享 Kotlin 逻辑可以通过 `./gradlew :foundation:core:logging:iosSimulatorArm64Test :foundation:core:preferences:iosSimulatorArm64Test :foundation:core:security:iosSimulatorArm64Test :foundation:presentation:designsystem:iosSimulatorArm64Test :products:explorer:domain:iosSimulatorArm64Test :products:explorer:data:iosSimulatorArm64Test :products:showcase:iosSimulatorArm64Test` 验证，不替代下方人工检查。

真机验证时选择 arm64 设备，按 [真机签名设置](build-and-test.md#真机签名仅本机) 配置本机 Team ID 和设备信任；模拟器的 `CODE_SIGNING_ALLOWED=NO` 不适用于签名安装真机。

### 4. 运行检查清单

| 检查 | 通过标准 |
|---|---|
| 启动与资源 | 无链接/资源缺失/崩溃；中、英、日文案完整，能实际点击而非只有启动屏。冷启动后确认进程持续存活，Console 可见一条首帧 Info；筛选方法见 [构建指南](build-and-test.md#7-启动日志检查) |
| 语言 | English / 中文 / 日本語 / System 切换正确，计数与主题保留；修改模拟器/设备的宿主语言后重新启动或回到前台，System 使用当前语言。手动 English 不应被宿主变化覆盖 |
| 系统偏好隔离 | 仅切应用内语言，不应改变设备首选语言，也不应为此次选择留下 `AppleLanguages` 持久化覆盖 |
| 主题与安全区 | System / Light / Dark 均可用；检查状态栏对比度、刘海/灵动岛、Home Indicator、横屏边缘，不得遮挡主要操作 |
| 自适应 | iPhone 小屏横竖屏、iPad 横竖屏/分屏或可调整窗口；内容换行、分栏、滚动与触摸目标可用 |
| 字体与读屏 | 提高辅助功能字号，检查文字裁切、单栏回退、操作可达；使用 VoiceOver 检查标签、焦点和点击 |
| Explorer 与键盘 | 列表筛选、点击进入详情与返回流畅，图片与文本无非预期裁切；搜索框与令牌弹窗弹出软键盘时，获焦输入框保持可见不被键盘遮挡；关闭弹窗时未保存令牌草稿丢弃 |
| 生命周期与持久化 | 切换主题/语言、增删收藏、保存 PAT 并切后台/切回前台或强杀重启：主题/语言/筛选/搜索历史（`AppPreferences`）与本地收藏/缓存（SQLDelight）跨重启保留；PAT 经仅本设备 Keychain 持久化；`rememberSaveable` 交互计数保留在当次进程/活动会话内，冷启动归零属正常行为 |

真机 Keychain 跨重启 PAT 恢复与软键盘交互必须在物理 iOS 设备上完成；模拟器不能代替真机签名、真实触摸/性能或分发验收。

## 三、Android 与 Desktop 人工验收要点

- **Android（手机竖屏 Compact 与车机/平板横屏 Expanded）**：核查 `MainActivity` 冷启动仅 1 条 `KrossForge` Info 日志、明暗系统栏对比度、列表右侧滚动条；在车机或横屏短屏上点开列表搜索框弹出软键盘时，确认搜索栏不被视口裁剪卸载且最近搜索下拉可选中回填；设置有效 PAT 后强杀重启验证 AndroidKeyStore AES-GCM 跨重启恢复与 `401` 自动清理。
- **Desktop（macOS / Windows / Linux）**：分别验证 `./gradlew :apps:desktopApp:run` 与本机分发安装包（DMG / MSI / DEB）在对应 OS 上的实际启动（包含系统代理下的 `https://api.github.com` 请求、SQLite 缓存读写、右侧滚动条拖动及各 OS 原生凭据库 Keychain / Credential Manager / Secret Service 的 PAT 跨重启恢复或无服务降级提示）。

## 四、回传验收结果

请分别提供：平台/OS、设备或浏览器版本、Xcode 版本（iOS）、构建成功与否、运行与关键用例结果；失败时附操作步骤、关键日志和截图。区分“编译成功”“启动成功”“交互通过”“故障恢复通过”，不要只记录笼统的“六端通过”。
