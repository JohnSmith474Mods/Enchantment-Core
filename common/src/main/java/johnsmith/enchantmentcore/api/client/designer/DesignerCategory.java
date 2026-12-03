package johnsmith.enchantmentcore.api.client.designer;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/**
 * Semantic grouping categories for curated enchantment &amp; spell field editors in the Designer Suite.
 */
public enum DesignerCategory {
    COMBAT("Combat & Damage", 0xFFFF7766, () -> Items.IRON_SWORD),
    ATTRIBUTES("Attributes & Stats", 0xFF66DDAA, () -> Items.SUGAR),
    MOVEMENT("Movement & Mobility", 0xFF66CCFF, () -> Items.FEATHER),
    PROJECTILES("Projectiles & Ranged", 0xFFFFCC55, () -> Items.BOW),
    WORLD_AND_LOOT("World, Mining & Loot", 0xFF88EE66, () -> Items.IRON_PICKAXE),
    SPELL_FIELD("Spell Fields", 0xFFCC88FF, () -> Items.ENDER_EYE),
    UTILITY("Utility & Audio", 0xFFCCCCCC, () -> Items.COMPARATOR),
    MODDED("Other / Modded", 0xFFAAAAAA, () -> Items.ENCHANTED_BOOK);

    private final String displayName;
    private final int accentColor;
    private final EditorIcon defaultIcon;

    DesignerCategory(String displayName, int accentColor, ItemLike defaultItem) {
        this.displayName = displayName;
        this.accentColor = accentColor;
        // EditorIcon.ofItem memoizes lazily, so Items is never touched during enum class loading.
        this.defaultIcon = EditorIcon.ofItem(defaultItem);
    }

    public String displayName() {
        return this.displayName;
    }

    public Component displayComponent() {
        return Component.literal(this.displayName);
    }

    public int accentColor() {
        return this.accentColor;
    }

    /**
     * Returns the library's default 16x16 icon for specs in this category that omit an explicit icon.
     */
    public EditorIcon defaultIcon() {
        return this.defaultIcon;
    }
}
