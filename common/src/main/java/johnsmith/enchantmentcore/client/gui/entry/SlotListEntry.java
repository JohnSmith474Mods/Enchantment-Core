package johnsmith.enchantmentcore.client.gui.entry;

import java.util.ArrayList;
import java.util.List;

import johnsmith.configoverhauled.api.core.property.Property;
import johnsmith.configoverhauled.api.client.gui.entry.AbstractListButtonEntry;
import johnsmith.configoverhauled.api.client.gui.screen.ConfigScreen;
import johnsmith.enchantmentcore.client.gui.screen.SlotListSelectionScreen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlotGroup;

public class SlotListEntry extends AbstractListButtonEntry<EquipmentSlotGroup> {
    public SlotListEntry(Property<List<EquipmentSlotGroup>> property, ConfigScreen parentScreen, Minecraft minecraft, Runnable onValueChanged) {
        super(property, parentScreen, minecraft, onValueChanged);
    }

    @Override
    protected void openSelectionScreen(List<EquipmentSlotGroup> currentValue) {
        this.minecraft.gui.setScreen(new SlotListSelectionScreen(
                (Screen) this.parentScreen,
                this.labelComponent,
                this.descriptionComponent,
                new ArrayList<>(currentValue),
                selected -> this.applySelection(new ArrayList<>(selected))
        ));
    }

    @Override
    protected Component formatButtonLabel(List<EquipmentSlotGroup> value) {
        int size = value != null ? value.size() : 0;
        return Component.literal(size + (size == 1 ? " Slot" : " Slots"));
    }

    @Override
    protected String formatTooltipValue(List<EquipmentSlotGroup> value) {
        int size = value != null ? value.size() : 0;
        return size + (size == 1 ? " Slot" : " Slots");
    }
}