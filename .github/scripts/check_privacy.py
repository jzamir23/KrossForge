"""检查即将提交的 Git 对象。只输出规则和文件序号，不回显命中内容。"""

import argparse
import hashlib
import ipaddress
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

MANIFEST = ".github/scripts/binary-sha256.json"
WORKBENCH_FONT = "apps/workbenchWebApp/src/wasmJsMain/resources/fonts/NotoSansSC-Regular.woff2"
BLOCKED = re.compile(
    r"(?i)(?:^|/)(?:\.env(?:\..*)?|local\.properties|signing\.local\.xcconfig|"
    r"key\.properties|google-services\.json|GoogleService-Info\.plist|id_(?:rsa|ed25519|ecdsa|dsa)(?:[_-][^/]+)?|"
    r"\.pypirc|\.aws/(?:credentials|config)|\.ssh/(?:config|config\.d/.+|known_hosts)|\.kube/config(?:\.ya?ml)?|"
    r".*\.(?:cer|crt|pem|jks|keystore|p12|pfx|key|p8|mobileprovision|provisionprofile|ovpn|kdbx|mobileconfig|"
    r"(?:sqlite3?|db)(?:-wal|-shm|-journal)?|log|har|hprof|xcuserstate|apk|ipa|aab)|"
    r"\.gitleaks(?:ignore|\.toml)|\.gitmodules|\.netrc|\.npmrc|\.DS_Store)$|(?:^|/)(?:xcuserdata|[^/]*\.xcuserdatad)(?:/|$)"
)
RULES = {
    "用户目录": r"(?i:(?:/Users[/]|(?-i:/home[/]))[^$/<\s]+|[a-z]:[\\/]+Users[\\/]+[^%$<\s]+)",
    "设备标识": (
        r"(?ai)\b[0-9a-f]{8}-(?:[0-9a-f]{16}|(?:[0-9a-f]{4}-){3}[0-9a-f]{12})\b"
        r"|(?:\bid\s*=|UDID|设备\s*ID|--device|-u\b)\s*[=：:]?\s*[\x60'\"]?[a-f0-9]{40}\b"
        r"|\b[0-9a-f]{40}\b(?=\s+-allowProvisioning)"
    ),
    "Android 序列号": r"(?i)(?:ANDROID_SERIAL\s*=\s*|adb\s+-s\s+)['\"]?(?!emulator-\d+\b)[a-z0-9._:-]{5,}",
    "签名团队": (
        r"(?ai)(?:\b(?:APPLE_)?TEAM_ID\b|\bDEVELOPMENT_TEAM(?:\[[^\]]+\])?|\bTeam(?:\s*ID)?\b|(?:签名|开发)团队(?:\s*ID)?"
        # 中文简写后无分隔符时需包含数字或采用全大写，避免把英文说明当成 ID。
        r"|团队\s*ID(?=\s*(?:[=:：\x60'\"]|[a-z]{0,9}\d|(?-i:[A-Z]{10})\b)))"
        r"\s*[=:：]?\s*[\x60'\"]?\b[a-z0-9]{10}\b"
        r"|Apple (?:Development|Distribution)\s*[:：][^\n(（]{0,150}[(（][a-z0-9]{10}[)）]"
    ),
    "专用地址": r"(?ai)\b(?:[\w.-]+\.chatgpt\.site|ccarenv_b64_\w+|[\w.-]+\.ts\.net)\b",
    "私钥": r"-----BEGIN (?:[\w ]+ )?PRIVATE KEY-----",
    "内嵌认证": r"(?ai)\b[a-z][a-z0-9+.-]*://[^\s/?#@'\"]+@",
}
# 逐项检查设备括号内的说明。允许多个硬件、版本或运行环境，不能只看首项。
DEVICE_NOTE = re.compile(
    r"(?i)(?:iPhone|iPad|iMac|MacBook|Mac (?:Studio|mini|Pro)|Pixel|Galaxy)(?![A-Za-z])"
    r"[A-Za-z0-9 +.-]{0,32}[\x60 ]*[（(]([^()（）\r\n]{1,160})(?=[()（）\r\n]|$)"
)
PUBLIC_DETAIL = re.compile(
    r"(?i)(?:(?:iOS|iPadOS|macOS|Android|API)\s+\d+(?:\.\d+)*|M\d+(?: (?:Pro|Max|Ultra))?"
    r"|Apple Silicon|20\d{2}|\d{1,2}(?:\.\d+)?-inch|模拟器|真机|Simulator|Emulator)"
)
DEVICE_FIELD = re.compile(
    r"(?i)(?:设备名(?:称)?|主机名|(?<![a-z0-9_])(?:device_?name|computerName|hostname))"
    r"""["']?[ \t]*(?::[ \t]*(?-i:String)\??[ \t]*(?==))?([:：=])[ \t]*(["'\x60]{0,3})[ \t]*([\w.-]+)"""
)
LOCAL_HOST = re.compile(
    r"(?ai)(?<![\w.-])(?:\w[\w-]{0,62}\.){1,32}(?:local|lan|internal|localdomain|home\.arpa)(?![\w-]|\.[\w-])"
)
EMAIL = re.compile(r"(?ai)[\w.+-]{1,128}@([\w.-]+\.[a-z]{2,})\b")
IPV6 = re.compile(r"(?ai)(?<![\w:])(?:f[cd][0-9a-f]{2}|fe[89ab][0-9a-f]):[a-f0-9:]{1,39}")
IP = re.compile(r"(?<![\d.])(?:\d{1,3}\.){3}\d{1,3}(?![\d.])")
NETWORKS = [ipaddress.ip_network((n, bits)) for n, bits in (
    (0x0A000000, 8), (0xAC100000, 12), (0xC0A80000, 16), (0x64400000, 10), (0xA9FE0000, 16),
)]


