using System.Net.Http.Json;
using System.Text.Json;
using Google.Apis.Auth;
using Npgsql;
using ServicioIdentidad;

if (args.Contains("--self-test"))
{
    IdentityRules.RunSelfTests();
    return;
}

var builder = WebApplication.CreateBuilder(args);
var port = Environment.GetEnvironmentVariable("PORT") ?? "8081";
builder.WebHost.UseUrls($"http://0.0.0.0:{port}");
var app = builder.Build();

var dbHost = Environment.GetEnvironmentVariable("DB_HOST") ?? "postgres";
var dbPort = Environment.GetEnvironmentVariable("DB_PORT") ?? "5432";
var dbName = Environment.GetEnvironmentVariable("DB_NAME") ?? "identidad";
var dbUser = Environment.GetEnvironmentVariable("DB_USERNAME") ?? "framenote";
var dbPass = Environment.GetEnvironmentVariable("DB_PASSWORD") ?? "framenote_dev";
var connStr = $"Host={dbHost};Port={dbPort};Database={dbName};Username={dbUser};Password={dbPass}";

var internalToken = Environment.GetEnvironmentVariable("INTERNAL_TOKEN") ?? "dev-only-internal-token-0123456789";
var appUrl = (Environment.GetEnvironmentVariable("APP_URL") ?? "http://localhost:3000").TrimEnd('/');
var espaciosUrl = (Environment.GetEnvironmentVariable("ESPACIOS_URL") ?? "http://servicio-espacios:8082").TrimEnd('/');
var notifUrl = (Environment.GetEnvironmentVariable("NOTIFICACIONES_URL") ?? "http://servicio-notificaciones:8086").TrimEnd('/');
var googleClientId = (Environment.GetEnvironmentVariable("GOOGLE_CLIENT_ID") ?? "").Trim();
var cookieSecure = string.Equals(Environment.GetEnvironmentVariable("COOKIE_SECURE"), "true", StringComparison.OrdinalIgnoreCase);
var paymentsProvider = Environment.GetEnvironmentVariable("PAYMENTS_PROVIDER") ?? "simulated";
var paypalMode = Environment.GetEnvironmentVariable("PAYPAL_MODE") ?? "sandbox";
var dummyHash = BCrypt.Net.BCrypt.HashPassword(IdentityRules.GenerateToken(), 10);

using var httpClient = new HttpClient { Timeout = TimeSpan.FromSeconds(10) };

await using (var initConn = new NpgsqlConnection(connStr))
{
    await initConn.OpenAsync();
    await using var cmd = initConn.CreateCommand();
    cmd.CommandText = """
        CREATE TABLE IF NOT EXISTS account_records (
            id             varchar(255) PRIMARY KEY,
            email          varchar(255) UNIQUE,
            password_hash  varchar(255),
            name           varchar(255),
            google_subject varchar(255),
            email_verified boolean NOT NULL DEFAULT false,
            created_at     timestamp(6) with time zone
        );
        CREATE UNIQUE INDEX IF NOT EXISTS ux_account_google_subject ON account_records (google_subject);
        CREATE TABLE IF NOT EXISTS refreshtoken_records (
            id          varchar(255) PRIMARY KEY,
            account_id  varchar(255) NOT NULL,
            token_hash  varchar(255) NOT NULL UNIQUE,
            expires_at  timestamp(6) with time zone NOT NULL,
            revoked_at  timestamp(6) with time zone,
            replaced_by varchar(255),
            created_at  timestamp(6) with time zone
        );
        CREATE INDEX IF NOT EXISTS ix_refreshtoken_account ON refreshtoken_records (account_id);
        CREATE TABLE IF NOT EXISTS onetimetoken_records (
            id         varchar(255) PRIMARY KEY,
            account_id varchar(255) NOT NULL,
            purpose    varchar(255) NOT NULL,
            token_hash varchar(255) NOT NULL UNIQUE,
            expires_at timestamp(6) with time zone NOT NULL,
            used_at    timestamp(6) with time zone,
            created_at timestamp(6) with time zone
        );
        CREATE INDEX IF NOT EXISTS ix_onetimetoken_account ON onetimetoken_records (account_id);
        """;
    await cmd.ExecuteNonQueryAsync();
}

