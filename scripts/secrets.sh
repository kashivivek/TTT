#!/bin/sh
# Encrypted backup/restore of every git-ignored secret needed to build and ship TTT.
#   npm run secrets:backup                     → ~/TTT-secrets-YYYYMMDD.tar.enc (asks for a passphrase)
#   npm run secrets:restore -- <file.tar.enc>  → puts the files back into the repo
# Keep the .tar.enc somewhere safe and off this laptop (e.g. personal cloud drive) and the passphrase in a password manager.
set -eu
cd "$(dirname "$0")/.."

FILES=".env.local android/app/google-services.json android/upload-keystore.jks android/keystore.properties"
# Passphrase is prompted for; set TTT_SECRETS_PASS to run non-interactively.
PASS_ARG=""
[ -n "${TTT_SECRETS_PASS:-}" ] && PASS_ARG="-pass env:TTT_SECRETS_PASS"

case "${1:-}" in
  backup)
    PRESENT=""
    for f in $FILES; do
      if [ -f "$f" ]; then PRESENT="$PRESENT $f"; else echo "skip (missing): $f"; fi
    done
    [ -n "$PRESENT" ] || { echo "Nothing to back up."; exit 1; }
    OUT="${2:-$HOME/TTT-secrets-$(date +%Y%m%d).tar.enc}"
    # shellcheck disable=SC2086
    tar -czf - $PRESENT | openssl enc -aes-256-cbc -salt -pbkdf2 -iter 200000 $PASS_ARG -out "$OUT"
    chmod 600 "$OUT"
    echo "Backed up:$PRESENT"
    echo "→ $OUT  (store it off this machine; keep the passphrase in a password manager)"
    ;;
  restore)
    IN="${2:-}"
    [ -f "$IN" ] || { echo "Usage: npm run secrets:restore -- <file.tar.enc>"; exit 1; }
    # shellcheck disable=SC2086
    openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 $PASS_ARG -in "$IN" | tar -xzf -
    echo "Restored. Run: npm run doctor"
    ;;
  *)
    echo "Usage: sh scripts/secrets.sh backup [out-file] | restore <file.tar.enc>"
    exit 1
    ;;
esac
