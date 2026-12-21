package johnsmith.enchantmentcore.client.gui.designer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry;
import johnsmith.enchantmentcore.api.client.designer.EffectComponentKind;
import johnsmith.enchantmentcore.api.client.designer.NodeEditorSpec;
import johnsmith.enchantmentcore.api.enchantment.spellfield.SpellFieldComponent;
import johnsmith.enchantmentcore.api.enchantment.spellfield.effect.SummonSpellFieldAnchorEffect;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.client.gui.designer.builtin.BuiltinDesignerSpecs;
import johnsmith.enchantmentcore.client.gui.screen.SpellFieldDesignerScreen;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;

/**
 * Mutable transactional view-model for {@link johnsmith.enchantmentcore.client.gui.screen.EnchantmentDesignerScreen}.
 * <p>
 * Decoupled from live registry mutation until explicit save/export, supporting snapshot-based
 * dirty tracking, per-field Revert/Reset, template creation, unified effect component editing,
 * and synchronous real-time validation.
 */
public final class EnchantmentDraftState {

    public static final Identifier SPELL_FIELD_VIRTUAL_ID = Identifier.fromNamespaceAndPath(Constants.MOD_ID, "spell_field");
    public static final Identifier DESCRIPTION_ARGS_ID = Identifier.fromNamespaceAndPath(Constants.MOD_ID, "description_args");

    /**
     * Returns all effect component IDs eligible to host spatial Spell Field bindings, derived
     * dynamically from {@link DesignerRegistry} entries registered with a trigger-capable
     * {@link EffectComponentKind} (ordered with {@code minecraft:*}, then {@code enchantment_core:*},
     * then third-party namespaces alphabetically).
     */
    public static List<String> getSpellFieldTriggers() {
        BuiltinDesignerSpecs.ensureRegistered();
        return DesignerRegistry.allEffectComponentRegistrations().values().stream()
                .filter(reg -> reg.kind().supportsSpellFieldTrigger())
                .map(DesignerRegistry.EffectComponentRegistration::id)
                .sorted(Comparator
                        .<Identifier>comparingInt(id -> switch (id.getNamespace()) {
                            case "minecraft" -> 0;
                            case Constants.MOD_ID -> 1;
                            default -> 2;
                        })
                        .thenComparing(Identifier::toString))
                .map(Identifier::toString)
                .toList();
    }

    /**
     * Returns {@code true} if the given effect component ID can host Spell Field trigger bindings.
     */
    public static boolean isSpellFieldTrigger(Identifier componentId) {
        if (componentId == null) return false;
        BuiltinDesignerSpecs.ensureRegistered();
        return DesignerRegistry.getEffectComponentKind(componentId).supportsSpellFieldTrigger();
    }

    public enum Template {
        BLANK("Blank"),
        ARMOR_ATTRIBUTE_PASSIVE("Armor Attribute Passive"),
        WEAPON_POST_ATTACK("Weapon Post-Attack"),
        SPELL_FIELD_TRIGGER("Spell Field Trigger");

        public final String label;

        Template(String label) {
            this.label = label;
        }
    }

    public enum Severity {
        ERROR,
        WARNING
    }

    public record ValidationIssue(Severity severity, String fieldKey, String message) {}

    public static final class SpellFieldBinding {
        public String triggerId;
        public String enchantedTarget = "attacker";
        public String affectedTarget = "victim";
        public String libraryFieldId = "";
        public EnchantmentEntityEffect effect;

        public SpellFieldBinding(String triggerId, EnchantmentEntityEffect effect) {
            this.triggerId = triggerId;
            this.effect = effect;
        }

        public SpellFieldBinding copy() {
            SpellFieldBinding b = new SpellFieldBinding(this.triggerId, this.effect);
            b.enchantedTarget = this.enchantedTarget;
            b.affectedTarget = this.affectedTarget;
            b.libraryFieldId = this.libraryFieldId;
            return b;
        }
    }

    public static final class EffectComponentEntry {
        public final Identifier componentId;
        public JsonElement rawValue;
        public final List<SpellFieldBinding> spellFields = new ArrayList<>();
        public boolean collapsed = false;
        public boolean rawJsonMode = false;
        public String rawJsonText = null;
        public String rawJsonError = null;

        public EffectComponentEntry(Identifier componentId, JsonElement rawValue) {
            this.componentId = componentId;
            this.rawValue = rawValue != null ? rawValue.deepCopy() : new JsonArray();
        }

