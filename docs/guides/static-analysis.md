# 静态检查与架构约束

本指南说明 `./gradlew qualityCheck` 检查什么、规则为何这样取舍，以及如何维护基线和升级工具。决策背景见 [ADR 0010](../adr/0010-engineering-toolchain-and-ci.md)，架构规则的含义见[模块边界](../architecture/module-boundaries.md)，持续集成的调用方式见[持续集成](ci.md)。

## 1. 命令

| 命令 | 作用 | 说明 |
|---|---|---|
| `./gradlew qualityCheck` | 汇总架构边界、三语资源、Foundation `checkKotlinAbi`、ktlint、Detekt 与检查器单元测试 | 不运行各平台的单元测试；已接入根项目的 `check` |
| `./gradlew checkArchitecture` | 从实际 Gradle 依赖与 Kotlin source set 取数，检查模块边界 | 报告：`build/reports/architecture/architecture-report.txt` |
| `./gradlew checkLocalizedStrings` | 分产品检查 `commonMain/composeResources/values/*.xml` 的三语键、占位符编号、类型及次数 | 允许调整编号参数顺序，忽略 `%%` |
| `./gradlew :foundation:<子路径>:checkKotlinAbi` / `updateKotlinAbi` | 校验或更新 5 个 Foundation 模块的黄金 `.api` / `.klib.api` 基线 | 由 `KmpLibraryConventionPlugin` 为 `:foundation:*` 自动启用，两项任务均拒绝缺失目标时的推断 |
| `./gradlew ktlintCheck` | 导入、空行、冗余语法等格式卫生检查 | 报告：`build/reports/ktlint/` |
| `./gradlew ktlintFormat` | 自动修正可修复的 ktlint 发现 | **直接改写源码**，运行后检查 `git diff` |
| `./gradlew detekt` | 静态分析，基线内的既有发现不再报告 | 报告：`build/reports/detekt/`（html、xml、sarif） |
| `./gradlew detektBaseline` | 把当前发现冻结为 `config/detekt/baseline.xml` | 维护动作，见第 5 节 |
| `./gradlew :build-logic:convention:test` | 检查器自身的单元测试 | `qualityCheck` 已依赖它；`build-logic` 是 included build |

源码与配置未变化时，有输出的检查任务可复用结果。`checkLocalizedStrings` 每次直接读取产品文案。检查失败时，任务在输出发现之后追加处理提示：ktlint 提示运行 `ktlintFormat`；Detekt 提示修复新增发现，或在评审认可后运行 `detektBaseline`。

`krossforge.architecture` 注册 `checkArchitecture`。`krossforge.quality` 注册文案与静态检查并汇总 `qualityCheck`。各 Foundation 模块通过 `krossforge.kmp.library` 启用 Kotlin ABI 任务，根构建将检查任务和 included build 的测试加入 `qualityCheck`。实现位于 [`build-logic/convention`](../../build-logic/convention)。

## 2. 为什么以 CLI 运行

ktlint 与 Detekt 都以 CLI fat jar（classifier `all`）经 `JavaExec` 在独立 JVM 中运行。版本只在 [`libs.versions.toml`](../../gradle/libs.versions.toml) 的 `ktlint`、`detekt` 维护一处，当前为 ktlint 1.8.0、Detekt 2.0.0-alpha.7。

- Detekt 2.x 目前只有 Alpha 版本；稳定的 1.23.8 基于 Kotlin 2.0.21，2.0.0-alpha.7 基于 Kotlin 2.4.10，与本项目的 Kotlin 2.4 同代。
- 本项目没有验证 Detekt Gradle 插件对 Kotlin Multiplatform + AGP 9 的适配，也不需要：CLI 不进入 Gradle 项目的类路径，不与 Kotlin、AGP 插件版本互相约束，升级时只改版本号。
- 代价是失去插件提供的按 source set 分任务的能力。本项目的检查对象是仓库的源码根目录与 `.kts` 脚本（由 `DetektInputProvider` 规约到 `*/src` 与独立脚本，避免并发编译期间扫描 `**/build/**` 下临时字节码），不区分 target。
- 首次运行需下载两个 fat jar（ktlint 约 68 MiB、Detekt 约 82 MiB），之后命中 Gradle 依赖缓存。网络受限或经代理时，首次耗时明显更长。

