package johnsmith.enchantmentcore.client.gui.designer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import johnsmith.enchantmentcore.api.client.designer.DesignerCategory;
import johnsmith.enchantmentcore.api.client.designer.DesignerRegistry;
import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.NodeEditorSpec;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.client.gui.designer.builtin.BuiltinDesignerSpecs;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Registry-backed suggestion builders shared across the designer screens.
 */
public final class DesignerWidgets {

    private DesignerWidgets() {}

    /**
     * Builds searchable suggestions of all registered {@code #item_tags} and {@link Item} IDs,
     * with lazy 16×16 {@link EditorIcon} icons (item stack or cycling tag icon).
     */
    public static List<DesignerSuggestion> buildItemAndTagSuggestions() {
        List<DesignerSuggestion> items = new ArrayList<>();

        List<TagKey<Item>> tags = BuiltInRegistries.ITEM.getTags()
                .map(named -> named.key())
                .sorted(Comparator.comparing((TagKey<Item> t) -> !t.location().getPath().startsWith("enchantable/"))
                        .thenComparing(t -> t.location().toString()))
                .toList();

        for (TagKey<Item> tagKey : tags) {
            String value = "#" + tagKey.location();
            items.add(DesignerSuggestion.entry(
                    value,
                    value,
                    "Item Tag",
                    "Item Tags",
                    EditorIcon.ofItemTag(tagKey),
                    DesignerTheme.SECTION_HEADER_TEXT
            ));
        }

        List<Identifier> itemIds = new ArrayList<>(BuiltInRegistries.ITEM.keySet());
        itemIds.sort(Comparator.comparing(Identifier::toString));
        for (Identifier id : itemIds) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            String displayName = item.getName(item.getDefaultInstance()).getString();
            items.add(DesignerSuggestion.entry(
                    id.toString(),
                    displayName,
                    id.toString(),
                    "Items",
                    EditorIcon.ofItem(item),
                    DesignerTheme.LABEL_PRIMARY
            ));
        }