        public boolean isSpellFieldComponent() {
            return SPELL_FIELD_VIRTUAL_ID.equals(this.componentId);
        }

        public int getEntryCount() {
            if (this.isSpellFieldComponent()) {
                return this.spellFields.size();
            }
            if (this.rawValue == null || this.rawValue.isJsonNull()) {
                return 0;
            }
            if (this.rawValue.isJsonArray()) {
                return this.rawValue.getAsJsonArray().size();
            }
            if (this.rawValue.isJsonObject()) {
                return Math.max(1, this.rawValue.getAsJsonObject().size());
            }
            return 1;
        }

        public EffectComponentEntry copy() {
            EffectComponentEntry c = new EffectComponentEntry(this.componentId, this.rawValue);
            for (SpellFieldBinding b : this.spellFields) {
                c.spellFields.add(b.copy());
            }
            c.collapsed = this.collapsed;
            c.rawJsonMode = this.rawJsonMode;
            c.rawJsonText = this.rawJsonText;
            c.rawJsonError = this.rawJsonError;
            return c;
        }
    }

    public Identifier targetId;
    public String targetIdRaw;

    public String descriptionText;
    public boolean descriptionLiteral = false;

    public String supportedItems = "#minecraft:enchantable/weapon";
    public String primaryItems = "";
    public final List<String> exclusiveSet = new ArrayList<>();
    public final EnumSet<EquipmentSlotGroup> slots = EnumSet.of(EquipmentSlotGroup.MAINHAND);

    public int weight = 5;
    public int maxLevel = 3;
    public int anvilCost = 4;

    public int minCostBase = 10;
    public int minCostPerLevel = 8;
    public int maxCostBase = 30;
    public int maxCostPerLevel = 8;

    public final List<EffectComponentEntry> effects = new ArrayList<>();

    public EnchantmentDraftState(Identifier targetId) {
        this.targetId = targetId;
        this.targetIdRaw = targetId.toString();
        this.descriptionText = "enchantment." + targetId.getNamespace() + "." + targetId.getPath();
    }

    public static EnchantmentDraftState fromTemplate(Identifier targetId, Template template) {
        EnchantmentDraftState s = new EnchantmentDraftState(targetId);
        switch (template) {
            case BLANK -> {
                s.supportedItems = "#minecraft:enchantable/weapon";
                s.slots.clear();
                s.slots.add(EquipmentSlotGroup.MAINHAND);
            }
            case ARMOR_ATTRIBUTE_PASSIVE -> {
                s.supportedItems = "#minecraft:enchantable/armor";
                s.slots.clear();
                s.slots.add(EquipmentSlotGroup.ARMOR);
                s.weight = 2;
                s.maxLevel = 3;
                s.anvilCost = 4;
                s.minCostBase = 10;
                s.minCostPerLevel = 10;
                s.maxCostBase = 25;
                s.maxCostPerLevel = 10;
                s.effects.add(new EffectComponentEntry(
                        Identifier.withDefaultNamespace("attributes"),
                        createDefaultValueForComponent(Identifier.withDefaultNamespace("attributes"), targetId)
                ));
            }
            case WEAPON_POST_ATTACK -> {
                s.supportedItems = "#minecraft:enchantable/weapon";
                s.primaryItems = "#minecraft:enchantable/sword";
                s.slots.clear();
                s.slots.add(EquipmentSlotGroup.MAINHAND);
                s.weight = 5;
                s.maxLevel = 3;
                s.anvilCost = 4;
                s.effects.add(new EffectComponentEntry(
                        Identifier.withDefaultNamespace("post_attack"),
                        createDefaultValueForComponent(Identifier.withDefaultNamespace("post_attack"), targetId)
                ));
            }
            case SPELL_FIELD_TRIGGER -> {
                s.supportedItems = "#minecraft:enchantable/weapon";
                s.slots.clear();
                s.slots.add(EquipmentSlotGroup.MAINHAND);
                EffectComponentEntry sf = new EffectComponentEntry(SPELL_FIELD_VIRTUAL_ID, new JsonArray());
                sf.spellFields.add(new SpellFieldBinding("minecraft:post_attack", SpellFieldDesignerScreen.createDefaultEffect()));
                s.effects.add(sf);
            }
        }
        return s;
    }

