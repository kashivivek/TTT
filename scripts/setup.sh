#!/bin/sh
# One-command setup / health check for a new machine. Safe to re-run; never prints secret values.
#   npm run setup     install deps + check everything
#   npm run doctor    check only (no install, no type-check)
set -u
cd "$(dirname "$0")/.."

CHECK_ONLY=0
[ "${1:-}" = "--check" ] && CHECK_ONLY=1

ok()   { printf "  \033[32m✓\033[0m %s\n" "$1"; }
warn() { printf "  \033[33m!\033[0m %s\n" "$1"; WARNS=$((WARNS + 1)); }
fail() { printf "  \033[31m✗\033[0m %s\n" "$1"; FAILS=$((FAILS + 1)); }
WARNS=0
FAILS=0
PUBLIC_REGISTRY="https://registry.npmjs.org"

echo "== Tools"
if command -v node >/dev/null 2>&1; then
  NODE_MAJOR=$(node -p 'process.versions.node.split(".")[0]')
  WANT=$(cat .nvmrc 2>/dev/null || echo 22)
  if [ "$NODE_MAJOR" -ge "$WANT" ]; then ok "node $(node -v)"; else fail "node $(node -v) — need $WANT+ (nvm install $WANT)"; fi
else
  fail "node not installed (https://nodejs.org or: brew install node@22)"
fi
command -v git >/dev/null 2>&1 && ok "git" || fail "git not installed"

GIT_EMAIL=$(git config user.email 2>/dev/null || true)
if [ "$GIT_EMAIL" = "kashivivek@gmail.com" ]; then ok "git identity $GIT_EMAIL"
else warn "git user.email is '$GIT_EMAIL' — run: git config user.email kashivivek@gmail.com (in this repo)"; fi

if [ -x "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" ] || [ -x "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge" ]; then
  ok "Chrome/Edge (store-assets/render.sh)"
else
  warn "Chrome/Edge not found — only needed to re-render store images"
fi

if command -v java >/dev/null 2>&1 && java -version >/dev/null 2>&1; then ok "java (Android builds)"
else warn "java not found — only needed for Android builds (install Android Studio, it bundles a JDK)"; fi
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
[ -d "$SDK" ] && ok "Android SDK at $SDK" || warn "Android SDK not found — only needed for Android builds (Android Studio → SDK Manager)"

echo "== Network (warnings only; corporate VPN blocks some of these — see README Gotchas)"
# Match on expected response content, so a proxy/McAfee block page doesn't count as reachable.
probe() { curl -s --max-time 6 "$1" 2>/dev/null | grep -q "$2"; }
NPM_OK=0
if probe "$PUBLIC_REGISTRY/react/latest" '"name":"react"'; then ok "npm registry (registry.npmjs.org)"; NPM_OK=1
else warn "npm registry unreachable — installs will fail (VPN?)"; fi
probe "https://api.themoviedb.org/3/configuration" 'status_' && ok "TMDB API" \
  || warn "TMDB unreachable — show data won't load locally (VPN?)"
probe "https://services.gradle.org/versions/current" '"version"' && ok "Gradle downloads" \
  || warn "Gradle unreachable — Android builds will fail (VPN?)"

echo "== Dependencies"
if [ "$CHECK_ONLY" -eq 0 ] && [ "$NPM_OK" -eq 0 ]; then
  # npm ci deletes node_modules before downloading, so don't start it when the registry is blocked.
  warn "skipped npm ci (registry unreachable) — kept existing node_modules; re-run off VPN"
  [ -d node_modules ] || fail "node_modules missing and registry unreachable — disconnect VPN and re-run"
elif [ "$CHECK_ONLY" -eq 0 ]; then
  if npm ci --registry="$PUBLIC_REGISTRY" --no-audit --no-fund >/tmp/ttt-npm-ci.log 2>&1; then
    ok "npm ci (public registry)"
  else
    fail "npm ci failed — see /tmp/ttt-npm-ci.log (on corporate VPN? try off VPN)"
  fi
else
  [ -d node_modules ] && ok "node_modules present" || fail "node_modules missing — run: npm run setup"
fi
NON_PUBLIC=$(grep '"resolved"' package-lock.json | grep -vc "$PUBLIC_REGISTRY" || true)
[ "$NON_PUBLIC" = "0" ] && ok "package-lock.json uses only the public registry" \
  || fail "package-lock.json has $NON_PUBLIC non-public URLs — Vercel can't install them (see README Gotchas)"

echo "== Secrets (git-ignored files)"
if [ ! -f .env.local ]; then
  cp .env.local.example .env.local
  warn ".env.local created from the example — fill it in, or run: npm run secrets:restore <backup>"
fi
env_val() { grep -E "^$1=" "$2" 2>/dev/null | head -1 | cut -d= -f2-; }
# Set = non-empty and not the placeholder from .env.local.example.
has_value() {
  v=$(env_val "$1" .env.local)
  [ -n "$v" ] && [ "$v" != "$(env_val "$1" .env.local.example)" ]
}
for k in NEXT_PUBLIC_SUPABASE_URL NEXT_PUBLIC_SUPABASE_ANON_KEY TMDB_API_KEY; do
  has_value "$k" && ok "$k" || fail "$k not set in .env.local (required)"
done
for k in SUPABASE_SERVICE_ROLE_KEY CRON_SECRET GROQ_API_KEY RESEND_API_KEY NEXT_PUBLIC_VAPID_PUBLIC_KEY VAPID_PRIVATE_KEY NEXT_PUBLIC_POSTHOG_KEY; do
  has_value "$k" && ok "$k" || warn "$k not set (feature disabled locally)"
done
[ -f android/app/google-services.json ] && ok "android/app/google-services.json" \
  || warn "android/app/google-services.json missing — restore backup or Firebase → Project settings → Android app"
if [ -f android/upload-keystore.jks ] && [ -f android/keystore.properties ]; then
  ok "Android upload key (android/upload-keystore.jks + keystore.properties)"
else
  warn "Android upload key missing — restore it from your secrets backup. Do NOT generate a new one unless the old key is truly lost (needs Play Console key reset)"
fi

if [ "$CHECK_ONLY" -eq 0 ] && [ "$FAILS" -eq 0 ]; then
  echo "== Type-check"
  if npx tsc --noEmit >/tmp/ttt-tsc.log 2>&1; then ok "tsc --noEmit"; else fail "type errors — see /tmp/ttt-tsc.log"; fi
fi

echo ""
if [ "$FAILS" -gt 0 ]; then
  printf "\033[31m%s problem(s)\033[0m, %s warning(s). Fix the ✗ items, then re-run.\n" "$FAILS" "$WARNS"
  exit 1
fi
printf "\033[32mReady.\033[0m %s warning(s). Next: npm run dev → http://localhost:3000\n" "$WARNS"