        return items;
    }

    /**
     * Builds searchable suggestions of all registered {@code #enchantment_tags} and individual
     * enchantment IDs for {@code exclusive_set}.
     */
    public static List<DesignerSuggestion> buildExclusiveSetSuggestions(RegistryAccess ra) {
        List<DesignerSuggestion> items = new ArrayList<>();
        if (ra == null) return items;

        Optional<Registry<Enchantment>> regOpt = ra.lookup(Registries.ENCHANTMENT);
        if (regOpt.isEmpty()) return items;
        Registry<Enchantment> reg = regOpt.get();

        List<TagKey<Enchantment>> tags = reg.getTags()
                .map(named -> named.key())
                .sorted(Comparator.comparing((TagKey<Enchantment> t) -> !t.location().getPath().startsWith("exclusive_set/"))
                        .thenComparing(t -> t.location().toString()))
                .toList();

        for (TagKey<Enchantment> tagKey : tags) {
            String value = "#" + tagKey.location();
            items.add(DesignerSuggestion.entry(value, value, "Enchantment Tag", "Enchantment Tags", null, DesignerTheme.SECTION_HEADER_TEXT));
        }

        List<Identifier> ids = new ArrayList<>(reg.keySet());
        ids.sort(Comparator.comparing(Identifier::toString));
        for (Identifier id : ids) {
            String name = resolveEnchantmentDisplayName(id, reg);
            items.add(DesignerSuggestion.entry(id.toString(), name, id.toString(), "Enchantments", null, DesignerTheme.LABEL_PRIMARY));
        }
        return items;
    }

    /**
     * Builds searchable suggestions for the header Target Enchantment Switcher (all active registry
     * enchantments plus local saved drafts).
     */
    public static List<DesignerSuggestion> buildTargetEnchantmentSuggestions(RegistryAccess ra) {
        List<DesignerSuggestion> items = new ArrayList<>();
        Set<Identifier> draftIds = new LinkedHashSet<>(DesignStorage.listSavedEnchantments());
        Registry<Enchantment> reg = ra != null ? ra.lookup(Registries.ENCHANTMENT).orElse(null) : null;

        for (Identifier id : draftIds) {
            String name = resolveEnchantmentDisplayName(id, reg);
            items.add(DesignerSuggestion.entry(id.toString(), name, id + " (Draft)", "Local Drafts", null, DesignerTheme.BADGE_INFO));
        }

        if (reg != null) {
            List<Identifier> regIds = new ArrayList<>(reg.keySet());
            regIds.sort(Comparator.comparing(Identifier::toString));
            for (Identifier id : regIds) {
                if (draftIds.contains(id)) continue;
                String name = resolveEnchantmentDisplayName(id, reg);
                items.add(DesignerSuggestion.entry(id.toString(), name, id.toString(), "Registered Enchantments", null, DesignerTheme.LABEL_PRIMARY));
            }
        }
        return items;
    }

    /**
     * Builds grouped searchable suggestions of all registered {@code DataComponentType}s in
     * {@link BuiltInRegistries#ENCHANTMENT_EFFECT_COMPONENT_TYPE} with {@code enchantment_core:spell_field}
     * pinned at top under {@code Enchantment Core}.
     */
    public static List<DesignerSuggestion> buildEffectComponentSuggestions() {
        BuiltinDesignerSpecs.ensureRegistered();
        Map<String, List<DesignerSuggestion>> grouped = new LinkedHashMap<>();
        grouped.put("Enchantment Core", new ArrayList<>());
        for (DesignerCategory cat : DesignerCategory.values()) {
            grouped.putIfAbsent(cat.displayName(), new ArrayList<>());
        }

        // Pinned Spell Field Trigger Binding
        EditorIcon spellFieldIcon = DesignerRegistry
                .getEffectComponent(EnchantmentDraftState.SPELL_FIELD_VIRTUAL_ID)
                .map(NodeEditorSpec::icon)
                .orElse(null);
        grouped.get("Enchantment Core").add(DesignerSuggestion.entry(
                EnchantmentDraftState.SPELL_FIELD_VIRTUAL_ID.toString(),
                "Spell Fields (enchantment_core:spell_field)",
                "Spatial Spell Field Trigger Bindings",
                "Enchantment Core",
                spellFieldIcon,
                DesignerTheme.BADGE_INFO
        ));

        List<Identifier> all = new ArrayList<>(BuiltInRegistries.ENCHANTMENT_EFFECT_COMPONENT_TYPE.keySet());
        all.sort(Comparator.comparing(Identifier::toString));
        for (Identifier id : all) {
            if (EnchantmentDraftState.SPELL_FIELD_VIRTUAL_ID.equals(id)) continue;
            if (EnchantmentDraftState.DESCRIPTION_ARGS_ID.equals(id)) continue;
            String group = EnchantmentDraftState.classifyEffectComponentGroup(id);
            Optional<NodeEditorSpec> specOpt = DesignerRegistry.getEffectComponent(id);
            String title = specOpt.map(s -> s.displayName().getString()).filter(s -> !s.isEmpty()).orElse(id.toString());
            String subtitle = specOpt.isPresent() ? id.toString() : group;
            EditorIcon icon = specOpt.map(NodeEditorSpec::icon).orElse(null);
            grouped.computeIfAbsent(group, k -> new ArrayList<>()).add(DesignerSuggestion.entry(
                    id.toString(),
                    title,
                    subtitle,
                    group,
                    icon,
                    "Enchantment Core".equals(group) ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_PRIMARY
            ));
        }

        List<DesignerSuggestion> flat = new ArrayList<>();
        for (List<DesignerSuggestion> list : grouped.values()) {
            flat.addAll(list);
        }
        return flat;
    }

    public static List<DesignerSuggestion> buildAttributeSuggestions() {
        return buildIdRegistrySuggestions(BuiltInRegistries.ATTRIBUTE.keySet(), "Entity Attribute", "Attributes");
    }

    public static List<DesignerSuggestion> buildSoundSuggestions() {
        return buildIdRegistrySuggestions(BuiltInRegistries.SOUND_EVENT.keySet(), "Sound Event", "Sound Events");
    }

    public static List<DesignerSuggestion> buildParticleSuggestions() {
        return buildIdRegistrySuggestions(BuiltInRegistries.PARTICLE_TYPE.keySet(), "Particle Type", "Particles");
    }

    public static List<DesignerSuggestion> buildMobEffectSuggestions() {
        return buildIdRegistrySuggestions(BuiltInRegistries.MOB_EFFECT.keySet(), "Mob Effect", "Mob Effects");
    }

    public static List<DesignerSuggestion> buildEntityTypeSuggestions() {
        return buildIdRegistrySuggestions(BuiltInRegistries.ENTITY_TYPE.keySet(), "Entity Type", "Entities");
    }

    public static List<DesignerSuggestion> buildBlockSuggestions() {
        return buildIdRegistrySuggestions(BuiltInRegistries.BLOCK.keySet(), "Block", "Blocks");
    }

    public static List<DesignerSuggestion> buildFluidSuggestions() {
        return buildIdRegistrySuggestions(BuiltInRegistries.FLUID.keySet(), "Fluid", "Fluids");
    }

    public static List<DesignerSuggestion> buildDamageTypeSuggestions(RegistryAccess ra) {
        if (ra == null) return List.of();
        return ra.lookup(Registries.DAMAGE_TYPE)
                .map(reg -> buildIdRegistrySuggestions(reg.keySet(), "Damage Type", "Damage Types"))
                .orElse(List.of());
    }

    private static List<DesignerSuggestion> buildIdRegistrySuggestions(Set<Identifier> keySet, String subtitle, String group) {
        List<DesignerSuggestion> items = new ArrayList<>();
        List<Identifier> ids = new ArrayList<>(keySet);
        ids.sort(Comparator.comparing(Identifier::toString));
        for (Identifier id : ids) {
            items.add(DesignerSuggestion.entry(id.toString(), id.toString(), subtitle, group, null, DesignerTheme.LABEL_PRIMARY));
        }
        return items;
    }

    public static List<DesignerSuggestion> buildSpellFieldLibrarySuggestions() {
        List<DesignerSuggestion> items = new ArrayList<>();
        for (Identifier id : DesignStorage.listSavedSpellFields()) {
            items.add(DesignerSuggestion.entry(id.toString(), id.toString(), "Saved Spell Field Draft", "Saved Spell Fields", null, DesignerTheme.SECTION_HEADER_TEXT));
        }
        return items;
    }

    public static List<DesignerSuggestion> buildEnumSuggestions(List<String> values, String subtitle) {
        List<DesignerSuggestion> items = new ArrayList<>();
        for (String v : values) {
            items.add(DesignerSuggestion.entry(v, v, subtitle, "", null, DesignerTheme.LABEL_PRIMARY));
        }
        return items;
    }

    public static String resolveEnchantmentDisplayName(Identifier id, Registry<Enchantment> reg) {
        if (reg != null) {
            Optional<Holder.Reference<Enchantment>> holder = reg.get(net.minecraft.resources.ResourceKey.create(Registries.ENCHANTMENT, id));
            if (holder.isPresent()) {
                String str = holder.get().value().description().getString();
                if (!str.isBlank()) return str;
            }
        }
        String key = "enchantment." + id.getNamespace() + "." + id.getPath();
        if (net.minecraft.locale.Language.getInstance().has(key)) {
            return I18n.get(key);
        }
        return DesignStorage.toPascalCase(id.getPath());
    }
}
