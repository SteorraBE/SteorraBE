#!/usr/bin/env bash
set -euo pipefail

COMMIT="f02aa5bd4d07417e04e51f51ab0f21a7b6785263"
URL="https://raw.githubusercontent.com/axolotl-pm/BedrockData/${COMMIT}/canonical_block_states.nbt"
DEST="data/bedrock/1.26.70/canonical_block_states.nbt"
SHA256="51dd86845922794a3973aeed9b84a88be596b048255757dd9f880112aac9c9d6"

mkdir -p "$(dirname "$DEST")"
printf 'Downloading canonical Bedrock block palette...\n'
TEMP="$(mktemp "${DEST}.XXXXXX.tmp")"
trap 'rm -f "$TEMP"' EXIT
curl --fail --location --show-error --silent "$URL" --output "$TEMP"

if command -v sha256sum >/dev/null; then
    checksum="$(sha256sum "$TEMP")"
else
    checksum="$(shasum -a 256 "$TEMP")"
fi
if [[ "${checksum%% *}" != "$SHA256" ]]; then
    printf 'Downloaded palette checksum does not match\n' >&2
    exit 1
fi
mv -f "$TEMP" "$DEST"

printf 'Installed %s (%s bytes)\n' "$DEST" "$(wc -c < "$DEST" | tr -d ' ')"
