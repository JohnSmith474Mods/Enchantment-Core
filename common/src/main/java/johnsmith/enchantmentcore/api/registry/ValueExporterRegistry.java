package johnsmith.enchantmentcore.api.registry;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import johnsmith.enchantmentcore.Constants;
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

/**
 * Manages the reverse transformation of dynamic, configuration-backed {@link LevelBasedValue} JSON objects
 * back into static vanilla or non-configurable representations during the {@code /enchantment_core export} phase.
 */
public class ValueExporterRegistry {

    /**
     * Functional contract for collapsing a configurable JSON object into its static JSON representation.
     */
    @FunctionalInterface
    public interface ValueExporter {
        /**
         * Reverts the configurable object wrapper back into a static JSON object or primitive.
         *
         * @param originalConfigurableObject The JSON object defining the dynamic configuration data.
         * @return The stripped JSON element representing a static value.
         */
        JsonElement exportFrom(JsonObject originalConfigurableObject);
    }

    /**
     * Functional contract for reconstructing a static {@link LevelBasedValue} instance from a parsed
     * configurable instance during DFU codec evaluation.
     *
     * @param <S> The source configurable value type.
     * @param <T> The target static value type.
     */
    @FunctionalInterface
    public interface CodecExporter<S, T> {
        /**
         * Converts a parsed configurable value instance into its static equivalent using its default values.
         *
         * @param source The parsed configurable source instance.
         * @return The reconstructed static target instance.
         */
        T exportFrom(S source);
    }

    /** Thread-safe map binding configurable value type identifiers to their {@link ValueExporter} delegates. */
    private static final Map<String, ValueExporter> REGISTRY = new ConcurrentHashMap<>();

    /**
     * Registers a {@link ValueExporter} for a specific configurable {@link LevelBasedValue} type identifier.
     *
     * @param configurableTypeId The resource location string of the configurable value type (e.g., {@code "enchantment_core:configurable_linear"}).
     * @param exporter           The {@link ValueExporter} responsible for unwrapping that type.
     */
    public static void register(String configurableTypeId, ValueExporter exporter) {
        REGISTRY.put(Objects.requireNonNull(configurableTypeId, "configurableTypeId"), Objects.requireNonNull(exporter, "exporter"));
    }

    /**
     * Registers a {@link ValueExporter} for a specific configurable {@link LevelBasedValue} type {@link Identifier}.
     *
     * @param configurableTypeId The {@link Identifier} of the configurable value type.
     * @param exporter           The {@link ValueExporter} responsible for unwrapping that type.
     */
    public static void register(Identifier configurableTypeId, ValueExporter exporter) {
        register(Objects.requireNonNull(configurableTypeId, "configurableTypeId").toString(), exporter);
    }

    /**
     * Retrieves the {@link ValueExporter} registered for the specified configurable type identifier.
     *
     * @param configurableTypeId The resource location string of the configurable value type.
     * @return The registered {@link ValueExporter}, or {@code null} if none is bound.
     */
    public static ValueExporter get(String configurableTypeId) {
        return configurableTypeId != null ? REGISTRY.get(configurableTypeId) : null;
    }

    /**
     * Retrieves the {@link ValueExporter} registered for the specified configurable type {@link Identifier}.
     *
     * @param configurableTypeId The {@link Identifier} of the configurable value type.
     * @return The registered {@link ValueExporter}, or {@code null} if none is bound.
     */
    public static ValueExporter get(Identifier configurableTypeId) {
        return configurableTypeId != null ? REGISTRY.get(configurableTypeId.toString()) : null;
    }

    /**
     * Constructs a codec-driven {@link ValueExporter} that decodes the configurable JSON object via
     * {@code sourceCodec}, transforms it with {@code exporter}, and encodes the resulting static instance
     * via {@code targetCodec}.
     *
     * @param sourceCodec The {@link MapCodec} for the configurable source structure.
     * @param targetCodec The {@link MapCodec} for the resulting static structure.
     * @param targetType  The {@code "type"} identifier string written to the exported JSON object.
     * @param exporter    The transformation function mapping the configurable instance to a static instance.
     * @param <S>         The configurable source class.
     * @param <T>         The static target class.
     * @return A compiled {@link ValueExporter}.
     */
    public static <S, T> ValueExporter bindCodecs(MapCodec<S> sourceCodec, MapCodec<T> targetCodec, String targetType, CodecExporter<S, T> exporter) {
        return element -> {
            S source = sourceCodec.codec().parse(JsonOps.INSTANCE, element).getOrThrow(IllegalStateException::new);
            T target = exporter.exportFrom(source);
            JsonObject output = targetCodec.codec().encodeStart(JsonOps.INSTANCE, target).getOrThrow(IllegalStateException::new).getAsJsonObject();
            output.addProperty("type", targetType);
            return output;
        };
    }

