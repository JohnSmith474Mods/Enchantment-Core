package johnsmith.enchantmentcore.api.registry;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import johnsmith.configoverhauled.api.core.Category;
import johnsmith.configoverhauled.api.core.ConfigContainer;
import johnsmith.configoverhauled.api.core.ConfigManager;
import johnsmith.configoverhauled.api.data.ConfigDescription;
import johnsmith.configoverhauled.api.registry.ConfigRegistry;
import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.config.ConfigReference;
import johnsmith.enchantmentcore.api.enchantment.value.DiminishingReturnsValue;
import johnsmith.enchantmentcore.api.enchantment.value.NegateValue;
import johnsmith.enchantmentcore.api.enchantment.value.PointerValue;
import johnsmith.enchantmentcore.api.enchantment.value.PolynomialValue;
import johnsmith.enchantmentcore.api.enchantment.value.ProbabilisticValue;
import johnsmith.enchantmentcore.api.enchantment.value.configurable.ConfigurableClampedValue;
import johnsmith.enchantmentcore.api.enchantment.value.configurable.ConfigurableConstantValue;
import johnsmith.enchantmentcore.api.enchantment.value.configurable.ConfigurableDiminishingReturnsValue;
import johnsmith.enchantmentcore.api.enchantment.value.configurable.ConfigurableLevelsSquaredValue;
import johnsmith.enchantmentcore.api.enchantment.value.configurable.ConfigurableLinearValue;
import johnsmith.enchantmentcore.api.enchantment.value.configurable.ConfigurablePolynomialValue;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.enchantment.LevelBasedValue;

import org.jetbrains.annotations.Nullable;

/**
 * Manages the interception of static {@link LevelBasedValue} JSON nodes and coordinates their
 * transformation into dynamic configuration-bound structures during the {@code /enchantment_core import} phase.
 */
public class ValueImporterRegistry {

    /**
     * Functional contract for mutating a static {@link LevelBasedValue} JSON element into a
     * configuration-backed JSON wrapper.
     */
    @FunctionalInterface
    public interface ValueImporter {
        /**
         * Transforms the static JSON element into a dynamic configuration-bound JSON object.
         *
         * @param original       The static JSON element targeted for transformation.
         * @param modId          The target mod namespace designated for the configuration manager.
         * @param group          The configuration group identifier (typically the enchantment's path name).
         * @param propertyPrefix The base property identifier segment for generated configuration keys.
         * @return The transformed JSON element.
         */
        JsonElement importFrom(JsonElement original, String modId, String group, String propertyPrefix);
    }

    /**
     * Functional contract for converting a decoded static {@link LevelBasedValue} instance into its
     * corresponding configurable {@link LevelBasedValue} counterpart.
     *
     * @param <S> The static source value type.
     * @param <T> The configurable target value type.
     */
    @FunctionalInterface
    public interface CodecImporter<S, T> {
        /**
         * Constructs a configurable value instance from a decoded static source instance.
         *
         * @param source         The decoded static {@link LevelBasedValue} instance.
         * @param modId          The target mod namespace designated for the configuration manager.
         * @param group          The configuration group identifier.
         * @param propertyPrefix The base property identifier segment.
         * @return The populated configurable value instance.
         */
        T importFrom(S source, String modId, String group, String propertyPrefix);
    }

    private static final String ENCHANTMENT_CATEGORY_ID = "enchantment";
    private static final String DEFAULT_ENCHANTMENTS_CONFIG_ID = "enchantments";

    /** Thread-safe map binding static value type identifiers to their {@link ValueImporter} delegates. */
    private static final Map<String, ValueImporter> REGISTRY = new ConcurrentHashMap<>();

    /** Thread-safe map binding mod namespaces to explicitly registered target Config Overhauled 2.0 container IDs. */
    private static final Map<String, String> TARGET_CONFIG_IDS = new ConcurrentHashMap<>();

    /** Thread-local scoped target container override set via {@link #withTargetConfigId(String, Supplier)}. */
    private static final ThreadLocal<String> SCOPED_TARGET_CONFIG_ID = new ThreadLocal<>();

