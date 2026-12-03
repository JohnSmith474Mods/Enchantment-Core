package johnsmith.enchantmentcore.client.gui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import johnsmith.configoverhauled.api.client.gui.RenderableIcon;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import org.jetbrains.annotations.Nullable;

/**
 * Shared dual-column transferable list screen modeled after Config Overhauled 2.0.0's
 * {@code RegistryListSelectionScreen} and vanilla Minecraft's Resource Pack selection screen.
 * <p>
 * Renders two centered, capped-width columns ({@code Available} / {@code Selected}) with tiled
 * vanilla list header panels, top/bottom separators, optional aligned search bars, smooth
 * marquee-scrolling entry labels, selection/hover outlines, and deferred hover tooltips.
 *
 * @param <T> The element type managed by this dual-list editor.
 */
public abstract class AbstractDualListSelectionScreen<T> extends Screen {
    protected static final Identifier SELECT_HIGHLIGHTED = Identifier.withDefaultNamespace("transferable_list/select_highlighted");
    protected static final Identifier SELECT = Identifier.withDefaultNamespace("transferable_list/select");
    protected static final Identifier UNSELECT_HIGHLIGHTED = Identifier.withDefaultNamespace("transferable_list/unselect_highlighted");
    protected static final Identifier UNSELECT = Identifier.withDefaultNamespace("transferable_list/unselect");
    protected static final Identifier MOVE_UP = Identifier.withDefaultNamespace("transferable_list/move_up");
    protected static final Identifier MOVE_UP_HIGHLIGHTED = Identifier.withDefaultNamespace("transferable_list/move_up_highlighted");
    protected static final Identifier MOVE_DOWN = Identifier.withDefaultNamespace("transferable_list/move_down");
    protected static final Identifier MOVE_DOWN_HIGHLIGHTED = Identifier.withDefaultNamespace("transferable_list/move_down_highlighted");

    protected static final Identifier MENU_LIST_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/menu_list_background.png");
    protected static final Identifier INWORLD_MENU_LIST_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/inworld_menu_list_background.png");

    protected static final int PREFERRED_LIST_WIDTH = 200;
    protected static final int MIN_LIST_WIDTH = 130;
    protected static final int LIST_GAP = 8;
    protected static final int LIST_HEADER_HEIGHT = 18;

    protected static final int ROW_SELECTED_BG = 0xFF000000;
    protected static final int ROW_SELECTED_FOCUSED_OUTLINE = 0xFFFFFFFF;
    protected static final int ROW_GREY_OUTLINE = 0xFF808080;
    protected static final int ICON_HOVER_SCRIM = -1601138544;
    protected static final int SUBTITLE_COLOR = 0xFF8C8C8C;
    protected static final int ENTRY_BOX_HEIGHT = 36;
    protected static final int ENTRY_ITEM_HEIGHT = 37;

    protected final Screen parent;
    protected final @Nullable Component description;
    protected final List<T> selectedItems;
    protected final Consumer<List<T>> onSelect;

    protected ElementList availableList;
    protected ElementList selectedList;
    protected @Nullable EditBox availableSearchBox;
    protected @Nullable EditBox selectedSearchBox;
    protected String availableQuery = "";
    protected String selectedQuery = "";

    private List<FormattedCharSequence> visibleDescriptionLines = List.of();
    private @Nullable List<FormattedCharSequence> deferredTooltip;

    protected AbstractDualListSelectionScreen(
            Screen parent,
            Component title,
            @Nullable Component description,
            List<T> initialSelection,
            Consumer<List<T>> onSelect
    ) {
        super(title);
        this.parent = parent;
        this.description = description;
        this.selectedItems = new ArrayList<>(initialSelection);
        this.onSelect = onSelect;
    }

    /**
     * Whether aligned search bars (with clear {@code X} buttons) are shown below each column.
     */
    protected boolean hasSearchBars() {
        return true;
    }

    /**
     * Header title for the left ({@code Available}) column.
     */
    protected MutableComponent getAvailableHeaderTitle() {
        return Component.translatable("pack.available.title");
    }

    /**
     * Header title for the right ({@code Selected}) column.
     */
    protected MutableComponent getSelectedHeaderTitle() {
        return Component.translatable("pack.selected.title");
    }

    /**
     * Repopulates the left ({@code Available}) column for the current search query.
     */
    protected abstract void updateAvailable(String query);

    /**
     * Repopulates the right ({@code Selected}) column for the current search query.
     */
    protected abstract void updateSelected(String query);

