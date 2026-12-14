#!/usr/bin/env bash
# Before the first public release, verify continuity against a signed CI artifact.
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
base="repos/$GITHUB_REPOSITORY/actions"
gh api "$base/artifacts?name=project-manager-pro-release&per_page=100" > "$tmp/list"
jq -r --arg branch "$GITHUB_REF_NAME" --argjson repo "$GITHUB_REPOSITORY_ID" '
 .artifacts[] | select(.name=="project-manager-pro-release" and .expired==false and
 .workflow_run.head_branch==$branch and .workflow_run.head_repository_id==$repo) |
 [.workflow_run.id,.id,.digest] | @tsv' "$tmp/list" > "$tmp/candidates"
while read -r run artifact digest; do
 [[ "$run" =~ ^[0-9]+$ && "$artifact" =~ ^[0-9]+$ ]] || exit 1
 gh api "$base/runs/$run" > "$tmp/run"
 if ! jq -e --arg branch "$GITHUB_REF_NAME" '
  .event=="push" and .conclusion=="success" and .head_branch==$branch and
  .path==".github/workflows/project-manager-android.yml"' "$tmp/run" >/dev/null; then continue; fi
 code=$(jq -er .run_number "$tmp/run")
 [[ "$code" =~ ^[0-9]+$ && "$digest" =~ ^sha256:[0-9a-f]{64}$ ]]
 (( APK_VERSION_CODE > code )) || { echo "::error::Newer or equal signed version already exists"; exit 1; }
 gh api "$base/artifacts/$artifact/zip" > "$tmp/archive.zip" 2>/dev/null || { echo "::error::Previous signed artifact download failed"; exit 1; }
 echo "${digest#sha256:}  $tmp/archive.zip" | sha256sum -c -
 unzip -p "$tmp/archive.zip" "project-manager-pro-$code.apk" > "$RUNNER_TEMP/published.apk"
 test -s "$RUNNER_TEMP/published.apk"
 echo "Previous signed Android build $code from run $run"
 exit 0
done < "$tmp/candidates"
echo "No earlier signed push artifact available."
