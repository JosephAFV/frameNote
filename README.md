# FrameNote — Plataforma Colaborativa de Revisión de Video en Microservicios

**FrameNote** es una plataforma empresarial basada en una **arquitectura políglota de microservicios** para equipos audiovisuales, agencias creativas y productoras. Centraliza el versionado multi-formato de videos, la revisión cuadro por cuadro con anotaciones gráficas en el instante exacto, el control de aprobación sin pendientes, la monetización publicitaria inteligente para cuentas gratuitas y un asistente de IA con LLM local para recomendar prioridades, títulos, descripciones y mejoras técnicas/editoriales.

---

## Problemática y Valor Agregado

En proyectos audiovisuales reales, las correcciones de clientes y directores suelen dispersarse entre chats, correos y enlaces sueltos («en el minuto uno y algo sube el audio»), provocando retrabajos, pérdida de historial entre versiones y aprobaciones ambiguas.

**Valor agregado de FrameNote:**
1. **Revisión precisa cuadro por cuadro:** Observaciones ancladas al milisegundo exacto con trazos vectoriales (`<canvas>`) validados en el servidor e hilos de conversación por versión.
2. **Regla estricta de calidad:** Un proyecto en revisión **no puede aprobarse** mientras existan observaciones abiertas en la última versión de cualquiera de sus videos (validación inter-servicio entre `espacios` y `revisiones`).
3. **Ingesta multi-formato con FFmpeg:** Acepta contenedores reales de postproducción (**`MP4`, `WebM`, `MOV`, `MKV`, `AVI`**), inspeccionando cabeceras binarias (*magic bytes*), metadatos con `ffprobe` y normalizando contenedores no nativos a `MP4 (H.264/AAC faststart)` para streaming HTTP por rangos.
4. **Asistente IA con LLM Local (Ollama):** Prioriza qué entregas revisar primero, sugiere títulos y descripciones optimizados y sintetiza un plan accionable de mejoras técnicas y editoriales a partir de las observaciones del equipo.
5. **Monetización híbrida real (Google IMA SDK + AdSense + Ad Server):** Los espacios en plan `Free` monetizan mediante anuncios *pre-roll* VAST 3.0 con **Google IMA SDK** y banners con control de frecuencia en **Redis**, mientras que la suscripción a `Pro` o `Studio` desactiva automáticamente toda publicidad.

---

## Arquitectura Políglota y Autonomía de Datos

```text
Navegador ──► Frontend (Angular 19 + TypeScript + Nginx :3000)
                    │
                    ▼
          API Gateway (Java 21 + Spring Cloud Gateway :8080)
          [Único emisor y validador de JWT HS256 · Inyecta X-Account-Id]
                    │
    ┌───────────────┼───────────────┬───────────────┬───────────────┐
    ▼               ▼               ▼               ▼               ▼
 Java 21         Java 21         Go 1.23       Node.js 22      Python 3.12
Spring Boot   Spring + FFmpeg   net/http        Express          FastAPI
(identidad,     (videos)     (notificaciones)  (anuncios)      (asistente)
 espacios,          │               │               │               │
 revisiones,        ▼               ▼               ▼               ▼
 pagos)         PostgreSQL    MongoDB Atlas   MongoDB Atlas   SQLite + Ollama
    │           + /media      (notificaciones) + Redis         (qwen2.5:1.5b)
    ▼
PostgreSQL (1 BD autónoma por servicio)
```

