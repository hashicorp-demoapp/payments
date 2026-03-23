# Payments Demo Application

## Overview

This is a **dummy payments gateway** written in Java with Spring Boot. It demonstrates various storage backends and encryption integrations with HashiCorp Vault.

This is a **forked version** of the [HashiCorp demoapp payments](https://github.com/hashicorp-demoapp/payments) repository for personal development and experimentation.

## Technology Stack

| Component | Technology |
|-----------|------------|
| Language | Java 8 |
| Framework | Spring Boot 2.3.7 |
| Build Tool | Gradle |
| Spring Cloud | Hoxton.SR9 |
| Database | H2 (embedded) / PostgreSQL |
| Cache | Redis |
| Encryption | HashiCorp Vault (Transit & Transform) |
| Tracing | Jaeger (OpenTracing) |
| Metrics | Micrometer + Prometheus |
| Chaos Engineering | Chaos Monkey |
| Logging | Log4j2 |

## Project Structure

```
src/main/java/
├── payments/                          # Main application package
│   ├── Application.java               # Spring Boot entry point
│   ├── ApplicationConfig.java         # Application configuration
│   ├── ConditionOnMissingQueueAndDB.java  # Conditional bean loader
│   ├── DBPaymentController.java       # Database storage controller
│   ├── RedisPaymentController.java    # Redis storage controller
│   ├── RestPaymentController.java     # Default REST controller (no storage)
│   ├── PaymentRequest.java            # Payment request DTO
│   └── PaymentResponse.java           # Payment response DTO
├── database/                          # Database-related components
│   ├── DBPayment.java                 # JPA entity for payments
│   ├── DBPaymentRepository.java       # Spring Data JPA repository
│   ├── DBPropRefresh.java             # Database property refresh
│   └── TransformConverter.java        # Vault Transform encryption converter
└── queue/                             # Redis queue components
    ├── CreditCard.java                # Credit card entity for Redis
    ├── CreditCardToMapConverter.java  # Redis hash converter
    ├── QueuePaymentRepository.java    # Redis repository
    └── RedisConfig.java               # Redis configuration

src/main/resources/
├── application.properties    # Main config (storage mode selection)
├── application.yaml          # Alternative YAML config
└── bootstrap.yaml            # Vault/bootstrap configuration
```

## Architecture

The application supports three storage modes, activated via `app.storage` property:

### 1. REST Controller (Default) - `app.storage=disabled`
- **Class**: `RestPaymentController`
- No persistence; processes payments in-memory
- Returns card details with "Encryption Disabled"

### 2. Redis Controller - `app.storage=redis`
- **Class**: `RedisPaymentController`
- Stores payments in Redis
- Supports Vault Transit encryption when `app.encryption.enabled=true`

### 3. Database Controller - `app.storage=db`
- **Class**: `DBPaymentController`
- Stores payments in H2 (default) or PostgreSQL
- Supports Vault Transform (FPE) encryption when enabled
- H2 Console available at `/h2-console` (credentials: `sa` / `password`)

## Configuration

### Storage Selection
```properties
# Default - no storage
app.storage=disabled

# Redis storage
app.storage=redis
spring.redis.host=localhost
spring.redis.port=6379

# Database storage (H2 default, Postgres supported)
app.storage=db
```

### Vault Encryption

**For Redis (Transit)**:
```properties
app.encryption.enabled=true
app.encryption.path=transit
app.encryption.key=payments
```

**For Database (Transform/FPE)**:
```properties
app.encryption.enabled=true
app.encryption.path=transform
app.encryption.key=payments
```

**Bootstrap config** (`bootstrap.yaml`):
```yaml
spring:
  cloud:
    vault:
      enabled: true
      authentication: TOKEN
      token: root
      host: localhost
      port: 8200
      scheme: http
```

## API Endpoints

| Endpoint | Method | Description |
|----------|--------|-------------|
| `POST /` | POST | Process a payment |
| `/actuator/health` | GET | Health check (Spring Actuator) |
| `/h2-console` | GET | H2 database console (when using DB mode) |

### Payment Request Format
```json
{
  "name": "Gerry",
  "type": "mastercard",
  "number": "1234-1234-1234-1234",
  "expiry": "01/23",
  "cvc": "123"
}
```

### Payment Response Format
```json
{
  "message": "Payment processed successfully...",
  "id": "uuid-or-db-id",
  "card_plaintext": "1234-1234-1234-1234",
  "card_ciphertext": "vault:v1:..." // or "Encryption Disabled"
}
```

## Build & Run

### Using Gradle
```bash
./gradlew build
java -jar build/libs/spring-boot-payments-0.0.16.jar
```

### Using Makefile
```bash
make build    # Build the project
make run      # Build and run
make clean    # Clean build artifacts
```

### Docker
```bash
# Build Docker image
make build_docker

# Or manually
docker build -t <your-dockerhub-user>/payments:v0.0.16 .

# Run
docker run -p 8080:8080 <your-dockerhub-user>/payments:v0.0.16
```

## CI/CD

**CircleCI** configuration in `.circleci/config.yml`:
- Builds and tests on every push
- Publishes Docker images on version tags (`v*`)
- Creates GitHub releases with JAR artifacts

## Development Guidelines

### Adding a New Storage Backend

1. Create a new controller in `payments` package
2. Add conditional annotation to enable based on `app.storage` property
3. Implement the payment processing logic
4. Add configuration in `application.properties`

### Encryption Integration

- **Transit**: Use for Redis storage (encrypt/decrypt entire values)
- **Transform**: Use for DB storage (format-preserving encryption on card numbers)

### Testing

```bash
# Default (REST) mode
curl -s -X POST -H "Content-Type: application/json" \
  -d '{"name":"Test","type":"visa","number":"4111-1111-1111-1111","expiry":"12/25","cvc":"123"}' \
  localhost:8080 | jq
```

## Security Notes

⚠️ **This is a demo application** - card details are returned in responses for demonstration purposes. **DO NOT use in production.**

## Forking Notes

When forking this repository, update the following to match your setup:

1. **Docker image names** in `Makefile`:
   ```makefile
   build_docker:
       docker build -t <your-dockerhub-user>/payments:v0.0.16 .
   
   push_docker: build_docker
       docker push <your-dockerhub-user>/payments:v0.0.16
   ```

2. **Docker image in `Dockerfile`** - Update the JAR version if you change it in `build.gradle`

3. **CircleCI config** (`.circleci/config.yml`) - Update Docker Hub username and repository references:
   ```yaml
   docker build -t <your-dockerhub-user>/payments:latest ...
   ```

4. **Remove upstream-specific files** if desired (e.g., CircleCI config, HashiCorp branding)

## Related Documentation

- [Spring Boot](https://spring.io/projects/spring-boot)
- [Spring Cloud Vault](https://cloud.spring.io/spring-cloud-vault/reference/html/)
- [Vault Transit](https://www.vaultproject.io/docs/secrets/transit)
- [Vault Transform](https://www.vaultproject.io/docs/secrets/transform)
- [Jaeger Tracing](https://www.jaegertracing.io/)
- [Upstream Repository](https://github.com/hashicorp-demoapp/payments)
