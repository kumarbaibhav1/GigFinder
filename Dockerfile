# GigFinder API (Spring Boot). Built and started by docker-compose.yml, which also supplies
# the settings it needs (see .env.example).

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
# Download dependencies in their own layer, so code changes don't download them again.
RUN mvn -B -q dependency:go-offline
COPY src ./src
# The tests start their own databases: run them with "mvn test" before building the image.
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
# Run as an ordinary user. Uploaded photos and documents go to /app/uploads, a volume.
RUN groupadd --system gigfinder \
    && useradd --system --gid gigfinder --home-dir /app gigfinder \
    && mkdir -p /app/uploads \
    && chown gigfinder:gigfinder /app/uploads
COPY --from=build /build/target/gigfinder-backend-*.jar /app/gigfinder.jar
USER gigfinder
EXPOSE 8081
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fsS http://localhost:8081/actuator/health || exit 1
# Choose a profile with SPRING_PROFILES_ACTIVE (docker-compose.yml uses postgres); the app
# refuses to start without one.
ENTRYPOINT ["java", "-jar", "/app/gigfinder.jar"]
