#!/bin/sh
# Xcode Cloud runs this on Apple's Mac after cloning, before building.
# It writes the git-ignored config and Firebase file from the workflow's environment variables,
# gives every build a unique build number, and regenerates TTT.xcodeproj from project.yml
# (so new Swift files are picked up without anyone opening Xcode).
#
# Workflow environment variables (Xcode Cloud -> workflow -> Environment):
#   TTT_SUPABASE_URL, TTT_SUPABASE_ANON_KEY, TTT_APPLE_TEAM_ID
#   GOOGLE_SERVICE_INFO_B64  (secret: base64 of GoogleService-Info.plist)
set -eu
cd "$CI_PRIMARY_REPOSITORY_PATH/native/ios"

: "${TTT_SUPABASE_URL:?Set TTT_SUPABASE_URL in the Xcode Cloud workflow environment}"
: "${TTT_SUPABASE_ANON_KEY:?Set TTT_SUPABASE_ANON_KEY in the Xcode Cloud workflow environment}"
: "${TTT_APPLE_TEAM_ID:?Set TTT_APPLE_TEAM_ID in the Xcode Cloud workflow environment}"

mkdir -p Config
# In .xcconfig files "//" starts a comment, so URLs are written as https:/$()/host.
{
  echo "TTT_SUPABASE_URL = $(printf %s "$TTT_SUPABASE_URL" | sed 's#//#/$()/#')"
  echo "TTT_SUPABASE_ANON_KEY = $TTT_SUPABASE_ANON_KEY"
  echo 'TTT_SITE_URL = https:/$()/tvtime.online'
  echo "TTT_APPLE_TEAM_ID = $TTT_APPLE_TEAM_ID"
} > Config/Config.xcconfig

if [ -n "${GOOGLE_SERVICE_INFO_B64:-}" ]; then
  printf %s "$GOOGLE_SERVICE_INFO_B64" | base64 --decode > TTT/GoogleService-Info.plist
  echo "Wrote GoogleService-Info.plist"
else
  echo "warning: GOOGLE_SERVICE_INFO_B64 not set; push notifications are off in this build"
fi

# App Store Connect rejects a repeated build number, so use Xcode Cloud's counter.
sed -i '' "s/CURRENT_PROJECT_VERSION: \"[0-9]*\"/CURRENT_PROJECT_VERSION: \"${CI_BUILD_NUMBER:-1}\"/" project.yml

# Keep the committed Swift package versions as the starting point.
RESOLVED=TTT.xcodeproj/project.xcworkspace/xcshareddata/swiftpm/Package.resolved
KEEP="${TMPDIR:-/tmp}/ttt-Package.resolved"
[ -f "$RESOLVED" ] && cp "$RESOLVED" "$KEEP"

brew install xcodegen
xcodegen

if [ -f "$KEEP" ]; then mkdir -p "$(dirname "$RESOLVED")"; cp "$KEEP" "$RESOLVED"; fi

# Xcode Cloud refuses to resolve packages itself and fails if Package.resolved is missing a dependency,
# so bring it up to date here (no-op when it already matches).
# Xcode Cloud turns automatic resolution off machine-wide; allow it for this one refresh.
defaults write com.apple.dt.Xcode IDEPackageOnlyUseVersionsFromResolvedFile -bool NO
defaults write com.apple.dt.Xcode IDEDisableAutomaticPackageResolution -bool NO
xcodebuild -resolvePackageDependencies -project TTT.xcodeproj -scheme TTT -scmProvider system > "${TMPDIR:-/tmp}/ttt-resolve.log" 2>&1 \
  || { tail -20 "${TMPDIR:-/tmp}/ttt-resolve.log"; echo "error: package resolution failed"; exit 1; }
grep -q swift-issue-reporting "$RESOLVED" && echo "Package.resolved is up to date" || { echo "error: Package.resolved still missing swift-issue-reporting"; exit 1; }
echo "Project generated (build ${CI_BUILD_NUMBER:-local})"
