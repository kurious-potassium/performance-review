# Build stage contains the JDK and Maven; dependency layer can be cached across source-only changes.
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline
COPY src src
# verify compiles, tests and packages. Test failures stop image creation.
RUN mvn -B -ntp verify

# Runtime stage copies only the executable JAR, not Maven or source code.
FROM eclipse-temurin:17-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
RUN groupadd --system review && useradd --system --gid review review
WORKDIR /app
COPY --from=build /workspace/target/performance-review-0.0.1-SNAPSHOT.jar app.jar
# Run the application as a non-root OS user; this is unrelated to application roles like ADMIN.
USER review
# EXPOSE is metadata. compose.yml publishes the port to your host.
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 CMD curl -fsS http://localhost:8080/actuator/health || exit 1
# Exec-form JSON makes Java the main process so it receives container shutdown signals.
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
