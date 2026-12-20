# syntax=docker/dockerfile:1
# Compilación multi-stage de la aplicación Angular 19 (TypeScript) y despliegue estático en Nginx con proxy al API Gateway.

FROM node:22-alpine AS build
WORKDIR /app
COPY package.json ./
RUN npm install --no-audit --no-fund
COPY angular.json tsconfig.json tsconfig.app.json ./
COPY src ./src
RUN npm run build

FROM nginx:alpine
COPY --from=build /app/dist/framenote/browser/ /usr/share/nginx/html/
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
