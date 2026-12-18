# ADR 0002：局部语言资源与宿主平台副作用

- 状态：接受
- 日期：2026-11-17
- 范围：V0.1 架构审查修正；补充 ADR 0001，不增加模块或升级依赖

## 背景

初版中英切换将每个 `ShowcaseApp` 的 saveable 语言选择映射为全局平台修改：Android/JVM 调用 `Locale.setDefault`，iOS 写入持久化 `AppleLanguages`，Web 覆盖 Navigator 属性。局部状态与全局副作用的生命周期不一致；Android 的 System 还使用首次语言快照，整页 `key(language)` 重建会丢失滚动状态。

另外，应用内主题没有同步 Android 系统栏；Web 在 JS load 时移除启动提示，而默认 `ComposeViewport` 又会清空 body。这些均是平台边界问题，不需要增加 Domain、Data、DI 或 MVI 框架。

## 决策一：显式的根节点语言作用域

1. 保留当前 CMP 1.12.2 和 Compose Resources，不引入第三方 i18n 库。
2. 该版本未公开可覆盖局部语言的 ResourceEnvironment provider，且其环境构造器、资源 item 等实现为 internal；不通过反射、不可见 API 抑制或复制解析器绕过。
3. 英文基准键放 `composeResources/values/strings.xml`；中文和日文分别放同目录 `strings-zh.xml`、`strings-ja.xml`，键使用 `zh_`、`ja_` 前缀。它们都是无语言 qualifier 的资源，文件名本身不代表语言限定，资源语言由代码显式选择。
4. `ShowcaseApp` 从用户选择和宿主语言计算有效 `AppLanguage`，通过 `LocalAppLanguage` 提供给子树；`appStringResource` 先调用 `localizedResource`，再交给标准 `stringResource` 加载、缓存和格式化。不以语言为 key 重建页面。
5. 新增共享文案必须补齐英文、中文、日文键与相同的占位符。资源映射和 Web 基准键过滤共用 `AppLanguage` 声明的前缀；测试检查键集合和映射，不悄悄回退掩盖漏译。当前仅处理已使用的字符串，不预建 plurals / 图片本地化框架。
6. 非 Composable 路径须显式使用 `getString(localizedResource(resource, language), ...)`；普通 `stringResource` / `getString` 不会自动读取 `LocalAppLanguage`。不要以同名 import 隐藏这一边界。

语言选择归属于当前 Showcase 根节点，独立 Composition 互不修改语言。当前宿主各只有一个应用根，无需进程级单例或 DI。未来若要求跨窗口统一偏好，由产品组合根共享状态；若要求窗口独立语言，可继续使用局部资源选择。

该选择只影响项目共享文案，不自动改变原生控件、系统授权弹窗、日期/数字格式、布局方向、宿主标题或 Launcher 名称。语言选择与其他 UI 状态保持现有 saveable 语义，不新增长期持久化，也不写入平台语言设置。

## 决策二：平台只读宿主语言

- **Android**：读取当前 `LocalConfiguration.locales`，配置变化触发重组；不缓存首次语言，不改 `Locale` 或 Resources。
- **iOS**：读取 `NSLocale.preferredLanguages`，监听 locale 与应用重新激活通知；在主队列更新状态，退出 Composition 时移除 observer token。不写 `AppleLanguages`，也不擅自删除来源未知的既有系统/应用偏好。
- **Web**：读取 Navigator 首选语言，监听原生 `languagechange`，退出时释放同一个 listener；不覆盖浏览器属性或伪造语言事件。
- **JVM**：重组/窗口焦点变化时重读 `Locale.getDefault()`。运行中的 JVM 不保证自动接收 OS 语言变化，因此 System 的契约是当前 JVM 宿主默认语言，不承诺操作系统设置的实时传播。

支持英文、中文与日文。宿主语言主标签 `zh` 使用简体中文，`ja` 使用日文，其余回退英文。手动 English / 中文 / 日本語不受后续宿主语言变化覆盖；返回 System 时使用当前可读的宿主语言。

