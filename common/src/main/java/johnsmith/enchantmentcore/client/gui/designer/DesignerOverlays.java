package johnsmith.enchantmentcore.client.gui.designer;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.client.design.DesignStorage;
import johnsmith.enchantmentcore.client.gui.widget.CodeTextArea;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlotGroup;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Z-ordered inline popovers and modal dialogs for {@link johnsmith.enchantmentcore.client.gui.screen.EnchantmentDesignerScreen}.
 * <p>
 * Only one {@link Overlay} may be active at a time; all input events route to the active overlay first.
 */
public final class DesignerOverlays {

    private DesignerOverlays() {}

    public interface Overlay {
        void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick);

        boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick);

        default boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
            return false;
        }

        default boolean mouseReleased(MouseButtonEvent event) {
            return false;
        }

        default boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            return false;
        }

        default boolean keyPressed(KeyEvent event) {
            return false;
        }

        default boolean charTyped(CharacterEvent event) {
            return false;
        }

        default void tick() {}

        /**
         * Returns {@code true} if this overlay is a full-screen modal that captures outside clicks
         * instead of auto-closing.
         */
        default boolean isModal() {
            return false;
        }

        /**
         * Returns {@code true} if a text input inside this overlay currently has keyboard focus.
         */
        default boolean hasFocusedTextInput() {
            return false;
        }

        /**
         * Registers a callback invoked whenever focus or selection changes within this overlay so the host
         * screen can trigger immediate Vanilla Narrator announcements.
         */
        default void setOnNarrationChanged(Runnable callback) {}

        /**
         * Populates Vanilla screen-reader narration for this overlay's currently focused control.
         */
        default void updateNarration(NarrationElementOutput output) {}
    }

    /**
     * Searchable, keyboard-navigable dropdown popover supporting both external {@link EditBox}
     * anchoring (autocomplete) and self-contained search-bar popovers (switcher / component picker).
     */
    public static final class AutocompletePopover implements Overlay {
        private static final int ROW_H = 20;
        private static final int HEADER_H = 16;

        private final Font font;
        private final int x;
        private final int y;
        private final int width;
        private final int maxHeight;
        private final boolean hasEmbeddedSearch;
        private final EditBox searchBox;
        private final List<DesignerSuggestion> allItems;
        private final Consumer<DesignerSuggestion> onSelect;
        private final Runnable onClose;
        private final String footerLabel;
        private final Runnable onFooterClick;

        private List<DesignerSuggestion> visible = new ArrayList<>();
        private int selectedIndex = -1;
        private int scrollOffset = 0;
        private int computedHeight = 40;
        private int listTop;
        private int listHeight;
        private int footerY;
        private boolean footerFocused = false;
        private Runnable onNarrationChanged;

        public AutocompletePopover(
                Font font,
                int anchorX,
                int anchorY,
                int anchorHeight,
                int width,
                int maxHeight,
                int screenWidth,
                int screenHeight,
                boolean embeddedSearch,
                String initialQuery,
                List<DesignerSuggestion> allItems,
                Consumer<DesignerSuggestion> onSelect,
                Runnable onClose,
                String footerLabel,
                Runnable onFooterClick
        ) {
            this.font = font;
            this.width = Math.min(width, Math.max(160, screenWidth - 16));
            this.maxHeight = Math.max(80, maxHeight);
            this.hasEmbeddedSearch = embeddedSearch;
            this.allItems = allItems != null ? allItems : List.of();
            this.onSelect = onSelect;
            this.onClose = onClose;
            this.footerLabel = footerLabel;
            this.onFooterClick = onFooterClick;

            int clampedX = Mth.clamp(anchorX, 8, Math.max(8, screenWidth - this.width - 8));
            int belowY = anchorY + anchorHeight + 2;
            int spaceBelow = screenHeight - belowY - 8;
            int spaceAbove = anchorY - 8;
            int chosenY;
            if (spaceBelow >= Math.min(this.maxHeight, 140) || spaceBelow >= spaceAbove) {
                chosenY = belowY;
            } else {
                chosenY = Math.max(8, anchorY - Math.min(this.maxHeight, spaceAbove) - 2);
            }
            this.x = clampedX;
            this.y = chosenY;

            if (embeddedSearch) {
                this.searchBox = new EditBox(font, this.x + 6, this.y + 6, this.width - 12, 18, Component.literal("Search"));
                this.searchBox.setHint(Component.literal("Search..."));
                this.searchBox.setMaxLength(128);
                this.searchBox.setFocused(true);
                this.searchBox.setResponder(this::setFilter);
                if (initialQuery != null && !initialQuery.isEmpty()) {
                    this.searchBox.setValue(initialQuery);
                }
            } else {
                this.searchBox = null;
            }

            this.setFilter(initialQuery != null ? initialQuery : "");
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) {
                this.onNarrationChanged.run();
            }
        }

        @Override
        public boolean hasFocusedTextInput() {
            return this.searchBox != null && this.searchBox.isFocused() && !this.footerFocused;
        }

        public void setFilter(String rawQuery) {
            String query = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
            this.visible = new ArrayList<>();
            String lastGroup = null;

            for (DesignerSuggestion item : this.allItems) {
                if (item.isHeader()) continue;
                boolean matches = query.isEmpty()
                        || item.value().toLowerCase(Locale.ROOT).contains(query)
                        || item.title().toLowerCase(Locale.ROOT).contains(query)
                        || item.subtitle().toLowerCase(Locale.ROOT).contains(query)
                        || (item.group() != null && item.group().toLowerCase(Locale.ROOT).contains(query));
                if (!matches) continue;

                if (item.group() != null && !item.group().isEmpty() && !item.group().equals(lastGroup)) {
                    this.visible.add(DesignerSuggestion.header(item.group()));
                    lastGroup = item.group();
                }
                this.visible.add(item);
                if (this.visible.size() >= 220) break;
            }

            this.selectedIndex = findFirstSelectable();
            this.scrollOffset = 0;
            this.recomputeLayout();
            this.notifyNarration();
        }

        private int findFirstSelectable() {
            for (int i = 0; i < this.visible.size(); i++) {
                if (!this.visible.get(i).isHeader()) return i;
            }
            return -1;
        }

        private int findLastSelectable() {
            for (int i = this.visible.size() - 1; i >= 0; i--) {
                if (!this.visible.get(i).isHeader()) return i;
            }
            return -1;
        }

        private void recomputeLayout() {
            int topPad = this.hasEmbeddedSearch ? 28 : 4;
            int footerH = this.footerLabel != null ? 26 : 4;
            int contentH = totalContentHeight();
            if (contentH == 0) contentH = 24;
            int maxListH = Math.max(24, this.maxHeight - topPad - footerH);
            this.listTop = this.y + topPad;
            this.listHeight = Math.min(contentH, maxListH);
            this.footerY = this.listTop + this.listHeight + 2;
            this.computedHeight = topPad + this.listHeight + footerH;
            this.scrollOffset = Mth.clamp(this.scrollOffset, 0, Math.max(0, contentH - this.listHeight));
        }

        private int totalContentHeight() {
            int h = 0;
            for (DesignerSuggestion item : this.visible) {
                h += item.isHeader() ? HEADER_H : ROW_H;
            }
            return h;
        }

        private void ensureSelectedVisible() {
            if (this.selectedIndex < 0 || this.selectedIndex >= this.visible.size()) return;
            int rowTop = 0;
            for (int i = 0; i < this.selectedIndex; i++) {
                rowTop += this.visible.get(i).isHeader() ? HEADER_H : ROW_H;
            }
            int rowH = this.visible.get(this.selectedIndex).isHeader() ? HEADER_H : ROW_H;
            if (rowTop < this.scrollOffset) {
                this.scrollOffset = rowTop;
            } else if (rowTop + rowH > this.scrollOffset + this.listHeight) {
                this.scrollOffset = rowTop + rowH - this.listHeight;
            }
            this.scrollOffset = Mth.clamp(this.scrollOffset, 0, Math.max(0, totalContentHeight() - this.listHeight));
        }

        private void moveSelection(int delta) {
            if (this.visible.isEmpty()) return;
            this.footerFocused = false;
            if (this.searchBox != null) this.searchBox.setFocused(true);
            int size = this.visible.size();
            int start = this.selectedIndex < 0 ? 0 : this.selectedIndex;
            int idx = start;
            for (int step = 0; step < size; step++) {
                idx = Math.floorMod(idx + delta, size);
                if (!this.visible.get(idx).isHeader()) {
                    this.selectedIndex = idx;
                    this.ensureSelectedVisible();
                    this.notifyNarration();
                    return;
                }
            }
        }

        public boolean commitSelection() {
            if (this.selectedIndex >= 0 && this.selectedIndex < this.visible.size()) {
                DesignerSuggestion chosen = this.visible.get(this.selectedIndex);
                if (!chosen.isHeader()) {
                    this.onSelect.accept(chosen);
                    return true;
                }
            }
            return false;
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            DesignerTheme.drawPanel(gui, this.x, this.y, this.width, this.computedHeight, DesignerTheme.POPUP_BG);

            if (this.searchBox != null) {
                this.searchBox.extractRenderState(gui, mouseX, mouseY, partialTick);
            }

            gui.enableScissor(this.x + 2, this.listTop, this.x + this.width - 2, this.listTop + this.listHeight);
            if (this.visible.isEmpty()) {
                gui.text(font, "No matching entries", this.x + 8, this.listTop + 7, DesignerTheme.LABEL_SUBTITLE, false);
            } else {
                int drawY = this.listTop - this.scrollOffset;
                for (int i = 0; i < this.visible.size(); i++) {
                    DesignerSuggestion item = this.visible.get(i);
                    int rh = item.isHeader() ? HEADER_H : ROW_H;
                    if (drawY + rh >= this.listTop && drawY <= this.listTop + this.listHeight) {
                        if (item.isHeader()) {
                            gui.fill(this.x + 3, drawY, this.x + this.width - 3, drawY + rh, 0xCC151C28);
                            gui.text(font, item.title(), this.x + 8, drawY + 4, DesignerTheme.SECTION_HEADER_TEXT, true);
                        } else {
                            boolean hovered = DesignerTheme.hitTest(mouseX, mouseY, this.x + 3, drawY, this.width - 6, rh)
                                    && mouseY >= this.listTop && mouseY < this.listTop + this.listHeight;
                            if (i == this.selectedIndex && !this.footerFocused) {
                                gui.fill(this.x + 3, drawY, this.x + this.width - 3, drawY + rh, DesignerTheme.POPUP_ROW_SELECTED);
                                gui.outline(this.x + 3, drawY, this.width - 6, rh, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                            } else if (hovered) {
                                gui.fill(this.x + 3, drawY, this.x + this.width - 3, drawY + rh, DesignerTheme.POPUP_ROW_HOVER);
                            }

                            int textX = this.x + 8;
                            EditorIcon icon = item.icon();
                            if (icon != null && !icon.isEmpty()) {
                                icon.render(gui, this.x + 5, drawY + 2);
                                textX = this.x + 24;
                            }

                            int availW = this.x + this.width - textX - 8;
                            String title = DesignerTheme.trimToWidth(font, item.title(), availW);
                            int titleColor = item.accentColor() != 0 ? item.accentColor() : DesignerTheme.LABEL_PRIMARY;
                            gui.text(font, title, textX, drawY + 2, titleColor, false);
                            if (item.subtitle() != null && !item.subtitle().isEmpty()) {
                                String sub = DesignerTheme.trimToWidth(font, item.subtitle(), availW);
                                gui.text(font, sub, textX, drawY + 11, DesignerTheme.LABEL_SUBTITLE, false);
                            }
                        }
                    }
                    drawY += rh;
                }
            }
            gui.disableScissor();

            // Scrollbar indicator
            int totalH = totalContentHeight();
            if (totalH > this.listHeight) {
                int trackX = this.x + this.width - 5;
                gui.fill(trackX, this.listTop, trackX + 3, this.listTop + this.listHeight, DesignerTheme.SCROLLBAR_TRACK);
                int thumbH = Math.max(16, (int) ((float) this.listHeight * this.listHeight / totalH));
                int thumbY = this.listTop + (int) ((float) this.scrollOffset / (totalH - this.listHeight) * (this.listHeight - thumbH));
                gui.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, DesignerTheme.SCROLLBAR_THUMB);
            }

            // Pinned bottom footer button (e.g. "+ Create New Enchantment...")
            if (this.footerLabel != null) {
                gui.fill(this.x + 3, this.footerY - 1, this.x + this.width - 3, this.footerY, DesignerTheme.BAR_DIVIDER);
                boolean hoverFooter = DesignerTheme.hitTest(mouseX, mouseY, this.x + 4, this.footerY + 1, this.width - 8, 20);
                DesignerTheme.drawVanillaButton(gui, this.x + 4, this.footerY + 1, this.width - 8, 20, true, hoverFooter || this.footerFocused);
                if (this.footerFocused) {
                    gui.outline(this.x + 3, this.footerY, this.width - 6, 22, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                }
                gui.centeredText(font, this.footerLabel, this.x + this.width / 2, this.footerY + 7, DesignerTheme.LABEL_PRIMARY);
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();

            if (!DesignerTheme.hitTest(mx, my, this.x, this.y, this.width, this.computedHeight)) {
                this.onClose.run();
                return false; // Let click pass through to underlying field if user clicked another widget
            }

            if (this.searchBox != null && this.searchBox.mouseClicked(event, isDoubleClick)) {
                this.footerFocused = false;
                this.searchBox.setFocused(true);
                return true;
            }

            if (this.footerLabel != null && DesignerTheme.hitTest(mx, my, this.x + 4, this.footerY + 1, this.width - 8, 20)) {
                DesignerTheme.playClickSound();
                if (this.onFooterClick != null) {
                    this.onFooterClick.run();
                }
                return true;
            }

            if (my >= this.listTop && my < this.listTop + this.listHeight) {
                int relY = (int) (my - this.listTop) + this.scrollOffset;
                int cursor = 0;
                for (int i = 0; i < this.visible.size(); i++) {
                    DesignerSuggestion item = this.visible.get(i);
                    int rh = item.isHeader() ? HEADER_H : ROW_H;
                    if (relY >= cursor && relY < cursor + rh) {
                        if (!item.isHeader()) {
                            DesignerTheme.playClickSound();
                            this.footerFocused = false;
                            this.selectedIndex = i;
                            this.onSelect.accept(item);
                        }
                        return true;
                    }
                    cursor += rh;
                }
            }
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            if (DesignerTheme.hitTest(mouseX, mouseY, this.x, this.y, this.width, this.computedHeight)) {
                int maxScroll = Math.max(0, totalContentHeight() - this.listHeight);
                this.scrollOffset = Mth.clamp(this.scrollOffset - (int) Math.signum(scrollY) * ROW_H, 0, maxScroll);
                return true;
            }
            return false;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            switch (event.key()) {
                case InputConstants.KEY_ESCAPE -> {
                    this.onClose.run();
                    return true;
                }
                case InputConstants.KEY_UP -> {
                    this.moveSelection(-1);
                    return true;
                }
                case InputConstants.KEY_DOWN -> {
                    this.moveSelection(1);
                    return true;
                }
                case InputConstants.KEY_HOME -> {
                    int first = findFirstSelectable();
                    if (first >= 0) {
                        this.footerFocused = false;
                        if (this.searchBox != null) this.searchBox.setFocused(true);
                        this.selectedIndex = first;
                        this.ensureSelectedVisible();
                        this.notifyNarration();
                        return true;
                    }
                }
                case InputConstants.KEY_END -> {
                    int last = findLastSelectable();
                    if (last >= 0) {
                        this.footerFocused = false;
                        if (this.searchBox != null) this.searchBox.setFocused(true);
                        this.selectedIndex = last;
                        this.ensureSelectedVisible();
                        this.notifyNarration();
                        return true;
                    }
                }
                case InputConstants.KEY_TAB -> {
                    if (this.footerLabel != null && this.onFooterClick != null) {
                        this.footerFocused = !this.footerFocused;
                        if (this.searchBox != null) this.searchBox.setFocused(!this.footerFocused);
                        this.notifyNarration();
                        return true;
                    }
                    if (this.commitSelection()) {
                        return true;
                    }
                }
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    if (this.footerFocused && this.onFooterClick != null) {
                        DesignerTheme.playClickSound();
                        this.onFooterClick.run();
                        return true;
                    }
                    if (this.commitSelection()) {
                        return true;
                    }
                }
                case InputConstants.KEY_SPACE -> {
                    if (this.footerFocused && this.onFooterClick != null) {
                        DesignerTheme.playClickSound();
                        this.onFooterClick.run();
                        return true;
                    }
                    if (this.searchBox == null && this.commitSelection()) {
                        return true;
                    }
                }
                default -> {}
            }
            if (this.searchBox != null && !this.footerFocused) {
                return this.searchBox.keyPressed(event);
            }
            return true;
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            if (this.searchBox != null && !this.footerFocused) {
                return this.searchBox.charTyped(event);
            }
            return false;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            if (this.footerFocused && this.footerLabel != null) {
                output.add(NarratedElementType.TITLE, Component.literal(this.footerLabel + ", button"));
                output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to activate, Tab to return to list, Escape to close"));
                return;
            }
            if (this.selectedIndex >= 0 && this.selectedIndex < this.visible.size()) {
                DesignerSuggestion item = this.visible.get(this.selectedIndex);
                StringBuilder sb = new StringBuilder(item.title());
                if (item.subtitle() != null && !item.subtitle().isEmpty()) {
                    sb.append(", ").append(item.subtitle());
                }
                if (item.group() != null && !item.group().isEmpty()) {
                    sb.append(" in ").append(item.group());
                }
                output.add(NarratedElementType.TITLE, Component.literal(sb.toString()));
                int selectablePos = 0;
                int selectableTotal = 0;
                for (int i = 0; i < this.visible.size(); i++) {
                    if (!this.visible.get(i).isHeader()) {
                        selectableTotal++;
                        if (i == this.selectedIndex) selectablePos = selectableTotal;
                    }
                }
                output.add(NarratedElementType.POSITION, Component.literal(selectablePos + " of " + selectableTotal));
            } else {
                output.add(NarratedElementType.TITLE, Component.literal("Dropdown list, no matching entries"));
            }
            String usage = this.hasEmbeddedSearch
                    ? "Type to filter, Up and Down arrows to browse, Enter to select, Escape to close"
                    : "Up and Down arrows to browse, Enter to select, Escape to close";
            if (this.footerLabel != null) {
                usage += ", Tab for " + this.footerLabel;
            }
            output.add(NarratedElementType.USAGE, Component.literal(usage));
        }
    }

    /**
     * Inline multi-select checkbox popover for {@link EquipmentSlotGroup}s (no sub-screen detours).
     */
    public static final class SlotsCheckboxPopover implements Overlay {
        private static final int ROW_H = 18;
        private final int x;
        private final int y;
        private final int width;
        private final int height;
        private final EnumSet<EquipmentSlotGroup> slots;
        private final Runnable onChanged;
        private final Runnable onClose;
        private final EquipmentSlotGroup[] allSlots = EquipmentSlotGroup.values();
        private int focusedIndex = 0;
        private Runnable onNarrationChanged;

        public SlotsCheckboxPopover(int anchorX, int anchorY, int anchorH, int width, int screenW, int screenH,
                                    EnumSet<EquipmentSlotGroup> slots, Runnable onChanged, Runnable onClose) {
            this.width = Math.max(190, Math.min(width, 280));
            this.height = this.allSlots.length * ROW_H + 10;
            this.x = Mth.clamp(anchorX, 8, Math.max(8, screenW - this.width - 8));
            int below = anchorY + anchorH + 2;
            this.y = (below + this.height <= screenH - 8) ? below : Math.max(8, anchorY - this.height - 2);
            this.slots = slots;
            this.onChanged = onChanged;
            this.onClose = onClose;
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) this.onNarrationChanged.run();
        }

        private void toggleSlot(int idx) {
            if (idx < 0 || idx >= this.allSlots.length) return;
            DesignerTheme.playClickSound();
            EquipmentSlotGroup g = this.allSlots[idx];
            if (this.slots.contains(g)) {
                if (this.slots.size() > 1) {
                    this.slots.remove(g);
                }
            } else {
                this.slots.add(g);
            }
            this.onChanged.run();
            this.notifyNarration();
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            DesignerTheme.drawPanel(gui, this.x, this.y, this.width, this.height, DesignerTheme.POPUP_BG);
            int rowY = this.y + 5;
            for (int i = 0; i < this.allSlots.length; i++) {
                EquipmentSlotGroup group = this.allSlots[i];
                boolean hovered = DesignerTheme.hitTest(mouseX, mouseY, this.x + 3, rowY, this.width - 6, ROW_H);
                boolean focused = i == this.focusedIndex;
                if (focused) {
                    gui.fill(this.x + 3, rowY, this.x + this.width - 3, rowY + ROW_H, DesignerTheme.POPUP_ROW_SELECTED);
                    gui.outline(this.x + 3, rowY, this.width - 6, ROW_H, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                } else if (hovered) {
                    gui.fill(this.x + 3, rowY, this.x + this.width - 3, rowY + ROW_H, DesignerTheme.POPUP_ROW_HOVER);
                }
                boolean checked = this.slots.contains(group);
                int boxX = this.x + 8;
                int boxY = rowY + 3;
                gui.fill(boxX, boxY, boxX + 12, boxY + 12, DesignerTheme.INPUT_BG);
                DesignerTheme.drawBorder(gui, boxX, boxY, 12, 12, checked ? DesignerTheme.INPUT_BORDER_FOCUS : DesignerTheme.INPUT_BORDER_DEFAULT);
                if (checked) {
                    gui.text(font, "✔", boxX + 2, boxY + 2, DesignerTheme.BADGE_VALID, false);
                }
                gui.text(font, group.getSerializedName(), boxX + 18, rowY + 5,
                        checked ? DesignerTheme.LABEL_PRIMARY : DesignerTheme.LABEL_MUTED, false);
                rowY += ROW_H;
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();
            if (!DesignerTheme.hitTest(mx, my, this.x, this.y, this.width, this.height)) {
                this.onClose.run();
                return true;
            }
            int idx = (int) ((my - (this.y + 5)) / ROW_H);
            if (idx >= 0 && idx < this.allSlots.length) {
                this.focusedIndex = idx;
                toggleSlot(idx);
                return true;
            }
            return true;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (key == InputConstants.KEY_ESCAPE) {
                this.onClose.run();
                return true;
            }
            if (key == InputConstants.KEY_DOWN || (key == InputConstants.KEY_TAB && !event.hasShiftDown())) {
                this.focusedIndex = (this.focusedIndex + 1) % this.allSlots.length;
                notifyNarration();
                return true;
            }
            if (key == InputConstants.KEY_UP || (key == InputConstants.KEY_TAB && event.hasShiftDown())) {
                this.focusedIndex = Math.floorMod(this.focusedIndex - 1, this.allSlots.length);
                notifyNarration();
                return true;
            }
            if (key == InputConstants.KEY_HOME) {
                this.focusedIndex = 0;
                notifyNarration();
                return true;
            }
            if (key == InputConstants.KEY_END) {
                this.focusedIndex = this.allSlots.length - 1;
                notifyNarration();
                return true;
            }
            if (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                toggleSlot(this.focusedIndex);
                return true;
            }
            return true;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            EquipmentSlotGroup g = this.allSlots[Mth.clamp(this.focusedIndex, 0, this.allSlots.length - 1)];
            boolean checked = this.slots.contains(g);
            output.add(NarratedElementType.TITLE, Component.literal(
                    "Equipment slot " + g.getSerializedName() + ", " + (checked ? "checked" : "unchecked") + ", checkbox"));
            output.add(NarratedElementType.POSITION, Component.literal((this.focusedIndex + 1) + " of " + this.allSlots.length));
            output.add(NarratedElementType.USAGE, Component.literal("Up and Down arrows to browse, Space or Enter to toggle, Escape to close"));
        }
    }

    /**
     * Context menu popover (used by the header {@code File ▼} menu).
     */
    public static final class ContextMenuPopover implements Overlay {
        public record MenuItem(String label, String shortcut, boolean danger, boolean separator, Runnable action) {
            public static MenuItem of(String label, String shortcut, Runnable action) {
                return new MenuItem(label, shortcut, false, false, action);
            }

            public static MenuItem danger(String label, Runnable action) {
                return new MenuItem(label, "", true, false, action);
            }

            public static MenuItem sep() {
                return new MenuItem("", "", false, true, null);
            }
        }

        private static final int ITEM_H = 20;
        private static final int SEP_H = 7;

        private final int x;
        private final int y;
        private final int width;
        private final int height;
        private final List<MenuItem> items;
        private final Runnable onClose;
        private int focusedIndex = -1;
        private Runnable onNarrationChanged;

        public ContextMenuPopover(int anchorRightX, int anchorBottomY, int width, int screenW, int screenH,
                                  List<MenuItem> items, Runnable onClose) {
            this.width = width;
            this.items = items;
            this.onClose = onClose;
            int h = 8;
            for (int i = 0; i < items.size(); i++) {
                MenuItem item = items.get(i);
                h += item.separator() ? SEP_H : ITEM_H;
                if (!item.separator() && this.focusedIndex < 0) {
                    this.focusedIndex = i;
                }
            }
            this.height = h;
            this.x = Mth.clamp(anchorRightX - width, 8, Math.max(8, screenW - width - 8));
            int preferredY = anchorBottomY + 2;
            if (preferredY + this.height > screenH - 8) {
                preferredY = anchorBottomY - 20 - this.height - 2;
            }
            this.y = Mth.clamp(preferredY, 8, Math.max(8, screenH - this.height - 8));
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) this.onNarrationChanged.run();
        }

        private void moveFocus(int delta) {
            if (this.items.isEmpty()) return;
            int size = this.items.size();
            int start = this.focusedIndex < 0 ? 0 : this.focusedIndex;
            int idx = start;
            for (int step = 0; step < size; step++) {
                idx = Math.floorMod(idx + delta, size);
                if (!this.items.get(idx).separator()) {
                    this.focusedIndex = idx;
                    notifyNarration();
                    return;
                }
            }
        }

        private void activateFocused() {
            if (this.focusedIndex >= 0 && this.focusedIndex < this.items.size()) {
                MenuItem item = this.items.get(this.focusedIndex);
                if (!item.separator()) {
                    DesignerTheme.playClickSound();
                    this.onClose.run();
                    if (item.action() != null) {
                        item.action().run();
                    }
                }
            }
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            DesignerTheme.drawPanel(gui, this.x, this.y, this.width, this.height, DesignerTheme.POPUP_BG);
            int drawY = this.y + 4;
            for (int i = 0; i < this.items.size(); i++) {
                MenuItem item = this.items.get(i);
                if (item.separator()) {
                    gui.fill(this.x + 6, drawY + 3, this.x + this.width - 6, drawY + 4, DesignerTheme.SECTION_DIVIDER);
                    drawY += SEP_H;
                    continue;
                }
                boolean hover = DesignerTheme.hitTest(mouseX, mouseY, this.x + 3, drawY, this.width - 6, ITEM_H);
                boolean focused = i == this.focusedIndex;
                if (focused) {
                    gui.fill(this.x + 3, drawY, this.x + this.width - 3, drawY + ITEM_H,
                            item.danger() ? DesignerTheme.BTN_DANGER_BG : DesignerTheme.POPUP_ROW_SELECTED);
                    gui.outline(this.x + 3, drawY, this.width - 6, ITEM_H, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                } else if (hover) {
                    gui.fill(this.x + 3, drawY, this.x + this.width - 3, drawY + ITEM_H,
                            item.danger() ? DesignerTheme.BTN_DANGER_BG : DesignerTheme.POPUP_ROW_HOVER);
                }
                int textColor = item.danger() ? DesignerTheme.BADGE_ERROR : DesignerTheme.LABEL_PRIMARY;
                gui.text(font, item.label(), this.x + 8, drawY + 6, textColor, false);
                if (item.shortcut() != null && !item.shortcut().isEmpty()) {
                    int sw = font.width(item.shortcut());
                    gui.text(font, item.shortcut(), this.x + this.width - 8 - sw, drawY + 6, DesignerTheme.LABEL_SUBTITLE, false);
                }
                drawY += ITEM_H;
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();
            if (!DesignerTheme.hitTest(mx, my, this.x, this.y, this.width, this.height)) {
                this.onClose.run();
                return true;
            }
            int drawY = this.y + 4;
            for (int i = 0; i < this.items.size(); i++) {
                MenuItem item = this.items.get(i);
                int rh = item.separator() ? SEP_H : ITEM_H;
                if (!item.separator() && my >= drawY && my < drawY + rh) {
                    this.focusedIndex = i;
                    activateFocused();
                    return true;
                }
                drawY += rh;
            }
            return true;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (key == InputConstants.KEY_ESCAPE) {
                this.onClose.run();
                return true;
            }
            if (key == InputConstants.KEY_DOWN || (key == InputConstants.KEY_TAB && !event.hasShiftDown())) {
                moveFocus(1);
                return true;
            }
            if (key == InputConstants.KEY_UP || (key == InputConstants.KEY_TAB && event.hasShiftDown())) {
                moveFocus(-1);
                return true;
            }
            if (key == InputConstants.KEY_HOME) {
                for (int i = 0; i < this.items.size(); i++) {
                    if (!this.items.get(i).separator()) {
                        this.focusedIndex = i;
                        notifyNarration();
                        break;
                    }
                }
                return true;
            }
            if (key == InputConstants.KEY_END) {
                for (int i = this.items.size() - 1; i >= 0; i--) {
                    if (!this.items.get(i).separator()) {
                        this.focusedIndex = i;
                        notifyNarration();
                        break;
                    }
                }
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                activateFocused();
                return true;
            }
            return true;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            if (this.focusedIndex >= 0 && this.focusedIndex < this.items.size()) {
                MenuItem item = this.items.get(this.focusedIndex);
                StringBuilder sb = new StringBuilder(item.label());
                if (item.shortcut() != null && !item.shortcut().isEmpty()) {
                    sb.append(", shortcut ").append(item.shortcut());
                }
                if (item.danger()) {
                    sb.append(", destructive action");
                }
                sb.append(", menu item");
                output.add(NarratedElementType.TITLE, Component.literal(sb.toString()));

                int pos = 0;
                int total = 0;
                for (int i = 0; i < this.items.size(); i++) {
                    if (!this.items.get(i).separator()) {
                        total++;
                        if (i == this.focusedIndex) pos = total;
                    }
                }
                output.add(NarratedElementType.POSITION, Component.literal(pos + " of " + total));
            } else {
                output.add(NarratedElementType.TITLE, Component.literal("Context menu"));
            }
            output.add(NarratedElementType.USAGE, Component.literal("Up and Down arrows to browse, Enter to select, Escape to close"));
        }
    }

    /**
     * Transactional dirty-state guard modal with 3 actions: {@code [Save Draft]}, {@code [Discard Changes]}, {@code [Cancel]}.
     */
    public static final class DirtyConfirmModal implements Overlay {
        private static final String[] BUTTON_LABELS = {"Save Draft", "Discard Changes", "Cancel"};

        private final int screenW;
        private final int screenH;
        private final String actionLabel;
        private final Runnable onSaveAndProceed;
        private final Runnable onDiscardAndProceed;
        private final Runnable onCancel;

        private final int modalW = 340;
        private final int modalH = 114;
        private final int x;
        private final int y;
        private int focusedBtn = 0;
        private Runnable onNarrationChanged;

        public DirtyConfirmModal(int screenW, int screenH, String actionLabel,
                                 Runnable onSaveAndProceed, Runnable onDiscardAndProceed, Runnable onCancel) {
            this.screenW = screenW;
            this.screenH = screenH;
            this.actionLabel = actionLabel;
            this.onSaveAndProceed = onSaveAndProceed;
            this.onDiscardAndProceed = onDiscardAndProceed;
            this.onCancel = onCancel;
            this.x = (screenW - this.modalW) / 2;
            this.y = (screenH - this.modalH) / 2;
        }

        @Override
        public boolean isModal() {
            return true;
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) this.onNarrationChanged.run();
        }

        private void activateButton(int idx) {
            DesignerTheme.playClickSound();
            switch (idx) {
                case 0 -> this.onSaveAndProceed.run();
                case 1 -> this.onDiscardAndProceed.run();
                default -> this.onCancel.run();
            }
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            gui.fill(0, 0, this.screenW, this.screenH, DesignerTheme.MODAL_SCRIM);
            DesignerTheme.drawPanel(gui, this.x, this.y, this.modalW, this.modalH, DesignerTheme.PANEL_BG);

            gui.fill(this.x + 2, this.y + 2, this.x + this.modalW - 2, this.y + 24, DesignerTheme.PANEL_HEADER_BG);
            gui.text(font, "Unsaved Changes", this.x + 12, this.y + 9, DesignerTheme.SECTION_HEADER_TEXT, true);

            gui.text(font, "You have unsaved changes in this enchantment draft.", this.x + 12, this.y + 34, DesignerTheme.LABEL_PRIMARY, false);
            String sub = DesignerTheme.trimToWidth(font, "Before " + this.actionLabel + ":", this.modalW - 24);
            gui.text(font, sub, this.x + 12, this.y + 48, DesignerTheme.LABEL_SUBTITLE, false);

            int btnY = this.y + this.modalH - 30;
            int gap = 8;
            int saveW = 98;
            int discardW = 122;
            int cancelW = 80;
            int startX = this.x + (this.modalW - (saveW + discardW + cancelW + gap * 2)) / 2;

            drawModalBtn(gui, font, startX, btnY, saveW, 20, "Save Draft", mouseX, mouseY,
                    DesignerTheme.BTN_ACCENT_BG, DesignerTheme.BTN_ACCENT_HOVER, this.focusedBtn == 0);
            drawModalBtn(gui, font, startX + saveW + gap, btnY, discardW, 20, "Discard Changes", mouseX, mouseY,
                    DesignerTheme.BTN_DANGER_BG, DesignerTheme.BTN_DANGER_HOVER, this.focusedBtn == 1);
            drawModalBtn(gui, font, startX + saveW + discardW + gap * 2, btnY, cancelW, 20, "Cancel", mouseX, mouseY,
                    DesignerTheme.BTN_BG, DesignerTheme.BTN_HOVER_BG, this.focusedBtn == 2);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();
            int btnY = this.y + this.modalH - 30;
            int gap = 8;
            int saveW = 98;
            int discardW = 122;
            int cancelW = 80;
            int startX = this.x + (this.modalW - (saveW + discardW + cancelW + gap * 2)) / 2;

            if (DesignerTheme.hitTest(mx, my, startX, btnY, saveW, 20)) {
                activateButton(0);
                return true;
            }
            if (DesignerTheme.hitTest(mx, my, startX + saveW + gap, btnY, discardW, 20)) {
                activateButton(1);
                return true;
            }
            if (DesignerTheme.hitTest(mx, my, startX + saveW + discardW + gap * 2, btnY, cancelW, 20)) {
                activateButton(2);
                return true;
            }
            return true;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (key == InputConstants.KEY_ESCAPE) {
                this.onCancel.run();
                return true;
            }
            if (key == InputConstants.KEY_RIGHT || (key == InputConstants.KEY_TAB && !event.hasShiftDown())) {
                this.focusedBtn = (this.focusedBtn + 1) % 3;
                notifyNarration();
                return true;
            }
            if (key == InputConstants.KEY_LEFT || (key == InputConstants.KEY_TAB && event.hasShiftDown())) {
                this.focusedBtn = Math.floorMod(this.focusedBtn - 1, 3);
                notifyNarration();
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                activateButton(this.focusedBtn);
                return true;
            }
            return true;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, Component.literal(
                    "Unsaved Changes dialog. " + BUTTON_LABELS[this.focusedBtn] + ", button"));
            output.add(NarratedElementType.POSITION, Component.literal((this.focusedBtn + 1) + " of 3"));
            output.add(NarratedElementType.HINT, Component.literal(
                    "You have unsaved changes before " + this.actionLabel));
            output.add(NarratedElementType.USAGE, Component.literal(
                    "Use Tab or Left and Right arrows to choose, Enter or Space to confirm, Escape to cancel"));
        }
    }

    /**
     * Modal dialog for {@code + Create New Enchantment...} requesting a validated {@code namespace:path}
     * and starting template.
     */
    public static final class CreateNewModal implements Overlay {
        private static final int SLOT_ID = 0;
        private static final int SLOT_TEMPLATE = 1;
        private static final int SLOT_CREATE = 2;
        private static final int SLOT_CANCEL = 3;

        private final int screenW;
        private final int screenH;
        private final EditBox idBox;
        private EnchantmentDraftState.Template selectedTemplate = EnchantmentDraftState.Template.BLANK;
        private final java.util.function.BiConsumer<Identifier, EnchantmentDraftState.Template> onCreate;
        private final Runnable onCancel;

        private final int modalW = 360;
        private final int modalH = 186;
        private final int x;
        private final int y;
        private int focusSlot = SLOT_ID;
        private Runnable onNarrationChanged;

        public CreateNewModal(Font font, int screenW, int screenH,
                              java.util.function.BiConsumer<Identifier, EnchantmentDraftState.Template> onCreate,
                              Runnable onCancel) {
            this.screenW = screenW;
            this.screenH = screenH;
            this.onCreate = onCreate;
            this.onCancel = onCancel;
            this.x = (screenW - this.modalW) / 2;
            this.y = (screenH - this.modalH) / 2;

            this.idBox = new EditBox(font, this.x + 14, this.y + 48, this.modalW - 28, 20, Component.literal("Enchantment ID"));
            this.idBox.setMaxLength(128);
            this.idBox.setValue("enchantment_core:new_enchantment");
            this.idBox.setFocused(true);
        }

        @Override
        public boolean isModal() {
            return true;
        }

        @Override
        public boolean hasFocusedTextInput() {
            return this.focusSlot == SLOT_ID && this.idBox.isFocused();
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) this.onNarrationChanged.run();
        }

        private void setFocusSlot(int slot) {
            this.focusSlot = Math.floorMod(slot, 4);
            this.idBox.setFocused(this.focusSlot == SLOT_ID);
            notifyNarration();
        }

        private Identifier parsedId() {
            String raw = this.idBox.getValue().trim();
            if (!raw.contains(":")) return null;
            return Identifier.tryParse(raw);
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            gui.fill(0, 0, this.screenW, this.screenH, DesignerTheme.MODAL_SCRIM);
            DesignerTheme.drawPanel(gui, this.x, this.y, this.modalW, this.modalH, DesignerTheme.PANEL_BG);

            gui.fill(this.x + 2, this.y + 2, this.x + this.modalW - 2, this.y + 24, DesignerTheme.PANEL_HEADER_BG);
            gui.text(font, "Create New Enchantment", this.x + 12, this.y + 9, DesignerTheme.SECTION_HEADER_TEXT, true);

            gui.text(font, "Registry Identifier (namespace:path)", this.x + 14, this.y + 34, DesignerTheme.LABEL_PRIMARY, false);
            this.idBox.extractRenderState(gui, mouseX, mouseY, partialTick);

            Identifier validId = parsedId();
            if (validId == null) {
                DesignerTheme.drawBorder(gui, this.idBox.getX() - 1, this.idBox.getY() - 1, this.idBox.getWidth() + 2, this.idBox.getHeight() + 2, DesignerTheme.INPUT_BORDER_ERROR);
                gui.text(font, "Expected valid namespace:path (lowercase, digits, _, -, /).", this.x + 14, this.y + 72, DesignerTheme.BADGE_ERROR, false);
            } else {
                gui.text(font, "Valid identifier: " + validId, this.x + 14, this.y + 72, DesignerTheme.BADGE_VALID, false);
            }

            gui.text(font, "Template", this.x + 14, this.y + 90, DesignerTheme.LABEL_PRIMARY, false);

            EnchantmentDraftState.Template[] templates = EnchantmentDraftState.Template.values();
            int pillW = (this.modalW - 36) / 2;
            for (int i = 0; i < templates.length; i++) {
                int col = i % 2;
                int row = i / 2;
                int px = this.x + 14 + col * (pillW + 8);
                int py = this.y + 104 + row * 24;
                boolean active = templates[i] == this.selectedTemplate;
                boolean hover = DesignerTheme.hitTest(mouseX, mouseY, px, py, pillW, 20);
                DesignerTheme.drawVanillaButton(gui, px, py, pillW, 20, true, hover || active);
                if (active) {
                    DesignerTheme.drawBorder(gui, px, py, pillW, 20, DesignerTheme.SECTION_HEADER_TEXT);
                }
                if (active && this.focusSlot == SLOT_TEMPLATE) {
                    gui.outline(px - 1, py - 1, pillW + 2, 22, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                }
                gui.centeredText(font, templates[i].label, px + pillW / 2, py + 6,
                        active ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_PRIMARY);
            }

            int btnY = this.y + this.modalH - 28;
            drawModalBtn(gui, font, this.x + this.modalW - 186, btnY, 82, 20, "Create", mouseX, mouseY,
                    validId != null ? DesignerTheme.BTN_ACCENT_BG : DesignerTheme.BTN_DISABLED_BG,
                    validId != null ? DesignerTheme.BTN_ACCENT_HOVER : DesignerTheme.BTN_DISABLED_BG,
                    this.focusSlot == SLOT_CREATE);
            drawModalBtn(gui, font, this.x + this.modalW - 96, btnY, 82, 20, "Cancel", mouseX, mouseY,
                    DesignerTheme.BTN_BG, DesignerTheme.BTN_HOVER_BG,
                    this.focusSlot == SLOT_CANCEL);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();

            if (this.idBox.mouseClicked(event, isDoubleClick)) {
                setFocusSlot(SLOT_ID);
                return true;
            }

            EnchantmentDraftState.Template[] templates = EnchantmentDraftState.Template.values();
            int pillW = (this.modalW - 36) / 2;
            for (int i = 0; i < templates.length; i++) {
                int col = i % 2;
                int row = i / 2;
                int px = this.x + 14 + col * (pillW + 8);
                int py = this.y + 104 + row * 24;
                if (DesignerTheme.hitTest(mx, my, px, py, pillW, 20)) {
                    DesignerTheme.playClickSound();
                    this.selectedTemplate = templates[i];
                    setFocusSlot(SLOT_TEMPLATE);
                    return true;
                }
            }

            int btnY = this.y + this.modalH - 28;
            if (DesignerTheme.hitTest(mx, my, this.x + this.modalW - 186, btnY, 82, 20)) {
                Identifier id = parsedId();
                if (id != null) {
                    DesignerTheme.playClickSound();
                    this.onCreate.accept(id, this.selectedTemplate);
                }
                return true;
            }
            if (DesignerTheme.hitTest(mx, my, this.x + this.modalW - 96, btnY, 82, 20)) {
                DesignerTheme.playClickSound();
                this.onCancel.run();
                return true;
            }
            return true;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (key == InputConstants.KEY_ESCAPE) {
                this.onCancel.run();
                return true;
            }
            if (key == InputConstants.KEY_TAB) {
                setFocusSlot(this.focusSlot + (event.hasShiftDown() ? -1 : 1));
                return true;
            }
            if (DesignerShortcuts.matches(Config.KEY_APPLY_MODAL, event)) {
                Identifier id = parsedId();
                if (id != null) {
                    DesignerTheme.playClickSound();
                    this.onCreate.accept(id, this.selectedTemplate);
                }
                return true;
            }
            if (this.focusSlot == SLOT_TEMPLATE) {
                EnchantmentDraftState.Template[] templates = EnchantmentDraftState.Template.values();
                int idx = this.selectedTemplate.ordinal();
                if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_DOWN) {
                    this.selectedTemplate = templates[(idx + 1) % templates.length];
                    DesignerTheme.playClickSound();
                    notifyNarration();
                    return true;
                }
                if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_UP) {
                    this.selectedTemplate = templates[Math.floorMod(idx - 1, templates.length)];
                    DesignerTheme.playClickSound();
                    notifyNarration();
                    return true;
                }
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    setFocusSlot(SLOT_CREATE);
                    return true;
                }
                return true;
            }
            if (this.focusSlot == SLOT_CREATE) {
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    Identifier id = parsedId();
                    if (id != null) {
                        DesignerTheme.playClickSound();
                        this.onCreate.accept(id, this.selectedTemplate);
                    }
                    return true;
                }
                return true;
            }
            if (this.focusSlot == SLOT_CANCEL) {
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    DesignerTheme.playClickSound();
                    this.onCancel.run();
                    return true;
                }
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                Identifier id = parsedId();
                if (id != null) {
                    DesignerTheme.playClickSound();
                    this.onCreate.accept(id, this.selectedTemplate);
                }
                return true;
            }
            return this.idBox.keyPressed(event);
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            if (this.focusSlot == SLOT_ID) {
                return this.idBox.charTyped(event);
            }
            return false;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            Identifier validId = parsedId();
            switch (this.focusSlot) {
                case SLOT_ID -> {
                    this.idBox.updateNarration(output);
                    output.add(NarratedElementType.HINT, Component.literal(
                            validId != null ? "Valid identifier " + validId : "Invalid identifier, expected namespace colon path"));
                }
                case SLOT_TEMPLATE -> {
                    output.add(NarratedElementType.TITLE, Component.literal(
                            "Template: " + this.selectedTemplate.label + ", selector"));
                    output.add(NarratedElementType.USAGE, Component.literal(
                            "Use arrow keys to choose a template, Tab to continue"));
                }
                case SLOT_CREATE -> {
                    output.add(NarratedElementType.TITLE, Component.literal(
                            "Create, button" + (validId == null ? ", disabled" : "")));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to create"));
                }
                case SLOT_CANCEL -> {
                    output.add(NarratedElementType.TITLE, Component.literal("Cancel, button"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to cancel"));
                }
            }
            output.add(NarratedElementType.POSITION, Component.literal((this.focusSlot + 1) + " of 4 in Create New Enchantment"));
        }
    }

    /**
     * Config Overhauled-style guided search context menu anchored directly above the search bar.
     * Displays compact single-line rows with left-aligned tag syntax and right-aligned descriptions.
     */
    public static final class SearchGuidePopover implements Overlay {
        private static final int ROW_H = 14;
        private static final int MAX_VISIBLE_ROWS = 6;
        private static final int PAD = 2;

        public record GuideEntry(String token, String description) {}

        private final int anchorX;
        private final int anchorTopY;
        private final int anchorH;
        private final int width;
        private final List<GuideEntry> allEntries;
        private final Consumer<GuideEntry> onSelect;
        private final Runnable onClose;

        private final List<GuideEntry> filtered = new ArrayList<>();
        private int selectedIndex = 0;
        private int scrollIndex = 0;
        private int popupY;
        private int popupH;
        private Runnable onNarrationChanged;

        public SearchGuidePopover(
                int anchorX,
                int anchorTopY,
                int anchorH,
                int width,
                String initialFilter,
                List<GuideEntry> entries,
                Consumer<GuideEntry> onSelect,
                Runnable onClose
        ) {
            this.anchorX = anchorX;
            this.anchorTopY = anchorTopY;
            this.anchorH = anchorH;
            this.width = Math.max(180, width);
            this.allEntries = entries;
            this.onSelect = onSelect;
            this.onClose = onClose;
            this.setFilter(initialFilter);
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) this.onNarrationChanged.run();
        }

        public boolean isEmpty() {
            return this.filtered.isEmpty();
        }

        public void setFilter(String rawToken) {
            String q = rawToken == null ? "" : rawToken.trim().toLowerCase(java.util.Locale.ROOT);
            this.filtered.clear();
            for (GuideEntry e : this.allEntries) {
                if (q.isEmpty()
                        || e.token().toLowerCase(java.util.Locale.ROOT).startsWith(q)
                        || e.token().toLowerCase(java.util.Locale.ROOT).contains(q)
                        || e.description().toLowerCase(java.util.Locale.ROOT).contains(q)) {
                    this.filtered.add(e);
                }
            }
            this.selectedIndex = this.filtered.isEmpty() ? -1 : 0;
            this.scrollIndex = 0;
            recomputeHeight();
            notifyNarration();
        }

        private void recomputeHeight() {
            int visibleCount = Math.min(MAX_VISIBLE_ROWS, this.filtered.size());
            this.popupH = visibleCount == 0 ? 0 : (visibleCount * ROW_H + PAD * 2);
            this.popupY = Math.max(4, this.anchorTopY - this.popupH - 2);
        }

        private void ensureSelectedVisible() {
            if (this.selectedIndex < 0) return;
            if (this.selectedIndex < this.scrollIndex) {
                this.scrollIndex = this.selectedIndex;
            } else if (this.selectedIndex >= this.scrollIndex + MAX_VISIBLE_ROWS) {
                this.scrollIndex = this.selectedIndex - MAX_VISIBLE_ROWS + 1;
            }
            int maxScroll = Math.max(0, this.filtered.size() - MAX_VISIBLE_ROWS);
            this.scrollIndex = Mth.clamp(this.scrollIndex, 0, maxScroll);
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            if (this.filtered.isEmpty()) return;

            gui.fill(this.anchorX, this.popupY, this.anchorX + this.width, this.popupY + this.popupH, 0xEC101010);
            DesignerTheme.drawBorder(gui, this.anchorX, this.popupY, this.width, this.popupH, 0xFFB0B0B0);

            int visibleCount = Math.min(MAX_VISIBLE_ROWS, this.filtered.size());
            boolean hasScroll = this.filtered.size() > MAX_VISIBLE_ROWS;
            int contentRight = this.anchorX + this.width - (hasScroll ? 7 : 4);

            for (int i = 0; i < visibleCount; i++) {
                int idx = this.scrollIndex + i;
                if (idx >= this.filtered.size()) break;
                GuideEntry entry = this.filtered.get(idx);
                int ry = this.popupY + PAD + i * ROW_H;
                boolean hover = DesignerTheme.hitTest(mouseX, mouseY, this.anchorX + 1, ry, this.width - 2, ROW_H);
                boolean selected = idx == this.selectedIndex;
                if (hover) {
                    this.selectedIndex = idx;
                    selected = true;
                }
                if (selected) {
                    gui.fill(this.anchorX + 1, ry, this.anchorX + this.width - 1, ry + ROW_H, 0x45FFFFFF);
                }

                int tokenColor = selected ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_PRIMARY;
                String tok = entry.token();
                int tokW = font.width(tok);
                gui.text(font, tok, this.anchorX + 5, ry + 3, tokenColor, false);

                int availDescW = Math.max(20, contentRight - (this.anchorX + 5 + tokW + 8));
                String desc = DesignerTheme.trimToWidth(font, entry.description(), availDescW);
                int descW = font.width(desc);
                gui.text(font, desc, contentRight - descW, ry + 3, DesignerTheme.LABEL_SUBTITLE, false);
            }

            if (hasScroll) {
                int trackX = this.anchorX + this.width - 4;
                int trackY = this.popupY + PAD;
                int trackH = this.popupH - PAD * 2;
                gui.fill(trackX, trackY, trackX + 2, trackY + trackH, 0x60000000);
                int thumbH = Math.max(12, trackH * MAX_VISIBLE_ROWS / this.filtered.size());
                int maxScroll = Math.max(1, this.filtered.size() - MAX_VISIBLE_ROWS);
                int thumbY = trackY + (int) ((float) this.scrollIndex / maxScroll * (trackH - thumbH));
                gui.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, 0xFFB0B0B0);
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();
            if (!this.filtered.isEmpty() && DesignerTheme.hitTest(mx, my, this.anchorX, this.popupY, this.width, this.popupH)) {
                int relY = (int) (my - (this.popupY + PAD));
                int row = relY / ROW_H;
                int idx = this.scrollIndex + row;
                if (idx >= 0 && idx < this.filtered.size()) {
                    DesignerTheme.playClickSound();
                    this.onSelect.accept(this.filtered.get(idx));
                    return true;
                }
                return true;
            }
            // Clicking inside the search box itself keeps the guided menu open
            if (DesignerTheme.hitTest(mx, my, this.anchorX, this.anchorTopY, this.width, this.anchorH)) {
                return false;
            }
            this.onClose.run();
            return false;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            if (!this.filtered.isEmpty() && DesignerTheme.hitTest(mouseX, mouseY, this.anchorX, this.popupY, this.width, this.popupH)) {
                int maxScroll = Math.max(0, this.filtered.size() - MAX_VISIBLE_ROWS);
                if (maxScroll > 0) {
                    this.scrollIndex = Mth.clamp(this.scrollIndex - (int) Math.signum(scrollY), 0, maxScroll);
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (event.key() == InputConstants.KEY_ESCAPE) {
                this.onClose.run();
                return true;
            }
            if (this.filtered.isEmpty()) return false;
            if (event.key() == InputConstants.KEY_DOWN) {
                this.selectedIndex = (this.selectedIndex + 1) % this.filtered.size();
                ensureSelectedVisible();
                notifyNarration();
                return true;
            }
            if (event.key() == InputConstants.KEY_UP) {
                this.selectedIndex = Math.floorMod(this.selectedIndex - 1, this.filtered.size());
                ensureSelectedVisible();
                notifyNarration();
                return true;
            }
            if (event.key() == InputConstants.KEY_TAB || event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                if (this.selectedIndex >= 0 && this.selectedIndex < this.filtered.size()) {
                    DesignerTheme.playClickSound();
                    this.onSelect.accept(this.filtered.get(this.selectedIndex));
                    return true;
                }
            }
            return false;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            if (this.selectedIndex >= 0 && this.selectedIndex < this.filtered.size()) {
                GuideEntry e = this.filtered.get(this.selectedIndex);
                output.add(NarratedElementType.TITLE, Component.literal(
                        "Search filter suggestion " + e.token() + ", " + e.description()));
                output.add(NarratedElementType.POSITION, Component.literal(
                        (this.selectedIndex + 1) + " of " + this.filtered.size()));
                output.add(NarratedElementType.USAGE, Component.literal(
                        "Up and Down arrows to browse, Enter or Tab to insert, Escape to close"));
            }
        }
    }

    /**
     * Centered modal dialog for editing any text or registry-backed string entry without horizontal clipping.
     * Supports optional live-filtered registry suggestions and an optional boolean mode toggle (e.g. Translatable vs Literal).
     */
    public static final class TextEditModal implements Overlay {
        private static final int SUG_ROW_H = 18;
        private static final int MAX_SUG_ROWS = 6;
        private static final int SLOT_INPUT = 0;
        private static final int SLOT_TOGGLE = 1;
        private static final int SLOT_DONE = 2;
        private static final int SLOT_CANCEL = 3;

        private final int screenW;
        private final int screenH;
        private final String title;
        private final EditBox inputBox;
        private final List<DesignerSuggestion> allSuggestions;
        private final List<DesignerSuggestion> filteredSuggestions = new ArrayList<>();
        private final boolean hasToggle;
        private final String toggleOnLabel;
        private final String toggleOffLabel;
        private boolean toggleState;
        private final BiConsumer<String, Boolean> onApply;
        private final Runnable onCancel;

        private final int modalW;
        private final int modalH;
        private final int x;
        private final int y;
        private final int sugY;
        private final int sugH;
        private int sugScroll = 0;
        private int sugSelected = -1;
        private int focusSlot = SLOT_INPUT;
        private Runnable onNarrationChanged;

        public TextEditModal(
                Font font,
                int screenW,
                int screenH,
                String title,
                String initialValue,
                String hint,
                int maxLength,
                List<DesignerSuggestion> suggestions,
                Consumer<String> onApply,
                Runnable onCancel
        ) {
            this(font, screenW, screenH, title, initialValue, hint, maxLength, suggestions,
                    false, false, "", "", (val, ignored) -> onApply.accept(val), onCancel);
        }

        public TextEditModal(
                Font font,
                int screenW,
                int screenH,
                String title,
                String initialValue,
                String hint,
                int maxLength,
                List<DesignerSuggestion> suggestions,
                boolean hasToggle,
                boolean initialToggle,
                String toggleOnLabel,
                String toggleOffLabel,
                BiConsumer<String, Boolean> onApply,
                Runnable onCancel
        ) {
            this.screenW = screenW;
            this.screenH = screenH;
            this.title = title;
            this.allSuggestions = suggestions != null ? suggestions : List.of();
            this.hasToggle = hasToggle;
            this.toggleState = initialToggle;
            this.toggleOnLabel = toggleOnLabel != null ? toggleOnLabel : "ON";
            this.toggleOffLabel = toggleOffLabel != null ? toggleOffLabel : "OFF";
            this.onApply = onApply;
            this.onCancel = onCancel;

            boolean hasSugs = !this.allSuggestions.isEmpty();
            this.modalW = Math.min(360, Math.max(240, screenW - 24));
            this.sugH = hasSugs ? (MAX_SUG_ROWS * SUG_ROW_H + 4) : 0;
            this.modalH = 92 + (hasToggle ? 24 : 0) + (hasSugs ? (this.sugH + 6) : 0);
            this.x = (screenW - this.modalW) / 2;
            this.y = (screenH - this.modalH) / 2;

            int boxY = this.y + 32;
            this.inputBox = new EditBox(font, this.x + 12, boxY, this.modalW - 24, 20, Component.literal(title));
            this.inputBox.setMaxLength(Math.max(32, maxLength));
            this.inputBox.setValue(initialValue != null ? initialValue : "");
            if (hint != null && !hint.isEmpty()) {
                this.inputBox.setHint(Component.literal(hint));
            }
            this.inputBox.setFocused(true);
            this.inputBox.moveCursorToEnd(false);

            this.sugY = boxY + 24 + (hasToggle ? 24 : 0);
            if (hasSugs) {
                this.inputBox.setResponder(this::refilterSuggestions);
                this.refilterSuggestions(this.inputBox.getValue());
            }
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) this.onNarrationChanged.run();
        }

        @Override
        public boolean hasFocusedTextInput() {
            return this.focusSlot == SLOT_INPUT && this.inputBox.isFocused();
        }

        private int[] activeSlots() {
            return this.hasToggle
                    ? new int[]{SLOT_INPUT, SLOT_TOGGLE, SLOT_DONE, SLOT_CANCEL}
                    : new int[]{SLOT_INPUT, SLOT_DONE, SLOT_CANCEL};
        }

        private void setFocusSlot(int slot) {
            this.focusSlot = slot;
            this.inputBox.setFocused(slot == SLOT_INPUT);
            notifyNarration();
        }

        private void cycleFocus(int delta) {
            int[] slots = activeSlots();
            int curIdx = 0;
            for (int i = 0; i < slots.length; i++) {
                if (slots[i] == this.focusSlot) {
                    curIdx = i;
                    break;
                }
            }
            setFocusSlot(slots[Math.floorMod(curIdx + delta, slots.length)]);
        }

        private void refilterSuggestions(String query) {
            String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            this.filteredSuggestions.clear();
            for (DesignerSuggestion item : this.allSuggestions) {
                if (item.isHeader()) continue;
                if (q.isEmpty()
                        || item.value().toLowerCase(Locale.ROOT).contains(q)
                        || item.title().toLowerCase(Locale.ROOT).contains(q)) {
                    this.filteredSuggestions.add(item);
                }
            }
            this.sugScroll = 0;
            this.sugSelected = this.filteredSuggestions.isEmpty() ? -1 : 0;
        }

        @Override
        public boolean isModal() {
            return true;
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            gui.fill(0, 0, this.screenW, this.screenH, DesignerTheme.MODAL_SCRIM);
            DesignerTheme.drawPanel(gui, this.x, this.y, this.modalW, this.modalH, DesignerTheme.POPUP_BG);

            gui.fill(this.x + 1, this.y + 1, this.x + this.modalW - 1, this.y + 24, DesignerTheme.PANEL_HEADER_BG);
            gui.text(font, Component.literal(DesignerTheme.trimToWidthBold(font, this.title, this.modalW - 24)).withStyle(ChatFormatting.BOLD),
                    this.x + 12, this.y + 8, DesignerTheme.SECTION_HEADER_TEXT, true);

            this.inputBox.extractRenderState(gui, mouseX, mouseY, partialTick);

            if (this.hasToggle) {
                int ty = this.y + 56;
                int tw = this.modalW - 24;
                boolean tHover = DesignerTheme.hitTest(mouseX, mouseY, this.x + 12, ty, tw, 20);
                DesignerTheme.drawVanillaButton(gui, this.x + 12, ty, tw, 20, true, tHover || this.focusSlot == SLOT_TOGGLE);
                if (this.focusSlot == SLOT_TOGGLE) {
                    gui.outline(this.x + 11, ty - 1, tw + 2, 22, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                }
                String tLabel = this.toggleState ? this.toggleOnLabel : this.toggleOffLabel;
                gui.centeredText(font, tLabel, this.x + 12 + tw / 2, ty + 6,
                        this.toggleState ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_PRIMARY);
            }

            if (this.sugH > 0) {
                int sx = this.x + 12;
                int sw = this.modalW - 24;
                gui.fill(sx, this.sugY, sx + sw, this.sugY + this.sugH, DesignerTheme.INPUT_BG);
                DesignerTheme.drawBorder(gui, sx, this.sugY, sw, this.sugH, DesignerTheme.PANEL_BORDER_INNER);

                if (this.filteredSuggestions.isEmpty()) {
                    gui.centeredText(font, "No matching registry entries", sx + sw / 2, this.sugY + this.sugH / 2 - 4, DesignerTheme.LABEL_MUTED);
                } else {
                    int visible = Math.min(MAX_SUG_ROWS, this.filteredSuggestions.size());
                    for (int i = 0; i < visible; i++) {
                        int idx = this.sugScroll + i;
                        if (idx >= this.filteredSuggestions.size()) break;
                        DesignerSuggestion item = this.filteredSuggestions.get(idx);
                        int ry = this.sugY + 2 + i * SUG_ROW_H;
                        boolean hover = DesignerTheme.hitTest(mouseX, mouseY, sx + 2, ry, sw - 4, SUG_ROW_H);
                        boolean sel = idx == this.sugSelected;
                        if (hover) {
                            gui.fill(sx + 2, ry, sx + sw - 2, ry + SUG_ROW_H, DesignerTheme.POPUP_ROW_HOVER);
                        } else if (sel) {
                            gui.fill(sx + 2, ry, sx + sw - 2, ry + SUG_ROW_H, DesignerTheme.POPUP_ROW_SELECTED);
                        }
                        String label = DesignerTheme.trimToWidth(font, item.value(), sw - 16);
                        gui.text(font, label, sx + 6, ry + 5, sel ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_PRIMARY, false);
                    }
                }
            }

            int btnY = this.y + this.modalH - 28;
            int btnW = 90;
            drawModalBtn(gui, font, this.x + this.modalW - 12 - btnW * 2 - 6, btnY, btnW, 20, "Done", mouseX, mouseY,
                    DesignerTheme.BTN_ACCENT_BG, DesignerTheme.BTN_ACCENT_HOVER, this.focusSlot == SLOT_DONE);
            drawModalBtn(gui, font, this.x + this.modalW - 12 - btnW, btnY, btnW, 20, "Cancel", mouseX, mouseY,
                    DesignerTheme.BTN_BG, DesignerTheme.BTN_HOVER_BG, this.focusSlot == SLOT_CANCEL);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();
            if (this.inputBox.mouseClicked(event, isDoubleClick)) {
                setFocusSlot(SLOT_INPUT);
                return true;
            }
            if (this.hasToggle) {
                int ty = this.y + 56;
                if (DesignerTheme.hitTest(mx, my, this.x + 12, ty, this.modalW - 24, 20)) {
                    DesignerTheme.playClickSound();
                    this.toggleState = !this.toggleState;
                    setFocusSlot(SLOT_TOGGLE);
                    return true;
                }
            }
            if (this.sugH > 0 && DesignerTheme.hitTest(mx, my, this.x + 12, this.sugY, this.modalW - 24, this.sugH)) {
                int row = (int) ((my - (this.sugY + 2)) / SUG_ROW_H);
                int idx = this.sugScroll + row;
                if (idx >= 0 && idx < this.filteredSuggestions.size()) {
                    DesignerTheme.playClickSound();
                    this.sugSelected = idx;
                    this.inputBox.setValue(this.filteredSuggestions.get(idx).value());
                    this.inputBox.moveCursorToEnd(false);
                    setFocusSlot(SLOT_INPUT);
                    return true;
                }
            }
            int btnY = this.y + this.modalH - 28;
            int btnW = 90;
            int doneX = this.x + this.modalW - 12 - btnW * 2 - 6;
            int cancelX = this.x + this.modalW - 12 - btnW;
            if (DesignerTheme.hitTest(mx, my, doneX, btnY, btnW, 20)) {
                DesignerTheme.playClickSound();
                this.onApply.accept(this.inputBox.getValue(), this.toggleState);
                return true;
            }
            if (DesignerTheme.hitTest(mx, my, cancelX, btnY, btnW, 20)) {
                DesignerTheme.playClickSound();
                this.onCancel.run();
                return true;
            }
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            if (this.sugH > 0 && !this.filteredSuggestions.isEmpty()
                    && DesignerTheme.hitTest(mouseX, mouseY, this.x + 12, this.sugY, this.modalW - 24, this.sugH)) {
                int maxScroll = Math.max(0, this.filteredSuggestions.size() - MAX_SUG_ROWS);
                this.sugScroll = Mth.clamp(this.sugScroll - (int) Math.signum(scrollY), 0, maxScroll);
                return true;
            }
            return true;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (key == InputConstants.KEY_ESCAPE) {
                this.onCancel.run();
                return true;
            }
            if (DesignerShortcuts.matches(Config.KEY_APPLY_MODAL, event)) {
                DesignerTheme.playClickSound();
                this.onApply.accept(this.inputBox.getValue(), this.toggleState);
                return true;
            }
            if (key == InputConstants.KEY_TAB) {
                if (this.focusSlot == SLOT_INPUT && !event.hasShiftDown()
                        && !this.filteredSuggestions.isEmpty()
                        && this.sugSelected >= 0 && this.sugSelected < this.filteredSuggestions.size()) {
                    String sugVal = this.filteredSuggestions.get(this.sugSelected).value();
                    if (!sugVal.equals(this.inputBox.getValue())) {
                        this.inputBox.setValue(sugVal);
                        this.inputBox.moveCursorToEnd(false);
                        notifyNarration();
                        return true;
                    }
                }
                cycleFocus(event.hasShiftDown() ? -1 : 1);
                return true;
            }
            if (this.focusSlot == SLOT_TOGGLE) {
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    DesignerTheme.playClickSound();
                    this.toggleState = !this.toggleState;
                    notifyNarration();
                    return true;
                }
                return true;
            }
            if (this.focusSlot == SLOT_DONE) {
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    DesignerTheme.playClickSound();
                    this.onApply.accept(this.inputBox.getValue(), this.toggleState);
                    return true;
                }
                return true;
            }
            if (this.focusSlot == SLOT_CANCEL) {
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    DesignerTheme.playClickSound();
                    this.onCancel.run();
                    return true;
                }
                return true;
            }
            if (!this.filteredSuggestions.isEmpty()) {
                if (key == InputConstants.KEY_DOWN) {
                    this.sugSelected = (this.sugSelected + 1) % this.filteredSuggestions.size();
                    if (this.sugSelected < this.sugScroll) this.sugScroll = this.sugSelected;
                    else if (this.sugSelected >= this.sugScroll + MAX_SUG_ROWS) this.sugScroll = this.sugSelected - MAX_SUG_ROWS + 1;
                    notifyNarration();
                    return true;
                }
                if (key == InputConstants.KEY_UP) {
                    this.sugSelected = Math.floorMod(this.sugSelected - 1, this.filteredSuggestions.size());
                    if (this.sugSelected < this.sugScroll) this.sugScroll = this.sugSelected;
                    else if (this.sugSelected >= this.sugScroll + MAX_SUG_ROWS) this.sugScroll = this.sugSelected - MAX_SUG_ROWS + 1;
                    notifyNarration();
                    return true;
                }
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                DesignerTheme.playClickSound();
                this.onApply.accept(this.inputBox.getValue(), this.toggleState);
                return true;
            }
            return this.inputBox.keyPressed(event);
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            if (this.focusSlot == SLOT_INPUT) {
                return this.inputBox.charTyped(event);
            }
            return false;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            int[] slots = activeSlots();
            int pos = 1;
            for (int i = 0; i < slots.length; i++) {
                if (slots[i] == this.focusSlot) {
                    pos = i + 1;
                    break;
                }
            }
            switch (this.focusSlot) {
                case SLOT_INPUT -> {
                    this.inputBox.updateNarration(output);
                    if (!this.filteredSuggestions.isEmpty() && this.sugSelected >= 0 && this.sugSelected < this.filteredSuggestions.size()) {
                        output.add(NarratedElementType.HINT, Component.literal(
                                "Suggestion: " + this.filteredSuggestions.get(this.sugSelected).value()
                                        + " (" + (this.sugSelected + 1) + " of " + this.filteredSuggestions.size() + ")"));
                        output.add(NarratedElementType.USAGE, Component.literal(
                                "Up and Down arrows to browse suggestions, Tab to autocomplete or move focus, Enter to apply"));
                    } else {
                        output.add(NarratedElementType.USAGE, Component.literal("Type to edit, Enter to apply, Tab to move focus"));
                    }
                }
                case SLOT_TOGGLE -> {
                    String tLabel = this.toggleState ? this.toggleOnLabel : this.toggleOffLabel;
                    output.add(NarratedElementType.TITLE, Component.literal(tLabel + ", toggle"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Space or Enter to toggle"));
                }
                case SLOT_DONE -> {
                    output.add(NarratedElementType.TITLE, Component.literal("Done, button"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to apply changes"));
                }
                case SLOT_CANCEL -> {
                    output.add(NarratedElementType.TITLE, Component.literal("Cancel, button"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to cancel"));
                }
            }
            output.add(NarratedElementType.POSITION, Component.literal(pos + " of " + slots.length + " in " + this.title));
        }
    }

    /**
     * Centered Config Overhauled-style modal for editing ordered string/tag/number lists
     * (e.g. {@code Exclusive Set}, LBV {@code lookup} values) with reorder, remove, add, and optional registry suggestions.
     */
    public static final class StringListModal implements Overlay {
        private static final int ROW_H = 20;
        private static final int MAX_LIST_ROWS = 6;
        private static final int SUG_ROW_H = 16;
        private static final int MAX_SUG_ROWS = 4;

        private static final int SLOT_ITEMS = 0;
        private static final int SLOT_ADD_BOX = 1;
        private static final int SLOT_ADD_BTN = 2;
        private static final int SLOT_SUGGESTIONS = 3;
        private static final int SLOT_DONE = 4;
        private static final int SLOT_CANCEL = 5;

        private final int screenW;
        private final int screenH;
        private final String title;
        private final List<String> items;
        private final EditBox addBox;
        private final List<DesignerSuggestion> allSuggestions;
        private final List<DesignerSuggestion> filteredSuggestions = new ArrayList<>();
        private final Consumer<List<String>> onApply;
        private final Runnable onCancel;

        private final int modalW;
        private final int modalH;
        private final int x;
        private final int y;
        private final int listY;
        private final int listH;
        private final int addY;
        private final int sugY;
        private final int sugH;
        private int listScroll = 0;
        private int sugScroll = 0;
        private int selectedItemIdx = 0;
        private int selectedSugIdx = 0;
        private int focusSlot = SLOT_ADD_BOX;
        private Runnable onNarrationChanged;

        public StringListModal(
                Font font,
                int screenW,
                int screenH,
                String title,
                List<String> initialItems,
                String addHint,
                List<DesignerSuggestion> suggestions,
                Consumer<List<String>> onApply,
                Runnable onCancel
        ) {
            this.screenW = screenW;
            this.screenH = screenH;
            this.title = title;
            this.items = new ArrayList<>(initialItems != null ? initialItems : List.of());
            this.allSuggestions = suggestions != null ? suggestions : List.of();
            this.onApply = onApply;
            this.onCancel = onCancel;

            boolean hasSugs = !this.allSuggestions.isEmpty();
            this.modalW = Math.min(360, Math.max(250, screenW - 24));
            this.listH = MAX_LIST_ROWS * ROW_H + 4;
            this.sugH = hasSugs ? (MAX_SUG_ROWS * SUG_ROW_H + 4) : 0;
            this.modalH = 30 + this.listH + 28 + (hasSugs ? (this.sugH + 4) : 0) + 32;
            this.x = (screenW - this.modalW) / 2;
            this.y = (screenH - this.modalH) / 2;
            this.listY = this.y + 30;
            this.addY = this.listY + this.listH + 4;
            this.sugY = this.addY + 24;

            int addW = this.modalW - 24 - 44;
            this.addBox = new EditBox(font, this.x + 12, this.addY, addW, 20, Component.literal("Add element"));
            this.addBox.setMaxLength(160);
            if (addHint != null && !addHint.isEmpty()) {
                this.addBox.setHint(Component.literal(addHint));
            }
            this.addBox.setFocused(true);
            if (hasSugs) {
                this.addBox.setResponder(this::refilterSuggestions);
                this.refilterSuggestions("");
            }
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) this.onNarrationChanged.run();
        }

        @Override
        public boolean hasFocusedTextInput() {
            return this.focusSlot == SLOT_ADD_BOX && this.addBox.isFocused();
        }

        private List<Integer> activeSlots() {
            List<Integer> slots = new ArrayList<>();
            if (!this.items.isEmpty()) slots.add(SLOT_ITEMS);
            slots.add(SLOT_ADD_BOX);
            slots.add(SLOT_ADD_BTN);
            if (this.sugH > 0 && !this.filteredSuggestions.isEmpty()) slots.add(SLOT_SUGGESTIONS);
            slots.add(SLOT_DONE);
            slots.add(SLOT_CANCEL);
            return slots;
        }

        private void setFocusSlot(int slot) {
            this.focusSlot = slot;
            this.addBox.setFocused(slot == SLOT_ADD_BOX);
            if (slot == SLOT_ITEMS && !this.items.isEmpty()) {
                this.selectedItemIdx = Mth.clamp(this.selectedItemIdx, 0, this.items.size() - 1);
                ensureItemVisible();
            } else if (slot == SLOT_SUGGESTIONS && !this.filteredSuggestions.isEmpty()) {
                this.selectedSugIdx = Mth.clamp(this.selectedSugIdx, 0, this.filteredSuggestions.size() - 1);
                ensureSugVisible();
            }
            notifyNarration();
        }

        private void cycleFocus(int delta) {
            List<Integer> slots = activeSlots();
            int cur = slots.indexOf(this.focusSlot);
            if (cur < 0) cur = 0;
            int next = Math.floorMod(cur + delta, slots.size());
            setFocusSlot(slots.get(next));
        }

        private void ensureItemVisible() {
            if (this.items.isEmpty()) return;
            if (this.selectedItemIdx < this.listScroll) this.listScroll = this.selectedItemIdx;
            else if (this.selectedItemIdx >= this.listScroll + MAX_LIST_ROWS) this.listScroll = this.selectedItemIdx - MAX_LIST_ROWS + 1;
            this.listScroll = Mth.clamp(this.listScroll, 0, Math.max(0, this.items.size() - MAX_LIST_ROWS));
        }

        private void ensureSugVisible() {
            if (this.filteredSuggestions.isEmpty()) return;
            if (this.selectedSugIdx < this.sugScroll) this.sugScroll = this.selectedSugIdx;
            else if (this.selectedSugIdx >= this.sugScroll + MAX_SUG_ROWS) this.sugScroll = this.selectedSugIdx - MAX_SUG_ROWS + 1;
            this.sugScroll = Mth.clamp(this.sugScroll, 0, Math.max(0, this.filteredSuggestions.size() - MAX_SUG_ROWS));
        }

        private void refilterSuggestions(String query) {
            String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            this.filteredSuggestions.clear();
            for (DesignerSuggestion item : this.allSuggestions) {
                if (item.isHeader()) continue;
                if (q.isEmpty()
                        || item.value().toLowerCase(Locale.ROOT).contains(q)
                        || item.title().toLowerCase(Locale.ROOT).contains(q)) {
                    this.filteredSuggestions.add(item);
                }
            }
            this.sugScroll = 0;
            this.selectedSugIdx = 0;
        }

        private void commitAddInput() {
            String val = this.addBox.getValue().trim();
            if (!val.isEmpty()) {
                this.items.add(val);
                this.addBox.setValue("");
                this.selectedItemIdx = this.items.size() - 1;
                ensureItemVisible();
                notifyNarration();
            }
        }

        @Override
        public boolean isModal() {
            return true;
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            gui.fill(0, 0, this.screenW, this.screenH, DesignerTheme.MODAL_SCRIM);
            DesignerTheme.drawPanel(gui, this.x, this.y, this.modalW, this.modalH, DesignerTheme.POPUP_BG);

            gui.fill(this.x + 1, this.y + 1, this.x + this.modalW - 1, this.y + 24, DesignerTheme.PANEL_HEADER_BG);
            String hdr = this.title + " (" + this.items.size() + ")";
            gui.text(font, Component.literal(DesignerTheme.trimToWidthBold(font, hdr, this.modalW - 24)).withStyle(ChatFormatting.BOLD),
                    this.x + 12, this.y + 8, DesignerTheme.SECTION_HEADER_TEXT, true);

            // Current items list
            int lx = this.x + 12;
            int lw = this.modalW - 24;
            gui.fill(lx, this.listY, lx + lw, this.listY + this.listH, DesignerTheme.INPUT_BG);
            DesignerTheme.drawBorder(gui, lx, this.listY, lw, this.listH,
                    this.focusSlot == SLOT_ITEMS ? DesignerTheme.CO_ROW_FOCUSED_OUTLINE : DesignerTheme.PANEL_BORDER_INNER);

            if (this.items.isEmpty()) {
                gui.centeredText(font, "(Empty list — add items below)", lx + lw / 2, this.listY + this.listH / 2 - 4, DesignerTheme.LABEL_MUTED);
            } else {
                int maxScroll = Math.max(0, this.items.size() - MAX_LIST_ROWS);
                this.listScroll = Mth.clamp(this.listScroll, 0, maxScroll);
                int visible = Math.min(MAX_LIST_ROWS, this.items.size());
                for (int i = 0; i < visible; i++) {
                    int idx = this.listScroll + i;
                    int ry = this.listY + 2 + i * ROW_H;
                    boolean rowHover = DesignerTheme.hitTest(mouseX, mouseY, lx + 2, ry, lw - 4, ROW_H);
                    boolean rowFocused = this.focusSlot == SLOT_ITEMS && idx == this.selectedItemIdx;
                    if (rowFocused) {
                        gui.fill(lx + 2, ry, lx + lw - 2, ry + ROW_H, DesignerTheme.POPUP_ROW_SELECTED);
                        gui.outline(lx + 2, ry, lw - 4, ROW_H, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                    } else if (rowHover) {
                        gui.fill(lx + 2, ry, lx + lw - 2, ry + ROW_H, 0x22FFFFFF);
                    }

                    int delX = lx + lw - 22;
                    int dnX = delX - 18;
                    int upX = dnX - 18;
                    int textMaxW = Math.max(40, upX - (lx + 6) - 4);
                    gui.text(font, DesignerTheme.trimToWidth(font, this.items.get(idx), textMaxW),
                            lx + 6, ry + 6, DesignerTheme.LABEL_PRIMARY, false);

                    boolean canUp = idx > 0;
                    boolean canDn = idx < this.items.size() - 1;
                    DesignerTheme.drawVanillaButton(gui, upX, ry, 16, ROW_H, canUp, canUp && DesignerTheme.hitTest(mouseX, mouseY, upX, ry, 16, ROW_H));
                    gui.centeredText(font, "▲", upX + 8, ry + 6, canUp ? DesignerTheme.LABEL_PRIMARY : DesignerTheme.LABEL_DISABLED);
                    DesignerTheme.drawVanillaButton(gui, dnX, ry, 16, ROW_H, canDn, canDn && DesignerTheme.hitTest(mouseX, mouseY, dnX, ry, 16, ROW_H));
                    gui.centeredText(font, "▼", dnX + 8, ry + 6, canDn ? DesignerTheme.LABEL_PRIMARY : DesignerTheme.LABEL_DISABLED);
                    DesignerTheme.drawVanillaButton(gui, delX, ry, 20, ROW_H, true, DesignerTheme.hitTest(mouseX, mouseY, delX, ry, 20, ROW_H));
                    gui.centeredText(font, "×", delX + 10, ry + 6, 0xFFFF7777);
                }
            }

            // Add input + [+ Add] button
            this.addBox.extractRenderState(gui, mouseX, mouseY, partialTick);
            int addBtnX = this.x + this.modalW - 12 - 40;
            boolean addHover = DesignerTheme.hitTest(mouseX, mouseY, addBtnX, this.addY, 40, 20);
            DesignerTheme.drawVanillaButton(gui, addBtnX, this.addY, 40, 20, true, addHover || this.focusSlot == SLOT_ADD_BTN);
            if (this.focusSlot == SLOT_ADD_BTN) {
                gui.outline(addBtnX - 1, this.addY - 1, 42, 22, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            gui.centeredText(font, "+ Add", addBtnX + 20, this.addY + 6, DesignerTheme.LABEL_PRIMARY);

            // Optional registry suggestion strip
            if (this.sugH > 0) {
                gui.fill(lx, this.sugY, lx + lw, this.sugY + this.sugH, DesignerTheme.INPUT_BG);
                DesignerTheme.drawBorder(gui, lx, this.sugY, lw, this.sugH,
                        this.focusSlot == SLOT_SUGGESTIONS ? DesignerTheme.CO_ROW_FOCUSED_OUTLINE : DesignerTheme.PANEL_BORDER_INNER);
                int visible = Math.min(MAX_SUG_ROWS, this.filteredSuggestions.size());
                for (int i = 0; i < visible; i++) {
                    int idx = this.sugScroll + i;
                    if (idx >= this.filteredSuggestions.size()) break;
                    DesignerSuggestion item = this.filteredSuggestions.get(idx);
                    int ry = this.sugY + 2 + i * SUG_ROW_H;
                    boolean hover = DesignerTheme.hitTest(mouseX, mouseY, lx + 2, ry, lw - 4, SUG_ROW_H);
                    boolean sel = this.focusSlot == SLOT_SUGGESTIONS && idx == this.selectedSugIdx;
                    if (sel) {
                        gui.fill(lx + 2, ry, lx + lw - 2, ry + SUG_ROW_H, DesignerTheme.POPUP_ROW_SELECTED);
                        gui.outline(lx + 2, ry, lw - 4, SUG_ROW_H, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
                    } else if (hover) {
                        gui.fill(lx + 2, ry, lx + lw - 2, ry + SUG_ROW_H, DesignerTheme.POPUP_ROW_HOVER);
                    }
                    gui.text(font, DesignerTheme.trimToWidth(font, "+ " + item.value(), lw - 12),
                            lx + 6, ry + 4, (sel || hover) ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_SUBTITLE, false);
                }
            }

            // Footer buttons: [Done] [Cancel]
            int btnY = this.y + this.modalH - 28;
            int btnW = 90;
            drawModalBtn(gui, font, this.x + this.modalW - 12 - btnW * 2 - 6, btnY, btnW, 20, "Done", mouseX, mouseY,
                    DesignerTheme.BTN_ACCENT_BG, DesignerTheme.BTN_ACCENT_HOVER, this.focusSlot == SLOT_DONE);
            drawModalBtn(gui, font, this.x + this.modalW - 12 - btnW, btnY, btnW, 20, "Cancel", mouseX, mouseY,
                    DesignerTheme.BTN_BG, DesignerTheme.BTN_HOVER_BG, this.focusSlot == SLOT_CANCEL);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();
            int lx = this.x + 12;
            int lw = this.modalW - 24;

            if (this.addBox.mouseClicked(event, isDoubleClick)) {
                setFocusSlot(SLOT_ADD_BOX);
                return true;
            }

            int addBtnX = this.x + this.modalW - 12 - 40;
            if (DesignerTheme.hitTest(mx, my, addBtnX, this.addY, 40, 20)) {
                DesignerTheme.playClickSound();
                this.commitAddInput();
                return true;
            }

            // List item action buttons
            if (DesignerTheme.hitTest(mx, my, lx, this.listY, lw, this.listH)) {
                int row = (int) ((my - (this.listY + 2)) / ROW_H);
                int idx = this.listScroll + row;
                if (idx >= 0 && idx < this.items.size()) {
                    this.selectedItemIdx = idx;
                    int delX = lx + lw - 22;
                    int dnX = delX - 18;
                    int upX = dnX - 18;
                    if (mx >= delX && mx < delX + 20) {
                        DesignerTheme.playClickSound();
                        this.items.remove(idx);
                        if (this.items.isEmpty()) setFocusSlot(SLOT_ADD_BOX);
                        else {
                            this.selectedItemIdx = Math.min(idx, this.items.size() - 1);
                            notifyNarration();
                        }
                        return true;
                    }
                    if (mx >= dnX && mx < dnX + 16 && idx < this.items.size() - 1) {
                        DesignerTheme.playClickSound();
                        String m = this.items.remove(idx);
                        this.items.add(idx + 1, m);
                        this.selectedItemIdx = idx + 1;
                        setFocusSlot(SLOT_ITEMS);
                        return true;
                    }
                    if (mx >= upX && mx < upX + 16 && idx > 0) {
                        DesignerTheme.playClickSound();
                        String m = this.items.remove(idx);
                        this.items.add(idx - 1, m);
                        this.selectedItemIdx = idx - 1;
                        setFocusSlot(SLOT_ITEMS);
                        return true;
                    }
                    setFocusSlot(SLOT_ITEMS);
                }
                return true;
            }

            // Suggestion strip click adds directly
            if (this.sugH > 0 && DesignerTheme.hitTest(mx, my, lx, this.sugY, lw, this.sugH)) {
                int row = (int) ((my - (this.sugY + 2)) / SUG_ROW_H);
                int idx = this.sugScroll + row;
                if (idx >= 0 && idx < this.filteredSuggestions.size()) {
                    DesignerTheme.playClickSound();
                    String val = this.filteredSuggestions.get(idx).value();
                    if (!this.items.contains(val)) {
                        this.items.add(val);
                    }
                    this.addBox.setValue("");
                    notifyNarration();
                    return true;
                }
            }

            int btnY = this.y + this.modalH - 28;
            int btnW = 90;
            int doneX = this.x + this.modalW - 12 - btnW * 2 - 6;
            int cancelX = this.x + this.modalW - 12 - btnW;
            if (DesignerTheme.hitTest(mx, my, doneX, btnY, btnW, 20)) {
                DesignerTheme.playClickSound();
                this.onApply.accept(new ArrayList<>(this.items));
                return true;
            }
            if (DesignerTheme.hitTest(mx, my, cancelX, btnY, btnW, 20)) {
                DesignerTheme.playClickSound();
                this.onCancel.run();
                return true;
            }
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            int lx = this.x + 12;
            int lw = this.modalW - 24;
            if (DesignerTheme.hitTest(mouseX, mouseY, lx, this.listY, lw, this.listH)) {
                int maxScroll = Math.max(0, this.items.size() - MAX_LIST_ROWS);
                this.listScroll = Mth.clamp(this.listScroll - (int) Math.signum(scrollY), 0, maxScroll);
                return true;
            }
            if (this.sugH > 0 && DesignerTheme.hitTest(mouseX, mouseY, lx, this.sugY, lw, this.sugH)) {
                int maxScroll = Math.max(0, this.filteredSuggestions.size() - MAX_SUG_ROWS);
                this.sugScroll = Mth.clamp(this.sugScroll - (int) Math.signum(scrollY), 0, maxScroll);
                return true;
            }
            return true;
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (key == InputConstants.KEY_ESCAPE) {
                this.onCancel.run();
                return true;
            }
            if (DesignerShortcuts.matches(Config.KEY_APPLY_MODAL, event)) {
                DesignerTheme.playClickSound();
                this.onApply.accept(new ArrayList<>(this.items));
                return true;
            }
            if (key == InputConstants.KEY_TAB) {
                cycleFocus(event.hasShiftDown() ? -1 : 1);
                return true;
            }

            switch (this.focusSlot) {
                case SLOT_ITEMS -> {
                    if (this.items.isEmpty()) {
                        setFocusSlot(SLOT_ADD_BOX);
                        return true;
                    }
                    if (key == InputConstants.KEY_UP) {
                        if (event.hasAltDown() || event.hasShiftDown()) {
                            if (this.selectedItemIdx > 0) {
                                String m = this.items.remove(this.selectedItemIdx);
                                this.selectedItemIdx--;
                                this.items.add(this.selectedItemIdx, m);
                                DesignerTheme.playClickSound();
                            }
                        } else {
                            this.selectedItemIdx = Math.floorMod(this.selectedItemIdx - 1, this.items.size());
                        }
                        ensureItemVisible();
                        notifyNarration();
                        return true;
                    }
                    if (key == InputConstants.KEY_DOWN) {
                        if (event.hasAltDown() || event.hasShiftDown()) {
                            if (this.selectedItemIdx < this.items.size() - 1) {
                                String m = this.items.remove(this.selectedItemIdx);
                                this.selectedItemIdx++;
                                this.items.add(this.selectedItemIdx, m);
                                DesignerTheme.playClickSound();
                            }
                        } else {
                            this.selectedItemIdx = (this.selectedItemIdx + 1) % this.items.size();
                        }
                        ensureItemVisible();
                        notifyNarration();
                        return true;
                    }
                    if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) {
                        DesignerTheme.playClickSound();
                        this.items.remove(this.selectedItemIdx);
                        if (this.items.isEmpty()) {
                            setFocusSlot(SLOT_ADD_BOX);
                        } else {
                            this.selectedItemIdx = Math.min(this.selectedItemIdx, this.items.size() - 1);
                            ensureItemVisible();
                            notifyNarration();
                        }
                        return true;
                    }
                    return true;
                }
                case SLOT_ADD_BTN -> {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        DesignerTheme.playClickSound();
                        this.commitAddInput();
                        return true;
                    }
                    return true;
                }
                case SLOT_SUGGESTIONS -> {
                    if (this.filteredSuggestions.isEmpty()) {
                        setFocusSlot(SLOT_DONE);
                        return true;
                    }
                    if (key == InputConstants.KEY_UP) {
                        this.selectedSugIdx = Math.floorMod(this.selectedSugIdx - 1, this.filteredSuggestions.size());
                        ensureSugVisible();
                        notifyNarration();
                        return true;
                    }
                    if (key == InputConstants.KEY_DOWN) {
                        this.selectedSugIdx = (this.selectedSugIdx + 1) % this.filteredSuggestions.size();
                        ensureSugVisible();
                        notifyNarration();
                        return true;
                    }
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        DesignerTheme.playClickSound();
                        String val = this.filteredSuggestions.get(this.selectedSugIdx).value();
                        if (!this.items.contains(val)) {
                            this.items.add(val);
                        }
                        this.addBox.setValue("");
                        notifyNarration();
                        return true;
                    }
                    return true;
                }
                case SLOT_DONE -> {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        DesignerTheme.playClickSound();
                        this.onApply.accept(new ArrayList<>(this.items));
                        return true;
                    }
                    return true;
                }
                case SLOT_CANCEL -> {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        DesignerTheme.playClickSound();
                        this.onCancel.run();
                        return true;
                    }
                    return true;
                }
                default -> {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                        if (!this.addBox.getValue().trim().isEmpty()) {
                            DesignerTheme.playClickSound();
                            this.commitAddInput();
                        } else {
                            DesignerTheme.playClickSound();
                            this.onApply.accept(new ArrayList<>(this.items));
                        }
                        return true;
                    }
                    return this.addBox.keyPressed(event);
                }
            }
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            if (this.focusSlot == SLOT_ADD_BOX) {
                return this.addBox.charTyped(event);
            }
            return false;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            switch (this.focusSlot) {
                case SLOT_ITEMS -> {
                    if (!this.items.isEmpty()) {
                        int idx = Mth.clamp(this.selectedItemIdx, 0, this.items.size() - 1);
                        output.add(NarratedElementType.TITLE, Component.literal(
                                "List item: " + this.items.get(idx)));
                        output.add(NarratedElementType.POSITION, Component.literal(
                                (idx + 1) + " of " + this.items.size() + " items"));
                        output.add(NarratedElementType.USAGE, Component.literal(
                                "Up and Down to browse, Shift+Up or Down to reorder, Delete to remove, Tab to move focus"));
                    }
                }
                case SLOT_ADD_BOX -> {
                    this.addBox.updateNarration(output);
                    output.add(NarratedElementType.USAGE, Component.literal(
                            "Type a value and press Enter to add, or Tab to move focus"));
                }
                case SLOT_ADD_BTN -> {
                    output.add(NarratedElementType.TITLE, Component.literal("Add item, button"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to add"));
                }
                case SLOT_SUGGESTIONS -> {
                    if (!this.filteredSuggestions.isEmpty()) {
                        int idx = Mth.clamp(this.selectedSugIdx, 0, this.filteredSuggestions.size() - 1);
                        output.add(NarratedElementType.TITLE, Component.literal(
                                "Add suggestion: " + this.filteredSuggestions.get(idx).value()));
                        output.add(NarratedElementType.POSITION, Component.literal(
                                (idx + 1) + " of " + this.filteredSuggestions.size() + " suggestions"));
                        output.add(NarratedElementType.USAGE, Component.literal(
                                "Up and Down to browse, Enter to add to list"));
                    }
                }
                case SLOT_DONE -> {
                    output.add(NarratedElementType.TITLE, Component.literal("Done, button. " + this.items.size() + " items"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to apply list"));
                }
                case SLOT_CANCEL -> {
                    output.add(NarratedElementType.TITLE, Component.literal("Cancel, button"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to cancel"));
                }
            }
        }
    }

    /**
     * Centered modal popup with a multiline {@link CodeTextArea}, live validation, and JSON formatting
     * (used for {@code Requirements} conditions and inline JSON editing).
     */
    public static final class JsonEditModal implements Overlay {
        private static final int SLOT_CODE = 0;
        private static final int SLOT_FORMAT = 1;
        private static final int SLOT_APPLY = 2;
        private static final int SLOT_CANCEL = 3;

        private final int screenW;
        private final int screenH;
        private final String title;
        private final CodeTextArea codeArea;
        private final Function<String, String> validator;
        private final Consumer<String> onApply;
        private final Runnable onCancel;

        private final int modalW;
        private final int modalH;
        private final int x;
        private final int y;
        private String currentText;
        private String currentError;
        private int focusSlot = SLOT_CODE;
        private Runnable onNarrationChanged;

        public JsonEditModal(
                Font font,
                int screenW,
                int screenH,
                String title,
                String initialJson,
                Function<String, String> validator,
                Consumer<String> onApply,
                Runnable onCancel
        ) {
            this.screenW = screenW;
            this.screenH = screenH;
            this.title = title;
            this.validator = validator;
            this.onApply = onApply;
            this.onCancel = onCancel;
            this.currentText = initialJson != null ? initialJson : "{}";

            this.modalW = Math.min(400, Math.max(260, screenW - 24));
            this.modalH = Math.min(250, Math.max(170, screenH - 24));
            this.x = (screenW - this.modalW) / 2;
            this.y = (screenH - this.modalH) / 2;

            int areaH = this.modalH - 80;
            this.codeArea = new CodeTextArea(font, this.x + 12, this.y + 30, this.modalW - 24, areaH, Component.literal(title), false);
            this.codeArea.setText(this.currentText);
            this.codeArea.setFocused(true);
            this.codeArea.setOnChanged(text -> {
                this.currentText = text;
                this.currentError = this.validator != null ? this.validator.apply(text) : null;
            });
            this.currentError = this.validator != null ? this.validator.apply(this.currentText) : null;
        }

        @Override
        public boolean isModal() {
            return true;
        }

        @Override
        public boolean hasFocusedTextInput() {
            return this.focusSlot == SLOT_CODE && this.codeArea.isFocused();
        }

        @Override
        public void setOnNarrationChanged(Runnable callback) {
            this.onNarrationChanged = callback;
        }

        private void notifyNarration() {
            if (this.onNarrationChanged != null) this.onNarrationChanged.run();
        }

        private void setFocusSlot(int slot) {
            this.focusSlot = Math.floorMod(slot, 4);
            this.codeArea.setFocused(this.focusSlot == SLOT_CODE);
            notifyNarration();
        }

        private void formatJson() {
            DesignerTheme.playClickSound();
            try {
                String pretty = DesignStorage.GSON.toJson(EnchantmentDraftState.tryParseJsonElement(this.currentText));
                this.currentText = pretty;
                this.codeArea.setText(pretty);
                this.currentError = this.validator != null ? this.validator.apply(pretty) : null;
            } catch (Exception ignored) {}
            notifyNarration();
        }

        @Override
        public void tick() {
            this.codeArea.tick();
        }

        @Override
        public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY, float partialTick) {
            gui.fill(0, 0, this.screenW, this.screenH, DesignerTheme.MODAL_SCRIM);
            DesignerTheme.drawPanel(gui, this.x, this.y, this.modalW, this.modalH, DesignerTheme.POPUP_BG);

            gui.fill(this.x + 1, this.y + 1, this.x + this.modalW - 1, this.y + 24, DesignerTheme.PANEL_HEADER_BG);
            gui.text(font, Component.literal(DesignerTheme.trimToWidthBold(font, this.title, this.modalW - 24)).withStyle(ChatFormatting.BOLD),
                    this.x + 12, this.y + 8, DesignerTheme.SECTION_HEADER_TEXT, true);

            this.codeArea.extractRenderState(gui, mouseX, mouseY, partialTick);

            int statusY = this.y + this.modalH - 44;
            String msg = this.currentError != null ? "⚠ " + this.currentError : "✔ Valid JSON";
            int col = this.currentError != null ? DesignerTheme.BADGE_ERROR : DesignerTheme.BADGE_VALID;
            gui.text(font, DesignerTheme.trimToWidth(font, msg, this.modalW - 24), this.x + 12, statusY, col, false);

            int btnY = this.y + this.modalH - 28;
            drawModalBtn(gui, font, this.x + 12, btnY, 72, 20, "Format", mouseX, mouseY,
                    DesignerTheme.BTN_BG, DesignerTheme.BTN_HOVER_BG, this.focusSlot == SLOT_FORMAT);
            boolean canApply = this.currentError == null;
            drawModalBtn(gui, font, this.x + this.modalW - 12 - 166, btnY, 80, 20, "Apply", mouseX, mouseY,
                    canApply ? DesignerTheme.BTN_ACCENT_BG : DesignerTheme.BTN_DISABLED_BG, DesignerTheme.BTN_ACCENT_HOVER,
                    this.focusSlot == SLOT_APPLY);
            drawModalBtn(gui, font, this.x + this.modalW - 12 - 80, btnY, 80, 20, "Cancel", mouseX, mouseY,
                    DesignerTheme.BTN_BG, DesignerTheme.BTN_HOVER_BG, this.focusSlot == SLOT_CANCEL);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            double mx = event.x();
            double my = event.y();
            if (this.codeArea.mouseClicked(event, isDoubleClick)) {
                setFocusSlot(SLOT_CODE);
                return true;
            }
            int btnY = this.y + this.modalH - 28;
            if (DesignerTheme.hitTest(mx, my, this.x + 12, btnY, 72, 20)) {
                formatJson();
                return true;
            }
            if (this.currentError == null && DesignerTheme.hitTest(mx, my, this.x + this.modalW - 12 - 166, btnY, 80, 20)) {
                DesignerTheme.playClickSound();
                this.onApply.accept(this.currentText);
                return true;
            }
            if (DesignerTheme.hitTest(mx, my, this.x + this.modalW - 12 - 80, btnY, 80, 20)) {
                DesignerTheme.playClickSound();
                this.onCancel.run();
                return true;
            }
            return true;
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
            return this.codeArea.mouseDragged(event, dragX, dragY);
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            return this.codeArea.mouseReleased(event);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            return this.codeArea.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (key == InputConstants.KEY_ESCAPE) {
                this.onCancel.run();
                return true;
            }
            if (DesignerShortcuts.matches(Config.KEY_APPLY_MODAL, event)) {
                if (this.currentError == null) {
                    DesignerTheme.playClickSound();
                    this.onApply.accept(this.currentText);
                } else {
                    notifyNarration();
                }
                return true;
            }
            if (DesignerShortcuts.matches(Config.KEY_NEXT_PANE, event)) {
                setFocusSlot(this.focusSlot + 1);
                return true;
            }
            if (DesignerShortcuts.matches(Config.KEY_PREV_PANE, event)) {
                setFocusSlot(this.focusSlot - 1);
                return true;
            }
            if (this.focusSlot == SLOT_CODE) {
                if (this.codeArea.keyPressed(event)) {
                    return true;
                }
                if (key == InputConstants.KEY_TAB) {
                    setFocusSlot(this.focusSlot + (event.hasShiftDown() ? -1 : 1));
                    return true;
                }
                return true;
            }
            if (key == InputConstants.KEY_TAB) {
                setFocusSlot(this.focusSlot + (event.hasShiftDown() ? -1 : 1));
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                switch (this.focusSlot) {
                    case SLOT_FORMAT -> formatJson();
                    case SLOT_APPLY -> {
                        if (this.currentError == null) {
                            DesignerTheme.playClickSound();
                            this.onApply.accept(this.currentText);
                        } else {
                            notifyNarration();
                        }
                    }
                    case SLOT_CANCEL -> {
                        DesignerTheme.playClickSound();
                        this.onCancel.run();
                    }
                }
                return true;
            }
            return true;
        }

        @Override
        public boolean charTyped(CharacterEvent event) {
            if (this.focusSlot == SLOT_CODE) {
                return this.codeArea.charTyped(event);
            }
            return false;
        }

        @Override
        public void updateNarration(NarrationElementOutput output) {
            String status = this.currentError != null ? "JSON error: " + this.currentError : "Valid JSON";
            switch (this.focusSlot) {
                case SLOT_CODE -> {
                    this.codeArea.updateNarration(output);
                    output.add(NarratedElementType.HINT, Component.literal(
                            status + ". Press " + DesignerShortcuts.label(Config.KEY_APPLY_MODAL)
                                    + " to apply, or Shift+Tab to reach dialog buttons"));
                }
                case SLOT_FORMAT -> {
                    output.add(NarratedElementType.TITLE, Component.literal("Format JSON, button"));
                    output.add(NarratedElementType.HINT, Component.literal(status));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to pretty-print JSON"));
                }
                case SLOT_APPLY -> {
                    output.add(NarratedElementType.TITLE, Component.literal(
                            "Apply, button" + (this.currentError != null ? ", disabled" : "")));
                    output.add(NarratedElementType.HINT, Component.literal(status));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to apply JSON"));
                }
                case SLOT_CANCEL -> {
                    output.add(NarratedElementType.TITLE, Component.literal("Cancel, button"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to cancel"));
                }
            }
            output.add(NarratedElementType.POSITION, Component.literal((this.focusSlot + 1) + " of 4 in " + this.title));
        }
    }

    private static void drawModalBtn(GuiGraphicsExtractor gui, Font font, int x, int y, int w, int h,
                                     String label, int mx, int my, int bg, int hoverBg) {
        drawModalBtn(gui, font, x, y, w, h, label, mx, my, bg, hoverBg, false);
    }

    private static void drawModalBtn(GuiGraphicsExtractor gui, Font font, int x, int y, int w, int h,
                                     String label, int mx, int my, int bg, int hoverBg, boolean focused) {
        boolean enabled = bg != DesignerTheme.BTN_DISABLED_BG;
        boolean hover = enabled && DesignerTheme.hitTest(mx, my, x, y, w, h);
        DesignerTheme.drawVanillaButton(gui, x, y, w, h, enabled, hover || focused);
        if (focused) {
            gui.outline(x - 1, y - 1, w + 2, h + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
        }
        int textColor = !enabled ? DesignerTheme.LABEL_DISABLED
                : (bg == DesignerTheme.BTN_DANGER_BG ? 0xFFFF8888 : DesignerTheme.LABEL_PRIMARY);
        gui.centeredText(font, label, x + w / 2, y + 6, textColor);
    }
}
