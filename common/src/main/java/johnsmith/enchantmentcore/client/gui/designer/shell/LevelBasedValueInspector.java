package johnsmith.enchantmentcore.client.gui.designer.shell;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry;
import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.api.client.designer.EditorContext;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.InspectorFormBuilder;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;
import johnsmith.enchantmentcore.client.gui.designer.EnchantmentDraftState;
import johnsmith.enchantmentcore.client.gui.designer.builtin.BuiltinDesignerSpecs;

import net.minecraft.client.gui.Font;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.LevelBasedValue;

/**
 * Option 2B dedicated right-pane {@code LevelBasedValue} inspector and compact 1-line summarizer.
 * <p>
 * Inside any parent effect form, a {@code LevelBasedValue} renders as a single clickable summary card.
 * Clicking it drills down via the right-pane breadcrumb into {@link #buildInspector}, where all vanilla,
 * Enchantment Core, and custom {@link DesignerRegistry#registerLevelBasedValue} curve types,
 * {@code enchantment_core:pointer} wrapping, live Lv 1..N readout, and interactive preview slider
 * are edited cleanly without vertical clutter.
 */
public final class LevelBasedValueInspector {

    public static final EditorIcon ICON = EditorIcon.ofItem(Items.EXPERIENCE_BOTTLE);

    private static final List<String> FORMULA_TYPES = List.of(
            "constant",
            "minecraft:linear",
            "minecraft:levels_squared",
            "minecraft:clamped",
            "minecraft:fraction",
            "minecraft:lookup"
    );

    private LevelBasedValueInspector() {}

    /**
     * Returns all selectable formula type IDs: built-in vanilla formulas followed by
     * Enchantment Core and third-party {@code LevelBasedValue} types registered via {@link DesignerRegistry}.
     */
    public static List<String> collectFormulaTypes() {
        BuiltinDesignerSpecs.ensureRegistered();
        List<String> types = new ArrayList<>(FORMULA_TYPES);
        DesignerRegistry.allLevelBasedValues().keySet().stream()
                .sorted(Comparator
                        .<Identifier>comparingInt(id -> Constants.MOD_ID.equals(id.getNamespace()) ? 0 : 1)
                        .thenComparing(Identifier::toString))
                .map(Identifier::toString)
                .filter(id -> !types.contains(id))
                .forEach(types::add);
        return types;
    }

    private static Optional<DesignerRegistry.LevelBasedValueRegistration> lookupCustom(String normalizedType) {
        if (normalizedType == null || normalizedType.isBlank() || "constant".equals(normalizedType)) {
            return Optional.empty();
        }
        BuiltinDesignerSpecs.ensureRegistered();
        Identifier id = Identifier.tryParse(normalizedType);
        return id != null ? DesignerRegistry.getLevelBasedValue(id) : Optional.empty();
    }

    // -------------------------------------------------------------------------
    // Summary & Evaluation
    // -------------------------------------------------------------------------

    /**
     * Produces a crisp single-line summary for Option 2B cards (e.g., {@code "Linear: 0.041 + 0.011/lv • * Ptr: amount"}).
     */
    public static String summarize(JsonElement lbv) {
        if (lbv == null || lbv.isJsonNull()) {
            return "Constant: 0";
        }
        String ptrId = null;
        JsonElement inner = lbv;
        if (lbv instanceof JsonObject obj && isType(obj, "enchantment_core:pointer")) {
            ptrId = getString(obj, "id", "");
            inner = obj.get("value");
        }
        String core = summarizeCore(inner);
        if (ptrId != null) {
            return core + "  •  * Ptr: " + (ptrId.isBlank() ? "<unnamed>" : ptrId);
        }
        return core;
    }

