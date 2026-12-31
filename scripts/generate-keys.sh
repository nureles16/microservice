#!/usr/bin/env bash
# Creates the JWT signing key and a .env file with random passwords. Existing files are never changed.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -f keys/jwt-private.pem ]; then
    echo "keys/jwt-private.pem exists, not changed"
else
    mkdir -p keys
    chmod 700 keys
    openssl genpkey -quiet -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out keys/jwt-private.pem
    # The container user must be able to read the file. The folder itself is closed to other users.
    chmod 644 keys/jwt-private.pem
    echo "Created keys/jwt-private.pem"
fi

if [ -f .env ]; then
    echo ".env exists, not changed"
else
    (
        umask 077
        while IFS= read -r line || [ -n "$line" ]; do
            line="${line%$'\r'}"
            case "$line" in
                *PASSWORD=*) echo "${line%%=*}=$(openssl rand -hex 16)" ;;
                *) echo "$line" ;;
            esac
        done < .env.example > .env
    )
    echo "Created .env with random passwords"
fi
