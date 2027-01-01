#!/bin/sh
# Prints an access token of the local demo Keycloak (see "Sign in" in the README):
#   keycloak/token.sh ada                 a demo user: ada, alan (customers) or grace (admin)
#   keycloak/token.sh transfer-service    the transfer-service itself
#
# The demo passwords equal the user names. A real app would never see a password: it would send the user to
# Keycloak's login page (authorization code flow with PKCE).

user=${1:?"usage: $0 ada|alan|grace|transfer-service"}
url=${KEYCLOAK_ISSUER:-http://localhost:8180/realms/bankflow}/protocol/openid-connect/token

if [ "$user" = transfer-service ]; then
  answer=$(curl -sS "$url" -d grant_type=client_credentials -d client_id=transfer-service \
    -d client_secret="${LEDGER_CLIENT_SECRET:-local-demo-secret}") || exit 1
else
  answer=$(curl -sS "$url" -d grant_type=password -d client_id=bankflow-cli \
    --data-urlencode "username=$user" --data-urlencode "password=$user") || exit 1
fi

token=$(printf '%s' "$answer" | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')
if [ -z "$token" ]; then
  echo "No token for $user: $answer" >&2
  exit 1
fi
echo "$token"