    public static EnchantmentDraftState fromJson(Identifier targetId, JsonObject json, RegistryAccess ra) {
        EnchantmentDraftState s = new EnchantmentDraftState(targetId);
        if (json == null) {
            return fromTemplate(targetId, Template.SPELL_FIELD_TRIGGER);
        }
        s.applyJson(json, ra);
        return s;
    }

    public void applyJson(JsonObject json, RegistryAccess ra) {
        this.exclusiveSet.clear();
        this.slots.clear();
        this.effects.clear();
        this.descriptionLiteral = false;
        this.descriptionText = "enchantment." + this.targetId.getNamespace() + "." + this.targetId.getPath();

        if (json.has("description")) {
            JsonElement desc = json.get("description");
            if (desc.isJsonObject()) {
                JsonObject obj = desc.getAsJsonObject();
                if (obj.has("translate") && obj.get("translate").isJsonPrimitive()) {
                    this.descriptionLiteral = false;
                    this.descriptionText = obj.get("translate").getAsString();
                } else if (obj.has("text") && obj.get("text").isJsonPrimitive()) {
                    this.descriptionLiteral = true;
                    this.descriptionText = obj.get("text").getAsString();
                }
            } else if (desc.isJsonPrimitive()) {
                this.descriptionLiteral = true;
                this.descriptionText = desc.getAsString();
            }
        }

        this.weight = Math.clamp(getInt(json, "weight", 5), 1, 1024);
        this.maxLevel = Math.clamp(getInt(json, "max_level", 3), 1, 255);
        this.anvilCost = Math.clamp(getInt(json, "anvil_cost", 4), 0, 1024);

        if (json.has("min_cost") && json.get("min_cost").isJsonObject()) {
            JsonObject c = json.getAsJsonObject("min_cost");
            this.minCostBase = getInt(c, "base", 10);
            this.minCostPerLevel = getInt(c, "per_level_above_first", 8);
        }
        if (json.has("max_cost") && json.get("max_cost").isJsonObject()) {
            JsonObject c = json.getAsJsonObject("max_cost");
            this.maxCostBase = getInt(c, "base", 30);
            this.maxCostPerLevel = getInt(c, "per_level_above_first", 8);
        }

        this.supportedItems = json.has("supported_items") ? holderSetToText(json.get("supported_items")) : "";
        this.primaryItems = json.has("primary_items") ? holderSetToText(json.get("primary_items")) : "";

        if (json.has("exclusive_set")) {
            JsonElement ex = json.get("exclusive_set");
            if (ex.isJsonPrimitive()) {
                String v = ex.getAsString().trim();
                if (!v.isEmpty()) this.exclusiveSet.add(v);
            } else if (ex.isJsonArray()) {
                for (JsonElement el : ex.getAsJsonArray()) {
                    if (el.isJsonPrimitive()) {
                        String v = el.getAsString().trim();
                        if (!v.isEmpty()) this.exclusiveSet.add(v);
                    }
                }
            }
        }

        if (json.has("slots") && json.get("slots").isJsonArray()) {
            for (JsonElement el : json.getAsJsonArray("slots")) {
                if (el.isJsonPrimitive()) {
                    String name = el.getAsString();
                    for (EquipmentSlotGroup g : EquipmentSlotGroup.values()) {
                        if (g.getSerializedName().equalsIgnoreCase(name)) {
                            this.slots.add(g);
                            break;
                        }
                    }
                }
            }
        }
        if (this.slots.isEmpty()) {
            this.slots.add(EquipmentSlotGroup.MAINHAND);
        }

        // Effects: extract spell fields into unified spell_field card while preserving all other DataComponentType entries
        EffectComponentEntry spellFieldCard = null;
        if (json.has("effects") && json.get("effects").isJsonObject()) {
            JsonObject effectsObj = json.getAsJsonObject("effects");
            for (Map.Entry<String, JsonElement> entry : effectsObj.entrySet()) {
                String compKey = entry.getKey();
                JsonElement val = entry.getValue();
                Identifier compId = Identifier.tryParse(compKey);
                if (compId == null) continue;
                // description_args is auto-wired from PointerValue nodes by EnchantmentCodecMixin; never expose directly
                if (DESCRIPTION_ARGS_ID.equals(compId)) continue;

                if (isSpellFieldTrigger(compId) && val.isJsonArray() && ra != null) {
                    JsonArray leftover = new JsonArray();
                    for (JsonElement item : val.getAsJsonArray()) {
                        if (item.isJsonObject()) {
                            JsonObject wrap = item.getAsJsonObject();
                            JsonElement innerEff = wrap.get("effect");
                            if (innerEff != null && innerEff.isJsonObject() && isSpellFieldJson(innerEff.getAsJsonObject())) {
                                DataResult<EnchantmentEntityEffect> decoded = DesignStorage.decodeSpellFieldEffect(innerEff.getAsJsonObject(), ra);
                                Optional<EnchantmentEntityEffect> effOpt = decoded.result();
                                if (effOpt.isPresent() && (effOpt.get() instanceof SpellFieldComponent || effOpt.get() instanceof SummonSpellFieldAnchorEffect)) {
                                    if (spellFieldCard == null) {
                                        spellFieldCard = new EffectComponentEntry(SPELL_FIELD_VIRTUAL_ID, new JsonArray());
                                    }
                                    SpellFieldBinding tb = new SpellFieldBinding(compKey, effOpt.get());
                                    if (wrap.has("enchanted") && wrap.get("enchanted").isJsonPrimitive()) {
                                        tb.enchantedTarget = wrap.get("enchanted").getAsString();
                                    }
                                    if (wrap.has("affected") && wrap.get("affected").isJsonPrimitive()) {
                                        tb.affectedTarget = wrap.get("affected").getAsString();
                                    }
                                    spellFieldCard.spellFields.add(tb);
                                    continue;
                                }
                            }
                        }
                        leftover.add(item.deepCopy());
                    }
                    if (!leftover.isEmpty()) {
                        this.effects.add(new EffectComponentEntry(compId, leftover));
                    }
                } else {
                    this.effects.add(new EffectComponentEntry(compId, val.deepCopy()));
                }
            }
        }
        if (spellFieldCard != null) {
            this.effects.add(0, spellFieldCard);
        }
    }

