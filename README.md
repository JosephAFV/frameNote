# FrameNote

Plataforma de revisión colaborativa de videos. El equipo deja observaciones con texto y dibujos sobre un
instante exacto de cada versión, responde en hilos y da seguimiento hasta aprobar la entrega.

## Funciones

- **Cuentas**: registro con correo, **inicio de sesión con Google**, recuperación de contraseña por correo,
  perfil y cambio de contraseña.
- **Sesiones seguras**: JWT de acceso de 15 minutos más un *refresh token* rotativo en una cookie HttpOnly.
  Si alguien reutiliza un token robado, se cierran todas las sesiones. Hay límite de intentos de login.
- **Panel principal**: todos tus proyectos de cualquier espacio, con indicadores (activos, en revisión,
  con cambios, vencidos), filtros por estado y búsqueda por nombre o cliente.
- **Proyectos y equipo**: cliente, descripción y **fecha de entrega** (no puede quedar en el pasado; se marca
  como vencido si pasa sin aprobarse y su cambio se avisa al equipo). Roles OWNER / EDITOR / REVIEWER,
  invitaciones por correo (con o sin cuenta), revocación de acceso y flujo de estados con reapertura.
- **Aprobación sin pendientes**: un proyecto en revisión **solo se aprueba si no quedan observaciones abiertas**
  en la última versión de cada video (espacios lo consulta a revisiones antes de aceptar el cambio).
- **Videos**: subida con barra de progreso y **notas de cambio** por versión («qué cambió»); al publicar una
  versión se avisa al resto del equipo. El servidor valida el MP4 y **lee la duración real** del archivo,
  y la reproducción usa **streaming por rangos** con enlaces firmados temporales.
- **Revisión**: notas con dibujo validado en el servidor, banderas en la línea de tiempo, hilos con autor,
  estados de la nota, historial de solo lectura, **resumen de avance** por proyecto (pendientes, en curso,
  resueltas y porcentaje) y una actividad del proyecto legible («Ana movió el proyecto a En revisión»).
  Atajos de teclado en la sala de revisión: espacio, ← →, `,` `.` (cuadro a cuadro), N y Esc.
- **Notificaciones** internas con **enlace directo** a la pantalla relacionada (solo rutas internas de la app),
  contador de no leídas y avisos por correo.
- **Planes y pagos**: Free, Pro ($9.99) y Studio ($29.99) por periodos de 30 días con **PayPal**, o un
  simulador para la demostración. Los planes vencidos vuelven a Free automáticamente.

## Ejecutar

Requisito: Docker Desktop. Java 21 y Maven solo hacen falta para correr las pruebas fuera de Docker.

```powershell
Copy-Item .env.example .env
docker compose up -d --build
```

- Aplicación: <http://localhost:3000>
- API Gateway: <http://localhost:8080/api> · Swagger de todos los servicios: <http://localhost:8080/swagger-ui.html>
  (con `SWAGGER_ENABLED=true`)

Sin credenciales todo funciona en **modo demostración**: los pagos son simulados, los correos se ven en
`docker compose logs servicio-notificaciones` y el botón de Google no aparece. Para activar Google, PayPal y
el correo sigue **[docs/API_KEYS.md](docs/API_KEYS.md)**. En `.env` define también `INTERNAL_TOKEN`, la clave
que usan los servicios para hablar entre ellos.

Si el puerto 3000 u 8080 está ocupado, cambia `FRONTEND_PORT` o `BACKEND_PORT` (y `APP_URL`) en `.env`.

## Arquitectura de microservicios

```
navegador ──► frontend (Nginx) ──► api-gateway (Spring Cloud Gateway) ──► servicio-*
                                                                            │
                                     PostgreSQL: una base de datos por servicio
```

| Servicio | Puerto | Responsabilidad | Base de datos |
|---|---|---|---|
| `api-gateway` | 8080 | Punto de entrada único, rutas `/api/**`, CORS y Swagger agregado | — |
| `servicio-identidad` | 8081 | Cuentas, login, Google, JWT, refresh tokens, recuperación de contraseña | `identidad` |
| `servicio-espacios` | 8082 | Espacios, planes vigentes, cuota, proyectos, equipo, invitaciones, auditoría | `espacios` |
| `servicio-videos` | 8083 | Videos, versiones, subida MP4, streaming firmado, limpieza de archivos | `videos` |
| `servicio-revisiones` | 8084 | Observaciones con dibujo, hilos y su seguimiento | `revisiones` |
| `servicio-pagos` | 8085 | Checkout y captura con PayPal (o simulado), historial de pagos | `pagos` |
| `servicio-notificaciones` | 8086 | Avisos dentro de la app y envío de correos SMTP | `notificaciones` |
| `common` | — | Núcleo compartido: excepciones, `Plan`, seguridad JWT, cliente interno | — |

