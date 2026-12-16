# FrameNote

Plataforma de revisión colaborativa de videos. El equipo deja observaciones con texto y dibujos sobre un
instante exacto de cada versión, responde en hilos y da seguimiento hasta aprobar la entrega.

## Funciones

- **Cuentas**: registro con correo, **inicio de sesión con Google**, recuperación de contraseña por correo,
  perfil y cambio de contraseña.
- **Sesiones seguras**: JWT de acceso de 15 minutos más un *refresh token* rotativo en una cookie HttpOnly.
  Si alguien reutiliza un token robado, se cierran todas las sesiones. Hay límite de intentos de login.
- **Proyectos y equipo**: roles OWNER / EDITOR / REVIEWER, invitaciones por correo (con o sin cuenta),
  revocación de acceso y flujo de estados con reapertura.
- **Videos**: subida con barra de progreso. El servidor valida el MP4 y **lee la duración real** del archivo,
  y la reproducción usa **streaming por rangos** con enlaces firmados temporales.
- **Revisión**: notas con dibujo validado en el servidor, banderas en la línea de tiempo, hilos con autor,
  estados de la nota, historial de solo lectura y auditoría.
- **Notificaciones** internas con contador de no leídas y avisos por correo.
- **Planes y pagos**: Free, Pro ($9.99) y Studio ($29.99) por periodos de 30 días con **PayPal**, o un
  simulador para la demostración. Los planes vencidos vuelven a Free automáticamente.

## Ejecutar

Requisito: Docker Desktop. Java y Maven solo hacen falta para correr las pruebas fuera de Docker.

```powershell
Copy-Item .env.example .env
docker compose up -d --build
```

- Aplicación: <http://localhost:3000>
- API directa: <http://localhost:8080/api> · Swagger: <http://localhost:8080/swagger-ui.html>

Sin credenciales todo funciona en **modo demostración**: los pagos son simulados, los correos se ven en
`docker compose logs backend` y el botón de Google no aparece. Para activar Google, PayPal y el correo
sigue **[docs/API_KEYS.md](docs/API_KEYS.md)**.

Si el puerto 3000 u 8080 está ocupado, cambia `FRONTEND_PORT` o `BACKEND_PORT` (y `APP_URL`) en `.env`.

## Arquitectura (Onion)

```
api ──► application ──► domain
 │           ▲
 └──► infrastructure (implementa los puertos de application)
config = raíz de composición (conecta casos de uso con adaptadores)
```

| Capa | Contenido | Depende de |
|---|---|---|
| `domain` | Modelos, `Plan`, `BusinessRules`, excepciones de negocio | Nada (Java puro) |
| `application` | Casos de uso (`*Service`) y puertos (`port/*`) | `domain` |
| `infrastructure` | Spring Data, JWT, BCrypt, Google, PayPal, SMTP, disco, lector MP4, tareas programadas | `application`, `domain` |
| `api` | Controladores REST y traducción de errores a HTTP | `application` |
| `config` / `security` | Beans, transacciones, propiedades, cadena de seguridad | Todas |

La capa de aplicación **no importa nada de Spring**:

- Las transacciones se declaran desde `config/TransactionConfig`: cada método público de un `*Service`
  corre en su propia transacción.
- Los servicios se crean en `config/ApplicationConfig`.
- La tecnología externa (contraseñas, tokens, Google, pagos, almacenamiento, correo, inspección de medios,
  eventos de transacción) se usa a través de puertos.

Por eso los casos de uso se prueban con adaptadores en memoria, sin Spring ni base de datos
(`src/test/java/com/framenote/application`).

El esquema de la base lo gestiona **Flyway** (`src/main/resources/db/migration`) y Hibernate solo lo valida.

## Pruebas

```powershell
mvn test
```

Hay 22 pruebas que no necesitan base de datos:

- Reglas del dominio y planes.
- Lector de MP4.
- Rotación y reutilización de refresh tokens.
- Restablecimiento de contraseña y vinculación con Google.
- Captura idempotente de pagos, importe alterado y vencimiento de planes.

## API principal

| Método y ruta | Descripción |
|---|---|
| `POST /api/auth/register` · `/login` · `/google` | Inicia sesión: JWT en el cuerpo y refresh en una cookie |
| `POST /api/auth/refresh` · `/logout` | Renovar o cerrar la sesión |
| `POST /api/auth/password/forgot` · `/reset` | Recuperar la contraseña |
| `GET/PATCH /api/me` · `POST /api/me/password` | Perfil |
| `GET /api/workspace-access` · `GET /api/workspaces/{id}/usage` | Espacios y cuota |
| `POST/GET /api/workspaces/{id}/projects` | Proyectos |
| `PATCH /api/projects/{id}/status` | Cambio de estado (incluye reapertura) |
| `GET/POST /api/projects/{id}/members` · `DELETE …/members/{accountId}` | Equipo e invitaciones |
| `POST /api/invitations/accept` | Aceptar una invitación |
| `POST /api/videos/{id}/upload` | Subir una versión (multipart `file`; `durationMs` opcional) |
| `GET /api/versions/{id}/stream` | Enlace firmado para reproducir |
| `POST/GET /api/versions/{id}/annotations` | Observaciones |
| `POST/GET /api/annotations/{id}/comments` · `PATCH …/status` | Hilo y estado |
| `GET /api/notifications` · `POST …/read-all` | Notificaciones |
| `GET /api/workspaces/{id}/billing` · `POST …/billing/checkout` | Planes y pago |
| `POST /api/billing/payments/{id}/capture` · `/cancel` | Confirmar o cancelar el pago |

Los errores tienen siempre la forma `{"error": "mensaje", "code": "RULE_VIOLATION|FORBIDDEN|…"}`.

## Datos

- PostgreSQL guarda sus datos en el volumen `pgdata`, que no se publica fuera de Docker.
- Los MP4 se guardan en `./media` (o en `MEDIA_HOST_DIR`).
- Al borrar contenido, sus archivos se eliminan en segundo plano y la cuota se libera.
