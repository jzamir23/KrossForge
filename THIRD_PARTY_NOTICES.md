# 第三方材料与依赖

本清单针对源代码快照。KrossForge 自有源码的 [Apache License 2.0](LICENSE) 不改变第三方材料的原有许可。品牌图形另见[品牌资源说明](BRANDING.md)。

## 随源码提供的上游文件

| 文件 | 来源与条款 |
|---|---|
| [gradlew](gradlew) 与 [gradlew.bat](gradlew.bat) | Gradle Wrapper 启动脚本，保留上游版权声明与 Apache-2.0 许可头。 |
| [gradle-wrapper.jar](gradle/wrapper/gradle-wrapper.jar) | 内含 Gradle Wrapper 和 Gradle CLI 类，许可文本见包内 `META-INF/LICENSE`。JAR 的 SHA-256 匹配 [Gradle 9.1.0 发布校验值](https://gradle.org/release-checksums/#9.1.0)。 |

[Wrapper 配置](gradle/wrapper/gradle-wrapper.properties) 指定下载 Gradle 9.5.0，并单独校验发行包。此源代码快照未包含完整 Gradle 发行包。参见 [NOTICE](NOTICE)。

## Workbench Web 字体

Workbench Web 随包提供 [Noto Sans SC Regular 2.004](apps/workbenchWebApp/src/wasmJsMain/resources/fonts/NotoSansSC-Regular.woff2)，原样取自 [Google Fonts 的 WOFF2 文件](https://fonts.gstatic.com/s/notosanssc/v41/k3kCo84MPvpLmixcA63oeAL7Iqp5IZJF9bmaG9_FnYlNbPzT3HI.woff2)。字体的版权声明及 SIL Open Font License 1.1 [许可原文](apps/workbenchWebApp/src/wasmJsMain/resources/fonts/NotoSansSC-OFL.txt)来自 [Google Fonts 源码仓库](https://github.com/google/fonts/blob/ba5b6e57f9ba58c967fbe54dafb5eaa12fcc77c9/ofl/notosanssc/OFL.txt)。分发时保留 `fonts/` 下的字体和许可文件。

## 构建时解析的依赖

[版本目录](gradle/libs.versions.toml) 声明库和 Gradle 插件，[Wasm 锁文件](kotlin-js-store/wasm/yarn.lock) 固定 JavaScript 工具依赖。版本声明与锁文件不授予第三方软件的使用权。请以实际解析版本的许可和通知为准。

- [JNA 5.19.1](https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.19.1/jna-5.19.1.pom) 的 POM 列出 Apache-2.0 与 LGPL-2.1-or-later。桌面分发需按所采用的授权及实际打包内容核对。
- [ktlint CLI 1.8.0](https://repo.maven.apache.org/maven2/com/pinterest/ktlint/ktlint-cli/1.8.0/ktlint-cli-1.8.0.pom) 的 POM 标注 MIT，[JUnit 4.13.2](https://repo.maven.apache.org/maven2/junit/junit/4.13.2/junit-4.13.2.pom) 标注 Eclipse Public License 1.0。两者分别用于静态检查和测试。
- Gradle、Android SDK、JDK、Xcode、Gitleaks 与 GitHub Actions 工具由构建环境提供或单独获取。

分发 APK、桌面安装包、iOS 应用或 Web 产物前，还需按目标平台核对传递依赖、原生库、运行时、字体和打包资源，附上适用的许可证及通知。本清单不替代发布包的逐项核对。

## 参考材料

[历史需求文档](docs/architecture/requirements-v1.0.md)不在本项目的 Apache-2.0 源码授权范围内。原始需求附带的 OmniFrame 参考规范未随本快照分发。[架构评审](docs/architecture/omniframe-review.md) 记录本项目对该参考方案的取舍，不表示已经取得对应源码或再分发授权。