    @Override
    protected void init() {
        int panelTop = this.layoutHeader(Math.min(this.width - 32, PREFERRED_LIST_WIDTH * 2 + LIST_GAP), 2);
        int panelBottom = this.hasSearchBars() ? this.height - 58 : this.height - 34;
        int listTop = panelTop + LIST_HEADER_HEIGHT;
        int listHeight = Math.max(40, panelBottom - listTop);

        int listWidth = Math.min(PREFERRED_LIST_WIDTH, Math.max(MIN_LIST_WIDTH, (this.width - LIST_GAP - 24) / 2));
        int leftListX = this.width / 2 - listWidth - LIST_GAP / 2;
        int rightListX = this.width / 2 + LIST_GAP / 2;

        this.availableList = new ElementList(this.minecraft, listWidth, listHeight, listTop, ENTRY_ITEM_HEIGHT, leftListX);
        this.addRenderableWidget(this.availableList);

        this.selectedList = new ElementList(this.minecraft, listWidth, listHeight, listTop, ENTRY_ITEM_HEIGHT, rightListX);
        this.addRenderableWidget(this.selectedList);

        if (this.hasSearchBars()) {
            this.availableSearchBox = this.addSearchBarWithClear(leftListX, this.height - 52, listWidth, query -> {
                this.availableQuery = query;
                this.updateAvailable(query);
                this.availableList.setScrollAmount(0);
            });
            this.selectedSearchBox = this.addSearchBarWithClear(rightListX, this.height - 52, listWidth, query -> {
                this.selectedQuery = query;
                this.updateSelected(query);
                this.selectedList.setScrollAmount(0);
            });

            if (!this.availableQuery.isEmpty()) {
                this.availableSearchBox.setValue(this.availableQuery);
            }
            if (!this.selectedQuery.isEmpty()) {
                this.selectedSearchBox.setValue(this.selectedQuery);
            }
        } else {
            this.availableSearchBox = null;
            this.selectedSearchBox = null;
        }

        this.refreshLists();
        this.addFooterButtons(() -> this.onSelect.accept(new ArrayList<>(this.selectedItems)));
    }

    protected void refreshLists() {
        this.updateAvailable(this.availableSearchBox != null ? this.availableSearchBox.getValue() : "");
        this.updateSelected(this.selectedSearchBox != null ? this.selectedSearchBox.getValue() : "");
    }

    protected void returnToParent() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    @Override
    public void onClose() {
        this.returnToParent();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean handled = super.mouseClicked(event, doubleClick);
        if (!handled) {
            clearFocusRecursive(this);
        }
        return handled;
    }

    private static void clearFocusRecursive(@Nullable GuiEventListener listener) {
        if (listener == null) {
            return;
        }
        if (listener instanceof ContainerEventHandler container) {
            GuiEventListener child = container.getFocused();
            if (child != null) {
                clearFocusRecursive(child);
                container.setFocused(null);
            }
        }
        listener.setFocused(false);
    }

    protected int layoutHeader(int maxWidth, int maxDescriptionLines) {
        int y = 8 + this.font.lineHeight;
        if (this.description != null && !this.description.getString().isBlank() && maxDescriptionLines > 0) {
            List<FormattedCharSequence> fullLines = this.font.split(this.description, Math.max(80, maxWidth));
            if (fullLines.size() <= maxDescriptionLines) {
                this.visibleDescriptionLines = fullLines;
            } else {
                List<FormattedCharSequence> trimmed = new ArrayList<>(maxDescriptionLines);
                for (int i = 0; i < maxDescriptionLines - 1; i++) {
                    trimmed.add(fullLines.get(i));
                }
                if (maxDescriptionLines == 1) {
                    String rawDesc = this.description.getString().replace('\n', ' ').trim();
                    trimmed.add(Component.literal(this.trimString(rawDesc, Math.max(80, maxWidth)))
                            .withStyle(ChatFormatting.GRAY)
                            .getVisualOrderText());
                } else {
                    trimmed.add(FormattedCharSequence.composite(
                            fullLines.get(maxDescriptionLines - 1),
                            Component.literal("...").getVisualOrderText()
                    ));
                }
                this.visibleDescriptionLines = trimmed;
            }
            y += 3 + this.visibleDescriptionLines.size() * (this.font.lineHeight + 1);
        } else {
            this.visibleDescriptionLines = List.of();
        }
        return y + 6;
    }

