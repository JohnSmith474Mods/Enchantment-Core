package johnsmith.enchantmentcore.api.tooltip;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.registry.EnchantmentEffectComponents;
import johnsmith.enchantmentcore.api.tooltip.formatting.StyleModifier;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.LevelBasedValue;

/**
 * Pluggable strategy contract for formatting enchantment lines and descriptions on item tooltips.
 * <p>
 * Implementations are registered in {@link TooltipFormatterRegistry} and evaluated in descending
 * order of {@link #getPriority()} whenever an item's applied or stored enchantments are rendered.
 */
public interface EnchantmentTooltipFormatter {
    /**
     * Formats the tooltip lines for a single enchantment entry on the given {@link ItemStack}.
     *
     * @param enchantment The registry {@link Holder} of the enchantment being rendered.
     * @param level       The active level of the enchantment on the item.
     * @param itemStack   The {@link ItemStack} hosting the enchantment.
     * @return An {@link Optional} containing the list of formatted {@link Component} lines to append to the tooltip,
     *         or {@link Optional#empty()} to pass evaluation to the next lower-priority formatter.
     */
    Optional<List<Component>> format(Holder<Enchantment> enchantment, int level, ItemStack itemStack);

    /**
     * Returns the execution priority of this formatter.
     * Formatters with higher priority values are queried first by {@link TooltipFormatterRegistry}.
     *
     * @return The integer priority value.
     */
    int getPriority();

    /**
     * Determines whether this formatter is currently active and eligible to format tooltips.
     *
     * @return {@code true} if enabled, {@code false} to skip this formatter.
     */
    default boolean isEnabled() {
        return true;
    }

    /**
     * Returns a stable unique identifier for this formatter, used by authoring screens to identify
     * and select formatters cleanly across sessions.
     *
     * @return The formatter's {@link Identifier}.
     */
    default Identifier getId() {
        String raw = this.getClass().getSimpleName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
        if (raw.isEmpty()) {
            raw = "anonymous_formatter";
        }
        return Identifier.fromNamespaceAndPath(Constants.MOD_ID, raw);
    }

    /**
     * Returns a user-facing label for this formatter in authoring UI pickers.
     *
     * @return The formatter display name.
     */
    default Component getDisplayName() {
        String simple = this.getClass().getSimpleName();
        return Component.literal(simple.isEmpty() ? this.getId().toString() : simple);
    }

    /**
     * Unified definition of a formatter-specific context style tag pairing its runtime
     * {@link StyleModifier} with its authoring {@link DynamicDescriptionFormatter.ModifierMetadata}.
     */
    record ContextStyle(StyleModifier modifier, DynamicDescriptionFormatter.ModifierMetadata metadata) {
        public static ContextStyle of(String name, StyleModifier modifier) {
            return new ContextStyle(modifier, DynamicDescriptionFormatter.ModifierMetadata.defaultStyle(name));
        }

        public static ContextStyle of(DynamicDescriptionFormatter.ModifierMetadata metadata, StyleModifier modifier) {
            return new ContextStyle(modifier, metadata);
        }
    }

    /**
     * Declares formatter-specific context style tags together with their authoring metadata and icon.
     * <p>
     * Consumer formatters can override this single method instead of overriding both
     * {@link #getContextStyleModifiers()} and {@link #getContextStyleMetadata()} separately.
     *
     * @return Ordered list of {@link ContextStyle} definitions exposed by this formatter.
     */
    default List<ContextStyle> getContextStyles() {
        return List.of();
    }

    /**
     * Exposes formatter-specific {@link StyleModifier}s passed as {@code contextStyles} to
     * {@link DynamicDescriptionFormatter#parseAndFormat}.
     * <p>
     * By default, derives its entries from {@link #getContextStyles()}.
     *
     * @return Map of context style tag names to {@link StyleModifier} implementations.
     */
    default Map<String, StyleModifier> getContextStyleModifiers() {
        List<ContextStyle> entries = this.getContextStyles();
        if (entries.isEmpty()) {
            return Map.of();
        }
        Map<String, StyleModifier> result = new LinkedHashMap<>();
        for (ContextStyle entry : entries) {
            if (entry != null && entry.metadata() != null && entry.modifier() != null) {
                result.put(entry.metadata().name(), entry.modifier());
            }
        }
        return result;
    }

