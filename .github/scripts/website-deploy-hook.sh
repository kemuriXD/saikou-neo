#!/usr/bin/env bash
# Tells the website a release went out, so it rebuilds and links the new APK.
# Calls the deploy hook in WEBSITE_DEPLOY_HOOK_URL. The release is already
# published by then, so this never fails the run: a missing secret or a failed
# call leaves a warning, and the website's daily rebuild catches up.
set -uo pipefail

if [ -z "${WEBSITE_DEPLOY_HOOK_URL:-}" ]; then
  echo "::notice::WEBSITE_DEPLOY_HOOK_URL isn't set, so the website wasn't told."
  exit 0
fi

if curl --fail --silent --show-error --output /dev/null --max-time 30 \
  --retry 3 --retry-all-errors -X POST "$WEBSITE_DEPLOY_HOOK_URL"; then
  echo "Asked the website to rebuild."
else
  echo "::warning::The website deploy hook failed (curl exit $?). Its daily rebuild will pick up the release."
fi
exit 0
