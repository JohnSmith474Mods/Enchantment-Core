package johnsmith.enchantmentcore.client.gui.designer.shell;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Config Overhauled Landing-Page-inspired arbitrary-depth Outline Tree sidebar widget.
 * <p>
 * Features:
 * <ul>
 *   <li>2px-wide vertical nesting indicator bars with 1px spacing ({@code depth} bars left of each icon;
 *       depth 0 has 0 bars, depth 1 has 1 bar, depth N has N bars), highlighted gold along the active path.</li>
 *   <li>Tri-state collapse mode: {@link CollapseMode#DEFAULT} (root expanded, level 1+ collapsed),
 *       {@link CollapseMode#EXPAND_ALL}, and {@link CollapseMode#COLLAPSE_ALL}.</li>
 *   <li>Semantic 16x16 icons, error dot propagation on collapsed ancestors, and live search filtering.</li>
 * </ul>
 */
public final class OutlineTreeWidget {

    public enum CollapseMode {
        DEFAULT("[~]", "Default tree expansion (click to expand all)"),
        EXPAND_ALL("[-]", "All nodes expanded (click to collapse all)"),
        COLLAPSE_ALL("[+]", "All nodes collapsed (click to return to default)");

        private final String glyph;
        private final String tooltip;

        CollapseMode(String glyph, String tooltip) {
            this.glyph = glyph;
            this.tooltip = tooltip;
        }

        public String glyph() { return this.glyph; }
        public String tooltip() { return this.tooltip; }

        public CollapseMode next() {
            return switch (this) {
                case DEFAULT -> EXPAND_ALL;
                case EXPAND_ALL -> COLLAPSE_ALL;
                case COLLAPSE_ALL -> DEFAULT;
            };
        }
    }

    private record VisibleRow(OutlineNode node, int depth, boolean hasVisibleChildren, boolean expanded) {}

    private static final int LIST_HEADER_HEIGHT = 18;
    private static final int ROW_H = 30;
    private static final int ICON_BOX_SIZE = 24;
    private static final int NAV_ROW_SIDE_MARGIN = 7;
    private static final int NAV_ICON_INSET = 2; // 1px outline border + 1px inner margin
    private static final int BAR_W = 2;
    private static final int BAR_GAP = 1;
    private static final int BAR_STRIDE = BAR_W + BAR_GAP; // 3px per nesting level
    private static final int NAV_ICON_TEXT_GAP = 4;
    private static final int SCROLLBAR_WIDTH = 4;
    private static final Identifier SELECT_SPRITE = Identifier.withDefaultNamespace("transferable_list/select");
    private static final Identifier SELECT_HIGHLIGHTED_SPRITE = Identifier.withDefaultNamespace("transferable_list/select_highlighted");

    private final String headerTitle;
    private final Consumer<OutlineNode> onSelect;

    private List<OutlineNode> roots = List.of();
    private final Set<String> expandedPaths = new HashSet<>();
    private final Set<String> explicitlyCollapsedPaths = new HashSet<>();
    private CollapseMode collapseMode = CollapseMode.DEFAULT;
    private String selectedPath = "";
    private String searchQuery = "";
    private final List<VisibleRow> visibleRows = new ArrayList<>();
    private int scrollOffset = 0;
    private boolean focused = true;

    // Geometry updated each layout pass
    private int x, y, width, height;
    private int listTop, listBottom;

    // Hover tracking for tooltips
    private OutlineNode hoveredNode = null;

    public OutlineTreeWidget(String headerTitle, Consumer<OutlineNode> onSelect) {
        this.headerTitle = headerTitle != null ? headerTitle : "Outline";
        this.onSelect = Objects.requireNonNull(onSelect);
    }

    public void setFocused(boolean focused) {
        this.focused = focused;
    }

    public boolean isFocused() {
        return this.focused;
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.listTop = y + LIST_HEADER_HEIGHT;
        this.listBottom = y + height;
        clampScroll();
    }

    public void setRoots(List<OutlineNode> roots) {
        this.roots = roots != null ? roots : List.of();
        rebuildVisibleRows();
    }

    public void setSelectedPath(String selectedPath) {
        this.selectedPath = selectedPath != null ? selectedPath : "";
        ensureAncestorsExpanded(this.selectedPath);
        rebuildVisibleRows();
        scrollSelectedIntoView();
    }

    public String getSelectedPath() {
        return this.selectedPath;
    }

    public void setSearchQuery(String query) {
        String normalized = query != null ? query.trim() : "";
        if (!Objects.equals(this.searchQuery, normalized)) {
            this.searchQuery = normalized;
            this.scrollOffset = 0;
            rebuildVisibleRows();
        }
    }

    public CollapseMode getCollapseMode() {
        return this.collapseMode;
    }

    /**
     * Cycles the tri-state collapse mode: {@code DEFAULT -> EXPAND_ALL -> COLLAPSE_ALL -> DEFAULT}.
     */
    public void cycleCollapseMode() {
        this.collapseMode = this.collapseMode.next();
        this.expandedPaths.clear();
        this.explicitlyCollapsedPaths.clear();
        rebuildVisibleRows();
        scrollSelectedIntoView();
    }

    public OutlineNode findNodeByPath(String path) {
        if (path == null || path.isEmpty()) return null;
        return findRecursive(this.roots, path);
    }

    /**
     * Returns the ordered ancestor chain from root down to {@code targetPath} (for right-pane breadcrumbs).
     */
    public List<OutlineNode> findAncestorChain(String targetPath) {
        List<OutlineNode> chain = new ArrayList<>();
        if (targetPath == null || targetPath.isEmpty()) return chain;
        collectChain(this.roots, targetPath, chain);
        return chain;
    }

    public OutlineNode getHoveredNode() {
        return this.hoveredNode;
    }

    private boolean collectChain(List<OutlineNode> nodes, String targetPath, List<OutlineNode> out) {
        for (OutlineNode n : nodes) {
            out.add(n);
            if (n.path().equals(targetPath)) {
                return true;
            }
            if (collectChain(n.children(), targetPath, out)) {
                return true;
            }
            out.remove(out.size() - 1);
        }
        return false;
    }

    private OutlineNode findRecursive(List<OutlineNode> nodes, String path) {
        for (OutlineNode n : nodes) {
            if (n.path().equals(path)) return n;
            OutlineNode found = findRecursive(n.children(), path);
            if (found != null) return found;
        }
        return null;
    }

    private void ensureAncestorsExpanded(String targetPath) {
        if (targetPath == null || targetPath.isEmpty()) return;
        List<OutlineNode> chain = findAncestorChain(targetPath);
        for (int i = 0; i < chain.size() - 1; i++) {
            String p = chain.get(i).path();
            this.expandedPaths.add(p);
            this.explicitlyCollapsedPaths.remove(p);
        }
    }

    private boolean isExpanded(OutlineNode node, int depth, boolean searching) {
        if (searching) return true;
        String path = node.path();
        if (this.expandedPaths.contains(path)) return true;
        if (this.explicitlyCollapsedPaths.contains(path)) return false;
        return switch (this.collapseMode) {
            case DEFAULT -> depth == 0;
            case EXPAND_ALL -> true;
            case COLLAPSE_ALL -> false;
        };
    }

    private void toggleExpanded(OutlineNode node, int depth) {
        boolean currently = isExpanded(node, depth, false);
        String p = node.path();
        if (currently) {
            this.expandedPaths.remove(p);
            this.explicitlyCollapsedPaths.add(p);
        } else {
            this.explicitlyCollapsedPaths.remove(p);
            this.expandedPaths.add(p);
        }
        rebuildVisibleRows();
    }

    private void rebuildVisibleRows() {
        this.visibleRows.clear();
        boolean searching = !this.searchQuery.isEmpty();
        for (OutlineNode root : this.roots) {
            appendFiltered(root, 0, searching);
        }
        clampScroll();
    }

    private boolean appendFiltered(OutlineNode node, int depth, boolean searching) {
        boolean selfMatches = !searching || node.matchesQuery(this.searchQuery);
        List<OutlineNode> matchingChildren = new ArrayList<>();
        if (searching) {
            for (OutlineNode child : node.children()) {
                if (subtreeMatches(child)) {
                    matchingChildren.add(child);
                }
            }
            if (!selfMatches && matchingChildren.isEmpty()) {
                return false;
            }
        } else {
            matchingChildren.addAll(node.children());
        }

        boolean hasKids = !matchingChildren.isEmpty();
        boolean expanded = hasKids && isExpanded(node, depth, searching);
        this.visibleRows.add(new VisibleRow(node, depth, hasKids, expanded));

        if (expanded) {
            for (OutlineNode child : matchingChildren) {
                appendFiltered(child, depth + 1, searching);
            }
        }
        return true;
    }

    private boolean subtreeMatches(OutlineNode node) {
        if (node.matchesQuery(this.searchQuery)) return true;
        for (OutlineNode child : node.children()) {
            if (subtreeMatches(child)) return true;
        }
        return false;
    }

    private void clampScroll() {
        int viewportH = Math.max(1, this.listBottom - this.listTop);
        int totalH = this.visibleRows.size() * ROW_H;
        int maxScroll = Math.max(0, totalH - viewportH);
        this.scrollOffset = Mth.clamp(this.scrollOffset, 0, maxScroll);
    }

    private void scrollSelectedIntoView() {
        for (int i = 0; i < this.visibleRows.size(); i++) {
            if (this.visibleRows.get(i).node().path().equals(this.selectedPath)) {
                int rowTop = i * ROW_H;
                int rowBottom = rowTop + ROW_H;
                int viewportH = Math.max(1, this.listBottom - this.listTop);
                if (rowTop < this.scrollOffset) {
                    this.scrollOffset = rowTop;
                } else if (rowBottom > this.scrollOffset + viewportH) {
                    this.scrollOffset = rowBottom - viewportH;
                }
                clampScroll();
                return;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Rendering (Config Overhauled Landing Page Parity)
    // -------------------------------------------------------------------------

    private int getRowX() {
        return this.x + NAV_ROW_SIDE_MARGIN;
    }

    private int getRowWidth() {
        return Math.max(10, this.width - NAV_ROW_SIDE_MARGIN * 2);
    }

    public void render(GuiGraphicsExtractor gui, Font font, int mouseX, int mouseY) {
        this.hoveredNode = null;

        // Integrated bold + underlined header (matching "Configs" on Config Overhauled Landing Page — no divider bar)
        Component titleComp = Component.literal(this.headerTitle).withStyle(ChatFormatting.BOLD, ChatFormatting.UNDERLINE);
        int headerTextY = this.y + (LIST_HEADER_HEIGHT - font.lineHeight) / 2;
        gui.centeredText(font, titleComp, this.x + this.width / 2, headerTextY, 0xFFFFFFFF);

        int viewportH = Math.max(1, this.listBottom - this.listTop);
        int totalH = this.visibleRows.size() * ROW_H;
        int maxScroll = Math.max(0, totalH - viewportH);
        int rowX = getRowX();
        int rowW = getRowWidth();

        Set<String> activeAncestors = new HashSet<>();
        for (OutlineNode anc : findAncestorChain(this.selectedPath)) {
            activeAncestors.add(anc.path());
        }

        gui.enableScissor(this.x, this.listTop, this.x + this.width, this.listBottom);

        if (this.visibleRows.isEmpty()) {
            String msg = this.searchQuery.isEmpty() ? "(Empty)" : "No matching nodes";
            gui.centeredText(font, msg, this.x + this.width / 2, this.listTop + 14, DesignerTheme.CO_NAV_SUBTITLE_COLOR);
            gui.disableScissor();
            return;
        }

        // Pass 1 (background stratum): selected black fill, focused/grey outlines, nesting bars, and icon hover scrim
        int pendingArrowX = -1;
        int pendingArrowY = -1;
        boolean pendingArrowHighlighted = false;
        for (int i = 0; i < this.visibleRows.size(); i++) {
            VisibleRow row = this.visibleRows.get(i);
            int ry = this.listTop + i * ROW_H - this.scrollOffset;
            if (ry + ROW_H < this.listTop || ry > this.listBottom) continue;

            OutlineNode node = row.node();
            int depth = row.depth();
            boolean exactSelected = node.path().equals(this.selectedPath);
            boolean collapsedParentOfSelected = !exactSelected
                    && !this.selectedPath.isEmpty()
                    && this.selectedPath.startsWith(node.path() + "/")
                    && !row.expanded()
                    && row.hasVisibleChildren();
            boolean hovered = mouseX >= this.x && mouseX < this.x + this.width
                    && mouseY >= Math.max(ry, this.listTop) && mouseY < Math.min(ry + ROW_H, this.listBottom);
            if (hovered) {
                this.hoveredNode = node;
            }

            int outlineTop = ry + 1;
            int outlineH = ROW_H - 2;

            if (exactSelected) {
                gui.fill(rowX, outlineTop, rowX + rowW, outlineTop + outlineH, DesignerTheme.CO_ROW_SELECTED_BG);
                int outlineColor = this.focused ? DesignerTheme.CO_ROW_FOCUSED_OUTLINE : DesignerTheme.CO_ROW_GREY_OUTLINE;
                gui.outline(rowX, outlineTop, rowW, outlineH, outlineColor);
            } else if (hovered) {
                gui.outline(rowX, outlineTop, rowW, outlineH, DesignerTheme.CO_ROW_GREY_OUTLINE);
            } else if (collapsedParentOfSelected) {
                gui.outline(rowX, outlineTop, rowW, outlineH, DesignerTheme.CO_NAV_SUBTITLE_COLLAPSED_COLOR);
            }

            // Arbitrary-depth 2px vertical nesting indicator bars (0 at depth 0, N at depth N, 1px margin between bars)
            boolean inActiveBranch = activeAncestors.contains(node.path());
            for (int bar = 0; bar < depth; bar++) {
                int barLeft = rowX + NAV_ICON_INSET + bar * BAR_STRIDE;
                int barColor = (exactSelected || (inActiveBranch && bar == depth - 1))
                        ? DesignerTheme.CO_NESTING_BAR_SELECTED_COLOR
                        : DesignerTheme.CO_NESTING_BAR_COLOR;
                gui.fill(barLeft, outlineTop + 2, barLeft + BAR_W, outlineTop + outlineH - 2, barColor);
            }

            // Hover scrim on 24x24 icon box across the entire hovered outline item (exact CO Landing Page parity)
            if (hovered && !node.icon().isEmpty()) {
                int iconX = rowX + NAV_ICON_INSET + depth * BAR_STRIDE;
                int iconY = outlineTop + (outlineH - ICON_BOX_SIZE) / 2;
                gui.fill(iconX, iconY, iconX + ICON_BOX_SIZE, iconY + ICON_BOX_SIZE, DesignerTheme.CO_ICON_HOVER_SCRIM);
                if (node.onIconAction() != null) {
                    pendingArrowX = iconX;
                    pendingArrowY = iconY;
                    pendingArrowHighlighted = mouseX >= iconX && mouseX < iconX + ICON_BOX_SIZE
                            && mouseY >= iconY && mouseY < iconY + ICON_BOX_SIZE;
                }
            }
        }

        // Pass 2 (icon & text stratum): 1.5x (24x24) icons and 2-line marquee titles + subtitles
        // Vertical math inside 28px outline: 5px top gap + 9px title + 9px subtitle + 5px bottom gap
        gui.nextStratum();
        for (int i = 0; i < this.visibleRows.size(); i++) {
            VisibleRow row = this.visibleRows.get(i);
            int ry = this.listTop + i * ROW_H - this.scrollOffset;
            if (ry + ROW_H < this.listTop || ry > this.listBottom) continue;

            OutlineNode node = row.node();
            int depth = row.depth();
            int outlineTop = ry + 1;
            int outlineH = ROW_H - 2;
            int iconX = rowX + NAV_ICON_INSET + depth * BAR_STRIDE;
            int iconY = outlineTop + (outlineH - ICON_BOX_SIZE) / 2;

            if (!node.icon().isEmpty()) {
                node.icon().renderScaled(gui, iconX, iconY, 1.5F);
            }

            int textLeft = iconX + (node.icon().isEmpty() ? 2 : ICON_BOX_SIZE + NAV_ICON_TEXT_GAP);
            int textRight = rowX + rowW - 4;
            int titleY = outlineTop + 6;
            int subtitleY = titleY + 9;

            // Validation error/warning indicator (!) at right edge
            ValidationSeverity sev = row.expanded() ? node.ownSeverity() : node.aggregateSeverity();
            if (sev != null && sev != ValidationSeverity.INFO) {
                String badge = "!";
                int bw = font.width(badge);
                gui.text(font, badge, textRight - bw, titleY, sev.textColor(), true);
                textRight -= bw + 3;
            }

            if (textRight > textLeft) {
                int labelColor = sev == ValidationSeverity.ERROR
                        ? DesignerTheme.BADGE_ERROR
                        : (depth == 0 ? DesignerTheme.SECTION_HEADER_TEXT : 0xFFFFFFFF);
                DesignerTheme.drawMarqueeText(
                        gui,
                        font,
                        Component.literal(node.label()),
                        textLeft,
                        titleY,
                        textRight,
                        titleY + font.lineHeight,
                        labelColor,
                        false,
                        true
                );

                // Line 2 subtitle (warm gold with "[+] " prefix when collapsed, neutral grey otherwise)
                String subText = buildRowSubtitle(row);
                if (!subText.isEmpty()) {
                    int subColor = (row.hasVisibleChildren() && !row.expanded())
                            ? DesignerTheme.CO_NAV_SUBTITLE_COLLAPSED_COLOR
                            : DesignerTheme.CO_NAV_SUBTITLE_COLOR;
                    DesignerTheme.drawMarqueeText(
                            gui,
                            font,
                            Component.literal(subText),
                            textLeft,
                            subtitleY,
                            textRight,
                            subtitleY + font.lineHeight,
                            subColor,
                            false,
                            true
                    );
                }
            }
        }

        // Pass 3 (arrow stratum): render vanilla transfer arrow overlay cleanly above the hovered icon
        if (pendingArrowX >= 0) {
            gui.nextStratum();
            Identifier arrowSprite = pendingArrowHighlighted ? SELECT_HIGHLIGHTED_SPRITE : SELECT_SPRITE;
            gui.blitSprite(RenderPipelines.GUI_TEXTURED, arrowSprite, pendingArrowX, pendingArrowY, ICON_BOX_SIZE, ICON_BOX_SIZE);
        }

        gui.disableScissor();

        // Config Overhauled 4px scrollbar
        if (maxScroll > 0) {
            int trackX = this.x + this.width - SCROLLBAR_WIDTH - 2;
            gui.fill(trackX, this.listTop + 2, trackX + SCROLLBAR_WIDTH, this.listBottom - 2, DesignerTheme.CO_SCROLLBAR_TRACK);

            int trackH = Math.max(1, viewportH - 4);
            int thumbH = Math.max(16, (int) ((double) trackH * viewportH / totalH));
            int thumbRange = Math.max(1, trackH - thumbH);
            int thumbY = this.listTop + 2 + (int) Math.round(((double) this.scrollOffset / maxScroll) * thumbRange);
            gui.fill(trackX, thumbY, trackX + SCROLLBAR_WIDTH, thumbY + thumbH, DesignerTheme.CO_SCROLLBAR_THUMB);
        }
    }

    private static String buildRowSubtitle(VisibleRow row) {
        OutlineNode node = row.node();
        if (row.hasVisibleChildren() && !row.expanded()) {
            int count = node.children().size();
            String base = !node.subtitle().isEmpty() ? node.subtitle()
                    : (count + (count == 1 ? " child" : " children"));
            return "[+] " + base;
        }
        if (!node.subtitle().isEmpty()) {
            return node.subtitle();
        }
        if (row.hasVisibleChildren()) {
            int count = node.children().size();
            return count + (count == 1 ? " item" : " items");
        }
        return node.badgeText();
    }

    // -------------------------------------------------------------------------
    // Input Handling
    // -------------------------------------------------------------------------

    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        double mx = event.x();
        double my = event.y();
        int btn = event.button();
        if (mx < this.x || mx >= this.x + this.width || my < this.listTop || my >= this.listBottom) {
            this.focused = false;
            return false;
        }

        int relY = (int) my - this.listTop + this.scrollOffset;
        int idx = relY / ROW_H;
        if (idx < 0 || idx >= this.visibleRows.size()) {
            return false;
        }

        this.focused = true;
        VisibleRow row = this.visibleRows.get(idx);
        OutlineNode node = row.node();
        int rowX = getRowX();
        int iconX = rowX + NAV_ICON_INSET + row.depth() * BAR_STRIDE;

        // Right-clicking any collapsible row toggles expand/collapse (exact Config Overhauled Landing Page UX)
        if (btn == InputConstants.MOUSE_BUTTON_RIGHT && row.hasVisibleChildren()) {
            DesignerTheme.playClickSound();
            toggleExpanded(node, row.depth());
            return true;
        }

        if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
            DesignerTheme.playClickSound();
            boolean clickedIcon = !node.icon().isEmpty() && mx >= iconX && mx < iconX + ICON_BOX_SIZE;
            if (clickedIcon && node.onIconAction() != null) {
                this.selectedPath = node.path();
                this.onSelect.accept(node);
                node.onIconAction().run();
                return true;
            }
            if (row.hasVisibleChildren() && (isDoubleClick || clickedIcon)) {
                toggleExpanded(node, row.depth());
            }
            this.selectedPath = node.path();
            this.onSelect.accept(node);
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (mouseX < this.x || mouseX >= this.x + this.width || mouseY < this.listTop || mouseY >= this.listBottom) {
            return false;
        }
        int viewportH = Math.max(1, this.listBottom - this.listTop);
        int maxScroll = Math.max(0, this.visibleRows.size() * ROW_H - viewportH);
        if (maxScroll <= 0) return false;
        this.scrollOffset = Mth.clamp(this.scrollOffset - (int) Math.round(scrollY * 18.0), 0, maxScroll);
        return true;
    }

    public boolean keyPressed(KeyEvent event) {
        if (!this.focused || this.visibleRows.isEmpty()) {
            return false;
        }
        int currentIdx = findVisibleSelectedIndex();
        int visibleCount = Math.max(1, (this.listBottom - this.listTop) / ROW_H);
        return switch (event.key()) {
            case InputConstants.KEY_UP -> {
                int target = currentIdx <= 0 ? 0 : currentIdx - 1;
                selectVisibleRow(target);
                yield true;
            }
            case InputConstants.KEY_DOWN -> {
                int target = currentIdx < 0 ? 0 : Math.min(this.visibleRows.size() - 1, currentIdx + 1);
                selectVisibleRow(target);
                yield true;
            }
            case InputConstants.KEY_HOME -> {
                selectVisibleRow(0);
                yield true;
            }
            case InputConstants.KEY_END -> {
                selectVisibleRow(this.visibleRows.size() - 1);
                yield true;
            }
            case InputConstants.KEY_PAGEUP -> {
                int target = currentIdx < 0 ? 0 : Math.max(0, currentIdx - visibleCount);
                selectVisibleRow(target);
                yield true;
            }
            case InputConstants.KEY_PAGEDOWN -> {
                int target = currentIdx < 0 ? 0 : Math.min(this.visibleRows.size() - 1, currentIdx + visibleCount);
                selectVisibleRow(target);
                yield true;
            }
            case InputConstants.KEY_RIGHT -> {
                if (currentIdx >= 0 && currentIdx < this.visibleRows.size()) {
                    VisibleRow row = this.visibleRows.get(currentIdx);
                    if (row.hasVisibleChildren()) {
                        if (!row.expanded()) {
                            DesignerTheme.playClickSound();
                            toggleExpanded(row.node(), row.depth());
                            scrollSelectedIntoView();
                        } else if (currentIdx + 1 < this.visibleRows.size()
                                && this.visibleRows.get(currentIdx + 1).depth() > row.depth()) {
                            selectVisibleRow(currentIdx + 1);
                        }
                    }
                }
                yield true;
            }
            case InputConstants.KEY_LEFT -> {
                if (currentIdx >= 0 && currentIdx < this.visibleRows.size()) {
                    VisibleRow row = this.visibleRows.get(currentIdx);
                    if (row.hasVisibleChildren() && row.expanded()) {
                        DesignerTheme.playClickSound();
                        toggleExpanded(row.node(), row.depth());
                        scrollSelectedIntoView();
                    } else {
                        List<OutlineNode> chain = findAncestorChain(row.node().path());
                        if (chain.size() >= 2) {
                            OutlineNode parent = chain.get(chain.size() - 2);
                            this.selectedPath = parent.path();
                            scrollSelectedIntoView();
                            this.onSelect.accept(parent);
                        }
                    }
                }
                yield true;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_SPACE -> {
                if (currentIdx >= 0 && currentIdx < this.visibleRows.size()) {
                    VisibleRow row = this.visibleRows.get(currentIdx);
                    OutlineNode node = row.node();
                    if (node.onIconAction() != null) {
                        DesignerTheme.playClickSound();
                        node.onIconAction().run();
                    } else if (row.hasVisibleChildren()) {
                        DesignerTheme.playClickSound();
                        toggleExpanded(node, row.depth());
                        scrollSelectedIntoView();
                    } else {
                        DesignerTheme.playClickSound();
                        this.onSelect.accept(node);
                    }
                }
                yield true;
            }
            case InputConstants.KEY_DELETE -> {
                if (currentIdx >= 0 && currentIdx < this.visibleRows.size()) {
                    OutlineNode node = this.visibleRows.get(currentIdx).node();
                    if (node.onDelete() != null) {
                        DesignerTheme.playClickSound();
                        node.onDelete().run();
                        yield true;
                    }
                }
                yield false;
            }
            default -> false;
        };
    }

    private int findVisibleSelectedIndex() {
        for (int i = 0; i < this.visibleRows.size(); i++) {
            if (this.visibleRows.get(i).node().path().equals(this.selectedPath)) {
                return i;
            }
        }
        return -1;
    }

    private void selectVisibleRow(int idx) {
        if (idx < 0 || idx >= this.visibleRows.size()) return;
        VisibleRow row = this.visibleRows.get(idx);
        OutlineNode node = row.node();
        boolean changed = !node.path().equals(this.selectedPath);
        this.selectedPath = node.path();
        scrollSelectedIntoView();
        if (changed) {
            this.onSelect.accept(node);
        }
    }

    public void updateNarration(NarrationElementOutput output) {
        int idx = findVisibleSelectedIndex();
        if (this.visibleRows.isEmpty()) {
            String emptyMsg = this.searchQuery.isEmpty() ? "empty" : "no matching nodes";
            output.add(NarratedElementType.TITLE, Component.literal(this.headerTitle + " tree, " + emptyMsg));
            return;
        }
        if (idx < 0) idx = 0;
        VisibleRow row = this.visibleRows.get(idx);
        OutlineNode node = row.node();
        StringBuilder sb = new StringBuilder();
        sb.append(this.headerTitle).append(": ").append(node.label());
        String sub = buildRowSubtitle(row);
        if (!sub.isEmpty()) {
            sb.append(", ").append(sub.replace("[+] ", ""));
        }
        if (row.depth() > 0) {
            sb.append(", level ").append(row.depth() + 1);
        }
        if (row.hasVisibleChildren()) {
            sb.append(row.expanded() ? ", expanded" : ", collapsed");
        }
        ValidationSeverity sev = row.expanded() ? node.ownSeverity() : node.aggregateSeverity();
        if (sev == ValidationSeverity.ERROR) {
            sb.append(", has errors");
        } else if (sev == ValidationSeverity.WARNING) {
            sb.append(", has warnings");
        }
        output.add(NarratedElementType.TITLE, Component.literal(sb.toString()));
        output.add(NarratedElementType.POSITION, Component.literal((idx + 1) + " of " + this.visibleRows.size()));
        String usage = node.onIconAction() != null
                ? "Use Up and Down arrows to select, Enter or Space to insert"
                : (row.hasVisibleChildren()
                ? "Use Up and Down arrows to select, Left and Right to collapse or expand"
                : "Use Up and Down arrows to select");
        output.add(NarratedElementType.USAGE, Component.literal(usage));
    }
}
