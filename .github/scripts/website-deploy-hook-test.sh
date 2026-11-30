#!/usr/bin/env bash
# Tests for website-deploy-hook.sh. A fake curl on PATH records its arguments
# and exits with $FAKE_CURL_EXIT, so nothing goes over the network.
set -uo pipefail

script="$(cd "$(dirname "$0")" && pwd)/website-deploy-hook.sh"
bin=$(mktemp -d)
trap 'rm -rf "$bin"' EXIT
cat > "$bin/curl" <<'EOF'
#!/usr/bin/env bash
printf '%s\n' "$@" > "$CURL_ARGS"
exit "${FAKE_CURL_EXIT:-0}"
EOF
chmod +x "$bin/curl"
failures=0

# expect <name> <hook url> <fake curl exit> <expected output> <expected last curl arg, or "none">
expect() {
  local output status called
  export CURL_ARGS="$bin/args"
  rm -f "$CURL_ARGS"
  output=$(PATH="$bin:$PATH" WEBSITE_DEPLOY_HOOK_URL="$2" FAKE_CURL_EXIT="$3" bash "$script" 2>&1)
  status=$?
  called=none
  if [ -f "$CURL_ARGS" ]; then called=$(tail -n 1 "$CURL_ARGS"); fi
  if [ "$status" -ne 0 ] || [ "$output" != "$4" ] || [ "$called" != "$5" ]; then
    echo "FAIL: $1 (exit $status, curl got: $called)"
    echo "$output" | sed 's/^/  /'
    failures=$((failures + 1))
  else
    echo "ok: $1"
  fi
}

hook=https://hooks.example.com/deploy/abc

expect "no secret skips the call" "" 0 \
  "::notice::WEBSITE_DEPLOY_HOOK_URL isn't set, so the website wasn't told." none
expect "posts to the hook" "$hook" 0 \
  "Asked the website to rebuild." "$hook"
expect "a failed call only warns" "$hook" 22 \
  "::warning::The website deploy hook failed (curl exit 22). Its daily rebuild will pick up the release." "$hook"

if ! grep -qx -- "-X" "$bin/args" || ! grep -qx POST "$bin/args"; then
  echo "FAIL: the hook is called with POST"
  failures=$((failures + 1))
else
  echo "ok: the hook is called with POST"
fi

if [ "$failures" -ne 0 ]; then
  echo "$failures case(s) failed."
  exit 1
fi
echo "All cases passed."