    private static String summarizeCore(JsonElement el) {
        if (el == null || el.isJsonNull()) return "Constant: 0";
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return "Constant: " + fmt(el.getAsDouble());
        }
        if (!(el instanceof JsonObject obj)) {
            return "Custom JSON";
        }
        String type = normalizeType(getString(obj, "type", ""));
        return switch (type) {
            case "minecraft:constant", "constant", "" ->
                    "Constant: " + fmt(getDouble(obj, "value", 0.0));
            case "minecraft:linear" ->
                    "Linear: " + fmt(getDouble(obj, "base", 0.0)) + " + " + fmt(getDouble(obj, "per_level_above_first", 0.0)) + "/lv";
            case "minecraft:levels_squared" ->
                    "Levels² + " + fmt(getDouble(obj, "added", 0.0));
            case "minecraft:clamped" ->
                    "Clamped [" + fmt(getDouble(obj, "min", 0.0)) + ", " + fmt(getDouble(obj, "max", 1.0)) + "] (" + summarize(obj.get("value")) + ")";
            case "minecraft:fraction" ->
                    "(" + summarize(obj.get("numerator")) + ") / (" + summarize(obj.get("denominator")) + ")";
            case "minecraft:lookup" -> {
                int count = obj.has("values") && obj.get("values").isJsonArray() ? obj.getAsJsonArray("values").size() : 0;
                yield "Lookup (" + count + " tiers)";
            }
            case "enchantment_core:configurable_constant" ->
                    "Config Constant (default " + fmt(getDouble(obj, "default_value", 0.0)) + ")";
            case "enchantment_core:configurable_linear" ->
                    "Config Linear (" + fmt(getDouble(obj, "base_default", 0.0)) + " + " + fmt(getDouble(obj, "per_level_default", 0.0)) + "/lv)";
            default -> {
                Optional<DesignerRegistry.LevelBasedValueRegistration> custom = lookupCustom(type);
                if (custom.isPresent()) {
                    String summary = custom.get().spec().summaryFormatter().apply(obj);
                    if (summary != null && !summary.isBlank()) {
                        yield summary;
                    }
                    String display = custom.get().spec().displayName().getString();
                    if (!display.isBlank()) {
                        yield display;
                    }
                }
                if (type.startsWith("enchantment_core:configurable_") || type.equals("enchantment_core:config_aware")) {
                    yield "Configurable: " + shortType(type);
                }
                yield "Custom: " + shortType(type);
            }
        };
    }

    /**
     * Evaluates a JSON {@code LevelBasedValue} at the given enchantment level for live UI preview.
     */
    public static double evaluate(JsonElement el, int level) {
        return evaluateDepth(el, Math.max(1, level), 0);
    }

    private static double evaluateDepth(JsonElement el, int level, int depth) {
        if (depth > 16 || el == null || el.isJsonNull()) return 0.0;
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return el.getAsDouble();
        }
        if (!(el instanceof JsonObject obj)) return 0.0;
        String type = normalizeType(getString(obj, "type", ""));
        return switch (type) {
            case "minecraft:constant", "constant", "" -> getDouble(obj, "value", 0.0);
            case "minecraft:linear" -> getDouble(obj, "base", 0.0) + getDouble(obj, "per_level_above_first", 0.0) * (level - 1);
            case "minecraft:levels_squared" -> (double) level * level + getDouble(obj, "added", 0.0);
            case "minecraft:clamped" -> {
                double min = getDouble(obj, "min", 0.0);
                double max = getDouble(obj, "max", 1.0);
                double v = evaluateDepth(obj.get("value"), level, depth + 1);
                yield Math.clamp(v, Math.min(min, max), Math.max(min, max));
            }
            case "minecraft:fraction" -> {
                double num = evaluateDepth(obj.get("numerator"), level, depth + 1);
                double den = evaluateDepth(obj.get("denominator"), level, depth + 1);
                yield Math.abs(den) < 1e-9 ? 0.0 : num / den;
            }
            case "minecraft:lookup" -> {
                if (obj.has("values") && obj.get("values").isJsonArray()) {
                    JsonArray arr = obj.getAsJsonArray("values");
                    if (level - 1 >= 0 && level - 1 < arr.size() && arr.get(level - 1).isJsonPrimitive()) {
                        yield arr.get(level - 1).getAsDouble();
                    }
                }
                yield evaluateDepth(obj.get("fallback"), level, depth + 1);
            }
            case "enchantment_core:pointer" -> evaluateDepth(obj.get("value"), level, depth + 1);
            case "enchantment_core:configurable_constant" -> getDouble(obj, "default_value", 0.0);
            case "enchantment_core:configurable_linear" ->
                    getDouble(obj, "base_default", 0.0) + getDouble(obj, "per_level_default", 0.0) * (level - 1);
            default -> evaluateCustom(type, obj, level);
        };
    }

    private static double evaluateCustom(String type, JsonObject obj, int level) {
        Optional<DesignerRegistry.LevelBasedValueRegistration> custom = lookupCustom(type);
        if (custom.isPresent() && custom.get().evaluator() != null) {
            try {
                double v = custom.get().evaluator().evaluate(obj, level);
                if (Double.isFinite(v)) {
                    return v;
                }
            } catch (Exception ignored) {
                // Fall back to CODEC evaluation below
            }
        }
        try {
            return LevelBasedValue.CODEC.parse(JsonOps.INSTANCE, obj)
                    .result()
                    .map(v -> {
                        double calc = v.calculate(level);
                        return Double.isFinite(calc) ? calc : 0.0;
                    })
                    .orElse(0.0);
        } catch (Exception ignored) {
            return 0.0;
        }
    }

    // -------------------------------------------------------------------------
    // Dedicated Right-Pane Inspector Builder
    // -------------------------------------------------------------------------

    /**
     * Populates a full right-pane {@link InspectorFormBuilder} for editing the {@code LevelBasedValue}
     * accessed by {@code getter}/{@code setter}.
     */
    public static void buildInspector(
            EditorContext ctx,
            InspectorFormBuilder form,
            Supplier<JsonElement> getter,
            Consumer<JsonElement> setter,
            String fieldLabel
    ) {
        JsonElement raw = getter.get();
        if (raw == null || raw.isJsonNull()) {
            raw = new JsonPrimitive(1.0);
        }

        // Unwrap enchantment_core:pointer wrapper transparently
        boolean isPointer = raw instanceof JsonObject obj && isType(obj, "enchantment_core:pointer");
        String pointerId = isPointer ? getString((JsonObject) raw, "id", "") : "";
        JsonElement inner = isPointer ? ((JsonObject) raw).get("value") : raw;
        if (inner == null || inner.isJsonNull()) {
            inner = new JsonPrimitive(1.0);
        }

        // Helper to write inner value back while preserving pointer wrapper if enabled
        Consumer<JsonElement> setInner = newInner -> {
            JsonElement current = getter.get();
            if (current instanceof JsonObject curObj && isType(curObj, "enchantment_core:pointer")) {
                curObj.add("value", newInner);
                setter.accept(curObj);
            } else {
                setter.accept(newInner);
            }
        };

        Supplier<JsonElement> getInner = () -> {
            JsonElement cur = getter.get();
            if (cur instanceof JsonObject curObj && isType(curObj, "enchantment_core:pointer")) {
                JsonElement v = curObj.get("value");
                return v != null ? v : new JsonPrimitive(1.0);
            }
            return cur != null ? cur : new JsonPrimitive(1.0);
        };

        // 1. Formula Configuration Section
        form.section("Scaling Formula");

        String activeType = detectFormulaType(inner);
        Optional<DesignerRegistry.LevelBasedValueRegistration> customReg = lookupCustom(activeType);
        boolean isKnownCurated = FORMULA_TYPES.contains(activeType) || customReg.isPresent();

        if (!isKnownCurated) {
            form.infoBox(
                    "Advanced / Configurable formula (" + activeType + "). Switch formula below or edit its raw JSON directly.",
                    ValidationSeverity.INFO
            );
        } else if (customReg.isPresent() && !customReg.get().spec().description().getString().isBlank()) {
            form.infoBox(customReg.get().spec().description(), ValidationSeverity.INFO);
        }

        form.enumDropdown(
                "lbv_formula_type",
                "Formula Type",
                "Select how this value scales with enchantment level (vanilla, Enchantment Core, & modded curves).",
                activeType,
                collectFormulaTypes(),
                selected -> {
                    JsonElement converted = createDefaultForType(selected, evaluate(getInner.get(), 1));
                    setInner.accept(converted);
                    ctx.commit("Change " + fieldLabel + " Formula");
                }
        );

        // Formula-specific parameters
        buildFormulaFields(ctx, form, activeType, getInner, setInner, fieldLabel);

        // 2. Description Pointer Wrapper Section
        form.section("Tooltip Description Pointer");

        form.boolToggle(
                "lbv_pointer_toggle",
                "Expose as Pointer",
                "Wraps this value in enchantment_core:pointer so the Description Builder can reference its live evaluated value via {ptr_id}.",
                isPointer,
                "Enabled (* Pointer)",
                "Disabled",
                enabled -> {
                    JsonElement cur = getter.get();
                    if (enabled) {
                        if (!(cur instanceof JsonObject curObj && isType(curObj, "enchantment_core:pointer"))) {
                            JsonObject wrapped = new JsonObject();
                            wrapped.addProperty("type", "enchantment_core:pointer");
                            wrapped.addProperty("id", suggestPointerId(fieldLabel, ctx.existingPointerIds()));
                            wrapped.add("value", cur != null ? cur.deepCopy() : new JsonPrimitive(1.0));
                            setter.accept(wrapped);
                            ctx.commit("Wrap " + fieldLabel + " as Pointer");
                        }
                    } else {
                        if (cur instanceof JsonObject curObj && isType(curObj, "enchantment_core:pointer")) {
                            JsonElement unwrapped = curObj.has("value") ? curObj.get("value").deepCopy() : new JsonPrimitive(1.0);
                            setter.accept(unwrapped);
                            ctx.commit("Unwrap " + fieldLabel + " Pointer");
                        }
                    }
                }
        );

        if (isPointer) {
            JsonObject ptrObj = (JsonObject) raw;
            if (pointerId.isBlank()) {
                form.infoBox("Pointer ID cannot be empty.", ValidationSeverity.ERROR);
            } else if (ctx.existingPointerIds() != null && ctx.existingPointerIds().contains(pointerId)) {
                // Note: existingPointerIds() may contain other pointers; warn cleanly if duplicated
                // Callers exclude the active node's own pointer when populating existingPointerIds()
                form.infoBox("Duplicate pointer ID \"" + pointerId + "\" detected in this enchantment.", ValidationSeverity.WARNING);
            }

            form.textField(
                    "lbv_pointer_id",
                    "Pointer ID",
                    "Identifier referenced in Tooltip Descriptions (e.g. amount, damage_bonus, duration).",
                    pointerId,
                    "e.g. amount",
                    64,
                    List::of,
                    newId -> {
                        ptrObj.addProperty("id", newId.trim());
                        setter.accept(ptrObj);
                        ctx.commitLive("lbv_ptr_id", "Edit Pointer ID", false);
                    }
            );
        }

        // 3. Live Evaluation Preview Section
        form.section("Live Scaling Preview");

        int maxLv = Math.max(1, ctx.maxLevel());
        int previewCap = Math.max(maxLv, 5);
        AtomicInteger previewLv = new AtomicInteger(1);

        // Multi-level readout strip (Lv 1 .. Lv min(5, maxLv))
        int stripCount = Math.min(Math.max(maxLv, 3), 5);
        form.customBlock(28, (gui, font, x, y, w, h, mx, my) -> {
            DesignerTheme.drawPanel(gui, x, y, w, h, DesignerTheme.CARD_INNER_BG);
            int colW = Math.max(24, (w - 8) / stripCount);
            JsonElement cur = getter.get();
            for (int lv = 1; lv <= stripCount; lv++) {
                int cx = x + 4 + (lv - 1) * colW;
                double val = evaluate(cur, lv);
                String header = "Lv " + lv;
                String valStr = fmt(val);
                int valCol = lv <= maxLv ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_MUTED;
                gui.centeredText(font, header, cx + colW / 2, y + 4, DesignerTheme.LABEL_SUBTITLE);
                gui.centeredText(font, DesignerTheme.trimToWidth(font, valStr, colW - 4), cx + colW / 2, y + 15, valCol);
                if (lv < stripCount) {
                    gui.fill(cx + colW, y + 4, cx + colW + 1, y + h - 4, DesignerTheme.PANEL_BORDER_INNER);
                }
            }
        });

        form.previewSlider(
                "lbv_preview_slider",
                "Inspect Level",
                "Drag to inspect the exact evaluated value at any enchantment level.",
                1,
                Math.max(2, previewCap),
                previewLv::get,
                previewLv::set,
                lv -> fmt(evaluate(getter.get(), lv)) + "@Lv" + lv
        );

        // 4. Raw JSON Escape Hatch
        form.actionButton(
                "Advanced JSON",
                "Edit Raw Formula JSON...",
                "Edit the underlying LevelBasedValue JSON directly (supports configurable_* and modded types).",
                () -> {
                    String pretty = DesignStorage.GSON.toJson(getter.get());
                    ctx.openJsonModal(
                            "Edit LevelBasedValue JSON — " + fieldLabel,
                            pretty,
                            text -> EnchantmentDraftState.tryParseJsonElement(text) == null ? "Invalid JSON syntax." : null,
                            applied -> {
                                JsonElement parsed = EnchantmentDraftState.tryParseJsonElement(applied);
                                if (parsed != null) {
                                    setter.accept(parsed);
                                    ctx.commit("Edit " + fieldLabel + " Raw JSON");
                                }
                            }
                    );
                }
        );
    }

    private static void buildFormulaFields(
            EditorContext ctx,
            InspectorFormBuilder form,
            String activeType,
            Supplier<JsonElement> getInner,
            Consumer<JsonElement> setInner,
            String fieldLabel
    ) {
        JsonElement inner = getInner.get();
        switch (activeType) {
            case "constant" -> {
                double val = inner.isJsonPrimitive() ? inner.getAsDouble()
                        : (inner instanceof JsonObject o ? getDouble(o, "value", 0.0) : 0.0);
                form.numberField(
                        "lbv_const_val",
                        "Constant Value",
                        "Fixed numeric value returned at every enchantment level.",
                        val,
                        -1_000_000.0,
                        1_000_000.0,
                        newVal -> {
                            setInner.accept(new JsonPrimitive(newVal));
                            ctx.commitLive("lbv_const", "Edit " + fieldLabel, false);
                        }
                );
            }
            case "minecraft:linear" -> {
                JsonObject obj = ensureObject(inner, "minecraft:linear", setInner);
                form.numberField(obj, "base", "Base (Level 1)",
                        "Value at Enchantment Level 1.", -1_000_000.0, 1_000_000.0, 1.0);
                form.numberField(obj, "per_level_above_first", "Per Level Above First",
                        "Amount added for each level above Level 1: base + per_level * (level - 1).",
                        -1_000_000.0, 1_000_000.0, 1.0);
            }
            case "minecraft:levels_squared" -> {
                JsonObject obj = ensureObject(inner, "minecraft:levels_squared", setInner);
                form.numberField(obj, "added", "Added Offset",
                        "Constant added to level²: (level * level) + added.",
                        -1_000_000.0, 1_000_000.0, 0.0);
            }
            case "minecraft:clamped" -> {
                JsonObject obj = ensureObject(inner, "minecraft:clamped", setInner);
                form.levelBasedValue(obj, "value", "Inner Value",
                        "The formula whose output will be clamped between Min and Max.", 1.0);
                form.numberField(obj, "min", "Minimum Bound",
                        "Lower clamp limit.", -1_000_000.0, 1_000_000.0, 0.0);
                form.numberField(obj, "max", "Maximum Bound",
                        "Upper clamp limit.", -1_000_000.0, 1_000_000.0, 10.0);
            }
            case "minecraft:fraction" -> {
                JsonObject obj = ensureObject(inner, "minecraft:fraction", setInner);
                form.levelBasedValue(obj, "numerator", "Numerator",
                        "Top half of the fraction (numerator / denominator).", 1.0);
                form.levelBasedValue(obj, "denominator", "Denominator",
                        "Bottom half of the fraction (must not evaluate to 0).", 2.0);
            }
            case "minecraft:lookup" -> {
                JsonObject obj = ensureObject(inner, "minecraft:lookup", setInner);
                List<String> currentNums = new ArrayList<>();
                if (obj.has("values") && obj.get("values").isJsonArray()) {
                    for (JsonElement e : obj.getAsJsonArray("values")) {
                        if (e.isJsonPrimitive()) currentNums.add(fmt(e.getAsDouble()));
                    }
                }
                form.stringList(
                        "lbv_lookup_values",
                        "Tier Values (Lv 1, 2, ...)",
                        "Explicit numeric values indexed by enchantment level (index 0 = Lv 1, index 1 = Lv 2, etc.).",
                        currentNums,
                        "Enter number (e.g. 1.5)",
                        List::of,
                        list -> {
                            JsonArray arr = new JsonArray();
                            for (String s : list) {
                                try {
                                    arr.add(Double.parseDouble(s.trim()));
                                } catch (NumberFormatException ignored) {
                                    // skip invalid number entries
                                }
                            }
                            obj.add("values", arr);
                            setInner.accept(obj);
                            ctx.commit("Edit Lookup Values");
                        }
                );
                form.levelBasedValue(obj, "fallback", "Fallback Formula",
                        "Used when the enchantment level exceeds the length of Tier Values.", 1.0);
            }
            default -> {
                Optional<DesignerRegistry.LevelBasedValueRegistration> custom = lookupCustom(activeType);
                if (custom.isPresent()) {
                    JsonObject obj = ensureObject(inner, activeType, setInner);
                    custom.get().spec().editor().accept(new ScopedLbvEditorContext(ctx, obj, setInner), form);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static JsonObject ensureObject(JsonElement el, String type, Consumer<JsonElement> setInner) {
        if (el instanceof JsonObject obj) {
            return obj;
        }
        JsonElement createdEl = createDefaultForType(type, 1.0);
        JsonObject created;
        if (createdEl instanceof JsonObject obj) {
            created = obj;
        } else {
            created = new JsonObject();
            created.addProperty("type", normalizeType(type));
        }
        setInner.accept(created);
        return created;
    }

    public static JsonElement createDefaultForType(String type, double seedValue) {
        String norm = normalizeType(type);
        if ("constant".equals(norm) || "minecraft:constant".equals(norm)) {
            return new JsonPrimitive(seedValue);
        }
        Optional<DesignerRegistry.LevelBasedValueRegistration> custom = lookupCustom(norm);
        if (custom.isPresent()) {
            JsonElement def = custom.get().spec().defaultJsonFactory().get();
            if (def instanceof JsonObject customObj) {
                JsonObject copy = customObj.deepCopy();
                if (!copy.has("type")) {
                    copy.addProperty("type", norm);
                }
                return copy;
            }
            if (def != null && !def.isJsonNull()) {
                return def.deepCopy();
            }
        }
        JsonObject obj = new JsonObject();
        obj.addProperty("type", norm);
        switch (norm) {
            case "minecraft:linear" -> {
                obj.addProperty("base", seedValue);
                obj.addProperty("per_level_above_first", 0.5);
            }
            case "minecraft:levels_squared" -> obj.addProperty("added", 0.0);
            case "minecraft:clamped" -> {
                obj.add("value", new JsonPrimitive(seedValue));
                obj.addProperty("min", 0.0);
                obj.addProperty("max", Math.max(10.0, seedValue * 2.0));
            }
            case "minecraft:fraction" -> {
                obj.add("numerator", new JsonPrimitive(seedValue));
                obj.add("denominator", new JsonPrimitive(2.0));
            }
            case "minecraft:lookup" -> {
                JsonArray arr = new JsonArray();
                arr.add(seedValue);
                arr.add(seedValue * 1.5);
                arr.add(seedValue * 2.0);
                obj.add("values", arr);
                obj.add("fallback", new JsonPrimitive(seedValue * 2.0));
            }
            default -> obj.addProperty("value", seedValue);
        }
        return obj;
    }

    private static String detectFormulaType(JsonElement el) {
        if (el == null || el.isJsonNull() || el.isJsonPrimitive()) {
            return "constant";
        }
        if (el instanceof JsonObject obj) {
            String t = normalizeType(getString(obj, "type", ""));
            if (t.isEmpty() || t.equals("minecraft:constant") || t.equals("constant")) {
                return "constant";
            }
            return t;
        }
        return "constant";
    }

    private static String normalizeType(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if (t.equals("constant")) return "constant";
        return t.contains(":") ? t : "minecraft:" + t;
    }

    private static boolean isType(JsonObject obj, String expected) {
        return expected.equalsIgnoreCase(normalizeType(getString(obj, "type", "")));
    }

    private static String shortType(String full) {
        int idx = full.indexOf(':');
        return idx >= 0 ? full.substring(idx + 1) : full;
    }

    private static String suggestPointerId(String fieldLabel, Set<String> existing) {
        String base = fieldLabel == null ? "value"
                : fieldLabel.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        if (base.isEmpty()) base = "value";
        if (existing == null || !existing.contains(base)) return base;
        for (int i = 2; i < 100; i++) {
            String cand = base + "_" + i;
            if (!existing.contains(cand)) return cand;
        }
        return base + "_ptr";
    }

    private static String getString(JsonObject obj, String key, String def) {
        if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()) {
            return obj.get(key).getAsString();
        }
        return def;
    }

    private static double getDouble(JsonObject obj, String key, double def) {
        if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()) {
            try {
                return obj.get(key).getAsDouble();
            } catch (Exception ignored) {
                return def;
            }
        }
        return def;
    }

    public static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6 && Math.abs(v) < 1e9) {
            return Long.toString(Math.round(v));
        }
        String s = String.format(Locale.ROOT, "%.4f", v);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static final class ScopedLbvEditorContext implements EditorContext {
        private final EditorContext delegate;
        private JsonElement currentElement;
        private final Consumer<JsonElement> setInner;

        private ScopedLbvEditorContext(EditorContext delegate, JsonElement currentElement, Consumer<JsonElement> setInner) {
            this.delegate = delegate;
            this.currentElement = currentElement;
            this.setInner = setInner;
        }

        @Override public Font font() { return this.delegate.font(); }
        @Override public RegistryAccess registryAccess() { return this.delegate.registryAccess(); }
        @Override public String nodePath() { return this.delegate.nodePath() + "/lbv"; }
        @Override public JsonElement element() { return this.currentElement; }
        @Override public int maxLevel() { return this.delegate.maxLevel(); }
        @Override public Identifier targetId() { return this.delegate.targetId(); }
        @Override public Set<String> existingPointerIds() { return this.delegate.existingPointerIds(); }
        @Override public void commit(String actionLabel) { this.delegate.commit(actionLabel); }
        @Override public void commitLive(String coalesceKey, String actionLabel, boolean rebuildLayout) { this.delegate.commitLive(coalesceKey, actionLabel, rebuildLayout); }

        @Override
        public void replaceNodeElement(JsonElement replacement, String actionLabel) {
            this.currentElement = replacement;
            this.setInner.accept(replacement);
            this.delegate.commit(actionLabel);
        }

        @Override public void navigateToPath(String targetNodePath) { this.delegate.navigateToPath(targetNodePath); }

        @Override
        public void drillDown(String childSegmentId, Component title, EditorIcon icon, Component documentation, Consumer<InspectorFormBuilder> editor) {
            this.delegate.drillDown(childSegmentId, title, icon, documentation, editor);
        }

        @Override public void navigateUp() { this.delegate.navigateUp(); }
        @Override public String validationError(String fieldKey) { return this.delegate.validationError(fieldKey); }
        @Override public void showStatus(String message, ValidationSeverity severity) { this.delegate.showStatus(message, severity); }

        @Override
        public void openTextModal(String title, String initialValue, String hint, int maxLen,
                                  List<DesignerSuggestion> suggestions, Consumer<String> onApply) {
            this.delegate.openTextModal(title, initialValue, hint, maxLen, suggestions, onApply);
        }

        @Override
        public void openStringListModal(String title, List<String> initialItems, String addHint,
                                        List<DesignerSuggestion> suggestions, Consumer<List<String>> onApply) {
            this.delegate.openStringListModal(title, initialItems, addHint, suggestions, onApply);
        }

        @Override
        public void openJsonModal(String title, String initialJson, Function<String, String> validator,
                                  Consumer<String> onApply) {
            this.delegate.openJsonModal(title, initialJson, validator, onApply);
        }

        @Override
        public void openDropdown(int width, boolean searchable, String initialQuery,
                                 List<DesignerSuggestion> items, Consumer<DesignerSuggestion> onSelect) {
            this.delegate.openDropdown(width, searchable, initialQuery, items, onSelect);
        }
    }
}
