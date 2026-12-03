package johnsmith.enchantmentcore.api.client.designer;

/**
 * Diagnostic severity levels for validation alerts and inline inspector notices.
 */
public enum ValidationSeverity {
    INFO(0xFFE0E0E0, 0x26FFFFFF, 0xFF707070),
    WARNING(0xFFFFAA00, 0x30FFAA00, 0xFFFFAA00),
    ERROR(0xFFFF5555, 0x38FF3333, 0xFFFF5555);

    private final int textColor;
    private final int bannerFillColor;
    private final int borderColor;

    ValidationSeverity(int textColor, int bannerFillColor, int borderColor) {
        this.textColor = textColor;
        this.bannerFillColor = bannerFillColor;
        this.borderColor = borderColor;
    }

    public int textColor() {
        return this.textColor;
    }

    public int bannerFillColor() {
        return this.bannerFillColor;
    }

    public int borderColor() {
        return this.borderColor;
    }

    public static ValidationSeverity worst(ValidationSeverity a, ValidationSeverity b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
