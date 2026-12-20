# syntax=docker/dockerfile:1
# Un solo Dockerfile para todos los microservicios: se compila una vez y cada servicio es un "target".
# Docker Compose elige el target de cada contenedor (build.target).

# --- Compilación: no requiere Java ni Maven en el equipo ---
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
COPY servicio-notificaciones servicio-notificaciones
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests

# --- Base de ejecución común ---
FROM eclipse-temurin:21-jre AS runtime
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && groupadd --system framenote && useradd --system --gid framenote --home /app framenote \
    && mkdir -p /media /app && chown framenote:framenote /media /app
WORKDIR /app
USER framenote
# Memoria acotada: son siete JVM en el mismo equipo.
ENV JAVA_OPTS="-Xms64m -Xmx320m -XX:+UseSerialGC -Xss512k"
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=6 \
  CMD curl -fs http://localhost:${PORT}/actuator/health || exit 1
ENTRYPOINT ["sh","-c","exec java $JAVA_OPTS -jar app.jar"]

FROM runtime AS api-gateway
ENV PORT=8080
COPY --from=build /src/api-gateway/target/api-gateway.jar app.jar
EXPOSE 8080

FROM runtime AS servicio-identidad
ENV PORT=8081
COPY --from=build /src/servicio-identidad/target/servicio-identidad.jar app.jar
EXPOSE 8081

FROM runtime AS servicio-espacios
ENV PORT=8082
COPY --from=build /src/servicio-espacios/target/servicio-espacios.jar app.jar
EXPOSE 8082

FROM runtime AS servicio-videos
USER root
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg && rm -rf /var/lib/apt/lists/*
USER framenote
ENV PORT=8083
COPY --from=build /src/servicio-videos/target/servicio-videos.jar app.jar
EXPOSE 8083

FROM runtime AS servicio-revisiones
ENV PORT=8084
COPY --from=build /src/servicio-revisiones/target/servicio-revisiones.jar app.jar
EXPOSE 8084

FROM runtime AS servicio-pagos
ENV PORT=8085
COPY --from=build /src/servicio-pagos/target/servicio-pagos.jar app.jar
EXPOSE 8085

FROM runtime AS servicio-notificaciones
ENV PORT=8086
COPY --from=build /src/servicio-notificaciones/target/servicio-notificaciones.jar app.jar
EXPOSE 8086
