package johnsmith.enchantmentcore.api.client.designer;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Public client-side registry for extending Enchantment Core's Java datagen code exporter.
 * <p>
 * Consumer mods can register:
 * <ul>
 *   <li>Custom Tier-1 {@link JavaCodeEmitter} implementations for their own effect, shape,
 *       scaling, or {@code LevelBasedValue} classes (taking priority over record reflection and
 *       Codec JSON fallbacks).</li>
 *   <li>Constant-holder classes (e.g., {@code MyModEffectComponents.class}, {@code MyModItems.class},
 *       {@code MyModTags.class}) via {@link #registerConstantClass(Class)} so exported Java code
 *       emits idiomatic constant references instead of raw registry or tag lookups.</li>
 * </ul>
 * <p>
 * All registrations are thread-safe and lazy: constant classes are only inspected when Java
 * source export is actually invoked.
 */
public final class JavaDatagenRegistry {

    /**
     * Functional emitter producing idiomatic Java datagen source code for instances of {@code T}.
     */
    @FunctionalInterface
    public interface JavaCodeEmitter<T> {
        String emit(T value, JavaEmitContext ctx);
    }

    private static final Map<Class<?>, JavaCodeEmitter<?>> EMITTERS = new ConcurrentHashMap<>();
    private static final Set<Class<?>> CONSTANT_CLASS_SET = ConcurrentHashMap.newKeySet();
    private static final List<Class<?>> CONSTANT_CLASSES = new CopyOnWriteArrayList<>();

    private JavaDatagenRegistry() {}

    /**
     * Registers a custom Tier-1 Java source emitter for {@code type}.
     */
    public static <T> void registerEmitter(Class<T> type, JavaCodeEmitter<T> emitter) {
        EMITTERS.put(Objects.requireNonNull(type, "type"), Objects.requireNonNull(emitter, "emitter"));
    }

    /**
     * Registers a class declaring {@code public static} registry or tag constants
     * ({@code DataComponentType}, {@code TagKey}, {@code Holder}, {@code ResourceKey},
     * {@code Block}, {@code Item}, {@code Fluid}, {@code EntityType}, {@code SoundEvent})
     * so exported Java datagen code references those constants directly.
     */
    public static void registerConstantClass(Class<?> constantHolderClass) {
        Objects.requireNonNull(constantHolderClass, "constantHolderClass");
        if (CONSTANT_CLASS_SET.add(constantHolderClass)) {
            CONSTANT_CLASSES.add(constantHolderClass);
        }
    }

    /**
     * Convenience overload registering multiple constant-holder classes at once.
     */
    public static void registerConstantClasses(Class<?>... constantHolderClasses) {
        Objects.requireNonNull(constantHolderClasses, "constantHolderClasses");
        for (Class<?> cls : constantHolderClasses) {
            if (cls != null) {
                registerConstantClass(cls);
            }
        }
    }

    /**
     * Looks up a registered custom emitter for the exact runtime class {@code type}.
     */
    @SuppressWarnings("unchecked")
    public static <T> Optional<JavaCodeEmitter<T>> getEmitter(Class<T> type) {
        if (type == null) return Optional.empty();
        return Optional.ofNullable((JavaCodeEmitter<T>) EMITTERS.get(type));
    }

    /**
     * Returns an unmodifiable view of all registered custom emitters.
     */
    public static Map<Class<?>, JavaCodeEmitter<?>> allEmitters() {
        return Collections.unmodifiableMap(EMITTERS);
    }

    /**
     * Returns an unmodifiable view of all registered constant-holder classes in registration order.
     */
    public static List<Class<?>> getConstantClasses() {
        return Collections.unmodifiableList(CONSTANT_CLASSES);
    }
}
