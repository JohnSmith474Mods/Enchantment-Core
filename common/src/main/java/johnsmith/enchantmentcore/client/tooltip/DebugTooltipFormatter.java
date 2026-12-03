package johnsmith.enchantmentcore.client.tooltip;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.registry.EnchantmentEffectComponents;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter;
import johnsmith.enchantmentcore.api.tooltip.EnchantmentTooltipFormatter;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.LevelBasedValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A diagnostic formatter used to test the capabilities of the TooltipFormatterRegistry.
 * Demonstrates prepending, appending, and mutating the vanilla target text,
 * alongside utilizing the provided ItemStack context.
 */
public class DebugTooltipFormatter implements EnchantmentTooltipFormatter {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Constants.MOD_ID, "debug");

    @Override
    public Identifier getId() {
        return ID;
    }

    @Override
    public Component getDisplayName() {
        return Component.literal("Enchantment Core Debug");
    }

    @Override
    public Optional<List<Component>> format(Holder<Enchantment> enchantment, int level, ItemStack itemStack) {
        List<Component> tooltipLines = new ArrayList<>();

        // 1. PREPEND: Put text BEFORE the target
        tooltipLines.add(Component.literal("[Test Pre-Text] Analyzing Enchantment:")
                .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));

        // 2. MUTATE: Alter the target text itself
        // Safely wrap the vanilla component to manipulate its style without throwing casting errors
        MutableComponent vanillaName = Component.empty().append(Enchantment.getFullname(enchantment, level));
        MutableComponent mutatedTarget = Component.literal("  >>> ")
                .withStyle(ChatFormatting.GREEN)
                .append(vanillaName.withStyle(ChatFormatting.UNDERLINE))
                .append(" <<<");
        tooltipLines.add(mutatedTarget);

        // 3. APPEND: Put text AFTER the target (Using the newly exposed ItemStack context)
        String itemName = itemStack.isEmpty() ? "Unknown Item" : itemStack.getHoverName().getString();
        tooltipLines.add(Component.literal("  [Test Post-Text] Hosted on: " + itemName)
                .withStyle(ChatFormatting.DARK_AQUA));

        // Add a blank line for padding between multiple enchantments
        tooltipLines.add(Component.empty());

        return Optional.of(tooltipLines);
    }

    @Override
    public List<Component> formatPreview(Holder<Enchantment> enchantment, int level, ItemStack itemStack, String rawDescriptionOverride) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("[Test Pre-Text] Analyzing Enchantment:")
                .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));

        MutableComponent vanillaName = Component.empty().append(Enchantment.getFullname(enchantment, level));
        lines.add(Component.literal("  >>> ")
                .withStyle(ChatFormatting.GREEN)
                .append(vanillaName.withStyle(ChatFormatting.UNDERLINE))
                .append(" <<<"));

        if (rawDescriptionOverride != null && !rawDescriptionOverride.isEmpty()) {
            Map<String, LevelBasedValue> args = enchantment.value().effects().get(EnchantmentEffectComponents.DESCRIPTION_ARGS);
            int maxLevel = Math.max(1, enchantment.value().getMaxLevel());
            Style baseStyle = Style.EMPTY.withColor(ChatFormatting.GRAY);
            for (String paragraph : rawDescriptionOverride.split("\\R", -1)) {
                if (paragraph.isEmpty()) {
                    lines.add(Component.empty());
                    continue;
                }
                MutableComponent formatted = DynamicDescriptionFormatter.parseAndFormat(
                        paragraph, level, maxLevel, args, baseStyle, this.getContextStyleModifiers()
                );
                lines.addAll(DynamicDescriptionFormatter.wrapRich(formatted, 42, 2));
            }
        }

        String itemName = itemStack.isEmpty() ? "Unknown Item" : itemStack.getHoverName().getString();
        lines.add(Component.literal("  [Test Post-Text] Hosted on: " + itemName)
                .withStyle(ChatFormatting.DARK_AQUA));
        return lines;
    }

    @Override
    public int getPriority() {
        return Config.DEBUG_TOOLTIP_FORMATTER_PRIORITY.get();
    }

    @Override
    public boolean isEnabled() {
        return Config.ENABLE_DEBUG_TOOLTIP_FORMATTER.get();
    }
}