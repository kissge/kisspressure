#!/usr/bin/env bash
# Creates the release signing key (once) and keystore.properties (gitignored).
# The password is generated randomly and never printed.
#
# BACK UP the keystore and keystore.properties: if they are lost, the installed app
# can no longer be updated (uninstall required).
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
KEYSTORE=${KEYSTORE:-$HOME/.android/kisspressure-release.jks}
PROPS=${KEYSTORE_PROPERTIES:-$ROOT/keystore.properties}
ALIAS=kisspressure

KEYTOOL=keytool
[[ -n ${JAVA_HOME:-} ]] && KEYTOOL=$JAVA_HOME/bin/keytool

if [[ -f $KEYSTORE ]]; then
  [[ -f $PROPS ]] || { echo "error: $KEYSTORE exists but $PROPS is missing; restore it from your backup." >&2; exit 1; }
  echo "Signing key already set up."
  exit 0
fi

mkdir -p "$(dirname "$KEYSTORE")"
SIGNING_PASSWORD=$(openssl rand -base64 32 | tr -d '/+=\n')
export SIGNING_PASSWORD
"$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -alias "$ALIAS" \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=kisspressure" \
  -storepass:env SIGNING_PASSWORD -keypass:env SIGNING_PASSWORD >/dev/null 2>&1
chmod 600 "$KEYSTORE"
(
  umask 077
  printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=%s\nkeyPassword=%s\n' \
    "$KEYSTORE" "$SIGNING_PASSWORD" "$ALIAS" "$SIGNING_PASSWORD" > "$PROPS"
)
echo "Created $KEYSTORE and $PROPS"