## 3. ktlint：只管“卫生”

`.editorconfig` 使用 `ktlint_code_style = intellij_idea`，保留导入顺序、通配符导入、未使用导入、连续空行、行尾空白、文件末尾换行和冗余语法（如 `): Unit {`）等规则。已用刻意构造的违规验证：导入乱序、通配符导入、连续空行会使检查失败。

已关闭的规则分两组：

| 分组 | 规则 | 原因 |
|---|---|---|
| 排版（18 项） | `argument-list-wrapping`、`blank-line-between-when-conditions`、`class-signature`、`enum-wrapping`、`function-expression-body`、`function-literal`、`function-signature`、`indent`、`mixed-condition-operators`、`multiline-if-else`、`multiline-loop`、`parameter-list-wrapping`、`spacing-between-declarations-with-annotations`、`spacing-between-declarations-with-comments`、`statement-wrapping`、`trailing-comma-on-call-site`、`trailing-comma-on-declaration-site`、`wrapping` | 要求统一的换行、缩进与尾逗号形式，与现有风格冲突（8 空格续行缩进、省略尾逗号、单行 `if/else`）。强制开启只会造成大面积无语义改动，这类问题由代码评审把关 |
| 命名（2 项） | `function-naming`、`property-naming` | 交给 Detekt：它能识别 `@Composable` 与 JNA 绑定接口的例外 |

导入布局沿用 IDE 默认（`*,java.**,javax.**,kotlin.**,^`），与 Android Studio 的“优化导入”一致。通配符导入默认禁止，豁免包只在 `.editorconfig` 的 `ij_kotlin_packages_to_use_import_on_demand` 维护一处：`java.util.*`、`kotlinx.cinterop.*`、`platform.CoreFoundation.*`、`platform.Security.*`，以及 Compose 生成的 `io.github.jiangwz.krossforge.showcase.resources.*`。新增豁免只应针对生成代码或符号量很大的系统绑定。

## 4. Detekt：配置取舍

Detekt 以 `--analysis-mode light` 运行，并叠加 `--build-upon-default-config`。[`config/detekt/detekt.yml`](../../config/detekt/detekt.yml) 只写与默认值不同的项，每项都注明原因；`config.validation: true` 会让失效或改名的配置键直接报错。

light 模式只做语法级分析，不依赖任何 target 的编译类路径，因此**需要类型解析的规则不会运行**。这换来单一 JVM、不受多 target 编译影响的稳定检查，代价是这类规则没有覆盖。

| 规则 | 取舍 | 原因 |
|---|---|---|
| `GlobalCoroutineUsage` | 开启 | 项目规则：协程遵守结构化并发，不使用 `GlobalScope` |
| `ForbiddenImport` | 禁 `android.util.Log`、`platform.Foundation.NSLog` | [ADR 0003](../adr/0003-unified-app-logging.md)：应用日志统一经组合根注入的 `AppLogger`；Kermit 的归属由架构检查的 `restricted-artifact` 约束 |
| `CyclomaticComplexMethod`、`LongMethod`、`ReturnCount`、`MaxLineLength` | 测试源码豁免 | 测试夹具按场景或协议逐项铺陈 |
| `LongMethod`、`TooManyFunctions` | 豁免 `@Composable` | Compose 页面按布局块声明，行数与函数数天然偏多；复杂度仍由其他规则约束 |
| `FunctionNaming` | 豁免 `@Composable` 与以 `Api` 结尾的类 | Composable 使用 PascalCase；JNA 绑定的方法名必须与动态库导出符号一致 |
| `TopLevelPropertyNaming` | 允许 PascalCase 常量；测试夹具常量不强制 | 沿用现有命名（如 `DefaultMinThumbFraction`、`ExplorerFiltersItemIndex`） |
| `MaxLineLength` | 上限 140 | 采用前在仓库副本上试跑，默认的 120 列对既有代码给出 44 条发现；取 140 并豁免测试后，基线只留 3 条 |
| `ReturnCount` | 不计 guard clause | 提前返回的校验分支不算复杂度 |
| `MagicNumber` | 关闭 | 既有字面量多为协议边界、校验上限与 SQL 列序号，就近书写比具名常量更易读 |
| `StringShouldBeRawString` | 关闭 | 测试里的转义 JSON 与现有风格一致 |
| `WildcardImport` | 关闭 | 由 ktlint 的 `no-wildcard-imports` 统一管理，白名单只在 `.editorconfig` 维护一处 |
| `SerialVersionUIDInSerializableClass` | 关闭 | 仅 build-logic 的配置缓存传输对象实现 `Serializable`，随构建缓存失效，不跨版本持久化 |

