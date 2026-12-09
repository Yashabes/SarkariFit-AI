# Stage 1: Build with Maven Wrapper and JDK 21
FROM eclipse-temurin:21-jdk-jammy AS builder

WORKDIR /workspace

# Copy Maven wrapper and pom first to leverage Docker layer caching
COPY mvnw mvnw.cmd pom.xml ./
COPY .mvn .mvn

RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

# Copy application source and build executable jar
COPY src src
RUN ./mvnw package -DskipTests -B

# Stage 2: Minimal non-root JRE runtime
FROM eclipse-temurin:21-jre-jammy AS runtime

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system sarkarifit \
    && useradd --system --gid sarkarifit --create-home sarkarifit \
    && mkdir -p /var/lib/sarkarifit/storage \
    && chown -R sarkarifit:sarkarifit /var/lib/sarkarifit

WORKDIR /app

COPY --from=builder --chown=sarkarifit:sarkarifit /workspace/target/*.jar /app/app.jar

USER sarkarifit

ENV TZ=UTC

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=25s --retries=5 \
  CMD curl -fsS http://localhost:8080/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-Duser.timezone=UTC", "-jar", "/app/app.jar"]
