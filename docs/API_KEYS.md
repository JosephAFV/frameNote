# Cómo obtener las credenciales de FrameNote

FrameNote funciona **sin ninguna credencial** (pagos simulados, correos en el log, sin botón de Google).
Cada servicio se activa al completar sus variables en el archivo `.env` (copia de `.env.example`) y
reiniciar con `docker compose up -d --build`.

| Servicio | Variables | Costo | Tiempo aprox. |
|---|---|---|---|
| Secreto JWT (API Gateway) | `JWT_SECRET` | Gratis | 1 min |
| MongoDB Atlas (Cloud NoSQL) | `MONGODB_URI` | Gratis (Cluster M0 512 MB) | 3 min |
| Google IMA SDK / AdSense | `ADS_IMA_VAST_TAG_URL`, `ADSENSE_CLIENT_ID`, `ADSENSE_BANNER_SLOT` | Gratis (genera ingresos en prod) | 5 min |
| Ollama LLM Local | `OLLAMA_URL`, `OLLAMA_MODEL` | Gratis (100% local) | Automático |
| Google (inicio de sesión) | `GOOGLE_CLIENT_ID` | Gratis | 10 min |
| PayPal (pagos) | `PAYMENTS_PROVIDER`, `PAYPAL_CLIENT_ID`, `PAYPAL_CLIENT_SECRET`, `PAYPAL_MODE` | Gratis en sandbox | 10 min |
| Correo SMTP | `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `MAIL_FROM` | Gratis (Gmail) | 5 min |

> Nunca subas `.env` a GitHub (ya está en `.gitignore`). Si una clave se filtra, revócala y genera otra.

---

## 1. JWT_SECRET (obligatorio fuera de tu equipo)

Firma los tokens de sesión y los enlaces de video. Debe ser largo y aleatorio. En PowerShell:

```powershell
$b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

Copia el resultado en `JWT_SECRET=`. Cambiarlo cierra todas las sesiones abiertas.

---

## 2. Google: GOOGLE_CLIENT_ID

FrameNote usa **Google Identity Services**: el navegador obtiene un ID token y el backend verifica su
firma, emisor y audiencia. Solo se necesita el *Client ID* (no hay secreto).

1. Entra a <https://console.cloud.google.com/> con tu cuenta de Google y crea un proyecto
   (por ejemplo `FrameNote`).
2. Menú **APIs y servicios → Pantalla de consentimiento de OAuth** (o **Google Auth Platform → Branding**):
   - Tipo de usuario: **Externo**.
   - Nombre de la app: `FrameNote`, correo de soporte y de contacto: el tuyo.
   - Alcances: no hace falta agregar ninguno (se usan `openid`, `email` y `profile` por defecto).
   - En **Usuarios de prueba** agrega los correos con los que vas a probar mientras la app esté en modo prueba.
3. **APIs y servicios → Credenciales → Crear credenciales → ID de cliente de OAuth**:
   - Tipo de aplicación: **Aplicación web**.
   - **Orígenes de JavaScript autorizados**: `http://localhost:3000` y `http://localhost`
     (más tu dominio real, por ejemplo `https://framenote.tudominio.com`, cuando lo publiques).
   - No necesitas URI de redireccionamiento.
4. Copia el **ID de cliente** (termina en `.apps.googleusercontent.com`) en `GOOGLE_CLIENT_ID=`.
5. Reinicia: el botón **Continuar con Google** aparece en la pantalla de inicio de sesión.

Si Google muestra `origin_mismatch`, el origen exacto (protocolo y puerto) no está en la lista del paso 3.

---

## 3. PayPal: pagos de los planes Pro y Studio

Se eligió PayPal porque acepta cuentas de Ecuador y cobra en USD (Stripe no admite comercios
ecuatorianos). La integración usa la **Orders API v2**: el backend crea la orden, el usuario aprueba en
PayPal y el backend captura y verifica el importe antes de activar el plan.

### Sandbox (pruebas sin dinero real)

1. Entra a <https://developer.paypal.com/> e inicia sesión con una cuenta de PayPal (puedes crearla gratis).
2. **Apps & Credentials** → asegúrate de estar en **Sandbox** → **Create App**:
   - Nombre: `FrameNote`, tipo **Merchant**.
