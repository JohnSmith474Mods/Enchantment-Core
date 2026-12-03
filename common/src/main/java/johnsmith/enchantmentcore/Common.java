package johnsmith.enchantmentcore;

import java.util.function.BooleanSupplier;

import johnsmith.enchantmentcore.api.config.ModLoadEvaluator;
import johnsmith.enchantmentcore.api.config.OrphanHandler;
import johnsmith.enchantmentcore.api.registry.DataTransformerRegistry;
import johnsmith.enchantmentcore.api.registry.EnchantmentCoreRegistries;
import johnsmith.enchantmentcore.api.registry.ValueImporterRegistry;
import johnsmith.enchantmentcore.api.tag.DamageTypes;
import johnsmith.enchantmentcore.api.tag.ItemTags;
import johnsmith.enchantmentcore.config.Config;
import johnsmith.enchantmentcore.config.Orphanage;
import johnsmith.enchantmentcore.config.registry.EnchantmentCore$DynamicPropertyTypeRegistry;

import net.minecraft.SharedConstants;

/**
 * The common entry point for Enchantment Core.
 * <p>
 * Initializes platform-agnostic providers and static {@link net.minecraft.resources.ResourceKey}
 * definitions without mutating frozen vanilla {@link net.minecraft.core.registries.BuiltInRegistries}
 * during class loading.
 */
public final class Common {

    private static BooleanSupplier devEnvironmentSupplier = () -> SharedConstants.IS_RUNNING_IN_IDE;

    public static void initialize(ModLoadEvaluator modLoadEvaluator) {
        initialize(modLoadEvaluator, () -> SharedConstants.IS_RUNNING_IN_IDE);
    }

    public static void initialize(ModLoadEvaluator modLoadEvaluator, BooleanSupplier isDevEnvironment) {
        devEnvironmentSupplier = isDevEnvironment != null ? isDevEnvironment : () -> SharedConstants.IS_RUNNING_IN_IDE;
        OrphanHandler.Provider.set(new Orphanage());
        ModLoadEvaluator.Provider.set(modLoadEvaluator);
        EnchantmentCore$DynamicPropertyTypeRegistry.initialize();
        EnchantmentCoreRegistries.initialize();
        DamageTypes.initialize();
        ItemTags.initialize();
        DataTransformerRegistry.registerDynamicTypeExclusions(Config.USER_TYPE_EXCLUSIONS::get);
        DataTransformerRegistry.registerDynamicStructuralExclusions(Config.USER_STRUCTURAL_EXCLUSIONS::get);
        ValueImporterRegistry.registerTargetConfigId(Constants.MOD_ID, Config.ENCHANTMENTS_CONFIG.id());
    }

    /**
     * Returns {@code true} if the game is running in a development environment or if
     * {@link Config#SIMULATE_DEV_ENVIRONMENT} has been enabled by a modpack/datapack author.
     *
     * @return {@code true} when development diagnostics should be emitted.
     */
    public static boolean isDevelopmentEnvironment() {
        return devEnvironmentSupplier.getAsBoolean() || Config.SIMULATE_DEV_ENVIRONMENT.get();
    }

    private Common() {}
}