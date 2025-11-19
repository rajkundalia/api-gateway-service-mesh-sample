# API Gateway & Service Mesh Learning Project

This repository demonstrates the key differences between **API Gateway** and **Service Mesh** patterns using Spring Boot microservices.

## What You'll Learn

- **API Gateway**: User authentication (JWT), rate limiting, centralized routing, edge security
- **Service Mesh**: Service discovery, mTLS encryption [not implemented], circuit breakers, distributed tracing
**Note**: Actual Service Mesh was too difficult to implement in local, however in Consul page you can see what can be done; not that I did not try it, but it went above the scope of my learning exercise.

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

# IMPORTANT: Wait additional 30 seconds for service discovery to complete
sleep 30

# Please note that if you're using Windows Laptop - I am sure you can use some way to run the shell scripts.
# Generate JWT token
chmod +x scripts/*.sh
./scripts/generate-jwt.sh

## Configure Consul Intentions

After services start, set up authorization policies (would not work, but you can perform the exercise):

1. Open Consul UI: http://localhost:8500
2. Go to "Intentions" tab
3. Click "Create"
4. Add these rules:
   - Source: order-service → Destination: payment-service → **Allow**
   - Source: payment-service → Destination: notification-service → **Allow**
   - Source: order-service → Destination: notification-service → **Deny**
   
# Note: In our case, this would not work since without Consul Connect sidecars (Envoy proxies), Intentions aren't enforced. 
# Services just use Consul for DNS/discovery. I tried to implement this but it was becoming very complex and hence 
# I handled it at application level.
   

# Run test scenarios (includes assertions and colored output)
./scripts/test-scenarios.sh
```

## Architecture

```
External Client
      ↓ (JWT auth)
[API Gateway - Spring Cloud Gateway] :8080
      ↓
[Order Service :8081] → [Payment Service :8082] → [Notification Service :8083]
      ↑____________________↑_________________________↑
              Service Mesh (Consul Connect) [was supposed to be using Consul but seemed impossible to make it work and now it is (Application-level)]
              - Service Discovery
              - mTLS encryption
              - Load Balancing
              - Health Checks
```

### Components

- **API Gateway (Port 8080)**: Entry point with JWT authentication and rate limiting
- **Order Service (Port 8081)**: Creates orders, calls payment service with circuit breaker
- **Payment Service (Port 8082)**: Processes payments, calls notification service
- **Notification Service (Port 8083)**: Sends notifications with authorization checks (authorization check was supposed to be using Consul Intentions but could not make it work)
- **Consul (Port 8500)**: Service registry for service discovery
![img_1.png](img_1.png)
- **Zipkin (Port 9411)**: Distributed tracing UI
![img.png](img.png)

## Understanding Control Plane vs Data Plane

### Control Plane (Consul Server)

**What it does**: Manages service registry and health monitoring (was also supposed to enforce Authorization policies, but did not work)

**How to explore**:
```bash
# Open Consul UI
open http://localhost:8500

# Navigate to Services → See all registered services
# Navigate to Intentions → See authorization policies [you can still try this - it would give you a good idea]
# Check registration logs
docker logs consul-server
```

**Key responsibilities**:
- Service registration and health checking
- Service discovery information distribution
- Configuration management

### Data Plane (Services)

**What it does**: Handles actual request traffic, implements business logic, performs resilience patterns

**How to explore**:
```bash
# Make a request
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'

# Check service logs
docker logs order-service

# Look for: "Calling payment-service via service discovery"
```

**Key responsibilities**:
- Request routing via service discovery
- Circuit breaker execution
- Authorization enforcement
- Metrics collection
- Distributed tracing

### Service Authorization

**Implementation**: Application-level authorization using custom headers [Was supposed to use Consul Intentions but it did not seem feasible in local]

**How it works**:
- Each service identifies itself via `X-Calling-Service` header
- Notification Service enforces authorization policy:
  - ✅ payment-service → notification-service (ALLOWED)
  - ❌ order-service → notification-service (DENIED)

**Note**: This demonstrates the *concept* of service-to-service authorization. In a production service mesh (Istio, Linkerd, Consul Connect with sidecars), these policies would be enforced at the infrastructure level by sidecar proxies using mTLS certificates, not custom headers.

**How to explore**:
```bash
# Direct call from Order Service (DENIED)
curl -X POST http://localhost:8081/orders/test-notification \
  -H "Content-Type: application/json" \
  -d '{"message": "test"}'
# Returns: 403 Forbidden

# Normal flow: Order → Payment → Notification (ALLOWED)
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'
# Returns: 200 OK, order completed
```

**Key Insight**: The control plane configures *how* services should discover each other; the data plane *actually handles* the traffic and enforces policies.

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

**Demonstrates**: Service discovery, distributed tracing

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
# Enable failure simulation mode
curl -X GET http://localhost:8082/payments/simulate-failure/enable

# Trigger failures to open circuit breaker
for i in {1..10}; do
  curl -X POST http://localhost:8081/orders \
    -H "Content-Type: application/json" \
    -d '{"item": "test-item-'$i'", "amount": 100}'
done

# Wait 2 seconds for circuit breaker to open
sleep 2

# Now create order (circuit is OPEN, uses fallback)
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'

# Disable failure simulation
curl -X POST http://localhost:8082/payments/simulate-failure/disable

# Wait 12 seconds for HALF_OPEN state
sleep 12
```

**What to observe**:
- Payment service logs: Failure simulation enabled
- Order service logs: Multiple payment failures occurring
- Order service logs: "Circuit breaker OPEN - using fallback"
- Order created with status `PAYMENT_PENDING` (fallback response)
- Payment service NOT called (circuit is open)
- After 12 seconds, circuit enters `HALF_OPEN` state
- After disabling simulation, subsequent requests succeed

**Key insight**: Circuit breaker prevents cascading failures by failing fast when downstream services are unhealthy. The failure simulation mode allows testing circuit breaker behavior without actually breaking the service.

### Scenario 4: Service Authorization (was Consul Intentions, but did not seem feasible to implement)

**Demonstrates**: Service-to-service authorization policies (simulated at application level was originally supposed to be Consul Intentions)

```bash
# ❌ Direct Order → Notification (DENIED with 403)
curl -X POST http://localhost:8081/orders/test-notification \
  -H "Content-Type: application/json" \
  -d '{"message": "test"}'

# ✅ Normal flow Order → Payment → Notification (ALLOWED)
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "laptop", "amount": 999.99}'
```

**What to observe**:
- Order service logs: Direct notification call rejected with 403
- Notification service logs: "Direct call from order-service DENIED"
- Payment service logs: Notification call succeeds
- Response: Order → Notification returns "Access Denied by Authorization Policy"

**Key insight**: Service meshes enforce "who can talk to whom" at the infrastructure level. This demo simulates that concept using custom headers. In production with Consul Connect, Istio, or Linkerd, authorization would be enforced by sidecar proxies using mTLS certificate-based identity, making it impossible for services to bypass these policies.

**Authorization Policy**:
- order-service → payment-service: ✅ ALLOW
- payment-service → notification-service: ✅ ALLOW
- order-service → notification-service: ❌ DENY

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

## Key Concepts Demonstrated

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
| ✅ Service Authorization | Application-level policy (simulates mesh) | `NotificationController.java` |
| ✅ Client-Side Load Balancing | Distribute calls across instances | Service discovery |
| ✅ Circuit Breakers | Prevent cascading failures | `@CircuitBreaker` annotation |
| ✅ Retry Logic | Automatic retries on failures | `@Retry` annotation |
| ✅ Health Checks | Monitor service health | `/actuator/health` |
| ✅ Distributed Tracing | Request flow visibility | Spring Cloud Sleuth + Zipkin |

**Note on Service Authorization**: This implementation uses application-level checks to demonstrate the concept. Production service meshes (Istio, Linkerd, Consul Connect) enforce authorization at the infrastructure level using:
- mTLS certificate-based service identity
- Sidecar proxies (Envoy) that intercept all traffic
- Cryptographic proof of caller identity
- No application code changes required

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
# Test token generation directly
./scripts/generate-jwt.sh

# Verify token format (should have 3 parts separated by dots)
TOKEN=$(./scripts/generate-jwt.sh)
echo $TOKEN | tr '.' '\n' | wc -l  # Should output 3

# Use token in request
curl -X POST http://localhost:8080/api/orders \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"item": "test", "amount": 10}'
```

### Consul UI not accessible
```bash
# Wait for Consul to be fully started (30-60 seconds)
docker-compose logs consul

# Check if Consul is healthy
curl http://localhost:8500/v1/status/leader

# Verify Consul container is running
docker-compose ps consul
```

### Services not discovering each other
```bash
# Check if services are registered in Consul
curl http://localhost:8500/v1/catalog/services

# Check specific service instances
curl http://localhost:8500/v1/catalog/service/payment-service

# Check service logs for registration
docker-compose logs order-service | grep -i consul
```

### Gateway returns 500 error
```bash
# Check gateway logs
docker-compose logs gateway | tail -50

# Verify order-service is registered and healthy
curl http://localhost:8500/v1/health/service/order-service

# Test direct call to order service (bypass gateway)
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "test", "amount": 10}'
```

### Zipkin not showing traces
```bash
# Check if Zipkin is running
curl http://localhost:9411/api/v2/services

# Check service logs for Zipkin connection
docker-compose logs order-service | grep -i zipkin

# Verify sleuth configuration
cat order-service/src/main/resources/application.yml | grep -A 5 sleuth

# Check if spans are being created
docker-compose logs order-service | grep -i span
```

## Testing Tips

### View H2 Database Console

```bash
# Order Service
open http://localhost:8081/h2-console
# JDBC URL: jdbc:h2:mem:orderdb
# Username: sa
# Password: (leave empty)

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

# Filter logs
docker-compose logs order-service | grep -i "circuit"
```

### Check Circuit Breaker Metrics

```bash
# Get circuit breaker status
curl http://localhost:8081/actuator/circuitbreakers | jq

# Get detailed health including circuit breakers
curl http://localhost:8081/actuator/health | jq

# Check all actuator endpoints
curl http://localhost:8081/actuator | jq
```

### Manual Testing Commands

```bash
# Test each service individually
curl http://localhost:8081/actuator/health
curl http://localhost:8082/actuator/health
curl http://localhost:8083/actuator/health

# Create order directly (bypass gateway)
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"item": "direct-test", "amount": 50}'

# Test payment failure endpoint
curl -X POST http://localhost:8082/payments/fail \
  -H "Content-Type: application/json" \
  -d '{"orderId": "test", "amount": 100}'

# Test authorization denial
curl -X POST http://localhost:8081/orders/test-notification \
  -H "Content-Type: application/json" \
  -d '{"message": "should be denied"}'
```

## Cleanup

```bash
# Stop all services
docker-compose down

# Stop and remove volumes (clears all data)
docker-compose down -v

# Remove built artifacts
mvn clean

# Remove all Docker images for this project
docker-compose down --rmi all
```

## Learning Resources

- [Spring Cloud Gateway Documentation](https://spring.io/projects/spring-cloud-gateway)
- [Consul Service Discovery](https://www.consul.io/docs/discovery)
- [Resilience4j Documentation](https://resilience4j.readme.io/)
- [Spring Cloud Sleuth Documentation](https://spring.io/projects/spring-cloud-sleuth)
- [Zipkin Documentation](https://zipkin.io/)
- [Service Mesh Patterns](https://www.nginx.com/blog/what-is-a-service-mesh/)

## Notes

- This is a **learning project** - not production-ready
- JWT secret is hardcoded (use environment variables in production)
- In-memory rate limiting (use Redis in production)
- H2 database (use PostgreSQL/MySQL in production)
- No TLS on gateway (add HTTPS in production)
- Simplified error handling (add comprehensive error handling in production)
- Service authorization uses headers (use mTLS with service mesh sidecars in production)