3. Copia **Client ID** y **Secret** en `.env`:
   ```
   PAYMENTS_PROVIDER=paypal
   PAYPAL_CLIENT_ID=...
   PAYPAL_CLIENT_SECRET=...
   PAYPAL_MODE=sandbox
   ```
4. En **Testing Tools → Sandbox Accounts** hay una cuenta *Personal* de prueba: usa su correo y su
   contraseña (botón **View/Edit**) para pagar en la ventana de PayPal sandbox.

### Producción (cobros reales)

1. Necesitas una **cuenta PayPal Business** verificada (en Ecuador: cédula o RUC y una cuenta bancaria o
   tarjeta para retirar).
2. En developer.paypal.com cambia a **Live** → **Create App** y copia sus credenciales *Live*.
3. Cambia `PAYPAL_MODE=live`. La aplicación debe servirse por **HTTPS** (`APP_URL=https://...`,
   `COOKIE_SECURE=true`).

---

## 4. Correo SMTP (recuperar contraseña, invitaciones y recibos)

### Opción A: Gmail (gratis, ideal para la demostración)

1. Activa la **verificación en dos pasos** en <https://myaccount.google.com/security>.
2. Abre <https://myaccount.google.com/apppasswords>, crea una contraseña de aplicación llamada
   `FrameNote` y copia los 16 caracteres.
3. En `.env`:
   ```
   SMTP_HOST=smtp.gmail.com
   SMTP_PORT=587
   SMTP_USERNAME=tu-correo@gmail.com
   SMTP_PASSWORD=la-contraseña-de-aplicación
   MAIL_FROM=FrameNote <tu-correo@gmail.com>
   ```
Gmail permite unos 500 correos al día.

### Opción B: Brevo o Resend (dominio propio)

Crea una cuenta, verifica tu dominio y usa los datos SMTP que te dan (host, puerto 587, usuario y clave).

---

## 6. MongoDB Atlas (`MONGODB_URI`)

Los microservicios `servicio-notificaciones` (**Go**) y `servicio-anuncios` (**Node.js**) soportan **MongoDB Atlas** directamente mediante TLS (`mongodb+srv://`):

1. Entra a <https://cloud.mongodb.com/> y crea un clúster gratuito **M0**.
2. En **Database Access**, crea un usuario con permisos de lectura y escritura.
3. En **Network Access**, permite tu IP actual (o `0.0.0.0/0` para pruebas desde Docker).
4. Haz clic en **Connect → Drivers** y copia la cadena en tu `.env`:
   ```env
   MONGODB_URI=mongodb+srv://usuario:clave@cluster0.xxxxx.mongodb.net/?retryWrites=true&w=majority&appName=FrameNote
   ```
5. Cada microservicio mantiene autonomía de datos usando su propia base dentro del clúster (`framenote_notificaciones` y `framenote_anuncios`).

---

## 7. Monetización Real: Google IMA SDK y Google AdSense

- **En local / demostración:** No necesitas configurar nada. `servicio-anuncios` entrega automáticamente la etiqueta **VAST 3.0 oficial de prueba de Google IMA SDK** para anuncios *pre-roll* en el reproductor de video (con respaldo VAST interno si hay AdBlocker).
- **En producción (para generar ingresos reales):** Crea tu inventario de video en **Google Ad Manager** y coloca tu VAST Tag en `ADS_IMA_VAST_TAG_URL=`, además de tu `ADSENSE_CLIENT_ID=ca-pub-XXXX` para banners web.

---

## 8. Producción

```
SPRING_PROFILES_ACTIVE=prod
APP_URL=https://framenote.tudominio.com
COOKIE_SECURE=true
JWT_SECRET=<aleatorio>
DB_PASSWORD=<aleatoria>
PAYMENTS_PROVIDER=paypal
PAYPAL_MODE=live
SWAGGER_ENABLED=false
```

El perfil `prod` no arranca si el secreto JWT es el de desarrollo, si los pagos siguen simulados o si la
cookie no es segura. Coloca delante un proxy con HTTPS (Caddy, Nginx con Let's Encrypt, Cloudflare
Tunnel) que reenvíe al puerto del frontend.