    /**
     * Convenience overload of {@link #bindCodecs(MapCodec, MapCodec, String, CodecExporter)} accepting
     * an {@link Identifier} for {@code targetType}.
     */
    public static <S, T> ValueExporter bindCodecs(MapCodec<S> sourceCodec, MapCodec<T> targetCodec, Identifier targetType, CodecExporter<S, T> exporter) {
        return bindCodecs(sourceCodec, targetCodec, Objects.requireNonNull(targetType, "targetType").toString(), exporter);
    }

    /**
     * Evaluates a JSON element representing a {@link LevelBasedValue} and recursively unwraps any
     * configurable wrappers into static definitions ({@link TransformationScope#CONFIGURABLE}).
     *
     * @param element The JSON element to export.
     * @return The unwrapped static JSON element, or the original element if not a recognized configurable type.
     */
    public static JsonElement exportLevelBasedValue(JsonElement element) {
        return exportLevelBasedValue(element, TransformationScope.CONFIGURABLE);
    }

    /**
     * Evaluates a JSON element representing a {@link LevelBasedValue} and recursively unwraps
     * wrappers matching {@code scope}:
     * <ul>
     *   <li>{@link TransformationScope#CONFIGURABLE}: strips {@code configurable_*} wrappers while keeping {@code pointer} nodes intact.</li>
     *   <li>{@link TransformationScope#POINTER}: strips {@code enchantment_core:pointer} wrappers while preserving {@code configurable_*} nodes.</li>
     *   <li>{@link TransformationScope#FULL}: strips both {@code pointer} and {@code configurable_*} layers.</li>
     * </ul>
     *
     * @param element The JSON element to export.
     * @param scope   The {@link TransformationScope} governing which layers are stripped.
     * @return The exported JSON element.
     */
    public static JsonElement exportLevelBasedValue(JsonElement element, TransformationScope scope) {
        if (!element.isJsonObject()) return element;
        JsonObject obj = element.getAsJsonObject();

        String type = "minecraft:constant";
        if (obj.has("type") && obj.get("type").isJsonPrimitive()) {
            type = obj.get("type").getAsString();
        }
        if (!type.contains(":")) {
            type = "minecraft:" + type;
        }

        // Pointer handling (always scope-aware)
        if ("enchantment_core:pointer".equals(type)) {
            if (scope.includesPointer()) {
                return obj.has("value") ? exportLevelBasedValue(obj.get("value"), scope) : obj;
            }
            JsonObject out = obj.deepCopy();
            if (out.has("value")) {
                out.add("value", exportLevelBasedValue(out.get("value"), scope));
            }
            return out;
        }

        // Configurable Clamped needs scope-aware recursion into its inner "value"
        if ("enchantment_core:configurable_clamped".equals(type)) {
            if (scope.includesConfigurable()) {
                JsonObject out = new JsonObject();
                out.addProperty("type", "minecraft:clamped");
                if (obj.has("value")) out.add("value", exportLevelBasedValue(obj.get("value"), scope));
                out.addProperty("min", obj.has("min_default") ? obj.get("min_default").getAsFloat() : 0.0f);
                out.addProperty("max", obj.has("max_default") ? obj.get("max_default").getAsFloat() : 0.0f);
                return out;
            }
            JsonObject out = obj.deepCopy();
            if (out.has("value")) {
                out.add("value", exportLevelBasedValue(out.get("value"), scope));
            }
            return out;
        }

        // Composite / pass-through LBV nodes recurse regardless of scope
        if ("minecraft:clamped".equals(type) || "enchantment_core:negative".equals(type) || "enchantment_core:negate".equals(type)) {
            JsonObject out = obj.deepCopy();
            if (out.has("value")) out.add("value", exportLevelBasedValue(out.get("value"), scope));
            return out;
        }
        if ("enchantment_core:probabilistic".equals(type)) {
            JsonObject out = obj.deepCopy();
            if (out.has("chance")) out.add("chance", exportLevelBasedValue(out.get("chance"), scope));
            return out;
        }
        if ("minecraft:fraction".equals(type)) {
            JsonObject out = obj.deepCopy();
            if (out.has("numerator")) out.add("numerator", exportLevelBasedValue(out.get("numerator"), scope));
            if (out.has("denominator")) out.add("denominator", exportLevelBasedValue(out.get("denominator"), scope));
            return out;
        }
        if ("minecraft:lookup".equals(type)) {
            JsonObject out = obj.deepCopy();
            if (out.has("fallback")) out.add("fallback", exportLevelBasedValue(out.get("fallback"), scope));
            return out;
        }

        // Configurable exporters only run when scope includes CONFIGURABLE
        if (scope.includesConfigurable()) {
            ValueExporter exporter = get(type);
            if (exporter != null) {
                return exporter.exportFrom(obj);
            }
        }

        return obj;
    }