    /**
     * Registers a {@link ValueImporter} routine for a specific static {@link LevelBasedValue} type identifier.
     *
     * @param typeId   The resource location string of the static value type (e.g., {@code "minecraft:linear"}).
     * @param importer The {@link ValueImporter} executed when transforming matching nodes.
     */
    public static void register(String typeId, ValueImporter importer) {
        REGISTRY.put(Objects.requireNonNull(typeId, "typeId"), Objects.requireNonNull(importer, "importer"));
    }

    /**
     * Registers a {@link ValueImporter} routine for a specific static {@link LevelBasedValue} type {@link Identifier}.
     *
     * @param typeId   The {@link Identifier} of the static value type.
     * @param importer The {@link ValueImporter} executed when transforming matching nodes.
     */
    public static void register(Identifier typeId, ValueImporter importer) {
        register(Objects.requireNonNull(typeId, "typeId").toString(), importer);
    }

    /**
     * Retrieves the {@link ValueImporter} bound to the specified static type identifier.
     *
     * @param typeId The resource location string of the static value type.
     * @return The registered {@link ValueImporter}, or {@code null} if no mapping exists.
     */
    public static ValueImporter get(String typeId) {
        return typeId != null ? REGISTRY.get(typeId) : null;
    }

    /**
     * Retrieves the {@link ValueImporter} bound to the specified static type {@link Identifier}.
     *
     * @param typeId The {@link Identifier} of the static value type.
     * @return The registered {@link ValueImporter}, or {@code null} if no mapping exists.
     */
    public static ValueImporter get(Identifier typeId) {
        return typeId != null ? REGISTRY.get(typeId.toString()) : null;
    }

    /**
     * Constructs a codec-driven {@link ValueImporter} that decodes the static JSON element via
     * {@code sourceCodec}, transforms it with {@code importer}, and encodes the resulting configurable
     * instance via {@code targetCodec}.
     *
     * @param sourceCodec The {@link MapCodec} matching the original static format.
     * @param targetCodec The {@link MapCodec} matching the new configurable target format.
     * @param targetType  The {@code "type"} identifier string added to the encoded JSON wrapper.
     * @param importer    The transformation logic mapping the static object to its configurable counterpart.
     * @param <S>         The static value class.
     * @param <T>         The configurable output class.
     * @return A compiled {@link ValueImporter}.
     */
    public static <S, T> ValueImporter bindCodecs(MapCodec<S> sourceCodec, MapCodec<T> targetCodec, String targetType, CodecImporter<S, T> importer) {
        return (element, modId, group, prefix) -> {
            S source = sourceCodec.codec().parse(JsonOps.INSTANCE, element).getOrThrow(IllegalStateException::new);
            T target = importer.importFrom(source, modId, group, prefix);
            JsonObject output = targetCodec.codec().encodeStart(JsonOps.INSTANCE, target).getOrThrow(IllegalStateException::new).getAsJsonObject();
            output.addProperty("type", targetType);
            return output;
        };
    }

    /**
     * Convenience overload of {@link #bindCodecs(MapCodec, MapCodec, String, CodecImporter)} accepting
     * an {@link Identifier} for {@code targetType}.
     */
    public static <S, T> ValueImporter bindCodecs(MapCodec<S> sourceCodec, MapCodec<T> targetCodec, Identifier targetType, CodecImporter<S, T> importer) {
        return bindCodecs(sourceCodec, targetCodec, Objects.requireNonNull(targetType, "targetType").toString(), importer);
    }

    private static String normalizeConfigId(@Nullable String configId) {
        if (configId == null) {
            return ConfigContainer.MAIN_ID;
        }
        String trimmed = configId.trim();
        return trimmed.isEmpty() ? ConfigContainer.MAIN_ID : trimmed;
    }

    /**
     * Explicitly registers the Config Overhauled 2.0 sub-config container ID that should receive
     * imported enchantment properties for {@code modId}.
     * <p>
     * Passing {@code null} or a blank string normalizes to {@link ConfigContainer#MAIN_ID}.
     *
     * @param modId    The target mod namespace.
     * @param configId The target container ID (e.g., {@code "enchantments"}), or {@code null}/blank for {@link ConfigContainer#MAIN_ID}.
     */
    public static void registerTargetConfigId(String modId, @Nullable String configId) {
        Objects.requireNonNull(modId, "modId");
        TARGET_CONFIG_IDS.put(modId, normalizeConfigId(configId));
    }

