# syntax=docker/dockerfile:1
# Microservicio de Pagos implementado en PHP 8.3 con PDO PostgreSQL y PayPal Orders API v2.

FROM php:8.3-cli-alpine
RUN apk add --no-cache postgresql-dev curl-dev curl \
    && docker-php-ext-install pdo_pgsql curl \
    && adduser -D -u 10001 framenote
WORKDIR /app
COPY src ./src
COPY public ./public
COPY tests ./tests
RUN php tests/plans_test.php && chown -R framenote:framenote /app
USER framenote
ENV PORT=8085
EXPOSE 8085
HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=6 \
  CMD curl -fs http://localhost:${PORT}/actuator/health || exit 1
CMD ["sh", "-c", "exec php -S 0.0.0.0:${PORT} public/index.php"]