- **Autenticación**: solo identidad firma el JWT; los demás servicios lo validan con el mismo `JWT_SECRET`.
- **Comunicación interna**: HTTP síncrono a rutas `/internal/**` protegidas con la cabecera `X-Internal-Token`.
  El gateway nunca enruta `/internal`. Los errores remotos se traducen a las mismas excepciones de dominio.
- **Consistencia entre servicios**:
  - Subir un video reserva la cuota en espacios antes de guardar el archivo y la devuelve si algo falla (compensación).
  - Un pago capturado queda `CAPTURED` hasta que espacios activa el plan. La activación es idempotente por id de pago y se reintenta cada minuto, así que nunca se cobra sin activar ni se activa dos veces.
  - Los correos y avisos se envían después de confirmar la transacción.
- **Datos**: la primera vez, el contenedor `db-setup` crea las bases y copia a cada servicio sus tablas
  desde la base del monolito (`framenote`), si existe. Después Flyway de cada servicio gestiona su esquema.

### Capas dentro de cada servicio (Onion)

```
api ──► application ──► domain
 │           ▲
 └──► infrastructure (implementa los puertos de application, incluidos los clientes HTTP a otros servicios)
config = raíz de composición
```

La capa de aplicación **no importa nada de Spring**. Los demás servicios son puertos más
(`ProjectDirectory`, `WorkspacePlans`, `ReviewContext`, `Notifier`, `AccountDirectory`). Por eso los casos de
uso se prueban con dobles en memoria, sin Spring, base de datos ni red.

## Pruebas

```powershell
mvn test
```

Hay 36 pruebas unitarias repartidas por servicio. Cubren:

- Reglas de dominio y planes.
- Lector de MP4.
- Refresh tokens y Google.
- Cuota y planes de espacios.
- Permisos de observaciones y resumen de revisión.
- Datos del proyecto, fecha de entrega y regla de aprobación.
- Publicación de versiones: notas de cambio, avisos al equipo y devolución de la cuota si falla el disco.
- Enlaces de notificaciones (se descartan las URLs externas).
- Pagos idempotentes, incluida la activación diferida cuando espacios no responde.

## API principal

| Método y ruta | Descripción |
|---|---|
| `POST /api/auth/register` · `/login` · `/google` | Inicia sesión: JWT en el cuerpo y refresh en una cookie |
| `POST /api/auth/refresh` · `/logout` | Renovar o cerrar la sesión |
| `POST /api/auth/password/forgot` · `/reset` | Recuperar la contraseña |
| `GET/PATCH /api/me` · `POST /api/me/password` | Perfil |
| `GET /api/workspace-access` · `GET /api/workspaces/{id}/usage` | Espacios y cuota |
| `POST/GET /api/workspaces/{id}/projects` | Proyectos (con `client`, `description`, `dueDate`) |
| `GET /api/projects` | Panel: todos los proyectos de la cuenta con rol, espacio y si están vencidos |
| `PATCH /api/projects/{id}` | Editar nombre, cliente, descripción y fecha de entrega |
| `GET /api/projects/{id}/review-summary` | Avance de la revisión por video y estado |
| `PATCH /api/projects/{id}/status` | Cambio de estado (incluye reapertura) |
| `GET/POST /api/projects/{id}/members` · `DELETE …/members/{accountId}` | Equipo e invitaciones |
| `POST /api/invitations/accept` | Aceptar una invitación |
| `POST /api/videos/{id}/upload` | Subir una versión (multipart `file`; `changeNotes` y `durationMs` opcionales) |
| `GET /api/versions/{id}/stream` | Enlace firmado para reproducir |
| `POST/GET /api/versions/{id}/annotations` | Observaciones |
| `POST/GET /api/annotations/{id}/comments` · `PATCH …/status` | Hilo y estado |
| `GET /api/notifications` · `POST …/read-all` | Notificaciones |
| `GET /api/workspaces/{id}/billing` · `POST …/billing/checkout` | Planes y pago |
| `POST /api/billing/payments/{id}/capture` · `/cancel` | Confirmar o cancelar el pago |

Los errores tienen siempre la forma `{"error": "mensaje", "code": "RULE_VIOLATION|FORBIDDEN|…"}`.

## Datos

- PostgreSQL guarda las seis bases en el volumen `pgdata`, que no se publica fuera de Docker.
- Los MP4 se guardan en `./media` (o en `MEDIA_HOST_DIR`).
- Al borrar contenido, el servicio de videos elimina sus archivos en segundo plano y pide a espacios liberar la cuota.