    protected void extractHeader(GuiGraphicsExtractor guiGraphics) {
        guiGraphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
        if (!this.visibleDescriptionLines.isEmpty()) {
            int y = 8 + this.font.lineHeight + 3;
            for (FormattedCharSequence line : this.visibleDescriptionLines) {
                guiGraphics.centeredText(this.font, line, this.width / 2, y, 0xFFAAAAAA);
                y += this.font.lineHeight + 1;
            }
        }
    }

    protected EditBox addSearchBarWithClear(int x, int y, int totalWidth, Consumer<String> responder) {
        int clearWidth = 20;
        int boxWidth = Math.max(40, totalWidth - clearWidth - 4);

        EditBox searchBox = new EditBox(this.font, x, y, boxWidth, 20, Component.translatable("config_overhauled.config.search_by_name_or_namespace"));
        searchBox.setHint(Component.translatable("config_overhauled.config.search_by_name_or_namespace").withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
        searchBox.setResponder(responder);
        this.addRenderableWidget(searchBox);

        this.addRenderableWidget(Button.builder(Component.literal("X"), b -> {
                    searchBox.setValue("");
                    searchBox.setFocused(true);
                }).bounds(x + boxWidth + 4, y, clearWidth, 20)
                .createNarration(supplier -> Component.translatable("gui.narrate.button", Component.translatable("config_overhauled.narration.clear_search")))
                .build());

        return searchBox;
    }

    protected void addFooterButtons(Runnable onDone) {
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> this.returnToParent())
                .bounds(this.width / 2 - 154, this.height - 26, 150, 20).build());

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> {
            onDone.run();
            this.returnToParent();
        }).bounds(this.width / 2 + 4, this.height - 26, 150, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.deferredTooltip = null;
        super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);

        this.extractHeader(guiGraphics);

        this.drawListHeader(guiGraphics, this.availableList, this.getAvailableHeaderTitle());
        this.drawListHeader(guiGraphics, this.selectedList, this.getSelectedHeaderTitle());

        this.flushDeferredTooltip(guiGraphics, mouseX, mouseY);
    }

    protected void drawListHeader(GuiGraphicsExtractor guiGraphics, ElementList list, MutableComponent title) {
        int headerX = list.getX();
        int headerY = list.getY() - LIST_HEADER_HEIGHT;
        int headerWidth = list.getWidth();

        Identifier listBackground = this.minecraft.level == null
                ? MENU_LIST_BACKGROUND
                : INWORLD_MENU_LIST_BACKGROUND;
        guiGraphics.blit(
                RenderPipelines.GUI_TEXTURED,
                listBackground,
                headerX,
                headerY,
                (float) (headerX + headerWidth),
                (float) (headerY + LIST_HEADER_HEIGHT),
                headerWidth,
                LIST_HEADER_HEIGHT,
                32,
                32
        );

        Component formattedTitle = title.copy()
                .withStyle(ChatFormatting.BOLD)
                .withStyle(ChatFormatting.UNDERLINE);
        int textY = headerY + (LIST_HEADER_HEIGHT - this.font.lineHeight) / 2;
        guiGraphics.centeredText(this.font, formattedTitle, headerX + headerWidth / 2, textY, 0xFFFFFFFF);
    }

    protected void setDeferredTooltip(@Nullable List<FormattedCharSequence> tooltip) {
        this.deferredTooltip = tooltip;
    }

    protected void flushDeferredTooltip(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
        if (this.deferredTooltip != null && !this.deferredTooltip.isEmpty()) {
            guiGraphics.setTooltipForNextFrame(this.font, this.deferredTooltip, mouseX, mouseY);
            this.deferredTooltip = null;
        }
    }

    protected @Nullable List<FormattedCharSequence> buildHoverTooltip(
            T element,
            Component displayName,
            @Nullable String subtitle,
            int availableTextWidth
    ) {
        if (availableTextWidth <= 0) {
            return null;
        }
        boolean nameOverflows = this.font.width(displayName) > availableTextWidth;
        boolean subtitleOverflows = subtitle != null && !subtitle.isEmpty() && this.font.width(subtitle) > availableTextWidth;
        if (!nameOverflows && !subtitleOverflows) {
            return null;
        }
        List<FormattedCharSequence> lines = new ArrayList<>(2);
        if (nameOverflows) {
            lines.add(displayName.copy().getVisualOrderText());
        }
        if (subtitleOverflows) {
            lines.add(Component.literal(subtitle).withStyle(ChatFormatting.GRAY).getVisualOrderText());
        }
        return lines;
    }

    protected String trimString(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        int ellipsisWidth = this.font.width("...");
        if (maxWidth <= ellipsisWidth) return "...";
        return this.font.plainSubstrByWidth(text, maxWidth - ellipsisWidth) + "...";
    }

    protected class ElementList extends ObjectSelectionList<ElementEntry> {
        private @Nullable ElementEntry selectedEntry;

        public ElementList(Minecraft minecraft, int width, int height, int y, int itemHeight, int x) {
            super(minecraft, width, height, y, itemHeight);
            this.setX(x);
        }

        public @Nullable ElementEntry getCustomSelected() {
            return this.selectedEntry;
        }

        public void setCustomSelected(@Nullable ElementEntry entry) {
            this.selectedEntry = entry;
        }

        @Override
        public void setFocused(@Nullable GuiEventListener focused) {
            super.setFocused(focused);
            if (focused instanceof AbstractDualListSelectionScreen<?>.ElementEntry entry && this.children().contains(entry)) {
                @SuppressWarnings("unchecked")
                ElementEntry typed = (ElementEntry) entry;
                this.selectedEntry = typed;
            }
        }

        public void clearEntries() {
            this.selectedEntry = null;
            super.clearEntries();
        }

        public int addEntry(ElementEntry entry) {
            return super.addEntry(entry);
        }

        @Override
        public int getRowTop(int index) {
            return super.getRowTop(index);
        }

        @Override
        protected void extractListSeparators(GuiGraphicsExtractor guiGraphics) {
            Identifier headerSeparator = this.minecraft.level == null
                    ? Screen.HEADER_SEPARATOR
                    : Screen.INWORLD_HEADER_SEPARATOR;
            Identifier footerSeparator = this.minecraft.level == null
                    ? Screen.FOOTER_SEPARATOR
                    : Screen.INWORLD_FOOTER_SEPARATOR;
            int panelTop = this.getY() - LIST_HEADER_HEIGHT;
            guiGraphics.blit(
                    RenderPipelines.GUI_TEXTURED,
                    headerSeparator,
                    this.getX(),
                    panelTop - 2,
                    0.0F,
                    0.0F,
                    this.getWidth(),
                    2,
                    32,
                    2
            );
            guiGraphics.blit(
                    RenderPipelines.GUI_TEXTURED,
                    footerSeparator,
                    this.getX(),
                    this.getBottom(),
                    0.0F,
                    0.0F,
                    this.getWidth(),
                    2,
                    32,
                    2
            );
        }

        @Override
        public int getRowWidth() {
            return this.width - 14;
        }

        @Override
        protected int scrollBarX() {
            return this.getX() + this.width - 6;
        }
    }

    protected class ElementEntry extends ObjectSelectionList.Entry<ElementEntry> {
        private final ElementList list;
        private final T element;
        private final Component displayName;
        private final @Nullable String subtitle;
        private final RenderableIcon icon;
        private final Identifier sprite;
        private final Identifier highlightedSprite;
        private final Runnable onTransfer;

        private @Nullable Runnable onMoveUp;
        private @Nullable Runnable onMoveDown;

        public ElementEntry(
                ElementList list,
                T element,
                Component displayName,
                @Nullable String subtitle,
                RenderableIcon icon,
                Identifier sprite,
                Identifier highlightedSprite,
                Runnable onTransfer
        ) {
            this.list = list;
            this.element = element;
            this.displayName = displayName;
            this.subtitle = subtitle;
            this.icon = icon;
            this.sprite = sprite;
            this.highlightedSprite = highlightedSprite;
            this.onTransfer = onTransfer;
        }

        public ElementEntry setSortable(@Nullable Runnable onMoveUp, @Nullable Runnable onMoveDown) {
            this.onMoveUp = onMoveUp;
            this.onMoveDown = onMoveDown;
            return this;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, boolean isHovering, float partialTick) {
            int boxX = this.getX();
            int boxY = this.getY();
            int boxW = this.getWidth();
            int boxH = ENTRY_BOX_HEIGHT;
            int left = boxX + 2;
            int top = boxY + 2;

            boolean isSelected = this.list.getCustomSelected() == this;
            if (isSelected) {
                guiGraphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, ROW_SELECTED_BG);
                int outlineColor = this.list.isFocused() ? ROW_SELECTED_FOCUSED_OUTLINE : ROW_GREY_OUTLINE;
                guiGraphics.outline(boxX, boxY, boxW, boxH, outlineColor);
            } else if (isHovering) {
                guiGraphics.outline(boxX, boxY, boxW, boxH, ROW_GREY_OUTLINE);
            }

            if (isHovering) {
                guiGraphics.fill(left, top, left + 32, top + 32, ICON_HOVER_SCRIM);
            }

            guiGraphics.nextStratum();
            this.icon.render(guiGraphics, left, top);
            guiGraphics.nextStratum();

            int relX = mouseX - left;
            int relY = mouseY - top;
            boolean overIcon = relX >= 0 && relX < 32 && relY >= 0 && relY < 32;
            boolean sortable = this.onMoveUp != null || this.onMoveDown != null;

            if (isHovering && this.sprite != null && this.highlightedSprite != null) {
                guiGraphics.pose().pushMatrix();
                guiGraphics.pose().translate(0, 0);

                if (!sortable) {
                    guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, overIcon ? this.highlightedSprite : this.sprite, left, top, 32, 32);
                } else {
                    guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, (overIcon && relX < 16) ? this.highlightedSprite : this.sprite, left, top, 32, 32);

                    if (this.onMoveUp != null) {
                        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, (overIcon && relX >= 16 && relY < 16) ? MOVE_UP_HIGHLIGHTED : MOVE_UP, left, top, 32, 32);
                    }
                    if (this.onMoveDown != null) {
                        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, (overIcon && relX >= 16 && relY >= 16) ? MOVE_DOWN_HIGHLIGHTED : MOVE_DOWN, left, top, 32, 32);
                    }
                }

                guiGraphics.pose().popMatrix();
            }

            // Vertically centered title (+ optional subtitle with 2px gap) inside the 32px inner height
            int textLeft = left + 36;
            int textRight = boxX + boxW - 4;
            if (textRight > textLeft) {
                int lineH = AbstractDualListSelectionScreen.this.font.lineHeight;
                if (this.subtitle != null && !this.subtitle.isEmpty()) {
                    int titleY = top + 8;
                    int subtitleY = titleY + 9;
                    DesignerTheme.drawMarqueeText(
                            guiGraphics,
                            AbstractDualListSelectionScreen.this.font,
                            this.displayName,
                            textLeft,
                            titleY,
                            textRight,
                            titleY + lineH,
                            0xFFFFFFFF,
                            false,
                            true
                    );
                    DesignerTheme.drawMarqueeText(
                            guiGraphics,
                            AbstractDualListSelectionScreen.this.font,
                            Component.literal(this.subtitle),
                            textLeft,
                            subtitleY,
                            textRight,
                            subtitleY + lineH,
                            SUBTITLE_COLOR,
                            false,
                            true
                    );
                } else {
                    int titleY = top + (32 - 7) / 2;
                    DesignerTheme.drawMarqueeText(
                            guiGraphics,
                            AbstractDualListSelectionScreen.this.font,
                            this.displayName,
                            textLeft,
                            titleY,
                            textRight,
                            titleY + lineH,
                            0xFFFFFFFF,
                            false,
                            true
                    );
                }

                if (isHovering && !overIcon) {
                    List<FormattedCharSequence> tooltip = AbstractDualListSelectionScreen.this.buildHoverTooltip(
                            this.element,
                            this.displayName,
                            this.subtitle,
                            textRight - textLeft
                    );
                    if (tooltip != null && !tooltip.isEmpty()) {
                        AbstractDualListSelectionScreen.this.setDeferredTooltip(tooltip);
                    }
                }
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean pressed) {
            int rowIndex = this.list.children().indexOf(this);
            double left = this.list.getRowLeft() + 2;
            double top = this.list.getRowTop(rowIndex) + 2;
            double relX = event.x() - left;
            double relY = event.y() - top;

            if (relX >= 0.0D && relX < 32.0D && relY >= 0.0D && relY < 32.0D) {
                if (this.onMoveUp == null && this.onMoveDown == null) {
                    if (this.onTransfer != null) this.onTransfer.run();
                    return true;
                }
                if (relX < 16.0D && this.onTransfer != null) {
                    this.onTransfer.run();
                    return true;
                }
                if (relX >= 16.0D && relY < 16.0D && this.onMoveUp != null) {
                    this.onMoveUp.run();
                    return true;
                }
                if (relX >= 16.0D && relY >= 16.0D && this.onMoveDown != null) {
                    this.onMoveDown.run();
                    return true;
                }
            }

            this.list.setCustomSelected(this);
            return true;
        }

        @Override
        public Component getNarration() {
            return this.displayName;
        }
    }
}
