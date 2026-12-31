#!/usr/bin/env bash
# Generates a strong RSA-4096 release keystore and creates local keystore.properties (git-ignored).
# Keep both files backed up offline: losing your upload/release key complicates app store updates.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if [ -f keystore.properties ]; then
    echo "keystore.properties already exists. Refusing to overwrite (protecting existing signing key)."
    exit 1
fi

KEYSTORE_FILE="${1:-soundtrace-release.jks}"
ALIAS="${2:-soundtrace}"

if [ -f "$KEYSTORE_FILE" ]; then
    echo "$KEYSTORE_FILE already exists. Refusing to overwrite."
    exit 1
fi

STORE_PASS="$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))' 2>/dev/null || python -c 'import secrets; print(secrets.token_urlsafe(24))')"

keytool -genkeypair -v \
    -keystore "$KEYSTORE_FILE" \
    -storepass "$STORE_PASS" \
    -keypass "$STORE_PASS" \
    -alias "$ALIAS" \
    -keyalg RSA -keysize 4096 -validity 10000 \
    -dname "CN=SuiShengJi, OU=Mobile, O=SuiShengJi, L=Beijing, ST=Beijing, C=CN"

cat > keystore.properties <<EOF
storeFile=../$KEYSTORE_FILE
storePassword=$STORE_PASS
keyAlias=$ALIAS
keyPassword=$STORE_PASS
EOF

echo "Created $KEYSTORE_FILE and keystore.properties (both ignored by .gitignore)."
echo "IMPORTANT: Store Password (save offline in password manager): $STORE_PASS"