| Componente | Puerto | Tecnología / Lenguaje | Persistencia Propia | Responsabilidad y Reglas de Negocio |
|---|---|---|---|---|
| **`frontend`** | `3000` | **Angular 19 (TypeScript)** + Nginx | — | SPA modular con Guards, HTTP Interceptor JWT/refresh, sala de revisión con `<canvas>`, reproductor **Google IMA SDK** y consola IA. |
| **`api-gateway`** | `8080` | **Java 21 + Spring Cloud Gateway** | — | Punto único de entrada, CORS, Swagger unificado y **gestión exclusiva de emisión, firma y validación JWT (`HS256`)**. |
| **`servicio-identidad`** | `8081` | **Java 21 + Spring Boot** | **PostgreSQL** (`identidad`) | Registro, cuentas, BCrypt, Google OAuth, recuperación de clave y *refresh tokens* rotativos con detección de robo. |
| **`servicio-espacios`** | `8082` | **Java 21 + Spring Boot** | **PostgreSQL** (`espacios`) | Espacios, planes (`Free`, `Pro`, `Studio`), cuotas con compensación, proyectos, roles (`OWNER/EDITOR/REVIEWER`), invitaciones y auditoría. |
| **`servicio-videos`** | `8083` | **Java 21 + Spring Boot + FFmpeg** | **PostgreSQL** (`videos`) + `/media` | Versionado de videos, validación binaria **`MP4`, `WebM`, `MOV`, `MKV`, `AVI`**, transcodificación `FFmpeg` y streaming firmado. |
| **`servicio-revisiones`** | `8084` | **Java 21 + Spring Boot** | **PostgreSQL** (`revisiones`) | Observaciones en línea de tiempo, validación geométrica de trazos, hilos de comentarios y resumen de avance. |
| **`servicio-pagos`** | `8085` | **Java 21 + Spring Boot** | **PostgreSQL** (`pagos`) | Checkout y captura de planes `Pro` y `Studio` (PayPal Orders v2 o simulador) con activación diferida idempotente. |
| **`servicio-notificaciones`** | `8086` | **Go 1.23 (Golang)** | **MongoDB Atlas** (`framenote_notificaciones`) | Despacho concurrente de avisos internos con validación anti-XSS de enlaces profundos y envío asíncrono de correos SMTP. |
| **`servicio-anuncios`** | `8087` | **Node.js 22 + Express** | **MongoDB Atlas** (`framenote_anuncios`) + **Redis** | Decisión publicitaria por plan, entrega **Google IMA SDK (VAST 3.0)** / AdSense, *frequency capping* en Redis y métricas CPM/CPC. |
| **`servicio-asistente`** | `8088` | **Python 3.12 + FastAPI** | **SQLite** (`assistant.db`) + **Ollama** | Recomendación priorizada de entregas a revisar, generación de títulos/descripciones y síntesis de mejoras con LLM local `qwen2.5:1.5b`. |

### Seguridad Centralizada en el API Gateway
- **Único dueño del JWT:** `JWT_SECRET` existe exclusivamente en `api-gateway`. Al iniciar o renovar sesión, el Gateway firma el JWT; al recibir solicitudes `/api/**`, valida firma, expiración y emisor, limpia cabeceras externas para impedir *header spoofing*, retira `Authorization` y propaga `X-Account-Id` hacia los microservicios internos.
- **Comunicación inter-servicio:** HTTP síncrono sobre la red privada de Docker hacia rutas `/internal/**` protegidas con `X-Internal-Token` (bloqueadas externamente por el Gateway).

---

## Requisitos e Instalación con Docker Compose

### Requisitos previos
- **Docker Desktop** con Docker Compose v2.
- *(Opcional)* Cadena `MONGODB_URI` de **MongoDB Atlas** en `.env` (si no se define, usa automáticamente el contenedor `mongo` local).

### Pasos para ejecutar toda la solución

```powershell
# 1. Crear archivo de variables de entorno
Copy-Item .env.example .env

# (Opcional) Edita .env y coloca tu MONGODB_URI=mongodb+srv://... de MongoDB Atlas

# 2. Construir y levantar todos los microservicios, bases de datos, Ollama y el frontend Angular
docker compose up -d --build

# 3. Verificar el estado saludable de los contenedores
docker compose ps
```

### Accesos principales
- **Aplicación Web (Angular 19):** <http://localhost:3000>
- **API Gateway:** <http://localhost:8080/api>
- **Documentación OpenAPI / Swagger Unificada (8 servicios):** <http://localhost:8080/swagger-ui.html>
- **Etiqueta XML VAST 3.0 del Ad Server:** <http://localhost:8080/api/ads/vast.xml>

### Comandos útiles

```powershell
# Ver logs en vivo de un microservicio específico
docker compose logs -f api-gateway servicio-anuncios servicio-asistente servicio-notificaciones

# Ejecutar pruebas unitarias de los módulos Java localmente
mvn test

# Ejecutar pruebas unitarias del Ad Server (Node.js)
npm --prefix servicio-anuncios test

# Detener los contenedores conservando los volúmenes de datos
docker compose down
```
