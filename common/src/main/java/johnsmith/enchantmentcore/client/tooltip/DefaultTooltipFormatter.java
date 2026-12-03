package johnsmith.enchantmentcore.client.tooltip;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import johnsmith.enchantmentcore.Common;
import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.registry.EnchantmentEffectComponents;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionParser;
import johnsmith.enchantmentcore.api.tooltip.EnchantmentTooltipFormatter;
import johnsmith.enchantmentcore.api.tooltip.formatting.StyleModifier;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.LevelBasedValue;

/**
 * Low-priority, defensive default {@link EnchantmentTooltipFormatter} shipped with Enchantment Core.
 * <p>
 * Runs at {@link Integer#MIN_VALUE} priority so any dependent mod's custom formatter automatically
 * takes precedence. Fails silently and fast whenever:
 * <ul>
 *   <li>An enchantment has no registered localization entry for its description key.</li>
 *   <li>A description template references one or more {@code <val:...>} or {@code <array:...>} pointers
 *       not present in {@link EnchantmentEffectComponents#DESCRIPTION_ARGS}.</li>
 * </ul>
 * When running in a development environment or when {@link Config#SIMULATE_DEV_ENVIRONMENT} is enabled,
 * missing pointer references emit a loud, deduplicated warning to both the game log and in-game admin chat.
 */
public class DefaultTooltipFormatter implements EnchantmentTooltipFormatter {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Constants.MOD_ID, "default");
    private static final Set<String> REPORTED_WARNINGS = ConcurrentHashMap.newKeySet();

    /**
     * Clears deduplicated warning records (e.g., on world join or datapack reload) so persistent
     * missing-pointer issues are reported freshly after changes.
     */
    public static void clearReportedWarnings() {
        REPORTED_WARNINGS.clear();
    }

    @Override
    public Identifier getId() {
        return ID;
    }

    @Override
    public Component getDisplayName() {
        return Component.literal("Enchantment Core Default");
    }

    @Override
    public int getPriority() {
        return Config.DEFAULT_TOOLTIP_FORMATTER_PRIORITY.get();
    }

    @Override
    public boolean isEnabled() {
        return Config.ENABLE_DEFAULT_TOOLTIP_FORMATTER.get();
    }

    @Override
    public Optional<List<Component>> format(Holder<Enchantment> enchantment, int level, ItemStack itemStack) {
        String descKey = this.getDescriptionKey(enchantment);
        if (descKey == null || descKey.isEmpty() || !net.minecraft.locale.Language.getInstance().has(descKey)) {
            return Optional.empty();
        }

        String raw = I18n.get(descKey);
        if (raw == null || raw.isBlank() || raw.equals(descKey)) {
            return Optional.empty();
        }

        Map<String, LevelBasedValue> args = enchantment.value().effects().get(EnchantmentEffectComponents.DESCRIPTION_ARGS);
        List<String> missingPointers = DynamicDescriptionParser.findMissingPointers(raw, args);
        if (!missingPointers.isEmpty()) {
            reportMissingPointersIfDev(enchantment, descKey, missingPointers);
            return Optional.empty();
        }

        try {
            List<Component> lines = new ArrayList<>();
            lines.add(Enchantment.getFullname(enchantment, level));

            int maxLevel = Math.max(1, enchantment.value().getMaxLevel());
            Style baseStyle = Style.EMPTY.withColor(ChatFormatting.GRAY);
            Map<String, StyleModifier> contextStyles = this.getContextStyleModifiers();

            for (String paragraph : raw.split("\\R", -1)) {
                if (paragraph.isEmpty()) {
                    lines.add(Component.empty());
                    continue;
                }
                MutableComponent formatted = DynamicDescriptionFormatter.parseAndFormat(
                        paragraph, level, maxLevel, args, baseStyle, contextStyles
                );
                lines.addAll(DynamicDescriptionFormatter.wrapRich(formatted, 42, 2));
            }
            return Optional.of(lines);
        } catch (Exception e) {
            reportFormattingFailureIfDev(enchantment, descKey, e);
            return Optional.empty();
        }
    }

    private static void reportMissingPointersIfDev(Holder<Enchantment> enchantment, String descKey, List<String> missingPointers) {
        if (!Common.isDevelopmentEnvironment()) {
            return;
        }

        String enchId = enchantment.unwrapKey()
                .map(key -> key.identifier().toString())
                .orElse("<unregistered>");
        String missingJoined = String.join(", ", missingPointers);
        String dedupKey = "missing|" + enchId + "|" + descKey + "|" + missingJoined;
        if (!REPORTED_WARNINGS.add(dedupKey)) {
            return;
        }

        Constants.LOG.warn(
                "[Tooltip Description Warning] Enchantment '{}' (translation key '{}') references missing pointer(s) [{}] "
                        + "that are not registered in enchantment_core:description_args. "
                        + "The description was skipped to prevent broken tooltip placeholders. "
                        + "Wrap the target LevelBasedValue(s) in 'enchantment_core:pointer' or enable a pointer datapack (e.g., Vanilla Enchantment Tooltip Data).",
                enchId, descKey, missingJoined
        );

        sendAdminWarning(
                Component.literal("[" + Constants.MOD_NAME + " Tooltip Warning] ")
                        .withStyle(style -> style.withColor(Config.ALERT_COLOR.get()).withBold(true))
                        .append(Component.literal("Enchantment '" + enchId + "' (" + descKey + ") references missing pointer(s): ")
                                .withStyle(ChatFormatting.YELLOW))
                        .append(Component.literal(missingJoined)
                                .withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
                        .append(Component.literal(". Tooltip description suppressed; wrap value(s) in enchantment_core:pointer or enable tooltip datapack.")
                                .withStyle(ChatFormatting.GRAY))
        );
    }

    private static void reportFormattingFailureIfDev(Holder<Enchantment> enchantment, String descKey, Exception error) {
        if (!Common.isDevelopmentEnvironment()) {
            return;
        }

        String enchId = enchantment.unwrapKey()
                .map(key -> key.identifier().toString())
                .orElse("<unregistered>");
        String dedupKey = "error|" + enchId + "|" + descKey + "|" + error.getClass().getSimpleName();
        if (!REPORTED_WARNINGS.add(dedupKey)) {
            return;
        }

        Constants.LOG.warn(
                "[Tooltip Description Error] Failed to format description '{}' for enchantment '{}': {}",
                descKey, enchId, error.getMessage(), error
        );

        sendAdminWarning(
                Component.literal("[" + Constants.MOD_NAME + " Tooltip Error] ")
                        .withStyle(style -> style.withColor(Config.ALERT_COLOR.get()).withBold(true))
                        .append(Component.literal("Failed to format '" + descKey + "' for '" + enchId + "': " + error.getMessage())
                                .withStyle(ChatFormatting.YELLOW))
        );
    }

    private static void sendAdminWarning(Component message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return;
        }
        Runnable dispatch = () -> {
            LocalPlayer player = minecraft.player;
            if (player != null && player.permissions().hasPermission(Permissions.COMMANDS_ADMIN)) {
                player.sendSystemMessage(message);
            }
        };
        if (minecraft.isSameThread()) {
            dispatch.run();
        } else {
            minecraft.execute(dispatch);
        }
    }
}
