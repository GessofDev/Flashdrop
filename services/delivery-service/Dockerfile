# =============================================================================
# delivery-service Dockerfile
# =============================================================================
# Build context: services/  (NOT services/delivery-service/)
# This is required because delivery-service depends on :shared-observability,
# which is a sibling module in the services/ multi-project build.
#
# Build command:
#   docker build -t delivery-service:latest \
#     -f delivery-service/Dockerfile .
#
# Run command:
#   docker run --rm -p 8084:8084 \
#     -e SPRING_PROFILES_ACTIVE=delivery,mock-orders \
#     -e DELIVERY_DB_HOST=<rds-endpoint> \
#     -e DELIVERY_DB_PORT=5432 \
#     -e DELIVERY_DB_NAME=delivery_db \
#     -e DELIVERY_DB_USER=delivery_svc \
#     -e DELIVERY_DB_PASSWORD=<password> \
#     -e INTERNAL_API_KEY=<shared-secret> \
#     delivery-service:latest
# =============================================================================

FROM eclipse-temurin:21-jdk-alpine AS builder

WORKDIR /app

# Root Gradle scaffolding
COPY gradle gradle
# build.gradle.kts de la raiz es imprescindible: delivery-service/build.gradle.kts
# solo declara el plugin `java`, y quien aplica org.springframework.boot es el
# bloque subprojects{} de la raiz. Sin ese archivo la tarea bootJar no existe y
# el build corta con "task 'bootJar' not found in project ':delivery-service'".
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./

# Both modules: delivery-service needs shared-observability on runtime classpath
COPY shared-observability shared-observability
COPY delivery-service delivery-service

# Strip CRLF line endings (gradlew ships with CRLF on Windows checkouts, breaks /bin/sh on Alpine)
# and make sure gradlew is executable regardless of host umask.
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew && ./gradlew :delivery-service:bootJar --no-daemon -x test

FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

RUN addgroup -S app && adduser -S app -G app

COPY --from=builder /app/delivery-service/build/libs/*.jar app.jar

USER app

EXPOSE 8084

ENTRYPOINT ["java", "-jar", "app.jar"]
