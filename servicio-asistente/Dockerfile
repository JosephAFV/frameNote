# syntax=docker/dockerfile:1
FROM dart:stable AS build
RUN apt-get update && apt-get install -y --no-install-recommends libsqlite3-dev && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY pubspec.yaml ./
RUN dart pub get
COPY lib ./lib
COPY bin ./bin
COPY test ./test
RUN dart run test/logic_test.dart \
 && dart compile exe bin/server.dart -o /app/server

FROM debian:bookworm-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends libsqlite3-0 libsqlite3-dev ca-certificates curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd -r -u 10001 framenote \
 && mkdir -p /data /app && chown -R framenote:framenote /data /app && chmod 777 /data
WORKDIR /app
COPY --from=build /app/server /app/server
USER framenote
EXPOSE 8088
HEALTHCHECK --interval=10s --timeout=3s --retries=10 --start-period=15s \
  CMD curl -fsS http://localhost:8088/actuator/health || exit 1
CMD ["/app/server"]