    private static boolean isSpellFieldJson(JsonObject obj) {
        if (!obj.has("type") || !obj.get("type").isJsonPrimitive()) return false;
        String t = obj.get("type").getAsString();
        return t.equals(Constants.MOD_ID + ":" + SpellFieldComponent.KEY)
                || t.equals(Constants.MOD_ID + ":" + SummonSpellFieldAnchorEffect.KEY);
    }

    public JsonObject toJson(RegistryAccess ra) {
        JsonObject root = new JsonObject();

        if (this.descriptionLiteral) {
            root.addProperty("description", this.descriptionText == null ? "" : this.descriptionText);
        } else {
            JsonObject descObj = new JsonObject();
            String key = (this.descriptionText == null || this.descriptionText.isBlank())
                    ? "enchantment." + this.targetId.getNamespace() + "." + this.targetId.getPath()
                    : this.descriptionText.trim();
            descObj.addProperty("translate", key);
            root.add("description", descObj);
        }

        if (this.supportedItems != null && !this.supportedItems.isBlank()) {
            root.add("supported_items", parseHolderSetText(this.supportedItems));
        }
        if (this.primaryItems != null && !this.primaryItems.isBlank()) {
            root.add("primary_items", parseHolderSetText(this.primaryItems));
        }
        if (!this.exclusiveSet.isEmpty()) {
            if (this.exclusiveSet.size() == 1) {
                root.addProperty("exclusive_set", this.exclusiveSet.get(0));
            } else {
                JsonArray arr = new JsonArray();
                for (String ex : this.exclusiveSet) {
                    if (!ex.isBlank()) arr.add(ex.trim());
                }
                if (!arr.isEmpty()) {
                    root.add("exclusive_set", arr);
                }
            }
        }

        root.addProperty("weight", Math.clamp(this.weight, 1, 1024));
        root.addProperty("max_level", Math.clamp(this.maxLevel, 1, 255));

        JsonObject minC = new JsonObject();
        minC.addProperty("base", this.minCostBase);
        minC.addProperty("per_level_above_first", this.minCostPerLevel);
        root.add("min_cost", minC);

        JsonObject maxC = new JsonObject();
        maxC.addProperty("base", this.maxCostBase);
        maxC.addProperty("per_level_above_first", this.maxCostPerLevel);
        root.add("max_cost", maxC);

        root.addProperty("anvil_cost", Math.clamp(this.anvilCost, 0, 1024));

        JsonArray slotsArr = new JsonArray();
        for (EquipmentSlotGroup slot : EquipmentSlotGroup.values()) {
            if (this.slots.contains(slot)) {
                slotsArr.add(slot.getSerializedName());
            }
        }
        if (slotsArr.isEmpty()) {
            slotsArr.add(EquipmentSlotGroup.MAINHAND.getSerializedName());
        }
        root.add("slots", slotsArr);

        JsonObject effectsObj = new JsonObject();
        // First add non-spell-field component entries
        for (EffectComponentEntry entry : this.effects) {
            if (entry.isSpellFieldComponent()) continue;
            if (entry.rawValue != null) {
                effectsObj.add(entry.componentId.toString(), entry.rawValue.deepCopy());
            }
        }
        // Merge spell field bindings into their trigger component arrays
        if (ra != null) {
            for (EffectComponentEntry entry : this.effects) {
                if (!entry.isSpellFieldComponent()) continue;
                for (SpellFieldBinding tb : entry.spellFields) {
                    if (tb.effect == null) continue;
                    Optional<JsonObject> encodedOpt = DesignStorage.encodeSpellFieldEffect(tb.effect, ra).result();
                    if (encodedOpt.isEmpty()) continue;

                    JsonArray arr = effectsObj.has(tb.triggerId) && effectsObj.get(tb.triggerId).isJsonArray()
                            ? effectsObj.getAsJsonArray(tb.triggerId)
                            : new JsonArray();

                    JsonObject wrapper = new JsonObject();
                    Identifier triggerCompId = Identifier.tryParse(tb.triggerId);
                    if ("minecraft:post_attack".equals(tb.triggerId)
                            || (triggerCompId != null && DesignerRegistry.getEffectComponentKind(triggerCompId) == EffectComponentKind.POST_ATTACK_LIST)) {
                        wrapper.addProperty("enchanted", tb.enchantedTarget);
                        wrapper.addProperty("affected", tb.affectedTarget);
                    }
                    wrapper.add("effect", encodedOpt.get());
                    arr.add(wrapper);
                    effectsObj.add(tb.triggerId, arr);
                }
            }
        }

        if (!effectsObj.isEmpty()) {
            root.add("effects", effectsObj);
        }
        return root;
    }

