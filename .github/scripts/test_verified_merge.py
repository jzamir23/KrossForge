"""离线检查合并去重，API 缺失或结果不一致时必须运行完整 CI。"""

import subprocess
import unittest

from verified_merge import should_reuse


class MergeCheck(unittest.TestCase):
    def setUp(self):
        base, head, merged, trial, tree = [letter * 40 for letter in 'abcde']
        self.event = dict(ref='refs/heads/master', forced=False, deleted=False,
                          before=base, after=merged)
        self.actual = dict(parents=[dict(sha=base), dict(sha=head)], tree=dict(sha=tree))
        self.tested = dict(parents=[dict(sha=base), dict(sha=head)], tree=dict(sha=tree))
        self.pr = dict(number=7, merged_at='2026-12-16', merge_commit_sha=merged,
                       base=dict(ref='master'), head=dict(sha=head))
        self.run = dict(display_title=f'CI PR #7 {trial}', event='pull_request',
                        head_sha=head, status='completed', conclusion='success')
        self.pulls = [self.pr]
        self.runs = [self.run]
        self.api = {
            f'git/commits/{merged}': self.actual,
            f'commits/{merged}/pulls': self.pulls,
            f'actions/workflows/ci.yml/runs?event=pull_request&head_sha={head}&per_page=1':
                dict(workflow_runs=self.runs),
            f'git/commits/{trial}': self.tested,
        }

    def reuse(self):
        return should_reuse(self.event, self.api.__getitem__)

    def test_exact_merge(self):
        self.assertTrue(self.reuse())

    def test_direct_push_or_squash(self):
        self.actual['parents'].pop()
        self.assertFalse(self.reuse())

    def test_no_associated_pr(self):
        self.pulls.clear()
        self.assertFalse(self.reuse())

    def test_different_merge(self):
        self.pr['merge_commit_sha'] = '0' * 40
        self.assertFalse(self.reuse())

    def test_multiple_commits_pushed(self):
        self.event['before'] = '0' * 40
        self.assertFalse(self.reuse())

    def test_force_push(self):
        self.event['forced'] = True
        self.assertFalse(self.reuse())

    def test_changed_base(self):
        self.tested['parents'][0]['sha'] = '0' * 40
        self.assertFalse(self.reuse())

    def test_changed_tree(self):
        self.tested['tree']['sha'] = '0' * 40
        self.assertFalse(self.reuse())

    def test_unverified_run(self):
        for field, value in [('event', 'push'), ('head_sha', '0' * 40),
                             ('display_title', 'CI PR #8 ' + 'd' * 40),
                             ('status', 'queued'), ('conclusion', 'failure'),
                             ('conclusion', 'cancelled'), ('conclusion', 'skipped')]:
            with self.subTest(field=field, value=value):
                self.runs[:] = [dict(self.run, **{field: value})]
                self.assertFalse(self.reuse())
        self.runs.clear()
        self.assertFalse(self.reuse())

    def test_unavailable_evidence(self):
        def timeout(path):
            raise subprocess.TimeoutExpired(path, 15)

        self.assertFalse(should_reuse(self.event, timeout))
        self.api.clear()
        self.assertFalse(self.reuse())


if __name__ == '__main__':
    unittest.main()
