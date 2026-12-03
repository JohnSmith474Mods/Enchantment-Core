package johnsmith.enchantmentcore.client.design;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import johnsmith.enchantmentcore.api.client.designer.JavaDatagenRegistry;
import johnsmith.enchantmentcore.api.client.designer.JavaEmitContext;
import johnsmith.enchantmentcore.api.enchantment.spellfield.SpellFieldComponent;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SpellFieldBlockEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SpellFieldEntityEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SpellFieldVisualEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SpellFieldVolumeEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SummonSpellFieldAnchorEffect;
import johnsmith.enchantmentcore.api.enchantment.spellfield.entity.AnchorVisualConfig;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.DistanceMetric;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.DistanceScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.FieldTopology;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.SpatialVector;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.SpellFieldShape;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.function.ConstantScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.function.ExponentialScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.function.LinearScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.function.LogarithmicScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.function.PolynomialScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.math.function.SigmoidScalingFunction;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.CubeShape;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.CuboidShape;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.DeepCuboidShape;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.SpellFieldVolume;
import johnsmith.enchantmentcore.api.enchantment.spellfield.shape.WideCuboidShape;
import johnsmith.enchantmentcore.api.enchantment.value.DiminishingReturnsValue;
import johnsmith.enchantmentcore.api.enchantment.value.NegateValue;
import johnsmith.enchantmentcore.api.enchantment.value.PointerValue;
import johnsmith.enchantmentcore.api.enchantment.value.PolynomialValue;
import johnsmith.enchantmentcore.client.design.RegistryConstantResolver.ResolvedField;

import net.minecraft.advancements.predicates.ContextAwarePredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.util.valueproviders.BiasedToBottomInt;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.FloatProvider;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformFloat;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.ConditionalEffect;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.item.enchantment.TargetedConditionalEffect;
import net.minecraft.world.item.enchantment.effects.AllOf;
import net.minecraft.world.item.enchantment.effects.DamageImmunity;
import net.minecraft.world.item.enchantment.effects.EnchantmentAttributeEffect;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;
import net.minecraft.world.item.enchantment.effects.EnchantmentLocationBasedEffect;
import net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect;
import net.minecraft.world.item.enchantment.effects.SpawnParticlesEffect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;

/**
 * Tiered Java datagen source code emitter for Enchantment Core authoring tools.
 * <ul>
 *   <li><b>Tier 1 (Idiomatic):</b> Hand-crafted builders and fluent wither chains for
 *       {@link LevelBasedValue}, {@link SpatialVector}, {@link FieldTopology}, {@link SpellFieldShape},
 *       {@link DistanceScalingFunction}, {@link SpellFieldVolume}, {@link AnchorVisualConfig},
 *       {@link SpellFieldComponent}, {@link SummonSpellFieldAnchorEffect}, {@link Enchantment},
 *       vanilla enchantment effects ({@link AllOf}, {@link SpawnParticlesEffect}, {@link DamageImmunity},
 *       {@link FloatProvider}/{@link IntProvider}), and {@link LootItemCondition.Builder} predicate trees.</li>
 *   <li><b>Tier 2 (Java Record Reflection):</b> Automatic constructor reconstruction for all built-in
 *       and third-party {@code record} effects ({@code EnchantmentEntityEffect}, {@code EnchantmentValueEffect},
 *       {@code EnchantmentAttributeEffect}, {@code SpellFieldEffect}, etc.) via {@link Class#getRecordComponents()}.</li>
 *   <li><b>Tier 3 (Codec JSON Fallback):</b> Guaranteed valid output via {@code Codec.parse(JsonOps.INSTANCE, ...)}
 *       for opaque or non-record custom types, plus extensible {@link JavaDatagenRegistry#registerEmitter}
 *       and {@link JavaDatagenRegistry#registerConstantClass} hooks.</li>
 * </ul>
 */
public final class JavaDatagenEmitter {

    private JavaDatagenEmitter() {}

    /**
     * Emits a self-contained Java helper class for a standalone {@link SpellFieldComponent}
     * or {@link SummonSpellFieldAnchorEffect}.
     */
    public static String emitSpellFieldClass(Identifier id, EnchantmentEntityEffect effect, RegistryAccess registries) {
        EmitContext ctx = new EmitContext(registries, false);
        ctx.addImport("net.minecraft.core.HolderLookup");
        ctx.addImport("net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect");

        String bodyExpr = ctx.emitValue(effect, 2);
        String className = DesignStorage.toPascalCase(id.getPath()) + "SpellField";

        StringBuilder out = new StringBuilder();
        out.append("// Generated by Enchantment Core Designer for ").append(id).append('\n');
        out.append("// Place in your datagen package and adjust package declaration.\n\n");
        for (String imp : ctx.imports) {
            out.append("import ").append(imp).append(";\n");
        }
        out.append('\n');
        out.append("public final class ").append(className).append(" {\n");
        out.append("    private ").append(className).append("() {}\n\n");
        out.append("    public static EnchantmentEntityEffect create(HolderLookup.Provider registries) {\n");
        out.append("        return ").append(bodyExpr).append(";\n");
        out.append("    }\n");
        out.append("}\n");
        return out.toString();
    }

    /**
     * Emits a complete {@code BootstrapContext<Enchantment>} datagen helper class for an authored enchantment,
     * reconstructing all registered effect components, {@link LootItemCondition.Builder} predicates,
     * attributes, and spell fields.
     */
    public static String emitEnchantmentClass(
            Identifier id,
            JsonObject enchantmentJson,
            Map<String, List<EnchantmentEntityEffect>> triggerEffects,
            RegistryAccess registries
    ) {
        EmitContext ctx = new EmitContext(registries, true);
        ctx.addImport("net.minecraft.core.HolderGetter");
        ctx.addImport("net.minecraft.core.registries.Registries");
        ctx.addImport("net.minecraft.data.worldgen.BootstrapContext");
        ctx.addImport("net.minecraft.resources.Identifier");
        ctx.addImport("net.minecraft.resources.ResourceKey");
        ctx.addImport("net.minecraft.world.entity.EquipmentSlotGroup");
        ctx.addImport("net.minecraft.world.item.Item");
        ctx.addImport("net.minecraft.world.item.enchantment.Enchantment");

        String className = DesignStorage.toPascalCase(id.getPath()) + "EnchantmentDatagen";
        String keyConst = id.getPath().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_]", "_");

        int weight = getInt(enchantmentJson, "weight", 5);
        int maxLevel = getInt(enchantmentJson, "max_level", 3);
        int anvilCost = getInt(enchantmentJson, "anvil_cost", 4);
        int minBase = 10, minPer = 8;
        int maxBase = 30, maxPer = 8;
        if (enchantmentJson.has("min_cost") && enchantmentJson.get("min_cost").isJsonObject()) {
            JsonObject mc = enchantmentJson.getAsJsonObject("min_cost");
            minBase = getInt(mc, "base", 10);
            minPer = getInt(mc, "per_level_above_first", 8);
        }
        if (enchantmentJson.has("max_cost") && enchantmentJson.get("max_cost").isJsonObject()) {
            JsonObject mc = enchantmentJson.getAsJsonObject("max_cost");
            maxBase = getInt(mc, "base", 30);
            maxPer = getInt(mc, "per_level_above_first", 8);
        }

        String supportedExpr = emitHolderSetExpr(enchantmentJson.get("supported_items"), "items", "Registries.ITEM", Registries.ITEM.identifier(), "net.minecraft.tags.ItemTags", ctx);
        String primaryExpr = enchantmentJson.has("primary_items")
                ? emitHolderSetExpr(enchantmentJson.get("primary_items"), "items", "Registries.ITEM", Registries.ITEM.identifier(), "net.minecraft.tags.ItemTags", ctx)
                : null;
        String exclusiveExpr = null;
        if (enchantmentJson.has("exclusive_set")) {
            ctx.requireEnchantmentsLookup();
            exclusiveExpr = emitHolderSetExpr(enchantmentJson.get("exclusive_set"), "enchantments", "Registries.ENCHANTMENT", Registries.ENCHANTMENT.identifier(), "net.minecraft.tags.EnchantmentTags", ctx);
        }

        List<String> slotEnums = new ArrayList<>();
        if (enchantmentJson.has("slots") && enchantmentJson.get("slots").isJsonArray()) {
            for (JsonElement el : enchantmentJson.getAsJsonArray("slots")) {
                if (el.isJsonPrimitive()) {
                    slotEnums.add("EquipmentSlotGroup." + resolveSlotEnumName(el.getAsString()));
                }
            }
        }
        if (slotEnums.isEmpty()) {
            slotEnums.add("EquipmentSlotGroup.MAINHAND");
        }

        StringBuilder builderCalls = new StringBuilder();
        if (exclusiveExpr != null) {
            builderCalls.append("\n                .exclusiveWith(").append(exclusiveExpr).append(")");
        }

        boolean emittedEffectsFromJson = false;
        if (enchantmentJson.has("effects") && enchantmentJson.get("effects").isJsonObject() && registries != null) {
            JsonObject effectsObj = enchantmentJson.getAsJsonObject("effects");
            emitAllEffectComponents(effectsObj, builderCalls, ctx);
            emittedEffectsFromJson = true;
        }

