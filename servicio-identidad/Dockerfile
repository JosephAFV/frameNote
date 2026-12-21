# syntax=docker/dockerfile:1.7
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json tsconfig.json ./
RUN npm install --no-audit --no-fund
COPY src ./src
COPY test ./test
RUN npm run build && npm test && npm prune --omit=dev

FROM node:22-alpine
RUN apk add --no-cache curl && adduser -D -u 10001 framenote
WORKDIR /app
COPY --from=build /app/node_modules ./node_modules
COPY --from=build /app/dist ./dist
COPY --from=build /app/package.json ./package.json
USER framenote
EXPOSE 8081
HEALTHCHECK --interval=10s --timeout=3s --retries=10 --start-period=15s \
  CMD curl -fsS http://localhost:8081/actuator/health || exit 1
CMD ["node", "dist/main.js"]
