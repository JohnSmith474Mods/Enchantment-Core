package johnsmith.enchantmentcore.client.gui.designer.builtin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.client.designer.DesignerCategory;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry.SpellFieldTarget;
import johnsmith.enchantmentcore.api.client.designer.EditorContext;
import johnsmith.enchantmentcore.api.client.designer.EffectComponentKind;
import johnsmith.enchantmentcore.api.client.designer.InspectorFormBuilder;
import johnsmith.enchantmentcore.api.client.designer.NodeEditorSpec;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.api.enchantment.effect.AreaGravityDamageEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.AutoSmeltEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.BonusLootEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.BowChargeTimeEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.BuoyancyEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.ClimbingEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.DamageHealingEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.DropItemEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.ExperienceYieldEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.ExplosionDefinition;
import johnsmith.enchantmentcore.api.enchantment.effect.ExplosionEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.FluidFogDensityEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.FluidWalkerEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.HealingEntityEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.InvulnerabilityFrameModifierEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.MultiJumpEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.SetFireDurationEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.StreakEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.TransparencyEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.projectile.HomingProjectileEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.projectile.MagneticProjectileEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.projectile.RicochetProjectileEffect;
import johnsmith.enchantmentcore.api.enchantment.effect.projectile.ShrapnelProjectileEffect;
import johnsmith.enchantmentcore.api.enchantment.value.DiminishingReturnsValue;
import johnsmith.enchantmentcore.api.enchantment.value.NegateValue;
import johnsmith.enchantmentcore.api.enchantment.value.PolynomialValue;
import johnsmith.enchantmentcore.api.enchantment.value.ProbabilisticValue;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState;
import johnsmith.enchantmentcore.client.gui.designer.shell.LevelBasedValueInspector;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Registers all built-in curated vanilla Minecraft and Enchantment Core {@link NodeEditorSpec}s
 * into the public {@link DesignerRegistry}, dogfooding the same API exposed to third-party mods.
 */
