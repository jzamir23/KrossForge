# ADR 0012: V1.0 多产品架构闭环（Terminal）与 Foundation API 稳定性

- **状态**：已接受（经 V1.0 架构复核后定稿；Phase 0 完成规则加固、Foundation 去产品化与 `:foundation:presentation:appframe` 抽离，为 Phase 1-4 的 `Terminal` 实现及 V1.1 `Workbench` 铺平基础）
- **日期**：2026-12-11
- **关联**：[ADR 0008](0008-product-composition-and-contracts.md)、[ADR 0010](0010-engineering-toolchain-and-ci.md)、[ADR 0011](0011-github-explorer-and-client-architecture.md)、[模块边界](../architecture/module-boundaries.md)、[V1.0 实施计划](../architecture/v1.0-terminal-plan.md)

## 上下文与复核问题

V0.3.0 已通过 `Showcase` + `GitHub Explorer` 完成单产品 6 端真实业务闭环，但仅靠单一产品尚不足以验证多产品边界、Foundation 公共契约稳定性与跨团队复用能力。经过立项前架构复核，识别出 7 项必须在构建第二产品前及实施中同步收口的隐患：

1. **同名子模块与构建物冲突**：多产品共享 `domain`、`data`、`app` 末段名称时，默认 JAR（`domain-0.3.0.jar`）、`.kotlin_module` 与 KLib `unique_name`（`io.github.jiangwz.krossforge:domain`）会直接碰撞。
2. **Foundation Core 残留产品默认值**：`:foundation:core:preferences` 与 `:foundation:core:security` 仍带有 Showcase 默认命名空间与默认服务/账号/macOS 签名身份，新产品漏传参数会静默串库。
3. **客户端宿主规则过于宽松**：`Layer.APP_CLIENT` 此前允许直连 `Domain`/`Data` 且未约束单宿主单产品，难以阻断跨产品或旁路依赖。
4. **应用壳层基础设施重复风险**：多语言局部切换、`systemLanguageTag`、Web 共享文案预读与首帧启动去重若留在 `Showcase`，`Terminal` 与 `Workbench` 将被迫复制四端 `actual` 代码。
5. **Terminal HTTP(S) 探活与状态边界未明确**：随意放行私网 HTTP、允许跨站重定向泄露 `Bearer Token`、或混淆本机断网与目标服务不可达，会引发安全与诊断误判。
6. **多端点凭据槽位与平台限长约束**：用户修改目标名称后若改写 `account` 会孤立旧凭据，Windows `CredWriteW` 存在 2560 字节载荷上限。
7. **6 端真实闭环与 Schema 迁移缺口**：Terminal 缺少 iOS 宿主难以证明无耦合 6 端对等；SQLDelight 缺少显式 `.sqm` 与 `verifyMigrations` 验证；`package.yml` 缺少按产品隔离构建的能力。

## 决策

### 1. 构建物唯一命名、产品家族隔离与严格单产品宿主规则
- **Gradle 组件身份**按产品域区分。`:products:<领域>:<模块>` 的 `group` 取 `io.github.jiangwz.krossforge.products.<领域>`。例如 Explorer 的 `domain` 坐标为 `io.github.jiangwz.krossforge.products.explorer:domain`。这让 Gradle 可以同时解析两个产品的同名子模块，也为 Wasm KLib 提供独立的 `unique_name`。
- **构建产物命名**由 Convention Plugin 按项目路径生成。例如 Explorer 的 JVM 归档与 Kotlin 模块元数据使用 `krossforge-products-explorer-domain` 前缀。Native 与 Wasm KLib 的 `unique_name` 均统一包含组名与产物名（`Wasm` 经 `-Xir-module-name` 显式对齐），确保同一模块的多目标 `.klib.api` 头信息一致。各模块自己构建目录中的 Native `short_name` 可同为 `domain`。对外入口仍为 `krossforge.js` 和 `KrossForgeShared.framework`。
- **产品家族隔离**：`:products:<领域>:app` 归入 `Layer.PRODUCT(family = <领域>)`；`:products:showcase` 绑定 `explorer` 产品域。产品装配层只能依赖 Foundation 与自身所属 `family` 的 `Domain`/`Data`。
- **单产品客户端宿主**：`Layer.APP_CLIENT` 仅允许依赖 Foundation 与**单个** `Layer.PRODUCT` 模块，禁止直连任何 `Domain`/`Data`；`ArchitectureRules` 新增 `CLIENT_PRODUCT_ISOLATION` 检查，禁止同一客户端宿主同时装配多个产品。

### 2. Foundation Core 零产品默认值与多槽位安全存储约束
- **偏好存储兼容**。JVM 节点路径总长最多 128 个字符，每段最多 80 个字符。Web 新键使用 `:namespace:key`，命名空间禁止冒号。产品通过 `legacyKeyGroups` 显式声明独占的旧键分组。Explorer 保留 `krossforge.showcase.*` 和 `krossforge.explorer.*`，Terminal 保留 `krossforge.terminal.targets.*`。读取、写入、删除和整组清理均遵循同一边界。新产品使用默认的新键格式。
- **地址与凭据一致性**。编辑页将用户确认的目标快照传给 `setToken(endpoint, token)`。若同一 UUID 的地址已变化，仓库拒绝保存。改址前读取旧槽位快照，目标写入成功后按快照条件清理旧凭据。探测结果在 SQLite 事务或 Web 同源锁内核对 UUID 与 URL，匹配后才追加历史。
- **强制显式身份与命名校验**：移除 `:foundation:core:preferences`（`createAppPreferences` 须显式传入通过字符集/分段校验的 `name` 或 `namespace`）与 `:foundation:core:security`（`createSecureStorage` 须显式传入 `service`、`account` 及 JVM 端 `MacKeychainIdentity`）的一切 Showcase 默认值与默认常量。Showcase 历史标识符由 `:products:explorer:data` 显式传入，兼容既有本地缓存与密钥槽位。
- **多目标凭据规范**（Terminal 起用）：按目标稳定 UUID 分配 `account = "endpoint-<uuid>"`（重命名目标不影响凭据键）；删除目标前须先清理对应槽位（密钥库锁定时需提示风险）；单个 Token 限制不超过 `512` 字节 UTF-8（确保远低于 Windows `CredWriteW` `2560` 字节限制）。

