"""用真实 Gradle 任务验证 Foundation ABI，仅修改临时副本。"""

import argparse
import shutil
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[1]
# Kotlin 2.4.21 的测试开关，仅用于模拟 KLib 目标不完整的宿主。
MISSING_APPLE = "-Pkotlin.internal.abi.validation.klib.targets.disabled.for.testing=iosArm64,iosSimulatorArm64"
MODULES = ("core:logging", "core:preferences", "core:security", "presentation:appframe", "presentation:designsystem")


def copy_project(dest):
    paths = subprocess.check_output([
        "git", "ls-files", "-co", "--exclude-standard", "-z", "--",
        "gradlew", "gradlew.bat", "gradle", "gradle.properties", "*.gradle.kts",
        "build-logic", "config", "foundation", "products", "apps",
    ], cwd=ROOT)
    for name in paths.decode().split("\0"):
        source = ROOT / name
        if source.is_file() and not source.is_symlink():
            (dest / name).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, dest / name)


def baselines(project):
    return {p.relative_to(project): p.read_bytes() for p in project.glob("foundation/*/*/api/**/*.api")}


def verify(project, offline):
    def gradle(*tasks, failure=None):
        command = ["./gradlew", "--console=plain", "--max-workers=4", *tasks]
        if offline:
            command.append("--offline")
        result = subprocess.run(command, cwd=project, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        if failure is None:
            ok = result.returncode == 0
        else:
            ok = result.returncode != 0 and failure in result.stdout
        if not ok:
            print(result.stdout[-4000:])
            raise AssertionError(f"{tasks} 预期 {failure or '成功'}，实际退出码 {result.returncode}")
        print("通过", *tasks, flush=True)

    original = baselines(project)
    gradle(*(f":foundation:{module}:checkKotlinAbi" for module in MODULES))
    gradle(*(f":foundation:{module}:updateKotlinAbi" for module in MODULES))
    if baselines(project) != original:
        raise AssertionError("完整目标重新生成的基线与仓库不一致")
    for module in ("preferences", "security"):
        for task in ("updateKotlinAbi", "checkKotlinAbi"):
            gradle(f":foundation:core:{module}:{task}", MISSING_APPLE, failure="not supported by host compiler")
            if baselines(project) != original:
                raise AssertionError(f"{module} 缺少 Apple 目标时改写了 ABI 基线")

    logger = next(project.glob("foundation/core/logging/src/commonMain/**/AppLogger.kt"))
    source = logger.read_text()
    logger.write_text(source + "\ninternal fun internalAbiProbe(): Unit = Unit\n")
    gradle(":foundation:core:logging:checkKotlinAbi")
    logger.write_text(source.replace("fun AppLogger.debug(", "fun AppLogger.renamedDebug("))
    gradle(":foundation:core:logging:checkKotlinAbi", failure="ABI check failed")
    logger.write_text(source)

    wasm = next(project.glob("foundation/core/preferences/src/wasmJsMain/**/AppPreferences.wasmJs.kt"))
    wasm.write_text(wasm.read_text() + "\npublic fun wasmAbiProbe(): Unit = Unit\n")
    gradle(":foundation:core:preferences:checkKotlinAbi", failure="ABI check failed")
    if baselines(project) != original:
        raise AssertionError("检查任务改写了 ABI 基线")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    with TemporaryDirectory(prefix="krossforge-abi-") as temp:
        copy_project(Path(temp))
        verify(Path(temp), args.offline)
