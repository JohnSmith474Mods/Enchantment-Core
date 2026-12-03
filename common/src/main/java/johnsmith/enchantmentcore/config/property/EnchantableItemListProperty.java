package johnsmith.enchantmentcore.config.property;

import java.util.List;

import johnsmith.configoverhauled.api.core.property.AbstractProperty;
import johnsmith.configoverhauled.api.core.property.PropertySpec;
import johnsmith.enchantmentcore.api.config.data.ItemOrItems;

import net.minecraft.core.component.DataComponents;

public class EnchantableItemListProperty extends AbstractProperty<List<ItemOrItems>> {
    public EnchantableItemListProperty(PropertySpec<List<ItemOrItems>> spec) {
        super(spec);
    }

    public static boolean isItemEnchantable(net.minecraft.world.item.Item item) {
        boolean hasEnchantableTag = item.builtInRegistryHolder().tags()
                .anyMatch(tag -> tag.location().getPath().contains("enchantable"));

        if (hasEnchantableTag) return true;
        if (item == net.minecraft.world.item.Items.BOOK) return true;

        return item.components().has(DataComponents.MAX_DAMAGE) &&
                item.components().getOrDefault(DataComponents.MAX_STACK_SIZE, 1) == 1;
    }
}