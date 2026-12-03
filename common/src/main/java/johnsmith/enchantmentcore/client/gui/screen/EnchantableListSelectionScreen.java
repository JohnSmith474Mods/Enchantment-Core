package johnsmith.enchantmentcore.client.gui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

import johnsmith.configoverhauled.api.client.gui.RenderableIcon;
import johnsmith.configoverhauled.api.client.gui.SafeIconRenderer;
import johnsmith.enchantmentcore.api.config.data.ItemOrItems;
import johnsmith.enchantmentcore.config.property.EnchantableItemListProperty;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;

import org.jetbrains.annotations.Nullable;

public class EnchantableListSelectionScreen extends AbstractDualListSelectionScreen<ItemOrItems> {
    private final List<ItemOrItems> allAvailableItems;

    public EnchantableListSelectionScreen(
            Screen parent,
            Component title,
            List<ItemOrItems> initialSelection,
            Consumer<List<ItemOrItems>> onSelect
    ) {
        this(parent, title, null, initialSelection, onSelect);
    }

    public EnchantableListSelectionScreen(
            Screen parent,
            Component title,
            @Nullable Component description,
            List<ItemOrItems> initialSelection,
            Consumer<List<ItemOrItems>> onSelect
    ) {
        super(parent, title, description, initialSelection, onSelect);
        this.allAvailableItems = new ArrayList<>();

        BuiltInRegistries.ITEM.getTags()
                .filter(key -> key.key().location().getPath().startsWith("enchantable/"))
                .forEach(key -> this.allAvailableItems.add(new ItemOrItems(key.key())));

        BuiltInRegistries.ITEM.stream()
                .filter(EnchantableItemListProperty::isItemEnchantable)
                .forEach(item -> this.allAvailableItems.add(new ItemOrItems(item)));
    }

    @Override
    protected void updateAvailable(String query) {
        double scroll = this.availableList.scrollAmount();
        this.availableList.clearEntries();
        String lowerQuery = query.toLowerCase(Locale.ROOT);

        for (ItemOrItems element : this.allAvailableItems) {
            if (this.selectedItems.contains(element)) continue;

            if (matchesQuery(element, lowerQuery)) {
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
        String lowerQuery = query.toLowerCase(Locale.ROOT);

        for (int i = 0; i < this.selectedItems.size(); i++) {
            ItemOrItems element = this.selectedItems.get(i);

            if (matchesQuery(element, lowerQuery)) {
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
        }
        this.selectedList.setScrollAmount(scroll);
    }

    private static boolean matchesQuery(ItemOrItems element, String lowerQuery) {
        if (lowerQuery.isEmpty()) {
            return true;
        }
        if (element.asString().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
            return true;
        }
        if (!element.isTag()) {
            Component name = element.getItem().getName(element.getItem().getDefaultInstance());
            return name.getString().toLowerCase(Locale.ROOT).contains(lowerQuery);
        }
        return false;
    }

    private ElementEntry createEntry(
            ElementList list,
            ItemOrItems element,
            Identifier sprite,
            Identifier highlightedSprite,
            Runnable onTransfer
    ) {
        RenderableIcon icon;
        Component displayName;
        String subText;

        if (element.isTag()) {
            icon = SafeIconRenderer.ofItemTag(element.getTag(), SafeIconRenderer.DEFAULT_SELECTION_SCALE, 1200L);
            displayName = Component.literal(element.asString()).withStyle(ChatFormatting.YELLOW);
            subText = "Item Tag";
        } else {
            icon = SafeIconRenderer.ofItem(element.getItem(), SafeIconRenderer.DEFAULT_SELECTION_SCALE);
            displayName = element.getItem().getName(element.getItem().getDefaultInstance());
            Identifier key = BuiltInRegistries.ITEM.getKey(element.getItem());
            subText = key != null ? key.toString() : "";
        }

        return new ElementEntry(list, element, displayName, subText, icon, sprite, highlightedSprite, onTransfer);
    }

    @Override
    protected @Nullable List<FormattedCharSequence> buildHoverTooltip(
            ItemOrItems element,
            Component displayName,
            @Nullable String subtitle,
            int availableTextWidth
    ) {
        if (element.isTag()) {
            List<FormattedCharSequence> tooltip = new ArrayList<>();
            tooltip.add(displayName.copy().withStyle(ChatFormatting.YELLOW).getVisualOrderText());
            Optional<HolderSet.Named<Item>> tagSet = BuiltInRegistries.ITEM.get(element.getTag());
            if (tagSet.isPresent()) {
                int count = 0;
                int maxDisplay = 8;
                for (Holder<Item> holder : tagSet.get()) {
                    if (count < maxDisplay) {
                        Item item = holder.value();
                        tooltip.add(Component.literal("   ").withStyle(ChatFormatting.DARK_GRAY)
                                .append(item.getName(item.getDefaultInstance()).copy().withStyle(ChatFormatting.GRAY))
                                .getVisualOrderText());
                    }
                    count++;
                }
                if (count > maxDisplay) {
                    tooltip.add(Component.literal("   ... and " + (count - maxDisplay) + " more")
                            .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)
                            .getVisualOrderText());
                }
            } else {
                tooltip.add(Component.literal("Empty Tag").withStyle(ChatFormatting.RED).getVisualOrderText());
            }
            return tooltip;
        }
        return super.buildHoverTooltip(element, displayName, subtitle, availableTextWidth);
    }
}