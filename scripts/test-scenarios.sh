#!/bin/bash

echo "======================================"
echo "API Gateway & Service Mesh Test Scenarios"
echo "======================================"
echo ""

# Generate JWT token
echo "Generating JWT token..."
TOKEN=$(./scripts/generate-jwt.sh)
echo "Token: ${TOKEN:0:50}..."
echo ""

# Scenario 1: API Gateway Authentication
echo "======================================"
echo "Scenario 1: API Gateway Authentication"
echo "======================================"
echo ""

echo "Test 4.2: Normal flow Order → Payment → Notification (should succeed)"
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "headphones", "amount": 149.99}'
echo -e "\n"

# Scenario 5: Observability
echo "======================================"
echo "Scenario 5: Observability"
echo "======================================"
echo ""

echo "Making request for tracing..."
curl -X POST http://localhost:8080/api/orders \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"item": "keyboard", "amount": 79.99}'
echo -e "\n"

echo ""
echo "======================================"
echo "All scenarios completed!"
echo "======================================"
echo ""
echo "Check the following:"
echo "- Consul UI: http://localhost:8500"
echo "- Zipkin UI: http://localhost:9411"
echo "- Service logs: docker-compose logs -f <service-name>"
echo ""