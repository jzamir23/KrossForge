"""只用合成输入验证隐私规则。"""

import hashlib
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

from check_privacy import check, findings, metadata_findings


class PrivacyTest(unittest.TestCase):
    def test_device(self):
        for value in ("A" * 8 + "-" + "1" * 16, "adb -s " + "test0123",
                      "ANDROID_SERIAL=" + "demo1234", "Team " + "Z" * 10,
                      "DEVELOPMENT_TEAM[sdk=iphoneos*] = " + "B" * 10):
            self.assertTrue(list(findings(value)))

    def test_network_and_identity(self):
        for value in ("100." + "90.1.1", "172." + "19.0.2", "10." + "9.0.4",
                      "/Users" + "/sample/file", "/home" + "/sample/file",
                      "C:\\Users" + "\\sample", "a@" + "company.test",
                      "fixture." + "chatgpt.site", "https:" + "//a:b@example.org"):
            self.assertTrue(list(findings(value)))

    def test_safe_examples(self):
        for value in ("ANDROID_SERIAL=\"$ANDROID_SERIAL\"", "id=$IOS_DEVICE_ID",
                      "Team $DEVELOPMENT_TEAM", "10.0.2.2", "a@users.noreply.github.com"):
            self.assertFalse(list(findings(value)))

    def test_file_policy(self):
        for name in ("local.properties", "a/Signing.local.xcconfig", ".env.production",
                     "key.P12", "keys/secret.jks", "private.db", "capture.har"):
            self.assertTrue(list(check(name, b"", {})))
        self.assertTrue(list(check("icon.png", b"\x00", {})))
        self.assertTrue(list(check("icon.png", b"\x00", {"icon.png": "bad"})))

    def test_schema_fixtures_require_exact_path_header_and_hash(self):
        sample = b"SQLite format 3\0fixture"
        digest = hashlib.sha256(sample).hexdigest()
        for product in ("terminal", "workbench"):
            path = f"products/{product}/data/src/commonMain/sqldelight/databases/1.db"
            allowed = {path: digest}
            self.assertEqual(list(check(path, sample, allowed)), [])
            self.assertIn("本机文件", check(path, sample, {}))
            self.assertIn("本机文件", check(path, b"unverified", allowed))
            self.assertIn("二进制指纹变化", check(path, sample + b"change", allowed))
            other = path.replace("1.db", "2.db")
            self.assertIn("本机文件", check(other, sample, {other: digest}))

    def test_workbench_font_requires_exact_path_header_and_hash(self):
        path = "apps/workbenchWebApp/src/wasmJsMain/resources/fonts/NotoSansSC-Regular.woff2"
        # 仅模拟 WOFF2 文件头和负载，生产文件另按人工审查的 SHA-256 核对。
        sample = b"wOF2\x00\x01\x00\x00" + (52).to_bytes(4, "big") + b"\x00\x01" + bytes(34) + b"data"
        digest = hashlib.sha256(sample).hexdigest()
        allowed = {path: digest}
        self.assertEqual(list(check(path, sample, allowed)), [])
        self.assertEqual(list(check(path, sample, {})), ["未经审查的二进制"])
        self.assertIn("二进制指纹变化", check(path, sample[:-1] + b"x", allowed))
        for other in (path.replace("workbenchWebApp", "webApp"), path.replace("SC-", "JP-")):
            with self.subTest(other=other):
                self.assertIn("未经审查的二进制", check(other, sample, {other: digest}))
        header_only = sample[:8] + (48).to_bytes(4, "big") + sample[12:48]
        for invalid in (b"not a font", b"wOFF" + sample[4:], b"wOF2OTTO" + sample[8:],
                        header_only, sample[:28], sample + b"x"):
            with self.subTest(size=len(invalid)):
                self.assertEqual(list(check(path, invalid, {path: hashlib.sha256(invalid).hexdigest()})),
                                 ["字体格式错误"])

    def test_test_data_exception_is_narrow(self):
        path = "products/terminal/domain/src/commonTest/kotlin/EndpointTest.kt"
        self.assertFalse(list(findings("10." + "1.2.3", path)))
        self.assertTrue(list(findings("10." + "1.2.4", path)))
        self.assertTrue(list(findings("10." + "1.2.3", "README.md")))

    def test_device_alias_and_chinese_boundaries(self):
        for value in ("iPhone 13 Pro" + "（\x60Sample\x60，iOS 26.4）",
                      "设备名" + "：sample-phone", "邮箱a@" + "company.test地址",
                      "设备" + "a" * 8 + "-" + "0" * 16 + "完成",
                      "设备" + "a" * 8 + "-1234-1234-1234-" + "0" * 12 + "完成",
                      "服务foo." + "chatgpt.site已验证", "隧道ccarenv_" + "b64_1234测试"):
            self.assertTrue(list(findings(value)), value)
        self.assertFalse(list(findings("iPhone 13 Pro（iOS 26.4）")))

    def test_team_and_legacy_id(self):
        for prefix in ("TeamID=", "Team ID：", "开发团队：", "签名团队 ", "Apple Development: Test ("):
            self.assertTrue(list(findings(prefix + "a1" * 5 + ")")))
        for prefix in ("id=", "UDID：", "devicectl --device ", "设备ID："):
            self.assertTrue(list(findings(prefix + "b" * 40 + "设备")))
        self.assertFalse(list(findings("commit " + "b" * 40)))

    def test_extra_network_forms(self):
        for value in ("https:" + "//token@host", "socks5:" + "//user:pass@host",
                      "169." + "254.7.4", "http://[" + "fd01" + "::1]:80",
                      "fc00" + "::5", "fe80" + "::2%en0", "febf" + "::3",
                      "地址" + "fd00" + "::12测试"):
            self.assertTrue(list(findings(value)), value)
        for value in ("[::1]", "https://[2001:db8::1]", "abcd::1", "12:02:13"):
            self.assertFalse(list(findings(value)), value)

    def test_additional_sensitive_files(self):
        for name in ("app/xcuserdata/a.plist", "app/person.xcuserdatad/scheme",
                     ".aws/credentials", ".pypirc", "id_ecdsa", "id_dsa",
                     "a.ovpn", "a.kdbx", "a.mobileconfig"):
            self.assertTrue(list(check(name, b"", {})), name)

    def test_alias_formats(self):
        for device, alias in (
            ("iPhone 13 Pro", "alice.dev"), ("iPhone 13 Pro", "iOS 26，Alice"),
            ("Mac Studio", "Alice-Work"), ("Mac mini", "BobHome"), ("Pixel 10 Pro", "Alice-Pixel"),
            ("iPad Pro", "iPadOS 26.4, Demo"), ("MacBook Pro", "macOS 27.2，测试机"),
        ):
            with self.subTest(device=device, alias=alias):
                self.assertIn("设备别名", findings(device + "（" + alias + "）"))
        self.assertIn("设备别名", findings("deviceName" + "=Alice-iPhone"))
        self.assertIn("签名团队", findings("团队ID：" + "A1B2C3D4E5完成"))

    def test_local_domains(self):
        for host in ("https://org.gradle.api.tasks." + "Internal", "myhost." + "local", "router." + "lan", "api.corp." + "internal",
                     "访问https://demo." + "LOCAL:8443/完成", "主机dev." + "lan。"):
            with self.subTest(host=host):
                self.assertIn("专用地址", findings(host))

    def test_alias_and_domain_controls(self):
        for value in ("iPhone 13 Pro（iOS 26.6.2）", "iPad Pro 11-inch (M5)", "Mac mini (M4)",
                      "Pixel 10 Pro（Android 17）", "deviceName=$DEVICE_NAME",
                      "Signing.local.xcconfig", "import org.gradle.api.tasks." + "Internal",
                      "kotlin.internal.abi", "example.land", "localhost", "local.properties"):
            with self.subTest(value=value):
                self.assertFalse(list(findings(value)))

    def test_device_fields_distinguish_code_and_values(self):
        for code in ("fun render(deviceName: String)", "val deviceName = Build.MODEL",
                     "TerminalSession(deviceName = state.name)", '{"deviceName": "placeholder"}',
                     'data class Host(val deviceName: String?)', 'fun f(\n    {}: String,\n)'.format('deviceName'),
                     'Session(\n    {} = state.name,\n)'.format('deviceName'), 'deviceName = "$DEVICE_NAME"'):
            with self.subTest(code=code):
                self.assertFalse(list(findings(code, "Demo.kt")))
        for key in ("deviceName", "device_name", "computerName", "hostname"):
            for form in ('{}=Alice-Phone', 'val {} = "Alice"', '"{}": "Alice’s Phone"',
                         '{}: alice-mac', '{}="placeholder-Phone"'):
                with self.subTest(key=key, form=form):
                    self.assertIn("设备别名", findings(form.format(key), "Demo.kt"))
        for form in ('val {}: String = "Alice"', 'fun show({}: String? = "Alice")',
                     'val {} = "Build.MODEL"', 'val {} = "state.name"', 'log, {}=Alice',
                     '{}=" Alice"', 'val {} = ' + '"' * 3 + 'Alice’s Phone' + '"' * 3):
            self.assertIn("设备别名", findings(form.format("deviceName"), "Demo.kt"))
        self.assertIn("设备别名", findings("val deviceName = Build.MODEL // " + "hostname" + "=test-host"))

    def test_device_descriptions(self):
        for model, details in (
            ("MacBook Pro", "M4 Pro"), ("Mac Studio", "M2 Ultra"), ("Mac mini", "Apple Silicon"),
            ("iPhone 16 Pro", "iOS 18.2, 模拟器"), ("iPhone 16 Pro", "Simulator"),
            ("Pixel 9", "Android 15, API 35"), ("iPad Pro", "11-inch"), ("MacBook Pro", "2024"),
            ("MacBook Pro", "M4 Max，macOS 27.2"), ("Pixel 9", "Android 15 / API 35"),
        ):
            with self.subTest(model=model, details=details):
                self.assertFalse(list(findings(f"{model} ({details})")))
                self.assertIn("设备别名", findings(f"{model} ({details}, Alice)"))
        for model, alias in (
            ("iPhone 15 Pro", "Alice’s iPhone"), ("MacBook Pro", "Bob’s MacBook Pro"),
            ("iPhone 15", "iOS 26.4 / Alice"), ("iPhone 15", "iOS 26.4: Alice"),
            ("iPhone 15 Pro", "Alice，测试版 (iOS 26)"), ("iMac", "Alice-Desk"), ("Mac Pro", "Studio-01"), ("Galaxy S25", "Alice-Phone"),
        ):
            with self.subTest(model=model, alias=alias):
                self.assertIn("设备别名", findings(f"{model}（{alias}）"))

    def test_host_syntax_and_literals(self):
        for code in ("package io.github.jiangwz.krossforge." + "internal",
                     "import io.github.jiangwz.krossforge.core." + "internal",
                     "  import org.gradle.api.tasks." + "Internal;", "@org.gradle.api.tasks." + "Internal",
                     "val tz = TimeZone." + "local", "val x = module." + "internal",
                     "See \x60kotlin." + "internal\x60 package"):
            with self.subTest(code=code):
                self.assertFalse(list(findings(code)))
                self.assertIn("专用地址", findings(code + " // https://dev." + "lan/"))
        for host in ("router." + "home.arpa", "host." + "localdomain", "dev." + "local",
                     "module." + "internal", "router." + "lan"):
            for form in ('{}', 'val host = "{}"', 'https://{}:8080', '服务\x60{}\x60异常'):
                with self.subTest(host=host, form=form):
                    self.assertIn("专用地址", findings(form.format(host), "Demo.kt"))

    def test_team_id_spellings(self):
        for key in ("TEAM_ID", "APPLE_TEAM_ID", "团队ID"):
            self.assertIn("签名团队", findings(key + "=A1B2C3D4E5"))
            self.assertIn("签名团队", findings(key + ' = "abcdefghij"'))
        self.assertIn("签名团队", findings("团队ID " + "Abc1efghij"))
        self.assertIn("签名团队", findings("团队ID " + "\x60AB12CDE789\x60"))
        self.assertFalse(list(findings("团队ID validation")))

    def test_other_identity_trailers(self):
        for key, name in (("Cc", "Dev"), ("On-behalf-of", "@org")):
            prefix = "修改\n\n" + key + ": " + name
            self.assertIn("署名邮箱", metadata_findings("message", prefix + " <dev@example.org>"))
            self.assertFalse(list(metadata_findings("message", prefix + " <dev@users.noreply.github.com>")))

    def test_configuration_and_journals(self):
        for name in (".ssh/config", "home/.SSH/config", ".kube/config", "home/.kube/config",
                     "app.db-journal", "app.sqlite-journal", "nested/app.sqlite3-journal",
                     "app.sqlite-wal", "app.sqlite3-shm"):
            with self.subTest(name=name):
                self.assertIn("本机文件", check(name, b"dummy", {}))
        for name in ("config", "docs/ssh/config", "app.db-journal.md", "db.sq", "app.sqlite.kt"):
            self.assertFalse(list(check(name, b"dummy", {})))

    def test_local_files_are_ignored_and_rejected_when_staged(self):
        protected = ("test.log", "release.aab", "app.apk", "app.ipa",
                     ".ssh/config.d/corp", "home/.ssh/config.d/nested/test", ".ssh/known_hosts",
                     ".aws/config", ".kube/config.yaml", ".kube/config.yml", "id_ed25519_work",
                     "id_rsa-backup", "capture.har", "app.hprof", "signing.local.xcconfig",
                     "googleservice-info.plist", ".env", "app/.env.local", "a/key.properties", "Signing.local.xcconfig",
                     ".ssh/config", "a/.kube/config", ".aws/credentials", "a/id_ed25519",
                     "a/release.jks", "x.keystore", "test.pem", "test.key", "sign.p8",
                     "a.db", "b.sqlite", "c.sqlite3", "a.db-wal", "a.db-shm", "a.db-journal",
                     "b.sqlite-wal", "c.sqlite3-shm", "d.sqlite-journal")
        tracked = ("products/terminal/data/src/commonMain/sqldelight/databases/1.db",
                   "products/workbench/data/src/commonMain/sqldelight/databases/1.db",
                   "apps/iosApp/Signing.xcconfig", "gradle.properties", ".github/workflows/privacy.yml")
        for name in protected:
            with self.subTest(name=name):
                self.assertIn("本机文件", check(name, b"dummy", {}), name)
        # 隔离本机 Git 忽略规则，确认签入的规则本身能保护未跟踪文件。
        with TemporaryDirectory() as temp:
            root = Path(temp)
            (root / ".gitignore").write_bytes((Path(__file__).resolve().parents[2] / ".gitignore").read_bytes())
            env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
            subprocess.run(["git", "init", "--quiet", "--template="], cwd=root, env=env, check=True)
            ignored = subprocess.check_output(
                ["git", "-c", "core.excludesFile=" + os.devnull, "-c", "core.ignorecase=false", "check-ignore", "--stdin"],
                input="\n".join(protected + tracked) + "\n", cwd=root, env=env, text=True,
            )
            self.assertEqual(set(protected), set(ignored.splitlines()))

    def test_additional_trailers(self):
        for key in ("Acked-by", "Tested-by", "Reported-by", "Suggested-by", "Helped-by",
                    "reviewed-by", "Co-authored-by", "Signed-off-by"):
            with self.subTest(key=key):
                prefix = "变更\n\n" + key + ": Dev "
                self.assertIn("署名邮箱", metadata_findings("message", prefix + "<dev@example.org>"))
                self.assertFalse(list(metadata_findings("message", prefix + "<dev@users.noreply.github.com>")))
        self.assertIn("署名邮箱", metadata_findings("message", "Custom-by: Dev <dev@example.org>"))
        self.assertIn("署名邮箱", metadata_findings("message", "Acked-by: Dev\nReviewed-by: Dev <dev@users.noreply.github.com>"))
        self.assertFalse(list(metadata_findings("message", "Generated-by: build script")))

    def test_strict_identity_and_service_committer(self):
        public = "Example <demo@users.noreply.github.com> 0 +0000"
        service = "GitHub <noreply@" + "github.com> 0 +0000"
        self.assertFalse(list(metadata_findings("identity", public + "\n" + public)))
        self.assertFalse(list(metadata_findings("commit-0", "author " + public + "\ncommitter " + service + "\n\n合并")))
        for person in (service, "Test <a@example.org>", "Test <a@" + "github.com>", "Test <root@localhost>"):
            for kind, prefix in (("identity", ""), ("commit-1", "author "), ("tag", "tagger ")):
                self.assertTrue(list(metadata_findings(kind, prefix + person)))
        self.assertTrue(list(metadata_findings("message", "Co-authored-by: Test <a@example.org>")))


