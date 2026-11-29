#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="${MAGISK_RELEASE_ROOT_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)}"
OUTPUT_DIR="${1:-$ROOT_DIR/release-assets}"
ENV_FILE="${MAGISK_RELEASE_ENV_FILE:-$ROOT_DIR/play-release.env}"

[[ -f "$ENV_FILE" ]] || {
  echo "ERROR: missing $ENV_FILE; release version was not resolved" >&2
  exit 1
}
version_code="$(sed -nE 's/^MAGISK_PLAY_VERSION_CODE="?([0-9]+)"?$/\1/p' "$ENV_FILE" | head -n 1)"
[[ -n "$version_code" ]] || {
  echo "ERROR: play-release.env has no MAGISK_PLAY_VERSION_CODE" >&2
  exit 1
}

rm -rf "$OUTPUT_DIR"
mkdir -p "$OUTPUT_DIR"

mapfile -t source_files < <(
  {
    find "$ROOT_DIR/app/build/outputs/apk" -type f -path '*/release/*.apk' 2>/dev/null || true
    find "$ROOT_DIR/app/build/outputs/bundle" -type f -name '*.aab' 2>/dev/null || true
    find "$ROOT_DIR/app/build/outputs/mapping" -type f -name 'mapping.txt' 2>/dev/null || true
    find "$ROOT_DIR/app/build/outputs/native-debug-symbols" -type f -name 'native-debug-symbols.zip' 2>/dev/null || true
  } | sort
)
if [[ "${#source_files[@]}" -eq 0 ]]; then
  echo "ERROR: no release assets found under app/build/outputs" >&2
  exit 1
fi

declare -A used_names=()
for source_file in "${source_files[@]}"; do
  base_name="$(basename "$source_file")"
  asset_name="$base_name"
  if [[ -n "${used_names[$asset_name]:-}" ]]; then
    prefix="$(dirname "$source_file" | tr '/[:space:]' '__')"
    asset_name="${prefix}_${base_name}"
  fi
  used_names[$asset_name]=1
  cp "$source_file" "$OUTPUT_DIR/$asset_name"
done

commit_sha="${CI_COMMIT_SHA:-$(git -C "$ROOT_DIR" rev-parse HEAD)}"
python3 - "$OUTPUT_DIR" "$commit_sha" "$version_code" <<'PY'
import hashlib
import json
import os
import re
import sys
import zipfile
from pathlib import Path

output_dir = Path(sys.argv[1])
commit_sha = sys.argv[2]
version_code = int(sys.argv[3])
assets = []
for asset_path in sorted(output_dir.iterdir(), key=lambda item: item.name):
    if not asset_path.is_file():
        continue
    record = {
        "file_name": asset_path.name,
        "sha256": hashlib.sha256(asset_path.read_bytes()).hexdigest(),
    }
    if asset_path.suffix == ".apk":
        embedded_ids = set()
        with zipfile.ZipFile(asset_path) as archive:
            for entry_name in archive.namelist():
                if re.fullmatch(r"classes(?:[0-9]+)?[.]dex", entry_name):
                    embedded_ids.update(
                        value.decode("ascii").lower()
                        for value in re.findall(
                            rb"r8-map-id-([0-9a-fA-F]+)",
                            archive.read(entry_name),
                        )
                    )
        if len(embedded_ids) != 1:
            actual = ",".join(sorted(embedded_ids)) or "missing"
            raise SystemExit(
                f"ERROR: expected one R8 map id in {asset_path.name}, found {actual}"
            )
        record["r8_map_id"] = next(iter(embedded_ids))
    elif asset_path.name.endswith("mapping.txt"):
        map_ids = {
            match.group(1).lower()
            for line in asset_path.read_text(errors="replace").splitlines()
            if (match := re.match(r"^# pg_map_id:\s*([0-9a-fA-F]+)\s*$", line))
        }
        if len(map_ids) != 1:
            actual = ",".join(sorted(map_ids)) or "missing"
            raise SystemExit(
                f"ERROR: expected one pg_map_id in {asset_path.name}, found {actual}"
            )
        record["pg_map_id"] = next(iter(map_ids))
    assets.append(record)

if not assets:
    raise SystemExit("ERROR: release asset directory is empty")
ci = {
    output_key: os.environ[environment_key]
    for output_key, environment_key in {
        "job_id": "CI_JOB_ID",
        "job_name": "CI_JOB_NAME",
        "job_stage": "CI_JOB_STAGE",
        "job_url": "CI_JOB_URL",
        "pipeline_id": "CI_PIPELINE_ID",
        "pipeline_url": "CI_PIPELINE_URL",
    }.items()
    if os.environ.get(environment_key)
}
(output_dir / "build-info.json").write_text(
    json.dumps(
        {"assets": assets, "ci": ci, "commit_sha": commit_sha, "versionCode": version_code},
        indent=2,
        sort_keys=True,
    )
    + "\n"
)
PY
printf 'Prepared %s (versionCode %s)\n' "$OUTPUT_DIR/build-info.json" "$version_code"