app.Use(async (ctx, next) =>
{
    try
    {
        await next();
    }
    catch (RuleException ex)
    {
        ctx.Response.StatusCode = ex.StatusCode;
        await ctx.Response.WriteAsJsonAsync(new { error = ex.Message });
    }
    catch (Exception ex)
    {
        Console.Error.WriteLine($"[servicio-identidad] error: {ex}");
        ctx.Response.StatusCode = 500;
        await ctx.Response.WriteAsJsonAsync(new { error = "Error interno del servicio de identidad" });
    }
});

string RequireAccount(HttpRequest req)
{
    var id = req.Headers["X-Account-Id"].FirstOrDefault()?.Trim();
    if (string.IsNullOrEmpty(id)) throw new RuleException("No autenticado", 401);
    return id;
}

void RequireInternal(HttpRequest req)
{
    var tok = req.Headers["X-Internal-Token"].FirstOrDefault();
    if (tok != internalToken) throw new RuleException("Token interno inválido", 401);
}

async Task<NpgsqlConnection> OpenDbAsync()
{
    var c = new NpgsqlConnection(connStr);
    await c.OpenAsync();
    return c;
}

async Task CreatePersonalWorkspaceAsync(string ownerId, string ownerName)
{
    using var req = new HttpRequestMessage(HttpMethod.Post, $"{espaciosUrl}/internal/workspaces");
    req.Headers.Add("X-Internal-Token", internalToken);
    req.Content = JsonContent.Create(new { ownerId, ownerName });
    using var res = await httpClient.SendAsync(req);
    if (!res.IsSuccessStatusCode)
        throw new RuleException("No se pudo provisionar el espacio personal", 502);
}

async Task<(string? projectId, string? error)> TryAcceptInvitationAsync(string token, string accountId)
{
    try
    {
        using var req = new HttpRequestMessage(HttpMethod.Post, $"{espaciosUrl}/internal/invitations/accept");
        req.Headers.Add("X-Internal-Token", internalToken);
        req.Content = JsonContent.Create(new { token, accountId });
        using var res = await httpClient.SendAsync(req);
        var txt = await res.Content.ReadAsStringAsync();
        using var doc = string.IsNullOrWhiteSpace(txt) ? null : JsonDocument.Parse(txt);
        if (!res.IsSuccessStatusCode)
        {
            var err = doc?.RootElement.TryGetProperty("error", out var e) == true ? e.GetString() : "Invitación inválida";
            return (null, err);
        }
        var pid = doc?.RootElement.TryGetProperty("projectId", out var p) == true ? p.GetString() : null;
        return (pid, null);
    }
    catch
    {
        return (null, "No se pudo aceptar la invitación");
    }
}

async Task SendEmailAsync(string to, string subject, string body)
{
    try
    {
        using var req = new HttpRequestMessage(HttpMethod.Post, $"{notifUrl}/internal/emails");
        req.Headers.Add("X-Internal-Token", internalToken);
        req.Content = JsonContent.Create(new { to, subject, body });
        using var _ = await httpClient.SendAsync(req);
    }
    catch { }
}

async Task<(string raw, DateTimeOffset expiresAt)> OpenSessionAsync(NpgsqlConnection conn, string accountId)
{
    var raw = IdentityRules.GenerateToken();
    var expiresAt = DateTimeOffset.UtcNow.AddDays(30);
    await using var cmd = new NpgsqlCommand(
        "INSERT INTO refreshtoken_records (id, account_id, token_hash, expires_at, created_at) VALUES (@id,@aid,@h,@exp,@now)", conn);
    cmd.Parameters.AddWithValue("id", Guid.NewGuid().ToString());
    cmd.Parameters.AddWithValue("aid", accountId);
    cmd.Parameters.AddWithValue("h", IdentityRules.HashToken(raw));
    cmd.Parameters.AddWithValue("exp", expiresAt);
    cmd.Parameters.AddWithValue("now", DateTimeOffset.UtcNow);
    await cmd.ExecuteNonQueryAsync();
    return (raw, expiresAt);
}

void SetRefreshCookie(HttpResponse res, string raw, DateTimeOffset expiresAt)
{
    var maxAge = Math.Max(1, (long)(expiresAt - DateTimeOffset.UtcNow).TotalSeconds);
    var secure = cookieSecure ? "; Secure" : "";
    res.Headers.Append("Set-Cookie", $"fn_refresh={Uri.EscapeDataString(raw)}; Path=/api/auth; Max-Age={maxAge}; HttpOnly; SameSite=Strict{secure}");
}

