# syntax=docker/dockerfile:1
FROM mcr.microsoft.com/dotnet/sdk:8.0-alpine AS build
WORKDIR /src
COPY ServicioIdentidad.csproj ./
RUN dotnet restore
COPY IdentityRules.cs Program.cs ./
RUN dotnet publish -c Release -o /out --no-restore \
 && dotnet /out/ServicioIdentidad.dll --self-test

FROM mcr.microsoft.com/dotnet/aspnet:8.0-alpine
RUN apk add --no-cache curl icu-libs && adduser -D -u 10001 framenote
ENV DOTNET_SYSTEM_GLOBALIZATION_INVARIANT=false
WORKDIR /app
COPY --from=build /out ./
USER framenote
EXPOSE 8081
HEALTHCHECK --interval=10s --timeout=3s --retries=10 --start-period=15s \
  CMD curl -fsS http://localhost:8081/actuator/health || exit 1
CMD ["dotnet", "ServicioIdentidad.dll"]
