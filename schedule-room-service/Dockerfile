# syntax=docker/dockerfile:1
# Build context is the REPOSITORY ROOT (the module needs the parent pom and common/):
#   docker build -f schedule-room-service/Dockerfile -t clinic/schedule-room-service .
# Normally you just run: docker compose up --build

# ---- build stage ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
# All module poms are needed because the parent pom lists every module.
COPY pom.xml .
COPY common/pom.xml common/
COPY api-gateway/pom.xml api-gateway/
COPY identity-service/pom.xml identity-service/
COPY appointment-service/pom.xml appointment-service/
COPY schedule-room-service/pom.xml schedule-room-service/
COPY notification-service/pom.xml notification-service/
COPY common/src common/src
COPY schedule-room-service/src schedule-room-service/src
# The cache mount keeps ~/.m2 between builds, so dependencies are downloaded once.
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl schedule-room-service -am package -DskipTests

# ---- runtime stage ----
FROM eclipse-temurin:21-jre
# curl is used by the docker-compose healthcheck (it is not part of the JRE image).
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/schedule-room-service/target/schedule-room-service-*.jar app.jar
USER app
EXPOSE 8083
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