        // Fallback for spell-field-only emission when RegistryAccess is unavailable
        if (!emittedEffectsFromJson && triggerEffects != null && !triggerEffects.isEmpty()) {
            for (Map.Entry<String, List<EnchantmentEntityEffect>> entry : triggerEffects.entrySet()) {
                String triggerId = entry.getKey();
                List<EnchantmentEntityEffect> effects = entry.getValue();
                if (effects == null || effects.isEmpty()) continue;

                for (EnchantmentEntityEffect effect : effects) {
                    Identifier trigId = Identifier.tryParse(triggerId);
                    String compRef = trigId != null ? ctx.emitEffectComponentRef(trigId) : "/* Custom trigger: " + triggerId + " */";
                    String effectExpr = ctx.emitValue(effect, 5);
                    if ("minecraft:post_attack".equals(triggerId)) {
                        String targetType = ctx.useType("net.minecraft.world.item.enchantment.EnchantmentTarget");
                        builderCalls.append("\n                .withEffect(\n")
                                .append("                        ").append(compRef).append(",\n")
                                .append("                        ").append(targetType).append(".ATTACKER,\n")
                                .append("                        ").append(targetType).append(".VICTIM,\n")
                                .append("                        ").append(effectExpr).append("\n")
                                .append("                )");
                    } else {
                        builderCalls.append("\n                .withEffect(\n")
                                .append("                        ").append(compRef).append(",\n")
                                .append("                        ").append(effectExpr).append("\n")
                                .append("                )");
                    }
                }
            }
        }