    private static Identifier mc(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    private static Identifier ec(String path) {
        return Identifier.fromNamespaceAndPath(Constants.MOD_ID, path);
    }

    static {
        register(ec(ConfigurableConstantValue.KEY), bindCodecs(
                ConfigurableConstantValue.CODEC,
                LevelBasedValue.Constant.TYPED_CODEC,
                mc("constant").toString(),
                source -> new LevelBasedValue.Constant(source.defaultValue())
        ));

        register(ec(ConfigurableLinearValue.KEY), bindCodecs(
                ConfigurableLinearValue.CODEC,
                LevelBasedValue.Linear.CODEC,
                mc("linear").toString(),
                source -> new LevelBasedValue.Linear(source.baseDefault(), source.perLevelDefault())
        ));

        register(ec(ConfigurableLevelsSquaredValue.KEY), bindCodecs(
                ConfigurableLevelsSquaredValue.CODEC,
                LevelBasedValue.LevelsSquared.CODEC,
                mc("levels_squared").toString(),
                source -> new LevelBasedValue.LevelsSquared(source.defaultValue())
        ));

        register(ec(ConfigurableDiminishingReturnsValue.KEY), bindCodecs(
                ConfigurableDiminishingReturnsValue.CODEC,
                DiminishingReturnsValue.CODEC,
                ec(DiminishingReturnsValue.KEY).toString(),
                source -> new DiminishingReturnsValue(source.baseDefault(), source.decrementDefault(), source.minimumDefault())
        ));

        register(ec(ConfigurablePolynomialValue.KEY), bindCodecs(
                ConfigurablePolynomialValue.CODEC,
                PolynomialValue.CODEC,
                ec(PolynomialValue.KEY).toString(),
                source -> new PolynomialValue(source.scaleDefault(), source.powerDefault(), source.offsetDefault(), source.levelOffsetDefault())
        ));

        register(ec(ConfigurableClampedValue.KEY), obj -> {
            JsonObject out = new JsonObject();
            out.addProperty("type", mc("clamped").toString());
            if (obj.has("value")) out.add("value", exportLevelBasedValue(obj.get("value")));
            out.addProperty("min", obj.has("min_default") ? obj.get("min_default").getAsFloat() : 0.0f);
            out.addProperty("max", obj.has("max_default") ? obj.get("max_default").getAsFloat() : 0.0f);
            return out;
        });

        ValueExporter negateExporter = obj -> {
            JsonObject out = obj.deepCopy();
            if (out.has("value")) out.add("value", exportLevelBasedValue(out.get("value")));
            return out;
        };
        register(ec(NegateValue.KEY), negateExporter);
        register(ec("negate"), negateExporter);

        register(ec(ProbabilisticValue.KEY), obj -> {
            JsonObject out = obj.deepCopy();
            if (out.has("chance")) out.add("chance", exportLevelBasedValue(out.get("chance")));
            return out;
        });

        register(ec(PointerValue.KEY), obj -> {
            JsonObject out = obj.deepCopy();
            if (out.has("value")) out.add("value", exportLevelBasedValue(out.get("value")));
            return out;
        });
    }
}