def git(*args, stdin=None, env=None):
    # 本地替换引用不应改变待发布对象的内容或祖先关系。
    return subprocess.check_output(["git", "--no-replace-objects", *args], input=stdin, env=env)


def has_device_alias(text):
    for note in DEVICE_NOTE.finditer(text):
        parts = re.split(r"[,，/、]", note[1])
        if any(not PUBLIC_DETAIL.fullmatch(part.strip(" \t\x60'\"")) for part in parts):
            return True
    for field in DEVICE_FIELD.finditer(text):
        separator, quote, value = field.groups()
        if quote:
            # 占位值必须完整匹配，不能放过同前缀的真实名称。
            if value == "placeholder" and text.startswith(quote, field.end()):
                continue
        else:
            # 仅在声明和具名实参里识别未加引号的类型或表达式。
            prefix = text[max(0, field.start() - 100):field.start()]
            if re.search(r"(?:\b(?:val|var)|\w+\((?:[^()]*,)?)\s*\Z", prefix):
                if separator == ":" and value == "String":
                    continue
                if separator == "=" and re.fullmatch(r"[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*", value):
                    continue
        return True
    return False


def has_local_host(text):
    # 仅跳过代码位置的标识符，字符串、注释及同一行的其他主机仍逐个检查。
    for host in LOCAL_HOST.finditer(text):
        before = text[max(0, host.start() - 160):host.start()]
        after = text[host.end():host.end() + 24]
        if re.search(r"(?m)^[ \t]*(?:package|import)[ \t]+\Z", before) and re.match(r"(?:$|[\s;])", after):
            continue
        if re.search(r"(?m)^[ \t]*@(?:get:|field:)?\Z", before) and host[0].endswith(".Internal"):
            continue
        if host[0].endswith((".local", ".internal")):
            if re.search(r"(?m)^[ \t]*(?:val|var)[ \t]+\w+[ \t]*=[ \t]*\Z", before):
                continue
            if before.endswith("\x60") and re.match(r"\x60[ \t]+(?:package\b|包)", after):
                continue
        return True
    return False


def findings(text, path=""):
    if path.endswith(".klib.api"):
        text = re.sub(r"\|\w+@(?:androidx\.compose\.ui\.Modifier|io\.github\.jiangwz\.krossforge\.core\.logging\.AppLogger)\(", "", text)
    if path.endswith("/TerminalDatabaseTest.kt"):
        text = text.replace("35a32806" "-ea6b-4858-b9f2-4e1f06e366c0", "")
    if path.startswith("products/terminal/") and "/commonTest/" in path and path.endswith("/EndpointTest.kt"):
        for synthetic in ("a", "a\\\\"):
            text = text.replace('"https:' + '//' + synthetic + '@b"', "")
    for name, rule in RULES.items():
        if re.search(rule, text):
            yield name
    if has_device_alias(text):
        yield "设备别名"
    if has_local_host(text):
        yield "专用地址"
    for domain in EMAIL.findall(text):
        if domain.lower() not in ("users.noreply.github.com", "example.com", "example.org", "example.invalid"):
            yield "邮箱"
            break
    for value in IP.findall(text) + IPV6.findall(text):
        try:
            ip = ipaddress.ip_address(value)
        except ValueError:
            continue
        if value == "10.0.2.2":
            continue
        # 仅允许端点测试中核实过的合成地址，其他路径和同文件新地址仍检查。
        if path.startswith("products/terminal/") and "/commonTest/" in path:
            samples = {
                "EndpointTest.kt": (0x0A010203, 0xAC1F0001, 0x64400001, 0xC0A80101, 0xA9FE0101,
                                    (0xFD12 << 112) + 10, (0xFEBF << 112) + 0xABCD),
                "TerminalStateTest.kt": (0xC0A80101, (0xFD00 << 112) + 1),
                "EndpointProbeTest.kt": (0xC0A80103, (0xFD01 << 112) + 5),
            }
            if int(ip) in samples.get(Path(path).name, ()):
                continue
        if ip.version == 6 or any(ip in block for block in NETWORKS):
            yield "内网地址"