## 5. 基线与新增发现

[`config/detekt/baseline.xml`](../../config/detekt/baseline.xml) 目前仅保留 3 条既有发现（`CyclomaticComplexMethod` 1、`MatchingDeclarationName` 1、`TooGenericExceptionCaught` 1，对应 `ShowcaseScreen.kt`、`AppLocale.kt` 与 `AppLocale.wasmJs.kt`）；`preferences`、`security`、`explorer` 等新增模块保持零基线零新增问题。

- **基线只冻结既有发现。** 不得把新代码引入的发现写入基线来通过检查；应修复，或在确有理由时用 `@Suppress("规则名")` 就地豁免并写明原因。
- **更新基线**：运行 `./gradlew detektBaseline`，再检查 `git diff config/detekt/baseline.xml`。合理的变化只有“已修复的发现被移除”和“同一发现因所在行或签名变化而更换 ID”；出现新的规则或新的文件，先修复而不是接受。更新原因写入评审说明。
- **ID 稳定性**：ID 形如 `规则:文件名$签名`。`MaxLineLength`、`ComplexCondition` 的 ID 含源码文本，修改该行会让发现重新暴露——先判断能否顺手消除，不能再更新基线。
- 要降低基线，先修复对应发现，再运行 `./gradlew detektBaseline` 重新生成。

## 6. 升级工具

1. 修改 `libs.versions.toml` 的 `ktlint` 或 `detekt`，不使用动态版本。
2. 运行 `./gradlew ktlintCheck`。新版本可能带来新规则或行为变化；用 `ktlintFormat` 修正后必须审阅 `git diff`，不盲目接受改写。
3. 运行 `./gradlew detekt`。`config.validation: true` 会拦住失效的配置键；新版本新增的规则经 `--build-upon-default-config` 带入，评估后在 `detekt.yml` 里显式取舍并写明原因。
4. 需要时重新生成基线并按第 5 节审阅。
5. 在评审说明里列出新增、关闭或调整的规则。

Detekt 2.x 仍在 Alpha 阶段，配置键与默认规则集可能随版本变化；可以先在仓库副本里试跑再升级。若某个 alpha 版本出现回归，把版本号连同 `detekt.yml`、`baseline.xml` 一起回退到上一个已验证的提交即可，不涉及其他构建配置。

## 7. 已知限制

- ktlint 和 Detekt 只分析 Kotlin 源码与 `.kts` 脚本。Swift 宿主、XML 资源、YAML 与 Markdown 不在其中；CI 工作流另用 actionlint 做静态检查，见[持续集成](ci.md)。
- ktlint 不保证排版风格统一，风格一致性靠评审。
- Detekt 的 light 模式没有类型解析，依赖类型信息的规则（如部分潜在缺陷类规则）不会运行；需要时可在受控环境单独评估 `full` 模式，不纳入默认门禁。
- 架构检查的规则与边界以 [`ArchitectureRules`](../../build-logic/convention/src/main/kotlin/io/github/jiangwz/krossforge/buildlogic/architecture/ArchitectureRules.kt) 及其单元测试为准，见[模块边界](../architecture/module-boundaries.md#规则与检查的对应)。
