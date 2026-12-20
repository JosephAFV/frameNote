# syntax=docker/dockerfile:1
# Microservicio de notificaciones implementado en Go 1.23 con persistencia en MongoDB Atlas / MongoDB.

FROM golang:1.23-alpine AS build
WORKDIR /src
COPY go.mod ./
COPY main.go ./
COPY internal ./internal
RUN go mod tidy && go test -v ./... && CGO_ENABLED=0 GOOS=linux go build -ldflags="-s -w" -o /out/servicio-notificaciones .

FROM alpine:3.20
RUN apk add --no-cache ca-certificates curl && adduser -D -u 10001 framenote
WORKDIR /app
COPY --from=build /out/servicio-notificaciones /app/servicio-notificaciones
USER framenote
ENV PORT=8086
EXPOSE 8086
HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=6 \
  CMD curl -fs http://localhost:${PORT}/actuator/health || exit 1
ENTRYPOINT ["/app/servicio-notificaciones"]
