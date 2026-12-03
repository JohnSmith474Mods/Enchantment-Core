package johnsmith.enchantmentcore.client.gui.screen;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import johnsmith.configoverhauled.api.client.gui.RenderableIcon;
import johnsmith.configoverhauled.api.client.gui.SafeIconRenderer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import org.jetbrains.annotations.Nullable;

public class SlotListSelectionScreen extends AbstractDualListSelectionScreen<EquipmentSlotGroup> {
    private final List<EquipmentSlotGroup> allAvailableItems;

    public SlotListSelectionScreen(
            Screen parent,
            Component title,
            List<EquipmentSlotGroup> initialSelection,
            Consumer<List<EquipmentSlotGroup>> onSelect
    ) {
        this(parent, title, null, initialSelection, onSelect);
    }

    public SlotListSelectionScreen(
            Screen parent,
            Component title,
            @Nullable Component description,
            List<EquipmentSlotGroup> initialSelection,
            Consumer<List<EquipmentSlotGroup>> onSelect
    ) {
        super(parent, title, description, initialSelection, onSelect);
        this.allAvailableItems = Arrays.asList(EquipmentSlotGroup.values());
    }

    @Override
    protected boolean hasSearchBars() {
        return false;
    }

    @Override
    protected void updateAvailable(String query) {
        double scroll = this.availableList.scrollAmount();
        this.availableList.clearEntries();
        for (EquipmentSlotGroup element : this.allAvailableItems) {
            if (!this.selectedItems.contains(element)) {
                this.availableList.addEntry(createEntry(this.availableList, element, SELECT, SELECT_HIGHLIGHTED, () -> {
                    this.selectedItems.add(element);
                    this.refreshLists();
                }));
            }
        }
        this.availableList.setScrollAmount(scroll);
    }

    @Override
    protected void updateSelected(String query) {
        double scroll = this.selectedList.scrollAmount();
        this.selectedList.clearEntries();
        for (int i = 0; i < this.selectedItems.size(); i++) {
            EquipmentSlotGroup element = this.selectedItems.get(i);
            ElementEntry entry = createEntry(this.selectedList, element, UNSELECT, UNSELECT_HIGHLIGHTED, () -> {
                this.selectedItems.remove(element);
                this.refreshLists();
            });

            int index = i;
            Runnable onMoveUp = index > 0 ? () -> {
                this.selectedItems.remove(index);
                this.selectedItems.add(index - 1, element);
                this.refreshLists();
            } : null;

            Runnable onMoveDown = index < this.selectedItems.size() - 1 ? () -> {
                this.selectedItems.remove(index);
                this.selectedItems.add(index + 1, element);
                this.refreshLists();
            } : null;

            entry.setSortable(onMoveUp, onMoveDown);
            this.selectedList.addEntry(entry);
        }
        this.selectedList.setScrollAmount(scroll);
    }

    private ElementEntry createEntry(
            ElementList list,
            EquipmentSlotGroup element,
            Identifier sprite,
            Identifier highlightedSprite,
            Runnable onTransfer
    ) {
        Component displayName = Component.literal(element.getSerializedName().toUpperCase(Locale.ROOT)).withStyle(ChatFormatting.YELLOW);
        RenderableIcon icon = SafeIconRenderer.ofItem(getIconItemForGroup(element), SafeIconRenderer.DEFAULT_SELECTION_SCALE);
        return new ElementEntry(list, element, displayName, null, icon, sprite, highlightedSprite, onTransfer);
    }

    private static Item getIconItemForGroup(EquipmentSlotGroup group) {
        return switch (group) {
            case ANY -> Items.NETHER_STAR;
            case MAINHAND -> Items.IRON_SWORD;
            case OFFHAND -> Items.SHIELD;
            case HAND -> Items.IRON_PICKAXE;
            case ARMOR -> Items.ARMOR_STAND;
            case HEAD -> Items.IRON_HELMET;
            case CHEST -> Items.IRON_CHESTPLATE;
            case LEGS -> Items.IRON_LEGGINGS;
            case FEET -> Items.IRON_BOOTS;
            case BODY -> Items.IRON_HORSE_ARMOR;
            case SADDLE -> Items.SADDLE;
        };
    }
}