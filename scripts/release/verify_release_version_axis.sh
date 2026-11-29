#!/usr/bin/env bash
# Verify a release versionCode against the newest staged beta and previous release.
set -euo pipefail

API_BASE="${CI_API_V4_URL:-https://gitlab.com/api/v4}"
PROJECT_API="$API_BASE/projects/${CI_PROJECT_ID:-${1:?CI_PROJECT_ID or project ref required}}"
CI_BRANCH="beta"
CI_BUILD_JOB="android:build"
CI_DIST_DIR="${CI_DIST_DIR:-ci-dist}"
MANIFEST_NAME="app-ci-manifest.json"
SCAN_PAGES=4
PAGE_SIZE=25
SIDECAR_SHAPE='^[A-Za-z0-9._+-]+-[0-9]{8}_[0-9]{6}$'

api_get() { curl --silent --show-error --location --max-time 20 "$1"; }

axis_verdict() {
  local release="$1" beta_found="$2" beta="$3" prev_found="$4" prev="$5"
  if [[ "$beta_found" == yes ]]; then
    if (( release < beta )); then
      printf 'FAIL: release versionCode %s is below beta CI watermark %s\n' "$release" "$beta"
      return 0
    elif (( release == beta )); then
      printf 'WARN: release versionCode %s equals beta CI watermark %s\n' "$release" "$beta"
      return 0
    fi
  fi
  if [[ "$prev_found" == yes && release -le prev ]]; then
    printf 'FAIL: release versionCode %s is not above previous release %s\n' "$release" "$prev"
    return 0
  fi
  printf 'OK: release versionCode %s clears beta and previous-release axes\n' "$release"
}

beta_ci_watermark() {
  local page pipeline_json pipeline_id jobs_json job_id sidecar manifest_code
  for page in $(seq 1 "$SCAN_PAGES"); do
    pipeline_json="$(api_get "$PROJECT_API/pipelines?ref=$CI_BRANCH&status=success&per_page=$PAGE_SIZE&page=$page")" || return 1
    mapfile -t pipeline_ids < <(printf '%s' "$pipeline_json" | python3 -c 'import json,sys; [print(x["id"]) for x in json.load(sys.stdin)]')
    for pipeline_id in "${pipeline_ids[@]}"; do
      jobs_json="$(api_get "$PROJECT_API/pipelines/$pipeline_id/jobs?per_page=100")" || continue
      job_id="$(printf '%s' "$jobs_json" | CI_BUILD_JOB="$CI_BUILD_JOB" python3 -c 'import json,os,sys; d=json.load(sys.stdin); n=os.environ["CI_BUILD_JOB"]; print(next((str(x["id"]) for x in d if x.get("name")==n and x.get("status")=="success" and x.get("artifacts_file")), ""))')"
      [[ -n "$job_id" ]] || continue
      sidecar="$(api_get "$PROJECT_API/jobs/$job_id/artifacts/$CI_DIST_DIR/version.txt" 2>/dev/null | tr -d '[:space:]')"
      printf '%s' "$sidecar" | grep -qE "$SIDECAR_SHAPE" || continue
      manifest_code="$(api_get "$PROJECT_API/jobs/$job_id/artifacts/$CI_DIST_DIR/$sidecar/$MANIFEST_NAME" 2>/dev/null | python3 -c 'import json,sys; print(json.load(sys.stdin).get("versionCode",0))')" || continue
      [[ "$manifest_code" =~ ^[0-9]+$ && "$manifest_code" -gt 0 ]] && printf '%s\n' "$manifest_code" && return 0
    done
  done
  return 1
}

previous_release_code() {
  local release_json asset_url
  release_json="$(api_get "$PROJECT_API/releases/permalink/latest")" || return 1
  asset_url="$(printf '%s' "$release_json" | python3 -c 'import json,sys; print(next((x.get("direct_asset_url") or x.get("url","") for x in json.load(sys.stdin).get("assets",{}).get("links",[]) if x.get("name")=="build-info.json"), ""))')"
  [[ -n "$asset_url" ]] || return 1
  api_get "$asset_url" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("versionCode", ""))'
}

if [[ "${1:-}" == --selftest ]]; then
  [[ "$(axis_verdict 1768 yes 1767 yes 1757)" == OK* ]]
  [[ "$(axis_verdict 1129 yes 1763 yes 1757)" == FAIL* ]]
  [[ "$(axis_verdict 1767 yes 1767 no 0)" == WARN* ]]
  echo 'OK: release version axis fixtures passed'
  exit 0
fi
release_code="${1:?release versionCode is required}"
[[ "$release_code" =~ ^[0-9]+$ ]] || { echo "ERROR: release versionCode must be numeric" >&2; exit 2; }
beta=0; prev=0; beta_found=no; prev_found=no
if beta="$(beta_ci_watermark)"; then beta_found=yes; else echo 'WARN: beta watermark unavailable' >&2; fi
if prev="$(previous_release_code)" && [[ "$prev" =~ ^[0-9]+$ ]]; then prev_found=yes; else echo 'WARN: previous release has no build-info versionCode' >&2; fi
verdict="$(axis_verdict "$release_code" "$beta_found" "$beta" "$prev_found" "$prev")"
printf '%s\n' "$verdict"
[[ "$verdict" != FAIL* ]]
