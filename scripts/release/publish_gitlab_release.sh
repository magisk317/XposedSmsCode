#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
: "${MAGISK_CI_TOOLKIT_DIR:?MAGISK_CI_TOOLKIT_DIR is required}"
: "${CI_COMMIT_TAG:?CI_COMMIT_TAG is required}"
: "${CI_PROJECT_URL:?CI_PROJECT_URL is required}"

ENV_FILE="${MAGISK_RELEASE_ENV_FILE:-$ROOT_DIR/play-release.env}"
[[ -f "$ENV_FILE" ]] || { echo "ERROR: missing $ENV_FILE" >&2; exit 1; }
release_version_code="$(sed -nE 's/^MAGISK_PLAY_VERSION_CODE="?([0-9]+)"?$/\1/p' "$ENV_FILE" | head -n1)"
[[ -n "$release_version_code" ]] || { echo "ERROR: release metadata has no MAGISK_PLAY_VERSION_CODE" >&2; exit 1; }

bash "$ROOT_DIR/scripts/release/verify_release_version_axis.sh" "$release_version_code"

notes_file="${MAGISK_RELEASE_NOTES_FILE:-release-notes.md}"
release_notes_args=(
  --tag "$CI_COMMIT_TAG"
  --package-name "${MAGISK_ANDROID_RELEASE_PACKAGE_NAME:?MAGISK_ANDROID_RELEASE_PACKAGE_NAME is required}"
  --source-repo "${MAGISK_ANDROID_RELEASE_GITHUB_REPOSITORY:-}"
  --play-url "${MAGISK_ANDROID_RELEASE_PLAY_URL:-}"
  --gitlab-project-url "$CI_PROJECT_URL"
  --output "$notes_file"
  --table-head "架构|XposedSmsCode APK"
  --table-abis "arm64-v8a=arm64,armeabi-v7a=armv7,x86=x86,x86_64=x64,universal=universal"
  --table-columns "XSC|XposedSmsCode|.apk|1E88E5"
  --table-source gitlab
)
if [[ "${MAGISK_ANDROID_RELEASE_SHOW_PLAY_LINK:-true}" != "true" ]]; then
  release_notes_args+=(--no-play-link)
fi

chmod +x "$MAGISK_CI_TOOLKIT_DIR/release/release_notes.sh" \
  "$MAGISK_CI_TOOLKIT_DIR/release/gitlab_release.sh" \
  "$ROOT_DIR/scripts/release/prepare_gitlab_release_assets.sh"
"$MAGISK_CI_TOOLKIT_DIR/release/release_notes.sh" "${release_notes_args[@]}"
assets_dir="$ROOT_DIR/release-assets"
bash "$ROOT_DIR/scripts/release/prepare_gitlab_release_assets.sh" "$assets_dir"

MAGISK_RELEASE_NOTES_FILE="$notes_file" \
MAGISK_RELEASE_NAME="$CI_COMMIT_TAG" \
MAGISK_GITLAB_RELEASE_PACKAGE_NAME="${MAGISK_GITLAB_RELEASE_PACKAGE_NAME:-android-release}" \
MAGISK_GITLAB_RELEASE_PREPARED_ASSET_DIR="$assets_dir" \
MAGISK_GITLAB_RELEASE_DIRECT_ASSET_PREFIX="${MAGISK_GITLAB_RELEASE_DIRECT_ASSET_PREFIX:-/android}" \
  bash "$MAGISK_CI_TOOLKIT_DIR/release/gitlab_release.sh"
