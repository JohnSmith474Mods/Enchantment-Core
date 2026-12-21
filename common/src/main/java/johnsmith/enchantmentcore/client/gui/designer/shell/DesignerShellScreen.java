package johnsmith.enchantmentcore.client.gui.designer.shell;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import johnsmith.enchantmentcore.api.client.designer.EditorContext;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.InspectorFormBuilder;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.AutocompletePopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.ContextMenuPopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.DirtyConfirmModal;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.JsonEditModal;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.Overlay;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.SearchGuidePopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.StringListModal;
import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.TextEditModal;
import johnsmith.enchantmentcore.client.gui.designer.DesignerShortcuts;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Shared Master-Detail shell base screen modeled after Config Overhauled 2.0.0's Landing Page.
 * <p>
 * Used across all three Enchantment Core authoring tools ({@code EnchantmentDesignerScreen},
 * {@code DescriptionBuilderScreen}, and {@code SpellFieldDesignerScreen}) to guarantee uniform:
 * <ul>
 *   <li>Top Header Card (icon, title + dirty marker, ID + validation pill, summary, right-aligned menus).</li>
 *   <li>Left arbitrary-depth {@link OutlineTreeWidget} with 2px nesting bars, tri-state collapse, and guided search.</li>
 *   <li>Right {@link InspectorFormView} with clickable breadcrumbs, documentation banner, and declarative controls,
 *       plus subclass hooks for custom split or 3D viewport panes and wide-screen mode.</li>
 *   <li>Universal {@link UndoHistory} and rebindable Config Overhauled shortcuts.</li>
 *   <li>Full keyboard navigation, visible focus outlines, and Vanilla Screen Reader narration.</li>
 *   <li>Singleplayer pause-screen behavior, native Minecraft sound effects, and dirty-exit confirmation.</li>
 * </ul>
 *
 * @param <T> The draft state model type versioned by {@link UndoHistory}.
 */
public abstract class DesignerShellScreen<T> extends Screen {

    public record DrillDownLayer(
            String segmentId,
            Component title,
            EditorIcon icon,
            Component documentation,
            Consumer<InspectorFormBuilder> editor
    ) {}

    public record FooterButtonSpec(String label, int minWidth, boolean primary, Runnable onClick) {}

    private record HeaderButtonRect(String id, int x, int y, int w, int h, String label, String tooltip,
                                    boolean active, Runnable onClick) {}

    protected enum FocusRegion {
        HEADER,
        OUTLINE,
        SEARCH,
        DETAIL,
        FOOTER
    }

    private static final int OUTER_MARGIN = 12;
    private static final int TOP_MARGIN = 10;
    private static final int SHELL_MAX_W = 520;
    private static final int MIN_WIDE_WIDTH = 660;
    private static final int PANEL_GAP = 8;
    private static final int PANEL_PADDING = 8;
    private static final int HEADER_H = 56;
    private static final int FOOTER_H = 30;
    private static final int SEARCH_BAR_H = 20;
    private static final long TOAST_DURATION_MS = 3500L;

    protected final Screen parentScreen;
    protected final UndoHistory<T> undoHistory;

    protected OutlineTreeWidget outlineTree;
    protected InspectorFormView inspectorView;
    protected EditBox searchBox;
    protected Overlay activeOverlay;

    protected boolean wideMode = false;
    protected boolean dirty = false;

    // Shell geometry computed on init / layout
    protected int shellX, shellY, shellW;
    protected int headerY;
    protected int bodyTop, bodyBottom;
    protected int sidebarX, sidebarW, treeBottom;
    protected int rightPaneX, rightPaneW;
    protected int searchBarY, collapseBtnX, clearBtnX;

    // Virtual drill-down breadcrumb stack (Option 2B LBV & Option 4A Requirements)
    protected final List<DrillDownLayer> drillDownStack = new ArrayList<>();

    // Header & footer interactive rects rebuilt per frame
    private final List<HeaderButtonRect> headerButtons = new ArrayList<>();
    private final List<HeaderButtonRect> footerButtons = new ArrayList<>();
    private int statusPillX, statusPillY, statusPillW, statusPillH;

    // Keyboard focus state across shell regions
    protected FocusRegion focusRegion = FocusRegion.OUTLINE;
    private int focusedHeaderIndex = 0;
    private int focusedSearchSubIndex = 1; // 0 = collapse, 1 = searchBox, 2 = clear
    private int focusedFooterIndex = 0;

    // Transient status toast & narration
    private String toastMessage = "";
    private ValidationSeverity toastSeverity = ValidationSeverity.INFO;
    private long toastExpiresAtMs = 0L;
    private String pendingStatusNarration = null;

    // EditorContext backed by this shell
    protected final ShellEditorContext editorContext = new ShellEditorContext();

    protected DesignerShellScreen(Component title, Screen parentScreen, Function<T, T> stateCopier, T initialState, String initialPath) {
        super(title);
        this.parentScreen = parentScreen;
        this.undoHistory = new UndoHistory<>(stateCopier, initialState, initialPath);
    }

    // -------------------------------------------------------------------------
    // Abstract & Hook Contract for Subclasses
    // -------------------------------------------------------------------------

    /** Returns the current live draft state object (used for Undo/Redo snapshots). */
    protected abstract T getDraftState();

    /** Restores the live draft state from an Undo/Redo snapshot. */
    protected abstract void applyDraftState(T snapshot);

    /** Returns the left sidebar title (e.g., {@code "Outline"}, {@code "Structure"}, {@code "Spell Field"}). */
    protected abstract String getOutlineTitle();

    /** Builds the current root {@link OutlineNode} list from the active draft state. */
    protected abstract List<OutlineNode> buildOutlineNodes();

    /** Returns the default outline path to select if the current selection disappears. */
    protected abstract String getDefaultOutlinePath();

    /** Header card title (e.g. resolved enchantment name or spell field name). */
    protected abstract String getHeaderTitle();

    /** Header card subtitle ID (e.g. {@code "minecraft:soul_speed"}). */
    protected abstract String getHeaderIdLine();

    /** Header card 1-line summary text. */
    protected abstract String getHeaderSummaryLine();

    /** Header card icon. */
    protected abstract EditorIcon getHeaderIcon();

    /** Returns the current validation badge summary (null severity = valid). */
    protected abstract ValidationSeverity getHeaderValidationSeverity();

    /** Returns the text shown inside the clickable validation pill (e.g. {@code "✔ Valid"}, {@code "✖ 2 errors"}). */
    protected abstract String getHeaderValidationPillText();

    /** Called when the user clicks the header validation status pill (e.g. jump to first error node). */
    protected void onValidationPillClicked() {}

    /** Populates the right-pane {@link InspectorFormView} for the given selected {@link OutlineNode}. */
    protected abstract void populateInspectorForNode(OutlineNode node, InspectorFormView view, EditorContext ctx);

    /** Builds the {@code File ▾} header dropdown menu items. */
    protected abstract List<ContextMenuPopover.MenuItem> buildFileMenuItems();

    /** Performs quick save ({@code Ctrl+S}) and returns {@code true} if saved cleanly. */
    protected abstract boolean onQuickSave();

    /** Optional {@code Switch ▾} button label; return {@code null} to hide the switcher button. */
    protected String getSwitchButtonLabel() { return null; }

    /** Called when the optional {@code Switch ▾} header button is clicked. */
    protected void onSwitchButtonClicked(int anchorX, int anchorY, int anchorH) {}

    /** Whether this screen offers the {@code [⤢ Wide]} toggle button (e.g. {@code SpellFieldDesignerScreen}). */
    protected boolean supportsWideMode() { return false; }

    /** Called after {@link #wideMode} toggles so subclasses can update custom pane layouts. */
    protected void onWideModeToggled(boolean wide) {}

    /** Guided search menu entries displayed above the outline search box. */
    protected List<SearchGuidePopover.GuideEntry> buildSearchGuideEntries() {
        return List.of(
                new SearchGuidePopover.GuideEntry("#errors", "Show nodes with validation issues"),
                new SearchGuidePopover.GuideEntry("#group:", "Filter by section or group name"),
                new SearchGuidePopover.GuideEntry("#id:", "Filter by component or effect ID")
        );
    }

    /** Footer bar buttons (centered at bottom). Defaults to a single {@code Done} button. */
    protected List<FooterButtonSpec> buildFooterButtons() {
        return List.of(new FooterButtonSpec("Done", 120, true, this::onClose));
    }

    /** Active enchantment's max level for LBV preview sliders (override in enchantment screens). */
    protected int getActiveMaxLevel() { return 5; }

    /** Active target identifier for {@link EditorContext#targetId()}. */
    protected Identifier getActiveTargetId() { return Identifier.withDefaultNamespace("custom"); }

