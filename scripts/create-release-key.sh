#!/usr/bin/env bash
# Creates the key that signs Lacinho's releases, and stores it as two GitHub Actions secrets.
# Run it once. See docs/releasing.md.
set -euo pipefail
umask 077

repo=cjdcordeiro/lacinho
key="$HOME/lacinho-release.p12"
note="$HOME/lacinho-release-password.txt"

secrets=$(gh secret list --repo "$repo")
if grep -q '^RELEASE_KEYSTORE[[:space:]]' <<< "$secrets"; then
  echo "A release key already exists. A new one would stop people from updating the app, so nothing was changed." >&2
  exit 1
fi

# A key file without the secret is left from a run that was cut short, so use it again.
if [ ! -e "$key" ]; then
  tmp=$(mktemp -d)
  trap 'rm -rf "$tmp"' EXIT
  openssl rand -hex 16 > "$note"
  openssl req -x509 -newkey rsa:4096 -noenc -sha256 -days 10000 -subj "/CN=Lacinho" \
    -keyout "$tmp/key.pem" -out "$tmp/cert.pem" 2> /dev/null
  openssl pkcs12 -export -name lacinho -inkey "$tmp/key.pem" -in "$tmp/cert.pem" \
    -passout "file:$note" -out "$tmp/release.p12"
  mv "$tmp/release.p12" "$key"
fi
password=$(cat "$note")

printf %s "$password" | gh secret set RELEASE_KEYSTORE_PASSWORD --repo "$repo"
base64 < "$key" | tr -d '\n' | gh secret set RELEASE_KEYSTORE --repo "$repo"

echo
echo "Key:      $key"
echo "Password: $password"
echo "Back up both now, in different places. GitHub can't show them again."
