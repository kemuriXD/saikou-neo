#!/usr/bin/env bash
# Tests for release-tag.sh. Each case builds a small git repo in a temp folder.
set -uo pipefail

script="$(cd "$(dirname "$0")" && pwd)/release-tag.sh"
failures=0

# Starts a repo whose first commit has the given version name and code.
# An empty code leaves neo.versionCode out, like builds from before #567.
new_repo() {
  repo=$(mktemp -d)
  git -C "$repo" init -q
  git -C "$repo" config user.email test@example.com
  git -C "$repo" config user.name test
  commit "$1" "$2"
}

commit() {
  printf 'neo.versionName=%s\n' "$1" > "$repo/gradle.properties"
  if [ -n "$2" ]; then printf 'neo.versionCode=%s\n' "$2" >> "$repo/gradle.properties"; fi
  git -C "$repo" add gradle.properties
  git -C "$repo" commit -q -m "version $1"
}

# expect <name> <exit code> <tag> [expected output]
expect() {
  local output status
  output=$(cd "$repo" && bash "$script" "$3" 2>&1)
  status=$?
  if [ "$status" -ne "$2" ] || { [ -n "${4:-}" ] && [ "$output" != "$4" ]; }; then
    echo "FAIL: $1 (exit $status)"
    echo "$output" | sed 's/^/  /'
    failures=$((failures + 1))
  else
    echo "ok: $1"
  fi
  rm -rf "$repo"
}

new_repo 0.2.0 5
expect "alpha tag" 0 v0.2.0-alpha "$(printf 'channel=alpha\nversion=0.2.0\ncode=5')"

new_repo 0.2.0 5
expect "beta tag" 0 v0.2.0-beta "$(printf 'channel=beta\nversion=0.2.0\ncode=5')"

new_repo 1.0.0 9
expect "stable tag" 0 v1.0.0 "$(printf 'channel=stable\nversion=1.0.0\ncode=9')"

new_repo 1.0.2 12
expect "stable hotfix" 0 v1.0.2 "$(printf 'channel=stable\nversion=1.0.2\ncode=12')"

new_repo 0.2.0 5
expect "unknown channel" 1 v0.2.0-rc

new_repo 0.2.0 5
expect "no v prefix" 1 0.2.0-alpha

new_repo 0.2.0 5
expect "version differs from gradle.properties" 1 v0.3.0-alpha

new_repo 1.1.0 5
expect "stable with a middle number" 1 v1.1.0

new_repo 1.0.0 5
expect "alpha with middle number 0" 1 v1.0.0-alpha

new_repo 0.2.0 4
git -C "$repo" tag v0.1.0-alpha
commit 0.2.0 5
expect "version code above earlier tags" 0 v0.2.0-beta

new_repo 0.2.0 5
git -C "$repo" tag v0.2.0-alpha
commit 0.2.0 6
expect "version already used by another channel" 1 v0.2.0-beta

new_repo 0.2.0 5
git -C "$repo" tag v0.2.0-alpha
expect "rerun of the same tag" 0 v0.2.0-alpha

new_repo 0.1.0 7
git -C "$repo" tag v0.1.0-alpha
commit 0.2.0 7
expect "version code not above an earlier tag" 1 v0.2.0-alpha

new_repo 0.1.0 ""
git -C "$repo" tag v0.1.0-alpha
commit 0.2.0 1
expect "earlier tag without a version code" 0 v0.2.0-alpha

new_repo 0.2.0 1
git -C "$repo" tag api-9
expect "other tags are ignored" 0 v0.2.0-alpha

new_repo 0.2.0 ""
expect "no version code" 1 v0.2.0-alpha

if [ "$failures" -ne 0 ]; then
  echo "$failures case(s) failed."
  exit 1
fi
echo "All cases passed."