    public Map<String, List<EnchantmentEntityEffect>> buildTriggerEffectMap() {
        Map<String, List<EnchantmentEntityEffect>> map = new LinkedHashMap<>();
        for (EffectComponentEntry entry : this.effects) {
            if (!entry.isSpellFieldComponent()) continue;
            for (SpellFieldBinding tb : entry.spellFields) {
                if (tb.effect != null) {
                    map.computeIfAbsent(tb.triggerId, k -> new ArrayList<>()).add(tb.effect);
                }
            }
        }
        return map;
    }

    public EnchantmentDraftState deepCopy() {
        EnchantmentDraftState c = new EnchantmentDraftState(this.targetId);
        c.targetIdRaw = this.targetIdRaw;
        c.descriptionText = this.descriptionText;
        c.descriptionLiteral = this.descriptionLiteral;
        c.supportedItems = this.supportedItems;
        c.primaryItems = this.primaryItems;
        c.exclusiveSet.addAll(this.exclusiveSet);
        c.slots.clear();
        c.slots.addAll(this.slots);
        c.weight = this.weight;
        c.maxLevel = this.maxLevel;
        c.anvilCost = this.anvilCost;
        c.minCostBase = this.minCostBase;
        c.minCostPerLevel = this.minCostPerLevel;
        c.maxCostBase = this.maxCostBase;
        c.maxCostPerLevel = this.maxCostPerLevel;
        for (EffectComponentEntry e : this.effects) {
            c.effects.add(e.copy());
        }
        return c;
    }

    public boolean isDirtyComparedTo(EnchantmentDraftState baseline, RegistryAccess ra) {
        if (baseline == null) return false;
        if (!Objects.equals(this.targetIdRaw, baseline.targetIdRaw)) return true;
        return !this.toJson(ra).equals(baseline.toJson(ra));
    }

    public int calculateMinCost(int level) {
        return this.minCostBase + this.minCostPerLevel * (level - 1);
    }

    public int calculateMaxCost(int level) {
        return this.maxCostBase + this.maxCostPerLevel * (level - 1);
    }