void ClearRefreshCookie(HttpResponse res)
{
    var secure = cookieSecure ? "; Secure" : "";
    res.Headers.Append("Set-Cookie", $"fn_refresh=; Path=/api/auth; Max-Age=0; HttpOnly; SameSite=Strict{secure}");
}

async Task<IResult> RespondSessionAsync(HttpResponse res, string accountId, string email, string name, string raw, DateTimeOffset exp, string? invitation = null)
{
    SetRefreshCookie(res, raw, exp);
    var body = new Dictionary<string, object?>
    {
        ["accountId"] = accountId,
        ["email"] = email,
        ["name"] = name
    };
    if (!string.IsNullOrWhiteSpace(invitation))
    {
        var (pid, invErr) = await TryAcceptInvitationAsync(invitation.Trim(), accountId);
        if (!string.IsNullOrEmpty(pid)) body["projectId"] = pid;
        else if (!string.IsNullOrEmpty(invErr)) body["invitationError"] = invErr;
    }
    return Results.Ok(body);
}

app.MapGet("/actuator/health", async () =>
{
    await using var conn = await OpenDbAsync();
    await using var cmd = new NpgsqlCommand("SELECT 1", conn);
    await cmd.ExecuteScalarAsync();
    return Results.Ok(new { status = "UP", service = "servicio-identidad", runtime = "C# (.NET 8 ASP.NET Core)" });
});

app.MapGet("/v3/api-docs", () => Results.Ok(new
{
    openapi = "3.0.3",
    info = new { title = "FrameNote · Servicio de Identidad (C# / .NET 8)", version = "2.0.0" },
    paths = new Dictionary<string, object>
    {
        ["/api/config"] = new { get = new { summary = "Configuración pública" } },
        ["/api/auth/register"] = new { post = new { summary = "Registrar cuenta" } },
        ["/api/auth/login"] = new { post = new { summary = "Iniciar sesión" } },
        ["/api/auth/google"] = new { post = new { summary = "Iniciar sesión con Google OAuth" } },
        ["/api/auth/refresh"] = new { post = new { summary = "Renovar sesión" } },
        ["/api/me"] = new { get = new { summary = "Perfil actual" }, patch = new { summary = "Actualizar nombre" } }
    }
}));

app.MapGet("/api/config", () => Results.Ok(new { googleClientId, paymentsProvider, paypalMode }));

app.MapPost("/api/auth/register", async (RegisterReq req, HttpResponse res) =>
{
    var email = IdentityRules.NormalizeEmail(req.Email);
    var name = IdentityRules.ValidName(req.Name, "Nombre");
    IdentityRules.ValidPassword(req.Password);
    await using var conn = await OpenDbAsync();
    await using (var chk = new NpgsqlCommand("SELECT id FROM account_records WHERE email = @e", conn))
    {
        chk.Parameters.AddWithValue("e", email);
        if (await chk.ExecuteScalarAsync() != null) throw new RuleException("Correo ya registrado", 400);
    }
    var id = Guid.NewGuid().ToString();
    var hash = BCrypt.Net.BCrypt.HashPassword(req.Password, 10);
    await using (var ins = new NpgsqlCommand(
        "INSERT INTO account_records (id, email, password_hash, name, email_verified, created_at) VALUES (@id,@e,@p,@n,false,@now)", conn))
    {
        ins.Parameters.AddWithValue("id", id);
        ins.Parameters.AddWithValue("e", email);
        ins.Parameters.AddWithValue("p", hash);
        ins.Parameters.AddWithValue("n", name);
        ins.Parameters.AddWithValue("now", DateTimeOffset.UtcNow);
        await ins.ExecuteNonQueryAsync();
    }
    try
    {
        await CreatePersonalWorkspaceAsync(id, name);
    }
    catch
    {
        await using var del = new NpgsqlCommand("DELETE FROM account_records WHERE id = @id", conn);
        del.Parameters.AddWithValue("id", id);
        await del.ExecuteNonQueryAsync();
        throw;
    }
    var (raw, exp) = await OpenSessionAsync(conn, id);
    return await RespondSessionAsync(res, id, email, name, raw, exp, req.Invitation);
});

