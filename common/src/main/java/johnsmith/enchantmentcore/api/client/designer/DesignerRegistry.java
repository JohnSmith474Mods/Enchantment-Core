package johnsmith.enchantmentcore.api.client.designer;

import com.google.gson.JsonObject;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.resources.Identifier;

import org.jetbrains.annotations.Nullable;

/**
 * Unified public client-side registry for curated Enchantment &amp; Spell Field Designer editors.
 * <p>
 * Both Enchantment Core's built-in vanilla/library editors and third-party mod extensions register
 * {@link NodeEditorSpec} entries here during client initialization. Any unregistered component or
 * effect type automatically falls back to structural auto-inference + Codec-validated Raw JSON.
 */
public final class DesignerRegistry {

    /**
     * Target applicability categories for registered {@code SpellFieldEffect} curated editors.
     */
    public enum SpellFieldTarget {
        ENTITY("Entity", "entity_effects"),
        BLOCK("Block", "block_effects"),
        VOLUME("Volume", "volume_effects"),
        VISUAL("Visual", "visual_effects");

        private final String label;
        private final String jsonField;

        SpellFieldTarget(String label, String jsonField) {
            this.label = label;
            this.jsonField = jsonField;
        }

        public String label() {
            return this.label;
        }

        public String jsonField() {
            return this.jsonField;
        }
    }

    public record EffectComponentRegistration(
            Identifier id,
            EffectComponentKind kind,
            NodeEditorSpec spec
    ) {}

    public record SpellFieldEffectRegistration(
            Identifier id,
            Set<SpellFieldTarget> targets,
            NodeEditorSpec spec
    ) {}

    /**
     * Optional fast preview evaluator for custom {@code LevelBasedValue} JSON formulas in the designer.
     * When omitted, the inspector falls back to decoding via {@code LevelBasedValue.CODEC}.
     */
    @FunctionalInterface
    public interface LevelBasedValueEvaluator {
        double evaluate(JsonObject json, int level);
    }

    public record LevelBasedValueRegistration(
            Identifier id,
            NodeEditorSpec spec,
            @Nullable LevelBasedValueEvaluator evaluator
    ) {}

    private static final Map<Identifier, NodeEditorSpec> EFFECT_COMPONENTS = new ConcurrentHashMap<>();
    private static final Map<Identifier, EffectComponentRegistration> EFFECT_COMPONENT_REGISTRATIONS = new ConcurrentHashMap<>();
    private static final Map<Identifier, NodeEditorSpec> ENTITY_EFFECTS = new ConcurrentHashMap<>();
    private static final Map<Identifier, NodeEditorSpec> LOCATION_EFFECTS = new ConcurrentHashMap<>();
    private static final Map<Identifier, NodeEditorSpec> VALUE_EFFECTS = new ConcurrentHashMap<>();
    private static final Map<Identifier, NodeEditorSpec> CONDITIONS = new ConcurrentHashMap<>();
    private static final Map<Identifier, SpellFieldEffectRegistration> SPELL_FIELD_EFFECTS = new ConcurrentHashMap<>();
    private static final Map<Identifier, NodeEditorSpec> SPELL_FIELD_SHAPES = new ConcurrentHashMap<>();
    private static final Map<Identifier, NodeEditorSpec> SCALING_FUNCTIONS = new ConcurrentHashMap<>();
    private static final Map<Identifier, LevelBasedValueRegistration> LEVEL_BASED_VALUES = new ConcurrentHashMap<>();

    private DesignerRegistry() {}

    // -------------------------------------------------------------------------
    // Registration API
    // -------------------------------------------------------------------------

    /**
     * Registers a curated editor for an enchantment effect {@code DataComponentType<?>} with
     * {@link EffectComponentKind#UNKNOWN} schema classification.
     * <p>
     * Prefer {@link #registerEffectComponent(Identifier, EffectComponentKind, NodeEditorSpec)} so the
     * Enchantment Designer automatically scaffolds valid default JSON, list/object structure, and
     * Spell Field trigger eligibility.
     */
    public static void registerEffectComponent(Identifier componentId, NodeEditorSpec spec) {
        registerEffectComponent(componentId, EffectComponentKind.UNKNOWN, spec);
    }

