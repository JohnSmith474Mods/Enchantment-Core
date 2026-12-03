package johnsmith.enchantmentcore.api.registry;

import java.util.Locale;

/**
 * Defines which transformation layers are applied during {@code /enchantment_core import}
 * and {@code /enchantment_core export} operations.
 */
public enum TransformationScope {
    /**
     * Transforms configuration-backed wrappers ({@code {"config", "fallback"}} top-level fields
     * and {@code enchantment_core:configurable_*} {@code LevelBasedValue}s) while leaving
     * {@code enchantment_core:pointer} nodes intact.
     */
    CONFIGURABLE("configurable"),

    /**
     * Transforms {@code enchantment_core:pointer} wrappers on {@code LevelBasedValue} nodes
     * while leaving configuration-backed fields and {@code configurable_*} values untouched.
     */
    POINTER("pointer"),

    /**
     * Applies both {@link #CONFIGURABLE} and {@link #POINTER} transformations together.
     */
    FULL("full");

    private final String serializedName;

    TransformationScope(String serializedName) {
        this.serializedName = serializedName;
    }

    /**
     * Returns whether this scope includes configuration wrapper transformation.
     */
    public boolean includesConfigurable() {
        return this == CONFIGURABLE || this == FULL;
    }

    /**
     * Returns whether this scope includes {@code enchantment_core:pointer} wrapper transformation.
     */
    public boolean includesPointer() {
        return this == POINTER || this == FULL;
    }

    /**
     * Returns the lowercase CLI token corresponding to this scope.
     */
    public String getSerializedName() {
        return this.serializedName;
    }

    /**
     * Parses a CLI scope token (case-insensitive) into a {@link TransformationScope}.
     *
     * @throws IllegalArgumentException if the token is unrecognized.
     */
    public static TransformationScope fromString(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Transformation scope cannot be null");
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "configurable" -> CONFIGURABLE;
            case "pointer" -> POINTER;
            case "full" -> FULL;
            default -> throw new IllegalArgumentException("Unknown transformation scope: " + value);
        };
    }
}