    /**
     * Synchronous real-time validation matching Section 4 of the specification.
     */
    public List<ValidationIssue> validate(RegistryAccess ra) {
        List<ValidationIssue> issues = new ArrayList<>();

        // 1. ERROR: targetId valid Identifier
        if (this.targetIdRaw == null || Identifier.tryParse(this.targetIdRaw.trim()) == null) {
            issues.add(new ValidationIssue(
                    Severity.ERROR,
                    "target_id",
                    "Invalid registry identifier (expected namespace:path)."
            ));
        }

        // 2. ERROR: supportedItems must resolve to at least one valid item or #tag
        Set<Item> supportedResolved = resolveItemSet(this.supportedItems);
        if (this.supportedItems == null || this.supportedItems.isBlank() || supportedResolved == null || supportedResolved.isEmpty()) {
            issues.add(new ValidationIssue(
                    Severity.ERROR,
                    "supported_items",
                    "Supported items must resolve to at least one valid item or #tag."
            ));
        }

        // 3. WARNING: primaryItems set and none of its items overlap supportedItems
        if (this.primaryItems != null && !this.primaryItems.isBlank()) {
            Set<Item> primaryResolved = resolveItemSet(this.primaryItems);
            if (primaryResolved == null || primaryResolved.isEmpty()) {
                issues.add(new ValidationIssue(
                        Severity.WARNING,
                        "primary_items",
                        "Primary items does not resolve to any registered item or #tag."
                ));
            } else if (supportedResolved != null && !supportedResolved.isEmpty()) {
                boolean anyOverlap = false;
                for (Item item : primaryResolved) {
                    if (supportedResolved.contains(item)) {
                        anyOverlap = true;
                        break;
                    }
                }
                if (!anyOverlap) {
                    issues.add(new ValidationIssue(
                            Severity.WARNING,
                            "primary_items",
                            "Primary items should be a subset of Supported items."
                    ));
                }
            }
        }

        // 4. WARNING: maxCost.calculate(lvl) < minCost.calculate(lvl) for any lvl in 1..maxLevel
        int clampedMax = Math.max(1, this.maxLevel);
        for (int lvl = 1; lvl <= clampedMax; lvl++) {
            if (calculateMaxCost(lvl) < calculateMinCost(lvl)) {
                issues.add(new ValidationIssue(
                        Severity.WARNING,
                        "max_cost",
                        "Max enchanting cost is lower than Min cost at level " + lvl + "."
                ));
                break;
            }
        }

        // 5. ERROR: Any component in effects fails Codec serialization/parsing
        if (ra != null) {
            RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, ra);
            for (EffectComponentEntry entry : this.effects) {
                if (entry.rawJsonError != null && !entry.rawJsonError.isBlank()) {
                    issues.add(new ValidationIssue(
                            Severity.ERROR,
                            "effect:" + entry.componentId,
                            "Invalid component structure (" + entry.componentId + "): " + entry.rawJsonError
                    ));
                    continue;
                }
                if (entry.isSpellFieldComponent()) {
                    for (SpellFieldBinding b : entry.spellFields) {
                        if (b.effect == null) {
                            issues.add(new ValidationIssue(
                                    Severity.ERROR,
                                    "effect:" + entry.componentId,
                                    "Invalid component structure: Spell field binding has no effect."
                            ));
                        } else {
                            DataResult<JsonObject> enc = DesignStorage.encodeSpellFieldEffect(b.effect, ra);
                            if (enc.error().isPresent()) {
                                issues.add(new ValidationIssue(
                                        Severity.ERROR,
                                        "effect:" + entry.componentId,
                                        "Invalid component structure: " + enc.error().get().message()
                                ));
                            }
                        }
                    }
                    continue;
                }

                String codecErr = validateComponentCodec(entry.componentId, entry.rawValue, ra);
                if (codecErr != null) {
                    issues.add(new ValidationIssue(
                            Severity.ERROR,
                            "effect:" + entry.componentId,
                            "Invalid component structure (" + entry.componentId + "): " + codecErr
                    ));
                }
            }
        }