    /**
     * Registers a curated editor and structural {@link EffectComponentKind} for an enchantment effect
     * {@code DataComponentType<?>}.
     */
    public static void registerEffectComponent(Identifier componentId, EffectComponentKind kind, NodeEditorSpec spec) {
        Objects.requireNonNull(componentId);
        Objects.requireNonNull(spec);
        EffectComponentKind resolvedKind = kind != null ? kind : EffectComponentKind.UNKNOWN;
        EFFECT_COMPONENTS.put(componentId, spec);
        EFFECT_COMPONENT_REGISTRATIONS.put(componentId, new EffectComponentRegistration(componentId, resolvedKind, spec));
    }

    /** Registers a curated editor for an {@code EnchantmentEntityEffect} dispatch type. */
    public static void registerEntityEffect(Identifier effectId, NodeEditorSpec spec) {
        ENTITY_EFFECTS.put(Objects.requireNonNull(effectId), Objects.requireNonNull(spec));
    }

    /** Registers a curated editor for an {@code EnchantmentLocationBasedEffect} dispatch type. */
    public static void registerLocationEffect(Identifier effectId, NodeEditorSpec spec) {
        LOCATION_EFFECTS.put(Objects.requireNonNull(effectId), Objects.requireNonNull(spec));
    }

    /** Registers a curated editor for an {@code EnchantmentValueEffect} dispatch type. */
    public static void registerValueEffect(Identifier effectId, NodeEditorSpec spec) {
        VALUE_EFFECTS.put(Objects.requireNonNull(effectId), Objects.requireNonNull(spec));
    }

    /** Registers a curated editor for a {@code LootItemCondition} predicate type. */
    public static void registerCondition(Identifier conditionId, NodeEditorSpec spec) {
        CONDITIONS.put(Objects.requireNonNull(conditionId), Objects.requireNonNull(spec));
    }

    /** Registers a curated editor for a {@code SpellFieldEffect} dispatch type. */
    public static void registerSpellFieldEffect(Identifier effectId, Set<SpellFieldTarget> targets, NodeEditorSpec spec) {
        Objects.requireNonNull(effectId);
        Objects.requireNonNull(spec);
        Set<SpellFieldTarget> copy = targets == null || targets.isEmpty()
                ? EnumSet.noneOf(SpellFieldTarget.class)
                : EnumSet.copyOf(targets);
        SPELL_FIELD_EFFECTS.put(effectId, new SpellFieldEffectRegistration(effectId, Collections.unmodifiableSet(copy), spec));
    }

    /** Registers a curated editor for a {@code SpellFieldShape} dispatch type. */
    public static void registerSpellFieldShape(Identifier shapeId, NodeEditorSpec spec) {
        SPELL_FIELD_SHAPES.put(Objects.requireNonNull(shapeId), Objects.requireNonNull(spec));
    }

    /** Registers a curated editor for a {@code DistanceScalingFunction} dispatch type. */
    public static void registerScalingFunction(Identifier scalingId, NodeEditorSpec spec) {
        SCALING_FUNCTIONS.put(Objects.requireNonNull(scalingId), Objects.requireNonNull(spec));
    }

    /**
     * Registers a curated editor for a custom {@code LevelBasedValue} dispatch type.
     * Live level previews automatically decode through {@code LevelBasedValue.CODEC}.
     */
    public static void registerLevelBasedValue(Identifier typeId, NodeEditorSpec spec) {
        registerLevelBasedValue(typeId, spec, null);
    }

    /**
     * Registers a curated editor and optional fast preview {@link LevelBasedValueEvaluator}
     * for a custom {@code LevelBasedValue} dispatch type.
     */
    public static void registerLevelBasedValue(
            Identifier typeId,
            NodeEditorSpec spec,
            @Nullable LevelBasedValueEvaluator evaluator
    ) {
        Objects.requireNonNull(typeId);
        Objects.requireNonNull(spec);
        LEVEL_BASED_VALUES.put(typeId, new LevelBasedValueRegistration(typeId, spec, evaluator));
    }

