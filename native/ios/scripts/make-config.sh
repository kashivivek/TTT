#!/bin/sh
# Writes Config/Config.xcconfig (git-ignored) from the repo's .env.local, then generates the Xcode project.
# Usage (on the Mac, in native/ios):  sh scripts/make-config.sh <APPLE_TEAM_ID>
set -eu
cd "$(dirname "$0")/.."
ENV=../../.env.local
[ -f "$ENV" ] || { echo "Missing $ENV (ask the owner for it; never commit it)"; exit 1; }
TEAM="${1:-${TTT_APPLE_TEAM_ID:-}}"
[ -n "$TEAM" ] || { echo "Usage: sh scripts/make-config.sh <APPLE_TEAM_ID>"; exit 1; }
val() { grep -E "^$1=" "$ENV" | head -1 | cut -d= -f2- | tr -d '"\r'; }
URL=$(val NEXT_PUBLIC_SUPABASE_URL); KEY=$(val NEXT_PUBLIC_SUPABASE_ANON_KEY)
[ -n "$URL" ] && [ -n "$KEY" ] || { echo "NEXT_PUBLIC_SUPABASE_URL / NEXT_PUBLIC_SUPABASE_ANON_KEY missing in .env.local"; exit 1; }
mkdir -p Config
# In .xcconfig files "//" starts a comment, so URLs are written as https:/$()/host.
{
  echo "TTT_SUPABASE_URL = $(echo "$URL" | sed 's#//#/$()/#')"
  echo "TTT_SUPABASE_ANON_KEY = $KEY"
  echo 'TTT_SITE_URL = https:/$()/tvtime.online'
  echo "TTT_APPLE_TEAM_ID = $TEAM"
} > Config/Config.xcconfig
echo "Wrote Config/Config.xcconfig"
if command -v xcodegen >/dev/null 2>&1; then xcodegen; else echo "Install XcodeGen (brew install xcodegen), then run: xcodegen"; fi
