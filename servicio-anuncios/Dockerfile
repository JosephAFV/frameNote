# syntax=docker/dockerfile:1
# Microservicio Ad Server en Node.js 22 con MongoDB Atlas, Redis y Google IMA SDK (VAST 3.0).

FROM node:22-alpine
RUN apk add --no-cache curl && adduser -D -u 10001 framenote
WORKDIR /app
COPY package.json ./
RUN npm install --omit=dev && npm cache clean --force
COPY src ./src
COPY test ./test
RUN node --test test/ads.test.js && chown -R framenote:framenote /app
USER framenote
ENV PORT=8087
EXPOSE 8087
HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=6 \
  CMD curl -fs http://localhost:${PORT}/actuator/health || exit 1
CMD ["node", "src/index.js"]