    // -------------------------------------------------------------------------
    // Lookup API
    // -------------------------------------------------------------------------

    public static Optional<NodeEditorSpec> getEffectComponent(Identifier id) {
        return Optional.ofNullable(id != null ? EFFECT_COMPONENTS.get(id) : null);
    }

    public static Optional<EffectComponentRegistration> getEffectComponentRegistration(Identifier id) {
        return Optional.ofNullable(id != null ? EFFECT_COMPONENT_REGISTRATIONS.get(id) : null);
    }

    public static EffectComponentKind getEffectComponentKind(Identifier id) {
        if (id == null) return EffectComponentKind.UNKNOWN;
        EffectComponentRegistration reg = EFFECT_COMPONENT_REGISTRATIONS.get(id);
        return reg != null ? reg.kind() : EffectComponentKind.UNKNOWN;
    }

    public static Optional<NodeEditorSpec> getEntityEffect(Identifier id) {
        return Optional.ofNullable(id != null ? ENTITY_EFFECTS.get(id) : null);
    }

    public static Optional<NodeEditorSpec> getLocationEffect(Identifier id) {
        if (id == null) return Optional.empty();
        NodeEditorSpec loc = LOCATION_EFFECTS.get(id);
        return Optional.ofNullable(loc != null ? loc : ENTITY_EFFECTS.get(id));
    }

    public static Optional<NodeEditorSpec> getValueEffect(Identifier id) {
        return Optional.ofNullable(id != null ? VALUE_EFFECTS.get(id) : null);
    }

    public static Optional<NodeEditorSpec> getCondition(Identifier id) {
        return Optional.ofNullable(id != null ? CONDITIONS.get(id) : null);
    }

    public static Optional<SpellFieldEffectRegistration> getSpellFieldEffect(Identifier id) {
        return Optional.ofNullable(id != null ? SPELL_FIELD_EFFECTS.get(id) : null);
    }

    public static Optional<NodeEditorSpec> getSpellFieldShape(Identifier id) {
        return Optional.ofNullable(id != null ? SPELL_FIELD_SHAPES.get(id) : null);
    }

    public static Optional<NodeEditorSpec> getScalingFunction(Identifier id) {
        return Optional.ofNullable(id != null ? SCALING_FUNCTIONS.get(id) : null);
    }

    public static Optional<LevelBasedValueRegistration> getLevelBasedValue(Identifier id) {
        return Optional.ofNullable(id != null ? LEVEL_BASED_VALUES.get(id) : null);
    }

    public static Map<Identifier, NodeEditorSpec> allEffectComponents() {
        return Collections.unmodifiableMap(EFFECT_COMPONENTS);
    }

    public static Map<Identifier, EffectComponentRegistration> allEffectComponentRegistrations() {
        return Collections.unmodifiableMap(EFFECT_COMPONENT_REGISTRATIONS);
    }

    public static Map<Identifier, NodeEditorSpec> allEntityEffects() {
        return Collections.unmodifiableMap(ENTITY_EFFECTS);
    }

    public static Map<Identifier, NodeEditorSpec> allLocationEffects() {
        return Collections.unmodifiableMap(LOCATION_EFFECTS);
    }

    public static Map<Identifier, NodeEditorSpec> allValueEffects() {
        return Collections.unmodifiableMap(VALUE_EFFECTS);
    }

    public static Map<Identifier, NodeEditorSpec> allConditions() {
        return Collections.unmodifiableMap(CONDITIONS);
    }

    public static Map<Identifier, SpellFieldEffectRegistration> allSpellFieldEffects() {
        return Collections.unmodifiableMap(SPELL_FIELD_EFFECTS);
    }

    public static Map<Identifier, NodeEditorSpec> allSpellFieldShapes() {
        return Collections.unmodifiableMap(SPELL_FIELD_SHAPES);
    }

    public static Map<Identifier, NodeEditorSpec> allScalingFunctions() {
        return Collections.unmodifiableMap(SCALING_FUNCTIONS);
    }

    public static Map<Identifier, LevelBasedValueRegistration> allLevelBasedValues() {
        return Collections.unmodifiableMap(LEVEL_BASED_VALUES);
    }
}
