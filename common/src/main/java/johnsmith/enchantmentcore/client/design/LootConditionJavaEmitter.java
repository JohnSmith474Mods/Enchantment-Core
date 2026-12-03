package johnsmith.enchantmentcore.client.design;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import johnsmith.enchantmentcore.client.design.JavaDatagenEmitter.EmitContext;

import net.minecraft.resources.Identifier;

/**
 * Emits idiomatic Mojmap {@code LootItemCondition.Builder} and {@code advancements.criterion.*Predicate.Builder}
 * Java datagen expressions directly from serialized condition JSON, with automatic lossless Codec fallback
 * whenever an unknown condition type or unhandled predicate field is encountered.
 */
final class LootConditionJavaEmitter {

    private LootConditionJavaEmitter() {}

    /**
     * Emits a {@code LootItemCondition.Builder} Java expression for the given JSON condition element.
     */
    static String emitConditionBuilder(JsonElement element, EmitContext ctx, int indent) {
        if (element != null && element.isJsonObject()) {
            String idiomatic = tryEmitConditionBuilder(element.getAsJsonObject(), ctx, indent);
            if (idiomatic != null) {
                return idiomatic;
            }
        }
        return emitConditionFallback(element, ctx, indent);
    }

    private static String tryEmitConditionBuilder(JsonObject obj, EmitContext ctx, int indent) {
        String conditionId = obj.has("type") ? getString(obj, "type") : getString(obj, "condition");
        if (conditionId == null) return null;
        Identifier id = Identifier.tryParse(conditionId);
        if (id == null) return null;
        String canonical = id.toString();

        return switch (canonical) {
            case "minecraft:all_of" -> emitCompositeCondition(obj, "net.minecraft.world.level.storage.loot.predicates.AllOfCondition", "allOf", ctx, indent);
            case "minecraft:any_of" -> emitCompositeCondition(obj, "net.minecraft.world.level.storage.loot.predicates.AnyOfCondition", "anyOf", ctx, indent);
            case "minecraft:inverted" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition", "term")) || !obj.has("term")) yield null;
                String invType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.InvertedLootItemCondition");
                String inner = emitConditionBuilder(obj.get("term"), ctx, indent + 1);
                if (inner.contains("\n")) {
                    yield invType + ".invert(\n" + ctx.indent(indent + 1) + inner + "\n" + ctx.indent(indent) + ")";
                }
                yield invType + ".invert(" + inner + ")";
            }
            case "minecraft:enchantment_active_check" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition", "active")) || !obj.has("active") || !obj.get("active").isJsonPrimitive()) yield null;
                String checkType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.EnchantmentActiveCheck");
                boolean active = obj.get("active").getAsBoolean();
                yield checkType + (active ? ".enchantmentActiveCheck()" : ".enchantmentInactiveCheck()");
            }
            case "minecraft:random_chance" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition", "chance")) || !obj.has("chance")) yield null;
                String chanceType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition");
                JsonElement chanceEl = obj.get("chance");
                if (chanceEl.isJsonPrimitive() && chanceEl.getAsJsonPrimitive().isNumber()) {
                    yield chanceType + ".randomChance(" + JavaDatagenEmitter.formatFloat(chanceEl.getAsFloat()) + ")";
                }
                String providerExpr = tryEmitNumberProvider(chanceEl, ctx, indent);
                if (providerExpr == null) yield null;
                yield chanceType + ".randomChance(" + providerExpr + ")";
            }
            case "minecraft:entity_properties" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition", "entity", "predicate")) || !obj.has("entity")) yield null;
                String targetName = resolveEntityTarget(getString(obj, "entity"));
                if (targetName == null) yield null;
                String condType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.LootItemEntityPropertyCondition");
                String lootContextType = ctx.useType("net.minecraft.world.level.storage.loot.LootContext");
                if (!obj.has("predicate") || (obj.get("predicate").isJsonObject() && obj.getAsJsonObject("predicate").isEmpty())) {
                    yield condType + ".entityPresent(" + lootContextType + ".EntityTarget." + targetName + ")";
                }
                if (!obj.get("predicate").isJsonObject()) yield null;
                String predExpr = tryEmitEntityPredicate(obj.getAsJsonObject("predicate"), ctx, indent + 1);
                if (predExpr == null) yield null;
                if (predExpr.contains("\n")) {
                    yield condType + ".hasProperties(\n"
                            + ctx.indent(indent + 1) + lootContextType + ".EntityTarget." + targetName + ",\n"
                            + ctx.indent(indent + 1) + predExpr + "\n"
                            + ctx.indent(indent) + ")";
                }
                yield condType + ".hasProperties(" + lootContextType + ".EntityTarget." + targetName + ", " + predExpr + ")";
            }
            case "minecraft:damage_source_properties" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition", "predicate")) || !obj.has("predicate") || !obj.get("predicate").isJsonObject()) yield null;
                String predExpr = tryEmitDamageSourcePredicate(obj.getAsJsonObject("predicate"), ctx, indent + 1);
                if (predExpr == null) yield null;
                String condType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.DamageSourceCondition");
                if (predExpr.contains("\n")) {
                    yield condType + ".hasDamageSource(\n" + ctx.indent(indent + 1) + predExpr + "\n" + ctx.indent(indent) + ")";
                }
                yield condType + ".hasDamageSource(" + predExpr + ")";
            }
            case "minecraft:match_tool" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition", "predicate")) || !obj.has("predicate") || !obj.get("predicate").isJsonObject()) yield null;
                String predExpr = tryEmitItemPredicate(obj.getAsJsonObject("predicate"), ctx, indent + 1);
                if (predExpr == null) yield null;
                String condType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.MatchTool");
                yield condType + ".toolMatches(" + predExpr + ")";
            }
            case "minecraft:location_check" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition", "predicate", "offsetX", "offsetY", "offsetZ"))) yield null;
                if (!obj.has("predicate") || !obj.get("predicate").isJsonObject()) yield null;
                String predExpr = tryEmitLocationPredicate(obj.getAsJsonObject("predicate"), ctx, indent + 1);
                if (predExpr == null) yield null;
                String condType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.LocationCheck");
                int ox = getInt(obj, "offsetX", 0);
                int oy = getInt(obj, "offsetY", 0);
                int oz = getInt(obj, "offsetZ", 0);
                if (ox != 0 || oy != 0 || oz != 0) {
                    String posType = ctx.useType("net.minecraft.core.BlockPos");
                    yield condType + ".checkLocation(" + predExpr + ", new " + posType + "(" + ox + ", " + oy + ", " + oz + "))";
                }
                yield condType + ".checkLocation(" + predExpr + ")";
            }
            case "minecraft:weather_check" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition", "raining", "thundering"))) yield null;
                String condType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.WeatherCheck");
                StringBuilder sb = new StringBuilder(condType).append(".weather()");
                if (obj.has("raining") && obj.get("raining").isJsonPrimitive()) {
                    sb.append(".setRaining(").append(obj.get("raining").getAsBoolean()).append(")");
                }
                if (obj.has("thundering") && obj.get("thundering").isJsonPrimitive()) {
                    sb.append(".setThundering(").append(obj.get("thundering").getAsBoolean()).append(")");
                }
                yield sb.toString();
            }
            case "minecraft:killed_by_player" -> {
                if (!hasOnlyKeys(obj, Set.of("type", "condition"))) yield null;
                String condType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition");
                yield condType + ".killedByPlayer()";
            }
            default -> null;
        };
    }

    private static String emitCompositeCondition(JsonObject obj, String fqcn, String method, EmitContext ctx, int indent) {
        if (!hasOnlyKeys(obj, Set.of("type", "condition", "terms")) || !obj.has("terms") || !obj.get("terms").isJsonArray()) {
            return null;
        }
        JsonArray terms = obj.getAsJsonArray("terms");
        String type = ctx.useType(fqcn);
        if (terms.isEmpty()) {
            return type + "." + method + "()";
        }
        StringBuilder sb = new StringBuilder(type).append(".").append(method).append("(\n");
        for (int i = 0; i < terms.size(); i++) {
            sb.append(ctx.indent(indent + 1)).append(emitConditionBuilder(terms.get(i), ctx, indent + 1));
            if (i < terms.size() - 1) sb.append(',');
            sb.append('\n');
        }
        sb.append(ctx.indent(indent)).append(')');
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // Number Providers & LevelBasedValue JSON
    // -------------------------------------------------------------------------

    private static String tryEmitNumberProvider(JsonElement el, EmitContext ctx, int indent) {
        if (el == null || el.isJsonNull()) return null;
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            String t = ctx.useType("net.minecraft.world.level.storage.loot.providers.number.ConstantValue");
            return t + ".exactly(" + JavaDatagenEmitter.formatFloat(el.getAsFloat()) + ")";
        }
        if (!el.isJsonObject()) return null;
        JsonObject obj = el.getAsJsonObject();
        String type = getString(obj, "type");
        if (type == null) return null;
        Identifier id = Identifier.tryParse(type);
        if (id == null) return null;
        return switch (id.toString()) {
            case "minecraft:constant" -> {
                if (!obj.has("value") || !obj.get("value").isJsonPrimitive()) yield null;
                String t = ctx.useType("net.minecraft.world.level.storage.loot.providers.number.ConstantValue");
                yield t + ".exactly(" + JavaDatagenEmitter.formatFloat(obj.get("value").getAsFloat()) + ")";
            }
            case "minecraft:uniform" -> {
                if (!obj.has("min") || !obj.has("max")) yield null;
                if (!obj.get("min").isJsonPrimitive() || !obj.get("max").isJsonPrimitive()) yield null;
                String t = ctx.useType("net.minecraft.world.level.storage.loot.providers.number.UniformGenerator");
                yield t + ".between(" + JavaDatagenEmitter.formatFloat(obj.get("min").getAsFloat())
                        + ", " + JavaDatagenEmitter.formatFloat(obj.get("max").getAsFloat()) + ")";
            }
            case "minecraft:enchantment_level" -> {
                if (!obj.has("amount")) yield null;
                String lbv = ctx.emitLevelBasedValueFromJson(obj.get("amount"), indent);
                if (lbv == null) yield null;
                String t = ctx.useType("net.minecraft.world.level.storage.loot.providers.number.EnchantmentLevelProvider");
                yield t + ".forEnchantmentLevel(" + lbv + ")";
            }
            default -> null;
        };
    }

    // -------------------------------------------------------------------------
    // EntityPredicate.Builder
    // -------------------------------------------------------------------------

    private static final Set<String> SUPPORTED_ENTITY_KEYS = Set.of(
            "minecraft:entity_type", "type",
            "minecraft:distance", "distance",
            "minecraft:movement", "movement",
            "minecraft:periodic_tick", "periodic_tick",
            "minecraft:location", "location",
            "minecraft:stepping_on", "stepping_on",
            "minecraft:movement_affected_by", "movement_affected_by",
            "minecraft:flags", "flags",
            "minecraft:vehicle", "vehicle",
            "minecraft:passenger", "passenger",
            "minecraft:targeted_entity", "targeted_entity",
            "minecraft:team", "team"
    );

    private static JsonElement entityProp(JsonObject obj, String namespacedKey, String legacyKey) {
        if (obj.has(namespacedKey)) return obj.get(namespacedKey);
        return obj.get(legacyKey);
    }

    private static String tryEmitEntityPredicate(JsonObject obj, EmitContext ctx, int indent) {
        if (!hasOnlyKeys(obj, SUPPORTED_ENTITY_KEYS)) {
            return null;
        }
        String entityPred = ctx.useType("net.minecraft.advancements.predicates.EntityPredicate");
        StringBuilder sb = new StringBuilder(entityPred).append(".Builder.entity()");
        int chainCount = obj.size();
        boolean multiLine = chainCount >= 2;
        String sep = multiLine ? "\n" + ctx.indent(indent + 1) : "";

        JsonElement entityTypeEl = entityProp(obj, "minecraft:entity_type", "type");
        if (entityTypeEl != null) {
            String typeArg = tryEmitEntityTypeArg(entityTypeEl, ctx);
            if (typeArg == null) return null;
            sb.append(sep).append(".of(").append(typeArg).append(")");
        }
        JsonElement periodicTickEl = entityProp(obj, "minecraft:periodic_tick", "periodic_tick");
        if (periodicTickEl != null) {
            if (!periodicTickEl.isJsonPrimitive()) return null;
            sb.append(sep).append(".periodicTick(").append(periodicTickEl.getAsInt()).append(")");
        }
        JsonElement teamEl = entityProp(obj, "minecraft:team", "team");
        if (teamEl != null) {
            if (!teamEl.isJsonPrimitive()) return null;
            sb.append(sep).append(".team(").append(JavaDatagenEmitter.quote(teamEl.getAsString())).append(")");
        }
        JsonElement flagsEl = entityProp(obj, "minecraft:flags", "flags");
        if (flagsEl != null) {
            if (!flagsEl.isJsonObject()) return null;
            String flagsExpr = tryEmitEntityFlagsPredicate(flagsEl.getAsJsonObject(), ctx);
            if (flagsExpr == null) return null;
            sb.append(sep).append(".flags(").append(flagsExpr).append(")");
        }
        JsonElement movementEl = entityProp(obj, "minecraft:movement", "movement");
        if (movementEl != null) {
            if (!movementEl.isJsonObject()) return null;
            String moveExpr = tryEmitMovementPredicate(movementEl.getAsJsonObject(), ctx);
            if (moveExpr == null) return null;
            sb.append(sep).append(".moving(").append(moveExpr).append(")");
        }
        JsonElement distanceEl = entityProp(obj, "minecraft:distance", "distance");
        if (distanceEl != null) {
            if (!distanceEl.isJsonObject()) return null;
            String distExpr = tryEmitDistancePredicate(distanceEl.getAsJsonObject(), ctx);
            if (distExpr == null) return null;
            sb.append(sep).append(".distance(").append(distExpr).append(")");
        }
        JsonElement locationEl = entityProp(obj, "minecraft:location", "location");
        if (locationEl != null) {
            if (!locationEl.isJsonObject()) return null;
            String locExpr = tryEmitLocationPredicate(locationEl.getAsJsonObject(), ctx, indent + 1);
            if (locExpr == null) return null;
            sb.append(sep).append(".located(").append(locExpr).append(")");
        }
        JsonElement steppingOnEl = entityProp(obj, "minecraft:stepping_on", "stepping_on");
        if (steppingOnEl != null) {
            if (!steppingOnEl.isJsonObject()) return null;
            String locExpr = tryEmitLocationPredicate(steppingOnEl.getAsJsonObject(), ctx, indent + 1);
            if (locExpr == null) return null;
            sb.append(sep).append(".steppingOn(").append(locExpr).append(")");
        }
        JsonElement movementAffectedByEl = entityProp(obj, "minecraft:movement_affected_by", "movement_affected_by");
        if (movementAffectedByEl != null) {
            if (!movementAffectedByEl.isJsonObject()) return null;
            String locExpr = tryEmitLocationPredicate(movementAffectedByEl.getAsJsonObject(), ctx, indent + 1);
            if (locExpr == null) return null;
            sb.append(sep).append(".movementAffectedBy(").append(locExpr).append(")");
        }
        JsonElement vehicleEl = entityProp(obj, "minecraft:vehicle", "vehicle");
        if (vehicleEl != null) {
            if (!vehicleEl.isJsonObject()) return null;
            String sub = tryEmitEntityPredicate(vehicleEl.getAsJsonObject(), ctx, indent + 1);
            if (sub == null) return null;
            sb.append(sep).append(".vehicle(").append(sub).append(")");
        }
        JsonElement passengerEl = entityProp(obj, "minecraft:passenger", "passenger");
        if (passengerEl != null) {
            if (!passengerEl.isJsonObject()) return null;
            String sub = tryEmitEntityPredicate(passengerEl.getAsJsonObject(), ctx, indent + 1);
            if (sub == null) return null;
            sb.append(sep).append(".passenger(").append(sub).append(")");
        }
        JsonElement targetedEntityEl = entityProp(obj, "minecraft:targeted_entity", "targeted_entity");
        if (targetedEntityEl != null) {
            if (!targetedEntityEl.isJsonObject()) return null;
            String sub = tryEmitEntityPredicate(targetedEntityEl.getAsJsonObject(), ctx, indent + 1);
            if (sub == null) return null;
            sb.append(sep).append(".targetedEntity(").append(sub).append(")");
        }

        return sb.toString();
    }

    private static String tryEmitEntityTypeArg(JsonElement typeEl, EmitContext ctx) {
        if (!typeEl.isJsonPrimitive()) return null;
        String raw = typeEl.getAsString();
        ctx.requireEntityTypesLookup();
        if (raw.startsWith("#")) {
            Identifier tagId = Identifier.tryParse(raw.substring(1));
            if (tagId == null) return null;
            return "entityTypes, " + ctx.emitTagKeyExpr(tagId, "Registries.ENTITY_TYPE", "net.minecraft.tags.EntityTypeTags");
        }
        Identifier eid = Identifier.tryParse(raw);
        if (eid == null) return null;
        return "entityTypes, " + ctx.emitEntityTypeExpr(eid);
    }

    // -------------------------------------------------------------------------
    // EntityFlagsPredicate.Builder
    // -------------------------------------------------------------------------

    private static final Set<String> SUPPORTED_FLAG_KEYS = Set.of(
            "is_on_fire", "is_sneaking", "is_sprinting", "is_swimming", "is_flying",
            "is_baby", "is_on_ground", "is_in_water", "is_fall_flying"
    );

    private static String tryEmitEntityFlagsPredicate(JsonObject obj, EmitContext ctx) {
        if (!hasOnlyKeys(obj, SUPPORTED_FLAG_KEYS)) return null;
        String flagsType = ctx.useType("net.minecraft.advancements.predicates.EntityFlagsPredicate");
        StringBuilder sb = new StringBuilder(flagsType).append(".Builder.flags()");
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            if (!entry.getValue().isJsonPrimitive()) return null;
            boolean val = entry.getValue().getAsBoolean();
            String method = switch (entry.getKey()) {
                case "is_on_fire" -> "setOnFire";
                case "is_sneaking" -> "setCrouching";
                case "is_sprinting" -> "setSprinting";
                case "is_swimming" -> "setSwimming";
                case "is_flying" -> "setIsFlying";
                case "is_baby" -> "setIsBaby";
                case "is_on_ground" -> "setOnGround";
                case "is_in_water" -> "setInWater";
                case "is_fall_flying" -> "setFallFlying";
                default -> null;
            };
            if (method == null) return null;
            sb.append('.').append(method).append('(').append(val).append(')');
        }
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // MovementPredicate & DistancePredicate & MinMaxBounds
    // -------------------------------------------------------------------------

    private static final Set<String> SUPPORTED_MOVEMENT_KEYS = Set.of(
            "x", "y", "z", "speed", "horizontal_speed", "vertical_speed", "fall_distance"
    );

    private static String tryEmitMovementPredicate(JsonObject obj, EmitContext ctx) {
        if (!hasOnlyKeys(obj, SUPPORTED_MOVEMENT_KEYS)) return null;
        String mpType = ctx.useType("net.minecraft.advancements.predicates.MovementPredicate");
        if (obj.size() == 1) {
            if (obj.has("horizontal_speed")) {
                String b = tryEmitDoubleBounds(obj.get("horizontal_speed"), ctx);
                return b != null ? mpType + ".horizontalSpeed(" + b + ")" : null;
            }
            if (obj.has("vertical_speed")) {
                String b = tryEmitDoubleBounds(obj.get("vertical_speed"), ctx);
                return b != null ? mpType + ".verticalSpeed(" + b + ")" : null;
            }
            if (obj.has("speed")) {
                String b = tryEmitDoubleBounds(obj.get("speed"), ctx);
                return b != null ? mpType + ".speed(" + b + ")" : null;
            }
            if (obj.has("fall_distance")) {
                String b = tryEmitDoubleBounds(obj.get("fall_distance"), ctx);
                return b != null ? mpType + ".fallDistance(" + b + ")" : null;
            }
        }
        String x = obj.has("x") ? tryEmitDoubleBounds(obj.get("x"), ctx) : anyDoubles(ctx);
        String y = obj.has("y") ? tryEmitDoubleBounds(obj.get("y"), ctx) : anyDoubles(ctx);
        String z = obj.has("z") ? tryEmitDoubleBounds(obj.get("z"), ctx) : anyDoubles(ctx);
        String speed = obj.has("speed") ? tryEmitDoubleBounds(obj.get("speed"), ctx) : anyDoubles(ctx);
        String hSpeed = obj.has("horizontal_speed") ? tryEmitDoubleBounds(obj.get("horizontal_speed"), ctx) : anyDoubles(ctx);
        String vSpeed = obj.has("vertical_speed") ? tryEmitDoubleBounds(obj.get("vertical_speed"), ctx) : anyDoubles(ctx);
        String fall = obj.has("fall_distance") ? tryEmitDoubleBounds(obj.get("fall_distance"), ctx) : anyDoubles(ctx);
        if (x == null || y == null || z == null || speed == null || hSpeed == null || vSpeed == null || fall == null) {
            return null;
        }
        return "new " + mpType + "(" + x + ", " + y + ", " + z + ", " + speed + ", " + hSpeed + ", " + vSpeed + ", " + fall + ")";
    }

    private static final Set<String> SUPPORTED_DISTANCE_KEYS = Set.of("x", "y", "z", "horizontal", "absolute");

    private static String tryEmitDistancePredicate(JsonObject obj, EmitContext ctx) {
        if (!hasOnlyKeys(obj, SUPPORTED_DISTANCE_KEYS)) return null;
        String dpType = ctx.useType("net.minecraft.advancements.predicates.DistancePredicate");
        if (obj.size() == 1) {
            if (obj.has("horizontal")) {
                String b = tryEmitDoubleBounds(obj.get("horizontal"), ctx);
                return b != null ? dpType + ".horizontal(" + b + ")" : null;
            }
            if (obj.has("y")) {
                String b = tryEmitDoubleBounds(obj.get("y"), ctx);
                return b != null ? dpType + ".vertical(" + b + ")" : null;
            }
            if (obj.has("absolute")) {
                String b = tryEmitDoubleBounds(obj.get("absolute"), ctx);
                return b != null ? dpType + ".absolute(" + b + ")" : null;
            }
        }
        String x = obj.has("x") ? tryEmitDoubleBounds(obj.get("x"), ctx) : anyDoubles(ctx);
        String y = obj.has("y") ? tryEmitDoubleBounds(obj.get("y"), ctx) : anyDoubles(ctx);
        String z = obj.has("z") ? tryEmitDoubleBounds(obj.get("z"), ctx) : anyDoubles(ctx);
        String h = obj.has("horizontal") ? tryEmitDoubleBounds(obj.get("horizontal"), ctx) : anyDoubles(ctx);
        String a = obj.has("absolute") ? tryEmitDoubleBounds(obj.get("absolute"), ctx) : anyDoubles(ctx);
        if (x == null || y == null || z == null || h == null || a == null) return null;
        return "new " + dpType + "(" + x + ", " + y + ", " + z + ", " + h + ", " + a + ")";
    }

    private static String anyDoubles(EmitContext ctx) {
        return ctx.useType("net.minecraft.advancements.predicates.MinMaxBounds") + ".Doubles.ANY";
    }

    private static String tryEmitDoubleBounds(JsonElement el, EmitContext ctx) {
        String mmb = ctx.useType("net.minecraft.advancements.predicates.MinMaxBounds") + ".Doubles";
        if (el == null || el.isJsonNull()) return mmb + ".ANY";
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return mmb + ".exactly(" + JavaDatagenEmitter.formatDouble(el.getAsDouble()) + ")";
        }
        if (!el.isJsonObject()) return null;
        JsonObject obj = el.getAsJsonObject();
        if (!hasOnlyKeys(obj, Set.of("min", "max"))) return null;
        boolean hasMin = obj.has("min") && obj.get("min").isJsonPrimitive();
        boolean hasMax = obj.has("max") && obj.get("max").isJsonPrimitive();
        if (hasMin && hasMax) {
            double min = obj.get("min").getAsDouble();
            double max = obj.get("max").getAsDouble();
            if (Double.compare(min, max) == 0) {
                return mmb + ".exactly(" + JavaDatagenEmitter.formatDouble(min) + ")";
            }
            return mmb + ".between(" + JavaDatagenEmitter.formatDouble(min) + ", " + JavaDatagenEmitter.formatDouble(max) + ")";
        }
        if (hasMin) {
            return mmb + ".atLeast(" + JavaDatagenEmitter.formatDouble(obj.get("min").getAsDouble()) + ")";
        }
        if (hasMax) {
            return mmb + ".atMost(" + JavaDatagenEmitter.formatDouble(obj.get("max").getAsDouble()) + ")";
        }
        return mmb + ".ANY";
    }

    private static String tryEmitIntBounds(JsonElement el, EmitContext ctx) {
        String mmb = ctx.useType("net.minecraft.advancements.predicates.MinMaxBounds") + ".Ints";
        if (el == null || el.isJsonNull()) return mmb + ".ANY";
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return mmb + ".exactly(" + el.getAsInt() + ")";
        }
        if (!el.isJsonObject()) return null;
        JsonObject obj = el.getAsJsonObject();
        if (!hasOnlyKeys(obj, Set.of("min", "max"))) return null;
        boolean hasMin = obj.has("min") && obj.get("min").isJsonPrimitive();
        boolean hasMax = obj.has("max") && obj.get("max").isJsonPrimitive();
        if (hasMin && hasMax) {
            int min = obj.get("min").getAsInt();
            int max = obj.get("max").getAsInt();
            if (min == max) return mmb + ".exactly(" + min + ")";
            return mmb + ".between(" + min + ", " + max + ")";
        }
        if (hasMin) return mmb + ".atLeast(" + obj.get("min").getAsInt() + ")";
        if (hasMax) return mmb + ".atMost(" + obj.get("max").getAsInt() + ")";
        return mmb + ".ANY";
    }

    // -------------------------------------------------------------------------
    // LocationPredicate / BlockPredicate / FluidPredicate
    // -------------------------------------------------------------------------

    private static final Set<String> SUPPORTED_LOCATION_KEYS = Set.of(
            "block", "fluid", "smokey", "can_see_sky", "dimension"
    );

    private static String tryEmitLocationPredicate(JsonObject obj, EmitContext ctx, int indent) {
        if (!hasOnlyKeys(obj, SUPPORTED_LOCATION_KEYS)) return null;
        String locType = ctx.useType("net.minecraft.advancements.predicates.LocationPredicate");
        StringBuilder sb = new StringBuilder(locType).append(".Builder.location()");
        if (obj.has("block")) {
            if (!obj.get("block").isJsonObject()) return null;
            String blockExpr = tryEmitBlockPredicate(obj.getAsJsonObject("block"), ctx);
            if (blockExpr == null) return null;
            sb.append(".setBlock(").append(blockExpr).append(")");
        }
        if (obj.has("fluid")) {
            if (!obj.get("fluid").isJsonObject()) return null;
            String fluidExpr = tryEmitFluidPredicate(obj.getAsJsonObject("fluid"), ctx);
            if (fluidExpr == null) return null;
            sb.append(".setFluid(").append(fluidExpr).append(")");
        }
        if (obj.has("smokey") && obj.get("smokey").isJsonPrimitive()) {
            sb.append(".setSmokey(").append(obj.get("smokey").getAsBoolean()).append(")");
        }
        if (obj.has("can_see_sky") && obj.get("can_see_sky").isJsonPrimitive()) {
            sb.append(".setCanSeeSky(").append(obj.get("can_see_sky").getAsBoolean()).append(")");
        }
        if (obj.has("dimension") && obj.get("dimension").isJsonPrimitive()) {
            Identifier dimId = Identifier.tryParse(obj.get("dimension").getAsString());
            if (dimId == null) return null;
            String rk = ctx.useType("net.minecraft.resources.ResourceKey");
            ctx.addImport("net.minecraft.core.registries.Registries");
            sb.append(".setDimension(").append(rk).append(".create(Registries.DIMENSION, ").append(ctx.emitIdentifier(dimId)).append("))");
        }
        return sb.toString();
    }

    private static String tryEmitBlockPredicate(JsonObject obj, EmitContext ctx) {
        if (!hasOnlyKeys(obj, Set.of("blocks"))) return null;
        String bpType = ctx.useType("net.minecraft.advancements.predicates.BlockPredicate");
        StringBuilder sb = new StringBuilder(bpType).append(".Builder.block()");
        if (obj.has("blocks")) {
            JsonElement blocksEl = obj.get("blocks");
            ctx.requireBlocksLookup();
            if (blocksEl.isJsonPrimitive()) {
                String raw = blocksEl.getAsString();
                if (raw.startsWith("#")) {
                    Identifier tagId = Identifier.tryParse(raw.substring(1));
                    if (tagId == null) return null;
                    sb.append(".of(blocks, ").append(ctx.emitTagKeyExpr(tagId, "Registries.BLOCK", "net.minecraft.tags.BlockTags")).append(")");
                } else {
                    Identifier bid = Identifier.tryParse(raw);
                    if (bid == null) return null;
                    sb.append(".of(blocks, ").append(ctx.emitBlockExpr(bid)).append(")");
                }
            } else if (blocksEl.isJsonArray()) {
                List<String> blockExprs = new ArrayList<>();
                for (JsonElement e : blocksEl.getAsJsonArray()) {
                    if (!e.isJsonPrimitive()) return null;
                    Identifier bid = Identifier.tryParse(e.getAsString());
                    if (bid == null) return null;
                    blockExprs.add(ctx.emitBlockExpr(bid));
                }
                sb.append(".of(blocks, ").append(String.join(", ", blockExprs)).append(")");
            } else {
                return null;
            }
        }
        return sb.toString();
    }

    private static String tryEmitFluidPredicate(JsonObject obj, EmitContext ctx) {
        if (!hasOnlyKeys(obj, Set.of("fluids"))) return null;
        String fpType = ctx.useType("net.minecraft.advancements.predicates.FluidPredicate");
        StringBuilder sb = new StringBuilder(fpType).append(".Builder.fluid()");
        if (obj.has("fluids")) {
            JsonElement fluidsEl = obj.get("fluids");
            if (fluidsEl.isJsonPrimitive()) {
                String raw = fluidsEl.getAsString();
                if (raw.startsWith("#")) {
                    Identifier tagId = Identifier.tryParse(raw.substring(1));
                    if (tagId == null) return null;
                    ctx.requireFluidsLookup();
                    sb.append(".of(fluids.getOrThrow(")
                            .append(ctx.emitTagKeyExpr(tagId, "Registries.FLUID", "net.minecraft.tags.FluidTags"))
                            .append("))");
                } else {
                    Identifier fid = Identifier.tryParse(raw);
                    if (fid == null) return null;
                    sb.append(".of(").append(ctx.emitFluidExpr(fid)).append(")");
                }
            } else {
                return null;
            }
        }
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // DamageSourcePredicate / ItemPredicate
    // -------------------------------------------------------------------------

    private static final Set<String> SUPPORTED_DAMAGE_SOURCE_KEYS = Set.of(
            "tags", "direct_entity", "source_entity", "is_direct"
    );

    private static String tryEmitDamageSourcePredicate(JsonObject obj, EmitContext ctx, int indent) {
        if (!hasOnlyKeys(obj, SUPPORTED_DAMAGE_SOURCE_KEYS)) return null;
        String dspType = ctx.useType("net.minecraft.advancements.predicates.DamageSourcePredicate");
        StringBuilder sb = new StringBuilder(dspType).append(".Builder.damageType()");
        boolean multiLine = obj.size() >= 2 || (obj.has("tags") && obj.get("tags").isJsonArray() && obj.getAsJsonArray("tags").size() >= 2);
        String sep = multiLine ? "\n" + ctx.indent(indent + 1) : "";

        if (obj.has("tags")) {
            if (!obj.get("tags").isJsonArray()) return null;
            String tpType = ctx.useType("net.minecraft.advancements.predicates.TagPredicate");
            for (JsonElement tagEl : obj.getAsJsonArray("tags")) {
                if (!tagEl.isJsonObject()) return null;
                JsonObject tagObj = tagEl.getAsJsonObject();
                String idStr = getString(tagObj, "id");
                if (idStr == null || !tagObj.has("expected") || !tagObj.get("expected").isJsonPrimitive()) return null;
                if (idStr.startsWith("#")) idStr = idStr.substring(1);
                Identifier tagId = Identifier.tryParse(idStr);
                if (tagId == null) return null;
                boolean expected = tagObj.get("expected").getAsBoolean();
                String tagExpr = ctx.emitTagKeyExpr(tagId, "Registries.DAMAGE_TYPE", "net.minecraft.tags.DamageTypeTags");
                sb.append(sep).append(".tag(").append(tpType).append(expected ? ".is(" : ".isNot(").append(tagExpr).append("))");
            }
        }
        if (obj.has("direct_entity")) {
            if (!obj.get("direct_entity").isJsonObject()) return null;
            String sub = tryEmitEntityPredicate(obj.getAsJsonObject("direct_entity"), ctx, indent + 1);
            if (sub == null) return null;
            sb.append(sep).append(".direct(").append(sub).append(")");
        }
        if (obj.has("source_entity")) {
            if (!obj.get("source_entity").isJsonObject()) return null;
            String sub = tryEmitEntityPredicate(obj.getAsJsonObject("source_entity"), ctx, indent + 1);
            if (sub == null) return null;
            sb.append(sep).append(".source(").append(sub).append(")");
        }
        if (obj.has("is_direct")) {
            if (!obj.get("is_direct").isJsonPrimitive()) return null;
            sb.append(sep).append(".isDirect(").append(obj.get("is_direct").getAsBoolean()).append(")");
        }
        return sb.toString();
    }

    private static String tryEmitItemPredicate(JsonObject obj, EmitContext ctx, int indent) {
        if (!hasOnlyKeys(obj, Set.of("items", "count"))) return null;
        String ipType = ctx.useType("net.minecraft.advancements.predicates.ItemPredicate");
        StringBuilder sb = new StringBuilder(ipType).append(".Builder.item()");
        if (obj.has("items")) {
            JsonElement itemsEl = obj.get("items");
            if (itemsEl.isJsonPrimitive()) {
                String raw = itemsEl.getAsString();
                if (raw.startsWith("#")) {
                    Identifier tagId = Identifier.tryParse(raw.substring(1));
                    if (tagId == null) return null;
                    sb.append(".of(items, ").append(ctx.emitTagKeyExpr(tagId, "Registries.ITEM", "net.minecraft.tags.ItemTags")).append(")");
                } else {
                    Identifier iid = Identifier.tryParse(raw);
                    if (iid == null) return null;
                    sb.append(".of(items, ").append(ctx.emitItemExpr(iid)).append(")");
                }
            } else if (itemsEl.isJsonArray()) {
                List<String> itemExprs = new ArrayList<>();
                for (JsonElement e : itemsEl.getAsJsonArray()) {
                    if (!e.isJsonPrimitive()) return null;
                    Identifier iid = Identifier.tryParse(e.getAsString());
                    if (iid == null) return null;
                    itemExprs.add(ctx.emitItemExpr(iid));
                }
                sb.append(".of(items, ").append(String.join(", ", itemExprs)).append(")");
            } else {
                return null;
            }
        }
        if (obj.has("count")) {
            String b = tryEmitIntBounds(obj.get("count"), ctx);
            if (b == null) return null;
            sb.append(".withCount(").append(b).append(")");
        }
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // Tier-3 Fallback
    // -------------------------------------------------------------------------

    private static String emitConditionFallback(JsonElement element, EmitContext ctx, int indent) {
        ctx.addImport("com.google.gson.JsonParser");
        ctx.addImport("com.mojang.serialization.JsonOps");
        String condType = ctx.useType("net.minecraft.world.level.storage.loot.predicates.LootItemCondition");
        String json = element != null ? DesignStorage.GSON.toJson(element) : "{}";
        String escaped = json.replace("\"\"\"", "\\\"\\\"\\\"");
        return "() -> " + condType + ".DIRECT_CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(\"\"\"\n"
                + escaped + "\n" + ctx.indent(indent) + "\"\"\")).getOrThrow()";
    }

    // -------------------------------------------------------------------------
    // Utilities
    // -------------------------------------------------------------------------

    private static String resolveEntityTarget(String serialized) {
        if (serialized == null) return null;
        return switch (serialized.toLowerCase(Locale.ROOT)) {
            case "this" -> "THIS";
            case "attacker" -> "ATTACKER";
            case "direct_attacker" -> "DIRECT_ATTACKER";
            case "attacking_player" -> "ATTACKING_PLAYER";
            case "target_entity" -> "TARGET_ENTITY";
            case "interacting_entity" -> "INTERACTING_ENTITY";
            default -> null;
        };
    }

    private static boolean hasOnlyKeys(JsonObject obj, Set<String> allowed) {
        for (String key : obj.keySet()) {
            if (!allowed.contains(key)) {
                return false;
            }
        }
        return true;
    }

    private static String getString(JsonObject obj, String key) {
        if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
            JsonPrimitive p = obj.getAsJsonPrimitive(key);
            if (p.isString()) return p.getAsString();
        }
        return null;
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
}
