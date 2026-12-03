package johnsmith.enchantmentcore.client.gui.designer.shell;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

import johnsmith.enchantmentcore.api.client.designer.ChildNodeSpec;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry;
import johnsmith.enchantmentcore.api.client.designer.EditorContext;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.InspectorFormBuilder;
import johnsmith.enchantmentcore.api.client.designer.NodeEditorSpec;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/**
 * Option 4A curated {@code LootItemCondition} ("Requirements") card list and drill-down predicate inspector.
 * <p>
 * Automatically wraps multiple top-level conditions in {@code minecraft:all_of}, unwraps back to a single
 * predicate when reduced to 1, and removes the JSON key when empty. Integrates with
 * {@link DesignerRegistry#getCondition(Identifier)} for third-party modded conditions and provides a
 * Codec-validated Raw JSON escape hatch on every predicate.
 */
public final class RequirementsInspector {

    public static final EditorIcon ICON_FILTER = EditorIcon.ofItem(Items.HOPPER);
    private static final EditorIcon ICON_ENTITY = EditorIcon.ofItem(Items.ARMOR_STAND);
    private static final EditorIcon ICON_DAMAGE = EditorIcon.ofItem(Items.IRON_SWORD);
    private static final EditorIcon ICON_LOCATION = EditorIcon.ofItem(Items.COMPASS);
    private static final EditorIcon ICON_CHANCE = EditorIcon.ofItem(Items.RABBIT_FOOT);
    private static final EditorIcon ICON_WEATHER = EditorIcon.ofItem(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("lightning_rod")));
    private static final EditorIcon ICON_TOOL = EditorIcon.ofItem(Items.DIAMOND_PICKAXE);
    private static final EditorIcon ICON_LOGIC = EditorIcon.ofItem(Items.COMPARATOR);
    private static final EditorIcon ICON_CUSTOM = EditorIcon.ofItem(Items.COMMAND_BLOCK);

    private static final List<String> ENTITY_TARGETS = List.of("this", "attacker", "direct_attacker", "attacking_player");

    private RequirementsInspector() {}

    // -------------------------------------------------------------------------
    // Summary & Icons
    // -------------------------------------------------------------------------

    private static String conditionType(JsonObject obj, String fallback) {
        if (obj.has("type") && obj.get("type").isJsonPrimitive()) {
            return normalizeId(obj.get("type").getAsString());
        }
        return normalizeId(getString(obj, "condition", fallback));
    }

    public static String summarize(JsonElement condEl) {
        if (condEl == null || !condEl.isJsonObject()) return "None (always active)";
        JsonObject obj = condEl.getAsJsonObject();
        String type = conditionType(obj, "");

        Identifier parsedId = Identifier.tryParse(type);
        if (parsedId != null) {
            Optional<NodeEditorSpec> custom = DesignerRegistry.getCondition(parsedId);
            if (custom.isPresent()) {
                return custom.get().summaryFormatter().apply(obj);
            }
        }

        return switch (type) {
            case "minecraft:entity_properties" -> {
                String entity = getString(obj, "entity", "this");
                JsonObject pred = getObj(obj, "predicate");
                List<String> bits = new ArrayList<>();
                if (pred != null) {
                    JsonElement entityType = pred.has("minecraft:entity_type") ? pred.get("minecraft:entity_type") : pred.get("type");
                    if (entityType != null) bits.add("type=" + shortVal(entityType));
                    JsonObject flags = getObj(pred, "minecraft:flags");
                    if (flags == null) flags = getObj(pred, "flags");
                    if (flags != null) {
                        for (String k : flags.keySet()) {
                            if (flags.get(k).isJsonPrimitive()) {
                                bits.add(k + "=" + flags.get(k).getAsBoolean());
                            }
                        }
                    }
                    JsonObject stepping = getObj(pred, "minecraft:stepping_on");
                    if (stepping == null) stepping = getObj(pred, "stepping_on");
                    if (stepping != null && stepping.has("block")) {
                        bits.add("stepping_on=" + shortVal(stepping.get("block")));
                    }
                }
                yield "Entity (" + entity + ")" + (bits.isEmpty() ? "" : ": " + String.join(", ", bits));
            }
            case "minecraft:damage_source_properties" -> {
                JsonObject pred = getObj(obj, "predicate");
                if (pred != null && pred.has("tags") && pred.get("tags").isJsonArray()) {
                    JsonArray tags = pred.getAsJsonArray("tags");
                    List<String> parts = new ArrayList<>();
                    for (JsonElement t : tags) {
                        if (t.isJsonObject()) {
                            JsonObject to = t.getAsJsonObject();
                            boolean exp = getBool(to, "expected", true);
                            String id = getString(to, "id", "");
                            if (!id.isEmpty()) parts.add((exp ? "" : "!") + id);
                        }
                    }
                    if (!parts.isEmpty()) yield "Damage: " + String.join(", ", parts);
                }
                yield "Damage Source Properties";
            }
            case "minecraft:location_check" -> {
                JsonObject pred = getObj(obj, "predicate");
                List<String> bits = new ArrayList<>();
                if (pred != null) {
                    JsonObject blk = getObj(pred, "block");
                    if (blk != null && blk.has("blocks")) bits.add("block=" + shortVal(blk.get("blocks")));
                    if (pred.has("biomes")) bits.add("biome=" + shortVal(pred.get("biomes")));
                    if (pred.has("dimension")) bits.add("dim=" + getString(pred, "dimension", ""));
                }
                yield "Location" + (bits.isEmpty() ? " Check" : ": " + String.join(", ", bits));
            }
            case "minecraft:random_chance" ->
                    "Random Chance (" + LevelBasedValueInspector.fmt(getDouble(obj, "chance", 0.5) * 100.0) + "%)";
            case "minecraft:random_chance_with_enchanted_bonus" ->
                    "Enchanted Chance: " + LevelBasedValueInspector.summarize(obj.get("enchanted_chance"));
            case "minecraft:weather_check" -> {
                List<String> w = new ArrayList<>();
                if (obj.has("raining")) w.add("raining=" + getBool(obj, "raining", true));
                if (obj.has("thundering")) w.add("thundering=" + getBool(obj, "thundering", true));
                yield "Weather" + (w.isEmpty() ? " Check" : ": " + String.join(", ", w));
            }
            case "minecraft:match_tool" -> {
                JsonObject pred = getObj(obj, "predicate");
                String items = pred != null && pred.has("items") ? shortVal(pred.get("items")) : "any";
                yield "Match Tool: " + items;
            }
            case "minecraft:enchantment_active_check" ->
                    "Enchantment Active = " + getBool(obj, "active", true);
            case "minecraft:inverted" ->
                    "NOT (" + summarize(obj.get("term")) + ")";
            case "minecraft:all_of" -> {
                int n = obj.has("terms") && obj.get("terms").isJsonArray() ? obj.getAsJsonArray("terms").size() : 0;
                yield "ALL OF (" + n + " conditions)";
            }
            case "minecraft:any_of" -> {
                int n = obj.has("terms") && obj.get("terms").isJsonArray() ? obj.getAsJsonArray("terms").size() : 0;
                yield "ANY OF (" + n + " conditions)";
            }
            default -> "Predicate: " + shortType(type);
        };
    }

    public static EditorIcon iconForCondition(String rawType) {
        String type = normalizeId(rawType);
        Identifier parsedId = Identifier.tryParse(type);
        if (parsedId != null) {
            Optional<NodeEditorSpec> custom = DesignerRegistry.getCondition(parsedId);
            if (custom.isPresent() && !custom.get().icon().isEmpty()) {
                return custom.get().icon();
            }
        }
        return switch (type) {
            case "minecraft:entity_properties" -> ICON_ENTITY;
            case "minecraft:damage_source_properties" -> ICON_DAMAGE;
            case "minecraft:location_check" -> ICON_LOCATION;
            case "minecraft:random_chance", "minecraft:random_chance_with_enchanted_bonus" -> ICON_CHANCE;
            case "minecraft:weather_check" -> ICON_WEATHER;
            case "minecraft:match_tool" -> ICON_TOOL;
            case "minecraft:inverted", "minecraft:all_of", "minecraft:any_of", "minecraft:enchantment_active_check" -> ICON_LOGIC;
            default -> ICON_CUSTOM;
        };
    }

    // -------------------------------------------------------------------------
    // Top-level Requirements Section Builder (Option 4A)
    // -------------------------------------------------------------------------

    /**
     * Populates a curated Requirements card list backed by {@code parentObj[jsonKey]}.
     */
    public static void buildRequirementsSection(
            EditorContext ctx,
            InspectorFormBuilder form,
            JsonObject parentObj,
            String jsonKey,
            Component label,
            Component tooltip
    ) {
        List<JsonObject> terms = extractTerms(parentObj.get(jsonKey));
        List<ChildNodeSpec> cards = new ArrayList<>();

        for (int i = 0; i < terms.size(); i++) {
            final int idx = i;
            JsonObject cond = terms.get(i);
            String condType = conditionType(cond, "custom");
            String title = displayNameFor(condType);
            String summary = summarize(cond);
            EditorIcon icon = iconForCondition(condType);

            cards.add(ChildNodeSpec.builder("cond_" + idx, title)
                    .summary(summary)
                    .icon(icon)
                    .badge("#" + (idx + 1))
                    .json(cond)
                    .onSelect(() -> openConditionDrillDown(ctx, cond, title, icon, replaced -> {
                        List<JsonObject> latest = extractTerms(parentObj.get(jsonKey));
                        if (idx >= 0 && idx < latest.size()) {
                            latest.set(idx, replaced);
                            writeTerms(parentObj, jsonKey, latest);
                            ctx.commit("Update Requirement");
                        }
                    }))
                    .onMoveUp(idx > 0 ? () -> {
                        List<JsonObject> latest = extractTerms(parentObj.get(jsonKey));
                        if (idx > 0 && idx < latest.size()) {
                            JsonObject moved = latest.remove(idx);
                            latest.add(idx - 1, moved);
                            writeTerms(parentObj, jsonKey, latest);
                            ctx.commit("Reorder Requirement");
                        }
                    } : null)
                    .onMoveDown(idx < terms.size() - 1 ? () -> {
                        List<JsonObject> latest = extractTerms(parentObj.get(jsonKey));
                        if (idx >= 0 && idx < latest.size() - 1) {
                            JsonObject moved = latest.remove(idx);
                            latest.add(idx + 1, moved);
                            writeTerms(parentObj, jsonKey, latest);
                            ctx.commit("Reorder Requirement");
                        }
                    } : null)
                    .onDuplicate(() -> {
                        List<JsonObject> latest = extractTerms(parentObj.get(jsonKey));
                        if (idx >= 0 && idx < latest.size()) {
                            latest.add(idx + 1, latest.get(idx).deepCopy());
                            writeTerms(parentObj, jsonKey, latest);
                            ctx.commit("Duplicate Requirement");
                        }
                    })
                    .onDelete(() -> {
                        List<JsonObject> latest = extractTerms(parentObj.get(jsonKey));
                        if (idx >= 0 && idx < latest.size()) {
                            latest.remove(idx);
                            writeTerms(parentObj, jsonKey, latest);
                            ctx.commit("Remove Requirement");
                        }
                    })
                    .build());
        }

        form.childCardList(
                label != null ? label : Component.literal("Requirements (Conditions)"),
                cards,
                "+ Add Condition ▼",
                () -> openAddConditionPicker(ctx, newCond -> {
                    List<JsonObject> latest = extractTerms(parentObj.get(jsonKey));
                    latest.add(newCond);
                    writeTerms(parentObj, jsonKey, latest);
                    ctx.commit("Add Condition");
                })
        );
    }

    private static void openAddConditionPicker(EditorContext ctx, Consumer<JsonObject> onCreated) {
        List<DesignerSuggestion> presets = new ArrayList<>();
        presets.add(DesignerSuggestion.header("Common Vanilla Predicates"));
        presets.add(preset("minecraft:entity_properties", "Entity Properties", "Check entity type, flags (on fire, sneaking, sprinting), or stepping block"));
        presets.add(preset("minecraft:damage_source_properties", "Damage Source Properties", "Filter by damage type tags (e.g. #minecraft:is_fire, #minecraft:bypasses_armor)"));
        presets.add(preset("minecraft:location_check", "Location / Block Check", "Check block, biome, or dimension at the target location"));
        presets.add(preset("minecraft:random_chance", "Random Chance", "Fixed probability between 0.0 and 1.0"));
        presets.add(preset("minecraft:random_chance_with_enchanted_bonus", "Random Chance (Enchanted Bonus)", "Chance that scales with enchantment level"));
        presets.add(preset("minecraft:weather_check", "Weather Check", "Require raining and/or thundering weather"));
        presets.add(preset("minecraft:match_tool", "Match Tool", "Filter by held tool item or #item_tag"));
        presets.add(preset("minecraft:enchantment_active_check", "Enchantment Active Check", "Whether the enchantment is active on the entity"));

        presets.add(DesignerSuggestion.header("Logical Combinators"));
        presets.add(preset("minecraft:inverted", "Inverted (NOT)", "Negates an inner condition"));
        presets.add(preset("minecraft:all_of", "All Of (AND)", "All child conditions must pass"));
        presets.add(preset("minecraft:any_of", "Any Of (OR)", "At least one child condition must pass"));

        // Include third-party mod-registered conditions
        boolean addedModHeader = false;
        for (var entry : DesignerRegistry.allConditions().entrySet()) {
            String idStr = entry.getKey().toString();
            if (!idStr.startsWith("minecraft:")) {
                if (!addedModHeader) {
                    presets.add(DesignerSuggestion.header("Modded Conditions"));
                    addedModHeader = true;
                }
                NodeEditorSpec spec = entry.getValue();
                presets.add(DesignerSuggestion.entry(idStr, spec.displayName().getString(), idStr, "Modded", null, DesignerTheme.SECTION_HEADER_TEXT));
            }
        }

        presets.add(DesignerSuggestion.header("Advanced"));
        presets.add(preset("__raw_json__", "Custom Raw JSON Predicate...", "Paste or author any vanilla/modded LootItemCondition JSON"));

        ctx.openDropdown(270, true, "", presets, picked -> {
            if ("__raw_json__".equals(picked.value())) {
                String template = "{\n  \"condition\": \"minecraft:random_chance\",\n  \"chance\": 0.25\n}";
                ctx.openJsonModal(
                        "Add Custom Predicate JSON",
                        template,
                        json -> validateConditionJson(ctx, json),
                        applied -> {
                            JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(applied);
                            if (parsed instanceof JsonObject obj) {
                                onCreated.accept(obj);
                            }
                        }
                );
                return;
            }
            onCreated.accept(createDefaultCondition(picked.value()));
        });
    }

    private static DesignerSuggestion preset(String id, String title, String subtitle) {
        return DesignerSuggestion.entry(id, title, subtitle, "Predicates", null, DesignerTheme.LABEL_PRIMARY);
    }

    // -------------------------------------------------------------------------
    // Per-Condition Drill-Down Editor
    // -------------------------------------------------------------------------

    private static void openConditionDrillDown(
            EditorContext ctx,
            JsonObject condObj,
            String title,
            EditorIcon icon,
            Consumer<JsonObject> onReplace
    ) {
        String type = conditionType(condObj, "custom");
        ctx.drillDown(
                "cond_" + shortType(type),
                Component.literal(title),
                icon,
                Component.literal(documentationFor(type)),
                form -> buildConditionEditor(ctx, form, condObj, onReplace)
        );
    }

    public static void buildConditionEditor(
            EditorContext ctx,
            InspectorFormBuilder form,
            JsonObject condObj,
            Consumer<JsonObject> onReplace
    ) {
        String type = conditionType(condObj, "");

        // Check public DesignerRegistry first for modded or overridden conditions
        Identifier parsedId = Identifier.tryParse(type);
        if (parsedId != null) {
            Optional<NodeEditorSpec> registered = DesignerRegistry.getCondition(parsedId);
            if (registered.isPresent()) {
                registered.get().editor().accept(ctx, form);
                addRawConditionFooter(ctx, form, condObj, onReplace);
                return;
            }
        }

        switch (type) {
            case "minecraft:entity_properties" -> {
                form.section("Entity Predicate");
                form.enumDropdown(condObj, "entity", "Target Entity",
                        "Which entity from the loot context is inspected by this condition.",
                        ENTITY_TARGETS, "this");
                JsonObject pred = getOrCreateObj(condObj, "predicate");
                if (pred.has("type") && !pred.has("minecraft:entity_type")) {
                    pred.add("minecraft:entity_type", pred.remove("type"));
                }
                form.registryPicker(pred, "minecraft:entity_type", "Entity Type",
                        "Optional entity ID or #entity_type tag (leave blank to match any entity).",
                        Registries.ENTITY_TYPE, true, "");

                form.section("Entity Flags");
                if (pred.has("flags") && !pred.has("minecraft:flags")) {
                    pred.add("minecraft:flags", pred.remove("flags"));
                }
                JsonObject flags = getOrCreateObj(pred, "minecraft:flags");
                optionalTriStateFlag(ctx, form, flags, "is_on_fire", "Is On Fire");
                optionalTriStateFlag(ctx, form, flags, "is_sneaking", "Is Sneaking");
                optionalTriStateFlag(ctx, form, flags, "is_sprinting", "Is Sprinting");
                optionalTriStateFlag(ctx, form, flags, "is_swimming", "Is Swimming");
                optionalTriStateFlag(ctx, form, flags, "is_on_ground", "Is On Ground");
                optionalTriStateFlag(ctx, form, flags, "is_baby", "Is Baby");

                form.section("Stepping On Block");
                if (pred.has("stepping_on") && !pred.has("minecraft:stepping_on")) {
                    pred.add("minecraft:stepping_on", pred.remove("stepping_on"));
                }
                JsonObject stepping = getObj(pred, "minecraft:stepping_on");
                String currentBlock = "";
                if (stepping != null && stepping.has("block") && stepping.get("block").isJsonObject()) {
                    JsonObject blk = stepping.getAsJsonObject("block");
                    if (blk.has("blocks") && blk.get("blocks").isJsonPrimitive()) {
                        currentBlock = blk.get("blocks").getAsString();
                    }
                }
                form.textField(
                        "cond_stepping_block",
                        "Stepping Block / #Tag",
                        "Optional block ID or #block_tag the entity must be standing on (e.g. #minecraft:soul_speed_blocks).",
                        currentBlock,
                        "e.g. #minecraft:soul_speed_blocks",
                        128,
                        List::of,
                        val -> {
                            String trimmed = val.trim();
                            pred.remove("stepping_on");
                            if (trimmed.isEmpty()) {
                                pred.remove("minecraft:stepping_on");
                            } else {
                                JsonObject st = getOrCreateObj(pred, "minecraft:stepping_on");
                                JsonObject blk = getOrCreateObj(st, "block");
                                blk.addProperty("blocks", trimmed);
                            }
                            ctx.commitLive("cond_step_blk", "Edit Stepping Block", false);
                        }
                );
            }
            case "minecraft:damage_source_properties" -> {
                form.section("Damage Source Filter");
                JsonObject pred = getOrCreateObj(condObj, "predicate");
                form.boolToggle(pred, "is_direct", "Direct Damage Only",
                        "Require direct melee/contact damage rather than indirect projectiles or effects.", false);

                // Damage tags list stored as [{"id": "minecraft:is_fire", "expected": true}]
                List<String> tagStrings = new ArrayList<>();
                if (pred.has("tags") && pred.get("tags").isJsonArray()) {
                    for (JsonElement el : pred.getAsJsonArray("tags")) {
                        if (el.isJsonObject()) {
                            JsonObject to = el.getAsJsonObject();
                            boolean expected = getBool(to, "expected", true);
                            String id = getString(to, "id", "");
                            if (!id.isEmpty()) tagStrings.add((expected ? "" : "!") + id);
                        }
                    }
                }
                form.stringList(
                        "cond_damage_tags",
                        "Damage Type Tags",
                        "Damage type tags required (prefix with '!' to forbid a tag, e.g. !minecraft:bypasses_invulnerability).",
                        tagStrings,
                        "minecraft:is_fire or !minecraft:bypasses_armor",
                        List::of,
                        updated -> {
                            if (updated.isEmpty()) {
                                pred.remove("tags");
                            } else {
                                JsonArray arr = new JsonArray();
                                for (String entry : updated) {
                                    String t = entry.trim();
                                    if (t.isEmpty()) continue;
                                    boolean exp = !t.startsWith("!");
                                    String cleanId = exp ? t : t.substring(1).trim();
                                    if (cleanId.startsWith("#")) cleanId = cleanId.substring(1);
                                    if (!cleanId.isEmpty()) {
                                        JsonObject to = new JsonObject();
                                        to.addProperty("id", "#" + cleanId);
                                        to.addProperty("expected", exp);
                                        arr.add(to);
                                    }
                                }
                                pred.add("tags", arr);
                            }
                            ctx.commit("Edit Damage Source Tags");
                        }
                );
            }
            case "minecraft:location_check" -> {
                form.section("Location Predicate");
                form.boundedInt(condObj, "offsetX", "Offset X",
                        "Horizontal X block offset from the context position.", -16, 16, -256, 256, 0);
                form.boundedInt(condObj, "offsetY", "Offset Y",
                        "Vertical Y block offset from the context position.", -16, 16, -256, 256, 0);
                form.boundedInt(condObj, "offsetZ", "Offset Z",
                        "Horizontal Z block offset from the context position.", -16, 16, -256, 256, 0);

                JsonObject pred = getOrCreateObj(condObj, "predicate");
                JsonObject blockObj = getOrCreateObj(pred, "block");
                form.registryPicker(blockObj, "blocks", "Block / #Tag",
                        "Block ID or #block_tag expected at the checked position.",
                        Registries.BLOCK, true, "");
                form.textField(pred, "dimension", "Dimension",
                        "Optional dimension ID (e.g. minecraft:overworld, minecraft:the_nether).",
                        "minecraft:overworld", 128, "");
                form.textField(pred, "biomes", "Biome / #Tag",
                        "Optional biome ID or #biome_tag.",
                        "minecraft:plains", 128, "");
            }
            case "minecraft:random_chance" -> {
                form.section("Probability");
                form.numberField(condObj, "chance", "Chance (0.0 – 1.0)",
                        "Fixed trigger probability: 0.0 = never, 0.5 = 50%, 1.0 = always.",
                        0.0, 1.0, 0.25);
            }
            case "minecraft:random_chance_with_enchanted_bonus" -> {
                form.section("Enchanted Probability");
                form.numberField(condObj, "unenchanted_chance", "Unenchanted Chance",
                        "Base probability when level is 0 (0.0 to 1.0).", 0.0, 1.0, 0.0);
                form.levelBasedValue(condObj, "enchanted_chance", "Enchanted Chance",
                        "Level-scaled probability formula (0.0 to 1.0).", 0.25);
                form.textField(condObj, "enchantment", "Enchantment ID",
                        "Enchantment used to determine the bonus level (usually this enchantment's ID).",
                        ctx.targetId() != null ? ctx.targetId().toString() : "minecraft:sharpness", 128,
                        ctx.targetId() != null ? ctx.targetId().toString() : "");
            }
            case "minecraft:weather_check" -> {
                form.section("Weather State");
                optionalTriStateFlag(ctx, form, condObj, "raining", "Raining");
                optionalTriStateFlag(ctx, form, condObj, "thundering", "Thundering");
            }
            case "minecraft:match_tool" -> {
                form.section("Held Tool Filter");
                JsonObject pred = getOrCreateObj(condObj, "predicate");
                form.registryPicker(pred, "items", "Tool Item / #Tag",
                        "Item ID or #item_tag the active tool must match.",
                        Registries.ITEM, true, "");
            }
            case "minecraft:enchantment_active_check" -> {
                form.section("Activation Check");
                form.boolToggle(condObj, "active", "Require Active",
                        "When enabled, passes only while the enchantment is actively enabled on the target.", true);
            }
            case "minecraft:inverted" -> {
                form.section("Negated Inner Condition (NOT)");
                buildRequirementsSection(ctx, form, condObj, "term",
                        Component.literal("Inner Condition"),
                        Component.literal("Passes when this inner condition fails."));
            }
            case "minecraft:all_of", "minecraft:any_of" -> {
                boolean isAll = "minecraft:all_of".equals(type);
                form.section(isAll ? "Logical AND — All Terms Must Pass" : "Logical OR — Any Term May Pass");
                buildTermsArraySection(ctx, form, condObj, isAll ? "AND Terms" : "OR Terms");
            }
            default -> {
                form.infoBox(
                        "Custom or complex predicate (" + type + "). Use the Raw Predicate JSON editor below to configure its fields.",
                        ValidationSeverity.INFO
                );
            }
        }

        addRawConditionFooter(ctx, form, condObj, onReplace);
    }

    private static void buildTermsArraySection(EditorContext ctx, InspectorFormBuilder form, JsonObject groupObj, String title) {
        JsonArray termsArr = groupObj.has("terms") && groupObj.get("terms").isJsonArray()
                ? groupObj.getAsJsonArray("terms")
                : new JsonArray();
        groupObj.add("terms", termsArr);

        List<ChildNodeSpec> cards = new ArrayList<>();
        for (int i = 0; i < termsArr.size(); i++) {
            final int idx = i;
            if (!termsArr.get(i).isJsonObject()) continue;
            JsonObject term = termsArr.get(i).getAsJsonObject();
            String t = conditionType(term, "custom");
            String tName = displayNameFor(t);
            EditorIcon icon = iconForCondition(t);

            cards.add(ChildNodeSpec.builder("term_" + idx, tName)
                    .summary(summarize(term))
                    .icon(icon)
                    .badge("#" + (idx + 1))
                    .json(term)
                    .onSelect(() -> openConditionDrillDown(ctx, term, tName, icon, replaced -> {
                        if (idx >= 0 && idx < termsArr.size()) {
                            termsArr.set(idx, replaced);
                            ctx.commit("Update Sub-Condition");
                        }
                    }))
                    .onDelete(() -> {
                        if (idx >= 0 && idx < termsArr.size()) {
                            termsArr.remove(idx);
                            ctx.commit("Remove Sub-Condition");
                        }
                    })
                    .build());
        }

        form.childCardList(
                title,
                cards,
                "+ Add Term ▼",
                () -> openAddConditionPicker(ctx, newCond -> {
                    termsArr.add(newCond);
                    ctx.commit("Add Sub-Condition");
                })
        );
    }

    private static void optionalTriStateFlag(EditorContext ctx, InspectorFormBuilder form, JsonObject obj, String key, String label) {
        String current = !obj.has(key) ? "Any (Ignore)" : (getBool(obj, key, true) ? "True (Required)" : "False (Forbidden)");
        form.enumDropdown(
                "tri_" + key,
                label,
                "Choose whether '" + key + "' must be true, must be false, or is ignored.",
                current,
                List.of("Any (Ignore)", "True (Required)", "False (Forbidden)"),
                choice -> {
                    if (choice.startsWith("Any")) {
                        obj.remove(key);
                    } else {
                        obj.addProperty(key, choice.startsWith("True"));
                    }
                    ctx.commit("Toggle " + label);
                }
        );
    }

    private static void addRawConditionFooter(EditorContext ctx, InspectorFormBuilder form, JsonObject condObj, Consumer<JsonObject> onReplace) {
        form.section("Raw JSON");
        form.actionButton(
                "Predicate JSON",
                "Edit Raw Predicate JSON...",
                "Edit the complete LootItemCondition JSON object with live Codec validation.",
                () -> {
                    String pretty = DesignStorage.GSON.toJson(condObj);
                    ctx.openJsonModal(
                            "Edit Raw Predicate JSON",
                            pretty,
                            text -> validateConditionJson(ctx, text),
                            applied -> {
                                JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(applied);
                                if (parsed instanceof JsonObject replaced) {
                                    onReplace.accept(replaced);
                                }
                            }
                    );
                }
        );
    }

    // -------------------------------------------------------------------------
    // Helpers & Defaults
    // -------------------------------------------------------------------------

    private static String validateConditionJson(EditorContext ctx, String raw) {
        JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(raw);
        if (parsed == null) return "Invalid JSON syntax.";
        if (!parsed.isJsonObject()) return "Predicate must be a JSON object with a \"type\" key.";
        JsonObject obj = parsed.getAsJsonObject();
        boolean hasType = obj.has("type") && obj.get("type").isJsonPrimitive();
        boolean hasLegacyCondition = obj.has("condition") && obj.get("condition").isJsonPrimitive();
        if (!hasType && !hasLegacyCondition) {
            return "Missing required \"type\" string field.";
        }
        if (ctx.registryAccess() != null) {
            var ops = ctx.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            var result = LootItemCondition.DIRECT_CODEC.parse(ops, obj);
            if (result.error().isPresent()) {
                return result.error().get().message();
            }
        }
        return null;
    }

    private static List<JsonObject> extractTerms(JsonElement reqEl) {
        List<JsonObject> out = new ArrayList<>();
        if (reqEl == null || !reqEl.isJsonObject()) return out;
        JsonObject obj = reqEl.getAsJsonObject();
        String type = conditionType(obj, "");
        if ("minecraft:all_of".equals(type) && obj.has("terms") && obj.get("terms").isJsonArray()) {
            for (JsonElement e : obj.getAsJsonArray("terms")) {
                if (e.isJsonObject()) out.add(e.getAsJsonObject());
            }
        } else {
            out.add(obj);
        }
        return out;
    }

    private static void writeTerms(JsonObject parentObj, String jsonKey, List<JsonObject> terms) {
        if (terms.isEmpty()) {
            parentObj.remove(jsonKey);
        } else if (terms.size() == 1) {
            parentObj.add(jsonKey, terms.get(0));
        } else {
            JsonObject allOf = new JsonObject();
            allOf.addProperty("type", "minecraft:all_of");
            JsonArray arr = new JsonArray();
            for (JsonObject t : terms) arr.add(t);
            allOf.add("terms", arr);
            parentObj.add(jsonKey, allOf);
        }
    }

    public static JsonObject createDefaultCondition(String rawType) {
        String type = normalizeId(rawType);
        Identifier id = Identifier.tryParse(type);
        if (id != null) {
            Optional<NodeEditorSpec> custom = DesignerRegistry.getCondition(id);
            if (custom.isPresent()) {
                JsonElement def = custom.get().defaultJsonFactory().get();
                if (def instanceof JsonObject o) return o;
            }
        }

        JsonObject obj = new JsonObject();
        obj.addProperty("type", type);
        switch (type) {
            case "minecraft:entity_properties" -> {
                obj.addProperty("entity", "this");
                obj.add("predicate", new JsonObject());
            }
            case "minecraft:damage_source_properties" -> obj.add("predicate", new JsonObject());
            case "minecraft:location_check" -> obj.add("predicate", new JsonObject());
            case "minecraft:random_chance" -> obj.addProperty("chance", 0.25);
            case "minecraft:random_chance_with_enchanted_bonus" -> {
                obj.addProperty("unenchanted_chance", 0.0);
                obj.add("enchanted_chance", new JsonPrimitive(0.25));
                obj.addProperty("enchantment", "minecraft:sharpness");
            }
            case "minecraft:weather_check" -> obj.addProperty("raining", true);
            case "minecraft:match_tool" -> obj.add("predicate", new JsonObject());
            case "minecraft:enchantment_active_check" -> obj.addProperty("active", true);
            case "minecraft:inverted" -> {
                JsonObject inner = new JsonObject();
                inner.addProperty("type", "minecraft:weather_check");
                inner.addProperty("raining", true);
                obj.add("term", inner);
            }
            case "minecraft:all_of", "minecraft:any_of" -> obj.add("terms", new JsonArray());
            default -> {}
        }
        return obj;
    }

    private static String displayNameFor(String type) {
        return switch (type) {
            case "minecraft:entity_properties" -> "Entity Properties";
            case "minecraft:damage_source_properties" -> "Damage Source Properties";
            case "minecraft:location_check" -> "Location Check";
            case "minecraft:random_chance" -> "Random Chance";
            case "minecraft:random_chance_with_enchanted_bonus" -> "Enchanted Random Chance";
            case "minecraft:weather_check" -> "Weather Check";
            case "minecraft:match_tool" -> "Match Tool";
            case "minecraft:enchantment_active_check" -> "Enchantment Active Check";
            case "minecraft:inverted" -> "Inverted (NOT)";
            case "minecraft:all_of" -> "All Of (AND)";
            case "minecraft:any_of" -> "Any Of (OR)";
            default -> DesignStorage.toPascalCase(shortType(type));
        };
    }

    private static String documentationFor(String type) {
        return switch (type) {
            case "minecraft:entity_properties" ->
                    "Checks entity type, movement/status flags (sneaking, on fire, swimming), or the block the entity is stepping on.";
            case "minecraft:damage_source_properties" ->
                    "Restricts this effect to specific damage sources using vanilla or modded damage type tags.";
            case "minecraft:location_check" ->
                    "Verifies the block, biome, or dimension at the target position (with optional XYZ block offset).";
            case "minecraft:random_chance" ->
                    "Passes randomly with a fixed probability between 0.0 (0%) and 1.0 (100%).";
            case "minecraft:random_chance_with_enchanted_bonus" ->
                    "Passes with a probability that scales dynamically based on the enchantment's active level.";
            case "minecraft:weather_check" ->
                    "Requires the world to be raining and/or thundering for this effect to apply.";
            case "minecraft:match_tool" ->
                    "Requires the held or triggering tool to match a specific item ID or #item_tag.";
            case "minecraft:enchantment_active_check" ->
                    "Checks whether the enchantment is currently active on the evaluated entity.";
            case "minecraft:inverted" ->
                    "Logical NOT: passes only when its nested inner condition fails.";
            case "minecraft:all_of" ->
                    "Logical AND: passes only when every listed term condition succeeds.";
            case "minecraft:any_of" ->
                    "Logical OR: passes when at least one listed term condition succeeds.";
            default ->
                    "LootItemCondition predicate gating when this effect entry executes.";
        };
    }

    private static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String t = raw.trim().toLowerCase(Locale.ROOT);
        return t.contains(":") ? t : "minecraft:" + t;
    }

    private static String shortType(String full) {
        int idx = full.indexOf(':');
        return idx >= 0 ? full.substring(idx + 1) : full;
    }

    private static String shortVal(JsonElement el) {
        if (el == null) return "";
        if (el.isJsonPrimitive()) return el.getAsString();
        if (el.isJsonArray()) return "[" + el.getAsJsonArray().size() + " items]";
        return "{...}";
    }

    private static JsonObject getObj(JsonObject obj, String key) {
        return obj != null && obj.has(key) && obj.get(key).isJsonObject() ? obj.getAsJsonObject(key) : null;
    }

    private static JsonObject getOrCreateObj(JsonObject obj, String key) {
        JsonObject existing = getObj(obj, key);
        if (existing != null) return existing;
        JsonObject created = new JsonObject();
        obj.add(key, created);
        return created;
    }

    private static String getString(JsonObject obj, String key, String def) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : def;
    }

    private static boolean getBool(JsonObject obj, String key, boolean def) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : def;
    }

    private static double getDouble(JsonObject obj, String key, double def) {
        if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()) {
            try { return obj.get(key).getAsDouble(); } catch (Exception ignored) { return def; }
        }
        return def;
    }
}
