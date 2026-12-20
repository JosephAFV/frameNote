# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY common common
COPY api-gateway api-gateway
COPY servicio-identidad servicio-identidad
COPY servicio-espacios servicio-espacios
COPY servicio-videos servicio-videos
COPY servicio-revisiones servicio-revisiones
COPY servicio-pagos servicio-pagos
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -pl servicio-videos -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl ffmpeg && rm -rf /var/lib/apt/lists/* \
    && useradd --system --create-home --uid 10001 framenote \
    && mkdir -p /media /app && chown -R framenote:framenote /media /app
WORKDIR /app
USER framenote
ENV PORT=8083
ENV JAVA_OPTS="-Xms64m -Xmx320m -XX:+UseSerialGC -Xss512k"
COPY --from=build /src/servicio-videos/target/servicio-videos.jar app.jar
EXPOSE 8083
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=6 \
  CMD curl -fs http://localhost:${PORT}/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