app.MapPost("/api/auth/login", async (LoginReq req, HttpResponse res) =>
{
    string email;
    try { email = IdentityRules.NormalizeEmail(req.Email); }
    catch { throw new RuleException("Credenciales incorrectas", 401); }

    await using var conn = await OpenDbAsync();
    await using var cmd = new NpgsqlCommand("SELECT id, email, name, password_hash FROM account_records WHERE email = @e", conn);
    cmd.Parameters.AddWithValue("e", email);
    await using var r = await cmd.ExecuteReaderAsync();
    if (!await r.ReadAsync())
    {
        BCrypt.Net.BCrypt.Verify(req.Password ?? "", dummyHash);
        throw new RuleException("Credenciales incorrectas", 401);
    }
    var id = r.GetString(0);
    var em = r.GetString(1);
    var nm = r.GetString(2);
    var hash = r.IsDBNull(3) ? null : r.GetString(3);
    await r.CloseAsync();

    if (string.IsNullOrEmpty(hash))
        throw new RuleException("Esta cuenta usa Google. Entra con Google o define una contraseña con «Olvidé mi contraseña».", 401);
    if (string.IsNullOrEmpty(req.Password) || !BCrypt.Net.BCrypt.Verify(req.Password, hash))
        throw new RuleException("Credenciales incorrectas", 401);

    var (raw, exp) = await OpenSessionAsync(conn, id);
    return await RespondSessionAsync(res, id, em, nm, raw, exp, req.Invitation);
});

app.MapPost("/api/auth/google", async (GoogleReq req, HttpResponse res) =>
{
    if (string.IsNullOrWhiteSpace(googleClientId))
        throw new RuleException("El acceso con Google no está configurado", 400);
    GoogleJsonWebSignature.Payload payload;
    try
    {
        payload = await GoogleJsonWebSignature.ValidateAsync(req.Credential, new GoogleJsonWebSignature.ValidationSettings
        {
            Audience = [googleClientId]
        });
    }
    catch
    {
        throw new RuleException("Token de Google inválido", 401);
    }
    if (string.IsNullOrEmpty(payload.Subject) || string.IsNullOrEmpty(payload.Email) || !payload.EmailVerified)
        throw new RuleException("Google no verificó este correo", 401);

    var email = IdentityRules.NormalizeEmail(payload.Email);
    var subject = payload.Subject;
    await using var conn = await OpenDbAsync();

    string? id = null, existingEmail = null, existingName = null, existingSub = null;
    await using (var cmd = new NpgsqlCommand(
        "SELECT id, email, name, google_subject FROM account_records WHERE google_subject = @s OR email = @e LIMIT 1", conn))
    {
        cmd.Parameters.AddWithValue("s", subject);
        cmd.Parameters.AddWithValue("e", email);
        await using var r = await cmd.ExecuteReaderAsync();
        if (await r.ReadAsync())
        {
            id = r.GetString(0);
            existingEmail = r.GetString(1);
            existingName = r.GetString(2);
            existingSub = r.IsDBNull(3) ? null : r.GetString(3);
        }
    }

    if (id == null)
    {
        id = Guid.NewGuid().ToString();
        existingEmail = email;
        existingName = string.IsNullOrWhiteSpace(payload.Name) ? email.Split('@')[0] : payload.Name.Trim();
        await using (var ins = new NpgsqlCommand(
            "INSERT INTO account_records (id, email, name, google_subject, email_verified, created_at) VALUES (@id,@e,@n,@s,true,@now)", conn))
        {
            ins.Parameters.AddWithValue("id", id);
            ins.Parameters.AddWithValue("e", existingEmail);
            ins.Parameters.AddWithValue("n", existingName);
            ins.Parameters.AddWithValue("s", subject);
            ins.Parameters.AddWithValue("now", DateTimeOffset.UtcNow);
            await ins.ExecuteNonQueryAsync();
        }
        try { await CreatePersonalWorkspaceAsync(id, existingName); }
        catch
        {
            await using var del = new NpgsqlCommand("DELETE FROM account_records WHERE id = @id", conn);
            del.Parameters.AddWithValue("id", id);
            await del.ExecuteNonQueryAsync();
            throw;
        }
    }
    else
    {
        if (!string.IsNullOrEmpty(existingSub) && existingSub != subject)
            throw new RuleException("El correo está vinculado a otra cuenta de Google", 401);
        await using var upd = new NpgsqlCommand(
            "UPDATE account_records SET google_subject = @s, email_verified = true WHERE id = @id", conn);
        upd.Parameters.AddWithValue("s", subject);
        upd.Parameters.AddWithValue("id", id);
        await upd.ExecuteNonQueryAsync();
    }

    var (raw, exp) = await OpenSessionAsync(conn, id);
    return await RespondSessionAsync(res, id, existingEmail!, existingName!, raw, exp, req.Invitation);
});