### 3. 抽离 UI 无关的应用壳层模块 `:foundation:presentation:appframe`
- 将 `ThemeMode`、`LanguageMode`、`AppLanguage`、`LocalAppLanguage`、`systemLanguageTag`、`baseStringResources`、`localizedResource`、`scopedStringResource`、`AppTextResourceState` / `rememberPreparedTextResources`（含 Web 预读状态机及异常转降级信号）与 `AppStartupSession` / `Modifier.reportFirstDraw` 提取为严格启用 `explicitApi()` 的 `:foundation:presentation:appframe`（全仓库达到 11 个主模块）。
- `:products:showcase` 对外保留 `ShowcaseStartup`、`ShowcaseTextResourceState` 等兼容类型别名，确保现有宿主无破坏性升级；后续 `:products:terminal:app` 与 `Workbench` 直接组合 `appframe`。

### 4. Terminal 产品形态与 HTTP(S) 安全诊断边界（Phase 1-2）
- 打造与 Explorer 零耦合的 **Terminal（设备与服务连接诊断终端）**：1 个本机终端网络态卡 + 可编辑监控目标列表与 50 条历史巡检记录。
- **受控探活策略**：仅探测用户显式录入的目标 URL；公网目标强制 `https://`，仅对 `localhost`、`127.0.0.1`、`[::1]` 及 RFC 1918 / ULA / Link-Local 私网地址显式放行 `http://` 调试；非 Web 端禁用自动跳转（`followRedirects = false`，防止跳转泄露 `Bearer Token` 与 SSRF）、使用 `HEAD` 或带 `Range: bytes=0-1023` 的 `GET` 且流式读取只消费响应头即取消未读正文、并在非 Web 引擎中对 `localhost`/私网地址绕过系统代理；收到 `401` 仅清除当前受影响目标的 `endpoint-<id>` 凭据槽位；严格分离 `HostNetworkStatus` 与正交 `EndpointProbeStatus`（`Connected / Degraded / Unreachable / ServerError / AuthFailed / Unknown`），浏览器 Fetch 抛出不透明错误时记为 `Unknown` 且结合 `HostNetworkStatus` 向用户提示 CORS/TLS/不可达可能。
- **完整 6 端宿主要求**：除 `:apps:terminal{Android,Desktop,Web}App` 外，新增轻量 Xcode 宿主 `apps/terminalIosApp` 链接 `:products:terminal:app` 导出的静态 `KrossForgeTerminalShared`（保留 `-lsqlite3` 与本地忽略 `Signing.local.xcconfig` 规则），与桌面/移动/Web 真机共同验收。

### 5. Schema 演进、API 黄金基线与多产品 CI（Phase 1 / 3）
- **SQLDelight 迁移验证**：`TerminalDatabase` 自首个版本即维护 `1.sqm` 与 `verifyMigrations = true`，在 `v1 -> v2`（`notes` 字段）演进时执行真实 Schema 迁移回归测试。
- **Foundation 二进制兼容保护**：Phase 3 使用 Kotlin 2.4.21 内置 `abiValidation` 为 5 个 Foundation 模块（`:foundation:core:{logging,preferences,security}` 与 `:foundation:presentation:{appframe,designsystem}`）生成黄金 `.api` 基线并接入 `./gradlew qualityCheck`。`keepLocallyUnsupportedTargets` 设为 `false`。缺少两个 Apple 目标时，按旧基线推断可能把 Wasm 专属的 `createAppPreferences`、`createSecureStorage` 提升为公共 API，因此检查与更新都必须在可生成完整目标 ABI 的环境执行。
- **工作流扩展**：`package.yml` 增加 `product` 选择入参（`showcase | terminal | all`），`ci.yml` 与 `platforms.yml` 覆盖 Terminal 全目标测试。

## 后果

### 正面收益
- 多产品模块在编译器、打包产物（JAR / KLib / `.kotlin_module`）及运行时存储槽位三层完全隔离，杜绝隐式碰撞。
- Showcase 已通过 `:foundation:presentation:appframe` 复用三语作用域、Web 预读恢复与首帧日志协调。Terminal 作为第二个生产调用方的验收安排在 Phase 2 至 Phase 4。
- 为 V1.1 `Workbench`（AI / LLM 接口工作台）提供了零改 Foundation 黄金基线的标准接入路径。

### 风险与约束
- Phase 0-3 期间不得在 `apps/` 侧引入跨产品汇总容器；若确需聚合入口，未来须新增独立 ADR 评审。
- 本 ADR 仅约束 Terminal 探活为轻量健康检查，不扩展通用抓包、任意脚本执行或持久化明文凭据能力。