        return issues;
    }

    /**
     * Validates a raw JSON payload against the registered {@link DataComponentType} codec for
     * {@code componentId}. Returns {@code null} when valid (or when no {@link RegistryAccess} is available).
     */
    public static String validateComponentCodec(Identifier componentId, JsonElement rawValue, RegistryAccess ra) {
        if (componentId == null || rawValue == null || ra == null) return null;
        DataComponentType<?> compType = BuiltInRegistries.ENCHANTMENT_EFFECT_COMPONENT_TYPE.getValue(componentId);
        if (compType == null) {
            return "Unregistered effect component '" + componentId + "'.";
        }
        Codec<?> codec = compType.codec();
        if (codec == null) return null;
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, ra);
        DataResult<?> parsed = codec.parse(ops, rawValue);
        return parsed.error().map(err -> trimCodecError(err.message())).orElse(null);
    }

    /**
     * Resolves a comma-separated list of item IDs or {@code #item_tags} into concrete {@link Item}s.
     * Returns {@code null} if any token is syntactically invalid or completely unregistered.
     */
    public static Set<Item> resolveItemSet(String raw) {
        if (raw == null || raw.isBlank()) return Set.of();
        Set<Item> result = new HashSet<>();
        String[] parts = raw.split(",");
        for (String part : parts) {
            String token = part.trim();
            if (token.isEmpty()) continue;
            if (token.startsWith("#")) {
                Identifier tagId = Identifier.tryParse(token.substring(1));
                if (tagId == null) return null;
                TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagId);
                Optional<HolderSet.Named<Item>> named = BuiltInRegistries.ITEM.get(tagKey);
                if (named.isEmpty()) return null;
                for (Holder<Item> h : named.get()) {
                    result.add(h.value());
                }
            } else {
                Identifier itemId = Identifier.tryParse(token);
                if (itemId == null || !BuiltInRegistries.ITEM.containsKey(itemId)) return null;
                result.add(BuiltInRegistries.ITEM.getValue(itemId));
            }
        }
        return result;
    }

    /**
     * Classifies a registered {@code DataComponentType} ID into a UI group, consulting
     * {@link DesignerRegistry} first and falling back to path heuristics for unregistered modded components.
     */
    public static String classifyEffectComponentGroup(Identifier id) {
        if (Constants.MOD_ID.equals(id.getNamespace())) {
            return "Enchantment Core";
        }
        BuiltinDesignerSpecs.ensureRegistered();
        Optional<NodeEditorSpec> spec = DesignerRegistry.getEffectComponent(id);
        if (spec.isPresent()) {
            return spec.get().category().displayName();
        }
        String path = id.getPath();
        if (path.contains("damage") || path.contains("attack") || path.contains("knockback")
                || path.contains("projectile") || path.contains("ammo") || path.contains("armor_effectiveness")
                || path.contains("smash") || path.contains("rebound") || path.contains("prevent_equipment")) {
            return "Combat & Damage";
        }
        if (path.contains("attribute") || path.contains("charge_time") || path.contains("spin_attack")
                || path.contains("trident") || path.contains("fishing") || path.contains("repair")
                || path.contains("durability") || path.contains("prevent_armor")) {
            return "Attributes & Stats";
        }
        if (path.contains("tick") || path.contains("location") || path.contains("block")
                || path.contains("mob") || path.contains("experience") || path.contains("loot")
                || path.contains("equipment_drops") || path.contains("item_damage") || path.contains("hit_block")) {
            return "World, Loot & Tick";
        }
        return "Other / Modded";
    }

    /**
     * Generates a valid Codec-compatible default JSON payload for any registered enchantment effect component
     * using its {@link EffectComponentKind} and optional {@link NodeEditorSpec#defaultJsonFactory()}.
     */
    public static JsonElement createDefaultValueForComponent(Identifier compId, Identifier enchantmentId) {
        BuiltinDesignerSpecs.ensureRegistered();
        if (DESCRIPTION_ARGS_ID.equals(compId)) {
            return new JsonObject();
        }
        if ("minecraft:item_damage".equals(compId.toString())) {
            JsonArray arr = new JsonArray();
            JsonObject cond = new JsonObject();
            JsonObject eff = new JsonObject();
            eff.addProperty("type", "minecraft:remove_binomial");
            JsonObject chance = new JsonObject();
            chance.addProperty("type", "minecraft:linear");
            chance.addProperty("base", 0.2);
            chance.addProperty("per_level_above_first", 0.1);
            eff.add("chance", chance);
            cond.add("effect", eff);
            arr.add(cond);
            return arr;
        }

        String enchSlug = enchantmentId != null
                ? enchantmentId.getNamespace() + ":enchantment." + enchantmentId.getPath()
                : "minecraft:enchantment.custom";
        EffectComponentKind kind = DesignerRegistry.getEffectComponentKind(compId);

        return switch (kind) {
            case ATTRIBUTES -> {
                JsonArray arr = new JsonArray();
                JsonObject mod = new JsonObject();
                mod.addProperty("id", enchSlug);
                mod.addProperty("attribute", "minecraft:movement_speed");
                mod.addProperty("operation", "add_value");
                JsonObject amt = new JsonObject();
                amt.addProperty("type", "minecraft:linear");
                amt.addProperty("base", 0.05);
                amt.addProperty("per_level_above_first", 0.05);
                mod.add("amount", amt);
                arr.add(mod);
                yield arr;
            }
            case CONDITIONAL_VALUE_LIST -> {
                JsonArray arr = new JsonArray();
                JsonObject cond = new JsonObject();
                JsonObject eff = new JsonObject();
                eff.addProperty("type", "minecraft:add");
                JsonObject val = new JsonObject();
                val.addProperty("type", "minecraft:linear");
                val.addProperty("base", 1.0);
                val.addProperty("per_level_above_first", 1.0);
                eff.add("value", val);
                cond.add("effect", eff);
                arr.add(cond);
                yield arr;
            }
            case SINGLE_VALUE -> {
                JsonObject eff = new JsonObject();
                eff.addProperty("type", "minecraft:add");
                JsonObject val = new JsonObject();
                val.addProperty("type", "minecraft:linear");
                val.addProperty("base", 0.5);
                val.addProperty("per_level_above_first", 0.5);
                eff.add("value", val);
                yield eff;
            }
            case POST_ATTACK_LIST -> {
                JsonArray arr = new JsonArray();
                JsonObject cond = new JsonObject();
                cond.addProperty("enchanted", "attacker");
                cond.addProperty("affected", "victim");
                JsonObject eff = new JsonObject();
                eff.addProperty("type", "minecraft:ignite");
                JsonObject dur = new JsonObject();
                dur.addProperty("type", "minecraft:linear");
                dur.addProperty("base", 4.0);
                dur.addProperty("per_level_above_first", 4.0);
                eff.add("duration", dur);
                cond.add("effect", eff);
                arr.add(cond);
                yield arr;
            }
            case CONDITIONAL_ENTITY_LIST, CONDITIONAL_LOCATION_LIST -> {
                JsonArray arr = new JsonArray();
                JsonObject cond = new JsonObject();
                JsonObject eff = new JsonObject();
                eff.addProperty("type", "minecraft:ignite");
                eff.addProperty("duration", 2.0);
                cond.add("effect", eff);
                arr.add(cond);
                yield arr;
            }
            case CUSTOM_OBJECT -> DesignerRegistry.getEffectComponent(compId)
                    .map(s -> s.defaultJsonFactory().get())
                    .filter(JsonElement::isJsonObject)
                    .orElseGet(JsonObject::new);
            case CUSTOM_CONDITIONAL_LIST -> DesignerRegistry.getEffectComponent(compId)
                    .map(s -> s.defaultJsonFactory().get())
                    .filter(JsonElement::isJsonArray)
                    .orElseGet(JsonArray::new);
            case UNIT_MARKER -> new JsonObject();
            case SPELL_FIELD_VIRTUAL, UNKNOWN -> new JsonArray();
        };
    }

    public static JsonElement tryParseJsonElement(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return JsonParser.parseString(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String holderSetToText(JsonElement el) {
        if (el == null || el.isJsonNull()) return "";
        if (el.isJsonPrimitive()) return el.getAsString();
        if (el.isJsonArray()) {
            List<String> parts = new ArrayList<>();
            for (JsonElement e : el.getAsJsonArray()) {
                if (e.isJsonPrimitive()) parts.add(e.getAsString());
            }
            return String.join(", ", parts);
        }
        return "";
    }

    public static JsonElement parseHolderSetText(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.contains(",")) {
            JsonArray arr = new JsonArray();
            for (String part : trimmed.split(",")) {
                String p = part.trim();
                if (!p.isEmpty()) arr.add(p);
            }
            return arr;
        }
        return new JsonPrimitive(trimmed);
    }

    public static int getInt(JsonObject obj, String key, int def) {
        if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()) {
            try { return obj.get(key).getAsInt(); } catch (Exception ignored) {}
        }
        return def;
    }

    private static String trimCodecError(String msg) {
        if (msg == null) return "codec error";
        int nl = msg.indexOf('\n');
        String single = nl >= 0 ? msg.substring(0, nl) : msg;
        return single.length() > 110 ? single.substring(0, 107) + "..." : single;
    }
}
