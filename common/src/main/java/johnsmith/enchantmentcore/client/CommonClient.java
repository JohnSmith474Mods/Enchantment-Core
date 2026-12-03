package johnsmith.enchantmentcore.client;

import johnsmith.enchantmentcore.api.client.designer.JavaDatagenRegistry;
import johnsmith.enchantmentcore.api.client.gui.EnchantmentCoreWidgets;
import johnsmith.enchantmentcore.api.registry.EnchantmentCoreEntities;
import johnsmith.enchantmentcore.api.registry.EnchantmentEffectComponents;
import johnsmith.enchantmentcore.api.tag.DamageTypes;
import johnsmith.enchantmentcore.api.tag.ItemTags;
import johnsmith.enchantmentcore.api.tooltip.TooltipFormatterRegistry;
import johnsmith.enchantmentcore.client.debug.SpellFieldDebugTracker;
import johnsmith.enchantmentcore.client.tooltip.DebugTooltipFormatter;
import johnsmith.enchantmentcore.client.tooltip.DefaultTooltipFormatter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public class CommonClient {
    private static Screen pendingScreen;

    public static void initialize() {
        EnchantmentCoreWidgets.registerGlobal();
        TooltipFormatterRegistry.registerFormatter(new DefaultTooltipFormatter());
        TooltipFormatterRegistry.registerFormatter(new DebugTooltipFormatter());
        JavaDatagenRegistry.registerConstantClasses(
                EnchantmentEffectComponents.class,
                ItemTags.class,
                DamageTypes.class,
                EnchantmentCoreEntities.class
        );
    }

    /**
     * Queues a {@link Screen} to open on the next client tick so client commands invoked from
     * {@code ChatScreen} do not have their newly opened GUI immediately closed by chat dismissal.
     *
     * @param screen The screen to open on the next client tick.
     */
    public static void openScreenNextTick(Screen screen) {
        pendingScreen = screen;
    }

    /**
     * Common per-client-tick hook invoked by all loader entrypoints.
     */
    public static void tick() {
        SpellFieldDebugTracker.tick();

        if (pendingScreen != null) {
            Screen toOpen = pendingScreen;
            pendingScreen = null;
            Minecraft.getInstance().gui.setScreen(toOpen);
        }
    }
}