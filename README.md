# API Gateway & Service Mesh Learning Project

This repository demonstrates the key differences between **API Gateway** and **Service Mesh** patterns using Spring Boot microservices.

## What You'll Learn

- **API Gateway**: User authentication (JWT), rate limiting, centralized routing, edge security
- **Service Mesh**: Service discovery, mTLS encryption, service-to-service authorization, circuit breakers, distributed tracing

## Prerequisites

- Java 17+
- Docker & Docker Compose
- Maven 3.8+
- curl (for testing)
- bash (for scripts)

## Quick Start

```bash
# Build all services
mvn clean package

# Docker engine should be running

# Start infrastructure
docker-compose up -d

# Wait for services to be healthy (30-60 seconds)
docker-compose ps

# Generate JWT token
chmod +x scripts/*.sh
./scripts/generate-jwt.sh

## Configure Consul Intentions

After services start, set up authorization policies:

1. Open Consul UI: http://localhost:8500
2. Go to "Intentions" tab
3. Click "Create"
4. Add these rules:
   - Source: order-service → Destination: payment-service → **Allow**
   - Source: payment-service → Destination: notification-service → **Allow**
   - Source: order-service → Destination: notification-service → **Deny**
   
 OR
 
consul intention create -allow order-service payment-service
consul intention create -allow payment-service notification-service
consul intention create -deny order-service notification-service  

# Run test scenarios
./scripts/test-scenarios.sh
```

## 🏗️ Architecture

```
External Client
      ↓ (JWT auth)
[API Gateway - Spring Cloud Gateway] :8080
      ↓
[Order Service :8081] → [Payment Service :8082] → [Notification Service :8083]
      ↑____________________↑_________________________↑
              Service Mesh (Consul Connect)
              - Service Discovery
              - mTLS encryption
              - Load Balancing
              - Health Checks
```

### Components

- **API Gateway (Port 8080)**: Entry point with JWT authentication and rate limiting
- **Order Service (Port 8081)**: Creates orders, calls payment service with circuit breaker
- **Payment Service (Port 8082)**: Processes payments, calls notification service
- **Notification Service (Port 8083)**: Sends notifications
- **Consul (Port 8500)**: Service mesh control plane for service discovery and configuration
- **Zipkin (Port 9411)**: Distributed tracing UI

## Understanding Control Plane vs Data Plane

### Control Plane (Consul Server)

**What it does**: Manages service registry, distributes mTLS certificates, enforces authorization policies

**How to explore**:
```bash
# Open Consul UI
open http://localhost:8500

# Navigate to Services → See all registered services
# Navigate to Intentions → See authorization policies
# Check registration logs
docker logs consul-server
```

**Key responsibilities**:
- Service registration and health checking
- Certificate management for mTLS
- Policy enforcement (Consul Intentions)
- Configuration distribution

### Data Plane (Services + Envoy Sidecars)

**What it does**: Handles actual request traffic, performs encryption, makes load balancing decisions

**How to explore**:
```bash
# Make a request
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'

# Check service logs
docker logs order-service

# Look for: "Calling payment-service via service discovery"
# Payment Service receives decrypted request (app doesn't handle TLS)
```

**Key responsibilities**:
- Request routing and load balancing
- mTLS encryption/decryption
- Circuit breaker execution
- Metrics collection

**Key Insight**: The control plane configures *how* traffic should flow, but the data plane *actually flows* the traffic. Control plane can be temporarily down and requests still work with last-known configuration.

## Scenarios to Try

### Scenario 1: API Gateway Authentication & Rate Limiting

**Demonstrates**: JWT validation, rate limiting at the edge

```bash
# Generate JWT token
TOKEN=$(./scripts/generate-jwt.sh)

# Authenticated request (SUCCESS)
curl -X POST http://localhost:8080/api/orders \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'

# Without JWT (FAIL - 401)
curl -X POST http://localhost:8080/api/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'

# Exceed rate limit (11th request returns 429)
for i in {1..11}; do
  curl -X POST http://localhost:8080/api/orders \
    -H "Authorization: Bearer $TOKEN" \
    -H "Content-Type: application/json" \
    -d "{\"item\": \"item-$i\", \"amount\": 10.00}"
done
```

**What to observe**:
- Gateway logs: JWT validation messages
- Gateway logs: Rate limit exceeded warning
- Custom header `X-Gateway-Request: true` added to downstream requests

