package johnsmith.enchantmentcore.client.gui.entry;

import java.util.ArrayList;
import java.util.List;

import johnsmith.configoverhauled.api.core.property.Property;
import johnsmith.configoverhauled.api.client.gui.entry.AbstractListButtonEntry;
import johnsmith.configoverhauled.api.client.gui.screen.ConfigScreen;
import johnsmith.enchantmentcore.api.config.data.ItemOrItems;
import johnsmith.enchantmentcore.client.gui.screen.EnchantableListSelectionScreen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public class EnchantableListEntry extends AbstractListButtonEntry<ItemOrItems> {
    public EnchantableListEntry(Property<List<ItemOrItems>> property, ConfigScreen parentScreen, Minecraft minecraft, Runnable onValueChanged) {
        super(property, parentScreen, minecraft, onValueChanged);
    }

    @Override
    protected void openSelectionScreen(List<ItemOrItems> currentValue) {
        this.minecraft.gui.setScreen(new EnchantableListSelectionScreen(
                (Screen) this.parentScreen,
                this.labelComponent,
                this.descriptionComponent,
                new ArrayList<>(currentValue),
                selected -> this.applySelection(new ArrayList<>(selected))
        ));
    }
}