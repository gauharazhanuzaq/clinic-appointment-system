
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace

COPY pom.xml .
COPY common/pom.xml common/
COPY api-gateway/pom.xml api-gateway/
COPY identity-service/pom.xml identity-service/
COPY appointment-service/pom.xml appointment-service/
COPY schedule-room-service/pom.xml schedule-room-service/
COPY notification-service/pom.xml notification-service/
COPY common/src common/src
COPY notification-service/src notification-service/src

RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl notification-service -am package -DskipTests


FROM eclipse-temurin:21-jre

RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/notification-service/target/notification-service-*.jar app.jar
USER app
EXPOSE 8084
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