### Scenario 2: Service Mesh Happy Path

**Demonstrates**: Service discovery, mTLS, distributed tracing

```bash
# Create order (flows through: Order → Payment → Notification)
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'
```

**What to observe**:
- **Consul UI** (http://localhost:8500): All services registered and healthy
- **Service logs**: Order service calls `payment-service` by name (not IP)
- **Zipkin UI** (http://localhost:9411): Single trace across all 3 services
- **H2 Console**: Records in orders, payments, notifications tables

### Scenario 3: Circuit Breaker in Action

**Demonstrates**: Resilience4j circuit breaker protecting against cascading failures

```bash
# Trigger failures to open circuit breaker
for i in {1..10}; do
  curl -X POST http://localhost:8082/payments/fail \
    -H "Content-Type: application/json" \
    -d '{"orderId": "test", "amount": 100}'
done

# Now create order (circuit is OPEN, uses fallback)
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'
```

**What to observe**:
- Order service logs: "Circuit breaker OPEN - using fallback"
- Order created with status `PAYMENT_PENDING` (fallback response)
- Payment service NOT called (circuit is open)
- After 10 seconds, circuit enters `HALF_OPEN` state (try another request)

**Key insight**: Circuit breaker prevents cascading failures by failing fast when downstream services are unhealthy.

### Scenario 4: Service Authorization (Consul Intentions)

**Demonstrates**: Service-to-service authorization policies

```bash
# ❌ Direct Order → Notification (DENIED by Consul Intention)
curl -X POST http://localhost:8081/orders/test-notification \
  -H "Content-Type: application/json" \
  -d '{"message": "test"}'

# ✅ Normal flow Order → Payment → Notification (ALLOWED)
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'
```

**What to observe**:
- **Consul UI Intentions**: Shows `order-service → notification-service` = DENY
- **Consul UI Intentions**: Shows `payment-service → notification-service` = ALLOW
- Order service logs: Connection to Notification denied
- Payment service logs: Connection to Notification allowed

**Key insight**: Service mesh enforces service-to-service authorization at the infrastructure level, not in application code.

### Scenario 5: Distributed Tracing

**Demonstrates**: End-to-end request visibility

```bash
# Make authenticated request
TOKEN=$(./scripts/generate-jwt.sh)
curl -X POST http://localhost:8080/api/orders \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'

# Open Zipkin UI
open http://localhost:9411
```

**What to observe**:
- **Zipkin UI**: Click "Find Traces" → See trace with 4 spans:
    1. Gateway (entry point)
    2. Order Service
    3. Payment Service
    4. Notification Service
- **Trace timing**: See where time is spent in the flow
- **Service logs**: Same trace ID propagated across all services
- **Dependencies**: Visual service topology in Zipkin

## 🔑 Key Concepts Demonstrated

### API Gateway Responsibilities

| Feature | Description | Location |
|---------|-------------|----------|
| ✅ User Authentication | JWT validation | `JwtAuthenticationFilter.java` |
| ✅ Centralized Routing | Route `/api/orders` to Order Service | `application.yml` |
| ✅ Rate Limiting | 10 requests per minute per IP | `RateLimitingGatewayFilterFactory.java` |
| ✅ Request Transformation | Add custom headers | Gateway filters |
| ✅ Edge Security | Single entry point for external clients | Gateway architecture |

### Service Mesh Responsibilities

| Feature | Description | Location |
|---------|-------------|----------|
| ✅ Service Discovery | Dynamic service lookup via Consul | `OrderService.java` |
| ✅ Service-to-Service mTLS | Automatic encryption (no code) | Consul Connect |
| ✅ Service Authorization | Consul Intentions policies | Consul UI |
| ✅ Client-Side Load Balancing | Distribute calls across instances | Service discovery |
| ✅ Circuit Breakers | Prevent cascading failures | `@CircuitBreaker` annotation |
| ✅ Retry Logic | Automatic retries on failures | `@Retry` annotation |
| ✅ Health Checks | Monitor service health | `/actuator/health` |
| ✅ Distributed Tracing | Request flow visibility | Spring Cloud Sleuth + Zipkin |

### Architectural Difference

**API Gateway**:
- Focuses on **edge security** and **API product management**
- Knows about **users, API keys, rate limits**
- Authenticates **external clients**
- Single point of entry

**Service Mesh**:
- Focuses on **internal connectivity** and **infrastructure resilience**
- Knows about **services, certificates, health**
- Authenticates **services to each other**
- Distributed across all services

**They complement each other**: Gateway secures the edge, mesh secures the interior.

## Key Files to Explore

```
gateway/src/main/resources/application.yml
  → See routing rules, JWT config, rate limiting

gateway/src/main/java/.../JwtAuthenticationFilter.java
  → See JWT validation logic

order-service/src/main/java/.../OrderService.java
  → See circuit breaker annotations, service discovery calls

order-service/src/main/resources/application.yml
  → See Consul registration, Resilience4j config

docker-compose.yml
  → See Consul and Zipkin configuration

scripts/test-scenarios.sh
  → All test scenarios in one script
```

## Configuration Details

### Consul Service Registration

Each service automatically registers with Consul on startup:

```yaml
spring:
  cloud:
    consul:
      discovery:
        enabled: true
        health-check-path: /actuator/health
        health-check-interval: 10s
```

### Circuit Breaker Configuration

```yaml
resilience4j:
  circuitbreaker:
    instances:
      payment:
        slidingWindowSize: 10          # Look at last 10 calls
        failureRateThreshold: 50       # Open if 50% fail
        waitDurationInOpenState: 10000 # Wait 10s before half-open
```

### Distributed Tracing

```yaml
spring:
  zipkin:
    base-url: http://zipkin:9411
  sleuth:
    sampler:
      probability: 1.0  # Trace 100% of requests (for demo)
```

## Troubleshooting

### Services not starting
```bash
# Check container status
docker-compose ps

# Check logs for specific service
docker-compose logs gateway
docker-compose logs order-service

# Restart specific service
docker-compose restart order-service
```

### JWT authentication failing
```bash
# Regenerate token
./scripts/generate-jwt.sh

# Verify token format (should have 3 parts separated by dots)
echo $TOKEN | tr '.' '\n' | wc -l  # Should output 3
```

### Circuit breaker not opening
```bash
# Ensure you've triggered enough failures (at least 5 out of 10)
# Check circuit breaker state
curl http://localhost:8081/actuator/health | jq '.components.circuitBreakers'
```

### Consul UI not accessible
```bash
# Wait for Consul to be fully started (30-60 seconds)
docker-compose logs consul

# Check if Consul is healthy
curl http://localhost:8500/v1/status/leader
```

### Services not discovering each other
```bash
# Check if services are registered in Consul
curl http://localhost:8500/v1/catalog/services

# Check specific service instances
curl http://localhost:8500/v1/catalog/service/payment-service
```

## Testing Tips

### View H2 Database Console

```bash
# Order Service
open http://localhost:8081/h2-console
# JDBC URL: jdbc:h2:mem:orderdb

# Payment Service
open http://localhost:8082/h2-console
# JDBC URL: jdbc:h2:mem:paymentdb

# Notification Service
open http://localhost:8083/h2-console
# JDBC URL: jdbc:h2:mem:notificationdb
```

### Follow Service Logs in Real-Time

```bash
# All services
docker-compose logs -f

# Specific service
docker-compose logs -f order-service

# Multiple services
docker-compose logs -f order-service payment-service
```

### Check Circuit Breaker Metrics

```bash
# Get circuit breaker status
curl http://localhost:8081/actuator/circuitbreakers | jq

# Get detailed health including circuit breakers
curl http://localhost:8081/actuator/health | jq
```

## Cleanup

```bash
# Stop all services
docker-compose down

# Stop and remove volumes (clears all data)
docker-compose down -v

# Remove built artifacts
mvn clean
```

## Learning Resources

- [Spring Cloud Gateway Documentation](https://spring.io/projects/spring-cloud-gateway)
- [Consul Connect Documentation](https://www.consul.io/docs/connect)
- [Resilience4j Documentation](https://resilience4j.readme.io/)
- [Spring Cloud Sleuth Documentation](https://spring.io/projects/spring-cloud-sleuth)
- [Zipkin Documentation](https://zipkin.io/)

## Notes

- This is a **learning project** - not production-ready
- JWT secret is hardcoded (use environment variables in production)
- In-memory rate limiting (use Redis in production)
- H2 database (use PostgreSQL/MySQL in production)
- No TLS on gateway (add HTTPS in production)
- Simplified error handling (add comprehensive error handling in production)