## 决策三：系统栏由 Android 宿主拥有

共享入口计算有效 `darkTheme`，在 `SideEffect` 中通过默认可选参数 `onDarkThemeChanged` 通知宿主。通知可能随 Composition 提交重复，宿主应幂等；不在渲染过程中修改 Window，也不让 Design System 引入 Android API。

Android 宿主维护最新有效主题，以固定 `SystemBarStyle.auto` 的 detectDarkMode 闭包读取该值；主题改变时重新应用 edge-to-edge。Activity 1.13.0 的配置监听保留首次 setup 闭包，不能捕获初始布尔值。保留 API 24/25 的导航栏深色 scrim fallback 与 API 29+ 系统对比度保护。

## 决策四：Web 启动状态由宿主拥有

- Compose 仅挂载到 `#app`；Loading、失败提示和整页刷新入口是其兄弟节点，不会被 Compose 清空。
- bootstrap 管理 Loading → Ready / Failed。当前语言全部文案预读成功，应用获得非零布局并等待下一帧后通知 Ready；JS 文件 load 不表示 Wasm、Skiko 或 UI 已就绪。
- JS 下载失败、启动期同步异常和未处理的 Promise rejection 显示可见失败状态。基础 WebAssembly API 不存在时停止注入应用脚本；WasmGC 等能力由实际初始化结果判断，不用浅层检测冒充完整兼容性保证。
- 失败后迟到的 ready 不覆盖 Failed；用户整页刷新重试，不在半初始化运行时上重复创建应用。Ready 后移除启动错误监听，不把运行期异常改称启动失败，也不吞浏览器原始诊断。
- 图片、favicon 等非关键资源错误不直接判为启动失败。不使用超时猜测应用成功/失败。

### 后续补充：文案资源门禁与语言声明

CMP Web 的 `stringResource` 会在内部捕获资源异常，因此不能仅依赖全局错误监听。Web 实现使用公开的 suspend `getString` 全量预读当前语言资源，提供 Loading / Ready / Failed、原地重试和最后成功语言快照。初次失败不展示空白页面；切换失败保留旧文案与 UI 状态。`LaunchedEffect` 以语言/重试请求为 key，取消异常继续传播，并在提交前检查取消，避免旧请求覆盖新选择。

共享根通过显式 `onTextResourceStateChanged` 回调通知宿主当前请求、实际显示语言、阶段与重试入口；Web 负责 DOM 提示和 `#app.lang`，不修改 `html` 全局语言或 Navigator。文案加载期的提示文本由 JS 提供，不依赖失败的 `.cvr`。提示使用实际显示的语言；尚无正文时使用请求语言。切换提示占据独立布局区域，不遮挡 Compose 操作；Wasm 入口前的静态启动兜底仍为英文。Android/JVM/iOS 使用立即可用适配，不增加网络等待或文案门禁。

本阶段 Ready 包含当前语言文案预读与布局；[ADR 0003](0003-unified-app-logging.md) 后续将信号收敛到共享正文首次有效绘制，仍不保证图片/字体等所有异步资源下载完成；初版中“文案失败可能只剩空字符串”的缺口已修复。解析/部署持续失败仍应检查同批产物和缓存，不访问上游库内部缓存 API。

## 取舍与验证

显式资源键牺牲了按目录 qualifier 自动选择语言的便利，换来无全局副作用、可测试的作用域和固定工具链下的可靠行为。它只服务 Showcase 的共享语言资源，不作为 Foundation 通用 i18n 框架。未来 CMP 有公开局部语言环境 API 后，可用回归测试保护语义再替换适配层。

共享语言与资源映射测试、Android 动态配置/系统栏/滚动测试、Node 启动状态测试及实际 Chrome 正常/故障路径已补充。平台编译、实际数量、上游日志及 iOS/Windows/Linux 缺口见 [验证记录](../platform-support/v0.1-validation.md)，本 ADR 不替代跨平台验收。
