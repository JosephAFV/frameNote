using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

namespace ServicioIdentidad;

public sealed class RuleException(string message, int statusCode = 400) : Exception(message)
{
    public int StatusCode { get; } = statusCode;
}

public static class IdentityRules
{
    public const int MaxNameLength = 120;
    public const int MinPasswordLength = 8;
    private static readonly Regex EmailRegex = new(@"^[^@\s]+@[^@\s]+\.[^@\s]+$", RegexOptions.Compiled);

    public static string NormalizeEmail(string? email)
    {
        if (string.IsNullOrWhiteSpace(email))
            throw new RuleException("Correo requerido", 400);
        var val = email.Trim().ToLowerInvariant();
        if (!EmailRegex.IsMatch(val) || val.Length > 254)
            throw new RuleException("Correo inválido", 400);
        return val;
    }

    public static string ValidName(string? value, string field = "Nombre")
    {
        if (string.IsNullOrWhiteSpace(value) || value.Trim().Length > MaxNameLength)
            throw new RuleException($"{field} inválido: entre 1 y {MaxNameLength} caracteres", 400);
        return value.Trim();
    }

    public static void ValidPassword(string? password)
    {
        if (string.IsNullOrEmpty(password) || password.Length < MinPasswordLength || password.Length > 128)
            throw new RuleException($"La contraseña debe tener entre {MinPasswordLength} y 128 caracteres", 400);
    }

    public static string HashToken(string raw)
    {
        var bytes = SHA256.HashData(Encoding.UTF8.GetBytes(raw));
        return Convert.ToHexString(bytes).ToLowerInvariant();
    }

    public static string GenerateToken()
    {
        var bytes = RandomNumberGenerator.GetBytes(32);
        return Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');
    }

    public static void RunSelfTests()
    {
        if (NormalizeEmail("  User@FrameNote.DEV ") != "user@framenote.dev")
            throw new Exception("NormalizeEmail failed");
        if (ValidName("  Joseph  ") != "Joseph")
            throw new Exception("ValidName failed");
        ValidPassword("Secreta123");
        try { ValidPassword("short"); throw new Exception("Expected failure"); }
        catch (RuleException) { }
        if (HashToken("abc").Length != 64)
            throw new Exception("HashToken failed");
        Console.WriteLine("OK: 4 pruebas de dominio C# (.NET 8) en servicio-identidad superadas");
    }
}
