#!/usr/bin/env bash
# Regression guard: quality jobs must use the declared build -> release -> quality stage barrier.
set -euo pipefail
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root_dir="$(cd "$script_dir/../../.." && pwd)"
ci_file="$root_dir/.gitlab-ci.yml"
[[ -f "$ci_file" ]] || { echo "missing $ci_file" >&2; exit 1; }
python3 - "$ci_file" <<'PYTHON'
from pathlib import Path
import re
import sys

lines = Path(sys.argv[1]).read_text(encoding="utf-8").splitlines()
stages = []
for index, line in enumerate(lines):
    if line == "stages:":
        stages = [item.strip() for item in lines[index + 1:] if re.fullmatch(r"  - .+", item)]
        break
if stages[:3] != ["- build", "- release", "- quality"]:
    raise SystemExit(f"FAIL: expected stages build -> release -> quality, got {stages[:5]}")

quality_jobs = []
index = 0
while index < len(lines):
    if lines[index] and not lines[index].startswith((" ", "#")) and lines[index].endswith(":"):
        name = lines[index][:-1]
        end = index + 1
        while end < len(lines) and (not lines[end] or lines[end].startswith((" ", "#"))):
            end += 1
        block = lines[index:end]
        stage = next((line.split(":", 1)[1].strip() for line in block if line.startswith("  stage:")), None)
        if stage == "quality":
            quality_jobs.append(name)
            if any(line.startswith("  needs:") for line in block):
                raise SystemExit(f"FAIL: quality job {name} overrides stage ordering with needs")
        index = end
    else:
        index += 1
if not quality_jobs:
    # Exemption (2027-01-02 retirement, commit 2ecb5201a): the GitLab quality
    # family (android:test, android:ci-script-tests, android:detekt,
    # security:gitleaks) moved to the GitHub mirror workflows, so a
    # quality-empty .gitlab-ci.yml is the intended shape now and a non-empty
    # list would mean a GitLab quality job crept back. The stage-barrier
    # guard above stays armed: any quality job a future commit reintroduces
    # must still obey build -> release -> quality and must not bypass it
    # with needs.
    print("OK: no GitLab quality jobs remain (family mirrored to GitHub); the stage-barrier guard stays armed for any reintroduced job")
else:
    print(f"OK: {len(quality_jobs)} quality jobs use the build -> release -> quality stage barrier")
PYTHON