public final class BuiltinDesignerSpecs {

    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);

    private static final List<String> ATTRIBUTE_OPS = List.of("add_value", "add_multiplied_base", "add_multiplied_total");
    private static final List<String> EXPLOSION_INTERACTIONS = List.of("none", "block", "mob", "tnt", "trigger");
    private static final List<String> HEALING_TYPES = List.of("healing", "absorption");
    private static final List<String> EQUIPMENT_SLOTS = List.of("mainhand", "offhand", "feet", "legs", "chest", "head", "body", "saddle");

    private BuiltinDesignerSpecs() {}

    private static Item mcItem(String path) {
        return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(path));
    }

    /**
     * Ensures all built-in vanilla and Enchantment Core curated editor specs are registered once.
     */
    public static void ensureRegistered() {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        registerValueEffects();
        registerVanillaEntityAndLocationEffects();
        registerEnchantmentCoreEntityEffects();
        registerEffectComponents();
        registerLevelBasedValues();
        registerSpellFieldShapes();
        registerDistanceScalingFunctions();
        registerSpellFieldEffects();
    }

    // -------------------------------------------------------------------------
    // 1. Vanilla Value Effects
    // -------------------------------------------------------------------------

    private static void registerValueEffects() {
        DesignerRegistry.registerValueEffect(mc("add"), NodeEditorSpec.builder("Add")
                .description("Adds a level-scaled value to the incoming numeric quantity.")
                .icon(Items.GLOWSTONE_DUST)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> obj("type", "minecraft:add", "value", linear(1.0, 1.0)))
                .summary(el -> "+ " + LevelBasedValueInspector.summarize(field(el, "value")))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Add Value Effect");
                    form.levelBasedValue(obj, "value", "Amount to Add",
                            "Added directly to the base value (negative values subtract).", 1.0);
                })
                .build());

        DesignerRegistry.registerValueEffect(mc("multiply"), NodeEditorSpec.builder("Multiply")
                .description("Multiplies the incoming numeric quantity by a level-scaled factor.")
                .icon(Items.REDSTONE)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> obj("type", "minecraft:multiply", "factor", linear(1.1, 0.1)))
                .summary(el -> "× " + LevelBasedValueInspector.summarize(field(el, "factor")))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Multiply Value Effect");
                    form.levelBasedValue(obj, "factor", "Multiplier Factor",
                            "Multiplies the running value (e.g. 1.25 = +25%, 0.8 = -20%).", 1.25);
                })
                .build());

        DesignerRegistry.registerValueEffect(mc("set"), NodeEditorSpec.builder("Set")
                .description("Overrides the incoming numeric quantity with a level-scaled value.")
                .icon(Items.COMPARATOR)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> obj("type", "minecraft:set", "value", linear(1.0, 1.0)))
                .summary(el -> "= " + LevelBasedValueInspector.summarize(field(el, "value")))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Set Value Effect");
                    form.levelBasedValue(obj, "value", "Target Value",
                            "Replaces the running value outright.", 1.0);
                })
                .build());

        DesignerRegistry.registerValueEffect(mc("remove_binomial"), NodeEditorSpec.builder("Remove Binomial")
                .description("Independently removes each unit of the incoming integer value with probability 'chance' (used by Unbreaking).")
                .icon(Items.ANVIL)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> obj("type", "minecraft:remove_binomial", "chance", linear(0.2, 0.1)))
                .summary(el -> "Binomial Chance: " + LevelBasedValueInspector.summarize(field(el, "chance")))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Binomial Removal");
                    form.levelBasedValue(obj, "chance", "Removal Chance (0..1)",
                            "Probability per point (0.0 to 1.0) that a unit is prevented/removed.", 0.25);
                })
                .build());

        DesignerRegistry.registerValueEffect(mc("all_of"), NodeEditorSpec.builder("All Of (Value Group)")
                .description("Applies a sequence of nested value effects in order.")
                .icon(Items.CHEST)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:all_of");
                    o.add("effects", new JsonArray());
                    return o;
                })
                .summary(el -> "Group (" + arraySize(el, "effects") + " value effects)")
                .editor((ctx, form) -> form.infoBox(
                        "Select any sub-effect in the Outline Tree or click a card below to inspect it.",
                        ValidationSeverity.INFO))
                .build());
    }

    // -------------------------------------------------------------------------
    // 2. Vanilla Entity & Location Effects
    // -------------------------------------------------------------------------

    private static void registerVanillaEntityAndLocationEffects() {
        // minecraft:attribute (Location-based)
        DesignerRegistry.registerLocationEffect(mc("attribute"), NodeEditorSpec.builder("Attribute Modifier")
                .description("Applies a dynamic entity attribute modifier while the enchantment condition is active (e.g. Soul Speed movement speed).")
                .icon(Items.SUGAR)
                .category(DesignerCategory.ATTRIBUTES)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:attribute");
                    o.addProperty("id", "minecraft:enchantment.custom");
                    o.addProperty("attribute", "minecraft:movement_speed");
                    o.addProperty("operation", "add_value");
                    o.add("amount", linear(0.05, 0.02));
                    return o;
                })
                .summary(el -> shortId(str(el, "attribute", "?")) + " (" + str(el, "operation", "add_value")
                        + "): " + LevelBasedValueInspector.summarize(field(el, "amount")))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Attribute Modifier");
                    form.textField(obj, "id", "Modifier ID",
                            "Unique resource ID identifying this attribute modifier instance.",
                            "namespace:enchantment.id", 128, "minecraft:enchantment.custom");
                    form.registryPicker(obj, "attribute", "Attribute",
                            "Target entity attribute to modify.",
                            Registries.ATTRIBUTE, false, "minecraft:movement_speed");
                    form.enumDropdown(obj, "operation", "Operation",
                            "How the modifier combines with base attribute values.",
                            ATTRIBUTE_OPS, "add_value");
                    form.levelBasedValue(obj, "amount", "Amount",
                            "Level-scaled magnitude applied to the attribute.", 0.05);
                })
                .build());

        // minecraft:ignite
        DesignerRegistry.registerEntityEffect(mc("ignite"), NodeEditorSpec.builder("Ignite")
                .description("Sets the affected entity on fire for a level-scaled duration in seconds.")
                .icon(Items.FLINT_AND_STEEL)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> obj("type", "minecraft:ignite", "duration", linear(4.0, 4.0)))
                .summary(el -> "Ignite " + LevelBasedValueInspector.summarize(field(el, "duration")) + "s")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Ignite Entity");
                    form.levelBasedValue(obj, "duration", "Burn Duration (s)",
                            "Duration in seconds that the target burns.", 4.0);
                })
                .build());

        // minecraft:damage_entity
        DesignerRegistry.registerEntityEffect(mc("damage_entity"), NodeEditorSpec.builder("Damage Entity")
                .description("Deals direct damage of a chosen DamageType between a minimum and maximum level-scaled range.")
                .icon(Items.IRON_SWORD)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:damage_entity");
                    o.addProperty("damage_type", "minecraft:thorns");
                    o.add("min_damage", linear(1.0, 1.0));
                    o.add("max_damage", linear(4.0, 1.0));
                    return o;
                })
                .summary(el -> shortId(str(el, "damage_type", "damage")) + " (" + LevelBasedValueInspector.summarize(field(el, "min_damage")) + ")")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Damage Entity");
                    form.registryPicker(obj, "damage_type", "Damage Type",
                            "DamageType registry ID used to inflict the damage.",
                            Registries.DAMAGE_TYPE, false, "minecraft:thorns");
                    form.levelBasedValue(obj, "min_damage", "Min Damage",
                            "Minimum damage rolled per trigger.", 1.0);
                    form.levelBasedValue(obj, "max_damage", "Max Damage",
                            "Maximum damage rolled per trigger.", 4.0);
                })
                .build());

        // minecraft:apply_mob_effect
        DesignerRegistry.registerEntityEffect(mc("apply_mob_effect"), NodeEditorSpec.builder("Apply Mob Effect")
                .description("Inflicts a status effect (potion effect) with level-scaled duration and amplifier ranges.")
                .icon(Items.POTION)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:apply_mob_effect");
                    o.addProperty("to_apply", "minecraft:slowness");
                    o.add("min_duration", linear(3.0, 1.0));
                    o.add("max_duration", linear(5.0, 1.0));
                    o.add("min_amplifier", new JsonPrimitive(0.0));
                    o.add("max_amplifier", new JsonPrimitive(1.0));
                    return o;
                })
                .summary(el -> shortId(str(el, "to_apply", "effect")) + " (" + LevelBasedValueInspector.summarize(field(el, "min_duration")) + "s)")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Apply Status Effect");
                    form.registryPicker(obj, "to_apply", "Mob Effect / #Tag",
                            "Status effect ID or #mob_effect tag to apply.",
                            Registries.MOB_EFFECT, true, "minecraft:slowness");
                    form.levelBasedValue(obj, "min_duration", "Min Duration (s)",
                            "Minimum duration in seconds.", 3.0);
                    form.levelBasedValue(obj, "max_duration", "Max Duration (s)",
                            "Maximum duration in seconds.", 5.0);
                    form.levelBasedValue(obj, "min_amplifier", "Min Amplifier",
                            "Minimum amplifier (0 = Level I, 1 = Level II).", 0.0);
                    form.levelBasedValue(obj, "max_amplifier", "Max Amplifier",
                            "Maximum amplifier (0 = Level I, 1 = Level II).", 1.0);
                })
                .build());

        // minecraft:change_item_damage
        DesignerRegistry.registerEntityEffect(mc("change_item_damage"), NodeEditorSpec.builder("Change Item Damage")
                .description("Consumes (positive) or restores (negative) durability on the enchanted item.")
                .icon(Items.DAMAGED_ANVIL)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> obj("type", "minecraft:change_item_damage", "amount", new JsonPrimitive(1.0)))
                .summary(el -> "Item Damage: " + LevelBasedValueInspector.summarize(field(el, "amount")))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Item Durability Change");
                    form.levelBasedValue(obj, "amount", "Damage Amount",
                            "Positive values consume durability; negative values repair.", 1.0);
                })
                .build());

        // minecraft:play_sound
        DesignerRegistry.registerEntityEffect(mc("play_sound"), NodeEditorSpec.builder("Play Sound")
                .description("Plays a registered SoundEvent at the target's location with configurable volume and pitch.")
                .icon(Items.NOTE_BLOCK)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:play_sound");
                    o.addProperty("sound", "minecraft:entity.experience_orb.pickup");
                    o.addProperty("volume", 1.0);
                    o.addProperty("pitch", 1.0);
                    return o;
                })
                .summary(el -> "Sound: " + shortId(str(el, "sound", "?")))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Sound Playback");
                    form.registryPicker(obj, "sound", "Sound Event",
                            "Registered SoundEvent ID.",
                            Registries.SOUND_EVENT, false, "minecraft:entity.experience_orb.pickup");
                    form.floatProvider(obj, "volume", "Volume",
                            "Sound volume (typically 0.0 to 4.0).", 1.0F);
                    form.floatProvider(obj, "pitch", "Pitch",
                            "Sound pitch multiplier (typically 0.5 to 2.0).", 1.0F);
                })
                .build());

        // minecraft:summon_entity
        DesignerRegistry.registerEntityEffect(mc("summon_entity"), NodeEditorSpec.builder("Summon Entity")
                .description("Spawns an entity (such as lightning_bolt) at the affected target's position.")
                .icon(Items.TRIDENT)
                .category(DesignerCategory.WORLD_AND_LOOT)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:summon_entity");
                    o.addProperty("entity", "minecraft:lightning_bolt");
                    o.addProperty("join_team", false);
                    return o;
                })
                .summary(el -> "Summon " + shortId(str(el, "entity", "?")))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Summon Entity");
                    form.registryPicker(obj, "entity", "Entity Type",
                            "Entity type ID or #entity_type tag to spawn.",
                            Registries.ENTITY_TYPE, true, "minecraft:lightning_bolt");
                    form.boolToggle(obj, "join_team", "Join Team",
                            "If enabled, the summoned entity joins the caster's scoreboard team.", false);
                })
                .build());

        // minecraft:explode (vanilla)
        DesignerRegistry.registerEntityEffect(mc("explode"), NodeEditorSpec.builder("Explode (Vanilla)")
                .description("Triggers a vanilla Minecraft explosion with configurable radius, knockback, fire, particles, and sound.")
                .icon(Items.TNT)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:explode");
                    o.addProperty("attribute_to_user", true);
                    o.addProperty("block_interaction", "none");
                    o.addProperty("create_fire", false);
                    o.add("radius", linear(2.0, 0.5));
                    o.add("knockback_multiplier", new JsonPrimitive(1.0));
                    o.addProperty("sound", "minecraft:entity.generic.explode");
                    return o;
                })
                .summary(el -> "Radius " + LevelBasedValueInspector.summarize(field(el, "radius")) + " (" + str(el, "block_interaction", "none") + ")")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Vanilla Explosion");
                    form.levelBasedValue(obj, "radius", "Radius",
                            "Explosion blast radius in blocks.", 2.0);
                    form.levelBasedValue(obj, "knockback_multiplier", "Knockback Multiplier",
                            "Scales blast knockback applied to entities.", 1.0);
                    form.enumDropdown(obj, "block_interaction", "Block Interaction",
                            "How the explosion affects surrounding blocks.",
                            EXPLOSION_INTERACTIONS, "none");
                    form.boolToggle(obj, "attribute_to_user", "Attribute to User",
                            "Credits kills and aggro to the enchanting user.", true);
                    form.boolToggle(obj, "create_fire", "Create Fire",
                            "Randomly ignites blocks within the blast radius.", false);
                    form.registryPicker(obj, "damage_type", "Damage Type (Optional)",
                            "Optional override DamageType ID.",
                            Registries.DAMAGE_TYPE, false, "");
                    form.registryPicker(obj, "sound", "Explosion Sound",
                            "Sound played when detonating.",
                            Registries.SOUND_EVENT, false, "minecraft:entity.generic.explode");
                })
                .build());

        // minecraft:run_function
        DesignerRegistry.registerEntityEffect(mc("run_function"), NodeEditorSpec.builder("Run Function")
                .description("Executes a datapack mcfunction with the affected entity as context.")
                .icon(Items.COMMAND_BLOCK)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> obj("type", "minecraft:run_function", "function", new JsonPrimitive("namespace:my_function")))
                .summary(el -> "fn " + str(el, "function", "?"))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Run Datapack Function");
                    form.textField(obj, "function", "Function ID",
                            "Namespaced mcfunction identifier (e.g. my_pack:effects/strike).",
                            "namespace:path", 160, "");
                })
                .build());

        // minecraft:spawn_particles
        DesignerRegistry.registerEntityEffect(mc("spawn_particles"), NodeEditorSpec.builder("Spawn Particles")
                .description("Emits particles around the entity's position or bounding box.")
                .icon(Items.GLOW_INK_SAC)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:spawn_particles");
                    JsonObject p = new JsonObject();
                    p.addProperty("type", "minecraft:flame");
                    o.add("particle", p);
                    o.addProperty("speed", 0.05);
                    return o;
                })
                .summary(el -> {
                    JsonElement p = field(el, "particle");
                    String pt = p instanceof JsonObject po ? str(po, "type", "particle") : "particle";
                    return "Particles: " + shortId(pt);
                })
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Particle Emission");
                    JsonObject pObj = obj.has("particle") && obj.get("particle").isJsonObject()
                            ? obj.getAsJsonObject("particle")
                            : new JsonObject();
                    obj.add("particle", pObj);
                    form.registryPicker(pObj, "type", "Particle Type",
                            "Particle type ID to spawn.",
                            Registries.PARTICLE_TYPE, false, "minecraft:flame");
                    form.floatProvider(obj, "speed", "Speed",
                            "Particle initial speed.", 0.05F);
                    form.infoBox("Use the [JSON] header button for custom horizontal/vertical position & velocity spread objects.",
                            ValidationSeverity.INFO);
                })
                .build());

        // minecraft:all_of (Entity & Location container)
        NodeEditorSpec allOfSpec = NodeEditorSpec.builder("All Of (Effect Group)")
                .description("Executes every nested sub-effect in sequence when triggered.")
                .icon(Items.CHEST)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "minecraft:all_of");
                    o.add("effects", new JsonArray());
                    return o;
                })
                .summary(el -> "Group (" + arraySize(el, "effects") + " sub-effects)")
                .editor((ctx, form) -> form.infoBox(
                        "Select any sub-effect in the Outline Tree or click a card below to edit it.",
                        ValidationSeverity.INFO))
                .build();
        DesignerRegistry.registerEntityEffect(mc("all_of"), allOfSpec);
        DesignerRegistry.registerLocationEffect(mc("all_of"), allOfSpec);
    }

    // -------------------------------------------------------------------------
    // 3. Enchantment Core Entity & Location Effects
    // -------------------------------------------------------------------------

    private static void registerEnchantmentCoreEntityEffects() {
        // enchantment_core:set_fire_duration
        DesignerRegistry.registerEntityEffect(ec(SetFireDurationEffect.KEY), NodeEditorSpec.builder("Set Fire Duration (EC)")
                .description("Assigns or extends an entity's remaining fire duration in seconds using a level-scaled curve.")
                .icon(Items.BLAZE_POWDER)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> obj("type", ecStr(SetFireDurationEffect.KEY), SetFireDurationEffect.DURATION, linear(4.0, 2.0)))
                .summary(el -> "Fire " + LevelBasedValueInspector.summarize(field(el, SetFireDurationEffect.DURATION)) + "s")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Set Fire Duration");
                    form.levelBasedValue(obj, SetFireDurationEffect.DURATION, "Duration (s)",
                            "Fire burn duration in seconds.", 4.0);
                })
                .build());

        // enchantment_core:healing
        DesignerRegistry.registerEntityEffect(ec(HealingEntityEffect.KEY), NodeEditorSpec.builder("Healing / Absorption (EC)")
                .description("Restores health or grants temporary absorption hearts on entity interaction.")
                .icon(Items.GOLDEN_APPLE)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr(HealingEntityEffect.KEY));
                    o.add(HealingEntityEffect.AMOUNT, linear(2.0, 1.0));
                    o.addProperty(HealingEntityEffect.HEALING_TYPE, "healing");
                    return o;
                })
                .summary(el -> str(el, HealingEntityEffect.HEALING_TYPE, "healing") + ": "
                        + LevelBasedValueInspector.summarize(field(el, HealingEntityEffect.AMOUNT)))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Entity Healing");
                    form.enumDropdown(obj, HealingEntityEffect.HEALING_TYPE, "Healing Type",
                            "Restore health ('healing') or grant yellow absorption hearts ('absorption').",
                            HEALING_TYPES, "healing");
                    form.levelBasedValue(obj, HealingEntityEffect.AMOUNT, "Amount (Half-Hearts)",
                            "Health points restored (2.0 = 1 full heart).", 2.0);
                    form.levelBasedValue(obj, HealingEntityEffect.MAX_ABSORPTION, "Max Absorption (Optional)",
                            "Cap on absorption hearts when using 'absorption' mode.", 4.0);
                })
                .build());

        // enchantment_core:drop_item
        DesignerRegistry.registerEntityEffect(ec(DropItemEffect.KEY), NodeEditorSpec.builder("Disarm / Drop Item (EC)")
                .description("Forces the target entity to drop equipped items from the selected equipment slots.")
                .icon(Items.DROPPER)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr(DropItemEffect.KEY));
                    o.add(DropItemEffect.CHANCE, linear(0.15, 0.1));
                    JsonArray slots = new JsonArray();
                    slots.add("mainhand");
                    o.add(DropItemEffect.SLOTS, slots);
                    o.addProperty(DropItemEffect.PICK_ONE_RANDOMLY, true);
                    return o;
                })
                .summary(el -> "Drop Chance: " + LevelBasedValueInspector.summarize(field(el, DropItemEffect.CHANCE)))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Disarm / Drop Item");
                    form.levelBasedValue(obj, DropItemEffect.CHANCE, "Drop Chance (0..1)",
                            "Probability that the disarm triggers.", 0.2);
                    form.stringList(obj, DropItemEffect.SLOTS, "Target Equipment Slots",
                            "Equipment slots eligible to be dropped (mainhand, offhand, head, chest, legs, feet).",
                            "mainhand",
                            () -> johnsmith.enchantmentcore.client.gui.designer.DesignerWidgets.buildEnumSuggestions(EQUIPMENT_SLOTS, "Equipment Slot"));
                    form.boolToggle(obj, DropItemEffect.PICK_ONE_RANDOMLY, "Pick One Randomly",
                            "Drop only one random occupied slot instead of all matching slots.", true);
                })
                .build());

        // enchantment_core:invulnerability_frame_modifier
        DesignerRegistry.registerEntityEffect(ec(InvulnerabilityFrameModifierEffect.KEY), NodeEditorSpec.builder("Invulnerability Frames (EC)")
                .description("Modifies the target entity's post-hit invulnerability timer (invulnerableTime in ticks).")
                .icon(Items.CLOCK)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> obj("type", ecStr(InvulnerabilityFrameModifierEffect.KEY),
                        InvulnerabilityFrameModifierEffect.AMOUNT, linear(-2.0, -2.0)))
                .summary(el -> "I-Frames: " + LevelBasedValueInspector.summarize(field(el, InvulnerabilityFrameModifierEffect.AMOUNT)) + "t")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Invulnerability Frame Modifier");
                    form.levelBasedValue(obj, InvulnerabilityFrameModifierEffect.AMOUNT, "Tick Delta",
                            "Ticks added to or subtracted from invulnerableTime (negative = faster hits).", -2.0);
                })
                .build());

        // enchantment_core:area_gravity_damage
        DesignerRegistry.registerEntityEffect(ec(AreaGravityDamageEffect.KEY), NodeEditorSpec.builder("Area Gravity Damage (EC)")
                .description("Generates a localized gravitational pull (positive) or push (negative) vortex with radial area damage.")
                .icon(Items.ENDER_EYE)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr(AreaGravityDamageEffect.KEY));
                    o.add(AreaGravityDamageEffect.STRENGTH, linear(0.5, 0.25));
                    o.add(AreaGravityDamageEffect.RADIUS, linear(4.0, 1.0));
                    o.add(AreaGravityDamageEffect.DAMAGE, linear(2.0, 1.0));
                    return o;
                })
                .summary(el -> "Radius " + LevelBasedValueInspector.summarize(field(el, AreaGravityDamageEffect.RADIUS))
                        + ", Dmg " + LevelBasedValueInspector.summarize(field(el, AreaGravityDamageEffect.DAMAGE)))
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Gravity Vortex & Area Damage");
                    form.levelBasedValue(obj, AreaGravityDamageEffect.STRENGTH, "Pull/Push Strength",
                            "Velocity impulse applied to nearby entities (positive pulls inward).", 0.5);
                    form.levelBasedValue(obj, AreaGravityDamageEffect.RADIUS, "Effect Radius",
                            "Search radius in blocks around the target.", 4.0);
                    form.levelBasedValue(obj, AreaGravityDamageEffect.DAMAGE, "Area Damage",
                            "Damage inflicted to affected entities in the vortex.", 2.0);
                })
                .build());

        // enchantment_core:explode (Entity & Location)
        NodeEditorSpec ecExplode = NodeEditorSpec.builder("Configurable Explosion (EC)")
                .description("Triggers an Enchantment Core configurable explosion with chance scaling, fire, damage, and interaction rules.")
                .icon(Items.TNT_MINECART)
                .category(DesignerCategory.COMBAT)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr(ExplosionEffect.KEY));
                    o.add(ExplosionEffect.CHANCE, new JsonPrimitive(1.0));
                    JsonObject def = new JsonObject();
                    def.add(ExplosionDefinition.RADIUS, linear(2.0, 0.5));
                    def.addProperty(ExplosionDefinition.CREATE_FIRE, false);
                    def.addProperty(ExplosionDefinition.DAMAGE_ENTITIES, true);
                    def.addProperty(ExplosionDefinition.EXPLOSION_INTERACTION, "none");
                    o.add(ExplosionEffect.EXPLOSION, def);
                    return o;
                })
                .summary(el -> {
                    JsonElement def = field(el, ExplosionEffect.EXPLOSION);
                    return "Explosion Radius: " + LevelBasedValueInspector.summarize(field(def, ExplosionDefinition.RADIUS));
                })
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Explosion Trigger");
                    form.levelBasedValue(obj, ExplosionEffect.CHANCE, "Trigger Chance (0..1)",
                            "Probability that the explosion detonates.", 1.0);
                    JsonObject def = obj.has(ExplosionEffect.EXPLOSION) && obj.get(ExplosionEffect.EXPLOSION).isJsonObject()
                            ? obj.getAsJsonObject(ExplosionEffect.EXPLOSION)
                            : new JsonObject();
                    obj.add(ExplosionEffect.EXPLOSION, def);
                    form.section("Explosion Definition");
                    form.levelBasedValue(def, ExplosionDefinition.RADIUS, "Blast Radius",
                            "Explosion radius in blocks.", 2.0);
                    form.enumDropdown(def, ExplosionDefinition.EXPLOSION_INTERACTION, "Block Interaction",
                            "Controls whether blocks break, drop items, or stay intact.",
                            EXPLOSION_INTERACTIONS, "none");
                    form.boolToggle(def, ExplosionDefinition.DAMAGE_ENTITIES, "Damage Entities",
                            "Whether entities within blast radius take explosion damage.", true);
                    form.boolToggle(def, ExplosionDefinition.CREATE_FIRE, "Create Fire",
                            "Whether fire blocks are spawned inside the crater.", false);
                    form.registryPicker(def, ExplosionDefinition.SOUND, "Sound (Optional)",
                            "Optional override sound event.",
                            Registries.SOUND_EVENT, false, "");
                })
                .build();
        DesignerRegistry.registerEntityEffect(ec(ExplosionEffect.KEY), ecExplode);
        DesignerRegistry.registerLocationEffect(ec(ExplosionEffect.KEY), ecExplode);
    }

    // -------------------------------------------------------------------------
    // 4. Vanilla & Enchantment Core Effect Components
    // -------------------------------------------------------------------------

    private static void registerEffectComponents() {
        // Virtual Spell Field binding component
        registerComp(EnchantmentDraftState.SPELL_FIELD_VIRTUAL_ID, EffectComponentKind.SPELL_FIELD_VIRTUAL, "Spell Fields",
                "Spatial 3D volume/topology spell fields bound to enchantment triggers. Open any binding in the interactive 3D Spell Field Designer.",
                Items.ENDER_EYE, DesignerCategory.SPELL_FIELD);

        // Vanilla Core Components
        registerComp(mc("attributes"), EffectComponentKind.ATTRIBUTES, "Attributes",
                "Passive entity attribute modifiers applied whenever the enchanted item is in a matching equipment slot.",
                Items.SUGAR, DesignerCategory.ATTRIBUTES);
        registerComp(mc("damage"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Attack Damage",
                "Modifies melee attack damage dealt by the enchanted weapon (list of conditional value effects).",
                Items.NETHERITE_SWORD, DesignerCategory.COMBAT);
        registerComp(mc("damage_protection"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Damage Protection",
                "Reduces incoming damage matching conditions (e.g. Protection, Fire/Blast/Projectile Protection).",
                Items.DIAMOND_CHESTPLATE, DesignerCategory.COMBAT);
        registerComp(mc("knockback"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Knockback",
                "Modifies knockback impulse applied on melee hits.",
                Items.PISTON, DesignerCategory.COMBAT);
        registerComp(mc("armor_effectiveness"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Armor Effectiveness",
                "Scales the target's armor effectiveness (e.g. Breach reduces target armor effectiveness).",
                Items.MACE, DesignerCategory.COMBAT);
        registerComp(mc("smash_damage_per_fallen_block"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Smash Damage / Block",
                "Modifies mace smash bonus damage per block fallen (e.g. Density).",
                Items.HEAVY_CORE, DesignerCategory.COMBAT);
        registerComp(mc("item_damage"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Item Durability Damage",
                "Modifies durability loss when the enchanted item is used (e.g. Unbreaking).",
                Items.ANVIL, DesignerCategory.UTILITY);
        registerComp(mc("repair_with_xp"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Repair With XP",
                "Converts collected experience orbs into durability repair (e.g. Mending).",
                Items.EXPERIENCE_BOTTLE, DesignerCategory.UTILITY);
        registerComp(mc("ammo_use"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Ammo Consumption",
                "Modifies arrows/projectiles consumed per shot (e.g. Infinity).",
                Items.ARROW, DesignerCategory.PROJECTILES);
        registerComp(mc("projectile_count"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Projectile Count",
                "Modifies how many projectiles are launched per shot (e.g. Multishot).",
                Items.CROSSBOW, DesignerCategory.PROJECTILES);
        registerComp(mc("projectile_spread"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Projectile Spread",
                "Modifies angular spread between multi-shot projectiles.",
                Items.SPECTRAL_ARROW, DesignerCategory.PROJECTILES);
        registerComp(mc("projectile_piercing"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Projectile Piercing",
                "Modifies how many entities a fired projectile can pierce through.",
                Items.TIPPED_ARROW, DesignerCategory.PROJECTILES);
        registerComp(mc("crossbow_charge_time"), EffectComponentKind.SINGLE_VALUE, "Crossbow Charge Time",
                "Modifies crossbow reload duration in seconds (e.g. Quick Charge).",
                Items.CROSSBOW, DesignerCategory.PROJECTILES);
        registerComp(mc("trident_spin_attack_strength"), EffectComponentKind.SINGLE_VALUE, "Trident Riptide Strength",
                "Modifies velocity impulse of a Riptide trident spin attack.",
                Items.TRIDENT, DesignerCategory.MOVEMENT);
        registerComp(mc("trident_return_acceleration"), EffectComponentKind.SINGLE_VALUE, "Trident Loyalty Speed",
                "Modifies return speed of a Loyalty trident.",
                Items.TRIDENT, DesignerCategory.PROJECTILES);
        registerComp(mc("fishing_luck_bonus"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Fishing Luck",
                "Increases treasure fishing loot luck (Luck of the Sea).",
                Items.FISHING_ROD, DesignerCategory.WORLD_AND_LOOT);
        registerComp(mc("fishing_time_reduction"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Fishing Time Reduction",
                "Reduces wait time before a fish bites (Lure).",
                Items.COD, DesignerCategory.WORLD_AND_LOOT);
        registerComp(mc("block_experience"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Block Experience",
                "Modifies XP dropped when breaking blocks.",
                Items.EXPERIENCE_BOTTLE, DesignerCategory.WORLD_AND_LOOT);
        registerComp(mc("mob_experience"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Mob Experience",
                "Modifies XP dropped when killing mobs.",
                Items.EXPERIENCE_BOTTLE, DesignerCategory.WORLD_AND_LOOT);
        registerComp(mc("equipment_drops"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Equipment Drop Chance",
                "Modifies chance for killed mobs to drop equipped gear (Looting).",
                Items.GOLD_INGOT, DesignerCategory.WORLD_AND_LOOT);
        registerComp(mc("post_attack"), EffectComponentKind.POST_ATTACK_LIST, "Post-Attack Trigger",
                "Runs entity effects after an attack lands (e.g. Fire Aspect, Thorns, Wind Burst).",
                Items.DIAMOND_SWORD, DesignerCategory.COMBAT);
        registerComp(mc("location_changed"), EffectComponentKind.CONDITIONAL_LOCATION_LIST, "Location Changed Trigger",
                "Runs location-based effects whenever the wearer moves across block positions (e.g. Soul Speed, Frost Walker).",
                Items.DIAMOND_BOOTS, DesignerCategory.MOVEMENT);
        registerComp(mc("tick"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Tick Trigger",
                "Runs entity effects every server tick while worn/held.",
                Items.CLOCK, DesignerCategory.UTILITY);
        registerComp(mc("hit_block"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Hit Block Trigger",
                "Runs entity effects when a projectile or attack strikes a block.",
                Items.COBBLESTONE, DesignerCategory.WORLD_AND_LOOT);
        registerComp(mc("projectile_spawned"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Projectile Spawned Trigger",
                "Runs entity effects immediately after a projectile is spawned (e.g. Flame).",
                Items.BOW, DesignerCategory.PROJECTILES);
        registerComp(mc("post_piercing_attack"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Post-Piercing Trigger",
                "Runs entity effects after a piercing attack hits.",
                Items.SPECTRAL_ARROW, DesignerCategory.PROJECTILES);
        registerComp(mc("prevent_armor_change"), EffectComponentKind.UNIT_MARKER, "Curse of Binding",
                "Marker component preventing the wearer from unequipping armor in survival mode.",
                Items.IRON_BARS, DesignerCategory.UTILITY);
        registerComp(mc("prevent_equipment_drop"), EffectComponentKind.UNIT_MARKER, "Curse of Vanishing",
                "Marker component causing the enchanted item to vanish upon death instead of dropping.",
                Items.ENDER_PEARL, DesignerCategory.UTILITY);

        // Enchantment Core Trigger & Value Components
        registerComp(ec("post_mine"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Post-Mine Trigger (EC)",
                "Runs entity effects on the player immediately after breaking a block.",
                Items.DIAMOND_PICKAXE, DesignerCategory.WORLD_AND_LOOT);
        registerComp(ec("fatal_damage"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Fatal Damage Trigger (EC)",
                "Runs entity effects right before death/totem checks when taking lethal damage.",
                Items.TOTEM_OF_UNDYING, DesignerCategory.COMBAT);
        registerComp(ec("on_jump"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "On-Jump Trigger (EC)",
                "Runs entity effects whenever the wearer jumps from the ground.",
                Items.RABBIT_FOOT, DesignerCategory.MOVEMENT);
        registerComp(ec("shield_block"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Shield Block Trigger (EC)",
                "Runs entity effects when blocking an incoming hit with a shield.",
                Items.SHIELD, DesignerCategory.COMBAT);
        registerComp(ec("item_use_start"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Item Use Start Trigger (EC)",
                "Runs entity effects when the player starts using/channeling the enchanted item.",
                Items.GOAT_HORN, DesignerCategory.UTILITY);
        registerComp(ec("item_use_tick"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Item Use Tick Trigger (EC)",
                "Runs entity effects each tick while actively using/channeling the enchanted item.",
                Items.SPYGLASS, DesignerCategory.UTILITY);
        registerComp(ec("inventory_tick"), EffectComponentKind.CONDITIONAL_ENTITY_LIST, "Inventory Tick Trigger (EC)",
                "Runs entity effects each tick while present in an active equipment slot.",
                Items.CHEST, DesignerCategory.UTILITY);
        registerComp(ec("powder_snow_walkable"), EffectComponentKind.UNIT_MARKER, "Powder Snow Walkable (EC)",
                "Marker component allowing the wearer to walk across powder snow without sinking.",
                Items.POWDER_SNOW_BUCKET, DesignerCategory.MOVEMENT);

        registerComp(ec("projectile_velocity"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Projectile Velocity (EC)",
                "Modifies initial launch speed of fired projectiles (list of conditional value effects).",
                Items.BOW, DesignerCategory.PROJECTILES);
        registerComp(ec("projectile_drag"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Projectile Drag (EC)",
                "Modifies aerodynamic and fluid drag slowing projectiles in flight.",
                Items.FEATHER, DesignerCategory.PROJECTILES);
        registerComp(ec("entity_drag"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Entity Drag (EC)",
                "Modifies movement drag/friction on living entities across air, ground, and fluids.",
                Items.ICE, DesignerCategory.MOVEMENT);
        registerComp(ec("projectile_accuracy"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Projectile Accuracy (EC)",
                "Modifies projectile divergence/inaccuracy when fired.",
                Items.TARGET, DesignerCategory.PROJECTILES);
        registerComp(ec("gravity_modifier"), EffectComponentKind.CONDITIONAL_VALUE_LIST, "Gravity Modifier (EC)",
                "Scales gravitational acceleration on projectiles and entities.",
                Items.PHANTOM_MEMBRANE, DesignerCategory.MOVEMENT);

        // Enchantment Core Custom Curated Components (with full field editors!)
        DesignerRegistry.registerEffectComponent(ec(BowChargeTimeEffect.KEY), EffectComponentKind.CUSTOM_OBJECT, NodeEditorSpec.builder("Bow Charge Time (EC)")
                .description("Modifies the draw duration (in seconds) required to fully charge a bow.")
                .icon(Items.BOW)
                .category(DesignerCategory.PROJECTILES)
                .defaultJson(() -> obj(BowChargeTimeEffect.AMOUNT, linear(-0.15, -0.15)))
                .summary(el -> "Charge Time: " + LevelBasedValueInspector.summarize(field(el, BowChargeTimeEffect.AMOUNT)) + "s")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Bow Charge Time");
                    form.levelBasedValue(obj, BowChargeTimeEffect.AMOUNT, "Charge Delta (s)",
                            "Delta added to bow draw time in seconds (negative = faster draw).", -0.15);
                })
                .build());

        DesignerRegistry.registerEffectComponent(ec(FluidFogDensityEffect.KEY), EffectComponentKind.CUSTOM_OBJECT, NodeEditorSpec.builder("Fluid Fog Density (EC)")
                .description("Extends or contracts underwater/lava shader fog visibility distances when submerged in matching fluids.")
                .icon(Items.LAVA_BUCKET)
                .category(DesignerCategory.UTILITY)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty(FluidFogDensityEffect.FLUIDS, "#minecraft:lava");
                    o.add(FluidFogDensityEffect.FOG_START, linear(1.0, 1.0));
                    o.add(FluidFogDensityEffect.FOG_END_MULTIPLIER, linear(2.0, 1.0));
                    return o;
                })
                .summary(el -> shortId(str(el, FluidFogDensityEffect.FLUIDS, "fluid"))
                        + " (×" + LevelBasedValueInspector.summarize(field(el, FluidFogDensityEffect.FOG_END_MULTIPLIER)) + ")")
                .editor((ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Fluid Fog Visibility");
                    form.registryPicker(obj, FluidFogDensityEffect.FLUIDS, "Fluids / #Tag",
                            "Fluid ID or #fluid_tag where vision is enhanced.",
                            Registries.FLUID, true, "#minecraft:lava");
                    form.levelBasedValue(obj, FluidFogDensityEffect.FOG_START, "Fog Start",
                            "Near fog distance in blocks.", 1.0);
                    form.levelBasedValue(obj, FluidFogDensityEffect.FOG_END_MULTIPLIER, "Fog End Multiplier",
                            "Multiplier applied to far fog view distance.", 2.0);
                })
                .build());

        // Custom conditional-list EC components (entry editor inspects the inner "effect" object)
        registerCustomConditionalComp(ec(HomingProjectileEffect.KEY), "Projectile Homing (EC)",
                "Steers fired projectiles toward entities inside a forward acquisition cone.",
                Items.ENDER_EYE, DesignerCategory.PROJECTILES,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(HomingProjectileEffect.TRACKING_STRENGTH, linear(0.25, 0.15));
                    e.addProperty(HomingProjectileEffect.PRIORITIZE_HEAD, false);
                    e.add(HomingProjectileEffect.MAX_DISTANCE, linear(32.0, 8.0));
                    e.add(HomingProjectileEffect.FOV, new JsonPrimitive(90.0));
                    e.add(HomingProjectileEffect.TURN_RATE, linear(8.0, 4.0));
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Homing Guidance");
                    form.levelBasedValue(obj, HomingProjectileEffect.TRACKING_STRENGTH, "Tracking Strength",
                            "Strength of homing acceleration toward the locked target.", 0.25);
                    form.levelBasedValue(obj, HomingProjectileEffect.TURN_RATE, "Turn Rate (deg/tick)",
                            "Maximum angular turn speed per tick.", 10.0);
                    form.levelBasedValue(obj, HomingProjectileEffect.FOV, "Acquisition FOV (deg)",
                            "Forward cone angle in degrees for target acquisition.", 90.0);
                    form.levelBasedValue(obj, HomingProjectileEffect.ARMING_DISTANCE, "Arming Distance",
                            "Blocks traveled before homing activates.", 0.0);
                    form.levelBasedValue(obj, HomingProjectileEffect.MIN_DISTANCE, "Min Lock Distance",
                            "Minimum target distance.", 0.1);
                    form.levelBasedValue(obj, HomingProjectileEffect.MAX_DISTANCE, "Max Lock Distance",
                            "Maximum target acquisition radius in blocks.", 64.0);
                    form.boolToggle(obj, HomingProjectileEffect.PRIORITIZE_HEAD, "Prioritize Head",
                            "Aim toward the target's eye position instead of torso center.", false);
                });

        registerCustomConditionalComp(ec(MagneticProjectileEffect.KEY), "Projectile Magnetism (EC)",
                "Applies radial magnetic pull curving projectiles toward nearby entities.",
                Items.COMPASS, DesignerCategory.PROJECTILES,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(MagneticProjectileEffect.PULL_STRENGTH, linear(0.2, 0.1));
                    e.add(MagneticProjectileEffect.SEARCH_RADIUS, linear(8.0, 4.0));
                    e.addProperty(MagneticProjectileEffect.PRIORITIZE_HEAD, false);
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Magnetic Attraction");
                    form.levelBasedValue(obj, MagneticProjectileEffect.PULL_STRENGTH, "Pull Strength",
                            "Radial pull acceleration toward nearby entities.", 0.2);
                    form.levelBasedValue(obj, MagneticProjectileEffect.SEARCH_RADIUS, "Search Radius",
                            "Radius in blocks to detect nearby targets.", 16.0);
                    form.levelBasedValue(obj, MagneticProjectileEffect.ARMING_DISTANCE, "Arming Distance",
                            "Travel distance before magnetism engages.", 0.0);
                    form.boolToggle(obj, MagneticProjectileEffect.PRIORITIZE_HEAD, "Prioritize Head",
                            "Pull toward target head position.", false);
                });

        registerCustomConditionalComp(ec(RicochetProjectileEffect.KEY), "Projectile Ricochet (EC)",
                "Allows arrows and projectiles to bounce off solid block faces.",
                Items.SLIME_BALL, DesignerCategory.PROJECTILES,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(RicochetProjectileEffect.MAX_BOUNCES, linear(1.0, 1.0));
                    e.add(RicochetProjectileEffect.VELOCITY_RETENTION, new JsonPrimitive(0.8));
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Ricochet Parameters");
                    form.levelBasedValue(obj, RicochetProjectileEffect.MAX_BOUNCES, "Max Bounces",
                            "Maximum surface reflections before sticking.", 2.0);
                    form.levelBasedValue(obj, RicochetProjectileEffect.VELOCITY_RETENTION, "Velocity Retention",
                            "Fraction of speed preserved after each bounce (0.0 to 1.0).", 0.8);
                });

        registerCustomConditionalComp(ec(ShrapnelProjectileEffect.KEY), "Projectile Shrapnel (EC)",
                "Splits projectiles into secondary sub-munition fragments upon impact.",
                Items.FIREWORK_STAR, DesignerCategory.PROJECTILES,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(ShrapnelProjectileEffect.GENERATIONS, new JsonPrimitive(1.0));
                    e.add(ShrapnelProjectileEffect.AMOUNT, linear(3.0, 2.0));
                    e.add(ShrapnelProjectileEffect.SPREAD_DEGREES, new JsonPrimitive(15.0));
                    e.add(ShrapnelProjectileEffect.VELOCITY_RETENTION, new JsonPrimitive(0.5));
                    e.add(ShrapnelProjectileEffect.DAMAGE_RETENTION, new JsonPrimitive(0.5));
                    e.addProperty(ShrapnelProjectileEffect.TRIGGER_ON_BLOCK, true);
                    e.addProperty(ShrapnelProjectileEffect.TRIGGER_ON_ENTITY, true);
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Shrapnel Fracture");
                    form.levelBasedValue(obj, ShrapnelProjectileEffect.GENERATIONS, "Generations",
                            "How many recursive split waves can occur.", 1.0);
                    form.levelBasedValue(obj, ShrapnelProjectileEffect.AMOUNT, "Fragment Count",
                            "Number of sub-projectiles spawned on impact.", 3.0);
                    form.levelBasedValue(obj, ShrapnelProjectileEffect.SPREAD_DEGREES, "Spread (deg)",
                            "Cone spread angle of shrapnel fragments.", 15.0);
                    form.levelBasedValue(obj, ShrapnelProjectileEffect.VELOCITY_RETENTION, "Velocity Retention",
                            "Speed fraction inherited by fragments.", 0.5);
                    form.levelBasedValue(obj, ShrapnelProjectileEffect.DAMAGE_RETENTION, "Damage Retention",
                            "Damage fraction inherited by fragments.", 0.5);
                    form.boolToggle(obj, ShrapnelProjectileEffect.TRIGGER_ON_BLOCK, "Trigger on Block Hit",
                            "Fracture when hitting a solid block.", true);
                    form.boolToggle(obj, ShrapnelProjectileEffect.TRIGGER_ON_ENTITY, "Trigger on Entity Hit",
                            "Fracture when striking an entity.", true);
                });

        registerCustomConditionalComp(ec(AutoSmeltEffect.KEY), "Auto-Smelt (EC)",
                "Automatically smelts mined block drops using furnace recipes and optionally drops smelting XP.",
                Items.BLAST_FURNACE, DesignerCategory.WORLD_AND_LOOT,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(AutoSmeltEffect.ADDITIONAL_TOOL_USAGE, new JsonPrimitive(0.0));
                    e.addProperty(AutoSmeltEffect.DROP_XP, true);
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Auto-Smelt Behavior");
                    form.levelBasedValue(obj, AutoSmeltEffect.ADDITIONAL_TOOL_USAGE, "Extra Tool Durability Cost",
                            "Additional durability consumed per smelted block.", 0.0);
                    form.boolToggle(obj, AutoSmeltEffect.DROP_XP, "Drop Smelting XP",
                            "Accumulates and drops furnace recipe experience orbs.", true);
                });

        registerCustomConditionalComp(ec(ExperienceYieldEffect.KEY), "Experience Yield Multiplier (EC)",
                "Multiplies XP orb yields from mining blocks and defeating mobs.",
                Items.EXPERIENCE_BOTTLE, DesignerCategory.WORLD_AND_LOOT,
                () -> obj(ExperienceYieldEffect.MULTIPLIER, linear(1.25, 0.25)),
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Experience Multiplier");
                    form.levelBasedValue(obj, ExperienceYieldEffect.MULTIPLIER, "XP Multiplier",
                            "Multiplier applied to dropped experience.", 1.5);
                });

        registerCustomConditionalComp(ec(FluidWalkerEffect.KEY), "Fluid Walker (EC)",
                "Allows entities to walk across matching fluid surfaces as if solid.",
                Items.WATER_BUCKET, DesignerCategory.MOVEMENT,
                () -> {
                    JsonObject e = new JsonObject();
                    e.addProperty(FluidWalkerEffect.ALLOWED_FLUIDS, "#minecraft:water");
                    e.add(FluidWalkerEffect.SPEED_RETENTION, new JsonPrimitive(1.0));
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Fluid Surface Walking");
                    form.registryPicker(obj, FluidWalkerEffect.ALLOWED_FLUIDS, "Allowed Fluids / #Tag",
                            "Fluid ID or #fluid_tag that becomes walkable.",
                            Registries.FLUID, true, "#minecraft:water");
                    form.levelBasedValue(obj, FluidWalkerEffect.SPEED_RETENTION, "Speed Retention",
                            "Horizontal speed multiplier while walking on fluid.", 1.0);
                });

        registerCustomConditionalComp(ec(BuoyancyEffect.KEY), "Buoyancy (EC)",
                "Prevents passive sinking in fluids and boosts submerged block-breaking speed.",
                Items.HEART_OF_THE_SEA, DesignerCategory.MOVEMENT,
                () -> obj(BuoyancyEffect.BREAK_SPEED_MULTIPLIER, linear(2.0, 1.0)),
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Buoyancy & Aquatic Mining");
                    form.levelBasedValue(obj, BuoyancyEffect.BREAK_SPEED_MULTIPLIER, "Submerged Mining Multiplier",
                            "Scales block-breaking speed while underwater.", 2.0);
                });

        registerCustomConditionalComp(ec(BonusLootEffect.KEY), "Bonus Loot (EC)",
                "Rolls additional reward items and optional XP when breaking matching blocks.",
                Items.EMERALD, DesignerCategory.WORLD_AND_LOOT,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(BonusLootEffect.CHANCE, linear(0.1, 0.1));
                    e.addProperty(BonusLootEffect.TARGET_BLOCKS, "#minecraft:base_stone_overworld");
                    e.addProperty(BonusLootEffect.REWARD_ITEMS, "minecraft:iron_nugget");
                    e.addProperty(BonusLootEffect.REWARD_EXPERIENCE, false);
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Bonus Mining Loot");
                    form.levelBasedValue(obj, BonusLootEffect.CHANCE, "Drop Chance (0..1)",
                            "Probability per broken matching block.", 0.1);
                    form.registryPicker(obj, BonusLootEffect.TARGET_BLOCKS, "Target Blocks / #Tag",
                            "Block ID or #block_tag that can trigger bonus drops.",
                            Registries.BLOCK, true, "#minecraft:base_stone_overworld");
                    form.registryPicker(obj, BonusLootEffect.REWARD_ITEMS, "Reward Items / #Tag",
                            "Item ID or #item_tag awarded on trigger.",
                            Registries.ITEM, true, "minecraft:iron_nugget");
                    form.boolToggle(obj, BonusLootEffect.REWARD_EXPERIENCE, "Reward Experience",
                            "Also drop bonus experience orbs on proc.", false);
                });

        registerCustomConditionalComp(ec(MultiJumpEffect.KEY), "Multi-Jump (EC)",
                "Grants extra mid-air jumps before touching the ground.",
                Items.FEATHER, DesignerCategory.MOVEMENT,
                () -> {
                    JsonObject e = new JsonObject();
                    JsonObject j = new JsonObject();
                    j.addProperty("type", "minecraft:add");
                    j.add("value", linear(1.0, 1.0));
                    e.add(MultiJumpEffect.JUMPS, j);
                    e.addProperty(MultiJumpEffect.ALLOW_ELYTRA, false);
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Multi-Jump");
                    form.boolToggle(obj, MultiJumpEffect.ALLOW_ELYTRA, "Allow With Elytra",
                            "Allow mid-air jumps while wearing/activating an Elytra.", false);
                    form.infoBox("Edit the 'jumps' value effect via the [JSON] header toggle or below.",
                            ValidationSeverity.INFO);
                });

        registerCustomConditionalComp(ec(DamageHealingEffect.KEY), "Lifesteal / Damage Healing (EC)",
                "Restores health or absorption to the attacker proportional to combat damage dealt.",
                Items.GLISTERING_MELON_SLICE, DesignerCategory.COMBAT,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(DamageHealingEffect.MULTIPLIER, linear(0.1, 0.05));
                    e.addProperty(DamageHealingEffect.HEALING_TYPE, "healing");
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("On-Damage Healing");
                    form.enumDropdown(obj, DamageHealingEffect.HEALING_TYPE, "Healing Type",
                            "Restore health ('healing') or grant absorption ('absorption').",
                            HEALING_TYPES, "healing");
                    form.levelBasedValue(obj, DamageHealingEffect.MULTIPLIER, "Damage Ratio",
                            "Fraction of dealt damage converted to healing (e.g. 0.2 = 20%).", 0.15);
                    form.levelBasedValue(obj, DamageHealingEffect.MAX_ABSORPTION, "Max Absorption (Optional)",
                            "Cap on absorption hearts when using 'absorption' mode.", 4.0);
                });

        registerCustomConditionalComp(ec(ClimbingEffect.KEY), "Wall Climbing (EC)",
                "Allows entities to climb vertical block faces like spiders.",
                Items.LADDER, DesignerCategory.MOVEMENT,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(ClimbingEffect.SPEED, linear(0.2, 0.05));
                    e.addProperty(ClimbingEffect.HOLD_ON_CROUCH, true);
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Wall Climbing");
                    form.levelBasedValue(obj, ClimbingEffect.SPEED, "Climb Speed",
                            "Vertical climb speed multiplier.", 0.2);
                    form.boolToggle(obj, ClimbingEffect.HOLD_ON_CROUCH, "Hold on Crouch",
                            "Cling in place on walls while sneaking.", true);
                    form.registryPicker(obj, ClimbingEffect.ALLOWED_BLOCKS, "Allowed Blocks (Optional)",
                            "Optional block ID or #block_tag restricting climbable surfaces.",
                            Registries.BLOCK, true, "");
                });

        registerCustomConditionalComp(ec(TransparencyEffect.KEY), "Transparency & Stealth (EC)",
                "Controls visual alpha opacity of rendered armor/equipment and reduces mob detection range.",
                Items.GLASS, DesignerCategory.UTILITY,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(TransparencyEffect.ALPHA_MULTIPLIER, new JsonPrimitive(0.0));
                    e.add(TransparencyEffect.DETECTION_MITIGATION, linear(0.25, 0.25));
                    return e;
                },
                (ctx, form) -> {
                    JsonObject obj = ctx.asObject();
                    form.section("Opacity & Mob Detection");
                    form.levelBasedValue(obj, TransparencyEffect.ALPHA_MULTIPLIER, "Alpha Opacity (0..1)",
                            "0.0 = completely invisible armor, 1.0 = fully opaque.", 0.0);
                    form.levelBasedValue(obj, TransparencyEffect.DETECTION_MITIGATION, "Detection Mitigation",
                            "Fraction of armor mob-detection penalty negated.", 0.5);
                });

        registerCustomConditionalComp(ec(StreakEffect.MINING_STREAK_KEY), "Mining Streak (EC)",
                "Grants escalating mining speed bonuses when breaking consecutive identical blocks.",
                Items.GOLDEN_PICKAXE, DesignerCategory.WORLD_AND_LOOT,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(StreakEffect.MAX_STREAK, linear(5.0, 3.0));
                    e.add(StreakEffect.INCREMENT, linear(0.08, 0.04));
                    e.addProperty(StreakEffect.TIMEOUT_TICKS, 100);
                    return e;
                },
                (ctx, form) -> buildStreakFields(ctx, form, "Mining Streak"));

        registerCustomConditionalComp(ec(StreakEffect.DAMAGE_STREAK_KEY), "Damage Streak (EC)",
                "Grants escalating attack damage bonuses when striking consecutive identical entity types.",
                Items.GOLDEN_SWORD, DesignerCategory.COMBAT,
                () -> {
                    JsonObject e = new JsonObject();
                    e.add(StreakEffect.MAX_STREAK, linear(5.0, 2.0));
                    e.add(StreakEffect.INCREMENT, linear(0.1, 0.05));
                    e.addProperty(StreakEffect.TIMEOUT_TICKS, 100);
                    return e;
                },
                (ctx, form) -> buildStreakFields(ctx, form, "Damage Streak"));
    }

    private static void buildStreakFields(EditorContext ctx, InspectorFormBuilder form, String sectionTitle) {
        JsonObject obj = ctx.asObject();
        form.section(sectionTitle);
        form.levelBasedValue(obj, StreakEffect.MAX_STREAK, "Max Streak Stacks",
                "Maximum consecutive stacks that can accumulate.", 5.0);
        form.levelBasedValue(obj, StreakEffect.INCREMENT, "Bonus Per Stack",
                "Additive multiplier gained per stack.", 0.1);
        form.boundedInt(obj, StreakEffect.TIMEOUT_TICKS, "Timeout (Ticks)",
                "Ticks of inactivity before the streak resets (20 ticks = 1 second).",
                20, 400, 1, 24000, 100);
    }

    private static void registerComp(Identifier id, EffectComponentKind kind, String name, String desc, Item iconItem, DesignerCategory cat) {
        DesignerRegistry.registerEffectComponent(id, kind, NodeEditorSpec.builder(name)
                .description(desc)
                .icon(iconItem)
                .category(cat)
                .build());
    }

    private static void registerCustomConditionalComp(
            Identifier id,
            String name,
            String desc,
            Item iconItem,
            DesignerCategory cat,
            java.util.function.Supplier<JsonObject> innerDefaultFactory,
            java.util.function.BiConsumer<EditorContext, InspectorFormBuilder> innerEditor
    ) {
        DesignerRegistry.registerEffectComponent(id, EffectComponentKind.CUSTOM_CONDITIONAL_LIST, NodeEditorSpec.builder(name)
                .description(desc)
                .icon(iconItem)
                .category(cat)
                .defaultJson(() -> {
                    JsonArray arr = new JsonArray();
                    JsonObject cond = new JsonObject();
                    cond.add("effect", innerDefaultFactory.get());
                    arr.add(cond);
                    return arr;
                })
                .editor(innerEditor)
                .build());
    }

    // -------------------------------------------------------------------------
    // Generic Auto-Inferred Fallback Inspector (for third-party modded types)
    // -------------------------------------------------------------------------

    /**
     * Automatically builds editable fields for any unregistered modded JSON object by inspecting
     * its keys (booleans, numbers, strings, nested LBV objects, and {@code requirements}).
     */
    public static void populateAutoFallbackInspector(EditorContext ctx, InspectorFormBuilder form, JsonObject obj) {
        form.infoBox(
                "Auto-inferred editor for an unregistered or modded schema. All fields are editable below, or use [JSON] for full control.",
                ValidationSeverity.INFO
        );
        if (obj == null || obj.isEmpty()) return;

        form.section("Detected Properties");
        List<String> keys = new ArrayList<>(obj.keySet());
        for (String key : keys) {
            if ("type".equals(key)) continue;
            if ("requirements".equals(key)) {
                form.requirements(obj, "requirements", "Requirements",
                        "LootItemCondition gating this effect.");
                continue;
            }
            JsonElement val = obj.get(key);
            String label = DesignStorage.toPascalCase(key);
            String tip = "JSON field \"" + key + "\"";

            if (val.isJsonPrimitive()) {
                JsonPrimitive p = val.getAsJsonPrimitive();
                if (p.isBoolean()) {
                    form.boolToggle(obj, key, label, tip, p.getAsBoolean());
                } else if (p.isNumber()) {
                    form.numberField(obj, key, label, tip, -1_000_000.0, 1_000_000.0, p.getAsDouble());
                } else {
                    form.textField(obj, key, label, tip, key, 256, p.getAsString());
                }
            } else if (val.isJsonObject() && looksLikeLbv(val.getAsJsonObject())) {
                form.levelBasedValue(obj, key, label, tip, 1.0);
            } else {
                form.actionButton(label, "Edit Nested JSON...", tip, () -> {
                    String pretty = DesignStorage.GSON.toJson(obj.get(key));
                    ctx.openJsonModal(
                            "Edit " + key,
                            pretty,
                            raw -> EnchantmentDraftState.tryParseJsonElement(raw) == null ? "Invalid JSON syntax." : null,
                            applied -> {
                                JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(applied);
                                if (parsed != null) {
                                    obj.add(key, parsed);
                                    ctx.commit("Edit " + key);
                                }
                            }
                    );
                });
            }
        }
    }

    private static boolean looksLikeLbv(JsonObject obj) {
        if (!obj.has("type") || !obj.get("type").isJsonPrimitive()) return false;
        String raw = obj.get("type").getAsString().trim();
        Identifier parsed = Identifier.tryParse(raw.contains(":") ? raw : "minecraft:" + raw);
        if (parsed != null && DesignerRegistry.getLevelBasedValue(parsed).isPresent()) {
            return true;
        }
        String t = raw.toLowerCase(Locale.ROOT);
        return t.contains("linear") || t.contains("constant") || t.contains("levels_squared")
                || t.contains("clamped") || t.contains("fraction") || t.contains("lookup")
                || t.contains("pointer") || t.contains("polynomial") || t.contains("diminishing_returns")
                || t.contains("negate") || t.contains("probabilistic") || t.contains("configurable_");
    }

    // -------------------------------------------------------------------------
    // Spell Field Shapes, Distance Scaling Functions & Effects (Phase D)
    // -------------------------------------------------------------------------

    private static final List<String> FIELD_AXES = List.of(
            "radial", "vertical", "longitudinal", "lateral", "azimuthal", "nutational", "torsional"
    );
    private static final List<String> ROTATION_DIRECTIONS = List.of("clockwise", "counter_clockwise", "any");
    private static final List<String> SOUND_SOURCES = List.of(
            "players", "master", "music", "records", "weather", "blocks", "hostile", "neutral", "ambient", "voice"
    );
    private static final List<String> EVALUATOR_MODES = List.of("probabilistic", "threshold");

    private static void registerSpellFieldShapes() {
        DesignerRegistry.registerSpellFieldShape(ec("cube"), NodeEditorSpec.builder("Cube")
                .description("Uniform cubic bounding box extending equally along X, Y, and Z from the volume center.")
                .icon(Items.GLASS)
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("cube"));
                    o.addProperty("radius", 4.0);
                    return o;
                })
                .summary(el -> "r = " + LevelBasedValueInspector.summarize(field(el, "radius")))
                .editor((ctx, form) -> {
                    JsonObject o = ctx.asObject();
                    form.levelBasedValue(o, "radius", "Radius",
                            "Half-extent of the cube in blocks along X, Y, and Z.", 4.0);
                })
                .build());

        DesignerRegistry.registerSpellFieldShape(ec("cuboid"), NodeEditorSpec.builder("Cuboid")
                .description("Axis-aligned rectangular prism with independent X, Y, and Z half-extents.")
                .icon(mcItem("light_blue_stained_glass"))
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("cuboid"));
                    o.addProperty("x_radius", 4.0);
                    o.addProperty("y_radius", 3.0);
                    o.addProperty("z_radius", 4.0);
                    return o;
                })
                .summary(el -> LevelBasedValueInspector.summarize(field(el, "x_radius"))
                        + " × " + LevelBasedValueInspector.summarize(field(el, "y_radius"))
                        + " × " + LevelBasedValueInspector.summarize(field(el, "z_radius")))
                .editor((ctx, form) -> {
                    JsonObject o = ctx.asObject();
                    form.levelBasedValue(o, "x_radius", "X Radius",
                            "Half-extent along global X (East/West) in blocks.", 4.0);
                    form.levelBasedValue(o, "y_radius", "Y Radius",
                            "Half-extent along global Y (Up/Down) in blocks.", 3.0);
                    form.levelBasedValue(o, "z_radius", "Z Radius",
                            "Half-extent along global Z (North/South) in blocks.", 4.0);
                })
                .build());

        DesignerRegistry.registerSpellFieldShape(ec("deep_cuboid"), NodeEditorSpec.builder("Deep Cuboid (Look-Aligned)")
                .description("Aligns depth_radius with the nearest cardinal axis of the caster's 3D look vector (ideal for tunnel mining).")
                .icon(mcItem("cyan_stained_glass"))
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("deep_cuboid"));
                    o.addProperty("height_width_radius", 2.0);
                    o.addProperty("depth_radius", 6.0);
                    return o;
                })
                .summary(el -> "hw=" + LevelBasedValueInspector.summarize(field(el, "height_width_radius"))
                        + ", d=" + LevelBasedValueInspector.summarize(field(el, "depth_radius")))
                .editor((ctx, form) -> {
                    JsonObject o = ctx.asObject();
                    form.levelBasedValue(o, "height_width_radius", "Height/Width Radius",
                            "Half-extent perpendicular to the caster's look axis.", 2.0);
                    form.levelBasedValue(o, "depth_radius", "Depth Radius",
                            "Half-extent along the caster's cardinal look axis.", 6.0);
                })
                .build());

        DesignerRegistry.registerSpellFieldShape(ec("wide_cuboid"), NodeEditorSpec.builder("Wide Cuboid (Horizontal)")
                .description("Applies width_radius perpendicular to the caster's horizontal facing direction (ideal for wide cleaves or walls).")
                .icon(mcItem("blue_stained_glass"))
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("wide_cuboid"));
                    o.addProperty("height_depth_radius", 3.0);
                    o.addProperty("width_radius", 6.0);
                    return o;
                })
                .summary(el -> "hd=" + LevelBasedValueInspector.summarize(field(el, "height_depth_radius"))
                        + ", w=" + LevelBasedValueInspector.summarize(field(el, "width_radius")))
                .editor((ctx, form) -> {
                    JsonObject o = ctx.asObject();
                    form.levelBasedValue(o, "height_depth_radius", "Height/Depth Radius",
                            "Half-extent along vertical Y and forward depth.", 3.0);
                    form.levelBasedValue(o, "width_radius", "Width Radius",
                            "Half-extent laterally perpendicular to facing.", 6.0);
                })
                .build());
    }

    private static void registerDistanceScalingFunctions() {
        DesignerRegistry.registerScalingFunction(ec("constant"), NodeEditorSpec.builder("Constant")
                .description("Returns a uniform multiplier regardless of distance within the topology range.")
                .icon(Items.IRON_INGOT)
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("constant"));
                    o.addProperty("value", 1.0);
                    return o;
                })
                .summary(el -> "Constant " + str(el, "value", "1.0"))
                .editor((ctx, form) -> form.numberField(ctx.asObject(), "value",
                        "Multiplier", "Uniform output multiplier.", 0.0, 10.0, 1.0))
                .build());

        DesignerRegistry.registerScalingFunction(ec("linear"), NodeEditorSpec.builder("Linear Falloff")
                .description("Decreases linearly from 1.0 at the center to 0.0 at the outer range edge.")
                .icon(Items.REDSTONE)
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("linear"));
                    return o;
                })
                .summary(el -> "Linear (1 -> 0)")
                .editor((ctx, form) -> form.infoBox(
                        "Linear falloff scales smoothly as 1 - (distance / range) with no extra parameters.",
                        ValidationSeverity.INFO))
                .build());

        DesignerRegistry.registerScalingFunction(ec("polynomial"), NodeEditorSpec.builder("Polynomial")
                .description("Power-curve falloff: (1 - d/r)^degree. Higher degrees concentrate intensity near the core.")
                .icon(Items.AMETHYST_SHARD)
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("polynomial"));
                    o.addProperty("degree", 2.0);
                    return o;
                })
                .summary(el -> "Poly deg=" + str(el, "degree", "2.0"))
                .editor((ctx, form) -> form.numberField(ctx.asObject(), "degree",
                        "Degree", "Exponent controlling falloff sharpness (> 0).", 0.1, 16.0, 2.0))
                .build());

        DesignerRegistry.registerScalingFunction(ec("exponential"), NodeEditorSpec.builder("Exponential")
                .description("Exponential decay curve controlled by decay_rate.")
                .icon(Items.BLAZE_POWDER)
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("exponential"));
                    o.addProperty("decay_rate", 1.5);
                    return o;
                })
                .summary(el -> "Exp rate=" + str(el, "decay_rate", "1.5"))
                .editor((ctx, form) -> form.numberField(ctx.asObject(), "decay_rate",
                        "Decay Rate", "Exponential decay rate (> 0).", 0.05, 20.0, 1.5))
                .build());

        DesignerRegistry.registerScalingFunction(ec("logarithmic"), NodeEditorSpec.builder("Logarithmic")
                .description("Logarithmic falloff maintaining stronger intensity near the outer edge.")
                .icon(Items.EMERALD)
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("logarithmic"));
                    o.addProperty("steepness", 2.0);
                    return o;
                })
                .summary(el -> "Log k=" + str(el, "steepness", "2.0"))
                .editor((ctx, form) -> form.numberField(ctx.asObject(), "steepness",
                        "Steepness", "Logarithmic curve steepness (> 0).", 0.1, 20.0, 2.0))
                .build());

        DesignerRegistry.registerScalingFunction(ec("sigmoid"), NodeEditorSpec.builder("Sigmoid (S-Curve)")
                .description("Smooth S-curve plateau with configurable steepness and midpoint inflection ratio.")
                .icon(Items.ENDER_PEARL)
                .category(DesignerCategory.SPELL_FIELD)
                .defaultJson(() -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("type", ecStr("sigmoid"));
                    o.addProperty("steepness", 6.0);
                    o.addProperty("midpoint_ratio", 0.5);
                    return o;
                })
                .summary(el -> "Sigmoid k=" + str(el, "steepness", "6.0") + ", mid=" + str(el, "midpoint_ratio", "0.5"))
                .editor((ctx, form) -> {
                    JsonObject o = ctx.asObject();
                    form.numberField(o, "steepness", "Steepness",
                            "Slope steepness at the inflection point.", 0.1, 30.0, 6.0);
                    form.numberField(o, "midpoint_ratio", "Midpoint Ratio",
                            "Normalized distance (0.0..1.0) where multiplier crosses 0.5.", 0.0, 1.0, 0.5);
                })
                .build());
    }

    private static void registerSpellFieldEffects() {
        // --- Entity Effects ---
        DesignerRegistry.registerSpellFieldEffect(ec("damage_entity"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Damage Entity")
                        .description("Deals damage of the selected damage type scaled by each entity's local topology multiplier.")
                        .icon(Items.DIAMOND_SWORD)
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("damage_entity");
                            o.addProperty("damage_type", "minecraft:magic");
                            o.addProperty("amount", 4.0);
                            return o;
                        })
                        .summary(el -> shortId(str(el, "damage_type", "magic")) + ": " + LevelBasedValueInspector.summarize(field(el, "amount")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.registryPicker(o, "damage_type", "Damage Type",
                                    "Damage type registry ID.", Registries.DAMAGE_TYPE, false, "minecraft:magic");
                            form.levelBasedValue(o, "amount", "Peak Damage",
                                    "Maximum damage dealt at topology multiplier 1.0.", 4.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("heal"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Heal Entity")
                        .description("Restores health to entities inside the volume, scaled by local field intensity.")
                        .icon(Items.GLISTERING_MELON_SLICE)
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("heal");
                            o.addProperty("amount", 2.0);
                            return o;
                        })
                        .summary(el -> "Heal " + LevelBasedValueInspector.summarize(field(el, "amount")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "amount", "Heal Amount",
                                    "Half-hearts restored at multiplier 1.0.", 2.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("impulse"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Impulse (Directional)")
                        .description("Applies a kinetic velocity push or pull along the selected FieldAxis. Positive pushes; negative pulls.")
                        .icon(Items.WIND_CHARGE)
                        .category(DesignerCategory.MOVEMENT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("impulse");
                            o.addProperty("direction", "radial");
                            o.addProperty("strength", 0.8);
                            return o;
                        })
                        .summary(el -> str(el, "direction", "radial") + " (" + LevelBasedValueInspector.summarize(field(el, "strength")) + ")")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.enumDropdown(o, "direction", "Direction Axis",
                                    "Vector field geometry along which velocity is applied.", FIELD_AXES, "radial");
                            form.levelBasedValue(o, "strength", "Strength",
                                    "Peak impulse magnitude (negative values pull inward).", 0.8);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("orbit"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Orbit (Vortex)")
                        .description("Guides entities into a circular or spherical orbit around the spell field epicenter.")
                        .icon(Items.ENDER_PEARL)
                        .category(DesignerCategory.MOVEMENT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("orbit");
                            o.addProperty("axis", "vertical");
                            o.addProperty("rotation_direction", "clockwise");
                            o.addProperty("attraction_strength", 1.0);
                            o.addProperty("orbital_radius", 3.5);
                            o.addProperty("orbit_velocity", 0.6);
                            o.addProperty("drag_multiplier", 0.9);
                            return o;
                        })
                        .summary(el -> "r=" + LevelBasedValueInspector.summarize(field(el, "orbital_radius")) + " • " + str(el, "axis", "vertical"))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.enumDropdown(o, "axis", "Orbital Axis",
                                    "Axis normal to the orbital plane.", FIELD_AXES, "vertical");
                            form.enumDropdown(o, "rotation_direction", "Rotation Direction",
                                    "Clockwise, counter-clockwise, or entity-ID parity.", ROTATION_DIRECTIONS, "clockwise");
                            form.levelBasedValue(o, "orbital_radius", "Orbital Radius",
                                    "Target ring radius in blocks.", 3.5);
                            form.levelBasedValue(o, "attraction_strength", "Attraction Strength",
                                    "Restoring force pulling entities onto the ring.", 1.0);
                            form.levelBasedValue(o, "orbit_velocity", "Orbit Velocity",
                                    "Tangential speed along the orbital path.", 0.6);
                            form.levelBasedValue(o, "drag_multiplier", "Drag Multiplier",
                                    "Velocity damping factor applied each tick.", 0.9);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("apply_potion"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Apply Potion")
                        .description("Applies one or more status effects with level-based duration and amplifier.")
                        .icon(Items.POTION)
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("apply_potion");
                            JsonArray arr = new JsonArray();
                            JsonObject p = new JsonObject();
                            p.addProperty("effect", "minecraft:slowness");
                            p.addProperty("duration_ticks", 100.0);
                            p.addProperty("amplifier", 0.0);
                            arr.add(p);
                            o.add("potion_effects", arr);
                            return o;
                        })
                        .summary(el -> arraySize(el, "potion_effects") + " effect(s)")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            renderPotionPayloadsEditor(ctx, form, o);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("clear_effects"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Clear Effects")
                        .description("Reduces remaining duration on active status effects on targeted entities.")
                        .icon(Items.MILK_BUCKET)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("clear_effects");
                            o.addProperty("duration_reduction", 100.0);
                            return o;
                        })
                        .summary(el -> "-" + LevelBasedValueInspector.summarize(field(el, "duration_reduction")) + "t")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "duration_reduction", "Duration Reduction (Ticks)",
                                    "Ticks shaved off active status effects.", 100.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("ignite"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Ignite Entity")
                        .description("Sets targeted entities on fire for a scaled duration in seconds.")
                        .icon(Items.FLINT_AND_STEEL)
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("ignite");
                            o.addProperty("duration_seconds", 4.0);
                            return o;
                        })
                        .summary(el -> LevelBasedValueInspector.summarize(field(el, "duration_seconds")) + "s fire")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "duration_seconds", "Duration (Seconds)",
                                    "Burn duration in seconds at multiplier 1.0.", 4.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("extinguish"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Extinguish Entity")
                        .description("Reduces remaining fire ticks on burning entities inside the field.")
                        .icon(Items.WATER_BUCKET)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("extinguish");
                            o.addProperty("tick_reduction", 80.0);
                            return o;
                        })
                        .summary(el -> "-" + LevelBasedValueInspector.summarize(field(el, "tick_reduction")) + "t fire")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "tick_reduction", "Tick Reduction",
                                    "Fire ticks extinguished at multiplier 1.0.", 80.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("air_supply"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Air Supply")
                        .description("Adds or removes air supply ticks on entities (negative values suffocate).")
                        .icon(Items.HEART_OF_THE_SEA)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("air_supply");
                            o.addProperty("amount", 40.0);
                            return o;
                        })
                        .summary(el -> "Air " + LevelBasedValueInspector.summarize(field(el, "amount")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "amount", "Air Delta",
                                    "Positive restores oxygen; negative drains oxygen.", 40.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("disarm"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Disarm Entity")
                        .description("Has a scaled chance to force entities to drop equipment from chosen slots.")
                        .icon(Items.IRON_SWORD)
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("disarm");
                            o.addProperty("drop_chance", 0.25);
                            JsonArray slots = new JsonArray();
                            slots.add("mainhand");
                            o.add("slots", slots);
                            return o;
                        })
                        .summary(el -> "Chance " + LevelBasedValueInspector.summarize(field(el, "drop_chance")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "drop_chance", "Drop Chance",
                                    "Probability (0.0..1.0) of disarming at multiplier 1.0.", 0.25);
                            form.stringList(o, "slots", "Target Slots",
                                    "Equipment slots eligible to be dropped.", "mainhand",
                                    () -> EQUIPMENT_SLOTS.stream()
                                            .map(s -> johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion.entry(s, s, "Equipment slot", "Slots", null, 0))
                                            .toList());
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("absolute_stasis"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Absolute Stasis")
                        .description("Freezes entity velocity and neutralizes gravity while inside the spell field.")
                        .icon(Items.PACKED_ICE)
                        .category(DesignerCategory.MOVEMENT)
                        .defaultJson(() -> typedSf("absolute_stasis"))
                        .summary(el -> "Freeze velocity & gravity")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.infoBox("Zeroes motion and suspends gravity for matching entities.", ValidationSeverity.INFO);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("random_teleport"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Random Teleport")
                        .description("Randomly teleports entities within a safe radius (like Chorus Fruit).")
                        .icon(Items.CHORUS_FRUIT)
                        .category(DesignerCategory.MOVEMENT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("random_teleport");
                            o.addProperty("range", 8.0);
                            return o;
                        })
                        .summary(el -> "Range " + LevelBasedValueInspector.summarize(field(el, "range")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "range", "Teleport Range",
                                    "Maximum horizontal/vertical blink range in blocks.", 8.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("reset_lifetime"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Reset Lifetime")
                        .description("Resets despawn/age counters on dropped items and lingering projectiles.")
                        .icon(Items.CLOCK)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> typedSf("reset_lifetime"))
                        .summary(el -> "Reset item/projectile age")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.infoBox("Prevents items and projectiles in the field from despawning.", ValidationSeverity.INFO);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("summon_entity"), EnumSet.of(SpellFieldTarget.ENTITY, SpellFieldTarget.VOLUME),
                NodeEditorSpec.builder("Summon Entity")
                        .description("Spawns entities at targeted entities or distributed across the spell field volume.")
                        .icon(Items.GHAST_TEAR)
                        .category(DesignerCategory.WORLD_AND_LOOT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("summon_entity");
                            o.addProperty("entity_type", "minecraft:vex");
                            o.addProperty("count", 1.0);
                            return o;
                        })
                        .summary(el -> shortId(str(el, "entity_type", "vex")) + " ×" + LevelBasedValueInspector.summarize(field(el, "count")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.registryPicker(o, "entity_type", "Entity Type",
                                    "Entity type to summon.", Registries.ENTITY_TYPE, false, "minecraft:vex");
                            form.levelBasedValue(o, "count", "Count",
                                    "Number of entities spawned per trigger.", 1.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "distribution", "Probability Distribution");
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("summon_lingering_potion"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Summon Lingering Potion")
                        .description("Spawns a lingering Area Effect Cloud at each affected entity.")
                        .icon(Items.LINGERING_POTION)
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("summon_lingering_potion");
                            JsonArray arr = new JsonArray();
                            JsonObject p = new JsonObject();
                            p.addProperty("effect", "minecraft:poison");
                            p.addProperty("duration_ticks", 80.0);
                            p.addProperty("amplifier", 0.0);
                            arr.add(p);
                            o.add("potion_effects", arr);
                            o.addProperty("cloud_radius", 2.5);
                            return o;
                        })
                        .summary(el -> "Cloud r=" + LevelBasedValueInspector.summarize(field(el, "cloud_radius")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "cloud_radius", "Cloud Radius",
                                    "Radius of the spawned Area Effect Cloud in blocks.", 2.5);
                            renderPotionPayloadsEditor(ctx, form, o);
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("burst_entity"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Burst Entity Particles")
                        .description("Emits a particle burst centered on every affected entity.")
                        .icon(Items.FIREWORK_STAR)
                        .category(DesignerCategory.SPELL_FIELD)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("burst_entity");
                            JsonObject particle = new JsonObject();
                            particle.addProperty("type", "minecraft:crit");
                            o.add("particle", particle);
                            o.addProperty("count", 8.0);
                            o.addProperty("speed", 0.15);
                            return o;
                        })
                        .summary(el -> shortId(nestedStr(el, "particle", "type", "crit")) + " ×" + LevelBasedValueInspector.summarize(field(el, "count")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            renderParticleObjectEditor(ctx, form, o, "minecraft:crit");
                            form.levelBasedValue(o, "count", "Particle Count",
                                    "Number of particles spawned per entity.", 8.0);
                            form.levelBasedValue(o, "speed", "Particle Speed",
                                    "Initial velocity spread of particles.", 0.15);
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("play_sound_entity"), EnumSet.of(SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Play Sound (Entity)")
                        .description("Plays a sound event at each affected entity, scaling volume by topology intensity.")
                        .icon(Items.NOTE_BLOCK)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("play_sound_entity");
                            o.addProperty("sound", "minecraft:entity.experience_orb.pickup");
                            return o;
                        })
                        .summary(el -> shortId(str(el, "sound", "sound")))
                        .editor((ctx, form) -> renderSoundEffectEditor(ctx, form, "minecraft:entity.experience_orb.pickup"))
                        .build());

        // --- Block Effects ---
        DesignerRegistry.registerSpellFieldEffect(ec("break_block"), EnumSet.of(SpellFieldTarget.BLOCK),
                NodeEditorSpec.builder("Break Block")
                        .description("Breaks matching blocks within the volume (respecting Enchantment Core's block blacklist).")
                        .icon(Items.NETHERITE_PICKAXE)
                        .category(DesignerCategory.WORLD_AND_LOOT)
                        .defaultJson(() -> typedSf("break_block"))
                        .summary(el -> "Break blocks")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.boolToggle(o, "drop_blocks", "Drop Loot",
                                    "Whether broken blocks drop items.", true);
                            addOptionalJsonFieldEditor(ctx, form, o, "target_blocks", "Target Blocks / Tag");
                            addOptionalJsonFieldEditor(ctx, form, o, "evaluator", "Topology Evaluator");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("ignite_block"), EnumSet.of(SpellFieldTarget.BLOCK),
                NodeEditorSpec.builder("Ignite Block")
                        .description("Places fire above solid or flammable blocks inside the field.")
                        .icon(Items.FIRE_CHARGE)
                        .category(DesignerCategory.WORLD_AND_LOOT)
                        .defaultJson(() -> typedSf("ignite_block"))
                        .summary(el -> "Ignite surfaces")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.infoBox("Ignites air cells immediately above qualifying blocks.", ValidationSeverity.INFO);
                            addOptionalJsonFieldEditor(ctx, form, o, "evaluator", "Topology Evaluator");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("place_block"), EnumSet.of(SpellFieldTarget.BLOCK),
                NodeEditorSpec.builder("Place Block")
                        .description("Permanently places a block into air or replaceable cells in the volume.")
                        .icon(Items.ICE)
                        .category(DesignerCategory.WORLD_AND_LOOT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("place_block");
                            o.addProperty("block", "minecraft:ice");
                            return o;
                        })
                        .summary(el -> shortId(str(el, "block", "ice")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.registryPicker(o, "block", "Block",
                                    "Block ID to place.", Registries.BLOCK, false, "minecraft:ice");
                            addOptionalJsonFieldEditor(ctx, form, o, "evaluator", "Topology Evaluator");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("place_temporary_block"), EnumSet.of(SpellFieldTarget.BLOCK),
                NodeEditorSpec.builder("Place Temporary Block")
                        .description("Places a temporary block that automatically decays back to air after its lifetime.")
                        .icon(Items.COBWEB)
                        .category(DesignerCategory.WORLD_AND_LOOT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("place_temporary_block");
                            o.addProperty("block", "minecraft:cobweb");
                            o.addProperty("lifetime", 100.0);
                            o.addProperty("decay_duration", 40.0);
                            return o;
                        })
                        .summary(el -> shortId(str(el, "block", "cobweb")) + " (" + LevelBasedValueInspector.summarize(field(el, "lifetime")) + "t)")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.registryPicker(o, "block", "Block",
                                    "Temporary block ID to place.", Registries.BLOCK, false, "minecraft:cobweb");
                            form.levelBasedValue(o, "lifetime", "Lifetime (Ticks)",
                                    "Base duration before block starts decaying.", 100.0);
                            form.levelBasedValue(o, "decay_duration", "Decay Variance (Ticks)",
                                    "Staggered decay window in ticks.", 40.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "evaluator", "Topology Evaluator");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("transmute_block"), EnumSet.of(SpellFieldTarget.BLOCK),
                NodeEditorSpec.builder("Transmute Block")
                        .description("Permanently replaces matching blocks with a chosen replacement block.")
                        .icon(Items.MAGMA_BLOCK)
                        .category(DesignerCategory.WORLD_AND_LOOT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("transmute_block");
                            o.addProperty("replacement_block", "minecraft:magma_block");
                            return o;
                        })
                        .summary(el -> "-> " + shortId(str(el, "replacement_block", "magma_block")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.registryPicker(o, "replacement_block", "Replacement Block",
                                    "Block that replaces matched targets.", Registries.BLOCK, false, "minecraft:magma_block");
                            addOptionalJsonFieldEditor(ctx, form, o, "target_blocks", "Target Blocks / Tag");
                            addOptionalJsonFieldEditor(ctx, form, o, "evaluator", "Topology Evaluator");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("temporary_transmute_block"), EnumSet.of(SpellFieldTarget.BLOCK),
                NodeEditorSpec.builder("Temporary Transmute Block")
                        .description("Temporarily transmutes matching blocks and restores their original state after decaying.")
                        .icon(Items.BLUE_ICE)
                        .category(DesignerCategory.WORLD_AND_LOOT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("temporary_transmute_block");
                            o.addProperty("replacement_block", "minecraft:frosted_ice");
                            o.addProperty("lifetime", 100.0);
                            o.addProperty("decay_duration", 40.0);
                            return o;
                        })
                        .summary(el -> "-> " + shortId(str(el, "replacement_block", "frosted_ice")) + " (" + LevelBasedValueInspector.summarize(field(el, "lifetime")) + "t)")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.registryPicker(o, "replacement_block", "Replacement Block",
                                    "Temporary replacement block.", Registries.BLOCK, false, "minecraft:frosted_ice");
                            form.levelBasedValue(o, "lifetime", "Lifetime (Ticks)",
                                    "Duration before reverting.", 100.0);
                            form.levelBasedValue(o, "decay_duration", "Decay Variance (Ticks)",
                                    "Staggered reversion window in ticks.", 40.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "target_blocks", "Target Blocks / Tag");
                            addOptionalJsonFieldEditor(ctx, form, o, "evaluator", "Topology Evaluator");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("burst_block"), EnumSet.of(SpellFieldTarget.BLOCK),
                NodeEditorSpec.builder("Burst Block Particles")
                        .description("Spawns a particle burst at affected block coordinates.")
                        .icon(Items.BLAZE_POWDER)
                        .category(DesignerCategory.SPELL_FIELD)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("burst_block");
                            JsonObject particle = new JsonObject();
                            particle.addProperty("type", "minecraft:flame");
                            o.add("particle", particle);
                            o.addProperty("count", 4.0);
                            o.addProperty("speed", 0.08);
                            return o;
                        })
                        .summary(el -> shortId(nestedStr(el, "particle", "type", "flame")) + " ×" + LevelBasedValueInspector.summarize(field(el, "count")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            renderParticleObjectEditor(ctx, form, o, "minecraft:flame");
                            form.levelBasedValue(o, "count", "Particle Count",
                                    "Particles per affected block.", 4.0);
                            form.levelBasedValue(o, "speed", "Particle Speed",
                                    "Particle speed.", 0.08);
                            addOptionalJsonFieldEditor(ctx, form, o, "evaluator", "Topology Evaluator");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("play_sound_block"), EnumSet.of(SpellFieldTarget.BLOCK),
                NodeEditorSpec.builder("Play Sound (Block)")
                        .description("Plays a sound event at affected block positions.")
                        .icon(Items.AMETHYST_SHARD)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("play_sound_block");
                            o.addProperty("sound", "minecraft:block.amethyst_block.chime");
                            return o;
                        })
                        .summary(el -> shortId(str(el, "sound", "chime")))
                        .editor((ctx, form) -> renderSoundEffectEditor(ctx, form, "minecraft:block.amethyst_block.chime"))
                        .build());

        // --- Volume Effects ---
        DesignerRegistry.registerSpellFieldEffect(ec("explode"), EnumSet.of(SpellFieldTarget.VOLUME, SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Explode")
                        .description("Triggers one or more staggered explosions across the volume or on affected entities.")
                        .icon(Items.TNT)
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("explode");
                            JsonObject exp = new JsonObject();
                            exp.addProperty("radius", 2.0);
                            exp.addProperty("create_fire", false);
                            o.add("explosion", exp);
                            o.addProperty("count", 1.0);
                            o.addProperty("fuse_ticks", 20.0);
                            return o;
                        })
                        .summary(el -> "×" + LevelBasedValueInspector.summarize(field(el, "count")) + " • fuse " + LevelBasedValueInspector.summarize(field(el, "fuse_ticks")) + "t")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            JsonObject exp = o.has("explosion") && o.get("explosion").isJsonObject()
                                    ? o.getAsJsonObject("explosion") : new JsonObject();
                            o.add("explosion", exp);
                            form.section("Explosion Definition");
                            form.levelBasedValue(exp, "radius", "Explosion Radius",
                                    "Blast power radius in blocks.", 2.0);
                            form.boolToggle(exp, "create_fire", "Create Fire",
                                    "Ignite blocks around the blast.", false);
                            form.enumDropdown(exp, "block_interaction", "Block Interaction",
                                    "How blocks react to the explosion.", EXPLOSION_INTERACTIONS, "none");
                            form.section("Timing & Count");
                            form.levelBasedValue(o, "count", "Blast Count",
                                    "Number of detonations triggered.", 1.0);
                            form.levelBasedValue(o, "fuse_ticks", "Fuse (Ticks)",
                                    "Delay before detonation in ticks.", 20.0);
                            form.levelBasedValue(o, "fuse_variance", "Fuse Variance",
                                    "Random jitter added to each fuse.", 0.0);
                            form.levelBasedValue(o, "spatial_delay", "Spatial Wave Delay",
                                    "Extra delay per block of distance from center.", 0.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "distribution", "Probability Distribution");
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("lightning_strike"), EnumSet.of(SpellFieldTarget.VOLUME, SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Lightning Strike")
                        .description("Summons lightning bolts across the volume or directly onto matching entities.")
                        .icon(mcItem("lightning_rod"))
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> typedSf("lightning_strike"))
                        .summary(el -> "×" + LevelBasedValueInspector.summarize(field(el, "count")) + " bolts")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.levelBasedValue(o, "count", "Bolt Count",
                                    "Number of lightning strikes.", 1.0);
                            form.levelBasedValue(o, "delay_ticks", "Delay (Ticks)",
                                    "Delay before striking.", 0.0);
                            form.levelBasedValue(o, "delay_variance", "Delay Variance",
                                    "Random jitter between strikes.", 0.0);
                            form.boolToggle(o, "visual_only", "Visual Only",
                                    "If enabled, lightning deals no damage or fire.", false);
                            addOptionalJsonFieldEditor(ctx, form, o, "distribution", "Probability Distribution");
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("surface_hazard"), EnumSet.of(SpellFieldTarget.VOLUME, SpellFieldTarget.ENTITY),
                NodeEditorSpec.builder("Surface Hazard")
                        .description("Spawns ground-aligned hazard entities (e.g., Evoker Fangs) snapped to solid terrain.")
                        .icon(Items.POINTED_DRIPSTONE)
                        .category(DesignerCategory.COMBAT)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("surface_hazard");
                            o.addProperty("entity_type", "minecraft:evoker_fangs");
                            return o;
                        })
                        .summary(el -> shortId(str(el, "entity_type", "evoker_fangs")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            form.registryPicker(o, "entity_type", "Hazard Entity",
                                    "Entity type spawned on the ground surface.", Registries.ENTITY_TYPE, false, "minecraft:evoker_fangs");
                            form.levelBasedValue(o, "count", "Count",
                                    "Number of hazards spawned.", 1.0);
                            form.levelBasedValue(o, "vertical_search", "Vertical Search",
                                    "Blocks up/down to scan for solid ground.", 5.0);
                            addOptionalJsonFieldEditor(ctx, form, o, "distribution", "Probability Distribution");
                            addOptionalJsonFieldEditor(ctx, form, o, "entity_filter", "Entity Filter (Predicate)");
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("play_sound_volume"), EnumSet.of(SpellFieldTarget.VOLUME),
                NodeEditorSpec.builder("Play Sound (Volume)")
                        .description("Broadcasts a sound event once at the center of the spell field volume.")
                        .icon(Items.SCULK_SHRIEKER)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("play_sound_volume");
                            o.addProperty("sound", "minecraft:entity.warden.sonic_boom");
                            return o;
                        })
                        .summary(el -> shortId(str(el, "sound", "sonic_boom")))
                        .editor((ctx, form) -> renderSoundEffectEditor(ctx, form, "minecraft:entity.warden.sonic_boom"))
                        .build());

        // --- Visual Effects ---
        DesignerRegistry.registerSpellFieldEffect(ec("ambient_field"), EnumSet.of(SpellFieldTarget.VISUAL),
                NodeEditorSpec.builder("Ambient Field Particles")
                        .description("Distributes ambient particles throughout the volume weighted by topology intensity.")
                        .icon(Items.GLOWSTONE_DUST)
                        .category(DesignerCategory.SPELL_FIELD)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("ambient_field");
                            JsonObject particle = new JsonObject();
                            particle.addProperty("type", "minecraft:enchant");
                            o.add("particle", particle);
                            o.addProperty("count", 24.0);
                            o.addProperty("speed", 0.05);
                            JsonObject dist = new JsonObject();
                            dist.addProperty("sampling_attempts", 8);
                            o.add("distribution", dist);
                            return o;
                        })
                        .summary(el -> shortId(nestedStr(el, "particle", "type", "enchant")) + " ×" + LevelBasedValueInspector.summarize(field(el, "count")))
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            renderParticleObjectEditor(ctx, form, o, "minecraft:enchant");
                            form.levelBasedValue(o, "count", "Particle Count",
                                    "Particles emitted across the volume.", 24.0);
                            form.levelBasedValue(o, "speed", "Particle Speed",
                                    "Initial drift velocity.", 0.05);
                            renderDistributionEditor(o, form);
                        })
                        .build());

        DesignerRegistry.registerSpellFieldEffect(ec("vector_field"), EnumSet.of(SpellFieldTarget.VISUAL),
                NodeEditorSpec.builder("Vector Field Particles")
                        .description("Spawns streaming particles flowing along an active directional FieldAxis.")
                        .icon(Items.SOUL_TORCH)
                        .category(DesignerCategory.SPELL_FIELD)
                        .defaultJson(() -> {
                            JsonObject o = typedSf("vector_field");
                            JsonObject particle = new JsonObject();
                            particle.addProperty("type", "minecraft:soul_fire_flame");
                            o.add("particle", particle);
                            o.addProperty("count", 32.0);
                            o.addProperty("speed", 0.15);
                            JsonObject dist = new JsonObject();
                            dist.addProperty("sampling_attempts", 10);
                            o.add("distribution", dist);
                            return o;
                        })
                        .summary(el -> shortId(nestedStr(el, "particle", "type", "soul_fire_flame")) + " (" + str(el, "axis", "auto") + ")")
                        .editor((ctx, form) -> {
                            JsonObject o = ctx.asObject();
                            renderParticleObjectEditor(ctx, form, o, "minecraft:soul_fire_flame");
                            form.enumDropdown(o, "axis", "Flow Axis",
                                    "Directional axis along which particles stream.", FIELD_AXES, "radial");
                            form.levelBasedValue(o, "count", "Particle Count",
                                    "Number of streaming particles.", 32.0);
                            form.levelBasedValue(o, "speed", "Flow Speed",
                                    "Velocity along the flow axis.", 0.15);
                            renderDistributionEditor(o, form);
                        })
                        .build());
    }

    private static void renderSoundEffectEditor(EditorContext ctx, InspectorFormBuilder form, String defaultSound) {
        JsonObject o = ctx.asObject();
        form.registryPicker(o, "sound", "Sound Event",
                "Sound event registry ID.", Registries.SOUND_EVENT, false, defaultSound);
        form.enumDropdown(o, "source", "Sound Category",
                "Mixer channel category.", SOUND_SOURCES, "players");
        form.levelBasedValue(o, "volume", "Volume",
                "Base sound volume multiplier.", 1.0);
        form.levelBasedValue(o, "pitch", "Pitch",
                "Sound pitch multiplier.", 1.0);
    }

    private static void renderParticleObjectEditor(EditorContext ctx, InspectorFormBuilder form, JsonObject parent, String defaultType) {
        JsonObject particle = parent.has("particle") && parent.get("particle").isJsonObject()
                ? parent.getAsJsonObject("particle")
                : new JsonObject();
        parent.add("particle", particle);
        form.registryPicker(particle, "type", "Particle Type",
                "Particle type registry ID.", Registries.PARTICLE_TYPE, false, defaultType);
    }

    private static void renderDistributionEditor(JsonObject parent, InspectorFormBuilder form) {
        JsonObject dist = parent.has("distribution") && parent.get("distribution").isJsonObject()
                ? parent.getAsJsonObject("distribution")
                : new JsonObject();
        parent.add("distribution", dist);
        form.section("Sampling Distribution");
        form.boundedInt(dist, "sampling_attempts", "Sampling Attempts",
                "Monte-Carlo rejection attempts per spawned point.", 1, 32, 1, 128, 8);
    }

    private static void renderPotionPayloadsEditor(EditorContext ctx, InspectorFormBuilder form, JsonObject parent) {
        JsonArray arr = parent.has("potion_effects") && parent.get("potion_effects").isJsonArray()
                ? parent.getAsJsonArray("potion_effects")
                : new JsonArray();
        parent.add("potion_effects", arr);
        form.section("Potion Effects (" + arr.size() + ")");
        for (int i = 0; i < arr.size(); i++) {
            if (!arr.get(i).isJsonObject()) continue;
            JsonObject p = arr.get(i).getAsJsonObject();
            int idx = i;
            form.registryPicker(p, "effect", "Effect #" + (i + 1),
                    "Status effect to apply.", Registries.MOB_EFFECT, false, "minecraft:slowness");
            form.levelBasedValue(p, "duration_ticks", "Duration #" + (i + 1) + " (Ticks)",
                    "Effect duration in ticks (20 ticks = 1s).", 100.0);
            form.levelBasedValue(p, "amplifier", "Amplifier #" + (i + 1),
                    "0 = Level I, 1 = Level II, etc.", 0.0);
            if (arr.size() > 1) {
                form.actionButton("Remove #" + (i + 1), "Remove Effect",
                        "Remove this potion entry.", () -> {
                            arr.remove(idx);
                            ctx.commit("Remove Potion Entry");
                        });
            }
        }
        form.actionButton("Add Potion", "+ Add Potion Effect",
                "Append another status effect payload.", () -> {
                    JsonObject p = new JsonObject();
                    p.addProperty("effect", "minecraft:glowing");
                    p.addProperty("duration_ticks", 100.0);
                    p.addProperty("amplifier", 0.0);
                    arr.add(p);
                    ctx.commit("Add Potion Entry");
                    
                });
    }

    private static void addOptionalJsonFieldEditor(EditorContext ctx, InspectorFormBuilder form, JsonObject obj, String key, String label) {
        boolean present = obj.has(key) && !obj.get(key).isJsonNull();
        form.actionButton(label,
                present ? "Edit " + key + " JSON..." : "+ Configure " + key + "...",
                "Edit optional JSON field '" + key + "' directly (leave empty to clear).",
                () -> {
                    String current = present ? DesignStorage.GSON.toJson(obj.get(key)) : "";
                    ctx.openJsonModal(
                            "Edit " + label,
                            current,
                            raw -> {
                                if (raw == null || raw.isBlank()) return null;
                                return EnchantmentDraftState.tryParseJsonElement(raw) == null ? "Invalid JSON syntax." : null;
                            },
                            applied -> {
                                if (applied == null || applied.isBlank()) {
                                    obj.remove(key);
                                    ctx.commit("Clear " + key);
                                } else {
                                    JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(applied);
                                    if (parsed != null) {
                                        obj.add(key, parsed);
                                        ctx.commit("Edit " + key);
                                    }
                                }
                                
                            }
                    );
                });
    }

    private static JsonObject typedSf(String path) {
        JsonObject o = new JsonObject();
        o.addProperty("type", ecStr(path));
        return o;
    }

    private static String nestedStr(JsonElement el, String child, String key, String def) {
        JsonElement c = field(el, child);
        return str(c, key, def);
    }

    // -------------------------------------------------------------------------
    // 8. Enchantment Core LevelBasedValue Formulas
    // -------------------------------------------------------------------------

    private static void registerLevelBasedValues() {
        DesignerRegistry.registerLevelBasedValue(
                ec(PolynomialValue.KEY),
                NodeEditorSpec.builder("Polynomial")
                        .description("Formula: offset + scale * (level + level_offset)^power")
                        .icon(Items.EXPERIENCE_BOTTLE)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> {
                            JsonObject o = new JsonObject();
                            o.addProperty("type", ecStr(PolynomialValue.KEY));
                            o.addProperty("scale", 1.0);
                            o.addProperty("power", 1.0);
                            o.addProperty("offset", 0.0);
                            o.addProperty("level_offset", 0.0);
                            return o;
                        })
                        .summary(el -> "Poly: " + LevelBasedValueInspector.fmt(dbl(el, "offset", 0.0))
                                + " + " + LevelBasedValueInspector.fmt(dbl(el, "scale", 1.0))
                                + "·(lv+" + LevelBasedValueInspector.fmt(dbl(el, "level_offset", 0.0))
                                + ")^" + LevelBasedValueInspector.fmt(dbl(el, "power", 1.0)))
                        .editor((ctx, form) -> {
                            JsonObject obj = ctx.asObject();
                            form.numberField(obj, "scale", "Scale",
                                    "Multiplier applied to (level + level_offset)^power.", -1_000_000.0, 1_000_000.0, 1.0);
                            form.numberField(obj, "power", "Power (Exponent)",
                                    "Exponent applied to (level + level_offset). 1 = linear, 2 = quadratic, 0.5 = square root.",
                                    -100.0, 100.0, 1.0);
                            form.numberField(obj, "offset", "Output Offset",
                                    "Constant added to the final result.", -1_000_000.0, 1_000_000.0, 0.0);
                            form.numberField(obj, "level_offset", "Level Offset",
                                    "Constant added to the enchantment level before exponentiation.", -1000.0, 1000.0, 0.0);
                        })
                        .build(),
                (obj, level) -> {
                    double scale = dbl(obj, "scale", 1.0);
                    double power = dbl(obj, "power", 1.0);
                    double offset = dbl(obj, "offset", 0.0);
                    double levelOffset = dbl(obj, "level_offset", 0.0);
                    return offset + scale * Math.pow(level + levelOffset, power);
                }
        );

        DesignerRegistry.registerLevelBasedValue(
                ec(DiminishingReturnsValue.KEY),
                NodeEditorSpec.builder("Diminishing Returns")
                        .description("Sums max(base - (i-1)*decrement, minimum) for i = 1..level.")
                        .icon(Items.EXPERIENCE_BOTTLE)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> {
                            JsonObject o = new JsonObject();
                            o.addProperty("type", ecStr(DiminishingReturnsValue.KEY));
                            o.addProperty("base", 1.0);
                            o.addProperty("decrement", 0.15);
                            o.addProperty("minimum", 0.1);
                            return o;
                        })
                        .summary(el -> "Diminishing: " + LevelBasedValueInspector.fmt(dbl(el, "base", 1.0))
                                + " (-" + LevelBasedValueInspector.fmt(dbl(el, "decrement", 0.1))
                                + ", min " + LevelBasedValueInspector.fmt(dbl(el, "minimum", 0.0)) + ")")
                        .editor((ctx, form) -> {
                            JsonObject obj = ctx.asObject();
                            form.numberField(obj, "base", "Initial Step (Lv 1)",
                                    "Value added at Level 1.", -1_000_000.0, 1_000_000.0, 1.0);
                            form.numberField(obj, "decrement", "Decrement Per Level",
                                    "Reduction in marginal gain for each subsequent level.", -1_000_000.0, 1_000_000.0, 0.2);
                            form.numberField(obj, "minimum", "Minimum Step Floor",
                                    "Marginal gain per level will never drop below this floor.", -1_000_000.0, 1_000_000.0, 0.1);
                        })
                        .build(),
                (obj, level) -> {
                    double base = dbl(obj, "base", 1.0);
                    double dec = dbl(obj, "decrement", 0.1);
                    double min = dbl(obj, "minimum", 0.0);
                    double total = 0.0;
                    double cur = base;
                    for (int i = 0; i < level; i++) {
                        total += cur;
                        cur = Math.max(cur - dec, min);
                    }
                    return total;
                }
        );

        DesignerRegistry.registerLevelBasedValue(
                ec(NegateValue.KEY),
                NodeEditorSpec.builder("Negative")
                        .description("Inverts the sign of an inner LevelBasedValue (-value).")
                        .icon(Items.EXPERIENCE_BOTTLE)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> obj("type", ecStr(NegateValue.KEY), "value", new JsonPrimitive(1.0)))
                        .summary(el -> "-(" + LevelBasedValueInspector.summarize(field(el, "value")) + ")")
                        .editor((ctx, form) -> {
                            JsonObject obj = ctx.asObject();
                            form.levelBasedValue(obj, "value", "Negated Value",
                                    "Inner formula whose evaluated sign is flipped (-value).", 1.0);
                        })
                        .build(),
                (obj, level) -> -LevelBasedValueInspector.evaluate(obj.get("value"), level)
        );

        DesignerRegistry.registerLevelBasedValue(
                ec(ProbabilisticValue.KEY),
                NodeEditorSpec.builder("Probabilistic")
                        .description("Returns 0.0 with probability 'chance' (e.g. save ammo), else 1.0.")
                        .icon(Items.EXPERIENCE_BOTTLE)
                        .category(DesignerCategory.UTILITY)
                        .defaultJson(() -> obj("type", ecStr(ProbabilisticValue.KEY), "chance", new JsonPrimitive(0.25)))
                        .summary(el -> "Probabilistic (" + LevelBasedValueInspector.summarize(field(el, "chance")) + ")")
                        .editor((ctx, form) -> {
                            JsonObject obj = ctx.asObject();
                            form.levelBasedValue(obj, "chance", "Success Chance (0..1)",
                                    "Probability from 0.0 to 1.0 that the positive outcome (0.0) occurs.", 0.25);
                        })
                        .build(),
                (obj, level) -> LevelBasedValueInspector.evaluate(obj.get("chance"), level)
        );
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static Identifier mc(String path) { return Identifier.withDefaultNamespace(path); }
    private static Identifier ec(String path) { return Identifier.fromNamespaceAndPath(Constants.MOD_ID, path); }
    private static String ecStr(String path) { return Constants.MOD_ID + ":" + path; }

    private static JsonObject obj(String k1, String v1, String k2, JsonElement v2) {
        JsonObject o = new JsonObject();
        o.addProperty(k1, v1);
        o.add(k2, v2);
        return o;
    }

    private static JsonObject obj(String k1, JsonElement v1) {
        JsonObject o = new JsonObject();
        o.add(k1, v1);
        return o;
    }

    private static JsonObject linear(double base, double perLevel) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "minecraft:linear");
        o.addProperty("base", base);
        o.addProperty("per_level_above_first", perLevel);
        return o;
    }

    private static JsonElement field(JsonElement el, String key) {
        return el instanceof JsonObject o && o.has(key) ? o.get(key) : null;
    }

    private static String str(JsonElement el, String key, String def) {
        JsonElement f = field(el, key);
        return f != null && f.isJsonPrimitive() ? f.getAsString() : def;
    }

    private static double dbl(JsonElement el, String key, double def) {
        JsonElement f = field(el, key);
        if (f != null && f.isJsonPrimitive()) {
            try {
                return f.getAsDouble();
            } catch (Exception ignored) {
                return def;
            }
        }
        return def;
    }

    private static int arraySize(JsonElement el, String key) {
        JsonElement f = field(el, key);
        return f != null && f.isJsonArray() ? f.getAsJsonArray().size() : 0;
    }

    private static String shortId(String full) {
        if (full == null) return "";
        int i = full.indexOf(':');
        return i >= 0 ? full.substring(i + 1) : full;
    }
}