def metadata_findings(label, text):
    # 身份行比文档示例严格。历史合并只特许 GitHub 固定服务提交者。
    header, separator, body = text.partition("\n\n")
    checked = []
    for line in header.splitlines():
        if label == "identity" or (
            (label.startswith("commit-") or label == "tag")
            and line.startswith(("author ", "committer ", "tagger "))
        ):
            if label.startswith("commit-") and re.fullmatch(
                r"committer GitHub <noreply@github\.com> \d+ [+-]\d{4}", line
            ):
                continue
            if not re.fullmatch(r"[^<>]+ <[^<>\s@]+@users\.noreply\.github\.com>(?: \d+ [+-]\d{4})?", line):
                yield "Git 身份"
        checked.append(line)
    content = "\n".join(checked) + separator + body
    # 常见署名要求完整隐私邮箱，其他带邮箱的 *-by 字段也不能绕过身份检查。
    for trailer in re.finditer(r"(?im)^[ \t]*([a-z0-9-]+-by|cc|on-behalf-of)[ \t]*:[ \t]*(.*)$", content):
        key, value = trailer[1].lower(), trailer[2]
        if key == "on-behalf-of":
            value = re.sub(r"^@[\w.-]+[ \t]+", "", value)
        if key not in ("co-authored-by", "signed-off-by", "reviewed-by", "acked-by",
                       "tested-by", "reported-by", "suggested-by", "helped-by") and "@" not in value:
            continue
        if not re.fullmatch(r"[^<>@]*<[^<>\s@]+@users\.noreply\.github\.com>\s*", value):
            yield "署名邮箱"
    yield from findings(content)


def check(path, data, allowed):
    if BLOCKED.search(path) and not (path in (
        "products/terminal/data/src/commonMain/sqldelight/databases/1.db",
        "products/workbench/data/src/commonMain/sqldelight/databases/1.db",
    ) and path in allowed and data.startswith(b"SQLite format 3\0")):
        yield "本机文件"
    yield from findings(path)
    if path == WORKBENCH_FONT:
        # 仅接收已审查的 TrueType WOFF2，核对文件头、声明长度及清单指纹。
        if (len(data) <= 48 or not data.startswith(b"wOF2\x00\x01\x00\x00")
                or int.from_bytes(data[8:12], "big") != len(data)):
            yield "字体格式错误"
        elif path not in allowed:
            yield "未经审查的二进制"
        elif hashlib.sha256(data).hexdigest() != allowed[path]:
            yield "二进制指纹变化"
        return
    if path in allowed and b"\0" in data and path.endswith((".png", ".ico", ".icns", ".webp", ".jar", ".db")):
        if hashlib.sha256(data).hexdigest() != allowed[path]:
            yield "二进制指纹变化"
        return
    try:
        text = data.decode()
    except UnicodeDecodeError:
        yield "未经审查的二进制"
        return
    if "\0" in text:
        yield "未经审查的二进制"
    yield from findings(text, path)


def outgoing_refs(lines):
    # 同时检查远端分支名和显式推送的本地对象，后者可能没有任何本地分支引用。
    for line in lines:
        fields = line.rstrip("\n").split(" ")
        if len(fields) != 4 or not all(fields):
            raise SystemExit("无效的推送对象")
        local, oid, remote, old = fields
        if (len(oid) not in (40, 64) or len(old) != len(oid)
                or not re.fullmatch(r"[a-f0-9]+", oid + old)
                or (local == "(delete)") != (oid == "0" * len(oid))):
            raise SystemExit("无效的推送对象")
        if local != "(delete)":
            yield local + " " + remote, oid