        StringBuilder out = new StringBuilder();
        out.append("// Generated by Enchantment Core Designer for ").append(id).append('\n');
        out.append("// Place in your datagen package and call bootstrap(context) from your Enchantment provider.\n\n");
        for (String imp : ctx.imports) {
            out.append("import ").append(imp).append(";\n");
        }
        out.append('\n');
        out.append("public final class ").append(className).append(" {\n");
        out.append("    public static final ResourceKey<Enchantment> ").append(keyConst)
                .append(" = ResourceKey.create(Registries.ENCHANTMENT, ")
                .append(ctx.emitIdentifier(id)).append(");\n\n");
        out.append("    private ").append(className).append("() {}\n\n");
        out.append("    public static void bootstrap(BootstrapContext<Enchantment> context) {\n");
        out.append("        HolderGetter<Item> items = context.lookup(Registries.ITEM);\n");
        if (ctx.needEnchantments) {
            out.append("        HolderGetter<Enchantment> enchantments = context.lookup(Registries.ENCHANTMENT);\n");
        }
        if (ctx.needBlocks) {
            out.append("        HolderGetter<").append(ctx.useType(Block.class)).append("> blocks = context.lookup(Registries.BLOCK);\n");
        }
        if (ctx.needEntityTypes) {
            out.append("        HolderGetter<").append(ctx.useType(EntityType.class)).append("<?>> entityTypes = context.lookup(Registries.ENTITY_TYPE);\n");
        }
        if (ctx.needDamageTypes) {
            out.append("        HolderGetter<").append(ctx.useType("net.minecraft.world.damagesource.DamageType")).append("> damageTypes = context.lookup(Registries.DAMAGE_TYPE);\n");
        }
        if (ctx.needFluids) {
            out.append("        HolderGetter<").append(ctx.useType(Fluid.class)).append("> fluids = context.lookup(Registries.FLUID);\n");
        }
        out.append("        Enchantment.Builder builder = Enchantment.enchantment(\n");
        out.append("                Enchantment.definition(\n");
        out.append("                        ").append(supportedExpr).append(",\n");
        if (primaryExpr != null) {
            out.append("                        ").append(primaryExpr).append(",\n");
        }
        out.append("                        ").append(weight).append(",\n");
        out.append("                        ").append(maxLevel).append(",\n");
        out.append("                        ").append(emitCostExpr(minBase, minPer)).append(",\n");
        out.append("                        ").append(emitCostExpr(maxBase, maxPer)).append(",\n");
        out.append("                        ").append(anvilCost).append(",\n");
        out.append("                        ").append(String.join(", ", slotEnums)).append("\n");
        out.append("                )\n");
        out.append("        )").append(builderCalls).append(";\n\n");
        out.append("        context.register(").append(keyConst).append(", builder.build(").append(keyConst).append(".identifier()));\n");
        out.append("    }\n");
        out.append("}\n");
        return out.toString();
    }

    private static String emitCostExpr(int base, int perLevel) {
        if (perLevel == 0) {
            return "Enchantment.constantCost(" + base + ")";
        }
        return "Enchantment.dynamicCost(" + base + ", " + perLevel + ")";
    }

    private static void emitAllEffectComponents(JsonObject effectsObj, StringBuilder builderCalls, EmitContext ctx) {
        Set<String> autoWiredPointerIds = new HashSet<>();
        for (Map.Entry<String, JsonElement> e : effectsObj.entrySet()) {
            if (!"enchantment_core:description_args".equals(e.getKey())) {
                collectPointerIds(e.getValue(), autoWiredPointerIds);
            }
        }

        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, ctx.registries);

        for (Map.Entry<String, JsonElement> entry : effectsObj.entrySet()) {
            String keyStr = entry.getKey();
            JsonElement rawVal = entry.getValue();
            Identifier compId = Identifier.tryParse(keyStr);
            if (compId == null) continue;

            // Handle auto-wired description_args cleanly
            if ("enchantment_core:description_args".equals(compId.toString())) {
                emitDescriptionArgsComponent(rawVal, autoWiredPointerIds, builderCalls, ctx);
                continue;
            }

            DataComponentType<?> compType = BuiltInRegistries.ENCHANTMENT_EFFECT_COMPONENT_TYPE.getValue(compId);
            String compRef = ctx.emitEffectComponentRef(compId);

            if (compType == null || compType.codec() == null) {
                builderCalls.append("\n                /* Unregistered effect component: ").append(compId).append(" */");
                continue;
            }

            DataResult<?> parsed = compType.codec().parse(ops, rawVal);
            if (parsed.result().isEmpty()) {
                String err = parsed.error().map(DataResult.Error::message).orElse("decode failed");
                builderCalls.append("\n                /* Failed to decode ").append(compId).append(": ").append(err.replace("*/", "* /")).append(" */");
                continue;
            }

            Object decoded = parsed.result().get();
            emitDecodedEffectComponent(compRef, decoded, rawVal, builderCalls, ctx);
        }
    }

    private static void emitDescriptionArgsComponent(
            JsonElement rawVal,
            Set<String> autoWiredPointerIds,
            StringBuilder builderCalls,
            EmitContext ctx
    ) {
        if (rawVal == null || !rawVal.isJsonObject()) return;
        JsonObject obj = rawVal.getAsJsonObject();
        Map<String, JsonElement> manualEntries = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            if (!autoWiredPointerIds.contains(e.getKey())) {
                manualEntries.put(e.getKey(), e.getValue());
            }
        }
        if (manualEntries.isEmpty()) {
            // Auto-populated from PointerValue nodes by EnchantmentCodecMixin at load time
            return;
        }
        String compRef = ctx.emitEffectComponentRef(Identifier.fromNamespaceAndPath("enchantment_core", "description_args"));
        ctx.addImport("java.util.Map");
        StringBuilder mapExpr = new StringBuilder("Map.of(\n");
        int idx = 0;
        for (Map.Entry<String, JsonElement> e : manualEntries.entrySet()) {
            String lbvExpr = ctx.emitLevelBasedValueFromJson(e.getValue(), 6);
            if (lbvExpr == null) {
                lbvExpr = "LevelBasedValue.constant(0.0F)";
                ctx.addImport("net.minecraft.world.item.enchantment.LevelBasedValue");
            }
            mapExpr.append(ctx.indent(6)).append(quote(e.getKey())).append(", ").append(lbvExpr);
            if (++idx < manualEntries.size()) mapExpr.append(',');
            mapExpr.append('\n');
        }
        mapExpr.append(ctx.indent(5)).append(')');
        builderCalls.append("\n                .withSpecialEffect(\n")
                .append("                        ").append(compRef).append(",\n")
                .append("                        ").append(mapExpr).append("\n")
                .append("                )");
    }

    private static void emitDecodedEffectComponent(
            String compRef,
            Object decoded,
            JsonElement rawVal,
            StringBuilder builderCalls,
            EmitContext ctx
    ) {
        if (decoded instanceof Unit) {
            builderCalls.append("\n                .withEffect(").append(compRef).append(")");
            return;
        }

        if (decoded instanceof List<?> list) {
            if (list.isEmpty()) return;
            JsonArray rawArr = rawVal != null && rawVal.isJsonArray() ? rawVal.getAsJsonArray() : null;

            Object first = list.get(0);
            if (first instanceof EnchantmentAttributeEffect) {
                for (Object item : list) {
                    builderCalls.append("\n                .withEffect(\n")
                            .append("                        ").append(compRef).append(",\n")
                            .append("                        ").append(ctx.emitValue(item, 6)).append("\n")
                            .append("                )");
                }
                return;
            }

            if (first instanceof TargetedConditionalEffect<?>) {
                for (int i = 0; i < list.size(); i++) {
                    TargetedConditionalEffect<?> tce = (TargetedConditionalEffect<?>) list.get(i);
                    JsonObject itemJson = (rawArr != null && i < rawArr.size() && rawArr.get(i).isJsonObject())
                            ? rawArr.get(i).getAsJsonObject() : null;
                    String enchantedExpr = ctx.emitValue(tce.enchanted(), 6);
                    String affectedExpr = ctx.emitValue(tce.affected(), 6);
                    String effectExpr = ctx.emitValue(tce.effect(), 6);
                    builderCalls.append("\n                .withEffect(\n")
                            .append("                        ").append(compRef).append(",\n")
                            .append("                        ").append(enchantedExpr).append(",\n")
                            .append("                        ").append(affectedExpr).append(",\n")
                            .append("                        ").append(effectExpr);
                    if (tce.requirements().isPresent()) {
                        JsonElement reqJson = itemJson != null ? itemJson.get("requirements") : null;
                        if (reqJson == null) {
                            reqJson = ctx.encodeConditionToJson(tce.requirements().get());
                        }
                        String condExpr = LootConditionJavaEmitter.emitConditionBuilder(reqJson, ctx, 6);
                        builderCalls.append(",\n                        ").append(condExpr);
                    }
                    builderCalls.append("\n                )");
                }
                return;
            }

            if (first instanceof ConditionalEffect<?>) {
                for (int i = 0; i < list.size(); i++) {
                    ConditionalEffect<?> ce = (ConditionalEffect<?>) list.get(i);
                    JsonObject itemJson = (rawArr != null && i < rawArr.size() && rawArr.get(i).isJsonObject())
                            ? rawArr.get(i).getAsJsonObject() : null;
                    String effectExpr = ctx.emitValue(ce.effect(), 6);
                    builderCalls.append("\n                .withEffect(\n")
                            .append("                        ").append(compRef).append(",\n")
                            .append("                        ").append(effectExpr);
                    if (ce.requirements().isPresent()) {
                        JsonElement reqJson = itemJson != null ? itemJson.get("requirements") : null;
                        if (reqJson == null) {
                            reqJson = ctx.encodeConditionToJson(ce.requirements().get());
                        }
                        String condExpr = LootConditionJavaEmitter.emitConditionBuilder(reqJson, ctx, 6);
                        builderCalls.append(",\n                        ").append(condExpr);
                    }
                    builderCalls.append("\n                )");
                }
                return;
            }

            // Other list-typed special components (e.g., CROSSBOW_CHARGING_SOUNDS, TRIDENT_SOUND)
            builderCalls.append("\n                .withSpecialEffect(\n")
                    .append("                        ").append(compRef).append(",\n")
                    .append("                        ").append(ctx.emitValue(list, 6)).append("\n")
                    .append("                )");
            return;
        }

        // Non-list special components (e.g., CROSSBOW_CHARGE_TIME, FLUID_FOG_DENSITY, BOW_CHARGE_TIME)
        builderCalls.append("\n                .withSpecialEffect(\n")
                .append("                        ").append(compRef).append(",\n")
                .append("                        ").append(ctx.emitValue(decoded, 6)).append("\n")
                .append("                )");
    }

    private static void collectPointerIds(JsonElement node, Set<String> out) {
        if (node == null || node.isJsonNull()) return;
        if (node.isJsonObject()) {
            JsonObject obj = node.getAsJsonObject();
            if (obj.has("type") && obj.get("type").isJsonPrimitive()
                    && "enchantment_core:pointer".equals(obj.get("type").getAsString())
                    && obj.has("id") && obj.get("id").isJsonPrimitive()) {
                out.add(obj.get("id").getAsString());
            }
            for (JsonElement child : obj.asMap().values()) {
                collectPointerIds(child, out);
            }
        } else if (node.isJsonArray()) {
            for (JsonElement child : node.getAsJsonArray()) {
                collectPointerIds(child, out);
            }
        }
    }

    private static String emitHolderSetExpr(
            JsonElement element,
            String getterVar,
            String registryRef,
            Identifier registryId,
            String tagsClassFqcn,
            EmitContext ctx
    ) {
        if (element == null || element.isJsonNull()) {
            return getterVar + ".getOrThrow(" + ctx.emitTagKeyExpr(Identifier.withDefaultNamespace("enchantable/weapon"), registryRef, registryId, tagsClassFqcn) + ")";
        }
        if (element.isJsonPrimitive()) {
            String raw = element.getAsString();
            if (raw.startsWith("#")) {
                Identifier id = Identifier.tryParse(raw.substring(1));
                if (id != null) {
                    return getterVar + ".getOrThrow(" + ctx.emitTagKeyExpr(id, registryRef, registryId, tagsClassFqcn) + ")";
                }
                ctx.addImport("net.minecraft.tags.TagKey");
                return getterVar + ".getOrThrow(TagKey.create(" + registryRef + ", Identifier.parse(" + quote(raw.substring(1)) + ")))";
            }
            ctx.addImport("net.minecraft.core.HolderSet");
            Identifier id = Identifier.tryParse(raw);
            String idExpr = id != null ? ctx.emitIdentifier(id) : "Identifier.parse(" + quote(raw) + ")";
            return "HolderSet.direct(" + getterVar + ".getOrThrow(ResourceKey.create(" + registryRef + ", " + idExpr + ")))";
        }
        if (element.isJsonArray()) {
            ctx.addImport("net.minecraft.core.HolderSet");
            JsonArray arr = element.getAsJsonArray();
            List<String> parts = new ArrayList<>();
            for (JsonElement e : arr) {
                if (e.isJsonPrimitive()) {
                    Identifier id = Identifier.tryParse(e.getAsString());
                    String idExpr = id != null ? ctx.emitIdentifier(id) : "Identifier.parse(" + quote(e.getAsString()) + ")";
                    parts.add(getterVar + ".getOrThrow(ResourceKey.create(" + registryRef + ", " + idExpr + "))");
                }
            }
            return "HolderSet.direct(" + String.join(", ", parts) + ")";
        }
        ctx.addImport("net.minecraft.core.HolderSet");
        return "HolderSet.empty()";
    }

    private static String resolveSlotEnumName(String serialized) {
        for (EquipmentSlotGroup g : EquipmentSlotGroup.values()) {
            if (g.getSerializedName().equalsIgnoreCase(serialized)) {
                return g.name();
            }
        }
        return "MAINHAND";
    }

    private static int getInt(JsonObject obj, String key, int def) {
        if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
            try {
                return obj.get(key).getAsInt();
            } catch (Exception ignored) {
            }
        }
        return def;
    }

    public static String quote(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        sb.append('"');
        return sb.toString();
    }

    public static String formatFloat(float f) {
        if (Float.isNaN(f)) return "Float.NaN";
        if (Float.isInfinite(f)) return f > 0 ? "Float.POSITIVE_INFINITY" : "Float.NEGATIVE_INFINITY";
        if (f == (long) f) {
            return String.format(Locale.ROOT, "%.1fF", f);
        }
        return f + "F";
    }

    public static String formatDouble(double d) {
        if (Double.isNaN(d)) return "Double.NaN";
        if (Double.isInfinite(d)) return d > 0 ? "Double.POSITIVE_INFINITY" : "Double.NEGATIVE_INFINITY";
        if (d == (long) d) {
            return String.format(Locale.ROOT, "%.1fD", d);
        }
        return d + "D";
    }

    /**
     * Stateful emission context collecting collision-free sorted imports, tracking required
     * {@code BootstrapContext} registry lookups, and handling tiered value dispatch.
     */
    public static final class EmitContext implements JavaEmitContext {
        public final TreeSet<String> imports = new TreeSet<>();
        private final Map<String, String> simpleNameToFqcn = new HashMap<>();
        public final RegistryAccess registries;
        final boolean inBootstrapContext;

        boolean needEnchantments = false;
        boolean needBlocks = false;
        boolean needEntityTypes = false;
        boolean needDamageTypes = false;
        boolean needFluids = false;

        public EmitContext(RegistryAccess registries) {
            this(registries, false);
        }

        EmitContext(RegistryAccess registries, boolean inBootstrapContext) {
            this.registries = registries;
            this.inBootstrapContext = inBootstrapContext;
        }

        @Override
        public RegistryAccess registries() {
            return this.registries;
        }

        @Override
        public String quote(String value) {
            return JavaDatagenEmitter.quote(value);
        }

        void requireEnchantmentsLookup() {
            if (inBootstrapContext) this.needEnchantments = true;
        }

        void requireBlocksLookup() {
            if (inBootstrapContext) {
                this.needBlocks = true;
                useType(Block.class);
            }
        }

        void requireEntityTypesLookup() {
            if (inBootstrapContext) {
                this.needEntityTypes = true;
                useType(EntityType.class);
            }
        }

        void requireDamageTypesLookup() {
            if (inBootstrapContext) {
                this.needDamageTypes = true;
                useType("net.minecraft.world.damagesource.DamageType");
            }
        }

        void requireFluidsLookup() {
            if (inBootstrapContext) {
                this.needFluids = true;
                useType(Fluid.class);
            }
        }

        public void addImport(String fqcn) {
            if (fqcn == null || fqcn.startsWith("java.lang.") || !fqcn.contains(".")) {
                return;
            }
            String simple = fqcn.substring(fqcn.lastIndexOf('.') + 1);
            String existing = this.simpleNameToFqcn.get(simple);
            if (existing == null) {
                this.simpleNameToFqcn.put(simple, fqcn);
                this.imports.add(fqcn);
            }
        }

        /**
         * Imports {@code fqcn} if its simple name is not already claimed by a different package;
         * otherwise returns the fully-qualified name to prevent import collisions.
         */
        public String useType(String fqcn) {
            if (fqcn == null || !fqcn.contains(".")) {
                return fqcn;
            }
            String simple = fqcn.substring(fqcn.lastIndexOf('.') + 1);
            if (fqcn.startsWith("java.lang.")) {
                return simple;
            }
            String existing = this.simpleNameToFqcn.get(simple);
            if (existing == null) {
                this.simpleNameToFqcn.put(simple, fqcn);
                this.imports.add(fqcn);
                return simple;
            }
            return existing.equals(fqcn) ? simple : fqcn;
        }

        public String useType(Class<?> clazz) {
            if (clazz.isArray()) {
                return useType(clazz.getComponentType()) + "[]";
            }
            if (clazz.isPrimitive()) {
                return clazz.getSimpleName();
            }
            Class<?> enclosing = clazz.getEnclosingClass();
            if (enclosing != null) {
                return useType(enclosing) + "." + clazz.getSimpleName();
            }
            return useType(clazz.getName());
        }

        public String indent(int level) {
            return "    ".repeat(Math.max(0, level));
        }

        public String emitIdentifier(Identifier id) {
            String t = useType("net.minecraft.resources.Identifier");
            if ("minecraft".equals(id.getNamespace())) {
                return t + ".withDefaultNamespace(" + quote(id.getPath()) + ")";
            }
            return t + ".fromNamespaceAndPath(" + quote(id.getNamespace()) + ", " + quote(id.getPath()) + ")";
        }

        String emitEffectComponentRef(Identifier compId) {
            ResolvedField rf = RegistryConstantResolver.findEffectComponent(compId);
            if (rf != null) {
                return useType(rf.ownerClass()) + "." + rf.fieldName();
            }
            String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
            return bi + ".ENCHANTMENT_EFFECT_COMPONENT_TYPE.getValue(" + emitIdentifier(compId) + ")";
        }

        String emitTagKeyExpr(Identifier tagId, String registryRef, String tagsClassFqcn) {
            Identifier registryId = switch (registryRef != null ? registryRef : "") {
                case "Registries.BLOCK" -> Registries.BLOCK.identifier();
                case "Registries.ITEM" -> Registries.ITEM.identifier();
                case "Registries.FLUID" -> Registries.FLUID.identifier();
                case "Registries.ENTITY_TYPE" -> Registries.ENTITY_TYPE.identifier();
                case "Registries.DAMAGE_TYPE" -> Registries.DAMAGE_TYPE.identifier();
                case "Registries.ENCHANTMENT" -> Registries.ENCHANTMENT.identifier();
                default -> null;
            };
            return emitTagKeyExpr(tagId, registryRef, registryId, tagsClassFqcn);
        }

        String emitTagKeyExpr(Identifier tagId, String registryRef, Identifier registryId, String tagsClassFqcn) {
            ResolvedField rf = RegistryConstantResolver.findTag(tagsClassFqcn, registryId, tagId);
            if (rf != null) {
                return useType(rf.ownerClass()) + "." + rf.fieldName();
            }
            String tk = useType("net.minecraft.tags.TagKey");
            addImport("net.minecraft.core.registries.Registries");
            return tk + ".create(" + registryRef + ", " + emitIdentifier(tagId) + ")";
        }

        String emitBlockExpr(Identifier bid) {
            ResolvedField rf = RegistryConstantResolver.findBlock(bid);
            if (rf != null) {
                return useType(rf.ownerClass()) + "." + rf.fieldName();
            }
            String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
            return bi + ".BLOCK.getValue(" + emitIdentifier(bid) + ")";
        }

        String emitItemExpr(Identifier iid) {
            ResolvedField rf = RegistryConstantResolver.findItem(iid);
            if (rf != null) {
                return useType(rf.ownerClass()) + "." + rf.fieldName();
            }
            String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
            return bi + ".ITEM.getValue(" + emitIdentifier(iid) + ")";
        }

        String emitFluidExpr(Identifier fid) {
            ResolvedField rf = RegistryConstantResolver.findFluid(fid);
            if (rf != null) {
                return useType(rf.ownerClass()) + "." + rf.fieldName();
            }
            String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
            return bi + ".FLUID.getValue(" + emitIdentifier(fid) + ")";
        }

        String emitEntityTypeExpr(Identifier eid) {
            ResolvedField rf = RegistryConstantResolver.findEntityType(eid);
            if (rf != null) {
                return useType(rf.ownerClass()) + "." + rf.fieldName();
            }
            String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
            return bi + ".ENTITY_TYPE.getValue(" + emitIdentifier(eid) + ")";
        }

        String emitLevelBasedValueFromJson(JsonElement el, int indentLevel) {
            if (el == null || el.isJsonNull()) return null;
            DataResult<LevelBasedValue> parsed = this.registries != null
                    ? LevelBasedValue.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, this.registries), el)
                    : LevelBasedValue.CODEC.parse(JsonOps.INSTANCE, el);
            if (parsed.result().isPresent()) {
                return emitLevelBasedValue(parsed.result().get(), indentLevel);
            }
            return null;
        }

        JsonElement encodeConditionToJson(LootItemCondition condition) {
            DataResult<JsonElement> res = this.registries != null
                    ? LootItemCondition.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, this.registries), condition)
                    : LootItemCondition.DIRECT_CODEC.encodeStart(JsonOps.INSTANCE, condition);
            return res.result().orElse(new JsonObject());
        }

        @Override
        @SuppressWarnings("unchecked")
        public String emitValue(Object value, int indentLevel) {
            if (value == null) return "null";

            // Custom registered emitters first
            Optional<JavaDatagenRegistry.JavaCodeEmitter<Object>> custom =
                    JavaDatagenRegistry.getEmitter((Class<Object>) value.getClass());
            if (custom.isPresent()) {
                return custom.get().emit(value, this);
            }

            // Primitives / Strings / Enums
            if (value instanceof Boolean b) return Boolean.toString(b);
            if (value instanceof Integer i) return Integer.toString(i);
            if (value instanceof Long l) return l + "L";
            if (value instanceof Float f) return formatFloat(f);
            if (value instanceof Double d) return formatDouble(d);
            if (value instanceof String s) return quote(s);
            if (value instanceof Enum<?> e) {
                return useType(e.getDeclaringClass()) + "." + e.name();
            }
            if (value instanceof Identifier id) {
                return emitIdentifier(id);
            }
            if (value instanceof ResourceKey<?> key) {
                if (Registries.DAMAGE_TYPE.identifier().equals(key.registry())) {
                    ResolvedField rf = RegistryConstantResolver.findDamageTypeKey(key.identifier());
                    if (rf != null) {
                        return useType(rf.ownerClass()) + "." + rf.fieldName();
                    }
                }
                String rk = useType("net.minecraft.resources.ResourceKey");
                String regKeyExpr = emitRegistryKeyExpr(key.registry());
                return rk + ".create(" + regKeyExpr + ", " + emitIdentifier(key.identifier()) + ")";
            }
            if (value instanceof Optional<?> opt) {
                String optType = useType("java.util.Optional");
                if (opt.isEmpty()) return optType + ".empty()";
                return optType + ".of(" + emitValue(opt.get(), indentLevel) + ")";
            }
            if (value instanceof List<?> list) {
                String listType = useType("java.util.List");
                if (list.isEmpty()) return listType + ".of()";
                StringBuilder sb = new StringBuilder(listType).append(".of(");
                if (list.size() <= 3 && list.stream().allMatch(EmitContext::isSimpleInline)) {
                    for (int i = 0; i < list.size(); i++) {
                        if (i > 0) sb.append(", ");
                        sb.append(emitValue(list.get(i), indentLevel));
                    }
                    sb.append(')');
                } else {
                    sb.append('\n');
                    for (int i = 0; i < list.size(); i++) {
                        sb.append(indent(indentLevel + 1)).append(emitValue(list.get(i), indentLevel + 1));
                        if (i < list.size() - 1) sb.append(',');
                        sb.append('\n');
                    }
                    sb.append(indent(indentLevel)).append(')');
                }
                return sb.toString();
            }
            if (value instanceof Set<?> set) {
                String setType = useType("java.util.Set");
                if (set.isEmpty()) return setType + ".of()";
                List<String> parts = new ArrayList<>();
                for (Object o : set) parts.add(emitValue(o, indentLevel));
                return setType + ".of(" + String.join(", ", parts) + ")";
            }
            if (value instanceof Map<?, ?> map) {
                String mapType = useType("java.util.Map");
                if (map.isEmpty()) return mapType + ".of()";
                List<String> parts = new ArrayList<>();
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    parts.add(emitValue(e.getKey(), indentLevel) + ", " + emitValue(e.getValue(), indentLevel));
                }
                return mapType + ".of(" + String.join(", ", parts) + ")";
            }

            // Tier 1: Idiomatic LevelBasedValue
            if (value instanceof LevelBasedValue lbv) {
                return emitLevelBasedValue(lbv, indentLevel);
            }

            // Tier 1: Vanilla Enchantment Effects & Value Providers
            if (value instanceof AllOf.EntityEffects all) {
                return emitAllOf("entityEffects", all.effects(), indentLevel);
            }
            if (value instanceof AllOf.LocationBasedEffects all) {
                return emitAllOf("locationBasedEffects", all.effects(), indentLevel);
            }
            if (value instanceof AllOf.ValueEffects all) {
                return emitAllOf("valueEffects", all.effects(), indentLevel);
            }
            if (value instanceof DamageImmunity) {
                return useType(DamageImmunity.class) + ".INSTANCE";
            }
            if (value instanceof SpawnParticlesEffect.PositionSource ps) {
                return emitPositionSource(ps);
            }
            if (value instanceof SpawnParticlesEffect.VelocitySource vs) {
                return emitVelocitySource(vs);
            }
            if (value instanceof FloatProvider fp) {
                return emitFloatProvider(fp, indentLevel);
            }
            if (value instanceof IntProvider ip) {
                return emitIntProvider(ip, indentLevel);
            }
            if (value instanceof LootItemCondition cond) {
                return LootConditionJavaEmitter.emitConditionBuilder(encodeConditionToJson(cond), this, indentLevel) + ".build()";
            }
            if (value instanceof ContextAwarePredicate cap) {
                return emitContextAwarePredicate(cap, indentLevel);
            }

            // Tier 1: Core Spell Field Math & Geometry
            if (value instanceof SpatialVector sv) {
                return emitSpatialVector(sv, indentLevel);
            }
            if (value instanceof SpellFieldShape shape) {
                return emitShape(shape, indentLevel);
            }
            if (value instanceof DistanceScalingFunction fn) {
                return emitScaling(fn);
            }
            if (value instanceof FieldTopology topo) {
                return emitTopology(topo, indentLevel);
            }
            if (value instanceof SpellFieldVolume vol) {
                return emitVolume(vol, indentLevel);
            }
            if (value instanceof AnchorVisualConfig vis) {
                return emitAnchorVisualConfig(vis, indentLevel);
            }
            if (value instanceof SpellFieldComponent comp) {
                return emitSpellFieldComponent(comp, indentLevel);
            }
            if (value instanceof SummonSpellFieldAnchorEffect anchor) {
                return emitAnchorEffect(anchor, indentLevel);
            }

            // Geometry / BlockState / Worldgen helpers
            if (value instanceof Vec3 v) {
                String t = useType(Vec3.class);
                if (v.x == 0.0 && v.y == 0.0 && v.z == 0.0) return t + ".ZERO";
                return "new " + t + "(" + formatDouble(v.x) + ", " + formatDouble(v.y) + ", " + formatDouble(v.z) + ")";
            }
            if (value instanceof BlockPos bp) {
                String t = useType(BlockPos.class);
                if (bp.getX() == 0 && bp.getY() == 0 && bp.getZ() == 0) return t + ".ZERO";
                return "new " + t + "(" + bp.getX() + ", " + bp.getY() + ", " + bp.getZ() + ")";
            }
            if (value instanceof Vec3i vi) {
                String t = useType(Vec3i.class);
                if (vi.getX() == 0 && vi.getY() == 0 && vi.getZ() == 0) return t + ".ZERO";
                return "new " + t + "(" + vi.getX() + ", " + vi.getY() + ", " + vi.getZ() + ")";
            }
            if (value instanceof BlockState state) {
                Identifier bid = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                return emitBlockExpr(bid) + ".defaultBlockState()";
            }
            if (value instanceof SimpleStateProvider ssp) {
                String t = useType(BlockStateProvider.class);
                DataResult<JsonElement> enc = BlockStateProvider.CODEC.encodeStart(JsonOps.INSTANCE, ssp);
                if (enc.result().isPresent() && enc.result().get().isJsonObject()) {
                    JsonObject o = enc.result().get().getAsJsonObject();
                    if (o.has("state") && o.get("state").isJsonObject()) {
                        JsonObject st = o.getAsJsonObject("state");
                        if (st.has("Name") && st.get("Name").isJsonPrimitive() && !st.has("Properties")) {
                            Identifier bid = Identifier.tryParse(st.get("Name").getAsString());
                            if (bid != null) {
                                return t + ".simple(" + emitBlockExpr(bid) + ")";
                            }
                        }
                    }
                }
                return emitTypedCodecFallback(BlockStateProvider.CODEC, ssp, t + ".CODEC", indentLevel);
            }
            if (value instanceof BlockStateProvider bsp) {
                String t = useType(BlockStateProvider.class);
                return emitTypedCodecFallback(BlockStateProvider.CODEC, bsp, t + ".CODEC", indentLevel);
            }

            // Common Minecraft registry objects & Holders
            if (value instanceof Block block) {
                return emitBlockExpr(BuiltInRegistries.BLOCK.getKey(block));
            }
            if (value instanceof Item item) {
                return emitItemExpr(BuiltInRegistries.ITEM.getKey(item));
            }
            if (value instanceof Fluid fluid) {
                return emitFluidExpr(BuiltInRegistries.FLUID.getKey(fluid));
            }
            if (value instanceof EntityType<?> entityType) {
                return emitEntityTypeExpr(BuiltInRegistries.ENTITY_TYPE.getKey(entityType));
            }
            if (value instanceof SoundEvent sound) {
                Identifier sid = BuiltInRegistries.SOUND_EVENT.getKey(sound);
                if (sid != null) {
                    ResolvedField rf = RegistryConstantResolver.findSoundEvent(sid);
                    if (rf != null && !rf.isHolder()) {
                        return useType(rf.ownerClass()) + "." + rf.fieldName();
                    }
                    String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
                    return bi + ".SOUND_EVENT.getValue(" + emitIdentifier(sid) + ")";
                }
            }
            if (value instanceof Holder<?> holder) {
                return emitHolder(holder);
            }
            if (value instanceof HolderSet<?> holderSet) {
                return emitHolderSet(holderSet);
            }
            if (value instanceof ParticleOptions particle) {
                return emitParticle(particle);
            }

            // Tier 2: Java 25 Record reflection (covers vanilla enchantment effects + all SpellFieldEffect & Enchantment Core records!)
            Class<?> clazz = value.getClass();
            if (clazz.isRecord()) {
                return emitRecord(value, indentLevel);
            }

            // Tier 3: Codec JSON fallback
            return emitCodecFallback(value, indentLevel);
        }

        private String emitAllOf(String factoryMethod, List<?> effects, int indentLevel) {
            String allOfType = useType(AllOf.class);
            if (effects.isEmpty()) {
                return allOfType + "." + factoryMethod + "()";
            }
            StringBuilder sb = new StringBuilder(allOfType).append('.').append(factoryMethod).append("(\n");
            for (int i = 0; i < effects.size(); i++) {
                sb.append(indent(indentLevel + 1)).append(emitValue(effects.get(i), indentLevel + 1));
                if (i < effects.size() - 1) sb.append(',');
                sb.append('\n');
            }
            sb.append(indent(indentLevel)).append(')');
            return sb.toString();
        }

        private String emitPositionSource(SpawnParticlesEffect.PositionSource ps) {
            String t = useType(SpawnParticlesEffect.class);
            String typeName = ps.type().getSerializedName();
            if ("in_bounding_box".equals(typeName)
                    && Math.abs(ps.offset()) < 1e-6F && Math.abs(ps.scale() - 1.0F) < 1e-6F) {
                return t + ".inBoundingBox()";
            }
            if ("entity_position".equals(typeName)
                    && Math.abs(ps.scale() - 1.0F) < 1e-6F) {
                return t + ".entityPosition(" + formatFloat(ps.offset()) + ")";
            }
            return emitRecord(ps, 0);
        }

        private String emitVelocitySource(SpawnParticlesEffect.VelocitySource vs) {
            String t = useType(SpawnParticlesEffect.class);
            if (Math.abs(vs.movementScale()) < 1e-6F) {
                return t + ".fixedVelocity(" + emitFloatProvider(vs.base(), 0) + ")";
            }
            if (vs.base() instanceof ConstantFloat cf) {
                Float val = readFloatProp(cf, "value", "getValue", "minValue", "getMinValue");
                if (val != null && Math.abs(val) < 1e-6F) {
                    return t + ".movementScaled(" + formatFloat(vs.movementScale()) + ")";
                }
            }
            return emitRecord(vs, 0);
        }

        private String emitFloatProvider(FloatProvider fp, int indentLevel) {
            if (fp instanceof ConstantFloat c) {
                Float val = readFloatProp(c, "value", "getValue", "minValue", "getMinValue");
                if (val != null) {
                    return useType(ConstantFloat.class) + ".of(" + formatFloat(val) + ")";
                }
            }
            if (fp instanceof UniformFloat u) {
                Float min = readFloatProp(u, "minInclusive", "minValue", "getMinValue");
                Float max = readFloatProp(u, "maxExclusive", "maxValue", "getMaxValue");
                if (min != null && max != null) {
                    return useType(UniformFloat.class) + ".of(" + formatFloat(min) + ", " + formatFloat(max) + ")";
                }
            }
            if (fp.getClass().isRecord()) {
                return emitRecord(fp, indentLevel);
            }
            return emitCodecFallback(fp, indentLevel);
        }

        private String emitIntProvider(IntProvider ip, int indentLevel) {
            if (ip instanceof ConstantInt c) {
                Integer val = readIntProp(c, "value", "getValue", "minValue", "getMinValue");
                if (val != null) {
                    return useType(ConstantInt.class) + ".of(" + val + ")";
                }
            }
            if (ip instanceof UniformInt u) {
                Integer min = readIntProp(u, "minInclusive", "minValue", "getMinValue");
                Integer max = readIntProp(u, "maxInclusive", "maxValue", "getMaxValue");
                if (min != null && max != null) {
                    return useType(UniformInt.class) + ".of(" + min + ", " + max + ")";
                }
            }
            if (ip instanceof BiasedToBottomInt b) {
                Integer min = readIntProp(b, "minInclusive", "minValue", "getMinValue");
                Integer max = readIntProp(b, "maxInclusive", "maxValue", "getMaxValue");
                if (min != null && max != null) {
                    return useType(BiasedToBottomInt.class) + ".of(" + min + ", " + max + ")";
                }
            }
            if (ip.getClass().isRecord()) {
                return emitRecord(ip, indentLevel);
            }
            return emitCodecFallback(ip, indentLevel);
        }

        private static Float readFloatProp(Object target, String... methodNames) {
            Class<?> cls = target.getClass();
            for (String name : methodNames) {
                try {
                    Object v = cls.getMethod(name).invoke(target);
                    if (v instanceof Number n) return n.floatValue();
                } catch (Throwable ignored) {
                }
            }
            return null;
        }

        private static Integer readIntProp(Object target, String... methodNames) {
            Class<?> cls = target.getClass();
            for (String name : methodNames) {
                try {
                    Object v = cls.getMethod(name).invoke(target);
                    if (v instanceof Number n) return n.intValue();
                } catch (Throwable ignored) {
                }
            }
            return null;
        }

        private String emitContextAwarePredicate(ContextAwarePredicate cap, int indentLevel) {
            DataResult<JsonElement> res = this.registries != null
                    ? ContextAwarePredicate.CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, this.registries), cap)
                    : ContextAwarePredicate.CODEC.encodeStart(JsonOps.INSTANCE, cap);
            if (res.result().isPresent() && res.result().get().isJsonArray()) {
                JsonArray arr = res.result().get().getAsJsonArray();
                String t = useType(ContextAwarePredicate.class);
                if (arr.isEmpty()) {
                    return t + ".create()";
                }
                StringBuilder sb = new StringBuilder(t).append(".create(\n");
                for (int i = 0; i < arr.size(); i++) {
                    sb.append(indent(indentLevel + 1))
                            .append(LootConditionJavaEmitter.emitConditionBuilder(arr.get(i), this, indentLevel + 1))
                            .append(".build()");
                    if (i < arr.size() - 1) sb.append(',');
                    sb.append('\n');
                }
                sb.append(indent(indentLevel)).append(')');
                return sb.toString();
            }
            return emitTypedCodecFallback(ContextAwarePredicate.CODEC, cap, useType(ContextAwarePredicate.class) + ".CODEC", indentLevel);
        }

        private String emitLevelBasedValue(LevelBasedValue lbv, int indentLevel) {
            String lbvType = useType(LevelBasedValue.class);
            if (lbv instanceof LevelBasedValue.Constant c) {
                return lbvType + ".constant(" + formatFloat(c.value()) + ")";
            }
            if (lbv instanceof LevelBasedValue.Linear l) {
                return lbvType + ".perLevel(" + formatFloat(l.base()) + ", " + formatFloat(l.perLevelAboveFirst()) + ")";
            }
            if (lbv instanceof LevelBasedValue.LevelsSquared sq) {
                return "new " + lbvType + ".LevelsSquared(" + formatFloat(sq.added()) + ")";
            }
            if (lbv instanceof LevelBasedValue.Clamped cl) {
                return "new " + lbvType + ".Clamped(" + emitLevelBasedValue(cl.value(), indentLevel) + ", " + formatFloat(cl.min()) + ", " + formatFloat(cl.max()) + ")";
            }
            if (lbv instanceof LevelBasedValue.Lookup lu) {
                return lbvType + ".lookup(" + emitValue(lu.values(), indentLevel) + ", " + emitLevelBasedValue(lu.fallback(), indentLevel) + ")";
            }
            if (lbv instanceof LevelBasedValue.Fraction fr) {
                return "new " + lbvType + ".Fraction(" + emitLevelBasedValue(fr.numerator(), indentLevel) + ", " + emitLevelBasedValue(fr.denominator(), indentLevel) + ")";
            }
            if (lbv instanceof PolynomialValue p) {
                return "new " + useType(PolynomialValue.class) + "("
                        + formatFloat(p.scale()) + ", " + formatFloat(p.power()) + ", "
                        + formatFloat(p.offset()) + ", " + formatFloat(p.levelOffset()) + ")";
            }
            if (lbv instanceof DiminishingReturnsValue d) {
                return "new " + useType(DiminishingReturnsValue.class) + "("
                        + formatFloat(d.base()) + ", " + formatFloat(d.decrement()) + ", " + formatFloat(d.minimum()) + ")";
            }
            if (lbv instanceof PointerValue ptr) {
                return "new " + useType(PointerValue.class) + "(" + quote(ptr.id()) + ", " + emitLevelBasedValue(ptr.value(), indentLevel) + ")";
            }
            if (lbv instanceof NegateValue neg) {
                return "new " + useType(NegateValue.class) + "(" + emitLevelBasedValue(neg.value(), indentLevel) + ")";
            }
            if (lbv.getClass().isRecord()) {
                return emitRecord(lbv, indentLevel);
            }
            return emitTypedCodecFallback(LevelBasedValue.CODEC, lbv, lbvType + ".CODEC", indentLevel);
        }

        private String emitSpatialVector(SpatialVector sv, int indentLevel) {
            String t = useType(SpatialVector.class);
            if (isZeroConstant(sv.x()) && isZeroConstant(sv.y()) && isZeroConstant(sv.z())
                    && isZeroConstant(sv.forward()) && isZeroConstant(sv.up()) && isZeroConstant(sv.right())) {
                return t + ".ZERO";
            }
            return "new " + t + "("
                    + emitLevelBasedValue(sv.x(), indentLevel) + ", "
                    + emitLevelBasedValue(sv.y(), indentLevel) + ", "
                    + emitLevelBasedValue(sv.z(), indentLevel) + ", "
                    + emitLevelBasedValue(sv.forward(), indentLevel) + ", "
                    + emitLevelBasedValue(sv.up(), indentLevel) + ", "
                    + emitLevelBasedValue(sv.right(), indentLevel) + ")";
        }

        private String emitShape(SpellFieldShape shape, int indentLevel) {
            if (shape instanceof CubeShape c) {
                return "new " + useType(CubeShape.class) + "(" + emitLevelBasedValue(c.radius(), indentLevel) + ")";
            }
            if (shape instanceof CuboidShape c) {
                return "new " + useType(CuboidShape.class) + "("
                        + emitLevelBasedValue(c.xRadius(), indentLevel) + ", "
                        + emitLevelBasedValue(c.yRadius(), indentLevel) + ", "
                        + emitLevelBasedValue(c.zRadius(), indentLevel) + ")";
            }
            if (shape instanceof DeepCuboidShape c) {
                return "new " + useType(DeepCuboidShape.class) + "("
                        + emitLevelBasedValue(c.heightWidthRadius(), indentLevel) + ", "
                        + emitLevelBasedValue(c.depthRadius(), indentLevel) + ")";
            }
            if (shape instanceof WideCuboidShape c) {
                return "new " + useType(WideCuboidShape.class) + "("
                        + emitLevelBasedValue(c.heightDepthRadius(), indentLevel) + ", "
                        + emitLevelBasedValue(c.widthRadius(), indentLevel) + ")";
            }
            if (shape.getClass().isRecord()) {
                return emitRecord(shape, indentLevel);
            }
            return emitCodecFallback(shape, indentLevel);
        }

        private String emitScaling(DistanceScalingFunction fn) {
            if (fn instanceof ConstantScalingFunction) {
                return useType(ConstantScalingFunction.class) + ".NONE";
            }
            if (fn instanceof LinearScalingFunction) {
                return "new " + useType(LinearScalingFunction.class) + "()";
            }
            if (fn instanceof PolynomialScalingFunction p) {
                return "new " + useType(PolynomialScalingFunction.class) + "(" + formatFloat(p.degree()) + ")";
            }
            if (fn instanceof ExponentialScalingFunction e) {
                return "new " + useType(ExponentialScalingFunction.class) + "(" + formatFloat(e.decayRate()) + ")";
            }
            if (fn instanceof LogarithmicScalingFunction l) {
                return "new " + useType(LogarithmicScalingFunction.class) + "(" + formatFloat(l.steepness()) + ")";
            }
            if (fn instanceof SigmoidScalingFunction s) {
                return "new " + useType(SigmoidScalingFunction.class) + "(" + formatFloat(s.steepness()) + ", " + formatFloat(s.midpointRatio()) + ")";
            }
            if (fn.getClass().isRecord()) {
                return emitRecord(fn, 0);
            }
            return emitCodecFallback(fn, 0);
        }

        private String emitTopology(FieldTopology topo, int indentLevel) {
            StringBuilder sb = new StringBuilder();
            sb.append("new ").append(useType(FieldTopology.class)).append("()");
            sb.append("\n").append(indent(indentLevel + 1)).append(".withOriginRange(").append(emitLevelBasedValue(topo.originRange(), indentLevel + 1)).append(")");
            if (topo.axialRange().isPresent()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withAxialRange(").append(emitLevelBasedValue(topo.axialRange().get(), indentLevel + 1)).append(")");
            }
            if (topo.radialRange().isPresent()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withRadialRange(").append(emitLevelBasedValue(topo.radialRange().get(), indentLevel + 1)).append(")");
            }
            if (topo.originOffset().isPresent()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withOriginOffset(").append(emitSpatialVector(topo.originOffset().get(), indentLevel + 1)).append(")");
            }
            if (topo.axis().isPresent()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withAxis(").append(emitSpatialVector(topo.axis().get(), indentLevel + 1)).append(")");
            }
            if (!(topo.originScaling() instanceof ConstantScalingFunction)) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withOriginScaling(").append(emitScaling(topo.originScaling())).append(")");
            }
            if (!(topo.axialScaling() instanceof ConstantScalingFunction)) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withAxialScaling(").append(emitScaling(topo.axialScaling())).append(")");
            }
            if (!(topo.radialScaling() instanceof ConstantScalingFunction)) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withRadialScaling(").append(emitScaling(topo.radialScaling())).append(")");
            }
            if (topo.metric() != DistanceMetric.EUCLIDEAN) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withDistanceMetric(").append(useType(DistanceMetric.class)).append('.').append(topo.metric().name()).append(")");
            }
            return sb.toString();
        }

        private String emitVolume(SpellFieldVolume vol, int indentLevel) {
            addImport("java.util.Optional");
            String t = useType(SpellFieldVolume.class);
            StringBuilder sb = new StringBuilder("new ").append(t).append("(\n");
            sb.append(indent(indentLevel + 1)).append(emitValue(vol.shape(), indentLevel + 1)).append(",\n");
            sb.append(indent(indentLevel + 1)).append(emitValue(vol.offset(), indentLevel + 1)).append(",\n");
            sb.append(indent(indentLevel + 1)).append(emitValue(vol.topology(), indentLevel + 1)).append("\n");
            sb.append(indent(indentLevel)).append(')');
            return sb.toString();
        }

        private String emitAnchorVisualConfig(AnchorVisualConfig vis, int indentLevel) {
            return "new " + useType(AnchorVisualConfig.class) + "("
                    + emitValue(vis.texture(), indentLevel) + ", "
                    + emitValue(vis.modelId(), indentLevel) + ", "
                    + formatFloat(vis.scale()) + ", "
                    + vis.frameCount() + ", "
                    + vis.ticksPerFrame() + ", "
                    + String.format(Locale.ROOT, "0x%06X", vis.tint() & 0xFFFFFF) + ")";
        }

        private String emitSpellFieldComponent(SpellFieldComponent comp, int indentLevel) {
            StringBuilder sb = new StringBuilder();
            sb.append(useType(SpellFieldComponent.class)).append(".builder()");
            for (SpellFieldVolume vol : comp.volumes()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".addVolume(").append(emitVolume(vol, indentLevel + 1)).append(")");
            }
            for (SpellFieldEntityEffect e : comp.entityEffects()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".addEntityEffect(").append(emitValue(e, indentLevel + 1)).append(")");
            }
            for (SpellFieldBlockEffect e : comp.blockEffects()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".addBlockEffect(").append(emitValue(e, indentLevel + 1)).append(")");
            }
            for (SpellFieldVolumeEffect e : comp.volumeEffects()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".addVolumeEffect(").append(emitValue(e, indentLevel + 1)).append(")");
            }
            for (SpellFieldVisualEffect e : comp.visualEffects()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".addVisualEffect(").append(emitValue(e, indentLevel + 1)).append(")");
            }
            sb.append("\n").append(indent(indentLevel + 1)).append(".build()");
            return sb.toString();
        }

        private String emitAnchorEffect(SummonSpellFieldAnchorEffect anchor, int indentLevel) {
            StringBuilder sb = new StringBuilder();
            sb.append("new ").append(useType(SummonSpellFieldAnchorEffect.class)).append("()");
            sb.append("\n").append(indent(indentLevel + 1)).append(".withDuration(").append(emitLevelBasedValue(anchor.duration(), indentLevel + 1)).append(")");
            sb.append("\n").append(indent(indentLevel + 1)).append(".withTickRate(").append(emitLevelBasedValue(anchor.tickRate(), indentLevel + 1)).append(")");
            if (!isZeroConstant(anchor.activationDelay())) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withActivationDelay(").append(emitLevelBasedValue(anchor.activationDelay(), indentLevel + 1)).append(")");
            }
            if (!isZeroConstant(anchor.activePhase())) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withActivePhase(").append(emitLevelBasedValue(anchor.activePhase(), indentLevel + 1)).append(")");
            }
            if (!isZeroConstant(anchor.restPhase())) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withRestPhase(").append(emitLevelBasedValue(anchor.restPhase(), indentLevel + 1)).append(")");
            }
            if (anchor.visualConfig().isPresent()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withVisualConfig(").append(emitAnchorVisualConfig(anchor.visualConfig().get(), indentLevel + 1)).append(")");
            }
            if (anchor.useOrigin()) {
                sb.append("\n").append(indent(indentLevel + 1)).append(".withUseOrigin(true)");
            }
            sb.append("\n").append(indent(indentLevel + 1)).append(".withSpellFieldComponent(").append(emitSpellFieldComponent(anchor.spellField(), indentLevel + 1)).append(")");
            return sb.toString();
        }

        private String emitHolder(Holder<?> holder) {
            Optional<? extends ResourceKey<?>> keyOpt = holder.unwrapKey();
            if (keyOpt.isPresent()) {
                ResourceKey<?> key = keyOpt.get();
                Identifier regId = key.registry();
                if (Registries.ATTRIBUTE.identifier().equals(regId)) {
                    ResolvedField rf = RegistryConstantResolver.findAttribute(key.identifier());
                    if (rf != null && rf.isHolder()) {
                        return useType(rf.ownerClass()) + "." + rf.fieldName();
                    }
                    String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
                    return bi + ".ATTRIBUTE.getOrThrow(" + emitValue(key, 0) + ")";
                }
                if (Registries.MOB_EFFECT.identifier().equals(regId)) {
                    ResolvedField rf = RegistryConstantResolver.findMobEffect(key.identifier());
                    if (rf != null && rf.isHolder()) {
                        return useType(rf.ownerClass()) + "." + rf.fieldName();
                    }
                    String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
                    return bi + ".MOB_EFFECT.getOrThrow(" + emitValue(key, 0) + ")";
                }
                if (Registries.SOUND_EVENT.identifier().equals(regId)) {
                    ResolvedField rf = RegistryConstantResolver.findSoundEvent(key.identifier());
                    if (rf != null && rf.isHolder()) {
                        return useType(rf.ownerClass()) + "." + rf.fieldName();
                    }
                    String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
                    return bi + ".SOUND_EVENT.getOrThrow(" + emitValue(key, 0) + ")";
                }
                if (Registries.DAMAGE_TYPE.identifier().equals(regId)) {
                    if (this.inBootstrapContext) {
                        requireDamageTypesLookup();
                        return "damageTypes.getOrThrow(" + emitValue(key, 0) + ")";
                    }
                    return "registries.lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(" + emitValue(key, 0) + ")";
                }
                if (Registries.BLOCK.identifier().equals(regId)) {
                    if (this.inBootstrapContext) {
                        requireBlocksLookup();
                        return "blocks.getOrThrow(" + emitValue(key, 0) + ")";
                    }
                    String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
                    return bi + ".BLOCK.getOrThrow(" + emitValue(key, 0) + ")";
                }
                if (Registries.ENTITY_TYPE.identifier().equals(regId)) {
                    if (this.inBootstrapContext) {
                        requireEntityTypesLookup();
                        return "entityTypes.getOrThrow(" + emitValue(key, 0) + ")";
                    }
                    String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
                    return bi + ".ENTITY_TYPE.getOrThrow(" + emitValue(key, 0) + ")";
                }
                if (Registries.ITEM.identifier().equals(regId)) {
                    if (this.inBootstrapContext) {
                        return "items.getOrThrow(" + emitValue(key, 0) + ")";
                    }
                    String bi = useType("net.minecraft.core.registries.BuiltInRegistries");
                    return bi + ".ITEM.getOrThrow(" + emitValue(key, 0) + ")";
                }
                if (Registries.ENCHANTMENT.identifier().equals(regId) && this.inBootstrapContext) {
                    requireEnchantmentsLookup();
                    return "enchantments.getOrThrow(" + emitValue(key, 0) + ")";
                }
                if (this.inBootstrapContext) {
                    return "context.lookup(" + emitRegistryKeyExpr(regId) + ").getOrThrow(" + emitValue(key, 0) + ")";
                }
                return "registries.lookupOrThrow(" + emitRegistryKeyExpr(regId) + ").getOrThrow(" + emitValue(key, 0) + ")";
            }
            Object inner = holder.value();
            String holderType = useType("net.minecraft.core.Holder");
            return holderType + ".direct(" + emitValue(inner, 0) + ")";
        }

        private String emitHolderSet(HolderSet<?> holderSet) {
            Optional<? extends TagKey<?>> tagOpt = holderSet.unwrapKey();
            if (tagOpt.isPresent()) {
                TagKey<?> tag = tagOpt.get();
                Identifier regId = tag.registry().identifier();
                if (Registries.BLOCK.identifier().equals(regId)) {
                    String tagExpr = emitTagKeyExpr(tag.location(), "Registries.BLOCK", regId, "net.minecraft.tags.BlockTags");
                    if (this.inBootstrapContext) {
                        requireBlocksLookup();
                        return "blocks.getOrThrow(" + tagExpr + ")";
                    }
                    return "registries.lookupOrThrow(Registries.BLOCK).getOrThrow(" + tagExpr + ")";
                }
                if (Registries.ITEM.identifier().equals(regId)) {
                    String tagExpr = emitTagKeyExpr(tag.location(), "Registries.ITEM", regId, "net.minecraft.tags.ItemTags");
                    if (this.inBootstrapContext) {
                        return "items.getOrThrow(" + tagExpr + ")";
                    }
                    return "registries.lookupOrThrow(Registries.ITEM).getOrThrow(" + tagExpr + ")";
                }
                if (Registries.FLUID.identifier().equals(regId)) {
                    String tagExpr = emitTagKeyExpr(tag.location(), "Registries.FLUID", regId, "net.minecraft.tags.FluidTags");
                    if (this.inBootstrapContext) {
                        requireFluidsLookup();
                        return "fluids.getOrThrow(" + tagExpr + ")";
                    }
                    return "registries.lookupOrThrow(Registries.FLUID).getOrThrow(" + tagExpr + ")";
                }
                if (Registries.ENTITY_TYPE.identifier().equals(regId)) {
                    String tagExpr = emitTagKeyExpr(tag.location(), "Registries.ENTITY_TYPE", regId, "net.minecraft.tags.EntityTypeTags");
                    if (this.inBootstrapContext) {
                        requireEntityTypesLookup();
                        return "entityTypes.getOrThrow(" + tagExpr + ")";
                    }
                    return "registries.lookupOrThrow(Registries.ENTITY_TYPE).getOrThrow(" + tagExpr + ")";
                }
                if (Registries.DAMAGE_TYPE.identifier().equals(regId)) {
                    String tagExpr = emitTagKeyExpr(tag.location(), "Registries.DAMAGE_TYPE", regId, "net.minecraft.tags.DamageTypeTags");
                    if (this.inBootstrapContext) {
                        requireDamageTypesLookup();
                        return "damageTypes.getOrThrow(" + tagExpr + ")";
                    }
                    return "registries.lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(" + tagExpr + ")";
                }
                if (Registries.ENCHANTMENT.identifier().equals(regId)) {
                    String tagExpr = emitTagKeyExpr(tag.location(), "Registries.ENCHANTMENT", regId, "net.minecraft.tags.EnchantmentTags");
                    if (this.inBootstrapContext) {
                        requireEnchantmentsLookup();
                        return "enchantments.getOrThrow(" + tagExpr + ")";
                    }
                    return "registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(" + tagExpr + ")";
                }
                String regExpr = emitRegistryKeyExpr(regId);
                String tagExpr = emitTagKeyExpr(tag.location(), regExpr, regId, null);
                if (this.inBootstrapContext) {
                    return "context.lookup(" + regExpr + ").getOrThrow(" + tagExpr + ")";
                }
                return "registries.lookupOrThrow(" + regExpr + ").getOrThrow(" + tagExpr + ")";
            }

            String hsType = useType("net.minecraft.core.HolderSet");
            List<String> parts = new ArrayList<>();
            for (Holder<?> h : holderSet) {
                parts.add(emitHolder(h));
            }
            if (parts.isEmpty()) {
                return hsType + ".empty()";
            }
            return hsType + ".direct(" + String.join(", ", parts) + ")";
        }

        private String emitParticle(ParticleOptions particle) {
            Identifier typeId = BuiltInRegistries.PARTICLE_TYPE.getKey(particle.getType());
            if (typeId != null && "minecraft".equals(typeId.getNamespace()) && particle.getType() == particle) {
                String ptType = useType(ParticleTypes.class);
                String constName = typeId.getPath().toUpperCase(Locale.ROOT);
                try {
                    ParticleTypes.class.getField(constName);
                    return ptType + "." + constName;
                } catch (NoSuchFieldException ignored) {
                }
            }
            return emitTypedCodecFallback(ParticleTypes.CODEC, particle, useType(ParticleTypes.class) + ".CODEC", 0);
        }

        private String emitRecord(Object recordObj, int indentLevel) {
            Class<?> clazz = recordObj.getClass();
            RecordComponent[] components = clazz.getRecordComponents();
            String typeName = useType(clazz);
            if (components.length == 0) {
                return "new " + typeName + "()";
            }
            List<String> args = new ArrayList<>();
            boolean multiLine = components.length > 3;
            for (RecordComponent comp : components) {
                try {
                    Object compVal = comp.getAccessor().invoke(recordObj);
                    String emitted = emitValue(compVal, indentLevel + 1);
                    if (emitted.contains("\n")) multiLine = true;
                    args.add(emitted);
                } catch (Exception e) {
                    return emitCodecFallback(recordObj, indentLevel);
                }
            }
            if (!multiLine) {
                return "new " + typeName + "(" + String.join(", ", args) + ")";
            }
            StringBuilder sb = new StringBuilder("new ").append(typeName).append("(\n");
            for (int i = 0; i < args.size(); i++) {
                sb.append(indent(indentLevel + 1)).append(args.get(i));
                if (i < args.size() - 1) sb.append(',');
                sb.append('\n');
            }
            sb.append(indent(indentLevel)).append(')');
            return sb.toString();
        }

        private String emitCodecFallback(Object value, int indentLevel) {
            if (value instanceof EnchantmentEntityEffect eee) {
                return emitTypedCodecFallback(EnchantmentEntityEffect.CODEC, eee, useType(EnchantmentEntityEffect.class) + ".CODEC", indentLevel);
            }
            if (value instanceof EnchantmentLocationBasedEffect elbe) {
                return emitTypedCodecFallback(EnchantmentLocationBasedEffect.CODEC, elbe, useType(EnchantmentLocationBasedEffect.class) + ".CODEC", indentLevel);
            }
            if (value instanceof EnchantmentValueEffect eve) {
                return emitTypedCodecFallback(EnchantmentValueEffect.CODEC, eve, useType(EnchantmentValueEffect.class) + ".CODEC", indentLevel);
            }
            if (value instanceof net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate bp) {
                String bpType = useType(net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.class);
                return emitTypedCodecFallback(net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.CODEC, bp, bpType + ".CODEC", indentLevel);
            }
            return "/* Unsupported datagen type: " + value.getClass().getName() + " */ null";
        }

        private <T> String emitTypedCodecFallback(Codec<T> codec, T value, String codecExpr, int indentLevel) {
            addImport("com.google.gson.JsonParser");
            addImport("com.mojang.serialization.JsonOps");
            DataResult<JsonElement> res = this.registries != null
                    ? codec.encodeStart(RegistryOps.create(JsonOps.INSTANCE, this.registries), value)
                    : codec.encodeStart(JsonOps.INSTANCE, value);
            String json = res.result().map(DesignStorage.GSON::toJson).orElse("{}");
            String escaped = json.replace("\"\"\"", "\\\"\\\"\\\"");
            return codecExpr + ".parse(JsonOps.INSTANCE, JsonParser.parseString(\"\"\"\n"
                    + escaped + "\n" + indent(indentLevel) + "\"\"\")).getOrThrow()";
        }

        private String emitRegistryKeyExpr(Identifier registryId) {
            String regs = useType("net.minecraft.core.registries.Registries");
            if (Registries.DAMAGE_TYPE.identifier().equals(registryId)) return regs + ".DAMAGE_TYPE";
            if (Registries.MOB_EFFECT.identifier().equals(registryId)) return regs + ".MOB_EFFECT";
            if (Registries.SOUND_EVENT.identifier().equals(registryId)) return regs + ".SOUND_EVENT";
            if (Registries.ATTRIBUTE.identifier().equals(registryId)) return regs + ".ATTRIBUTE";
            if (Registries.ENCHANTMENT.identifier().equals(registryId)) return regs + ".ENCHANTMENT";
            if (Registries.ITEM.identifier().equals(registryId)) return regs + ".ITEM";
            if (Registries.BLOCK.identifier().equals(registryId)) return regs + ".BLOCK";
            if (Registries.FLUID.identifier().equals(registryId)) return regs + ".FLUID";
            if (Registries.ENTITY_TYPE.identifier().equals(registryId)) return regs + ".ENTITY_TYPE";
            String rk = useType("net.minecraft.resources.ResourceKey");
            return rk + ".createRegistryKey(" + emitIdentifier(registryId) + ")";
        }

        private static boolean isZeroConstant(LevelBasedValue v) {
            return v instanceof LevelBasedValue.Constant c && Math.abs(c.value()) < 1e-6F;
        }

        private static boolean isSimpleInline(Object o) {
            return o == null || o instanceof Number || o instanceof Boolean || o instanceof String || o instanceof Enum<?>;
        }
    }
}