    /** Existing pointer IDs in the active draft for duplicate checks. */
    protected Set<String> getExistingPointerIds() { return Set.of(); }

    /** Backing JSON element for the currently selected outline node (override for JSON-backed nodes). */
    protected JsonElement getSelectedNodeElement(OutlineNode node) {
        return node != null && node.payload() instanceof JsonElement el ? el : new JsonObject();
    }

    /** Replaces the backing JSON element for the currently selected outline node. */
    protected void replaceSelectedNodeElement(OutlineNode node, JsonElement replacement, String actionLabel) {}

    /** Returns any field-level validation error message for {@code fieldKey}. */
    protected String getFieldValidationError(String fieldKey) { return null; }

    /**
     * Subclass hook: if {@code true}, the subclass takes over rendering and input of the right detail pane
     * (used by {@code DescriptionBuilderScreen} vertical split and {@code SpellFieldDesignerScreen} 3D mode).
     */
    protected boolean usesCustomDetailPane() { return false; }

    protected void renderCustomDetailPane(GuiGraphicsExtractor gui, int x, int y, int w, int h, int mouseX, int mouseY, float partialTick) {}

    protected boolean mouseClickedCustomDetailPane(MouseButtonEvent event, boolean isDoubleClick) { return false; }

    protected boolean mouseDraggedCustomDetailPane(MouseButtonEvent event, double dragX, double dragY) { return false; }

    protected boolean mouseReleasedCustomDetailPane(MouseButtonEvent event) { return false; }

    protected boolean mouseScrolledCustomDetailPane(double mouseX, double mouseY, double scrollX, double scrollY) { return false; }

    protected boolean keyPressedCustomDetailPane(KeyEvent event) { return false; }

    protected boolean charTypedCustomDetailPane(CharacterEvent event) { return false; }

    protected void renderCustomDetailPaneTooltip(GuiGraphicsExtractor gui, int mouseX, int mouseY) {}

    /** Subclass hook: enters keyboard focus into a custom detail pane; returns {@code true} if focusable. */
    protected boolean enterCustomDetailFocus(boolean fromStart) { return false; }

    /** Subclass hook: advances keyboard focus inside a custom detail pane; returns {@code false} to leave pane. */
    protected boolean moveCustomDetailFocus(int delta) { return false; }

    /** Subclass hook: clears keyboard focus inside a custom detail pane. */
    protected void clearCustomDetailFocus() {}

    /** Subclass hook: populates Vanilla narration for the active control inside a custom detail pane. */
    protected void narrateCustomDetailPane(NarrationElementOutput output) {}

    /**
     * Subclass hook invoked for focus-independent global viewport shortcuts (e.g. Numpad 3D camera controls)
     * before normal widget key routing.
     */
    protected boolean handleGlobalViewportShortcut(KeyEvent event, boolean textInputFocused) { return false; }

    /** Optional subclass hook invoked whenever the user clicks an outline node. */
    protected void onOutlineNodeSelected(OutlineNode node) {}

    /** Subclass hook returning true if a text input inside the detail pane currently has keyboard focus. */
    protected boolean hasFocusedDetailTextInput() {
        return !usesCustomDetailPane() && this.inspectorView != null && this.inspectorView.hasFocusedTextInput();
    }

    /** Optional subclass hook invoked immediately after a draft mutation via {@link EditorContext#commit} or {@code commitLive}. */
    protected void onStateMutated() {}

    /** Sets or clears the active overlay and wires its narration callback cleanly. */
    protected void setActiveOverlay(Overlay overlay) {
        this.activeOverlay = overlay;
        if (overlay != null) {
            overlay.setOnNarrationChanged(() -> this.triggerImmediateNarration(true));
        }
        this.triggerImmediateNarration(false);
    }

    /** Announces a transient message via Vanilla Narrator without changing keyboard focus. */
    protected void announceTransient(String message) {
        if (message == null || message.isEmpty()) return;
        this.pendingStatusNarration = message;
        this.triggerImmediateNarration(false);
    }

    // -------------------------------------------------------------------------
    // Screen Lifecycle
    // -------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        computeLayout();

        String prevSearch = this.searchBox != null ? this.searchBox.getValue() : "";
        String prevPath = this.outlineTree != null ? this.outlineTree.getSelectedPath() : getDefaultOutlinePath();

        if (this.outlineTree == null) {
            this.outlineTree = new OutlineTreeWidget(getOutlineTitle(), node -> {
                this.drillDownStack.clear();
                this.undoHistory.updateCurrentPath(node.path());
                rebuildInspector(true);
                onOutlineNodeSelected(node);
                this.triggerImmediateNarration(true);
            });
        }
        this.outlineTree.setBounds(this.sidebarX, this.bodyTop, this.sidebarW, this.treeBottom - this.bodyTop);

        if (this.inspectorView == null) {
            this.inspectorView = new InspectorFormView(this.font, this.editorContext);
        }
        this.inspectorView.setOnNarrationChanged(() -> this.triggerImmediateNarration(true));
        this.inspectorView.setBounds(this.rightPaneX, this.bodyTop, this.rightPaneW, this.bodyBottom - this.bodyTop);

