#!/bin/bash

# JWT Generation Script
# Generates a JWT token for testing API Gateway authentication

SECRET="aVduZlVlK25yRHdCckpUeWJ3U3hQblZGVkZ6N0tHcDQ="
HEADER='{"alg":"HS256","typ":"JWT"}'
PAYLOAD='{"sub":"user123","role":"customer","iat":1609459200,"exp":9999999999}'

# Base64 URL encode function
base64url_encode() {
    echo -n "$1" | base64 | tr -d '=' | tr '+/' '-_' | tr -d '\n'
}

# Generate token
HEADER_B64=$(base64url_encode "$HEADER")
PAYLOAD_B64=$(base64url_encode "$PAYLOAD")
SIGNATURE=$(echo -n "${HEADER_B64}.${PAYLOAD_B64}" | openssl dgst -sha256 -hmac "$SECRET" -binary | base64 | tr -d '=' | tr '+/' '-_' | tr -d '\n')

TOKEN="${HEADER_B64}.${PAYLOAD_B64}.${SIGNATURE}"

echo "$TOKEN"