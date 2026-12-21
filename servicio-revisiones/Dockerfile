# syntax=docker/dockerfile:1
FROM ruby:3.3-alpine
RUN apk add --no-cache build-base postgresql-dev curl \
 && adduser -D -u 10001 framenote
WORKDIR /app
COPY Gemfile ./
RUN bundle install --jobs 4
COPY lib ./lib
COPY test ./test
COPY app.rb ./
RUN ruby test/rules_test.rb \
 && apk del build-base \
 && chown -R framenote:framenote /app
USER framenote
EXPOSE 8084
HEALTHCHECK --interval=10s --timeout=3s --retries=10 --start-period=15s \
  CMD curl -fsS http://localhost:8084/actuator/health || exit 1
CMD ["ruby", "app.rb"]