class PushPrivacyTest(unittest.TestCase):
    """在隔离仓库中用真实 Git 对象和 Gitleaks 检查两种历史范围。"""

    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        self.env.update(GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull,
                        GIT_AUTHOR_NAME="Test", GIT_COMMITTER_NAME="Test",
                        GIT_AUTHOR_EMAIL="test@users.noreply.github.com",
                        GIT_COMMITTER_EMAIL="test@users.noreply.github.com")
        self.git("init", "--quiet", "--template=")
        manifest = self.root / ".github/scripts/binary-sha256.json"
        manifest.parent.mkdir(parents=True)
        manifest.write_text("{}")
        self.git("add", ".")
        self.tree = self.git("write-tree")
        self.clean = self.git("commit-tree", self.tree, "-m", "基线")
        self.git("update-ref", "HEAD", self.clean)
        self.zero = "0" * len(self.clean)

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, env=self.env, text=True).strip()

    def update(self, oid, remote="refs/heads/main", local="HEAD"):
        return f"{local} {oid} {remote} {self.zero}\n"

    def verify(self, lines, expected=None):
        script = Path(__file__).resolve().with_name("check_privacy.py")
        mode = "--history" if lines is None else "--pre-push"
        result = subprocess.run([sys.executable, "-B", str(script), mode], cwd=self.root, env=self.env,
                                input=lines, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        if expected is None:
            self.assertEqual(result.returncode, 0, result.stdout)
        else:
            self.assertNotEqual(result.returncode, 0, result.stdout)
            self.assertIn(expected, result.stdout)

    def test_unrelated_checkpoint_and_index_only_affect_full_audit(self):
        (self.root / "sample.bin").write_bytes(b"\0")
        self.git("add", "sample.bin")
        checkpoint = self.git("commit-tree", self.git("write-tree"), "-p", self.clean, "-m", "快照")
        ref = "refs/t3/orchestration-v2/checkpoints/sample"
        self.git("update-ref", ref, checkpoint)
        self.verify(self.update(self.clean))
        self.git("read-tree", self.clean)
        self.verify(None, "未经审查的二进制")
        self.verify(self.update(checkpoint, local=ref), "未经审查的二进制")
        # 即使合并后文件已删除，第二个父提交也必须逐版本检查。
        merge = self.git("commit-tree", self.tree, "-p", self.clean, "-p", checkpoint, "-m", "合并")
        self.verify(self.update(self.clean) + self.update(merge, "refs/heads/other", merge), "未经审查的二进制")

    def test_nested_tags_and_outgoing_names(self):
        self.git("tag", "-a", "inner", "-m", "dev@" + "company.test")
        self.git("-c", "advice.nestedTag=false", "tag", "-a", "outer", "inner", "-m", "外层")
        self.verify(self.update(self.clean))
        self.verify(self.update(self.git("rev-parse", "outer"), "refs/tags/outer"), "邮箱")
        self.verify(self.update(self.clean, "refs/heads/dev@" + "company.test"), "邮箱")
        self.verify(self.update(self.tree), "仅支持指向提交")

    def test_empty_deletion_and_invalid_input(self):
        deletion = f"(delete) {self.zero} refs/heads/old {self.clean}\n"
        self.verify("")
        self.verify(deletion)
        self.verify(deletion + self.update(self.tree), "仅支持指向提交")
        for line in ("bad\n", self.update("0"), self.update(self.zero), self.update("x" * len(self.clean))):
            with self.subTest(line=line):
                self.verify(line, "无效的推送对象")

    def test_replacement_cannot_hide_outgoing_metadata(self):
        original = self.git("commit-tree", self.tree, "-m", "dev@" + "company.test")
        self.git("replace", original, self.clean)
        self.verify(self.update(original, local=original), "邮箱")

    def test_local_graft_cannot_hide_parent(self):
        parent = self.git("commit-tree", self.tree, "-m", "dev@" + "company.test")
        tip = self.git("commit-tree", self.tree, "-p", parent, "-m", "新提交")
        grafts = self.root / ".git/info/grafts"
        grafts.parent.mkdir(exist_ok=True)
        grafts.write_text(tip + "\n")
        self.verify(self.update(tip), "邮箱")

    def test_shallow_repository_cannot_prove_complete_history(self):
        (self.root / ".git/shallow").write_text(self.clean + "\n")
        self.verify(self.update(self.clean), "需要完整历史")
        self.verify(None, "需要完整历史")


if __name__ == "__main__":
    unittest.main()
