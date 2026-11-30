#!/usr/bin/env bash
# Checks a release tag against gradle.properties and the earlier release tags
# (ADR 0069), then prints the channel, version and version code.
#
#   v0.2.0-alpha -> alpha    v0.2.0-beta -> beta    v1.0.0 -> stable
#
# Run from the repository root with the tagged commit checked out and all tags
# fetched. Prints "channel=", "version=" and "code=" lines for GITHUB_OUTPUT.
set -euo pipefail

tag=${1:?Usage: release-tag.sh <tag>}

fail() {
  echo "::error::$1" >&2
  exit 1
}

# Reads a property from gradle.properties text on stdin.
property() {
  tr -d '\r' | sed -n "s/^$1=//p"
}

tag_pattern='^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-(alpha|beta))?$'
[[ $tag =~ $tag_pattern ]] ||
  fail "$tag isn't a release tag. Use v<version>-alpha, v<version>-beta or v<version>, such as v0.2.0-alpha."
version="${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.${BASH_REMATCH[3]}"
middle=${BASH_REMATCH[2]}
channel=${BASH_REMATCH[5]:-stable}

name=$(property 'neo\.versionName' < gradle.properties)
code=$(property 'neo\.versionCode' < gradle.properties)
[ "$version" = "$name" ] || fail "$tag says $version, but gradle.properties has neo.versionName=$name."
[[ $code =~ ^[1-9][0-9]*$ ]] || fail "gradle.properties has no valid neo.versionCode."

# A middle number of 0 always means stable (ADR 0069).
if [ "$channel" = stable ] && [ "$middle" != 0 ]; then
  fail "Stable versions keep the middle number at 0, such as 1.0.0 or 1.0.1. $version is an alpha or beta version."
fi
if [ "$channel" != stable ] && [ "$middle" = 0 ]; then
  fail "A middle number of 0 means stable. Give the $channel the next middle number instead of $version."
fi

# Every published build gets a new version and a higher version code.
while read -r other; do
  [ -z "$other" ] || [ "$other" = "$tag" ] && continue
  [[ $other =~ $tag_pattern ]] || continue
  other_version="${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.${BASH_REMATCH[3]}"
  [ "$other_version" != "$version" ] || fail "$other already uses version $version. Bump neo.versionName."
  other_code=$(git show "$other:gradle.properties" 2>/dev/null | property 'neo\.versionCode' || true)
  if [[ $other_code =~ ^[0-9]+$ ]] && [ "$code" -le "$other_code" ]; then
    fail "$other has version code $other_code. Bump neo.versionCode above it (now $code)."
  fi
done < <(git tag --list 'v*')

echo "channel=$channel"
echo "version=$version"
echo "code=$code"