app.MapPost("/api/auth/refresh", async (HttpRequest req, HttpResponse res) =>
{
    var rawCookie = req.Cookies["fn_refresh"];
    if (string.IsNullOrWhiteSpace(rawCookie)) throw new RuleException("Sesión no iniciada", 401);
    var hash = IdentityRules.HashToken(rawCookie);

    await using var conn = await OpenDbAsync();
    string tokId, accId;
    DateTimeOffset expAt;
    DateTimeOffset? revAt;
    string? repBy;
    await using (var cmd = new NpgsqlCommand(
        "SELECT id, account_id, expires_at, revoked_at, replaced_by FROM refreshtoken_records WHERE token_hash = @h", conn))
    {
        cmd.Parameters.AddWithValue("h", hash);
        await using var r = await cmd.ExecuteReaderAsync();
        if (!await r.ReadAsync()) throw new RuleException("Sesión no válida", 401);
        tokId = r.GetString(0);
        accId = r.GetString(1);
        expAt = r.GetFieldValue<DateTimeOffset>(2);
        revAt = r.IsDBNull(3) ? null : r.GetFieldValue<DateTimeOffset>(3);
        repBy = r.IsDBNull(4) ? null : r.GetString(4);
    }

    var now = DateTimeOffset.UtcNow;
    if (revAt != null)
    {
        var recent = repBy != null && revAt.Value.AddSeconds(20) > now;
        if (!recent && repBy != null)
        {
            await using var rev = new NpgsqlCommand("UPDATE refreshtoken_records SET revoked_at = @now WHERE account_id = @aid AND revoked_at IS NULL", conn);
            rev.Parameters.AddWithValue("now", now);
            rev.Parameters.AddWithValue("aid", accId);
            await rev.ExecuteNonQueryAsync();
        }
        throw new RuleException("Sesión no válida", 401);
    }
    if (expAt <= now) throw new RuleException("La sesión expiró", 401);

    string em, nm;
    await using (var ac = new NpgsqlCommand("SELECT email, name FROM account_records WHERE id = @id", conn))
    {
        ac.Parameters.AddWithValue("id", accId);
        await using var r = await ac.ExecuteReaderAsync();
        if (!await r.ReadAsync()) throw new RuleException("Sesión no válida", 401);
        em = r.GetString(0);
        nm = r.GetString(1);
    }

    var (newRaw, newExp) = await OpenSessionAsync(conn, accId);
    await using (var upd = new NpgsqlCommand("UPDATE refreshtoken_records SET revoked_at = @now, replaced_by = @rep WHERE id = @id", conn))
    {
        upd.Parameters.AddWithValue("now", now);
        upd.Parameters.AddWithValue("rep", IdentityRules.HashToken(newRaw));
        upd.Parameters.AddWithValue("id", tokId);
        await upd.ExecuteNonQueryAsync();
    }
    return await RespondSessionAsync(res, accId, em, nm, newRaw, newExp);
});

app.MapPost("/api/auth/logout", async (HttpRequest req, HttpResponse res) =>
{
    var rawCookie = req.Cookies["fn_refresh"];
    if (!string.IsNullOrWhiteSpace(rawCookie))
    {
        await using var conn = await OpenDbAsync();
        await using var cmd = new NpgsqlCommand("UPDATE refreshtoken_records SET revoked_at = @now WHERE token_hash = @h AND revoked_at IS NULL", conn);
        cmd.Parameters.AddWithValue("now", DateTimeOffset.UtcNow);
        cmd.Parameters.AddWithValue("h", IdentityRules.HashToken(rawCookie));
        await cmd.ExecuteNonQueryAsync();
    }
    ClearRefreshCookie(res);
    return Results.Ok(new { loggedOut = true });
});

