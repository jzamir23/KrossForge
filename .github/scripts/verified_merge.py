"""只复用本仓库同一对父提交、同一文件树的成功 PR 检查。"""

import json
import os
import re
import subprocess
from pathlib import Path


def github(path):
    result = subprocess.run(
        ["gh", "api", f"repos/{os.environ['GITHUB_REPOSITORY']}/{path}"],
        check=True, capture_output=True, timeout=15,
    )
    return json.loads(result.stdout)


def verified(event, api):
    if event["ref"] != "refs/heads/master" or event["forced"] or event["deleted"]:
        return False

    sha = event["after"]
    actual = api(f"git/commits/{sha}")
    parents = [item["sha"] for item in actual["parents"]]
    if len(parents) != 2 or parents[0] != event["before"]:
        return False

    head = parents[1]
    pulls = [
        pr for pr in api(f"commits/{sha}/pulls")
        if pr["merged_at"] and pr["merge_commit_sha"] == sha
        and pr["base"]["ref"] == "master" and pr["head"]["sha"] == head
    ]
    if len(pulls) != 1:
        return False

    # 只取本工作流该 head 的最近一次 PR 运行，不能回退到较早的绿灯。
    runs = api(f"actions/workflows/ci.yml/runs?event=pull_request&head_sha={head}&per_page=1")
    if not runs["workflow_runs"]:
        return False
    run = runs["workflow_runs"][0]
    if (run["event"] != "pull_request" or run["head_sha"] != head
            or run["status"] != "completed" or run["conclusion"] != "success"):
        return False

    # PR 的 github.sha 是试合并提交。运行名只用于定位它，不能单独作为跳过依据。
    number = pulls[0]["number"]
    match = re.fullmatch(rf"CI PR #{number} ([0-9a-f]{{40}})", run["display_title"])
    if not match:
        return False
    tested = api(f"git/commits/{match[1]}")
    return ([item["sha"] for item in tested["parents"]] == parents
            and tested["tree"]["sha"] == actual["tree"]["sha"])


def should_reuse(event, api=github):
    try:
        return verified(event, api)
    except (OSError, subprocess.SubprocessError, ValueError, KeyError, TypeError, IndexError) as error:
        print(f"无法确认 PR 检查结果（{type(error).__name__}），执行完整检查")
        return False


if __name__ == "__main__":
    reuse = should_reuse(json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text()))
    print("复用已通过的 PR 检查" if reuse else "运行四组检查")
    with open(os.environ["GITHUB_OUTPUT"], "a") as output:
        print(f"reuse={str(reuse).lower()}", file=output)
