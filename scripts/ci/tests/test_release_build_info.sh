#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root_dir="$(cd "$script_dir/../../.." && pwd)"
tmp_dir="$(mktemp -d)"
trap 'rm -rf "$tmp_dir"' EXIT

# Prove the publish job calls the local asset preparer, so a release cannot
# silently revert to uploading only APK/AAB files.
grep -Fq 'scripts/release/publish_gitlab_release.sh' "$root_dir/.gitlab-ci.yml" || {
  echo 'FAIL: release job does not call publish_gitlab_release.sh' >&2
  exit 1
}
grep -Fq 'scripts/release/verify_release_version_axis.sh' "$root_dir/scripts/release/publish_gitlab_release.sh" || {
  echo 'FAIL: release publisher does not run version-axis guard' >&2
  exit 1
}

grep -Fq 'versionCode' "$root_dir/scripts/release/prepare_gitlab_release_assets.sh" || {
  echo 'FAIL: asset preparer does not write versionCode' >&2
  exit 1
}

mkdir -p "$tmp_dir/app/build/outputs/apk/github/release" \
  "$tmp_dir/app/build/outputs/mapping/github/release"
printf 'MAGISK_PLAY_VERSION_CODE=1777\n' > "$tmp_dir/play-release.env"
python3 - "$tmp_dir/app/build/outputs/apk/github/release/app-release.apk" <<'PY'
import sys
import zipfile
with zipfile.ZipFile(sys.argv[1], 'w') as archive:
    archive.writestr('classes.dex', b'r8-map-id-' + b'a' * 64)
PY
printf '# pg_map_id: %s\n' "$(printf 'b%.0s' {1..64})" > "$tmp_dir/app/build/outputs/mapping/github/release/mapping.txt"

MAGISK_RELEASE_ROOT_DIR="$tmp_dir" \
  CI_COMMIT_SHA=fixture-sha \
  bash "$root_dir/scripts/release/prepare_gitlab_release_assets.sh" "$tmp_dir/assets"

python3 - "$tmp_dir/assets/build-info.json" <<'PY'
import json
import sys
from pathlib import Path
payload = json.loads(Path(sys.argv[1]).read_text())
assert payload['versionCode'] == 1777
assert payload['commit_sha'] == 'fixture-sha'
assert {item['file_name'] for item in payload['assets']} == {'app-release.apk', 'mapping.txt'}
print('PASS: release build-info fixture carries versionCode and asset metadata')
PY
