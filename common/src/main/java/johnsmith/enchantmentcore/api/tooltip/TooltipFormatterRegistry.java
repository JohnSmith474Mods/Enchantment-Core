package johnsmith.enchantmentcore.api.tooltip;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Client-side registry and dispatch pipeline for {@link EnchantmentTooltipFormatter} implementations.
 * <p>
 * Invoked by {@code ItemStackMixin} when rendering {@code minecraft:enchantments} or
 * {@code minecraft:stored_enchantments} tooltip components. Evaluates enabled formatters in descending
 * priority order and falls back to {@link Enchantment#getFullname(Holder, int)} if no formatter handles the entry.
 */
public class TooltipFormatterRegistry {
    private static final Object LOCK = new Object();

    /** Internal list of registered tooltip formatters guarded by {@link #LOCK}. */
    private static final List<EnchantmentTooltipFormatter> FORMATTERS = new ArrayList<>();

    /** Immutable priority-sorted snapshot published atomically for lock-free tooltip rendering. */
    private static volatile List<EnchantmentTooltipFormatter> sortedSnapshot = List.of();

    /**
     * Registers an {@link EnchantmentTooltipFormatter} and refreshes the priority-sorted snapshot.
     *
     * @param formatter The formatter instance to register.
     */
    public static void registerFormatter(EnchantmentTooltipFormatter formatter) {
        Objects.requireNonNull(formatter, "formatter");
        synchronized (LOCK) {
            FORMATTERS.add(formatter);
            rebuildSnapshotLocked();
        }
    }

    /**
     * Returns an unmodifiable snapshot of all registered {@link EnchantmentTooltipFormatter}s
     * ordered by descending {@link EnchantmentTooltipFormatter#getPriority()}.
     *
     * @return Priority-sorted unmodifiable list of registered formatters.
     */
    public static List<EnchantmentTooltipFormatter> getFormatters() {
        return getSortedSnapshot();
    }

    /**
     * Evaluates registered, enabled {@link EnchantmentTooltipFormatter}s in descending priority order
     * and returns the first non-empty formatted tooltip component list for the given enchantment.
     *
     * @param enchantment The target enchantment {@link Holder}.
     * @param level       The active level of the enchantment.
     * @param itemStack   The {@link ItemStack} hosting the enchantment.
     * @return A list of formatted {@link Component} lines, or a singleton list containing {@link Enchantment#getFullname(Holder, int)} if unhandled.
     */
    public static List<Component> getFormatted(Holder<Enchantment> enchantment, int level, ItemStack itemStack) {
        List<EnchantmentTooltipFormatter> snapshot = getSortedSnapshot();

        for (EnchantmentTooltipFormatter formatter : snapshot) {
            if (!formatter.isEnabled()) {
                continue;
            }
            var result = formatter.format(enchantment, level, itemStack);
            if (result.isPresent()) {
                return result.get();
            }
        }

        return List.of(Enchantment.getFullname(enchantment, level));
    }

    private static List<EnchantmentTooltipFormatter> getSortedSnapshot() {
        List<EnchantmentTooltipFormatter> snapshot = sortedSnapshot;
        if (!isSortedDescending(snapshot)) {
            synchronized (LOCK) {
                rebuildSnapshotLocked();
                snapshot = sortedSnapshot;
            }
        }
        return snapshot;
    }

    private static boolean isSortedDescending(List<EnchantmentTooltipFormatter> list) {
        for (int i = 1; i < list.size(); i++) {
            if (list.get(i - 1).getPriority() < list.get(i).getPriority()) {
                return false;
            }
        }
        return true;
    }

    private static void rebuildSnapshotLocked() {
        FORMATTERS.sort(Comparator.comparingInt(EnchantmentTooltipFormatter::getPriority).reversed());
        sortedSnapshot = List.copyOf(FORMATTERS);
    }
}