    /**
     * Executes {@code action} with a thread-local target {@code config_id} override applied to all
     * {@link #resolveConfigId(String)} lookups on the current thread.
     * <p>
     * Passing {@code null} or a blank string clears any active override for the duration of {@code action},
     * deferring to normal per-mod resolution. Passing {@link ConfigContainer#MAIN_ID} explicitly forces
     * the main container.
     *
     * @param configId The explicit target container ID override, or {@code null}/blank to use automatic resolution.
     * @param action   The action to execute under the scoped override.
     */
    public static void withTargetConfigId(@Nullable String configId, Runnable action) {
        Objects.requireNonNull(action, "action");
        withTargetConfigId(configId, () -> {
            action.run();
            return null;
        });
    }

    /**
     * Executes {@code supplier} with a thread-local target {@code config_id} override applied to all
     * {@link #resolveConfigId(String)} lookups on the current thread and returns its result.
     * <p>
     * Passing {@code null} or a blank string clears any active override for the duration of {@code supplier},
     * deferring to normal per-mod resolution. Passing {@link ConfigContainer#MAIN_ID} explicitly forces
     * the main container.
     *
     * @param configId The explicit target container ID override, or {@code null}/blank to use automatic resolution.
     * @param supplier The computation to execute under the scoped override.
     * @param <T>      The return type.
     * @return The value returned by {@code supplier}.
     */
    public static <T> T withTargetConfigId(@Nullable String configId, Supplier<T> supplier) {
        Objects.requireNonNull(supplier, "supplier");
        String previous = SCOPED_TARGET_CONFIG_ID.get();
        String next = (configId != null && !configId.isBlank()) ? configId.trim() : null;
        if (next != null) {
            SCOPED_TARGET_CONFIG_ID.set(next);
        } else {
            SCOPED_TARGET_CONFIG_ID.remove();
        }
        try {
            return supplier.get();
        } finally {
            if (previous != null) {
                SCOPED_TARGET_CONFIG_ID.set(previous);
            } else {
                SCOPED_TARGET_CONFIG_ID.remove();
            }
        }
    }

    /**
     * Resolves the Config Overhauled 2.0 container ID for dynamic enchantment properties under {@code modId}.
     * <p>
     * Resolution precedence:
     * <ol>
     *   <li>Active thread-local scoped override from {@link #withTargetConfigId(String, Supplier)}.</li>
     *   <li>Explicit registration from {@link #registerTargetConfigId(String, String)}.</li>
     *   <li>Automatic {@link ConfigRegistry} inspection: first {@link ConfigContainer} declaring a
     *       {@code "enchantment"} category, or a registered {@code "enchantments"} container.</li>
     *   <li>Fallback to {@link ConfigContainer#MAIN_ID}.</li>
     * </ol>
     *
     * @param modId The target mod namespace.
     * @return The target {@code config_id}.
     */
    public static String resolveConfigId(String modId) {
        String scoped = SCOPED_TARGET_CONFIG_ID.get();
        if (scoped != null) {
            return scoped;
        }
        if (modId == null || modId.isBlank()) {
            return ConfigContainer.MAIN_ID;
        }
        String explicit = TARGET_CONFIG_IDS.get(modId);
        if (explicit != null) {
            return explicit;
        }
        ConfigManager manager = ConfigRegistry.getManager(modId);
        if (manager != null) {
            for (ConfigContainer container : manager.getConfigs()) {
                if (container == null) {
                    continue;
                }
                for (Category category : container.getCategories()) {
                    if (category != null && ENCHANTMENT_CATEGORY_ID.equals(category.id())) {
                        return normalizeConfigId(container.id());
                    }
                }
            }
            if (manager.getConfig(DEFAULT_ENCHANTMENTS_CONFIG_ID).isPresent()) {
                return DEFAULT_ENCHANTMENTS_CONFIG_ID;
            }
        }
        return ConfigContainer.MAIN_ID;
    }

    private static ConfigReference createRef(String modId, String group, String property) {
        return new ConfigReference(new ConfigDescription(modId, resolveConfigId(modId), ENCHANTMENT_CATEGORY_ID, group, property), Optional.empty());
    }

