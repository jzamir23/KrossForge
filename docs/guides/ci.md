# 持续集成

项目的构建与测试用 GitHub Actions 分三层运行：Linux 上的快速门禁、macOS / Windows 平台矩阵，以及手动打包。决策背景见 [ADR 0010](../adr/0010-engineering-toolchain-and-ci.md)。

> V1.0.0 代码提交 `c82d956` 的 `CI`、`Platforms` 与手动 `Package`（`product=all`）各 4/4 通过。Web 作业取消后单独重跑成功。历史结果及 8 份双产品构建物见 [V1.0 验收记录](../platform-support/v1.0-validation.md#github-actions)。云端编译与打包不能代替真机和签名验收。历史基线见 [V0.3 验证记录](../platform-support/v0.3-validation.md)。

## 1. 工作流总览

独立的 [Privacy](../../.github/workflows/privacy.yml) 在 PR、任意分支或标签推送、手动触发时运行，含纯文档改动。它以只读权限获取完整历史，校验固定版本 Gitleaks 下载包后检查文件、提交元数据和二进制清单，不上传扫描报告。新二进制和规则变更须按[安全说明](../../SECURITY.md)人工复核。

| 工作流 | 触发 | 作业 | 说明 |
|---|---|---|---|
| [`ci.yml`](../../.github/workflows/ci.yml) | 非纯文档 PR、非纯文档推送到 `master`、手动 | `quality`、`jvm`、`android`、`web`（均为 `ubuntu-24.04`） | PR 与手动运行四组检查。仅推送时由 `verify_merge` 判断能否复用结果 |
| [`platforms.yml`](../../.github/workflows/platforms.yml) | 仅手动 | `apple`（`macos-26`）、`desktop`（`ubuntu-24.04`、`windows-2025`、`macos-26` 矩阵） | 阶段验收和发布前按候选提交手动运行 |
| [`package.yml`](../../.github/workflows/package.yml) | 仅手动（`product: all \| showcase \| terminal \| workbench`） | `desktop`（三系统矩阵）、`web` | 按所选产品生成**未签名**安装包与 Web 分发（`krossforge-desktop-*` / `krossforge-terminal-desktop-*` / `krossforge-workbench-desktop-*`、`krossforge-web` / `krossforge-terminal-web` / `krossforge-workbench-web`），保留 14 天；不签名、不公证、不发布 |

组合 Action [`setup-build`](../../.github/actions/setup-build/action.yml) 安装 Temurin JDK 21，并用 `setup-gradle` 配置 Gradle。`setup-gradle` 使用 `basic` 缓存并校验 Wrapper JAR，Gradle 分发 ZIP 的 SHA-256 由仓库的 `gradle-wrapper.properties` 配置。[setup-gradle 文档](https://github.com/gradle/actions/blob/v6.4.1/docs/setup-gradle.md#gradle-wrapper-validation)

### 何时执行完整检查

- PR 和 `master` 推送使用相同的路径过滤。所有文件都属于 `docs/**` 或 `**/*.md` 时跳过。混入源码、构建脚本或工作流时运行。GitHub 的[路径过滤](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#git-diff-comparisons)仅检查差异中的前 300 个文件，大批量改动应手动核对并补跑。启用强制检查前须处理[被跳过的工作流保持 Pending](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/skip-workflow-runs) 的情况。
- PR 使用试合并提交测试，新提交取消旧运行。推送到 `master` 后先运行[合并核验](../../.github/scripts/verified_merge.py)。只复用同一 PR、同一 head 最近一次成功的 `ci.yml` 检查。试合并 SHA 来自工作流生成的运行名，须与实际合并的有序父提交及文件树一致，第一父提交必须是推送前的 `master`。此时四组构建跳过，核验本身仍占用一个 Linux 作业。
- 直接推送、强推、压缩合并、变基合并、基线变化、试合并对象不可读或检查缺失、失败、取消时均执行完整检查。手动 CI 始终执行四组。离线运行 `python3 -B .github/scripts/test_verified_merge.py` 验证判断逻辑。
- 阶段验收时在 Actions 手动选择 Platforms 和候选分支，核对实际 SHA。发布前在同一候选 SHA 核对完整 CI、Platforms 与 Package。触发方式不取代真机验收。

### 各作业做什么

| 作业 | 命令（以工作流中的 `run` 为准） | 超时 | 失败时的产物（保留 7 天） |
|---|---|---|---|
| `quality` | `./gradlew qualityCheck`（架构边界、三语资源、5 个 Foundation ABI、ktlint、Detekt 与检查器单测），再运行 `python3 build-logic/test_foundation_abi.py` | 30 分钟 | `quality-reports`（含 `foundation/**/build/kotlin/abi`） |
| `jvm` | 十四个共享模块的 `jvmTest` 与 Terminal 的 `verifyCommonMainTerminalDatabaseMigration`、Workbench 的 `verifyCommonMainWorkbenchDatabaseMigration` | 30 分钟 | `jvm-test-reports` |
| `android` | `:apps:androidApp`、`:apps:terminalAndroidApp` 与 `:apps:workbenchAndroidApp` 的 `assembleDebug`、`assembleDebugAndroidTest`，以及十四个共享模块的 `testAndroidHostTest` | 40 分钟 | `android-test-reports` |
| `web` | 十四个共享模块的 `wasmJsBrowserTest`、`:apps:webApp`、`:apps:terminalWebApp` 与 `:apps:workbenchWebApp` 的 `wasmJsBrowserDistribution`，再分别运行 `bootstrap.test.cjs` | 45 分钟 | `web-test-reports` |
| `apple` | 选择 Xcode 26.4.1；十四个共享模块的 `iosSimulatorArm64Test`、5 个 Foundation 模块实际编译校验 `checkKotlinAbi`，以及 Showcase / Terminal / Workbench 的 `linkDebugFrameworkIosSimulatorArm64` 与 `xcodebuild` 构建 | 60 分钟 | 无（日志在作业输出中） |
| `desktop` | 十四个共享模块的 `jvmTest` 与 `:apps:desktopApp`、`:apps:terminalDesktopApp` 与 `:apps:workbenchDesktopApp` 的 `compileKotlin` | 45 分钟 | `desktop-test-reports-<os>` |

四类测试均从根项目按任务名运行，覆盖 Foundation（含黄金 ABI 基线）及 Explorer、Terminal 和 Workbench 的共享模块。Linux 与 macOS 均要求 KGP 能生成全部目标的 ABI。`keepLocallyUnsupportedTargets = false` 使缺少目标的检查与更新明确失败，避免推断改变平台声明的可见范围。`macos-26` 另行验证 Apple 链接与宿主构建。本机复现时使用同样的 Gradle 任务，命令与前置条件见[构建与测试](build-and-test.md)。Wasm 浏览器测试需要 `CHROME_BIN`，见该文第 9 节。

## 2. 权限、供应链与升级

- 默认仅 `contents: read`。仅推送时的 `verify_merge` 增加 `actions: read` 与 `pull-requests: read`，只在核验步骤将内建 `github.token` 交给 `gh api` 读取本仓库元数据。checkout 不保留凭据（`persist-credentials: false`）。不使用自定义密钥，不签名、不公证、不发布。
- 所有第三方 Action 固定到提交 SHA，行尾注释标明版本，不使用可移动的标签。当前版本：`actions/checkout` v7.0.1、`actions/setup-java` v6.3.0、`gradle/actions/setup-gradle` v6.4.1、`actions/upload-artifact` v7.0.2。
- **升级方式**：用 `gh api repos/<owner>/<repo>/git/ref/tags/<tag>` 取得标签的提交 SHA（annotated tag 需再解引用到提交），然后全局替换。`setup-java` 与 `setup-gradle` 只在组合 Action 里；`checkout` 与 `upload-artifact` 出现在各个工作流里，可用 `grep -rn "actions/checkout@" .github` 找全。升级后重新运行 actionlint。
- Runner 固定 OS 系列，镜像内工具仍会更新。以下为 2026-12-01 核对的配置。
  - `ubuntu-24.04` 提供 Chrome、Android SDK `android-37.0` 与 Build Tools 37.0.0，以及 DEB 打包工具。[Ubuntu 24.04 镜像](https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md)
  - `macos-26` 提供 `/Applications/Xcode_26.4.1.app` 和 iOS 26.4 的 iPhone 17 Pro 模拟器。[macOS 26 arm64 镜像](https://github.com/actions/runner-images/blob/main/images/macos/macos-26-arm64-Readme.md)
  - `windows-2025` 提供 MSI 打包所用的 WiX 3.14.1。[Windows Server 2025 镜像](https://github.com/actions/runner-images/blob/main/images/windows/Windows2025-Readme.md)
- 私有仓库的标准 runner 规格（官方文档，以其为准）：Linux、Windows 为 2 核 / 8 GB，macOS arm64 为 3 核（M1）/ 7 GB；公开仓库的 Linux、Windows 为 4 核 / 16 GB。macOS 的计费倍率高于 Linux，具体见官方的 Actions runner pricing 文档。因此 `platforms.yml` 仅在需要时手动运行。

## 3. CI 不覆盖什么

CI 通过只说明“无凭据的构建与自动化测试通过”，不能代替下列验收：

- Android 仪器测试（`connectedDebugAndroidTest`）：需要模拟器或设备，CI 只构建测试 APK。
- 真实外网 `https://api.github.com` 端到端界面联调与可选 PAT 鉴权，以及设备端凭据库（Keychain、AndroidKeyStore、Windows Credential Manager、Linux Secret Service）的跨重启恢复。
- iOS 模拟器或真机上的启动、交互与首帧日志：`apple` 只构建 Swift 宿主，不启动应用。
- Windows、Linux 桌面的实际启动与交互：`desktop` 只做编译与 JVM 测试，安装包需手动运行 `package.yml`，并在对应系统安装、启动验证。
- 签名、公证与分发。
- Safari、Firefox 等非 Chromium 浏览器，以及性能测量。

## 4. 首次推送后的排查清单

以下都是编写时无法在本机验证的环境风险。出现失败时先下载对应的 `*-reports` 产物或查看作业日志，再在本机用同一任务复现。

| 现象 | 可能原因 | 处理 |
|---|---|---|
| Linux 作业被终止或 Gradle daemon 退出 | 内存不足：Gradle 守护进程限制为 `-Xmx4g`，Kotlin 编译与 Wasm 的 Node 工具链也占用内存 | 先确认日志里是否有 OOM 或被终止的记录；拆分任务或降低并行度，不要把 `-Xmx` 调到超过 runner 物理内存 |
| `web` 作业里 Karma 无法启动 Chrome | Ubuntu 24.04 默认限制非特权用户命名空间，会使 Chrome 沙箱失败；`CHROME_BIN` 为空 | 工作流已用 `sysctl` 放宽并设置 `CHROME_BIN`；若仍失败，检查 `command -v google-chrome` 的输出与 Chrome 启动日志 |
| Wasm 任务因 Yarn 锁文件失败 | `kotlin-js-store/yarn.lock` 与依赖不一致 | 本机运行 `./gradlew kotlinWasmUpgradeYarnLock` 并审阅 `git diff` 后提交 |
| `apple` 作业在 `xcode-select` 失败 | 镜像不再提供 Xcode 26.4.1 | 按最新镜像文档选择兼容的 Xcode，并同步[构建与测试](build-and-test.md)里的兼容说明 |
| `apple` 作业里 iOS 模拟器测试超时 | 模拟器首次启动较慢 | 重试一次；仍失败则查看 `iosSimulatorArm64Test` 的日志 |
| Windows 的 `package.yml` 找不到 WiX | 镜像变更 | 查看镜像文档确认 WiX 是否仍预装 |
| `setup-gradle` 的 `basic` 缓存回存失败 | Windows `tar.exe` 读取 Gradle 缓存的 `.lock` 文件时报 `Device or resource busy` | Platforms、Package 的 Windows 作业在最后一次构建后运行 `./gradlew --stop`。新增 Gradle 步骤应放在它之前。核对停止结果和后续「配置 Gradle」的 post 日志；缓存键以 `setup-java-` 开头，同键并发写入冲突需单独排查。 |
| `quality` 作业首次很慢 | 需要下载 ktlint 与 Detekt 的 fat jar（合计约 150 MB） | 之后命中 Gradle 缓存；缓存未命中时会再次下载 |

全部稳定通过后，再由仓库管理员在 GitHub 设置里把 `quality` 等作业设为必需检查（required status checks）。本工程不通过代码改动仓库设置，也不在观察到稳定结果前设置。
