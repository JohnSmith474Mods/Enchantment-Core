package johnsmith.enchantmentcore.api.client.designer;

/**
 * Structural schema classification for an enchantment effect {@code DataComponentType<?>},
 * telling the Enchantment Designer how to wrap, preview, scaffold default JSON, and bind
 * {@code SpellField} triggers for components registered in {@link DesignerRegistry}.
 */
public enum EffectComponentKind {

    /** {@code List<EnchantmentAttributeEffect>} (e.g., {@code minecraft:attributes}). */
    ATTRIBUTES,

    /** {@code List<ConditionalEffect<EnchantmentValueEffect>>} (e.g., {@code minecraft:damage}). */
    CONDITIONAL_VALUE_LIST,

    /** Single {@code EnchantmentValueEffect} object (e.g., {@code minecraft:crossbow_charge_time}). */
    SINGLE_VALUE,

    /** {@code List<TargetedConditionalEffect<EnchantmentEntityEffect>>} (e.g., {@code minecraft:post_attack}). */
    POST_ATTACK_LIST,

    /** {@code List<ConditionalEffect<EnchantmentEntityEffect>>} (e.g., {@code minecraft:tick}, custom event triggers). */
    CONDITIONAL_ENTITY_LIST,

    /** {@code List<ConditionalEffect<EnchantmentLocationBasedEffect>>} (e.g., {@code minecraft:location_changed}). */
    CONDITIONAL_LOCATION_LIST,

    /**
     * {@code List<ConditionalEffect<T>>} where each entry's inner {@code "effect"} object is a custom
     * mod record edited by the registered {@link NodeEditorSpec#editor()}.
     */
    CUSTOM_CONDITIONAL_LIST,

    /**
     * Single custom JSON object edited directly by the registered {@link NodeEditorSpec#editor()}
     * (e.g., {@code enchantment_core:bow_charge_time}).
     */
    CUSTOM_OBJECT,

    /** Empty {@code {}} unit marker component requiring no parameters (e.g., Curse of Binding). */
    UNIT_MARKER,

    /** Virtual Spell Field trigger-binding container ({@code enchantment_core:spell_field}). */
    SPELL_FIELD_VIRTUAL,

    /** Unclassified component falling back to structural auto-inference and Raw JSON. */
    UNKNOWN;

    /**
     * Returns {@code true} if this component kind evaluates {@code EnchantmentEntityEffect} or
     * {@code EnchantmentLocationBasedEffect} triggers and can therefore host spatial Spell Field bindings.
     */
    public boolean supportsSpellFieldTrigger() {
        return this == POST_ATTACK_LIST
                || this == CONDITIONAL_ENTITY_LIST
                || this == CONDITIONAL_LOCATION_LIST;
    }
}