app.MapPost("/api/auth/password/forgot", async (ForgotReq req) =>
{
    try
    {
        var email = IdentityRules.NormalizeEmail(req.Email);
        await using var conn = await OpenDbAsync();
        await using var cmd = new NpgsqlCommand("SELECT id, email, name FROM account_records WHERE email = @e", conn);
        cmd.Parameters.AddWithValue("e", email);
        await using var r = await cmd.ExecuteReaderAsync();
        if (await r.ReadAsync())
        {
            var id = r.GetString(0);
            var em = r.GetString(1);
            var nm = r.GetString(2);
            await r.CloseAsync();
            var raw = IdentityRules.GenerateToken();
            var now = DateTimeOffset.UtcNow;
            await using var ins = new NpgsqlCommand(
                "INSERT INTO onetimetoken_records (id, account_id, purpose, token_hash, expires_at, created_at) VALUES (@id,@aid,'PASSWORD_RESET',@h,@exp,@now)", conn);
            ins.Parameters.AddWithValue("id", Guid.NewGuid().ToString());
            ins.Parameters.AddWithValue("aid", id);
            ins.Parameters.AddWithValue("h", IdentityRules.HashToken(raw));
            ins.Parameters.AddWithValue("exp", now.AddHours(1));
            ins.Parameters.AddWithValue("now", now);
            await ins.ExecuteNonQueryAsync();
            await SendEmailAsync(em, "Restablece tu contraseña de FrameNote", $"Hola {nm},\n\nAbre este enlace:\n\n{appUrl}/#/reset?token={raw}\n\n— FrameNote");
        }
    }
    catch { }
    return Results.Ok(new { message = "Si el correo está registrado, recibirás un enlace para restablecer la contraseña." });
});

app.MapPost("/api/auth/password/reset", async (ResetReq req) =>
{
    if (string.IsNullOrWhiteSpace(req.Token)) throw new RuleException("Enlace inválido", 401);
    IdentityRules.ValidPassword(req.Password);
    await using var conn = await OpenDbAsync();
    string tokId, accId;
    await using (var cmd = new NpgsqlCommand(
        "SELECT id, account_id, expires_at, used_at FROM onetimetoken_records WHERE token_hash = @h AND purpose = 'PASSWORD_RESET'", conn))
    {
        cmd.Parameters.AddWithValue("h", IdentityRules.HashToken(req.Token));
        await using var r = await cmd.ExecuteReaderAsync();
        if (!await r.ReadAsync()) throw new RuleException("Enlace inválido o vencido", 401);
        tokId = r.GetString(0);
        accId = r.GetString(1);
        var exp = r.GetFieldValue<DateTimeOffset>(2);
        var used = !r.IsDBNull(3);
        if (used || exp <= DateTimeOffset.UtcNow) throw new RuleException("Enlace inválido o vencido", 401);
    }
    var hash = BCrypt.Net.BCrypt.HashPassword(req.Password, 10);
    await using (var upd = new NpgsqlCommand("UPDATE account_records SET password_hash = @p, email_verified = true WHERE id = @id", conn))
    {
        upd.Parameters.AddWithValue("p", hash);
        upd.Parameters.AddWithValue("id", accId);
        await upd.ExecuteNonQueryAsync();
    }
    await using (var use = new NpgsqlCommand("UPDATE onetimetoken_records SET used_at = @now WHERE id = @id", conn))
    {
        use.Parameters.AddWithValue("now", DateTimeOffset.UtcNow);
        use.Parameters.AddWithValue("id", tokId);
        await use.ExecuteNonQueryAsync();
    }
    return Results.Ok(new { message = "Contraseña actualizada. Ya puedes iniciar sesión." });
});

async Task<object> LoadProfileAsync(NpgsqlConnection conn, string accountId)
{
    await using var cmd = new NpgsqlCommand("SELECT id, email, name, password_hash, google_subject, created_at FROM account_records WHERE id = @id", conn);
    cmd.Parameters.AddWithValue("id", accountId);
    await using var r = await cmd.ExecuteReaderAsync();
    if (!await r.ReadAsync()) throw new RuleException("Recurso no encontrado", 404);
    return new
    {
        id = r.GetString(0),
        email = r.GetString(1),
        name = r.GetString(2),
        hasPassword = !r.IsDBNull(3) && !string.IsNullOrEmpty(r.GetString(3)),
        googleLinked = !r.IsDBNull(4) && !string.IsNullOrEmpty(r.GetString(4)),
        createdAt = r.IsDBNull(5) ? null : r.GetFieldValue<DateTimeOffset>(5).ToString("O")
    };
}

app.MapGet("/api/me", async (HttpRequest req) =>
{
    var id = RequireAccount(req);
    await using var conn = await OpenDbAsync();
    return Results.Ok(await LoadProfileAsync(conn, id));
});

