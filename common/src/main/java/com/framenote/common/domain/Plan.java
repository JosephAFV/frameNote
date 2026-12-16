package com.framenote.common.domain;

/**
 * Planes comerciales. Los límites y precios son reglas de negocio y viven en el dominio.
 * Los importes se expresan en centavos de dólar para evitar errores de redondeo.
 */
public enum Plan {
    FREE("Free", 0, 250L * MiB.VALUE, 1, 250L * MiB.VALUE),
    PRO("Pro", 999, 50L * 1024 * MiB.VALUE, 10, 2048L * MiB.VALUE),
    STUDIO("Studio", 2999, 200L * 1024 * MiB.VALUE, 50, 2048L * MiB.VALUE);

    /** Días de servicio que compra cada pago. */
    public static final int BILLING_PERIOD_DAYS = 30;
    public static final String CURRENCY = "USD";

    private final String displayName;
    private final int priceCents;
    private final long maxStorageBytes;
    private final int maxActiveProjects;
    private final long maxFileBytes;

    Plan(String displayName, int priceCents, long maxStorageBytes, int maxActiveProjects, long maxFileBytes) {
        this.displayName = displayName;
        this.priceCents = priceCents;
        this.maxStorageBytes = maxStorageBytes;
        this.maxActiveProjects = maxActiveProjects;
        this.maxFileBytes = maxFileBytes;
    }

    public String displayName() { return displayName; }
    public int priceCents() { return priceCents; }
    public long maxStorageBytes() { return maxStorageBytes; }
    public int maxActiveProjects() { return maxActiveProjects; }
    public long maxFileBytes() { return maxFileBytes; }
    public boolean isPaid() { return priceCents > 0; }

    /** Precio con formato decimal, por ejemplo "9.99". */
    public String priceDecimal() {
        return String.format(java.util.Locale.ROOT, "%d.%02d", priceCents / 100, priceCents % 100);
    }

    public static Plan of(String value) {
        if (value == null) return FREE;
        try {
            return Plan.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new RuleViolationException("Plan no reconocido");
        }
    }

    private static final class MiB { static final long VALUE = 1024L * 1024; }
}
