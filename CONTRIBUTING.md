# 贡献指南

提交前阅读 [AGENTS.md](AGENTS.md)、[安全说明](SECURITY.md) 和[构建与测试](docs/guides/build-and-test.md)。配置 GitHub 提供的隐私邮箱，核对 Git 作者与提交者身份，避免在提交说明和签名中携带个人邮箱。不要从私有历史合并、镜像推送或导入旧标签。

创建或更新公开 PR 前，请在 [GitHub 邮箱设置](https://github.com/settings/emails)确认已开启 **Keep my email addresses private**。本地 Git 身份只控制本地提交，GitHub 生成的试合并提交也会接受历史扫描。事后开启此选项不会改写已有提交。

## 本地检查

安装 Python 3 和 [Gitleaks 8.30.1](https://github.com/gitleaks/gitleaks/releases/tag/v8.30.1)，核对对应平台发布包的校验值。将可执行文件放入 PATH。在仓库根目录运行以下命令。

```sh
python3 -B .github/scripts/test_privacy.py
python3 -B .github/scripts/check_privacy.py --identity
./gradlew qualityCheck
```

提交前检查使用 Git 暂存区，修改后需重新暂存再检查。按序号定位暂存文件时使用 `git ls-files | nl -ba`，仅在本地查看。检查报告不得带有真实命中值。继续执行受影响平台的构建和测试。

首次接入请先检查已有 hooks 配置并审阅脚本。没有自定义 hooks 时可按仓库启用 `git config --local core.hooksPath .githooks`。有自定义 hooks 时将三个钩子并入原流程，避免覆盖。合并 `pre-push` 时须为扫描脚本保留 Git 提供的完整标准输入。

- `pre-commit` 检查暂存内容和身份，`commit-msg` 检查身份与正文。
- `pre-push` 逐项检查本次推送的本地和远端引用名、附注标签链、目标提交及其全部祖先。未推送的暂存内容和无关引用不参与检查。仅删除引用或没有更新时没有新对象要检查。
- 在完整仓库运行 `python3 -B .github/scripts/check_privacy.py --history` 可审计暂存区、`HEAD` 和所有本地引用可达的历史，包括 T3 自动快照。Privacy 工作流继续执行此项审计，范围以 CI 检出的引用为准。

若只有全量审计命中，先核实相关对象的可达范围。显式推送快照、通过标签指向它或将它合入待推送分支，都会触发检查。不要删除快照、跳过钩子或放宽规则来消除命中。提交身份及署名使用 GitHub 隐私邮箱，历史检查仅对 GitHub 生成的固定服务提交者保留例外。
