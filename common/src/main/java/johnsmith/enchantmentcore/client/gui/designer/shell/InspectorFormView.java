package johnsmith.enchantmentcore.client.gui.designer.shell;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import johnsmith.enchantmentcore.api.client.designer.ChildNodeSpec;
import johnsmith.enchantmentcore.api.client.designer.EditorContext;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.InspectorFormBuilder;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;
import johnsmith.enchantmentcore.client.gui.designer.DesignerWidgets;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Right-pane inspector view implementing {@link InspectorFormBuilder}.
 * <p>
 * Renders a Config Overhauled Landing-Page-style framed panel with:
 * <ul>
 *   <li>Pinned top Breadcrumb bar ({@code Effects › Location Changed › Entry #1}) + right-aligned action buttons.</li>
 *   <li>Scrollable Documentation Banner (icon, bold title, ID badge, word-wrapped explanation, validation alert box).</li>
 *   <li>Declarative form controls: sections, info boxes, text/number fields with modal icons, registry pickers,
 *       enum dropdowns, toggles, bounded-int sliders (with text toggle &amp; steppers), string lists,
 *       Option 2B LBV summary cards, FloatProviders, SpatialVectors, Option 4A Requirements, child cards, and preview sliders.</li>
 * </ul>
 */
public final class InspectorFormView implements InspectorFormBuilder {

    public record BreadcrumbSegment(String label, Runnable onClick) {}

    public record HeaderAction(String label, String tooltip, boolean active, Runnable onClick) {}

    private record TooltipZone(int x, int y, int w, int h, List<Component> lines) {}

    private record ClickRect(int x, int y, int w, int h, Runnable onClick) {}

    private record SliderBinding(
            String id,
            int x,
            int y,
            int w,
            int h,
            int min,
            int max,
            int hardMin,
            int hardMax,
            IntSupplier currentValue,
            IntConsumer onChanged
    ) {}

    private enum FocusRole {
        BUTTON("button"),
        TOGGLE("toggle"),
        DROPDOWN("dropdown"),
        TEXT_FIELD("text field"),
        SLIDER("slider"),
        BREADCRUMB("breadcrumb link"),
        CARD("item");

        final String spoken;

        FocusRole(String spoken) {
            this.spoken = spoken;
        }
    }

    private record FocusTarget(
            String id,
            FocusRole role,
            String label,
            String value,
            String hint,
            String error,
            boolean inBody,
            int x,
            int y,
            int w,
            int h,
            int bodyContentY,
            EditBox editBox,
            SliderBinding slider,
            Runnable onActivate
    ) {}

    private static final class BoundEditBox {
        final String id;
        final String label;
        final EditBox box;
        int lastScreenX, lastScreenY, lastW;
        boolean visibleThisFrame;
        boolean hasError;

        BoundEditBox(String id, String label, EditBox box) {
            this.id = id;
            this.label = label != null ? label : id;
            this.box = box;
        }
    }

    private interface FormEntry {
        int measureHeight(Font font, int contentWidth);
        void render(GuiGraphicsExtractor gui, Font font, int x, int y, int contentWidth, int mouseX, int mouseY, float partialTick);
        default void collectFocusTargets(Font font, int x, int y, int contentWidth) {}
    }

    private static final int PANEL_PADDING = 8;
    private static final int TITLE_ROW_H = 18;
    private static final int BREADCRUMB_ROW_H = 12;
    private static final int PAD_X = PANEL_PADDING;
    private static final int PAD_TOP = 4;
    private static final int ROW_H = 20;
    private static final int ROW_GAP = 4;
    private static final int SCROLLBAR_WIDTH = 4;

    private final Font font;
    private final EditorContext ctx;

    // Frame geometry
    private int x, y, width, height;
    private int bodyTop, bodyBottom;

    // Header metadata
    private List<BreadcrumbSegment> breadcrumbs = List.of();
    private List<HeaderAction> headerActions = List.of();
    private boolean rootTitle = false;
    private Component docTitle = Component.empty();
    private String docIdBadge = "";
    private EditorIcon docIcon = EditorIcon.EMPTY;
    private Component docBody = Component.empty();
    private ValidationSeverity docAlertSeverity = null;
    private Component docAlertMessage = null;

    // Declarative entries & persistent UI state across rebuilds
    private final List<FormEntry> entries = new ArrayList<>();
    private final Map<String, BoundEditBox> editBoxes = new HashMap<>();
    private final List<BoundEditBox> orderedEditBoxes = new ArrayList<>();
    private final Set<String> textModeIntFields = new HashSet<>();
    private final Map<String, Integer> liveIntCache = new HashMap<>();

    // Per-frame interactive hit zones (rebuilt each render pass for exact scroll coordinates)
    private final List<ClickRect> headerClickRects = new ArrayList<>();
    private final List<ClickRect> bodyClickRects = new ArrayList<>();
    private final List<SliderBinding> bodySliders = new ArrayList<>();
    private final List<TooltipZone> tooltipZones = new ArrayList<>();
    private final List<FocusTarget> focusTargets = new ArrayList<>();

    private int scrollOffset = 0;
    private int lastContentHeight = 0;
    private String activeSliderId = null;
    private SliderBinding activeSlider = null;
    private EditBox focusedBox = null;
    private String focusedTargetId = null;
    private boolean paneFocused = false;
    private int currentEntryContentBaseY = 0;
    private Runnable onNarrationChanged;

    // Anchor coordinates of last clicked widget for dropdown popover placement
    private int lastAnchorX = 40;
    private int lastAnchorY = 40;
    private int lastAnchorH = 20;

    public InspectorFormView(Font font, EditorContext ctx) {
        this.font = font;
        this.ctx = ctx;
    }

    public void setOnNarrationChanged(Runnable callback) {
        this.onNarrationChanged = callback;
    }

    private void notifyNarrationChanged() {
        if (this.onNarrationChanged != null) {
            this.onNarrationChanged.run();
        }
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        recomputeBodyBounds();
        clampScroll();
    }

    private boolean hasParentBreadcrumbs() {
        return this.breadcrumbs.size() > 1;
    }

    private void recomputeBodyBounds() {
        int headerH = PANEL_PADDING + TITLE_ROW_H + (hasParentBreadcrumbs() ? 2 + BREADCRUMB_ROW_H : 0) + 6;
        this.bodyTop = this.y + headerH;
        this.bodyBottom = this.y + this.height - PANEL_PADDING;
    }

    public void resetForm(boolean resetScroll) {
        this.entries.clear();
        this.editBoxes.clear();
        this.orderedEditBoxes.clear();
        this.focusTargets.clear();
        this.focusedBox = null;
        this.activeSliderId = null;
        this.activeSlider = null;
        this.rootTitle = false;
        this.docTitle = Component.empty();
        this.docIdBadge = "";
        this.docIcon = EditorIcon.EMPTY;
        this.docBody = Component.empty();
        this.docAlertSeverity = null;
        this.docAlertMessage = null;
        if (resetScroll) {
            this.scrollOffset = 0;
            this.focusedTargetId = null;
        }
    }

    public void setBreadcrumbs(List<BreadcrumbSegment> breadcrumbs) {
        this.breadcrumbs = breadcrumbs != null ? breadcrumbs : List.of();
        recomputeBodyBounds();
    }

    public void setRootTitle(boolean rootTitle) {
        this.rootTitle = rootTitle;
    }

    public void setHeaderActions(List<HeaderAction> headerActions) {
        this.headerActions = headerActions != null ? headerActions : List.of();
    }

    public void setDocumentation(Component title, String idBadge, EditorIcon icon, Component body,
                                 ValidationSeverity alertSeverity, Component alertMessage) {
        this.docTitle = title != null ? title : Component.empty();
        this.docIdBadge = idBadge != null ? idBadge : "";
        this.docIcon = icon != null ? icon : EditorIcon.EMPTY;
        this.docBody = body != null ? body : Component.empty();
        this.docAlertSeverity = alertSeverity;
        this.docAlertMessage = alertMessage;
    }

    public int getLastAnchorX() { return this.lastAnchorX; }
    public int getLastAnchorY() { return this.lastAnchorY; }
    public int getLastAnchorH() { return this.lastAnchorH; }

    public int getScrollOffset() { return this.scrollOffset; }
    public void setScrollOffset(int scrollOffset) {
        this.scrollOffset = Math.max(0, scrollOffset);
        clampScroll();
    }

    public boolean hasFocusedTextInput() {
        return this.focusedBox != null && this.focusedBox.isFocused();
    }

    // -------------------------------------------------------------------------
    // InspectorFormBuilder DSL Implementation
    // -------------------------------------------------------------------------

    @Override
    public InspectorFormBuilder section(Component title) {
        String text = title != null ? title.getString() : "";
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return 20;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                gui.text(f, Component.literal(DesignerTheme.trimToWidthBold(f, text, cw)).withStyle(ChatFormatting.BOLD),
                        rx, ry + 5, 0xFFFFFFFF, true);
                gui.fill(rx, ry + 17, rx + cw, ry + 18, DesignerTheme.CO_DIVIDER_COLOR);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder infoBox(Component message, ValidationSeverity severity) {
        ValidationSeverity sev = severity != null ? severity : ValidationSeverity.INFO;
        Component msg = message != null ? message : Component.empty();
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                List<FormattedCharSequence> lines = f.split(msg, Math.max(40, cw - 16));
                return Math.max(20, lines.size() * 10 + 10);
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                List<FormattedCharSequence> lines = f.split(msg, Math.max(40, cw - 16));
                int h = Math.max(20, lines.size() * 10 + 10);
                gui.fill(rx, ry, rx + cw, ry + h, sev.bannerFillColor());
                DesignerTheme.drawBorder(gui, rx, ry, cw, h, sev.borderColor());
                gui.fill(rx + 1, ry + 1, rx + 3, ry + h - 1, sev.textColor());
                int ly = ry + 5;
                for (FormattedCharSequence line : lines) {
                    gui.text(f, line, rx + 8, ly, sev.textColor(), false);
                    ly += 10;
                }
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder textField(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                          String hint, int maxLen, String defaultValue) {
        String current = getJsonString(targetObj, jsonKey, defaultValue != null ? defaultValue : "");
        return textField(
                "json_" + jsonKey + "_" + this.entries.size(),
                label,
                tooltip,
                current,
                hint,
                maxLen,
                List::of,
                val -> {
                    if (val.isEmpty() && (defaultValue == null || defaultValue.isEmpty())) {
                        targetObj.remove(jsonKey);
                    } else {
                        targetObj.addProperty(jsonKey, val);
                    }
                    this.ctx.commitLive("tf_" + jsonKey, "Edit " + label.getString(), false);
                }
        );
    }

    @Override
    public InspectorFormBuilder textField(String fieldId, Component label, Component tooltip, String currentValue,
                                          String hint, int maxLen, Supplier<List<DesignerSuggestion>> suggestions,
                                          Consumer<String> onChanged) {
        String labelStr = label != null ? label.getString() : fieldId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        BoundEditBox bound = createBoundEditBox(fieldId, labelStr, currentValue, hint, maxLen, onChanged);
        Runnable openModal = () -> {
            List<DesignerSuggestion> sugs = suggestions != null ? suggestions.get() : List.of();
            InspectorFormView.this.ctx.openTextModal(
                    "Edit " + labelStr,
                    bound.box.getValue(),
                    hint,
                    maxLen,
                    sugs,
                    applied -> {
                        bound.box.setValue(applied);
                        onChanged.accept(applied);
                        InspectorFormView.this.ctx.commit("Edit " + labelStr);
                    }
            );
        };
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                bound.hasError = err != null && !err.isEmpty();

                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, err);

                // Leading [Edit] modal icon button (20x20)
                boolean editHover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, 20, ROW_H);
                DesignerTheme.drawIconButton(gui, ctrlX, ry, DesignerTheme.ICON_EDIT, true, editHover);
                addTooltip(ctrlX, ry, 20, ROW_H, List.of(Component.literal("Open expanded text editor popup")));
                addBodyClick(ctrlX, ry, 20, ROW_H, openModal);

                // Inline EditBox
                int boxX = ctrlX + 22;
                int boxW = Math.max(36, ctrlW - 22);
                renderBoundBox(bound, gui, boxX, ry, boxW, mx, my, pt);
                if (bound.hasError) {
                    DesignerTheme.drawBorder(gui, boxX - 1, ry - 1, boxW + 2, ROW_H + 2, DesignerTheme.INPUT_BORDER_ERROR);
                    addTooltip(boxX, ry, boxW, ROW_H, List.of(Component.literal(err).withStyle(ChatFormatting.RED)));
                }
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                int boxX = ctrlX + 22;
                int boxW = Math.max(36, ctrlW - 22);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                addBodyFocusTarget(fieldId + ":modal", FocusRole.BUTTON, "Edit " + labelStr + " in popup",
                        "", "Open expanded text editor popup", err, ctrlX, ry, 20, ROW_H, null, null, openModal);
                addBodyFocusTarget(fieldId + ":box", FocusRole.TEXT_FIELD, labelStr,
                        bound.box.getValue(), tipStr, err, boxX, ry, boxW, ROW_H, bound.box, null, null);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder registryPicker(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                               ResourceKey<? extends Registry<?>> registryKey, boolean allowTags,
                                               String defaultValue) {
        String fieldId = "reg_" + jsonKey + "_" + this.entries.size();
        String labelStr = label != null ? label.getString() : jsonKey;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        String current = getJsonString(targetObj, jsonKey, defaultValue != null ? defaultValue : "");
        Supplier<List<DesignerSuggestion>> sugSupplier = () -> buildRegistrySuggestions(registryKey, allowTags, this.ctx.registryAccess());
        Consumer<String> writer = val -> {
            String trimmed = val.trim();
            if (trimmed.isEmpty()) {
                targetObj.remove(jsonKey);
            } else {
                targetObj.addProperty(jsonKey, trimmed);
            }
        };

        BoundEditBox bound = createBoundEditBox(fieldId, labelStr, current, allowTags ? "id or #tag" : "namespace:id", 160, val -> {
            writer.accept(val);
            this.ctx.commitLive(fieldId, "Edit " + labelStr, false);
        });
        Runnable openPickerModal = () -> InspectorFormView.this.ctx.openTextModal(
                "Pick " + labelStr,
                bound.box.getValue(),
                allowTags ? "namespace:id or #tag" : "namespace:id",
                160,
                sugSupplier.get(),
                applied -> {
                    bound.box.setValue(applied);
                    writer.accept(applied);
                    InspectorFormView.this.ctx.commit("Pick " + labelStr);
                }
        );

        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(80, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                bound.hasError = err != null && !err.isEmpty();

                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, err);

                // Leading [Edit] modal button
                boolean editHover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, 20, ROW_H);
                DesignerTheme.drawIconButton(gui, ctrlX, ry, DesignerTheme.ICON_EDIT, true, editHover);
                addTooltip(ctrlX, ry, 20, ROW_H, List.of(Component.literal("Open searchable picker modal")));
                addBodyClick(ctrlX, ry, 20, ROW_H, openPickerModal);

                // Trailing dropdown button [▼]
                int dropW = 20;
                int boxX = ctrlX + 22;
                int boxW = Math.max(36, ctrlW - 22 - dropW - 2);
                int dropX = boxX + boxW + 2;

                renderBoundBox(bound, gui, boxX, ry, boxW, mx, my, pt);
                if (bound.hasError) {
                    DesignerTheme.drawBorder(gui, boxX - 1, ry - 1, boxW + 2, ROW_H + 2, DesignerTheme.INPUT_BORDER_ERROR);
                }

                boolean dropHover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, dropX, ry, dropW, ROW_H);
                DesignerTheme.drawVanillaButton(gui, dropX, ry, dropW, ROW_H, true, dropHover);
                gui.centeredText(f, "▼", dropX + dropW / 2, ry + 6, DesignerTheme.LABEL_PRIMARY);
                addTooltip(dropX, ry, dropW, ROW_H, List.of(Component.literal("Browse registered entries")));
                addBodyClick(dropX, ry, dropW, ROW_H, () -> {
                    recordAnchor(boxX, ry, ROW_H);
                    InspectorFormView.this.ctx.openDropdown(Math.max(220, ctrlW), true, "", sugSupplier.get(), picked -> {
                        bound.box.setValue(picked.value());
                        writer.accept(picked.value());
                        InspectorFormView.this.ctx.commit("Pick " + labelStr);
                    });
                });
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(80, cw - labelW - 6);
                int dropW = 20;
                int boxX = ctrlX + 22;
                int boxW = Math.max(36, ctrlW - 22 - dropW - 2);
                int dropX = boxX + boxW + 2;
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                addBodyFocusTarget(fieldId + ":modal", FocusRole.BUTTON, "Pick " + labelStr + " in modal",
                        "", "Open searchable picker modal", err, ctrlX, ry, 20, ROW_H, null, null, openPickerModal);
                addBodyFocusTarget(fieldId + ":box", FocusRole.TEXT_FIELD, labelStr,
                        bound.box.getValue(), tipStr, err, boxX, ry, boxW, ROW_H, bound.box, null, null);
                addBodyFocusTarget(fieldId + ":drop", FocusRole.DROPDOWN, "Browse " + labelStr,
                        bound.box.getValue(), "Browse registered entries", err, dropX, ry, dropW, ROW_H, null, null, () -> {
                    recordAnchor(boxX, ry, ROW_H);
                    InspectorFormView.this.ctx.openDropdown(Math.max(220, ctrlW), true, "", sugSupplier.get(), picked -> {
                        bound.box.setValue(picked.value());
                        writer.accept(picked.value());
                        InspectorFormView.this.ctx.commit("Pick " + labelStr);
                    });
                });
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder enumDropdown(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                             List<String> options, String defaultValue) {
        String current = getJsonString(targetObj, jsonKey, defaultValue != null ? defaultValue : (options.isEmpty() ? "" : options.get(0)));
        return enumDropdown(
                "enum_" + jsonKey + "_" + this.entries.size(),
                label,
                tooltip,
                current,
                options,
                selected -> {
                    targetObj.addProperty(jsonKey, selected);
                    this.ctx.commit("Change " + label.getString());
                }
        );
    }

    @Override
    public InspectorFormBuilder enumDropdown(String fieldId, Component label, Component tooltip, String currentValue,
                                             List<String> options, Consumer<String> onSelected) {
        List<String> safeOpts = options != null ? options : List.of();
        String labelStr = label != null ? label.getString() : fieldId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        String display = currentValue != null ? currentValue : "";
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, err);

                boolean hover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, ctrlW, ROW_H);
                DesignerTheme.drawVanillaButton(gui, ctrlX, ry, ctrlW, ROW_H, true, hover);
                String trimmed = DesignerTheme.trimToWidth(f, display, ctrlW - 22);
                gui.text(f, trimmed, ctrlX + 6, ry + 6, DesignerTheme.LABEL_PRIMARY, true);
                gui.text(f, "▼", ctrlX + ctrlW - 12, ry + 6, DesignerTheme.LABEL_MUTED, false);

                addBodyClick(ctrlX, ry, ctrlW, ROW_H, () -> {
                    recordAnchor(ctrlX, ry, ROW_H);
                    List<DesignerSuggestion> items = DesignerWidgets.buildEnumSuggestions(safeOpts, labelStr);
                    InspectorFormView.this.ctx.openDropdown(Math.max(180, ctrlW), safeOpts.size() > 8, "", items, picked -> {
                        if (onSelected != null) onSelected.accept(picked.value());
                    });
                });
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                addBodyFocusTarget(fieldId, FocusRole.DROPDOWN, labelStr, display, tipStr, err, ctrlX, ry, ctrlW, ROW_H, null, null, () -> {
                    recordAnchor(ctrlX, ry, ROW_H);
                    List<DesignerSuggestion> items = DesignerWidgets.buildEnumSuggestions(safeOpts, labelStr);
                    InspectorFormView.this.ctx.openDropdown(Math.max(180, ctrlW), safeOpts.size() > 8, "", items, picked -> {
                        if (onSelected != null) onSelected.accept(picked.value());
                    });
                });
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder boolToggle(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                           boolean defaultValue) {
        boolean current = getJsonBool(targetObj, jsonKey, defaultValue);
        return boolToggle(
                "bool_" + jsonKey + "_" + this.entries.size(),
                label,
                tooltip,
                current,
                "Enabled",
                "Disabled",
                val -> {
                    targetObj.addProperty(jsonKey, val);
                    this.ctx.commit("Toggle " + label.getString());
                }
        );
    }

    @Override
    public InspectorFormBuilder boolToggle(String fieldId, Component label, Component tooltip, boolean currentValue,
                                           String onLabel, String offLabel, Consumer<Boolean> onChanged) {
        String labelStr = label != null ? label.getString() : fieldId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        String onText = onLabel != null ? onLabel : "Enabled";
        String offText = offLabel != null ? offLabel : "Disabled";
        Runnable toggle = () -> {
            if (onChanged != null) onChanged.accept(!currentValue);
        };
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, err);

                boolean hover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, ctrlW, ROW_H);
                DesignerTheme.drawVanillaButton(gui, ctrlX, ry, ctrlW, ROW_H, true, hover);
                String text = currentValue ? onText : offText;
                int col = currentValue ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_PRIMARY;
                gui.centeredText(f, DesignerTheme.trimToWidth(f, text, ctrlW - 10), ctrlX + ctrlW / 2, ry + 6, col);

                addBodyClick(ctrlX, ry, ctrlW, ROW_H, toggle);
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                String text = currentValue ? onText : offText;
                addBodyFocusTarget(fieldId, FocusRole.TOGGLE, labelStr, text, tipStr, err, ctrlX, ry, ctrlW, ROW_H, null, null, toggle);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder boundedInt(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                           int sliderMin, int sliderMax, int hardMin, int hardMax, int defaultValue) {
        int current = getJsonInt(targetObj, jsonKey, defaultValue);
        String fieldId = "int_" + jsonKey + "_" + this.entries.size();
        return boundedInt(fieldId, label, tooltip, current, sliderMin, sliderMax, hardMin, hardMax, val -> {
            targetObj.addProperty(jsonKey, val);
            this.ctx.commitLive(fieldId, "Edit " + label.getString(), false);
        });
    }

    @Override
    public InspectorFormBuilder boundedInt(String fieldId, Component label, Component tooltip, int currentValue,
                                           int sliderMin, int sliderMax, int hardMin, int hardMax, IntConsumer onChanged) {
        String labelStr = label != null ? label.getString() : fieldId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        this.liveIntCache.put(fieldId, currentValue);
        boolean isTextMode = this.textModeIntFields.contains(fieldId);
        BoundEditBox textBox = isTextMode
                ? createBoundEditBox(fieldId, labelStr, Integer.toString(currentValue), Integer.toString(hardMin), 16, str -> {
            try {
                int parsed = Math.clamp(Integer.parseInt(str.trim()), hardMin, hardMax);
                this.liveIntCache.put(fieldId, parsed);
                if (onChanged != null) onChanged.accept(parsed);
            } catch (NumberFormatException ignored) {
                // Keep typing without throwing
            }
        })
                : null;
        Runnable toggleMode = () -> {
            if (InspectorFormView.this.textModeIntFields.contains(fieldId)) {
                InspectorFormView.this.textModeIntFields.remove(fieldId);
            } else {
                InspectorFormView.this.textModeIntFields.add(fieldId);
            }
            InspectorFormView.this.ctx.navigateToPath(InspectorFormView.this.ctx.nodePath());
        };
        Runnable decAction = () -> {
            int next = Math.clamp(InspectorFormView.this.liveIntCache.getOrDefault(fieldId, currentValue) - 1, hardMin, hardMax);
            InspectorFormView.this.liveIntCache.put(fieldId, next);
            if (textBox != null) textBox.box.setValue(Integer.toString(next));
            if (onChanged != null) onChanged.accept(next);
        };
        Runnable incAction = () -> {
            int next = Math.clamp(InspectorFormView.this.liveIntCache.getOrDefault(fieldId, currentValue) + 1, hardMin, hardMax);
            InspectorFormView.this.liveIntCache.put(fieldId, next);
            if (textBox != null) textBox.box.setValue(Integer.toString(next));
            if (onChanged != null) onChanged.accept(next);
        };
        IntConsumer sliderApply = newVal -> {
            int clamped = Math.clamp(newVal, hardMin, hardMax);
            InspectorFormView.this.liveIntCache.put(fieldId, clamped);
            if (onChanged != null) onChanged.accept(clamped);
        };

        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(96, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, err);

                int curVal = InspectorFormView.this.liveIntCache.getOrDefault(fieldId, currentValue);

                // [Edit] cycle toggle between slider and text input
                boolean editHover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, 20, ROW_H);
                DesignerTheme.drawIconButton(gui, ctrlX, ry, DesignerTheme.ICON_EDIT, true, editHover);
                addTooltip(ctrlX, ry, 20, ROW_H, List.of(Component.literal(
                        isTextMode ? "Switch back to slider" : "Switch to text input (type exact integer)")));
                addBodyClick(ctrlX, ry, 20, ROW_H, toggleMode);

                int minusX = ctrlX + 22;
                int stepW = 16;
                int plusX = ctrlX + ctrlW - stepW;
                int midX = minusX + stepW + 2;
                int midW = Math.max(30, plusX - midX - 2);

                boolean canDec = curVal > hardMin;
                boolean minusHover = canDec && isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, minusX, ry, stepW, ROW_H);
                DesignerTheme.drawVanillaButton(gui, minusX, ry, stepW, ROW_H, canDec, minusHover);
                gui.centeredText(f, "-", minusX + stepW / 2, ry + 6, canDec ? DesignerTheme.LABEL_PRIMARY : DesignerTheme.LABEL_DISABLED);
                if (canDec) {
                    addBodyClick(minusX, ry, stepW, ROW_H, decAction);
                }

                if (isTextMode && textBox != null) {
                    renderBoundBox(textBox, gui, midX, ry, midW, mx, my, pt);
                } else {
                    double norm = sliderMax > sliderMin
                            ? Math.clamp((double) (curVal - sliderMin) / (sliderMax - sliderMin), 0.0, 1.0)
                            : 0.0;
                    boolean sHover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, midX, ry, midW, ROW_H);
                    boolean sDrag = fieldId.equals(InspectorFormView.this.activeSliderId);
                    DesignerTheme.drawVanillaSlider(gui, f, midX, ry, midW, ROW_H, norm, Integer.toString(curVal), sHover, sDrag);
                    addTooltip(midX, ry, midW, ROW_H, List.of(
                            Component.literal("Bounds: " + hardMin + " .. " + hardMax).withStyle(ChatFormatting.GRAY)
                    ));
                    InspectorFormView.this.bodySliders.add(new SliderBinding(
                            fieldId, midX, ry, midW, ROW_H, sliderMin, sliderMax, hardMin, hardMax,
                            () -> InspectorFormView.this.liveIntCache.getOrDefault(fieldId, currentValue), sliderApply));
                }

                boolean canInc = curVal < hardMax;
                boolean plusHover = canInc && isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, plusX, ry, stepW, ROW_H);
                DesignerTheme.drawVanillaButton(gui, plusX, ry, stepW, ROW_H, canInc, plusHover);
                gui.centeredText(f, "+", plusX + stepW / 2, ry + 6, canInc ? DesignerTheme.LABEL_PRIMARY : DesignerTheme.LABEL_DISABLED);
                if (canInc) {
                    addBodyClick(plusX, ry, stepW, ROW_H, incAction);
                }
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(96, cw - labelW - 6);
                int minusX = ctrlX + 22;
                int stepW = 16;
                int plusX = ctrlX + ctrlW - stepW;
                int midX = minusX + stepW + 2;
                int midW = Math.max(30, plusX - midX - 2);
                int curVal = InspectorFormView.this.liveIntCache.getOrDefault(fieldId, currentValue);
                String err = InspectorFormView.this.ctx.validationError(fieldId);

                addBodyFocusTarget(fieldId + ":mode", FocusRole.BUTTON,
                        isTextMode ? "Switch " + labelStr + " to slider" : "Switch " + labelStr + " to text input",
                        "", tipStr, err, ctrlX, ry, 20, ROW_H, null, null, toggleMode);
                if (curVal > hardMin) {
                    addBodyFocusTarget(fieldId + ":dec", FocusRole.BUTTON, "Decrease " + labelStr,
                            Integer.toString(curVal), "", err, minusX, ry, stepW, ROW_H, null, null, decAction);
                }
                if (isTextMode && textBox != null) {
                    addBodyFocusTarget(fieldId + ":box", FocusRole.TEXT_FIELD, labelStr,
                            textBox.box.getValue(), tipStr, err, midX, ry, midW, ROW_H, textBox.box, null, null);
                } else {
                    SliderBinding sb = new SliderBinding(
                            fieldId, midX, ry, midW, ROW_H, sliderMin, sliderMax, hardMin, hardMax,
                            () -> InspectorFormView.this.liveIntCache.getOrDefault(fieldId, currentValue), sliderApply);
                    addBodyFocusTarget(fieldId + ":slider", FocusRole.SLIDER, labelStr,
                            curVal + " (range " + hardMin + " to " + hardMax + ")", tipStr, err,
                            midX, ry, midW, ROW_H, null, sb, null);
                }
                if (curVal < hardMax) {
                    addBodyFocusTarget(fieldId + ":inc", FocusRole.BUTTON, "Increase " + labelStr,
                            Integer.toString(curVal), "", err, plusX, ry, stepW, ROW_H, null, null, incAction);
                }
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder numberField(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                            double min, double max, double defaultValue) {
        double current = getJsonDouble(targetObj, jsonKey, defaultValue);
        String fieldId = "num_" + jsonKey + "_" + this.entries.size();
        return numberField(fieldId, label, tooltip, current, min, max, val -> {
            targetObj.addProperty(jsonKey, val);
            this.ctx.commitLive(fieldId, "Edit " + label.getString(), false);
        });
    }

    @Override
    public InspectorFormBuilder numberField(String fieldId, Component label, Component tooltip, double currentValue,
                                            double min, double max, DoubleConsumer onChanged) {
        String labelStr = label != null ? label.getString() : fieldId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        BoundEditBox bound = createBoundEditBox(fieldId, labelStr, LevelBasedValueInspector.fmt(currentValue), "0.0", 24, null);
        bound.box.setResponder(raw -> {
            try {
                double v = Double.parseDouble(raw.trim());
                if (Double.isNaN(v) || Double.isInfinite(v) || v < min || v > max) {
                    bound.hasError = true;
                } else {
                    bound.hasError = false;
                    if (onChanged != null) onChanged.accept(v);
                }
            } catch (NumberFormatException ex) {
                bound.hasError = true;
            }
        });
        Runnable openModal = () -> InspectorFormView.this.ctx.openTextModal(
                "Edit " + labelStr,
                bound.box.getValue(),
                "Enter numeric value",
                24,
                List.of(),
                applied -> {
                    bound.box.setValue(applied);
                    try {
                        double v = Math.clamp(Double.parseDouble(applied.trim()), min, max);
                        bound.hasError = false;
                        if (onChanged != null) onChanged.accept(v);
                        InspectorFormView.this.ctx.commit("Edit " + labelStr);
                    } catch (NumberFormatException ignored) {
                        bound.hasError = true;
                    }
                }
        );

        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, err);

                boolean editHover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, 20, ROW_H);
                DesignerTheme.drawIconButton(gui, ctrlX, ry, DesignerTheme.ICON_EDIT, true, editHover);
                addTooltip(ctrlX, ry, 20, ROW_H, List.of(Component.literal("Edit number in modal popup")));
                addBodyClick(ctrlX, ry, 20, ROW_H, openModal);

                int boxX = ctrlX + 22;
                int boxW = Math.max(36, ctrlW - 22);
                renderBoundBox(bound, gui, boxX, ry, boxW, mx, my, pt);
                if (bound.hasError || (err != null && !err.isEmpty())) {
                    DesignerTheme.drawBorder(gui, boxX - 1, ry - 1, boxW + 2, ROW_H + 2, DesignerTheme.INPUT_BORDER_ERROR);
                    addTooltip(boxX, ry, boxW, ROW_H, List.of(
                            Component.literal(err != null && !err.isEmpty() ? err
                                    : "Must be a valid number between " + LevelBasedValueInspector.fmt(min) + " and " + LevelBasedValueInspector.fmt(max))
                                    .withStyle(ChatFormatting.RED)
                    ));
                }
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                int boxX = ctrlX + 22;
                int boxW = Math.max(36, ctrlW - 22);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                String effectiveErr = err != null && !err.isEmpty() ? err
                        : (bound.hasError ? "Invalid number" : null);
                addBodyFocusTarget(fieldId + ":modal", FocusRole.BUTTON, "Edit " + labelStr + " in popup",
                        "", "Edit number in modal popup", effectiveErr, ctrlX, ry, 20, ROW_H, null, null, openModal);
                addBodyFocusTarget(fieldId + ":box", FocusRole.TEXT_FIELD, labelStr,
                        bound.box.getValue(), tipStr, effectiveErr, boxX, ry, boxW, ROW_H, bound.box, null, null);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder stringList(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                           String addHint, Supplier<List<DesignerSuggestion>> suggestions) {
        List<String> current = new ArrayList<>();
        if (targetObj.has(jsonKey)) {
            JsonElement el = targetObj.get(jsonKey);
            if (el.isJsonArray()) {
                for (JsonElement e : el.getAsJsonArray()) {
                    if (e.isJsonPrimitive()) current.add(e.getAsString());
                }
            } else if (el.isJsonPrimitive()) {
                current.add(el.getAsString());
            }
        }
        return stringList("list_" + jsonKey + "_" + this.entries.size(), label, tooltip, current, addHint, suggestions, updated -> {
            if (updated.isEmpty()) {
                targetObj.remove(jsonKey);
            } else {
                JsonArray arr = new JsonArray();
                for (String s : updated) arr.add(s);
                targetObj.add(jsonKey, arr);
            }
            this.ctx.commit("Edit " + label.getString());
        });
    }

    @Override
    public InspectorFormBuilder stringList(String fieldId, Component label, Component tooltip, List<String> currentItems,
                                           String addHint, Supplier<List<DesignerSuggestion>> suggestions,
                                           Consumer<List<String>> onChanged) {
        String labelStr = label != null ? label.getString() : fieldId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        List<String> snapshot = currentItems != null ? List.copyOf(currentItems) : List.of();
        String btnSummary = snapshot.isEmpty()
                ? "Empty (Edit...)"
                : (snapshot.size() == 1 ? snapshot.get(0) : snapshot.size() + " items (Edit...)");
        Runnable openList = () -> {
            List<DesignerSuggestion> sugs = suggestions != null ? suggestions.get() : List.of();
            InspectorFormView.this.ctx.openStringListModal(
                    "Edit " + labelStr,
                    snapshot,
                    addHint,
                    sugs,
                    onChanged != null ? onChanged : list -> {}
            );
        };

        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, err);

                boolean hover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, ctrlW, ROW_H);
                DesignerTheme.drawVanillaButton(gui, ctrlX, ry, ctrlW, ROW_H, true, hover);
                gui.centeredText(f, DesignerTheme.trimToWidth(f, btnSummary, ctrlW - 10), ctrlX + ctrlW / 2, ry + 6, DesignerTheme.LABEL_PRIMARY);

                addBodyClick(ctrlX, ry, ctrlW, ROW_H, openList);
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                addBodyFocusTarget(fieldId, FocusRole.BUTTON, labelStr, btnSummary, tipStr, err,
                        ctrlX, ry, ctrlW, ROW_H, null, null, openList);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder levelBasedValue(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                                double defaultConstant) {
        return levelBasedValue(
                "lbv_" + jsonKey + "_" + this.entries.size(),
                label,
                tooltip,
                () -> targetObj.has(jsonKey) ? targetObj.get(jsonKey) : new JsonPrimitive(defaultConstant),
                el -> targetObj.add(jsonKey, el)
        );
    }

    @Override
    public InspectorFormBuilder levelBasedValue(String fieldId, Component label, Component tooltip,
                                                Supplier<JsonElement> getter, Consumer<JsonElement> setter) {
        String labelStr = label != null ? label.getString() : fieldId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        Runnable openDrill = () -> InspectorFormView.this.ctx.drillDown(
                fieldId,
                label,
                LevelBasedValueInspector.ICON,
                tooltip != null && !tooltip.getString().isEmpty()
                        ? tooltip
                        : Component.literal("Configure how this numeric value scales across enchantment levels."),
                subForm -> LevelBasedValueInspector.buildInspector(
                        InspectorFormView.this.ctx, subForm, getter, setter, labelStr)
        );

        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return 24;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(80, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                drawRowLabel(gui, f, rx, ry + 2, labelW, label, tooltip, err);

                boolean hover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, ctrlW, 22);
                int bg = hover ? 0xB0181818 : DesignerTheme.CARD_INNER_BG;
                int border = hover ? DesignerTheme.INPUT_BORDER_FOCUS : DesignerTheme.PANEL_BORDER_INNER;
                DesignerTheme.drawFlatButton(gui, ctrlX, ry, ctrlW, 22, bg, border);

                // Icon + Summary + trailing "Edit ▸"
                LevelBasedValueInspector.ICON.render(gui, ctrlX + 4, ry + 3);
                String editTag = "Edit ▸";
                int tagW = f.width(editTag);
                String summary = LevelBasedValueInspector.summarize(getter.get());
                int sumMaxW = Math.max(20, ctrlW - 26 - tagW - 8);
                gui.text(f, DesignerTheme.trimToWidth(f, summary, sumMaxW), ctrlX + 24, ry + 7, DesignerTheme.LABEL_PRIMARY, false);
                gui.text(f, editTag, ctrlX + ctrlW - tagW - 6, ry + 7,
                        hover ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_MUTED, false);

                addTooltip(ctrlX, ry, ctrlW, 22, List.of(
                        Component.literal(summary).withStyle(ChatFormatting.WHITE),
                        Component.literal("Click to configure scaling formula & pointer").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)
                ));
                addBodyClick(ctrlX, ry, ctrlW, 22, openDrill);
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(80, cw - labelW - 6);
                String err = InspectorFormView.this.ctx.validationError(fieldId);
                String summary = LevelBasedValueInspector.summarize(getter.get());
                addBodyFocusTarget(fieldId, FocusRole.BUTTON, labelStr, summary, tipStr, err,
                        ctrlX, ry, ctrlW, 22, null, null, openDrill);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder floatProvider(JsonObject targetObj, String jsonKey, Component label, Component tooltip,
                                              float defaultConstant) {
        String fieldId = "fp_" + jsonKey + "_" + this.entries.size();
        String labelStr = label != null ? label.getString() : fieldId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        Supplier<JsonElement> getter = () -> targetObj.has(jsonKey) ? targetObj.get(jsonKey) : new JsonPrimitive(defaultConstant);
        Consumer<JsonElement> setter = el -> targetObj.add(jsonKey, el);
        Runnable openDrill = () -> InspectorFormView.this.ctx.drillDown(
                fieldId,
                label,
                EditorIcon.EMPTY,
                tooltip != null ? tooltip : Component.literal("Configure random float distribution."),
                subForm -> buildFloatProviderInspector(subForm, getter, setter, labelStr)
        );

        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return 24;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(80, cw - labelW - 6);
                drawRowLabel(gui, f, rx, ry + 2, labelW, label, tooltip, null);

                boolean hover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, ctrlW, 22);
                DesignerTheme.drawFlatButton(gui, ctrlX, ry, ctrlW, 22,
                        hover ? 0xB0181818 : DesignerTheme.CARD_INNER_BG,
                        hover ? DesignerTheme.INPUT_BORDER_FOCUS : DesignerTheme.PANEL_BORDER_INNER);

                String summary = summarizeFloatProvider(getter.get());
                String editTag = "Edit ▸";
                int tagW = f.width(editTag);
                gui.text(f, DesignerTheme.trimToWidth(f, summary, Math.max(20, ctrlW - tagW - 14)),
                        ctrlX + 6, ry + 7, DesignerTheme.LABEL_PRIMARY, false);
                gui.text(f, editTag, ctrlX + ctrlW - tagW - 6, ry + 7,
                        hover ? DesignerTheme.SECTION_HEADER_TEXT : DesignerTheme.LABEL_MUTED, false);

                addBodyClick(ctrlX, ry, ctrlW, 22, openDrill);
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(80, cw - labelW - 6);
                String summary = summarizeFloatProvider(getter.get());
                addBodyFocusTarget(fieldId, FocusRole.BUTTON, labelStr, summary, tipStr, null,
                        ctrlX, ry, ctrlW, 22, null, null, openDrill);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder spatialVector(JsonObject targetObj, String jsonKey, Component label, Component tooltip) {
        JsonObject vec = targetObj.has(jsonKey) && targetObj.get(jsonKey).isJsonObject()
                ? targetObj.getAsJsonObject(jsonKey)
                : new JsonObject();
        targetObj.add(jsonKey, vec);

        section(label);
        if (tooltip != null && !tooltip.getString().isEmpty()) {
            infoBox(tooltip, ValidationSeverity.INFO);
        }
        levelBasedValue(vec, "x", Component.literal("World X (East)"),
                Component.literal("Global +X offset in blocks (supports LevelBasedValue scaling)."), 0.0);
        levelBasedValue(vec, "y", Component.literal("World Y (Up)"),
                Component.literal("Global +Y offset in blocks (supports LevelBasedValue scaling)."), 0.0);
        levelBasedValue(vec, "z", Component.literal("World Z (South)"),
                Component.literal("Global +Z offset in blocks (supports LevelBasedValue scaling)."), 0.0);
        levelBasedValue(vec, "forward", Component.literal("Local Forward"),
                Component.literal("Offset along the entity's look vector (forward)."), 0.0);
        levelBasedValue(vec, "up", Component.literal("Local Up"),
                Component.literal("Offset along the entity's local up vector."), 0.0);
        levelBasedValue(vec, "right", Component.literal("Local Right"),
                Component.literal("Offset along the entity's local right vector."), 0.0);
        return this;
    }

    @Override
    public InspectorFormBuilder requirements(JsonObject targetObj, String jsonKey, Component label, Component tooltip) {
        RequirementsInspector.buildRequirementsSection(this.ctx, this, targetObj, jsonKey, label, tooltip);
        return this;
    }

    @Override
    public InspectorFormBuilder childCardList(Component sectionTitle, List<ChildNodeSpec> children,
                                              String addButtonLabel, Runnable onAdd) {
        List<ChildNodeSpec> list = children != null ? List.copyOf(children) : List.of();
        String titleStr = sectionTitle != null ? sectionTitle.getString() : "";
        String addStr = addButtonLabel != null && !addButtonLabel.isEmpty() ? addButtonLabel : "+ Add";
        String sectionId = "cards_" + titleStr + "_" + this.entries.size();

        // Section header with right-aligned [+ Add] button
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return 24;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int addW = onAdd != null ? Math.max(54, f.width(addStr) + 14) : 0;
                int titleMaxW = Math.max(40, cw - addW - 8);
                String fullTitle = titleStr + " (" + list.size() + ")";
                gui.text(f, Component.literal(DesignerTheme.trimToWidthBold(f, fullTitle, titleMaxW)).withStyle(ChatFormatting.BOLD),
                        rx, ry + 7, 0xFFFFFFFF, true);
                if (onAdd != null) {
                    int bx = rx + cw - addW;
                    boolean hover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, bx, ry + 1, addW, 18);
                    DesignerTheme.drawVanillaButton(gui, bx, ry + 1, addW, 18, true, hover);
                    gui.centeredText(f, addStr, bx + addW / 2, ry + 6, DesignerTheme.LABEL_PRIMARY);
                    addBodyClick(bx, ry + 1, addW, 18, () -> {
                        recordAnchor(bx, ry + 1, 18);
                        onAdd.run();
                    });
                }
                gui.fill(rx, ry + 22, rx + cw, ry + 23, DesignerTheme.CO_DIVIDER_COLOR);
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                if (onAdd != null) {
                    int addW = Math.max(54, f.width(addStr) + 14);
                    int bx = rx + cw - addW;
                    addBodyFocusTarget(sectionId + ":add", FocusRole.BUTTON,
                            addStr + (titleStr.isEmpty() ? "" : " to " + titleStr),
                            "", "", null, bx, ry + 1, addW, 18, null, null, () -> {
                                recordAnchor(bx, ry + 1, 18);
                                onAdd.run();
                            });
                }
            }
        });

        if (list.isEmpty()) {
            this.entries.add(new FormEntry() {
                @Override
                public int measureHeight(Font f, int cw) {
                    return 22;
                }

                @Override
                public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                    gui.text(f, Component.literal("(None configured)").withStyle(ChatFormatting.ITALIC),
                            rx + 4, ry + 6, DesignerTheme.CO_NAV_SUBTITLE_COLOR, false);
                }
            });
            return this;
        }

        for (int idx = 0; idx < list.size(); idx++) {
            ChildNodeSpec spec = list.get(idx);
            String cardId = sectionId + ":card_" + idx;
            String specLabel = spec.label() != null ? spec.label().getString() : ("Item " + (idx + 1));
            String specVal = spec.summary() != null && !spec.summary().isEmpty()
                    ? spec.summary()
                    : (spec.badgeText() != null ? spec.badgeText() : "");
            String specErr = spec.severity() == ValidationSeverity.ERROR ? "Has validation error"
                    : (spec.severity() == ValidationSeverity.WARNING ? "Has validation warning" : null);

            this.entries.add(new FormEntry() {
                @Override
                public int measureHeight(Font f, int cw) {
                    return 30;
                }

                @Override
                public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                    int outlineTop = ry + 1;
                    int outlineH = 28;
                    // Action buttons on right side: [▲] [▼] [⧉] [×]
                    int btnX = rx + cw - 4;
                    int delX = -1, dupX = -1, dnX = -1, upX = -1;
                    if (spec.onDelete() != null) { btnX -= 18; delX = btnX; btnX -= 2; }
                    if (spec.onDuplicate() != null) { btnX -= 18; dupX = btnX; btnX -= 2; }
                    if (spec.onMoveDown() != null) { btnX -= 16; dnX = btnX; btnX -= 2; }
                    if (spec.onMoveUp() != null) { btnX -= 16; upX = btnX; btnX -= 2; }
                    int cardClickW = Math.max(40, btnX - rx);

                    boolean cardHover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, rx, outlineTop, cardClickW, outlineH);
                    if (cardHover) {
                        gui.fill(rx, outlineTop, rx + cw, outlineTop + outlineH, DesignerTheme.CO_ROW_SELECTED_BG);
                    } else {
                        gui.fill(rx, outlineTop, rx + cw, outlineTop + outlineH, 0x55000000);
                    }
                    int border = spec.severity() == ValidationSeverity.ERROR ? DesignerTheme.INPUT_BORDER_ERROR
                            : (cardHover ? DesignerTheme.CO_ROW_FOCUSED_OUTLINE : DesignerTheme.CO_ROW_GREY_OUTLINE);
                    gui.outline(rx, outlineTop, cw, outlineH, border);

                    int cx = rx + 2;
                    if (!spec.icon().isEmpty()) {
                        spec.icon().renderScaled(gui, cx, outlineTop + 2, 1.5F);
                        cx += 28;
                    } else {
                        cx += 4;
                    }

                    int textRight = Math.max(cx + 16, btnX - 4);
                    String titleLine = specLabel;
                    if (!spec.badgeText().isEmpty()) {
                        titleLine = titleLine + "  " + spec.badgeText();
                    }
                    int titleY = outlineTop + 6;
                    int subY = titleY + 9;
                    DesignerTheme.drawMarqueeText(gui, f, Component.literal(titleLine), cx, titleY, textRight, titleY + f.lineHeight,
                            0xFFFFFFFF, false, true);
                    if (!spec.summary().isEmpty()) {
                        DesignerTheme.drawMarqueeText(gui, f, Component.literal(spec.summary()), cx, subY, textRight, subY + f.lineHeight,
                                DesignerTheme.CO_NAV_SUBTITLE_COLOR, false, true);
                    }

                    if (spec.onSelect() != null) {
                        addBodyClick(rx, outlineTop, cardClickW, outlineH, spec.onSelect());
                    }

                    int actY = outlineTop + 5;
                    if (upX >= 0) {
                        boolean h = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, upX, actY, 16, 18);
                        DesignerTheme.drawVanillaButton(gui, upX, actY, 16, 18, true, h);
                        gui.centeredText(f, "▲", upX + 8, actY + 5, DesignerTheme.LABEL_PRIMARY);
                        addTooltip(upX, actY, 16, 18, List.of(Component.literal("Move up")));
                        addBodyClick(upX, actY, 16, 18, spec.onMoveUp());
                    }
                    if (dnX >= 0) {
                        boolean h = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, dnX, actY, 16, 18);
                        DesignerTheme.drawVanillaButton(gui, dnX, actY, 16, 18, true, h);
                        gui.centeredText(f, "▼", dnX + 8, actY + 5, DesignerTheme.LABEL_PRIMARY);
                        addTooltip(dnX, actY, 16, 18, List.of(Component.literal("Move down")));
                        addBodyClick(dnX, actY, 16, 18, spec.onMoveDown());
                    }
                    if (dupX >= 0) {
                        boolean h = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, dupX, actY, 18, 18);
                        DesignerTheme.drawVanillaButton(gui, dupX, actY, 18, 18, true, h);
                        gui.centeredText(f, "⧉", dupX + 9, actY + 5, DesignerTheme.LABEL_PRIMARY);
                        addTooltip(dupX, actY, 18, 18, List.of(Component.literal("Duplicate")));
                        addBodyClick(dupX, actY, 18, 18, spec.onDuplicate());
                    }
                    if (delX >= 0) {
                        boolean h = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, delX, actY, 18, 18);
                        DesignerTheme.drawVanillaButton(gui, delX, actY, 18, 18, true, h);
                        gui.centeredText(f, "×", delX + 9, actY + 5, 0xFFFF7777);
                        addTooltip(delX, actY, 18, 18, List.of(Component.literal("Remove")));
                        addBodyClick(delX, actY, 18, 18, spec.onDelete());
                    }
                    collectFocusTargets(f, rx, ry, cw);
                }

                @Override
                public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                    int outlineTop = ry + 1;
                    int outlineH = 28;
                    int btnX = rx + cw - 4;
                    int delX = -1, dupX = -1, dnX = -1, upX = -1;
                    if (spec.onDelete() != null) { btnX -= 18; delX = btnX; btnX -= 2; }
                    if (spec.onDuplicate() != null) { btnX -= 18; dupX = btnX; btnX -= 2; }
                    if (spec.onMoveDown() != null) { btnX -= 16; dnX = btnX; btnX -= 2; }
                    if (spec.onMoveUp() != null) { btnX -= 16; upX = btnX; btnX -= 2; }
                    int cardClickW = Math.max(40, btnX - rx);
                    int actY = outlineTop + 5;

                    if (spec.onSelect() != null) {
                        addBodyFocusTarget(cardId + ":open", FocusRole.CARD, specLabel, specVal,
                                "Press Enter to inspect", specErr, rx, outlineTop, cardClickW, outlineH,
                                null, null, spec.onSelect());
                    }
                    if (upX >= 0) {
                        addBodyFocusTarget(cardId + ":up", FocusRole.BUTTON, "Move " + specLabel + " up",
                                "", "", null, upX, actY, 16, 18, null, null, spec.onMoveUp());
                    }
                    if (dnX >= 0) {
                        addBodyFocusTarget(cardId + ":down", FocusRole.BUTTON, "Move " + specLabel + " down",
                                "", "", null, dnX, actY, 16, 18, null, null, spec.onMoveDown());
                    }
                    if (dupX >= 0) {
                        addBodyFocusTarget(cardId + ":dup", FocusRole.BUTTON, "Duplicate " + specLabel,
                                "", "", null, dupX, actY, 18, 18, null, null, spec.onDuplicate());
                    }
                    if (delX >= 0) {
                        addBodyFocusTarget(cardId + ":del", FocusRole.BUTTON, "Remove " + specLabel,
                                "", "", null, delX, actY, 18, 18, null, null, spec.onDelete());
                    }
                }
            });
        }
        return this;
    }

    @Override
    public InspectorFormBuilder actionButton(Component label, Component buttonText, Component tooltip, Runnable onClick) {
        String fieldId = "act_" + this.entries.size();
        String labelStr = label != null ? label.getString() : "";
        String btnStr = buttonText != null ? buttonText.getString() : "";
        String tipStr = tooltip != null ? tooltip.getString() : "";
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, null);

                boolean hover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, ctrlW, ROW_H);
                DesignerTheme.drawVanillaButton(gui, ctrlX, ry, ctrlW, ROW_H, onClick != null, hover);
                gui.centeredText(f, DesignerTheme.trimToWidth(f, btnStr, ctrlW - 10),
                        ctrlX + ctrlW / 2, ry + 6, DesignerTheme.LABEL_PRIMARY);
                if (onClick != null) {
                    addBodyClick(ctrlX, ry, ctrlW, ROW_H, onClick);
                }
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                if (onClick == null) return;
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                String fullLabel = labelStr.isEmpty() ? btnStr : (labelStr + ": " + btnStr);
                addBodyFocusTarget(fieldId, FocusRole.BUTTON, fullLabel, "", tipStr, null,
                        ctrlX, ry, ctrlW, ROW_H, null, null, onClick);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder previewSlider(String sliderId, Component label, Component tooltip, int min, int max,
                                              Supplier<Integer> currentSupplier, IntConsumer onChanged,
                                              IntFunction<String> labelFormatter) {
        String labelStr = label != null ? label.getString() : sliderId;
        String tipStr = tooltip != null ? tooltip.getString() : "";
        int clampedMax = Math.max(min, max);
        IntSupplier curValSupplier = () -> Math.clamp(currentSupplier.get(), min, clampedMax);
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return ROW_H;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                drawRowLabel(gui, f, rx, ry, labelW, label, tooltip, null);

                int cur = curValSupplier.getAsInt();
                double norm = clampedMax > min ? (double) (cur - min) / (clampedMax - min) : 0.0;
                boolean hover = isInsideBody(mx, my) && DesignerTheme.hitTest(mx, my, ctrlX, ry, ctrlW, ROW_H);
                boolean drag = sliderId.equals(InspectorFormView.this.activeSliderId);
                String text = labelFormatter != null ? labelFormatter.apply(cur) : Integer.toString(cur);
                DesignerTheme.drawVanillaSlider(gui, f, ctrlX, ry, ctrlW, ROW_H, norm, text, hover, drag);
                InspectorFormView.this.bodySliders.add(
                        new SliderBinding(sliderId, ctrlX, ry, ctrlW, ROW_H, min, clampedMax, min, clampedMax, curValSupplier, onChanged));
                collectFocusTargets(f, rx, ry, cw);
            }

            @Override
            public void collectFocusTargets(Font f, int rx, int ry, int cw) {
                int labelW = computeLabelWidth(cw);
                int ctrlX = rx + labelW + 6;
                int ctrlW = Math.max(60, cw - labelW - 6);
                int cur = curValSupplier.getAsInt();
                String text = labelFormatter != null ? labelFormatter.apply(cur) : Integer.toString(cur);
                SliderBinding sb = new SliderBinding(sliderId, ctrlX, ry, ctrlW, ROW_H, min, clampedMax, min, clampedMax, curValSupplier, onChanged);
                addBodyFocusTarget(sliderId, FocusRole.SLIDER, labelStr, text, tipStr, null,
                        ctrlX, ry, ctrlW, ROW_H, null, sb, null);
            }
        });
        return this;
    }

    @Override
    public InspectorFormBuilder customBlock(int blockHeight, CustomBlockRenderer renderer) {
        int h = Math.max(8, blockHeight);
        this.entries.add(new FormEntry() {
            @Override
            public int measureHeight(Font f, int cw) {
                return h;
            }

            @Override
            public void render(GuiGraphicsExtractor gui, Font f, int rx, int ry, int cw, int mx, int my, float pt) {
                if (renderer != null) {
                    renderer.render(gui, f, rx, ry, cw, h, mx, my);
                }
            }
        });
        return this;
    }

    // -------------------------------------------------------------------------
    // Rendering (Config Overhauled Landing Page Right-Pane Parity)
    // -------------------------------------------------------------------------

    public void render(GuiGraphicsExtractor gui, int mouseX, int mouseY, float partialTick) {
        this.headerClickRects.clear();
        this.bodyClickRects.clear();
        this.bodySliders.clear();
        this.tooltipZones.clear();
        this.focusTargets.clear();
        for (BoundEditBox b : this.orderedEditBoxes) {
            b.visibleThisFrame = false;
        }

        // 1. Pinned 2-line Right-Pane Title, Breadcrumbs & Header Buttons (matching CO's renderRightManifestPanel)
        renderBreadcrumbBar(gui, mouseX, mouseY);

        // 2. Scrollable Body
        int contentWidth = Math.max(120, this.width - PAD_X * 2 - 6);
        int totalH = measureTotalContentHeight(contentWidth);
        this.lastContentHeight = totalH;
        clampScroll();

        int viewportH = Math.max(1, this.bodyBottom - this.bodyTop);
        boolean hasScroll = totalH > viewportH;
        int drawW = this.width - PAD_X * 2 - (hasScroll ? (SCROLLBAR_WIDTH + 4) : 0);

        gui.enableScissor(this.x, this.bodyTop, this.x + this.width, this.bodyBottom);
        this.currentEntryContentBaseY = this.bodyTop + PAD_TOP - this.scrollOffset;
        int cursorY = this.currentEntryContentBaseY;
        int drawX = this.x + PAD_X;

        // Documentation prose & validation alerts
        cursorY = renderDocBanner(gui, drawX, cursorY, drawW);

        // Form Entries (collect focus targets even for off-screen entries so Tab can scroll to them)
        for (FormEntry entry : this.entries) {
            int eh = entry.measureHeight(this.font, drawW);
            if (cursorY + eh >= this.bodyTop - 4 && cursorY <= this.bodyBottom + 4) {
                entry.render(gui, this.font, drawX, cursorY, drawW, mouseX, mouseY, partialTick);
            } else {
                entry.collectFocusTargets(this.font, drawX, cursorY, drawW);
            }
            cursorY += eh + ROW_GAP;
        }

        // Draw high-contrast focus ring for body focus target inside scissor bounds
        if (this.paneFocused && this.focusedTargetId != null) {
            FocusTarget ft = findFocusedTarget();
            if (ft != null && ft.inBody() && ft.editBox() == null) {
                gui.outline(ft.x() - 1, ft.y() - 1, ft.w() + 2, ft.h() + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
        }
        gui.disableScissor();

        // Draw high-contrast focus ring for header focus targets (breadcrumbs & header buttons)
        if (this.paneFocused && this.focusedTargetId != null) {
            FocusTarget ft = findFocusedTarget();
            if (ft != null && !ft.inBody() && ft.editBox() == null) {
                gui.outline(ft.x() - 1, ft.y() - 1, ft.w() + 2, ft.h() + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
        }

        // Config Overhauled 4px scrollbar
        if (hasScroll) {
            int trackX = this.x + this.width - SCROLLBAR_WIDTH - 2;
            gui.fill(trackX, this.bodyTop, trackX + SCROLLBAR_WIDTH, this.bodyBottom, DesignerTheme.CO_SCROLLBAR_TRACK);
            int trackH = Math.max(1, viewportH);
            int thumbH = Math.max(16, (int) ((double) trackH * viewportH / totalH));
            int maxScroll = Math.max(1, totalH - viewportH);
            int thumbY = this.bodyTop + (int) Math.round(((double) this.scrollOffset / maxScroll) * Math.max(1, trackH - thumbH));
            gui.fill(trackX, thumbY, trackX + SCROLLBAR_WIDTH, thumbY + thumbH, DesignerTheme.CO_SCROLLBAR_THUMB);
        }
    }

    /**
     * Renders any active hover tooltip from the inspector (call after overlays check so popovers cover tooltips).
     */
    public boolean renderHoveredTooltip(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        for (int i = this.tooltipZones.size() - 1; i >= 0; i--) {
            TooltipZone tz = this.tooltipZones.get(i);
            if (!tz.lines().isEmpty() && DesignerTheme.hitTest(mouseX, mouseY, tz.x(), tz.y(), tz.w(), tz.h())) {
                gui.setTooltipForNextFrame(this.font, tz.lines(), Optional.empty(), mouseX, mouseY);
                return true;
            }
        }
        return false;
    }

    private void renderBreadcrumbBar(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        int innerLeft = this.x + PANEL_PADDING;
        int innerRight = this.x + this.width - PANEL_PADDING;
        int titleY = this.y + PANEL_PADDING;

        // Row 1 (18px): Right-aligned header action buttons + left-aligned bold pane title
        int rightX = innerRight;
        List<FocusTarget> headerActionTargets = new ArrayList<>();
        for (int i = this.headerActions.size() - 1; i >= 0; i--) {
            HeaderAction act = this.headerActions.get(i);
            int bw = Math.max(36, this.font.width(act.label()) + 12);
            rightX -= bw;
            boolean hover = DesignerTheme.hitTest(mouseX, mouseY, rightX, titleY, bw, TITLE_ROW_H);
            DesignerTheme.drawVanillaButton(gui, rightX, titleY, bw, TITLE_ROW_H, true, hover);
            gui.centeredText(this.font, act.label(), rightX + bw / 2, titleY + 5,
                    act.active() ? DesignerTheme.SECTION_HEADER_TEXT : 0xFFFFFFFF);
            if (act.tooltip() != null && !act.tooltip().isEmpty()) {
                this.tooltipZones.add(new TooltipZone(rightX, titleY, bw, TITLE_ROW_H, List.of(Component.literal(act.tooltip()))));
            }
            if (act.onClick() != null) {
                this.headerClickRects.add(new ClickRect(rightX, titleY, bw, TITLE_ROW_H, act.onClick()));
                headerActionTargets.add(new FocusTarget(
                        "header_action_" + i, FocusRole.BUTTON, act.label(),
                        act.active() ? "selected" : "", act.tooltip() != null ? act.tooltip() : "", null,
                        false, rightX, titleY, bw, TITLE_ROW_H, 0, null, null, act.onClick()));
            }
            rightX -= 3;
        }
        for (int i = headerActionTargets.size() - 1; i >= 0; i--) {
            this.focusTargets.add(headerActionTargets.get(i));
        }

        int titleRight = Math.max(innerLeft + 24, rightX - 4);
        String mainTitle = !this.docTitle.getString().isEmpty()
                ? this.docTitle.getString()
                : (!this.breadcrumbs.isEmpty() ? this.breadcrumbs.get(this.breadcrumbs.size() - 1).label() : "");
        int titleColor = this.rootTitle ? DesignerTheme.SECTION_HEADER_TEXT : 0xFFFFFFFF;
        Component titleComp = Component.literal(mainTitle).withStyle(
                ChatFormatting.BOLD, this.rootTitle ? ChatFormatting.YELLOW : ChatFormatting.WHITE);
        int titleTextY = titleY + 5;
        DesignerTheme.drawMarqueeText(gui, this.font, titleComp, innerLeft, titleTextY, titleRight, titleTextY + 10, titleColor, false, true);

        // Row 2 (12px, full width, parent segments only — omits current leaf shown in Row 1)
        int parentCount = this.breadcrumbs.size() - 1;
        if (parentCount > 0) {
            int subY = titleY + TITLE_ROW_H + 2;
            int maxW = Math.max(40, innerRight - innerLeft);
            String sep = " › ";
            int sepW = this.font.width(sep);

            // Measure full parent chain width
            int totalW = 0;
            for (int i = 0; i < parentCount; i++) {
                if (i > 0) totalW += sepW;
                totalW += this.font.width(this.breadcrumbs.get(i).label());
            }

            int firstVisible = 0;
            boolean collapsed = false;
            int ellipsisW = this.font.width("…");
            if (totalW > maxW) {
                collapsed = true;
                int used = ellipsisW + sepW;
                firstVisible = parentCount;
                for (int i = parentCount - 1; i >= 0; i--) {
                    int segW = this.font.width(this.breadcrumbs.get(i).label());
                    int add = (firstVisible < parentCount ? sepW : 0) + segW;
                    if (used + add <= maxW) {
                        used += add;
                        firstVisible = i;
                    } else {
                        break;
                    }
                }
                if (firstVisible >= parentCount) {
                    firstVisible = parentCount - 1;
                }
                if (firstVisible == 0) {
                    collapsed = false;
                }
            }

            int bx = innerLeft;
            if (collapsed) {
                final int hiddenEnd = firstVisible;
                final int ellX = bx;
                boolean ellHover = DesignerTheme.hitTest(mouseX, mouseY, ellX - 1, subY - 1, ellipsisW + 2, 11);
                int ellCol = ellHover ? 0xFFFFFFFF : 0xFFAAAAAA;
                if (ellHover) {
                    gui.text(this.font, Component.literal("…").withStyle(ChatFormatting.UNDERLINE), ellX, subY, ellCol, true);
                } else {
                    gui.text(this.font, "…", ellX, subY, ellCol, true);
                }
                StringBuilder hiddenTip = new StringBuilder();
                for (int i = 0; i < hiddenEnd; i++) {
                    if (i > 0) hiddenTip.append(" › ");
                    hiddenTip.append(this.breadcrumbs.get(i).label());
                }
                this.tooltipZones.add(new TooltipZone(ellX - 1, subY - 1, ellipsisW + 2, 11,
                        List.of(Component.literal(hiddenTip.toString()))));
                Runnable openHidden = () -> {
                    recordAnchor(ellX, subY, BREADCRUMB_ROW_H);
                    List<DesignerSuggestion> items = new ArrayList<>();
                    for (int i = 0; i < hiddenEnd; i++) {
                        BreadcrumbSegment hiddenSeg = this.breadcrumbs.get(i);
                        items.add(DesignerSuggestion.entry(String.valueOf(i), hiddenSeg.label(), "Jump to parent", "", null, 0));
                    }
                    this.ctx.openDropdown(180, false, "", items, picked -> {
                        try {
                            int idx = Integer.parseInt(picked.value());
                            if (idx >= 0 && idx < hiddenEnd && this.breadcrumbs.get(idx).onClick() != null) {
                                this.breadcrumbs.get(idx).onClick().run();
                            }
                        } catch (NumberFormatException ignored) {}
                    });
                };
                this.headerClickRects.add(new ClickRect(ellX - 1, subY - 1, ellipsisW + 2, 11, openHidden));
                addHeaderFocusTarget("crumb_collapsed", FocusRole.BREADCRUMB, "Collapsed parent path",
                        hiddenTip.toString(), "Press Enter to jump to a parent", ellX - 1, subY - 1, ellipsisW + 2, 11, openHidden);
                bx += ellipsisW;
                gui.text(this.font, sep, bx, subY, 0xFF888888, true);
                bx += sepW;
            }

            for (int i = firstVisible; i < parentCount; i++) {
                BreadcrumbSegment seg = this.breadcrumbs.get(i);
                if (i > firstVisible) {
                    if (bx + sepW > innerRight) break;
                    gui.text(this.font, sep, bx, subY, 0xFF888888, true);
                    bx += sepW;
                }
                int avail = innerRight - bx;
                if (avail < 12) break;
                String text = DesignerTheme.trimToWidth(this.font, seg.label(), avail);
                int tw = this.font.width(text);
                boolean clickable = seg.onClick() != null;
                boolean hover = clickable && DesignerTheme.hitTest(mouseX, mouseY, bx - 1, subY - 1, tw + 2, 11);
                int col = hover ? 0xFFFFFFFF : 0xFFAAAAAA;
                if (hover) {
                    gui.text(this.font, Component.literal(text).withStyle(ChatFormatting.UNDERLINE), bx, subY, col, true);
                } else {
                    gui.text(this.font, text, bx, subY, col, true);
                }
                if (clickable) {
                    this.headerClickRects.add(new ClickRect(bx - 1, subY - 1, tw + 2, 11, seg.onClick()));
                    addHeaderFocusTarget("crumb_" + i, FocusRole.BREADCRUMB, seg.label(),
                            "", "Navigate up to " + seg.label(), bx - 1, subY - 1, tw + 2, 11, seg.onClick());
                }
                bx += tw;
            }
        }

        // Exact Config Overhauled 1px translucent divider line
        int dividerY = this.bodyTop - 4;
        gui.fill(innerLeft, dividerY, innerRight, dividerY + 1, DesignerTheme.CO_DIVIDER_COLOR);
    }

    private int measureDocBannerHeight(int drawW) {
        if (this.docBody.getString().isEmpty() && this.docAlertMessage == null) {
            return 0;
        }
        int h = 0;
        if (!this.docBody.getString().isEmpty()) {
            List<FormattedCharSequence> lines = this.font.split(this.docBody, Math.max(40, drawW - 2));
            h += lines.size() * 10 + 4;
        }
        if (this.docAlertMessage != null && !this.docAlertMessage.getString().isEmpty()) {
            List<FormattedCharSequence> lines = this.font.split(this.docAlertMessage, Math.max(40, drawW - 16));
            h += Math.max(18, lines.size() * 10 + 8) + 4;
        }
        return h + 4;
    }

    private int renderDocBanner(GuiGraphicsExtractor gui, int rx, int ry, int drawW) {
        if (this.docBody.getString().isEmpty() && this.docAlertMessage == null) {
            return ry;
        }
        int yCursor = ry;

        if (!this.docBody.getString().isEmpty()) {
            List<FormattedCharSequence> lines = this.font.split(this.docBody, Math.max(40, drawW - 2));
            for (FormattedCharSequence line : lines) {
                gui.text(this.font, line, rx, yCursor, 0xFFCCCCCC, true);
                yCursor += 10;
            }
            yCursor += 4;
        }

        if (this.docAlertMessage != null && !this.docAlertMessage.getString().isEmpty()) {
            ValidationSeverity sev = this.docAlertSeverity != null ? this.docAlertSeverity : ValidationSeverity.WARNING;
            List<FormattedCharSequence> lines = this.font.split(this.docAlertMessage, Math.max(40, drawW - 16));
            int bh = Math.max(18, lines.size() * 10 + 8);
            gui.fill(rx, yCursor, rx + drawW, yCursor + bh, sev.bannerFillColor());
            DesignerTheme.drawBorder(gui, rx, yCursor, drawW, bh, sev.borderColor());
            gui.fill(rx + 1, yCursor + 1, rx + 3, yCursor + bh - 1, sev.textColor());
            int ly = yCursor + 4;
            for (FormattedCharSequence line : lines) {
                gui.text(this.font, line, rx + 8, ly, sev.textColor(), false);
                ly += 10;
            }
            yCursor += bh + 4;
        }

        return yCursor + 4;
    }

    private int measureTotalContentHeight(int drawW) {
        int total = PAD_TOP + measureDocBannerHeight(drawW);
        for (FormEntry e : this.entries) {
            total += e.measureHeight(this.font, drawW) + ROW_GAP;
        }
        return total + 12;
    }

    // -------------------------------------------------------------------------
    // Input Routing & Keyboard Focus
    // -------------------------------------------------------------------------

    public boolean isPaneFocused() {
        return this.paneFocused;
    }

    public boolean enterFocus(boolean fromStart) {
        if (this.focusTargets.isEmpty()) {
            this.paneFocused = false;
            this.focusedTargetId = null;
            clearFocusedBox();
            return false;
        }
        this.paneFocused = true;
        int idx = fromStart ? 0 : this.focusTargets.size() - 1;
        applyFocusedTarget(this.focusTargets.get(idx));
        return true;
    }

    public boolean moveFocus(int delta) {
        if (this.focusTargets.isEmpty()) {
            clearFocus();
            return false;
        }
        int cur = findFocusedTargetIndex();
        int next;
        if (cur < 0) {
            next = delta >= 0 ? 0 : this.focusTargets.size() - 1;
        } else {
            next = cur + delta;
        }
        if (next < 0 || next >= this.focusTargets.size()) {
            clearFocus();
            return false;
        }
        this.paneFocused = true;
        applyFocusedTarget(this.focusTargets.get(next));
        return true;
    }

    public void clearFocus() {
        this.paneFocused = false;
        this.focusedTargetId = null;
        clearFocusedBox();
    }

    private void applyFocusedTarget(FocusTarget ft) {
        this.focusedTargetId = ft.id();
        if (ft.editBox() != null) {
            setFocusedBox(ft.editBox());
        } else {
            clearFocusedBox();
        }
        ensureTargetVisible(ft);
        notifyNarrationChanged();
    }

    private void ensureTargetVisible(FocusTarget ft) {
        if (!ft.inBody()) return;
        int viewportH = Math.max(1, this.bodyBottom - this.bodyTop);
        int topInContent = ft.bodyContentY();
        int botInContent = topInContent + ft.h();
        if (topInContent < this.scrollOffset + 4) {
            this.scrollOffset = Math.max(0, topInContent - 8);
        } else if (botInContent > this.scrollOffset + viewportH - 4) {
            this.scrollOffset = Math.max(0, botInContent - viewportH + 8);
        }
        clampScroll();
    }

    private FocusTarget findFocusedTarget() {
        if (this.focusedTargetId == null) return null;
        for (FocusTarget ft : this.focusTargets) {
            if (this.focusedTargetId.equals(ft.id())) return ft;
        }
        return null;
    }

    private int findFocusedTargetIndex() {
        if (this.focusedTargetId == null) return -1;
        for (int i = 0; i < this.focusTargets.size(); i++) {
            if (this.focusedTargetId.equals(this.focusTargets.get(i).id())) return i;
        }
        return -1;
    }

    private void syncFocusedTargetByPoint(double mx, double my) {
        for (int i = this.focusTargets.size() - 1; i >= 0; i--) {
            FocusTarget ft = this.focusTargets.get(i);
            if (DesignerTheme.hitTest(mx, my, ft.x(), ft.y(), ft.w(), ft.h())) {
                this.focusedTargetId = ft.id();
                this.paneFocused = true;
                notifyNarrationChanged();
                return;
            }
        }
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        double mx = event.x();
        double my = event.y();
        if (mx < this.x || mx >= this.x + this.width || my < this.y || my >= this.y + this.height) {
            clearFocus();
            return false;
        }

        this.paneFocused = true;

        // Breadcrumb & header action clicks
        for (ClickRect cr : this.headerClickRects) {
            if (DesignerTheme.hitTest(mx, my, cr.x(), cr.y(), cr.w(), cr.h())) {
                DesignerTheme.playClickSound();
                clearFocusedBox();
                syncFocusedTargetByPoint(mx, my);
                cr.onClick().run();
                return true;
            }
        }

        if (my < this.bodyTop || my >= this.bodyBottom) {
            return true;
        }

        // Sliders
        for (SliderBinding sb : this.bodySliders) {
            if (DesignerTheme.hitTest(mx, my, sb.x(), sb.y(), sb.w(), sb.h())) {
                DesignerTheme.playClickSound();
                clearFocusedBox();
                syncFocusedTargetByPoint(mx, my);
                this.activeSliderId = sb.id();
                this.activeSlider = sb;
                applySliderPosition(sb, mx);
                return true;
            }
        }

        // Inline EditBoxes
        for (BoundEditBox b : this.orderedEditBoxes) {
            if (!b.visibleThisFrame) continue;
            if (DesignerTheme.hitTest(mx, my, b.lastScreenX, b.lastScreenY, b.lastW, ROW_H)) {
                setFocusedBox(b.box);
                syncFocusedTargetByPoint(mx, my);
                b.box.mouseClicked(event, isDoubleClick);
                return true;
            }
        }

        clearFocusedBox();

        // Body click rects (reverse order for topmost match)
        for (int i = this.bodyClickRects.size() - 1; i >= 0; i--) {
            ClickRect cr = this.bodyClickRects.get(i);
            if (DesignerTheme.hitTest(mx, my, cr.x(), cr.y(), cr.w(), cr.h())) {
                DesignerTheme.playClickSound();
                syncFocusedTargetByPoint(mx, my);
                cr.onClick().run();
                return true;
            }
        }
        return true;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.activeSlider != null) {
            applySliderPosition(this.activeSlider, event.x());
            return true;
        }
        if (this.focusedBox != null) {
            return this.focusedBox.mouseDragged(event, dragX, dragY);
        }
        return false;
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.activeSlider != null) {
            this.activeSlider = null;
            this.activeSliderId = null;
            return true;
        }
        if (this.focusedBox != null) {
            return this.focusedBox.mouseReleased(event);
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (mouseX < this.x || mouseX >= this.x + this.width || mouseY < this.bodyTop || mouseY >= this.bodyBottom) {
            return false;
        }
        int viewportH = Math.max(1, this.bodyBottom - this.bodyTop);
        int maxScroll = Math.max(0, this.lastContentHeight - viewportH);
        if (maxScroll <= 0) return false;
        this.scrollOffset = Math.clamp(this.scrollOffset - (int) Math.signum(scrollY) * 20, 0, maxScroll);
        return true;
    }

    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_TAB) {
            return moveFocus(event.hasShiftDown() ? -1 : 1);
        }

        if (this.focusedBox != null && this.focusedBox.isFocused()) {
            return this.focusedBox.keyPressed(event);
        }

        if (!this.paneFocused) {
            return false;
        }

        FocusTarget ft = findFocusedTarget();
        if (ft == null) {
            return false;
        }

        if (ft.role() == FocusRole.SLIDER && ft.slider() != null) {
            SliderBinding sb = ft.slider();
            int cur = sb.currentValue() != null ? sb.currentValue().getAsInt() : sb.min();
            int range = Math.max(1, sb.max() - sb.min());
            int step = event.hasShiftDown() ? Math.max(1, range / 10) : 1;
            int next = cur;
            boolean handled = false;
            if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_DOWN) {
                next = Math.clamp(cur - step, sb.hardMin(), sb.hardMax());
                handled = true;
            } else if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_UP) {
                next = Math.clamp(cur + step, sb.hardMin(), sb.hardMax());
                handled = true;
            } else if (key == InputConstants.KEY_HOME) {
                next = sb.min();
                handled = true;
            } else if (key == InputConstants.KEY_END) {
                next = sb.max();
                handled = true;
            }
            if (handled) {
                if (next != cur && sb.onChanged() != null) {
                    sb.onChanged().accept(next);
                    DesignerTheme.playClickSound();
                }
                notifyNarrationChanged();
                return true;
            }
        }

        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
            if (ft.onActivate() != null) {
                DesignerTheme.playClickSound();
                recordAnchor(ft.x(), ft.y(), ft.h());
                ft.onActivate().run();
                notifyNarrationChanged();
                return true;
            }
        }

        if (key == InputConstants.KEY_PAGEUP || key == InputConstants.KEY_PAGEDOWN) {
            int viewportH = Math.max(1, this.bodyBottom - this.bodyTop);
            int maxScroll = Math.max(0, this.lastContentHeight - viewportH);
            if (maxScroll > 0) {
                int delta = (key == InputConstants.KEY_PAGEDOWN ? 1 : -1) * Math.max(40, viewportH - 24);
                this.scrollOffset = Math.clamp(this.scrollOffset + delta, 0, maxScroll);
                return true;
            }
        }

        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        if (this.focusedBox != null && this.focusedBox.isFocused()) {
            return this.focusedBox.charTyped(event);
        }
        return false;
    }

    public void updateNarration(NarrationElementOutput output) {
        String paneTitle = !this.docTitle.getString().isEmpty()
                ? this.docTitle.getString()
                : (!this.breadcrumbs.isEmpty() ? this.breadcrumbs.get(this.breadcrumbs.size() - 1).label() : "Inspector");

        int idx = findFocusedTargetIndex();
        FocusTarget ft = idx >= 0 ? this.focusTargets.get(idx) : null;
        if (ft == null) {
            output.add(NarratedElementType.TITLE, Component.literal(paneTitle + " inspector"));
            if (!this.docBody.getString().isEmpty()) {
                output.add(NarratedElementType.HINT, this.docBody);
            }
            return;
        }

        if (ft.editBox() != null) {
            ft.editBox().updateNarration(output);
        } else {
            StringBuilder title = new StringBuilder();
            title.append(ft.label());
            if (!ft.value().isEmpty()) {
                title.append(": ").append(ft.value());
            }
            title.append(", ").append(ft.role().spoken);
            if (ft.error() != null && !ft.error().isEmpty()) {
                title.append(". Error: ").append(ft.error());
            }
            output.add(NarratedElementType.TITLE, Component.literal(title.toString()));
        }

        output.add(NarratedElementType.POSITION, Component.literal(
                (idx + 1) + " of " + this.focusTargets.size() + " in " + paneTitle));

        if (ft.hint() != null && !ft.hint().isEmpty()) {
            output.add(NarratedElementType.HINT, Component.literal(ft.hint()));
        }

        String usage = switch (ft.role()) {
            case SLIDER -> "Use Left and Right arrows to adjust, Shift for larger steps, Home or End for bounds";
            case TEXT_FIELD -> "Type to edit, Tab to move to next field";
            case TOGGLE -> "Press Space or Enter to toggle";
            case DROPDOWN -> "Press Space or Enter to open options";
            case BREADCRUMB -> "Press Enter to navigate up";
            case CARD -> "Press Enter to inspect item";
            case BUTTON -> "Press Space or Enter to activate";
        };
        output.add(NarratedElementType.USAGE, Component.literal(usage));
    }

    // -------------------------------------------------------------------------
    // Internal Helpers
    // -------------------------------------------------------------------------

    private void addHeaderFocusTarget(String id, FocusRole role, String label, String value, String hint,
                                      int rx, int ry, int rw, int rh, Runnable onActivate) {
        this.focusTargets.add(new FocusTarget(
                id, role, label != null ? label : id, value != null ? value : "",
                hint != null ? hint : "", null, false, rx, ry, rw, rh, 0, null, null, onActivate));
    }

    private void addBodyFocusTarget(String id, FocusRole role, String label, String value, String hint, String error,
                                    int rx, int ry, int rw, int rh, EditBox editBox, SliderBinding slider, Runnable onActivate) {
        int contentY = ry - this.currentEntryContentBaseY;
        this.focusTargets.add(new FocusTarget(
                id, role, label != null ? label : id, value != null ? value : "",
                hint != null ? hint : "", error, true, rx, ry, rw, rh, contentY, editBox, slider, onActivate));
    }

    private void applySliderPosition(SliderBinding sb, double mouseX) {
        double ratio = Math.clamp((mouseX - sb.x()) / Math.max(1.0, sb.w()), 0.0, 1.0);
        int val = sb.min() + (int) Math.round(ratio * (sb.max() - sb.min()));
        if (sb.onChanged() != null) {
            sb.onChanged().accept(val);
        }
    }

    private void setFocusedBox(EditBox target) {
        if (this.focusedBox != null && this.focusedBox != target) {
            this.focusedBox.setFocused(false);
        }
        this.focusedBox = target;
        if (target != null) {
            target.setFocused(true);
        }
    }

    public void clearFocusedBox() {
        if (this.focusedBox != null) {
            this.focusedBox.setFocused(false);
            this.focusedBox = null;
        }
    }

    private BoundEditBox createBoundEditBox(String id, String label, String initialValue, String hint, int maxLen, Consumer<String> onChanged) {
        String safeLabel = label != null && !label.isEmpty() ? label : id;
        EditBox box = new EditBox(this.font, 0, 0, 120, ROW_H, Component.literal(safeLabel));
        box.setMaxLength(Math.max(16, maxLen));
        box.setValue(initialValue != null ? initialValue : "");
        if (hint != null && !hint.isEmpty()) {
            box.setHint(Component.literal(hint).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
        if (onChanged != null) {
            box.setResponder(onChanged);
        }
        BoundEditBox bound = new BoundEditBox(id, safeLabel, box);
        this.editBoxes.put(id, bound);
        this.orderedEditBoxes.add(bound);
        return bound;
    }

    private void renderBoundBox(BoundEditBox bound, GuiGraphicsExtractor gui, int bx, int by, int bw, int mx, int my, float pt) {
        bound.lastScreenX = bx;
        bound.lastScreenY = by;
        bound.lastW = bw;
        bound.visibleThisFrame = true;
        bound.box.setPosition(bx, by);
        bound.box.setWidth(bw);
        if (mx < 0) {
            gui.extractWithoutMouse(() -> bound.box.extractRenderState(gui));
        } else {
            bound.box.extractRenderState(gui);
        }
    }

    private int computeLabelWidth(int cw) {
        return Math.clamp((int) (cw * 0.36F), 76, 150);
    }

    private void drawRowLabel(GuiGraphicsExtractor gui, Font f, int rx, int ry, int labelW,
                              Component label, Component tooltip, String error) {
        String text = label != null ? label.getString() : "";
        int color = (error != null && !error.isEmpty()) ? DesignerTheme.BADGE_ERROR : DesignerTheme.LABEL_PRIMARY;
        gui.text(f, DesignerTheme.trimToWidth(f, text, labelW), rx, ry + 6, color, true);

        List<Component> tips = new ArrayList<>();
        if (tooltip != null && !tooltip.getString().isEmpty()) {
            tips.add(tooltip);
        }
        if (error != null && !error.isEmpty()) {
            tips.add(Component.literal(error).withStyle(ChatFormatting.RED));
        }
        if (!tips.isEmpty()) {
            addTooltip(rx, ry, labelW, ROW_H, tips);
        }
    }

    private boolean isInsideBody(int mx, int my) {
        return mx >= this.x && mx < this.x + this.width && my >= this.bodyTop && my < this.bodyBottom;
    }

    private void addBodyClick(int rx, int ry, int rw, int rh, Runnable action) {
        if (action == null) return;
        int top = Math.max(ry, this.bodyTop);
        int bottom = Math.min(ry + rh, this.bodyBottom);
        if (bottom > top) {
            this.bodyClickRects.add(new ClickRect(rx, top, rw, bottom - top, action));
        }
    }

    private void addTooltip(int rx, int ry, int rw, int rh, List<Component> lines) {
        if (lines == null || lines.isEmpty()) return;
        int top = Math.max(ry, this.bodyTop);
        int bottom = Math.min(ry + rh, this.bodyBottom);
        if (bottom > top) {
            this.tooltipZones.add(new TooltipZone(rx, top, rw, bottom - top, lines));
        }
    }

    private void recordAnchor(int ax, int ay, int ah) {
        this.lastAnchorX = ax;
        this.lastAnchorY = ay;
        this.lastAnchorH = ah;
    }

    private void clampScroll() {
        int viewportH = Math.max(1, this.bodyBottom - this.bodyTop);
        int maxScroll = Math.max(0, this.lastContentHeight - viewportH);
        this.scrollOffset = Math.clamp(this.scrollOffset, 0, maxScroll);
    }

    // -------------------------------------------------------------------------
    // FloatProvider Sub-Inspector
    // -------------------------------------------------------------------------

    private static String summarizeFloatProvider(JsonElement el) {
        if (el == null || el.isJsonNull()) return "Constant: 0";
        if (el.isJsonPrimitive()) return "Constant: " + LevelBasedValueInspector.fmt(el.getAsDouble());
        if (!(el instanceof JsonObject obj)) return "Custom FloatProvider";
        String type = getJsonString(obj, "type", "minecraft:constant");
        return switch (type) {
            case "minecraft:constant", "constant" -> "Constant: " + LevelBasedValueInspector.fmt(getJsonDouble(obj, "value", 0.0));
            case "minecraft:uniform", "uniform" ->
                    "Uniform [" + LevelBasedValueInspector.fmt(getJsonDouble(obj, "min_inclusive", 0.0)) + " .. "
                            + LevelBasedValueInspector.fmt(getJsonDouble(obj, "max_exclusive", 1.0)) + ")";
            case "minecraft:clamped_normal", "clamped_normal" ->
                    "Normal μ=" + LevelBasedValueInspector.fmt(getJsonDouble(obj, "mean", 0.0))
                            + " σ=" + LevelBasedValueInspector.fmt(getJsonDouble(obj, "deviation", 1.0));
            case "minecraft:trapezoid", "trapezoid" ->
                    "Trapezoid [" + LevelBasedValueInspector.fmt(getJsonDouble(obj, "min", 0.0)) + " .. "
                            + LevelBasedValueInspector.fmt(getJsonDouble(obj, "max", 1.0)) + "]";
            default -> "FloatProvider: " + type;
        };
    }

    private void buildFloatProviderInspector(InspectorFormBuilder sub, Supplier<JsonElement> getter,
                                             Consumer<JsonElement> setter, String label) {
        JsonElement raw = getter.get();
        String type = raw instanceof JsonObject o ? getJsonString(o, "type", "constant") : "constant";
        if (type.equals("minecraft:constant")) type = "constant";

        sub.section("Float Provider Distribution");
        sub.enumDropdown("fp_type", Component.literal("Distribution"),
                Component.literal("Choose how random float values are sampled."),
                type,
                List.of("constant", "minecraft:uniform", "minecraft:clamped_normal", "minecraft:trapezoid"),
                picked -> {
                    if ("constant".equals(picked)) {
                        setter.accept(new JsonPrimitive(1.0F));
                    } else {
                        JsonObject obj = new JsonObject();
                        obj.addProperty("type", picked);
                        switch (picked) {
                            case "minecraft:uniform" -> {
                                obj.addProperty("min_inclusive", 0.0F);
                                obj.addProperty("max_exclusive", 1.0F);
                            }
                            case "minecraft:clamped_normal" -> {
                                obj.addProperty("mean", 0.5F);
                                obj.addProperty("deviation", 0.2F);
                                obj.addProperty("min", 0.0F);
                                obj.addProperty("max", 1.0F);
                            }
                            case "minecraft:trapezoid" -> {
                                obj.addProperty("min", 0.0F);
                                obj.addProperty("max", 1.0F);
                                obj.addProperty("plateau", 0.2F);
                            }
                        }
                        setter.accept(obj);
                    }
                    this.ctx.commit("Change " + label + " Distribution");
                });

        if ("constant".equals(type)) {
            double val = raw.isJsonPrimitive() ? raw.getAsDouble()
                    : (raw instanceof JsonObject o ? getJsonDouble(o, "value", 1.0) : 1.0);
            sub.numberField("fp_const", Component.literal("Value"), Component.literal("Fixed float value."),
                    val, -1_000_000.0, 1_000_000.0, nv -> {
                        setter.accept(new JsonPrimitive(nv));
                        this.ctx.commitLive("fp_const", "Edit " + label, false);
                    });
        } else if (raw instanceof JsonObject obj) {
            switch (type) {
                case "minecraft:uniform" -> {
                    sub.numberField(obj, "min_inclusive", Component.literal("Min (Inclusive)"),
                            Component.literal("Minimum sampled float."), -1_000_000.0, 1_000_000.0, 0.0);
                    sub.numberField(obj, "max_exclusive", Component.literal("Max (Exclusive)"),
                            Component.literal("Upper bound (must be > min)."), -1_000_000.0, 1_000_000.0, 1.0);
                }
                case "minecraft:clamped_normal" -> {
                    sub.numberField(obj, "mean", Component.literal("Mean (μ)"), Component.literal("Distribution center."), -1_000_000.0, 1_000_000.0, 0.5);
                    sub.numberField(obj, "deviation", Component.literal("Deviation (σ)"), Component.literal("Standard deviation."), 0.0, 1_000_000.0, 0.2);
                    sub.numberField(obj, "min", Component.literal("Min Clamp"), Component.literal("Lower clamp."), -1_000_000.0, 1_000_000.0, 0.0);
                    sub.numberField(obj, "max", Component.literal("Max Clamp"), Component.literal("Upper clamp."), -1_000_000.0, 1_000_000.0, 1.0);
                }
                case "minecraft:trapezoid" -> {
                    sub.numberField(obj, "min", Component.literal("Min"), Component.literal("Lower bound."), -1_000_000.0, 1_000_000.0, 0.0);
                    sub.numberField(obj, "max", Component.literal("Max"), Component.literal("Upper bound."), -1_000_000.0, 1_000_000.0, 1.0);
                    sub.numberField(obj, "plateau", Component.literal("Plateau Width"), Component.literal("Flat peak width."), 0.0, 1_000_000.0, 0.2);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Registry Suggestion Routing
    // -------------------------------------------------------------------------

    private static List<DesignerSuggestion> buildRegistrySuggestions(ResourceKey<? extends Registry<?>> key, boolean allowTags, RegistryAccess ra) {
        if (key == null) return List.of();
        if (key.equals(Registries.ITEM)) return DesignerWidgets.buildItemAndTagSuggestions();
        if (key.equals(Registries.ATTRIBUTE)) return DesignerWidgets.buildAttributeSuggestions();
        if (key.equals(Registries.SOUND_EVENT)) return DesignerWidgets.buildSoundSuggestions();
        if (key.equals(Registries.PARTICLE_TYPE)) return DesignerWidgets.buildParticleSuggestions();
        if (key.equals(Registries.MOB_EFFECT)) return DesignerWidgets.buildMobEffectSuggestions();
        if (key.equals(Registries.ENTITY_TYPE)) return DesignerWidgets.buildEntityTypeSuggestions();
        if (key.equals(Registries.BLOCK)) return DesignerWidgets.buildBlockSuggestions();
        if (key.equals(Registries.FLUID)) return DesignerWidgets.buildFluidSuggestions();
        if (key.equals(Registries.DAMAGE_TYPE)) return DesignerWidgets.buildDamageTypeSuggestions(ra);
        if (key.equals(Registries.ENCHANTMENT)) return DesignerWidgets.buildExclusiveSetSuggestions(ra);

        // Generic fallback for any dynamic or built-in registry
        if (ra != null) {
            Optional<? extends Registry<?>> dyn = ra.lookup(key);
            if (dyn.isPresent()) {
                List<DesignerSuggestion> out = new ArrayList<>();
                if (allowTags) {
                    dyn.get().getTags().forEach(named -> {
                        String tag = "#" + named.key().location();
                        out.add(DesignerSuggestion.entry(tag, tag, "Tag", "Tags", null, DesignerTheme.SECTION_HEADER_TEXT));
                    });
                }
                List<Identifier> ids = new ArrayList<>(dyn.get().keySet());
                ids.sort(java.util.Comparator.comparing(Identifier::toString));
                for (Identifier id : ids) {
                    out.add(DesignerSuggestion.entry(id.toString(), id.toString(), key.identifier().getPath(), "Entries", null, DesignerTheme.LABEL_PRIMARY));
                }
                return out;
            }
        }
        return List.of();
    }

    // -------------------------------------------------------------------------
    // JSON Safe Read Helpers
    // -------------------------------------------------------------------------

    private static String getJsonString(JsonObject obj, String key, String def) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : def;
    }

    private static boolean getJsonBool(JsonObject obj, String key, boolean def) {
        return obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : def;
    }

    private static int getJsonInt(JsonObject obj, String key, int def) {
        if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()) {
            try { return obj.get(key).getAsInt(); } catch (Exception ignored) { return def; }
        }
        return def;
    }

    private static double getJsonDouble(JsonObject obj, String key, double def) {
        if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive()) {
            try { return obj.get(key).getAsDouble(); } catch (Exception ignored) { return def; }
        }
        return def;
    }
}