app.MapPatch("/api/me", async (RenameReq body, HttpRequest req) =>
{
    var id = RequireAccount(req);
    var name = IdentityRules.ValidName(body.Name, "Nombre");
    await using var conn = await OpenDbAsync();
    await using (var cmd = new NpgsqlCommand("UPDATE account_records SET name = @n WHERE id = @id", conn))
    {
        cmd.Parameters.AddWithValue("n", name);
        cmd.Parameters.AddWithValue("id", id);
        await cmd.ExecuteNonQueryAsync();
    }
    return Results.Ok(await LoadProfileAsync(conn, id));
});

app.MapPost("/api/me/password", async (ChangePwdReq body, HttpRequest req, HttpResponse res) =>
{
    var id = RequireAccount(req);
    IdentityRules.ValidPassword(body.NewPassword);
    await using var conn = await OpenDbAsync();
    string em, nm;
    string? oldHash;
    await using (var cmd = new NpgsqlCommand("SELECT email, name, password_hash FROM account_records WHERE id = @id", conn))
    {
        cmd.Parameters.AddWithValue("id", id);
        await using var r = await cmd.ExecuteReaderAsync();
        if (!await r.ReadAsync()) throw new RuleException("Recurso no encontrado", 404);
        em = r.GetString(0);
        nm = r.GetString(1);
        oldHash = r.IsDBNull(2) ? null : r.GetString(2);
    }
    if (!string.IsNullOrEmpty(oldHash) && !BCrypt.Net.BCrypt.Verify(body.CurrentPassword ?? "", oldHash))
        throw new RuleException("La contraseña actual es incorrecta", 401);

    await using (var upd = new NpgsqlCommand("UPDATE account_records SET password_hash = @p WHERE id = @id", conn))
    {
        upd.Parameters.AddWithValue("p", BCrypt.Net.BCrypt.HashPassword(body.NewPassword, 10));
        upd.Parameters.AddWithValue("id", id);
        await upd.ExecuteNonQueryAsync();
    }
    await using (var rev = new NpgsqlCommand("UPDATE refreshtoken_records SET revoked_at = @now WHERE account_id = @id AND revoked_at IS NULL", conn))
    {
        rev.Parameters.AddWithValue("now", DateTimeOffset.UtcNow);
        rev.Parameters.AddWithValue("id", id);
        await rev.ExecuteNonQueryAsync();
    }
    var (raw, exp) = await OpenSessionAsync(conn, id);
    return await RespondSessionAsync(res, id, em, nm, raw, exp);
});

app.MapPost("/internal/accounts/lookup", async (LookupReq body, HttpRequest req) =>
{
    RequireInternal(req);
    var ids = (body.Ids ?? []).Where(x => !string.IsNullOrWhiteSpace(x)).Distinct().ToArray();
    if (ids.Length == 0) return Results.Ok(Array.Empty<object>());
    await using var conn = await OpenDbAsync();
    await using var cmd = new NpgsqlCommand("SELECT id, name, email FROM account_records WHERE id = ANY(@ids)", conn);
    cmd.Parameters.AddWithValue("ids", ids);
    var list = new List<object>();
    await using var r = await cmd.ExecuteReaderAsync();
    while (await r.ReadAsync())
        list.Add(new { id = r.GetString(0), name = r.GetString(1), email = r.GetString(2) });
    return Results.Ok(list);
});

app.MapPost("/internal/accounts/by-email", async (ByEmailReq body, HttpRequest req) =>
{
    RequireInternal(req);
    var email = IdentityRules.NormalizeEmail(body.Email);
    await using var conn = await OpenDbAsync();
    await using var cmd = new NpgsqlCommand("SELECT id, name, email FROM account_records WHERE email = @e", conn);
    cmd.Parameters.AddWithValue("e", email);
    await using var r = await cmd.ExecuteReaderAsync();
    if (!await r.ReadAsync()) throw new RuleException("Cuenta no encontrada", 404);
    return Results.Ok(new { id = r.GetString(0), name = r.GetString(1), email = r.GetString(2) });
});

app.Run();

record RegisterReq(string Email, string Name, string Password, string? Invitation);
record LoginReq(string Email, string Password, string? Invitation);
record GoogleReq(string Credential, string? Invitation);
record ForgotReq(string Email);
record ResetReq(string Token, string Password);
record RenameReq(string Name);
record ChangePwdReq(string? CurrentPassword, string NewPassword);
record LookupReq(List<string>? Ids);
record ByEmailReq(string Email);
