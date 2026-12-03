package johnsmith.enchantmentcore.config.property;

import java.util.List;

import johnsmith.configoverhauled.api.core.property.AbstractProperty;
import johnsmith.configoverhauled.api.core.property.PropertySpec;

import net.minecraft.world.entity.EquipmentSlotGroup;

public class SlotListProperty extends AbstractProperty<List<EquipmentSlotGroup>> {
    public SlotListProperty(PropertySpec<List<EquipmentSlotGroup>> spec) {
        super(spec);
    }
}