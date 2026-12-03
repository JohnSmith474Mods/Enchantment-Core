package johnsmith.enchantmentcore.config.registry;

import com.mojang.serialization.Codec;

import java.util.List;

import johnsmith.configoverhauled.api.registry.DynamicPropertyTypeRegistry;
import johnsmith.configoverhauled.api.registry.DynamicPropertyTypeRegistry.TypeDefinition;
import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.config.data.ItemOrItems;
import johnsmith.enchantmentcore.config.property.EnchantableItemListProperty;
import johnsmith.enchantmentcore.config.property.SlotListProperty;

import net.minecraft.world.entity.EquipmentSlotGroup;

public class EnchantmentCore$DynamicPropertyTypeRegistry {
    public static final TypeDefinition<List<ItemOrItems>> ENCHANTABLE_ITEM_LIST = DynamicPropertyTypeRegistry.register(
            Constants.MOD_ID, "enchantable_item_list", Codec.list(ItemOrItems.CODEC),
            ctx -> new EnchantableItemListProperty(ctx.toSpec())
    );

    public static final TypeDefinition<List<EquipmentSlotGroup>> SLOT_LIST = DynamicPropertyTypeRegistry.register(
            Constants.MOD_ID, "slot_list", EquipmentSlotGroup.CODEC.listOf(),
            ctx -> new SlotListProperty(ctx.toSpec())
    );

    public static void initialize() {}
}