    /**
     * Utility method that constructs a serialized {@link ConfigDescription} JSON object under the
     * {@code "enchantment"} category, automatically resolving the container {@code config_id} for {@code modId}.
     *
     * @param modId    The target mod namespace.
     * @param group    The target configuration group inside the {@code "enchantment"} category.
     * @param property The specific property identifier key.
     * @return A populated {@link JsonObject} representing the configuration target.
     */
    public static JsonObject buildConfigObject(String modId, String group, String property) {
        return buildConfigObject(modId, resolveConfigId(modId), group, property);
    }

    /**
     * Utility method that constructs a serialized 5-part {@link ConfigDescription} JSON object under the
     * {@code "enchantment"} category.
     *
     * @param modId    The target mod namespace.
     * @param configId The target Config Overhauled 2.0 container ID (omitted when equal to {@link ConfigContainer#MAIN_ID}).
     * @param group    The target configuration group inside the {@code "enchantment"} category.
     * @param property The specific property identifier key.
     * @return A populated {@link JsonObject} representing the configuration target.
     */
    public static JsonObject buildConfigObject(String modId, @Nullable String configId, String group, String property) {
        JsonObject config = new JsonObject();
        config.addProperty("mod_id", modId);
        String normalizedConfigId = normalizeConfigId(configId);
        if (!ConfigContainer.MAIN_ID.equals(normalizedConfigId)) {
            config.addProperty("config_id", normalizedConfigId);
        }
        config.addProperty("category", ENCHANTMENT_CATEGORY_ID);
        config.addProperty("group", group);
        config.addProperty("property", property);
        return config;
    }

    /**
     * Intercepts a JSON element representing a {@link LevelBasedValue} and routes it through the
     * appropriate {@link ValueImporter} under the specified target {@code configId} override.
     *
     * @param element  The source JSON value definition.
     * @param modId    The target mod namespace for generated configuration properties.
     * @param configId The target Config Overhauled 2.0 container ID override, or {@code null}/blank for automatic resolution.
     * @param group    The configuration group name.
     * @param property The unique property identifier prefix.
     * @return The transformed configurable JSON element, or the original element if no importer matches.
     */
    public static JsonElement importLevelBasedValue(JsonElement element, String modId, @Nullable String configId, String group, String property) {
        return withTargetConfigId(configId, () -> importLevelBasedValue(element, modId, group, property));
    }

    /**
     * Intercepts a JSON element representing a {@link LevelBasedValue} and routes it through the
     * appropriate {@link ValueImporter} based on its {@code "type"} field (defaulting to
     * {@code "minecraft:constant"} for primitives or objects lacking a type tag).
     *
     * @param element  The source JSON value definition.
     * @param modId    The target mod namespace for generated configuration properties.
     * @param group    The configuration group name.
     * @param property The unique property identifier prefix.
     * @return The transformed configurable JSON element, or the original element if no importer matches.
     */
    public static JsonElement importLevelBasedValue(JsonElement element, String modId, String group, String property) {
        JsonElement normalized = element;
        String type = "minecraft:constant";
        if (element.isJsonObject() && element.getAsJsonObject().has("type")) {
            type = element.getAsJsonObject().get("type").getAsString();
        } else if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            type = "minecraft:constant";
            JsonObject obj = new JsonObject();
            obj.addProperty("type", "minecraft:constant");
            obj.add("value", element);
            normalized = obj;
        }

        if (!type.contains(":")) {
            type = "minecraft:" + type;
        }