def scan(history, message, identity, updates=None):
    # 无更新或仅删除引用时没有对象要发布，不能回退到暂存区或全库检查。
    if updates is not None and not updates:
        print("没有待推送的对象")
        return
    if not shutil.which("gitleaks"):
        raise SystemExit("未找到 Gitleaks，请按 CONTRIBUTING.md 安装并加入 PATH")
    # 从索引读取清单与文件，避免未暂存修改掩盖实际提交内容。
    seen = set()
    issues = []
    with tempfile.TemporaryDirectory() as work:
        root = Path(work)

        def record(label, data, kind=None):
            file = root / label
            file.write_bytes(data)
            issues.extend((label, rule) for rule in set(metadata_findings(kind or label, data.decode(errors="replace"))))

        def inspect(entries, allowed):
            for entry in entries.split(b"\0"):
                if not entry:
                    continue
                meta, raw = entry.split(b"\t", 1)
                mode, second, third = meta.decode().split()
                oid = third if second == "blob" else second
                if mode not in ("100644", "100755") or (second != "blob" and third != "0"):
                    raise SystemExit("存在链接、子模块或未解决的冲突")
                path = raw.decode()
                key = (path, oid, allowed.get(path))
                if key in seen:
                    continue
                seen.add(key)
                data = git("cat-file", "blob", oid)
                issues.extend((len(seen), rule) for rule in check(path, data, allowed))
                # 独立编号防止不同提交同名文件覆盖，保留扩展名便于扫描压缩包。
                dest = root / str(len(seen))
                dest.mkdir()
                (dest / ("blob" + Path(path).suffix)).write_bytes(data)
                (dest / "filename").write_bytes(raw)

        if updates is None and (not message or history):
            inspect(git("ls-files", "--stage", "-z"), json.loads(git("show", ":" + MANIFEST)))
        if identity:
            record("identity", git("var", "GIT_AUTHOR_IDENT") + git("var", "GIT_COMMITTER_IDENT"))
        if message:
            record("message", Path(message).read_bytes())
        if history or updates:
            if git("rev-parse", "--is-shallow-repository").strip() != b"false":
                raise SystemExit("隐私检查需要完整历史")
            if history:
                record("refs", git("for-each-ref", "--format=%(refname)"))
                roots = {row.split()[1].decode() for row in git(
                    "for-each-ref", "--format=%(objecttype) %(objectname)"
                ).splitlines() if row.startswith(b"tag ")}
            else:
                roots = set()
                for i, (names, oid) in enumerate(updates):
                    record("outgoing-" + str(i), names.encode())
                    roots.add(oid)
            for i, oid in enumerate(sorted(roots)):
                while git("cat-file", "-t", oid).strip() == b"tag":
                    raw = git("cat-file", "tag", oid)
                    record("tag-" + str(i) + "-" + oid, raw, "tag")
                    oid = raw.splitlines()[0].split()[1].decode()
                if git("cat-file", "-t", oid).strip() != b"commit":
                    raise SystemExit("仅支持指向提交的推送或标签")
            # 旧式 info/grafts 也能改写父链。只对遍历进程指定隔离目录中的空路径。
            traversal = dict(os.environ, GIT_GRAFT_FILE=str(root / "no-grafts"))
            if history:
                commits = git("rev-list", "--all", "HEAD", env=traversal)
            else:
                # 从钩子给出的对象遍历全部父提交，不按远端旧值截断历史。
                tips = "".join(oid + "\n" for oid in sorted(roots)).encode()
                commits = git("rev-list", "--stdin", stdin=tips, env=traversal)
            manifests = {}
            for i, raw_oid in enumerate(commits.splitlines()):
                oid = raw_oid.decode()
                entries = git("ls-tree", "-r", "-z", oid)
                # 新图标通过审核后，旧文件仍应与对应提交的清单比对。
                manifest = next((e.split()[2] for e in entries.split(b"\0")
                                 if e.endswith(b"\t" + MANIFEST.encode())), None)
                if manifest is None:
                    raise SystemExit("历史提交缺少二进制清单")
                if manifest not in manifests:
                    manifests[manifest] = json.loads(git("cat-file", "blob", manifest.decode()))
                inspect(entries, manifests[manifest])
                record("commit-" + str(i), git("cat-file", "commit", oid))
        if not seen and not message:
            raise SystemExit("没有可检查的文件")
        env = {k: v for k, v in os.environ.items() if not k.startswith("GITLEAKS_")}
        result = subprocess.run([
            "gitleaks", "dir", "--redact=100", "--ignore-gitleaks-allow", "--no-banner",
            "--max-archive-depth", "2", "--max-decode-depth", "3", ".",
        ], cwd=root, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        if result.returncode:
            raise SystemExit("Gitleaks 未通过。请在本地使用脱敏报告排查，勿上传原始日志")
    for number, rule in issues[:30]:
        print(f"{number} · {rule}")
    if issues:
        raise SystemExit(f"发现 {len(issues)} 项待核对内容")
    print(f"隐私规则与 Gitleaks 通过，共 {len(seen)} 个文件版本" if seen else "提交身份与正文检查通过")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    scope = parser.add_mutually_exclusive_group()
    scope.add_argument("--history", action="store_true")
    scope.add_argument("--pre-push", action="store_true")
    parser.add_argument("--identity", action="store_true")
    parser.add_argument("--message")
    args = parser.parse_args()
    scan(args.history, args.message, args.identity, tuple(outgoing_refs(sys.stdin)) if args.pre_push else None)