    /**
     * Exposes authoring metadata for formatter-specific context styles.
     * <p>
     * By default, reads metadata from {@link #getContextStyles()} and falls back to deriving
     * default metadata for keys returned by {@link #getContextStyleModifiers()}.
     *
     * @return Map of context style tag names to {@link DynamicDescriptionFormatter.ModifierMetadata}.
     */
    default Map<String, DynamicDescriptionFormatter.ModifierMetadata> getContextStyleMetadata() {
        List<ContextStyle> entries = this.getContextStyles();
        if (!entries.isEmpty()) {
            Map<String, DynamicDescriptionFormatter.ModifierMetadata> result = new LinkedHashMap<>();
            for (ContextStyle entry : entries) {
                if (entry != null && entry.metadata() != null) {
                    result.put(entry.metadata().name(), entry.metadata());
                }
            }
            return result;
        }
        Map<String, StyleModifier> styles = this.getContextStyleModifiers();
        if (styles.isEmpty()) {
            return Map.of();
        }
        Map<String, DynamicDescriptionFormatter.ModifierMetadata> result = new LinkedHashMap<>();
        for (String name : styles.keySet()) {
            result.put(name, DynamicDescriptionFormatter.ModifierMetadata.defaultStyle(name));
        }
        return result;
    }

    /**
     * Resolves the localization key this formatter reads for the given enchantment identifier.
     * Defaults to the canonical {@code enchantment.<namespace>.<path>.enchantment_core.description} format.
     *
     * @param enchantmentId The target enchantment {@link Identifier}.
     * @return The translation key string.
     */
    default String getDescriptionKey(Identifier enchantmentId) {
        if (enchantmentId == null) {
            return "enchantment.unknown.enchantment_core.description";
        }
        return "enchantment." + enchantmentId.getNamespace() + "." + enchantmentId.getPath() + ".enchantment_core.description";
    }

    /**
     * Resolves the localization key this formatter reads for the given enchantment's description.
     * Delegates to {@link #getDescriptionKey(Identifier)} when the holder carries a registry key.
     *
     * @param enchantment The target enchantment {@link Holder}.
     * @return The translation key string.
     */
    default String getDescriptionKey(Holder<Enchantment> enchantment) {
        if (enchantment == null) {
            return "enchantment.unknown.enchantment_core.description";
        }
        return enchantment.unwrapKey()
                .map(key -> this.getDescriptionKey(key.identifier()))
                .orElse("enchantment.unknown.enchantment_core.description");
    }

    /**
     * Renders a live tooltip preview for the in-game Enchantment Description Builder using
     * {@code rawDescriptionOverride} in place of the loaded translation file entry.
     * <p>
     * Formatters with custom layouts (such as icons, borders, or multi-column indentation) can
     * override this method to preview their exact visual presentation with unsaved drafts.
     *
     * @param enchantment            The target enchantment {@link Holder}.
     * @param level                  The preview enchantment level.
     * @param itemStack              The mock host {@link ItemStack}.
     * @param rawDescriptionOverride The live unsaved description text from the editor.
     * @return Ordered list of tooltip lines to display in the preview frame.
     */
    default List<Component> formatPreview(Holder<Enchantment> enchantment, int level, ItemStack itemStack, String rawDescriptionOverride) {
        List<Component> lines = new ArrayList<>();
        lines.add(Enchantment.getFullname(enchantment, level));

        if (rawDescriptionOverride != null && !rawDescriptionOverride.isEmpty()) {
            Map<String, LevelBasedValue> args = enchantment.value().effects().get(EnchantmentEffectComponents.DESCRIPTION_ARGS);
            int maxLevel = Math.max(1, enchantment.value().getMaxLevel());
            Style baseStyle = Style.EMPTY.withColor(ChatFormatting.GRAY);
            Map<String, StyleModifier> contextStyles = this.getContextStyleModifiers();

            for (String paragraph : rawDescriptionOverride.split("\\R", -1)) {
                if (paragraph.isEmpty()) {
                    lines.add(Component.empty());
                    continue;
                }
                MutableComponent formatted = DynamicDescriptionFormatter.parseAndFormat(
                        paragraph, level, maxLevel, args, baseStyle, contextStyles
                );
                lines.addAll(DynamicDescriptionFormatter.wrapRich(formatted, 42, 2));
            }
        }
        return lines;
    }
}