        ValueImporter importer = get(type);
        if (importer != null) {
            return importer.importFrom(normalized, modId, group, property);
        }
        return element;
    }

    private static Identifier mc(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    private static Identifier ec(String path) {
        return Identifier.fromNamespaceAndPath(Constants.MOD_ID, path);
    }

    static {
        register(mc("constant"), bindCodecs(
                LevelBasedValue.Constant.TYPED_CODEC,
                ConfigurableConstantValue.CODEC,
                ec(ConfigurableConstantValue.KEY).toString(),
                (source, modId, group, prefix) -> new ConfigurableConstantValue(
                        createRef(modId, group, prefix), source.value(), -Float.MAX_VALUE, Float.MAX_VALUE)
        ));

        register(mc("linear"), bindCodecs(
                LevelBasedValue.Linear.CODEC,
                ConfigurableLinearValue.CODEC,
                ec(ConfigurableLinearValue.KEY).toString(),
                (source, modId, group, prefix) -> new ConfigurableLinearValue(
                        createRef(modId, group, prefix + "_base"), source.base(), -Float.MAX_VALUE, Float.MAX_VALUE,
                        createRef(modId, group, prefix + "_per_level"), source.perLevelAboveFirst(), -Float.MAX_VALUE, Float.MAX_VALUE)
        ));

        register(mc("levels_squared"), bindCodecs(
                LevelBasedValue.LevelsSquared.CODEC,
                ConfigurableLevelsSquaredValue.CODEC,
                ec(ConfigurableLevelsSquaredValue.KEY).toString(),
                (source, modId, group, prefix) -> new ConfigurableLevelsSquaredValue(
                        createRef(modId, group, prefix), source.added(), -Float.MAX_VALUE, Float.MAX_VALUE)
        ));

        register(mc("clamped"), (element, modId, group, property) -> {
            JsonObject obj = element.getAsJsonObject();
            JsonObject out = new JsonObject();
            out.addProperty("type", ec(ConfigurableClampedValue.KEY).toString());
            if (obj.has("value")) out.add("value", importLevelBasedValue(obj.get("value"), modId, group, property + "_value"));
            out.add("min_config", buildConfigObject(modId, group, property + "_min"));
            out.addProperty("min_default", obj.has("min") ? obj.get("min").getAsFloat() : 0.0f);
            out.add("max_config", buildConfigObject(modId, group, property + "_max"));
            out.addProperty("max_default", obj.has("max") ? obj.get("max").getAsFloat() : 0.0f);
            return out;
        });

        register(mc("fraction"), (element, modId, group, property) -> {
            JsonObject obj = element.getAsJsonObject().deepCopy();
            if (obj.has("numerator")) obj.add("numerator", importLevelBasedValue(obj.get("numerator"), modId, group, property + "_numerator"));
            if (obj.has("denominator")) obj.add("denominator", importLevelBasedValue(obj.get("denominator"), modId, group, property + "_denominator"));
            return obj;
        });

        register(mc("lookup"), (element, modId, group, property) -> {
            JsonObject obj = element.getAsJsonObject().deepCopy();
            if (obj.has("fallback")) obj.add("fallback", importLevelBasedValue(obj.get("fallback"), modId, group, property + "_fallback"));
            return obj;
        });

        ValueImporter negateImporter = (element, modId, group, property) -> {
            JsonObject obj = element.getAsJsonObject().deepCopy();
            if (obj.has("value")) obj.add("value", importLevelBasedValue(obj.get("value"), modId, group, property + "_value"));
            return obj;
        };
        register(ec(NegateValue.KEY), negateImporter);
        register(ec("negate"), negateImporter);

        register(ec(ProbabilisticValue.KEY), (element, modId, group, property) -> {
            JsonObject obj = element.getAsJsonObject().deepCopy();
            if (obj.has("chance")) obj.add("chance", importLevelBasedValue(obj.get("chance"), modId, group, property + "_chance"));
            return obj;
        });

        register(ec(PointerValue.KEY), (element, modId, group, property) -> {
            JsonObject obj = element.getAsJsonObject().deepCopy();
            if (obj.has("value")) obj.add("value", importLevelBasedValue(obj.get("value"), modId, group, property));
            return obj;
        });

        register(ec(DiminishingReturnsValue.KEY), bindCodecs(
                DiminishingReturnsValue.CODEC,
                ConfigurableDiminishingReturnsValue.CODEC,
                ec(ConfigurableDiminishingReturnsValue.KEY).toString(),
                (source, modId, group, prefix) -> new ConfigurableDiminishingReturnsValue(
                        createRef(modId, group, prefix + "_base"), source.base(),
                        createRef(modId, group, prefix + "_decrement"), source.decrement(),
                        createRef(modId, group, prefix + "_minimum"), source.minimum()
                )
        ));

        register(ec(PolynomialValue.KEY), bindCodecs(
                PolynomialValue.CODEC,
                ConfigurablePolynomialValue.CODEC,
                ec(ConfigurablePolynomialValue.KEY).toString(),
                (source, modId, group, prefix) -> new ConfigurablePolynomialValue(
                        createRef(modId, group, prefix + "_scale"), source.scale(),
                        createRef(modId, group, prefix + "_power"), source.power(),
                        createRef(modId, group, prefix + "_offset"), source.offset(),
                        createRef(modId, group, prefix + "_level_offset"), source.levelOffset()
                )
        ));
    }
}