        int gap = 2;
        int searchX = this.collapseBtnX + SEARCH_BAR_H + gap;
        int searchW = Math.max(40, this.clearBtnX - searchX - gap);
        this.searchBox = new EditBox(this.font, searchX, this.searchBarY, searchW, SEARCH_BAR_H, Component.literal("Search outline"));
        this.searchBox.setMaxLength(96);
        this.searchBox.setHint(Component.literal("Search...").withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY));
        this.searchBox.setValue(prevSearch);
        this.searchBox.setResponder(q -> {
            this.outlineTree.setSearchQuery(q);
            updateSearchGuideFilter(q);
        });

        refreshOutlineAndInspector(prevPath, false);
        this.outlineTree.setFocused(this.focusRegion == FocusRegion.OUTLINE);
    }

    protected int getMinWideWidth() {
        return MIN_WIDE_WIDTH;
    }

    protected boolean isWideModeAvailable() {
        return supportsWideMode() && this.width >= getMinWideWidth();
    }

    protected boolean isEffectiveWideMode() {
        return this.wideMode && isWideModeAvailable();
    }

    protected void computeLayout() {
        boolean isWide = isEffectiveWideMode();
        this.shellW = isWide
                ? Math.max(360, this.width - OUTER_MARGIN * 2)
                : Math.max(280, Math.min(this.width - OUTER_MARGIN * 2, SHELL_MAX_W));
        this.shellX = (this.width - this.shellW) / 2;
        this.headerY = TOP_MARGIN;
        this.shellY = this.headerY;
        this.bodyTop = this.headerY + HEADER_H + PANEL_GAP;
        this.bodyBottom = Math.max(this.bodyTop + 90, this.height - FOOTER_H - PANEL_GAP);

        this.sidebarX = this.shellX;
        this.sidebarW = isWide
                ? Math.clamp(this.shellW / 5, 165, 210)
                : Math.clamp((int) (this.shellW * 0.38F), 140, 190);
        this.searchBarY = this.bodyBottom - SEARCH_BAR_H;
        this.treeBottom = Math.max(this.bodyTop + 58, this.searchBarY - 6);
        this.collapseBtnX = this.sidebarX;
        this.clearBtnX = this.sidebarX + this.sidebarW - SEARCH_BAR_H;

        this.rightPaneX = this.sidebarX + this.sidebarW + PANEL_GAP;
        this.rightPaneW = Math.max(130, (this.shellX + this.shellW) - this.rightPaneX);
    }

    /**
     * Rebuilds the left outline tree and right detail inspector while preserving selection and scroll where valid.
     */
    protected void refreshOutlineAndInspector(String preferredPath, boolean resetInspectorScroll) {
        if (this.outlineTree == null || this.inspectorView == null) return;
        List<OutlineNode> roots = buildOutlineNodes();
        this.outlineTree.setRoots(roots);

        String targetPath = preferredPath;
        if (targetPath == null || targetPath.isEmpty() || this.outlineTree.findNodeByPath(targetPath) == null) {
            targetPath = getDefaultOutlinePath();
            if (this.outlineTree.findNodeByPath(targetPath) == null && !roots.isEmpty()) {
                targetPath = roots.get(0).path();
            }
        }
        this.outlineTree.setSelectedPath(targetPath != null ? targetPath : "");
        rebuildInspector(resetInspectorScroll);
    }

    /**
     * Rebuilds only the right-pane {@link InspectorFormView} for the current node + drill-down stack.
     */
    protected void rebuildInspector(boolean resetScroll) {
        if (this.inspectorView == null || this.outlineTree == null) return;
        int prevScroll = this.inspectorView.getScrollOffset();
        this.inspectorView.resetForm(resetScroll);

        OutlineNode selected = this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath());
        List<InspectorFormView.BreadcrumbSegment> crumbs = new ArrayList<>();
        boolean isRootNode = false;
        if (selected != null) {
            List<OutlineNode> chain = this.outlineTree.findAncestorChain(selected.path());
            isRootNode = chain.size() == 1;
            for (OutlineNode anc : chain) {
                String ancPath = anc.path();
                crumbs.add(new InspectorFormView.BreadcrumbSegment(stripTriggerSuffix(anc.label()), () -> {
                    this.drillDownStack.clear();
                    this.outlineTree.setSelectedPath(ancPath);
                    this.undoHistory.updateCurrentPath(ancPath);
                    rebuildInspector(true);
                }));
            }
        }

        for (int i = 0; i < this.drillDownStack.size(); i++) {
            final int keepCount = i + 1;
            DrillDownLayer layer = this.drillDownStack.get(i);
            crumbs.add(new InspectorFormView.BreadcrumbSegment(stripTriggerSuffix(layer.title().getString()), () -> {
                while (this.drillDownStack.size() > keepCount) {
                    this.drillDownStack.remove(this.drillDownStack.size() - 1);
                }
                rebuildInspector(true);
            }));
        }
        this.inspectorView.setBreadcrumbs(crumbs);
        this.inspectorView.setRootTitle(this.drillDownStack.isEmpty() && isRootNode);

        if (!this.drillDownStack.isEmpty()) {
            DrillDownLayer top = this.drillDownStack.get(this.drillDownStack.size() - 1);
            this.inspectorView.setHeaderActions(List.of(
                    new InspectorFormView.HeaderAction("← Back", "Return to parent inspector (Esc)", false, this.editorContext::navigateUp)
            ));
            this.inspectorView.setDocumentation(top.title(), "", top.icon(), top.documentation(), null, null);
            top.editor().accept(this.inspectorView);
        } else if (selected != null) {
            this.inspectorView.setHeaderActions(List.of());
            populateInspectorForNode(selected, this.inspectorView, this.editorContext);
        }

        if (!resetScroll) {
            this.inspectorView.setScrollOffset(prevScroll);
        }
    }

    private static String stripTriggerSuffix(String label) {
        if (label != null && label.endsWith(" Trigger") && label.length() > " Trigger".length()) {
            return label.substring(0, label.length() - " Trigger".length());
        }
        return label != null ? label : "";
    }

    // -------------------------------------------------------------------------
    // Undo / Redo & Status Toast
    // -------------------------------------------------------------------------

    protected void performUndo() {
        String undoneLabel = this.undoHistory.peekUndoLabel();
        UndoHistory.Entry<T> restored = this.undoHistory.undo();
        if (restored == null) {
            showStatus("Nothing to undo", ValidationSeverity.INFO);
            return;
        }
        this.dirty = true;
        applyDraftState(restored.snapshot());
        this.drillDownStack.clear();
        refreshOutlineAndInspector(restored.selectedPath(), false);
        showStatus("Undid: " + (undoneLabel != null && !undoneLabel.isEmpty() ? undoneLabel : "Edit"), ValidationSeverity.INFO);
    }

    protected void performRedo() {
        UndoHistory.Entry<T> restored = this.undoHistory.redo();
        if (restored == null) {
            showStatus("Nothing to redo", ValidationSeverity.INFO);
            return;
        }
        this.dirty = true;
        applyDraftState(restored.snapshot());
        this.drillDownStack.clear();
        refreshOutlineAndInspector(restored.selectedPath(), false);
        showStatus("Redid: " + restored.actionLabel(), ValidationSeverity.INFO);
    }

    public void showStatus(String message, ValidationSeverity severity) {
        this.toastMessage = message != null ? message : "";
        this.toastSeverity = severity != null ? severity : ValidationSeverity.INFO;
        this.toastExpiresAtMs = System.currentTimeMillis() + TOAST_DURATION_MS;
        if (!this.toastMessage.isEmpty()) {
            announceTransient(this.toastMessage);
        }
    }

    // -------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (this.activeOverlay != null) {
            this.activeOverlay.tick();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gui) {
        super.extractBackground(gui);

        // 1. Header panel backdrop (exact Config Overhauled Landing Page vanilla list texture + top/bottom separators)
        DesignerTheme.drawVanillaPanel(gui, this.shellX, this.headerY, this.shellW, HEADER_H);

        // 2. Left Outline panel backdrop (stops cleanly 6px above search bar)
        int leftPanelH = Math.max(18, this.treeBottom - this.bodyTop);
        DesignerTheme.drawVanillaPanel(gui, this.sidebarX, this.bodyTop, this.sidebarW, leftPanelH);

        // 3. Right Inspector / Detail panel backdrop
        int rightPanelH = Math.max(40, this.bodyBottom - this.bodyTop);
        DesignerTheme.drawVanillaPanel(gui, this.rightPaneX, this.bodyTop, this.rightPaneW, rightPanelH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui) {
        int mouseX = gui.mouseX();
        int mouseY = gui.mouseY();
        float partialTick = gui.partialTicks();
        int effMouseX = this.activeOverlay != null ? -1000 : mouseX;
        int effMouseY = this.activeOverlay != null ? -1000 : mouseY;

        // Native Screen render pipeline (invokes extractBackground + vanilla blur + separators + widgets)
        if (this.activeOverlay != null) {
            gui.extractWithoutMouse(() -> super.extractRenderState(gui));
        } else {
            super.extractRenderState(gui);
        }

        // 1. Top Header Card contents
        renderHeaderCard(gui, effMouseX, effMouseY);

        // 2. Left Outline Sidebar + Bottom Search Bar
        this.outlineTree.render(gui, this.font, effMouseX, effMouseY);
        renderSidebarSearchBar(gui, effMouseX, effMouseY, partialTick);

        // 3. Right Detail Pane
        if (usesCustomDetailPane()) {
            renderCustomDetailPane(gui, this.rightPaneX, this.bodyTop, this.rightPaneW,
                    this.bodyBottom - this.bodyTop, effMouseX, effMouseY, partialTick);
        } else {
            this.inspectorView.render(gui, effMouseX, effMouseY, partialTick);
        }

        // 4. Centered Footer Bar
        renderFooterBar(gui, effMouseX, effMouseY);

        // 5. Transient Status Toast
        renderToast(gui);

        // 6. Active Overlay (topmost Z stratum)
        if (this.activeOverlay != null) {
            gui.nextStratum();
            this.activeOverlay.render(gui, this.font, mouseX, mouseY, partialTick);
            return;
        }

        // 7. Hover Tooltips
        renderTooltips(gui, mouseX, mouseY);
    }

    private void renderHeaderCard(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        this.headerButtons.clear();

        // Build right-aligned header buttons at exact CO Landing Page position (headerTop + PANEL_PADDING + 3, h = 18)
        int btnY = this.headerY + PANEL_PADDING + 3;
        int btnH = 18;
        int cursorRight = this.shellX + this.shellW - PANEL_PADDING;

        int fileW = 50;
        cursorRight -= fileW;
        final int fileRight = cursorRight + fileW;
        this.headerButtons.add(new HeaderButtonRect("file", cursorRight, btnY, fileW, btnH, "File ▼",
                "Save (" + DesignerShortcuts.label(Config.KEY_QUICK_SAVE) + "), export, create new, or manage drafts",
                false, () -> openFileMenu(fileRight, btnY + btnH)));

        cursorRight -= 3;
        int editW = 50;
        cursorRight -= editW;
        final int editRight = cursorRight + editW;
        this.headerButtons.add(new HeaderButtonRect("edit", cursorRight, btnY, editW, btnH, "Edit ▼",
                "Undo (" + DesignerShortcuts.label(Config.KEY_UNDO) + "), Redo ("
                        + DesignerShortcuts.label(Config.KEY_REDO) + "), Reset, Duplicate, Delete",
                false, () -> openEditMenu(editRight, btnY + btnH)));

        if (supportsWideMode()) {
            cursorRight -= 3;
            int wideW = 54;
            cursorRight -= wideW;
            boolean wideAvail = isWideModeAvailable();
            boolean effWide = isEffectiveWideMode();
            String wideTip;
            if (!wideAvail) {
                wideTip = "Wide 3-pane mode requires at least " + getMinWideWidth()
                        + "px GUI width (current: " + this.width + "px — enlarge window or lower GUI Scale)";
            } else {
                String baseTip = effWide ? "Return to standard centered width" : "Expand to full-width 3-pane layout";
                wideTip = DesignerShortcuts.withShortcutHint(baseTip, Config.KEY_TOGGLE_WIDE_MODE);
            }
            this.headerButtons.add(new HeaderButtonRect("wide", cursorRight, btnY, wideW, btnH,
                    effWide ? "⤡ Std" : "⤢ Wide",
                    wideTip,
                    effWide,
                    wideAvail ? () -> {
                        this.wideMode = !this.wideMode;
                        onWideModeToggled(this.wideMode);
                        this.init();
                    } : null));
        }

        String switchLabel = getSwitchButtonLabel();
        if (switchLabel != null && !switchLabel.isEmpty()) {
            cursorRight -= 3;
            int swW = Math.min(120, Math.max(62, this.font.width(switchLabel) + 16));
            cursorRight -= swW;
            final int sx = cursorRight;
            this.headerButtons.add(new HeaderButtonRect("switch", sx, btnY, swW, btnH, switchLabel,
                    "Switch active target draft or registered entry", false, () -> onSwitchButtonClicked(sx, btnY, btnH)));
        }

        // Left side: 24x24 (1.5x) Icon + Bold Title* + ID/Validation + Intro Summary (exact CO Landing Page rhythm)
        int titleTop = this.headerY + PANEL_PADDING;
        int cursorX = this.shellX + PANEL_PADDING;
        EditorIcon icon = getHeaderIcon();
        if (icon != null && !icon.isEmpty()) {
            icon.renderScaled(gui, cursorX, titleTop, 1.5F);
            cursorX += 24 + 8;
        }

        int topAvailW = Math.max(60, cursorRight - cursorX - 8);
        String titleStr = getHeaderTitle() + (this.dirty ? " *" : "");
        Component titleComp = Component.literal(titleStr).withStyle(ChatFormatting.BOLD, ChatFormatting.WHITE);
        DesignerTheme.drawMarqueeText(gui, this.font, titleComp, cursorX, titleTop + 2,
                cursorX + topAvailW, titleTop + 2 + this.font.lineHeight, 0xFFFFFFFF, false, true);

        // Line 2: namespace:id + compact validation badge
        int line2Y = titleTop + 14;
        String pillText = getHeaderValidationPillText();
        ValidationSeverity pillSev = getHeaderValidationSeverity();
        int pillW = pillText != null && !pillText.isEmpty() ? this.font.width(pillText) + 8 : 0;
        int idMaxW = Math.max(40, topAvailW - pillW - 8);
        String idStr = DesignerTheme.trimToWidth(this.font, getHeaderIdLine(), idMaxW);
        gui.text(this.font, idStr, cursorX, line2Y, 0xFFAAAAAA, true);

        HeaderButtonRect focusedHeaderTarget = getFocusedHeaderTarget();

        if (pillW > 0) {
            int px = cursorX + this.font.width(idStr) + 6;
            int py = line2Y - 1;
            int ph = 11;
            this.statusPillX = px;
            this.statusPillY = py;
            this.statusPillW = pillW;
            this.statusPillH = ph;
            boolean pillHover = DesignerTheme.hitTest(mouseX, mouseY, px, py, pillW, ph);
            boolean pillFocused = focusedHeaderTarget != null && "validation_pill".equals(focusedHeaderTarget.id());
            int pBg = pillSev == null ? 0x44225522 : pillSev.bannerFillColor();
            int pBorder = pillSev == null ? DesignerTheme.BADGE_VALID : pillSev.borderColor();
            int pText = pillSev == null ? DesignerTheme.BADGE_VALID : pillSev.textColor();
            DesignerTheme.drawFlatButton(gui, px, py, pillW, ph, (pillHover || pillFocused) ? 0x88333333 : pBg, pBorder);
            if (pillFocused) {
                gui.outline(px - 1, py - 1, pillW + 2, ph + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            gui.text(this.font, pillText, px + 4, py + 2, pText, false);
        } else {
            this.statusPillW = 0;
        }

        // Draw right-aligned vanilla buttons (with focus ring if active)
        for (HeaderButtonRect hb : this.headerButtons) {
            boolean enabled = hb.onClick() != null;
            boolean hover = enabled && DesignerTheme.hitTest(mouseX, mouseY, hb.x(), hb.y(), hb.w(), hb.h());
            boolean focused = focusedHeaderTarget != null && hb.id().equals(focusedHeaderTarget.id());
            DesignerTheme.drawVanillaButton(gui, hb.x(), hb.y(), hb.w(), hb.h(), enabled, hover || focused);
            if (focused) {
                gui.outline(hb.x() - 1, hb.y() - 1, hb.w() + 2, hb.h() + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            int textCol = !enabled ? DesignerTheme.LABEL_DISABLED : (hb.active() ? DesignerTheme.SECTION_HEADER_TEXT : 0xFFFFFFFF);
            gui.centeredText(this.font, DesignerTheme.trimToWidth(this.font, hb.label(), hb.w() - 6),
                    hb.x() + hb.w() / 2, hb.y() + 5, textCol);
        }

        // Line 3: Summary intro line spanning full header inner width (matching CO's introTextWidget placement)
        int summaryY = titleTop + 30;
        DesignerTheme.drawMarqueeText(gui, this.font, Component.literal(getHeaderSummaryLine()),
                this.shellX + PANEL_PADDING, summaryY, this.shellX + this.shellW - PANEL_PADDING,
                summaryY + this.font.lineHeight, 0xFFAAAAAA, false, true);
    }

    private void renderSidebarSearchBar(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
        // Square 20x20 Tri-State Collapse Button [~] / [-] / [+]
        OutlineTreeWidget.CollapseMode mode = this.outlineTree.getCollapseMode();
        boolean colHover = DesignerTheme.hitTest(mouseX, mouseY, this.collapseBtnX, this.searchBarY, SEARCH_BAR_H, SEARCH_BAR_H);
        boolean colFocused = this.focusRegion == FocusRegion.SEARCH && this.focusedSearchSubIndex == 0;
        DesignerTheme.drawVanillaButton(gui, this.collapseBtnX, this.searchBarY, SEARCH_BAR_H, SEARCH_BAR_H, true, colHover || colFocused);
        if (colFocused) {
            gui.outline(this.collapseBtnX - 1, this.searchBarY - 1, SEARCH_BAR_H + 2, SEARCH_BAR_H + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
        }
        gui.centeredText(this.font, mode.glyph(), this.collapseBtnX + SEARCH_BAR_H / 2, this.searchBarY + 6, 0xFFFFFFFF);

        // Search EditBox
        if (this.activeOverlay != null) {
            gui.extractWithoutMouse(() -> this.searchBox.extractRenderState(gui));
        } else {
            this.searchBox.extractRenderState(gui);
        }

        // Square 20x20 Clear Button [X]
        boolean hasQuery = !this.searchBox.getValue().isEmpty();
        boolean clrHover = hasQuery && DesignerTheme.hitTest(mouseX, mouseY, this.clearBtnX, this.searchBarY, SEARCH_BAR_H, SEARCH_BAR_H);
        boolean clrFocused = hasQuery && this.focusRegion == FocusRegion.SEARCH && this.focusedSearchSubIndex == 2;
        DesignerTheme.drawVanillaButton(gui, this.clearBtnX, this.searchBarY, SEARCH_BAR_H, SEARCH_BAR_H, hasQuery, clrHover || clrFocused);
        if (clrFocused) {
            gui.outline(this.clearBtnX - 1, this.searchBarY - 1, SEARCH_BAR_H + 2, SEARCH_BAR_H + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
        }
        gui.centeredText(this.font, "X", this.clearBtnX + SEARCH_BAR_H / 2, this.searchBarY + 6,
                hasQuery ? 0xFFFFFFFF : DesignerTheme.LABEL_DISABLED);
    }

    private void renderFooterBar(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        this.footerButtons.clear();
        List<FooterButtonSpec> specs = buildFooterButtons();
        if (specs == null || specs.isEmpty()) return;

        // Exact Config Overhauled Landing Page footer button sizing & placement
        int gap = 8;
        int btnY = this.height - FOOTER_H + 4;
        int uniformW = Math.min(150, (this.shellW - gap * Math.max(0, specs.size() - 1)) / Math.max(1, specs.size()));
        int totalW = uniformW * specs.size() + Math.max(0, specs.size() - 1) * gap;
        int cx = (this.width - totalW) / 2;

        HeaderButtonRect focusedFooterTarget = null;
        int enabledCounter = 0;
        for (int i = 0; i < specs.size(); i++) {
            FooterButtonSpec s = specs.get(i);
            boolean enabled = s.onClick() != null;
            boolean hover = enabled && DesignerTheme.hitTest(mouseX, mouseY, cx, btnY, uniformW, 20);
            boolean focused = enabled && this.focusRegion == FocusRegion.FOOTER && enabledCounter == this.focusedFooterIndex;
            DesignerTheme.drawVanillaButton(gui, cx, btnY, uniformW, 20, enabled, hover || focused);
            if (focused) {
                gui.outline(cx - 1, btnY - 1, uniformW + 2, 22, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            gui.centeredText(this.font, s.label(), cx + uniformW / 2, btnY + 6, 0xFFFFFFFF);
            HeaderButtonRect rect = new HeaderButtonRect("footer_" + i, cx, btnY, uniformW, 20, s.label(), "", false, s.onClick());
            this.footerButtons.add(rect);
            if (focused) focusedFooterTarget = rect;
            if (enabled) enabledCounter++;
            cx += uniformW + gap;
        }
        if (focusedFooterTarget == null && this.focusRegion == FocusRegion.FOOTER && enabledCounter > 0) {
            this.focusedFooterIndex = Math.clamp(this.focusedFooterIndex, 0, enabledCounter - 1);
        }
    }

    private void renderToast(GuiGraphicsExtractor gui) {
        if (this.toastMessage.isEmpty() || System.currentTimeMillis() > this.toastExpiresAtMs) {
            return;
        }
        int tw = this.font.width(this.toastMessage) + 16;
        int tx = (this.width - tw) / 2;
        int ty = this.height - 50;
        DesignerTheme.drawFlatButton(gui, tx, ty, tw, 18, this.toastSeverity.bannerFillColor(), this.toastSeverity.borderColor());
        gui.centeredText(this.font, this.toastMessage, tx + tw / 2, ty + 5, this.toastSeverity.textColor());
    }

    private void renderTooltips(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        // Header buttons
        for (HeaderButtonRect hb : this.headerButtons) {
            if (!hb.tooltip().isEmpty() && DesignerTheme.hitTest(mouseX, mouseY, hb.x(), hb.y(), hb.w(), hb.h())) {
                gui.setTooltipForNextFrame(this.font, List.of(Component.literal(hb.tooltip())), Optional.empty(), mouseX, mouseY);
                return;
            }
        }
        // Collapse mode button tooltip (matching CO's right-click hint)
        if (DesignerTheme.hitTest(mouseX, mouseY, this.collapseBtnX, this.searchBarY, SEARCH_BAR_H, SEARCH_BAR_H)) {
            gui.setTooltipForNextFrame(this.font, List.of(
                    Component.literal(this.outlineTree.getCollapseMode().tooltip()),
                    Component.literal("Right-click any parent node to collapse or expand it").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)
            ), Optional.empty(), mouseX, mouseY);
            return;
        }
        // Outline hovered node tooltip (shows full label + ID if clipped)
        OutlineNode hovered = this.outlineTree.getHoveredNode();
        if (hovered != null) {
            List<Component> tips = new ArrayList<>();
            tips.add(Component.literal(hovered.label()).withStyle(ChatFormatting.YELLOW));
            if (!hovered.subtitle().isEmpty()) {
                tips.add(Component.literal(hovered.subtitle()).withStyle(ChatFormatting.GRAY));
            }
            if (!hovered.id().isEmpty() && !hovered.id().equals(hovered.label())) {
                tips.add(Component.literal(hovered.id()).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            }
            if (hovered.aggregateSeverity() != null) {
                tips.add(Component.literal("Has validation " + hovered.aggregateSeverity().name().toLowerCase() + "s")
                        .withStyle(hovered.aggregateSeverity() == ValidationSeverity.ERROR ? ChatFormatting.RED : ChatFormatting.GOLD));
            }
            gui.setTooltipForNextFrame(this.font, tips, Optional.empty(), mouseX, mouseY);
            return;
        }
        // Inspector or custom detail pane tooltips
        if (!usesCustomDetailPane()) {
            this.inspectorView.renderHoveredTooltip(gui, mouseX, mouseY);
        } else {
            renderCustomDetailPaneTooltip(gui, mouseX, mouseY);
        }
    }

    // -------------------------------------------------------------------------
    // Menus & Guided Search
    // -------------------------------------------------------------------------

    private void openFileMenu(int anchorRightX, int anchorBottomY) {
        List<ContextMenuPopover.MenuItem> items = buildFileMenuItems();
        if (items == null || items.isEmpty()) return;
        setActiveOverlay(new ContextMenuPopover(anchorRightX, anchorBottomY, 196, this.width, this.height,
                items, () -> setActiveOverlay(null)));
    }

    private void openEditMenu(int anchorRightX, int anchorBottomY) {
        List<ContextMenuPopover.MenuItem> items = new ArrayList<>();
        String undoLbl = this.undoHistory.canUndo() ? "Undo " + this.undoHistory.peekUndoLabel() : "Undo (none)";
        String redoLbl = this.undoHistory.canRedo() ? "Redo " + this.undoHistory.peekRedoLabel() : "Redo (none)";
        items.add(ContextMenuPopover.MenuItem.of(undoLbl, DesignerShortcuts.label(Config.KEY_UNDO), this::performUndo));
        items.add(ContextMenuPopover.MenuItem.of(redoLbl, DesignerShortcuts.label(Config.KEY_REDO), this::performRedo));

        OutlineNode selected = this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath());
        if (selected != null && (selected.onReset() != null || selected.onDuplicate() != null || selected.onDelete() != null)) {
            items.add(ContextMenuPopover.MenuItem.sep());
            if (selected.onReset() != null) {
                items.add(ContextMenuPopover.MenuItem.of("Reset Selected Node", "", selected.onReset()));
            }
            if (selected.onDuplicate() != null) {
                items.add(ContextMenuPopover.MenuItem.of("Duplicate Selected Node", "", selected.onDuplicate()));
            }
            if (selected.onDelete() != null) {
                items.add(ContextMenuPopover.MenuItem.danger("Delete Selected Node", selected.onDelete()));
            }
        }

        setActiveOverlay(new ContextMenuPopover(anchorRightX, anchorBottomY, 210, this.width, this.height,
                items, () -> setActiveOverlay(null)));
    }

    private void openSearchGuidePopover() {
        List<SearchGuidePopover.GuideEntry> entries = buildSearchGuideEntries();
        if (entries == null || entries.isEmpty()) return;
        String currentToken = extractCurrentSearchToken(this.searchBox.getValue());
        setActiveOverlay(new SearchGuidePopover(
                this.searchBox.getX(),
                this.searchBox.getY(),
                SEARCH_BAR_H,
                Math.max(190, this.sidebarW),
                currentToken,
                entries,
                picked -> {
                    String val = this.searchBox.getValue();
                    int lastSpace = val.lastIndexOf(' ');
                    String prefix = lastSpace >= 0 ? val.substring(0, lastSpace + 1) : "";
                    String nextVal = prefix + picked.token() + (picked.token().endsWith(":") ? "" : " ");
                    this.searchBox.setValue(nextVal);
                    this.searchBox.moveCursorToEnd(false);
                    if (!picked.token().endsWith(":")) {
                        setActiveOverlay(null);
                    }
                },
                () -> setActiveOverlay(null)
        ));
    }

    private void updateSearchGuideFilter(String fullQuery) {
        if (this.activeOverlay instanceof SearchGuidePopover guide) {
            guide.setFilter(extractCurrentSearchToken(fullQuery));
        }
    }

    private static String extractCurrentSearchToken(String query) {
        if (query == null || query.isEmpty()) return "";
        int lastSpace = query.lastIndexOf(' ');
        return lastSpace >= 0 ? query.substring(lastSpace + 1) : query;
    }

    // -------------------------------------------------------------------------
    // Shell Focus Region Traversal
    // -------------------------------------------------------------------------

    private List<HeaderButtonRect> getFocusableHeaderTargets() {
        List<HeaderButtonRect> out = new ArrayList<>();
        if (this.statusPillW > 0) {
            String pillText = getHeaderValidationPillText();
            out.add(new HeaderButtonRect("validation_pill", this.statusPillX, this.statusPillY, this.statusPillW, this.statusPillH,
                    pillText != null ? pillText : "Validation status", "Jump to validation issue", false, this::onValidationPillClicked));
        }
        for (int i = this.headerButtons.size() - 1; i >= 0; i--) {
            HeaderButtonRect hb = this.headerButtons.get(i);
            if (hb.onClick() != null) {
                out.add(hb);
            }
        }
        return out;
    }

    private HeaderButtonRect getFocusedHeaderTarget() {
        if (this.focusRegion != FocusRegion.HEADER) return null;
        List<HeaderButtonRect> targets = getFocusableHeaderTargets();
        if (targets.isEmpty()) return null;
        int idx = Math.clamp(this.focusedHeaderIndex, 0, targets.size() - 1);
        return targets.get(idx);
    }

    private List<HeaderButtonRect> getFocusableFooterTargets() {
        List<HeaderButtonRect> out = new ArrayList<>();
        for (HeaderButtonRect fb : this.footerButtons) {
            if (fb.onClick() != null) {
                out.add(fb);
            }
        }
        return out;
    }

    protected void clearAllRegionFocus() {
        if (this.searchBox != null) this.searchBox.setFocused(false);
        if (this.outlineTree != null) this.outlineTree.setFocused(false);
        if (this.inspectorView != null) this.inspectorView.clearFocus();
        clearCustomDetailFocus();
    }

    protected boolean enterFocusRegion(FocusRegion region, boolean fromStart) {
        clearAllRegionFocus();
        switch (region) {
            case HEADER -> {
                List<HeaderButtonRect> targets = getFocusableHeaderTargets();
                if (targets.isEmpty()) return false;
                this.focusRegion = FocusRegion.HEADER;
                this.focusedHeaderIndex = fromStart ? 0 : targets.size() - 1;
                this.triggerImmediateNarration(true);
                return true;
            }
            case OUTLINE -> {
                if (this.outlineTree == null) return false;
                this.focusRegion = FocusRegion.OUTLINE;
                this.outlineTree.setFocused(true);
                this.triggerImmediateNarration(true);
                return true;
            }
            case SEARCH -> {
                this.focusRegion = FocusRegion.SEARCH;
                boolean hasQuery = this.searchBox != null && !this.searchBox.getValue().isEmpty();
                this.focusedSearchSubIndex = fromStart ? 0 : (hasQuery ? 2 : 1);
                if (this.searchBox != null) {
                    this.searchBox.setFocused(this.focusedSearchSubIndex == 1);
                }
                this.triggerImmediateNarration(true);
                return true;
            }
            case DETAIL -> {
                this.focusRegion = FocusRegion.DETAIL;
                boolean entered = usesCustomDetailPane()
                        ? enterCustomDetailFocus(fromStart)
                        : (this.inspectorView != null && this.inspectorView.enterFocus(fromStart));
                if (!entered) {
                    return false;
                }
                this.triggerImmediateNarration(true);
                return true;
            }
            case FOOTER -> {
                List<HeaderButtonRect> targets = getFocusableFooterTargets();
                if (targets.isEmpty()) return false;
                this.focusRegion = FocusRegion.FOOTER;
                this.focusedFooterIndex = fromStart ? 0 : targets.size() - 1;
                this.triggerImmediateNarration(true);
                return true;
            }
        }
        return false;
    }

    protected void cycleFocusRegion(int delta) {
        FocusRegion[] order = FocusRegion.values();
        int start = this.focusRegion.ordinal();
        boolean fromStart = delta >= 0;
        for (int step = 1; step <= order.length; step++) {
            FocusRegion candidate = order[Math.floorMod(start + delta * step, order.length)];
            if (enterFocusRegion(candidate, fromStart)) {
                return;
            }
        }
    }

    protected void focusSearchBox() {
        clearAllRegionFocus();
        this.focusRegion = FocusRegion.SEARCH;
        this.focusedSearchSubIndex = 1;
        if (this.searchBox != null) {
            this.searchBox.setFocused(true);
            this.searchBox.setHighlightPos(0);
            this.searchBox.moveCursorToEnd(true);
        }
        this.triggerImmediateNarration(true);
    }

    protected void markCustomDetailFocused() {
        if (this.searchBox != null) this.searchBox.setFocused(false);
        if (this.outlineTree != null) this.outlineTree.setFocused(false);
        this.focusRegion = FocusRegion.DETAIL;
    }

    // -------------------------------------------------------------------------
    // Input Handling
    // -------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (this.activeOverlay != null) {
            boolean handled = this.activeOverlay.mouseClicked(event, isDoubleClick);
            if (handled || (this.activeOverlay != null && this.activeOverlay.isModal())) {
                return true;
            }
        }

        double mx = event.x();
        double my = event.y();

        // Header buttons
        for (HeaderButtonRect hb : this.headerButtons) {
            if (DesignerTheme.hitTest(mx, my, hb.x(), hb.y(), hb.w(), hb.h())) {
                if (hb.onClick() != null) {
                    DesignerTheme.playClickSound();
                    hb.onClick().run();
                }
                return true;
            }
        }
        // Validation status pill click
        if (this.statusPillW > 0 && DesignerTheme.hitTest(mx, my, this.statusPillX, this.statusPillY, this.statusPillW, this.statusPillH)) {
            DesignerTheme.playClickSound();
            onValidationPillClicked();
            return true;
        }
        // Footer buttons
        for (HeaderButtonRect fb : this.footerButtons) {
            if (DesignerTheme.hitTest(mx, my, fb.x(), fb.y(), fb.w(), fb.h())) {
                DesignerTheme.playClickSound();
                if (fb.onClick() != null) fb.onClick().run();
                return true;
            }
        }

        // Collapse button
        if (DesignerTheme.hitTest(mx, my, this.collapseBtnX, this.searchBarY, SEARCH_BAR_H, SEARCH_BAR_H)) {
            DesignerTheme.playClickSound();
            clearAllRegionFocus();
            this.focusRegion = FocusRegion.SEARCH;
            this.focusedSearchSubIndex = 0;
            this.outlineTree.cycleCollapseMode();
            announceTransient(this.outlineTree.getCollapseMode().tooltip());
            return true;
        }
        // Clear search button
        if (!this.searchBox.getValue().isEmpty() && DesignerTheme.hitTest(mx, my, this.clearBtnX, this.searchBarY, SEARCH_BAR_H, SEARCH_BAR_H)) {
            DesignerTheme.playClickSound();
            this.searchBox.setValue("");
            focusSearchBox();
            announceTransient("Search cleared");
            return true;
        }
        // Search box
        if (this.searchBox.mouseClicked(event, isDoubleClick)) {
            clearAllRegionFocus();
            this.focusRegion = FocusRegion.SEARCH;
            this.focusedSearchSubIndex = 1;
            this.searchBox.setFocused(true);
            openSearchGuidePopover();
            return true;
        } else {
            this.searchBox.setFocused(false);
        }

        // Left outline tree
        if (this.outlineTree.mouseClicked(event, isDoubleClick)) {
            clearAllRegionFocus();
            this.focusRegion = FocusRegion.OUTLINE;
            this.outlineTree.setFocused(true);
            return true;
        }

        // Right detail pane
        if (usesCustomDetailPane()) {
            boolean handled = mouseClickedCustomDetailPane(event, isDoubleClick);
            if (handled) {
                markCustomDetailFocused();
            }
            return handled;
        }
        boolean handled = this.inspectorView.mouseClicked(event, isDoubleClick);
        if (handled) {
            if (this.searchBox != null) this.searchBox.setFocused(false);
            if (this.outlineTree != null) this.outlineTree.setFocused(false);
            this.focusRegion = FocusRegion.DETAIL;
        }
        return handled;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.activeOverlay != null) {
            return this.activeOverlay.mouseDragged(event, dragX, dragY);
        }
        if (usesCustomDetailPane()) {
            return mouseDraggedCustomDetailPane(event, dragX, dragY);
        }
        return this.inspectorView.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.activeOverlay != null) {
            return this.activeOverlay.mouseReleased(event);
        }
        if (usesCustomDetailPane()) {
            return mouseReleasedCustomDetailPane(event);
        }
        return this.inspectorView.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.activeOverlay != null) {
            if (this.activeOverlay.mouseScrolled(mouseX, mouseY, scrollX, scrollY) || this.activeOverlay.isModal()) {
                return true;
            }
        }
        if (this.outlineTree.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (usesCustomDetailPane()) {
            return mouseScrolledCustomDetailPane(mouseX, mouseY, scrollX, scrollY);
        }
        return this.inspectorView.mouseScrolled(mouseX, mouseY, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.activeOverlay != null) {
            if (this.activeOverlay.keyPressed(event) || this.activeOverlay.isModal()) {
                return true;
            }
        }

        boolean textFocused = (this.searchBox != null && this.searchBox.isFocused()) || hasFocusedDetailTextInput();

        // Focus-independent global 3D viewport camera shortcuts (e.g. Numpad) when no overlay is open
        if (this.activeOverlay == null && handleGlobalViewportShortcut(event, textFocused)) {
            return true;
        }

        // Global rebindable Config Overhauled shortcuts
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_QUICK_SAVE, event, textFocused)) {
            if (onQuickSave()) {
                this.dirty = false;
                showStatus("Draft saved", ValidationSeverity.INFO);
            }
            return true;
        }
        if (!textFocused) {
            if (DesignerShortcuts.matches(Config.KEY_UNDO, event)) {
                performUndo();
                return true;
            }
            if (DesignerShortcuts.matches(Config.KEY_REDO, event)
                    || DesignerShortcuts.matches(Config.KEY_REDO_ALT, event)) {
                performRedo();
                return true;
            }
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_FOCUS_SEARCH, event, textFocused)) {
            focusSearchBox();
            return true;
        }
        if (isWideModeAvailable() && DesignerShortcuts.matchesRespectingTextInput(Config.KEY_TOGGLE_WIDE_MODE, event, textFocused)) {
            DesignerTheme.playClickSound();
            this.wideMode = !this.wideMode;
            onWideModeToggled(this.wideMode);
            this.init();
            announceTransient(this.wideMode ? "Wide 3-pane layout enabled" : "Standard layout enabled");
            return true;
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_NEXT_PANE, event, textFocused)) {
            cycleFocusRegion(1);
            return true;
        }
        if (DesignerShortcuts.matchesRespectingTextInput(Config.KEY_PREV_PANE, event, textFocused)) {
            cycleFocusRegion(-1);
            return true;
        }

        int key = event.key();
        boolean shift = event.hasShiftDown();

        if (key == InputConstants.KEY_ESCAPE) {
            if (!this.drillDownStack.isEmpty()) {
                this.editorContext.navigateUp();
                return true;
            }
            onClose();
            return true;
        }

        // Route to focused shell region
        switch (this.focusRegion) {
            case HEADER -> {
                List<HeaderButtonRect> targets = getFocusableHeaderTargets();
                if (targets.isEmpty()) {
                    cycleFocusRegion(shift ? -1 : 1);
                    return true;
                }
                if (key == InputConstants.KEY_TAB) {
                    int next = this.focusedHeaderIndex + (shift ? -1 : 1);
                    if (next < 0 || next >= targets.size()) {
                        cycleFocusRegion(shift ? -1 : 1);
                    } else {
                        this.focusedHeaderIndex = next;
                        this.triggerImmediateNarration(true);
                    }
                    return true;
                }
                if (key == InputConstants.KEY_RIGHT) {
                    this.focusedHeaderIndex = (this.focusedHeaderIndex + 1) % targets.size();
                    this.triggerImmediateNarration(true);
                    return true;
                }
                if (key == InputConstants.KEY_LEFT) {
                    this.focusedHeaderIndex = Math.floorMod(this.focusedHeaderIndex - 1, targets.size());
                    this.triggerImmediateNarration(true);
                    return true;
                }
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    HeaderButtonRect hb = targets.get(Math.clamp(this.focusedHeaderIndex, 0, targets.size() - 1));
                    if (hb.onClick() != null) {
                        DesignerTheme.playClickSound();
                        hb.onClick().run();
                    }
                    return true;
                }
            }
            case OUTLINE -> {
                if (key == InputConstants.KEY_TAB) {
                    cycleFocusRegion(shift ? -1 : 1);
                    return true;
                }
                if (this.outlineTree != null && this.outlineTree.keyPressed(event)) {
                    this.triggerImmediateNarration(true);
                    return true;
                }
            }
            case SEARCH -> {
                boolean hasQuery = this.searchBox != null && !this.searchBox.getValue().isEmpty();
                int maxSub = hasQuery ? 2 : 1;
                if (key == InputConstants.KEY_TAB) {
                    int next = this.focusedSearchSubIndex + (shift ? -1 : 1);
                    if (next < 0 || next > maxSub) {
                        cycleFocusRegion(shift ? -1 : 1);
                    } else {
                        this.focusedSearchSubIndex = next;
                        if (this.searchBox != null) this.searchBox.setFocused(next == 1);
                        this.triggerImmediateNarration(true);
                    }
                    return true;
                }
                if (this.focusedSearchSubIndex == 0) {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        DesignerTheme.playClickSound();
                        this.outlineTree.cycleCollapseMode();
                        announceTransient(this.outlineTree.getCollapseMode().tooltip());
                        return true;
                    }
                } else if (this.focusedSearchSubIndex == 2 && hasQuery) {
                    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                        DesignerTheme.playClickSound();
                        this.searchBox.setValue("");
                        this.focusedSearchSubIndex = 1;
                        this.searchBox.setFocused(true);
                        announceTransient("Search cleared");
                        return true;
                    }
                } else if (this.searchBox != null && this.searchBox.isFocused()) {
                    if (key == InputConstants.KEY_DOWN && this.activeOverlay == null) {
                        openSearchGuidePopover();
                        return true;
                    }
                    if (this.searchBox.keyPressed(event)) {
                        return true;
                    }
                }
            }
            case DETAIL -> {
                if (usesCustomDetailPane()) {
                    if (keyPressedCustomDetailPane(event)) {
                        return true;
                    }
                    if (key == InputConstants.KEY_TAB) {
                        if (!moveCustomDetailFocus(shift ? -1 : 1)) {
                            cycleFocusRegion(shift ? -1 : 1);
                        }
                        return true;
                    }
                } else {
                    if (this.inspectorView != null && this.inspectorView.keyPressed(event)) {
                        return true;
                    }
                    if (key == InputConstants.KEY_TAB) {
                        cycleFocusRegion(shift ? -1 : 1);
                        return true;
                    }
                }
            }
            case FOOTER -> {
                List<HeaderButtonRect> targets = getFocusableFooterTargets();
                if (targets.isEmpty()) {
                    cycleFocusRegion(shift ? -1 : 1);
                    return true;
                }
                if (key == InputConstants.KEY_TAB) {
                    int next = this.focusedFooterIndex + (shift ? -1 : 1);
                    if (next < 0 || next >= targets.size()) {
                        cycleFocusRegion(shift ? -1 : 1);
                    } else {
                        this.focusedFooterIndex = next;
                        this.triggerImmediateNarration(true);
                    }
                    return true;
                }
                if (key == InputConstants.KEY_RIGHT) {
                    this.focusedFooterIndex = (this.focusedFooterIndex + 1) % targets.size();
                    this.triggerImmediateNarration(true);
                    return true;
                }
                if (key == InputConstants.KEY_LEFT) {
                    this.focusedFooterIndex = Math.floorMod(this.focusedFooterIndex - 1, targets.size());
                    this.triggerImmediateNarration(true);
                    return true;
                }
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    HeaderButtonRect fb = targets.get(Math.clamp(this.focusedFooterIndex, 0, targets.size() - 1));
                    if (fb.onClick() != null) {
                        DesignerTheme.playClickSound();
                        fb.onClick().run();
                    }
                    return true;
                }
            }
        }

        if (key == InputConstants.KEY_TAB) {
            cycleFocusRegion(shift ? -1 : 1);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (this.activeOverlay != null) {
            if (this.activeOverlay.charTyped(event) || this.activeOverlay.isModal()) {
                return true;
            }
        }
        if (this.searchBox.isFocused()) {
            return this.searchBox.charTyped(event);
        }
        if (usesCustomDetailPane()) {
            if (charTypedCustomDetailPane(event)) return true;
        } else if (this.inspectorView.charTyped(event)) {
            return true;
        }
        return super.charTyped(event);
    }

    // -------------------------------------------------------------------------
    // Vanilla Screen Reader / Narrator Support
    // -------------------------------------------------------------------------

    @Override
    protected void updateNarrationState(NarrationElementOutput output) {
        if (this.pendingStatusNarration != null) {
            String msg = this.pendingStatusNarration;
            this.pendingStatusNarration = null;
            output.add(NarratedElementType.TITLE, Component.literal(msg));
            return;
        }

        if (this.activeOverlay != null) {
            this.activeOverlay.updateNarration(output);
            return;
        }

        switch (this.focusRegion) {
            case HEADER -> {
                List<HeaderButtonRect> targets = getFocusableHeaderTargets();
                if (!targets.isEmpty()) {
                    int idx = Math.clamp(this.focusedHeaderIndex, 0, targets.size() - 1);
                    HeaderButtonRect hb = targets.get(idx);
                    output.add(NarratedElementType.TITLE, Component.literal(hb.label() + ", button"));
                    output.add(NarratedElementType.POSITION, Component.literal(
                            (idx + 1) + " of " + targets.size() + " in " + getHeaderTitle()
                                    + (this.dirty ? " (unsaved changes)" : "") + " header"));
                    if (!hb.tooltip().isEmpty()) {
                        output.add(NarratedElementType.HINT, Component.literal(hb.tooltip()));
                    }
                    output.add(NarratedElementType.USAGE, Component.literal(
                            "Press Enter or Space to activate, Tab or Left and Right to move, "
                                    + DesignerShortcuts.label(Config.KEY_NEXT_PANE) + " for next pane"));
                } else {
                    super.updateNarrationState(output);
                }
            }
            case OUTLINE -> {
                if (this.outlineTree != null) {
                    this.outlineTree.updateNarration(output);
                }
            }
            case SEARCH -> {
                if (this.focusedSearchSubIndex == 0) {
                    output.add(NarratedElementType.TITLE, Component.literal(
                            this.outlineTree.getCollapseMode().tooltip() + ", button"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to cycle collapse mode"));
                } else if (this.focusedSearchSubIndex == 2 && this.searchBox != null && !this.searchBox.getValue().isEmpty()) {
                    output.add(NarratedElementType.TITLE, Component.literal("Clear search, button"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to clear search query"));
                } else if (this.searchBox != null) {
                    this.searchBox.updateNarration(output);
                    output.add(NarratedElementType.USAGE, Component.literal(
                            "Type to filter outline, Down arrow for search filter guide, Tab to move focus"));
                }
            }
            case DETAIL -> {
                if (usesCustomDetailPane()) {
                    narrateCustomDetailPane(output);
                } else if (this.inspectorView != null) {
                    this.inspectorView.updateNarration(output);
                }
            }
            case FOOTER -> {
                List<HeaderButtonRect> targets = getFocusableFooterTargets();
                if (!targets.isEmpty()) {
                    int idx = Math.clamp(this.focusedFooterIndex, 0, targets.size() - 1);
                    HeaderButtonRect fb = targets.get(idx);
                    output.add(NarratedElementType.TITLE, Component.literal(fb.label() + ", button"));
                    output.add(NarratedElementType.POSITION, Component.literal((idx + 1) + " of " + targets.size() + " in footer"));
                    output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to activate"));
                } else {
                    super.updateNarrationState(output);
                }
            }
        }
    }

    @Override
    public void onClose() {
        if (this.dirty) {
            setActiveOverlay(new DirtyConfirmModal(
                    this.width,
                    this.height,
                    getHeaderTitle(),
                    () -> {
                        setActiveOverlay(null);
                        if (onQuickSave()) {
                            this.dirty = false;
                            closeImmediately();
                        }
                    },
                    () -> {
                        setActiveOverlay(null);
                        this.dirty = false;
                        closeImmediately();
                    },
                    () -> setActiveOverlay(null)
            ));
            return;
        }
        closeImmediately();
    }

    protected void closeImmediately() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parentScreen);
        }
    }

    // -------------------------------------------------------------------------
    // Concrete EditorContext Implementation
    // -------------------------------------------------------------------------

    protected final class ShellEditorContext implements EditorContext {

        @Override
        public Font font() {
            return DesignerShellScreen.this.font;
        }

        @Override
        public RegistryAccess registryAccess() {
            Minecraft mc = DesignerShellScreen.this.minecraft;
            if (mc != null && mc.level != null) return mc.level.registryAccess();
            if (mc != null && mc.getConnection() != null) return mc.getConnection().registryAccess();
            return null;
        }

        @Override
        public String nodePath() {
            return DesignerShellScreen.this.outlineTree != null ? DesignerShellScreen.this.outlineTree.getSelectedPath() : "";
        }

        @Override
        public JsonElement element() {
            OutlineNode node = DesignerShellScreen.this.outlineTree != null
                    ? DesignerShellScreen.this.outlineTree.findNodeByPath(nodePath())
                    : null;
            return getSelectedNodeElement(node);
        }

        @Override
        public int maxLevel() {
            return Math.max(1, getActiveMaxLevel());
        }

        @Override
        public Identifier targetId() {
            return getActiveTargetId();
        }

        @Override
        public Set<String> existingPointerIds() {
            return getExistingPointerIds();
        }

        @Override
        public void commit(String actionLabel) {
            DesignerShellScreen.this.dirty = true;
            DesignerShellScreen.this.undoHistory.push(getDraftState(), nodePath(), actionLabel);
            DesignerShellScreen.this.onStateMutated();
            refreshOutlineAndInspector(nodePath(), false);
        }

        @Override
        public void commitLive(String coalesceKey, String actionLabel, boolean rebuildLayout) {
            DesignerShellScreen.this.dirty = true;
            DesignerShellScreen.this.undoHistory.pushCoalesced(getDraftState(), nodePath(), actionLabel, coalesceKey);
            DesignerShellScreen.this.onStateMutated();
            if (rebuildLayout) {
                refreshOutlineAndInspector(nodePath(), false);
            }
        }

        @Override
        public void replaceNodeElement(JsonElement replacement, String actionLabel) {
            OutlineNode node = DesignerShellScreen.this.outlineTree != null
                    ? DesignerShellScreen.this.outlineTree.findNodeByPath(nodePath())
                    : null;
            replaceSelectedNodeElement(node, replacement, actionLabel);
        }

        @Override
        public void navigateToPath(String targetNodePath) {
            if (DesignerShellScreen.this.outlineTree == null) return;
            if (!targetNodePath.equals(nodePath())) {
                DesignerShellScreen.this.drillDownStack.clear();
            }
            DesignerShellScreen.this.outlineTree.setSelectedPath(targetNodePath);
            DesignerShellScreen.this.undoHistory.updateCurrentPath(targetNodePath);
            rebuildInspector(false);
            DesignerShellScreen.this.triggerImmediateNarration(true);
        }

        @Override
        public void drillDown(String childSegmentId, Component title, EditorIcon icon, Component documentation,
                              Consumer<InspectorFormBuilder> editor) {
            DesignerShellScreen.this.drillDownStack.add(new DrillDownLayer(childSegmentId, title, icon, documentation, editor));
            rebuildInspector(true);
            DesignerShellScreen.this.triggerImmediateNarration(true);
        }

        @Override
        public void navigateUp() {
            if (!DesignerShellScreen.this.drillDownStack.isEmpty()) {
                DesignerShellScreen.this.drillDownStack.remove(DesignerShellScreen.this.drillDownStack.size() - 1);
                rebuildInspector(true);
                DesignerShellScreen.this.triggerImmediateNarration(true);
            }
        }

        @Override
        public String validationError(String fieldKey) {
            return getFieldValidationError(fieldKey);
        }

        @Override
        public void showStatus(String message, ValidationSeverity severity) {
            DesignerShellScreen.this.showStatus(message, severity);
        }

        @Override
        public void openTextModal(String title, String initialValue, String hint, int maxLen,
                                  List<DesignerSuggestion> suggestions, Consumer<String> onApply) {
            setActiveOverlay(new TextEditModal(
                    DesignerShellScreen.this.font,
                    DesignerShellScreen.this.width,
                    DesignerShellScreen.this.height,
                    title,
                    initialValue,
                    hint,
                    maxLen,
                    suggestions,
                    val -> {
                        setActiveOverlay(null);
                        if (onApply != null) onApply.accept(val);
                    },
                    () -> setActiveOverlay(null)
            ));
        }

        @Override
        public void openStringListModal(String title, List<String> initialItems, String addHint,
                                        List<DesignerSuggestion> suggestions, Consumer<List<String>> onApply) {
            setActiveOverlay(new StringListModal(
                    DesignerShellScreen.this.font,
                    DesignerShellScreen.this.width,
                    DesignerShellScreen.this.height,
                    title,
                    initialItems,
                    addHint,
                    suggestions,
                    list -> {
                        setActiveOverlay(null);
                        if (onApply != null) onApply.accept(list);
                    },
                    () -> setActiveOverlay(null)
            ));
        }

        @Override
        public void openJsonModal(String title, String initialJson, Function<String, String> validator,
                                  Consumer<String> onApply) {
            setActiveOverlay(new JsonEditModal(
                    DesignerShellScreen.this.font,
                    DesignerShellScreen.this.width,
                    DesignerShellScreen.this.height,
                    title,
                    initialJson,
                    validator,
                    json -> {
                        setActiveOverlay(null);
                        if (onApply != null) onApply.accept(json);
                    },
                    () -> setActiveOverlay(null)
            ));
        }

        @Override
        public void openDropdown(int width, boolean searchable, String initialQuery,
                                 List<DesignerSuggestion> items, Consumer<DesignerSuggestion> onSelect) {
            int ax = DesignerShellScreen.this.inspectorView != null ? DesignerShellScreen.this.inspectorView.getLastAnchorX() : 40;
            int ay = DesignerShellScreen.this.inspectorView != null ? DesignerShellScreen.this.inspectorView.getLastAnchorY() : 40;
            int ah = DesignerShellScreen.this.inspectorView != null ? DesignerShellScreen.this.inspectorView.getLastAnchorH() : 20;
            setActiveOverlay(new AutocompletePopover(
                    DesignerShellScreen.this.font,
                    ax,
                    ay,
                    ah,
                    width,
                    200,
                    DesignerShellScreen.this.width,
                    DesignerShellScreen.this.height,
                    searchable,
                    initialQuery,
                    items,
                    picked -> {
                        setActiveOverlay(null);
                        if (onSelect != null) onSelect.accept(picked);
                    },
                    () -> setActiveOverlay(null),
                    null,
                    null
            ));
        }
    }
}
