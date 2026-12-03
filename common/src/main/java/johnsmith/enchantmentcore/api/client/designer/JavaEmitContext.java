package johnsmith.enchantmentcore.api.client.designer;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;

import org.jetbrains.annotations.Nullable;

/**
 * Public emission context supplied to custom {@link JavaDatagenRegistry.JavaCodeEmitter}
 * callbacks when exporting Enchantments or Spell Fields to Java datagen source code.
 */
public interface JavaEmitContext {

    /**
     * Returns the active {@link RegistryAccess}, or {@code null} if unavailable.
     */
    @Nullable
    RegistryAccess registries();

    /**
     * Adds an import for {@code fqcn} unless its simple name is already claimed by another package.
     */
    void addImport(String fqcn);

    /**
     * Imports {@code fqcn} if its simple name is unclaimed and returns the simple name;
     * otherwise returns the fully-qualified name to prevent import collisions.
     */
    String useType(String fqcn);

    /**
     * Imports {@code clazz} (handling primitives, arrays, and nested classes) and returns the
     * shortest unambiguous Java type reference.
     */
    String useType(Class<?> clazz);

    /**
     * Returns 4-space indentation for the given nesting level.
     */
    String indent(int level);

    /**
     * Emits an idiomatic {@code Identifier.withDefaultNamespace(...)} or
     * {@code Identifier.fromNamespaceAndPath(...)} expression.
     */
    String emitIdentifier(Identifier id);

    /**
     * Recursively emits Java source code for any nested value (primitives, strings, enums,
     * {@code LevelBasedValue}, records, {@code Holder}/{@code HolderSet}, collections, or
     * other custom emitters).
     */
    String emitValue(@Nullable Object value, int indentLevel);

    /**
     * Convenience overload of {@link #emitValue(Object, int)} using indentation level {@code 0}.
     */
    default String emitValue(@Nullable Object value) {
        return emitValue(value, 0);
    }

    /**
     * Formats {@code value} as a Java-escaped string literal (or {@code "null"} if {@code null}).
     */
    String quote(@Nullable String value);
}
