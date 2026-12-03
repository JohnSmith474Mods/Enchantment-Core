package johnsmith.enchantmentcore.client.gui.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import johnsmith.enchantmentcore.client.gui.designer.DesignerShortcuts;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Self-contained multiline text editor widget tailored for Enchantment Core dynamic descriptions.
 * <p>
 * Provides syntax highlighting for {@code <val:...>}, {@code <array:...>}, value modifiers, and style
 * modifiers, full selection/clipboard support, exact caret screen coordinates for anchoring autocomplete
 * popups, and {@code <}-triggered mention detection.
 */
public class DescriptionTextArea extends AbstractWidget {
    private static final int PADDING = 6;
    private static final int SCROLLBAR_WIDTH = 4;
    private static final int LINE_HEIGHT = 11;

    private static final int BG_COLOR = 0xE0101016;
    private static final int BORDER_UNFOCUSED = 0xFF555566;
    private static final int BORDER_FOCUSED = 0xFF99CCFF;
    private static final int SELECTION_COLOR = 0x803366AA;
    private static final int TEXT_COLOR = 0xFFEAEAEA;
    private static final int HINT_COLOR = 0xFF777788;
    private static final int POINTER_VALID_COLOR = 0xFF55FFFF;
    private static final int POINTER_INVALID_COLOR = 0xFFFF5555;
    private static final int VALUE_MOD_COLOR = 0xFF55FF55;
    private static final int STYLE_MOD_COLOR = 0xFFFF77FF;
    private static final int UNKNOWN_TAG_COLOR = 0xFFFFAA00;

    /**
     * Represents an active {@code <...} mention token immediately preceding the caret.
     *
     * @param triggerIndex Index of the opening {@code '<'} character in the raw string.
     * @param cursorIndex  Current caret index in the raw string.
     * @param query        Substring between {@code '<'} and the caret.
     */
    public record MentionContext(int triggerIndex, int cursorIndex, String query) {}

    private record VisualLine(int start, int end, String text) {}

    private final Font font;
    private Component placeholder = Component.empty();
    private String text = "";
    private int cursor = 0;
    private int selectionAnchor = 0;
    private double scrollOffset = 0.0;
    private boolean dragging = false;
    private int lastBlinkTick = 0;

    private final List<VisualLine> visualLines = new ArrayList<>();
    private boolean layoutDirty = true;
    private int caretScreenX;
    private int caretScreenY;

    private Consumer<String> onChanged = s -> {};
    private Predicate<String> validPointerPredicate = key -> false;
    private Set<String> knownValueModifiers = Set.of();
    private Set<String> knownStyleModifiers = Set.of();

    public DescriptionTextArea(Font font, int x, int y, int width, int height, Component narration) {
        super(x, y, width, height, narration);
        this.font = font;
        this.caretScreenX = x + PADDING;
        this.caretScreenY = y + PADDING;
    }

    public void setPlaceholder(Component placeholder) {
        this.placeholder = placeholder != null ? placeholder : Component.empty();
    }

    public void setOnChanged(Consumer<String> onChanged) {
        this.onChanged = onChanged != null ? onChanged : s -> {};
    }

    public void setSyntaxContext(
            Predicate<String> validPointerPredicate,
            Set<String> knownValueModifiers,
            Set<String> knownStyleModifiers
    ) {
        this.validPointerPredicate = validPointerPredicate != null ? validPointerPredicate : key -> false;
        this.knownValueModifiers = knownValueModifiers != null ? knownValueModifiers : Set.of();
        this.knownStyleModifiers = knownStyleModifiers != null ? knownStyleModifiers : Set.of();
    }

    public String getValue() {
        return this.text;
    }

    public void setValue(String newText) {
        String normalized = normalizeLineEndings(newText == null ? "" : newText);
        if (!this.text.equals(normalized)) {
            this.text = normalized;
            this.cursor = Math.min(this.cursor, this.text.length());
            this.selectionAnchor = this.cursor;
            this.layoutDirty = true;
            this.ensureCursorVisible();
            this.onChanged.accept(this.text);
        }
    }

    public void setValueSilently(String newText) {
        this.text = normalizeLineEndings(newText == null ? "" : newText);
        this.cursor = this.text.length();
        this.selectionAnchor = this.cursor;
        this.scrollOffset = 0.0;
        this.layoutDirty = true;
    }

    public int getCursorPosition() {
        return this.cursor;
    }

    public int getCaretScreenX() {
        this.rebuildLayoutIfNeeded();
        return this.caretScreenX;
    }

    public int getCaretScreenY() {
        this.rebuildLayoutIfNeeded();
        return this.caretScreenY;
    }

    /**
     * Returns the active {@code <query} mention context immediately preceding the caret, if any.
     */
    public Optional<MentionContext> getActiveMention() {
        if (this.cursor <= 0 || this.cursor > this.text.length()) {
            return Optional.empty();
        }
        for (int i = this.cursor - 1; i >= 0; i--) {
            char c = this.text.charAt(i);
            if (c == '<') {
                String query = this.text.substring(i + 1, this.cursor);
                return Optional.of(new MentionContext(i, this.cursor, query));
            }
            if (c == '>' || c == '\n' || Character.isWhitespace(c)) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Replaces {@code [replaceStart, replaceEnd)} with {@code snippet} and moves the caret back
     * by {@code cursorBackOffset} characters (e.g., inside closing {@code '>'}).
     */
    public void applyCompletion(int replaceStart, int replaceEnd, String snippet, int cursorBackOffset) {
        int start = Mth.clamp(replaceStart, 0, this.text.length());
        int end = Mth.clamp(replaceEnd, start, this.text.length());
        String before = this.text.substring(0, start);
        String after = this.text.substring(end);
        this.text = before + snippet + after;
        this.cursor = Mth.clamp(start + snippet.length() - Math.max(0, cursorBackOffset), 0, this.text.length());
        this.selectionAnchor = this.cursor;
        this.layoutDirty = true;
        this.ensureCursorVisible();
        this.onChanged.accept(this.text);
    }

    /**
     * Inserts a snippet at the current caret (replacing any active selection) and steps the caret back.
     */
    public void insertSnippet(String snippet, int cursorBackOffset) {
        int start = Math.min(this.cursor, this.selectionAnchor);
        int end = Math.max(this.cursor, this.selectionAnchor);
        this.applyCompletion(start, end, snippet, cursorBackOffset);
    }

    /**
     * If text is currently selected and {@code cursorBackOffset > 0}, wraps the selected text inside the snippet
     * at {@code snippet.length() - cursorBackOffset}; otherwise inserts the snippet normally.
     */
    public void wrapOrInsertSnippet(String snippet, int cursorBackOffset) {
        int start = Math.min(this.cursor, this.selectionAnchor);
        int end = Math.max(this.cursor, this.selectionAnchor);
        if (end > start && cursorBackOffset > 0 && cursorBackOffset <= snippet.length()) {
            String selected = this.text.substring(start, end);
            int split = snippet.length() - cursorBackOffset;
            String wrapped = snippet.substring(0, split) + selected + snippet.substring(split);
            this.applyCompletion(start, end, wrapped, 0);
        } else {
            this.applyCompletion(start, end, snippet, cursorBackOffset);
        }
    }

    /**
     * Selects the character range {@code [start, end)} and scrolls it into view (used when clicking a diagnostic).
     */
    public void selectRange(int start, int end) {
        int safeStart = Mth.clamp(start, 0, this.text.length());
        int safeEnd = Mth.clamp(Math.max(safeStart, end), safeStart, this.text.length());
        this.selectionAnchor = safeStart;
        this.cursor = safeEnd;
        this.ensureCursorVisible();
    }

    /**
     * Updates widget bounds and marks word-wrap layout dirty if width/height changed.
     */
    public void setEditorBounds(int x, int y, int width, int height) {
        boolean resized = this.getWidth() != width || this.getHeight() != height;
        this.setPosition(x, y);
        this.setWidth(width);
        this.setHeight(height);
        if (resized) {
            this.layoutDirty = true;
            this.ensureCursorVisible();
        } else {
            this.updateCaretCoords();
        }
    }

    public void tick() {
        this.lastBlinkTick++;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.rebuildLayoutIfNeeded();

        int x = this.getX();
        int y = this.getY();
        int w = this.getWidth();
        int h = this.getHeight();

        // Background & crisp 1px border
        guiGraphics.fill(x, y, x + w, y + h, BG_COLOR);
        int borderColor = this.isFocused() ? BORDER_FOCUSED : BORDER_UNFOCUSED;
        guiGraphics.fill(x, y, x + w, y + 1, borderColor);
        guiGraphics.fill(x, y + h - 1, x + w, y + h, borderColor);
        guiGraphics.fill(x, y, x + 1, y + h, borderColor);
        guiGraphics.fill(x + w - 1, y, x + w, y + h, borderColor);

        int contentLeft = x + PADDING;
        int contentTop = y + PADDING;
        int contentRight = x + w - PADDING - SCROLLBAR_WIDTH - 2;
        int contentBottom = y + h - PADDING;

        guiGraphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);

        if (this.text.isEmpty() && !this.isFocused() && !this.placeholder.getString().isEmpty()) {
            guiGraphics.text(this.font, this.placeholder, contentLeft, contentTop, HINT_COLOR, false);
        } else {
            int selStart = Math.min(this.cursor, this.selectionAnchor);
            int selEnd = Math.max(this.cursor, this.selectionAnchor);

            int[] charColors = this.computeSyntaxColors();

            for (int lineIdx = 0; lineIdx < this.visualLines.size(); lineIdx++) {
                VisualLine line = this.visualLines.get(lineIdx);
                int lineY = contentTop + lineIdx * LINE_HEIGHT - (int) this.scrollOffset;
                if (lineY + LINE_HEIGHT < y || lineY > y + h) {
                    continue;
                }

                // Selection highlight
                if (selStart != selEnd && selEnd > line.start && selStart < line.end) {
                    int localStart = Math.max(0, selStart - line.start);
                    int localEnd = Math.min(line.text.length(), selEnd - line.start);
                    int sx1 = contentLeft + this.font.width(line.text.substring(0, localStart));
                    int sx2 = contentLeft + this.font.width(line.text.substring(0, localEnd));
                    if (localEnd == line.text.length() && selEnd > line.end) {
                        sx2 += 4;
                    }
                    guiGraphics.fill(sx1, lineY - 1, sx2, lineY + LINE_HEIGHT - 1, SELECTION_COLOR);
                }

                // Syntax-colored runs
                this.renderColoredLine(guiGraphics, line, contentLeft, lineY, charColors);
            }

            // Caret
            if (this.isFocused() && (this.lastBlinkTick / 10) % 2 == 0) {
                int cx = this.caretScreenX;
                int cy = this.caretScreenY;
                if (cy + LINE_HEIGHT >= y && cy <= y + h) {
                    guiGraphics.fill(cx, cy - 1, cx + 1, cy + LINE_HEIGHT - 2, 0xFFFFFFFF);
                }
            }
        }

        guiGraphics.disableScissor();

        // Vertical scrollbar if content overflows
        int contentHeight = this.visualLines.size() * LINE_HEIGHT;
        int viewportHeight = Math.max(1, contentBottom - contentTop);
        if (contentHeight > viewportHeight) {
            int trackX = x + w - SCROLLBAR_WIDTH - 2;
            guiGraphics.fill(trackX, contentTop, trackX + SCROLLBAR_WIDTH, contentBottom, 0x40FFFFFF);
            int thumbHeight = Math.max(14, (int) ((double) viewportHeight * viewportHeight / contentHeight));
            double maxScroll = Math.max(1.0, contentHeight - viewportHeight);
            int thumbY = contentTop + (int) ((viewportHeight - thumbHeight) * (this.scrollOffset / maxScroll));
            guiGraphics.fill(trackX, thumbY, trackX + SCROLLBAR_WIDTH, thumbY + thumbHeight, 0xCCBBBBDD);
        }
    }

    private void renderColoredLine(GuiGraphicsExtractor guiGraphics, VisualLine line, int startX, int y, int[] charColors) {
        if (line.text.isEmpty()) return;
        int drawX = startX;
        int runStart = 0;
        int runColor = charColors[line.start];
        for (int i = 1; i <= line.text.length(); i++) {
            int nextColor = (i < line.text.length()) ? charColors[line.start + i] : -1;
            if (i == line.text.length() || nextColor != runColor) {
                String segment = line.text.substring(runStart, i);
                guiGraphics.text(this.font, segment, drawX, y, runColor, false);
                drawX += this.font.width(segment);
                runStart = i;
                runColor = nextColor;
            }
        }
    }

    private int[] computeSyntaxColors() {
        int len = this.text.length();
        int[] colors = new int[len];
        for (int i = 0; i < len; i++) {
            colors[i] = TEXT_COLOR;
        }

        for (int i = 0; i < len; i++) {
            if (this.text.charAt(i) != '<') continue;
            int colonIdx = this.text.indexOf(':', i + 1);
            int closeIdx = this.text.indexOf('>', i + 1);
            int nextOpen = this.text.indexOf('<', i + 1);

            if (colonIdx == -1 || (closeIdx != -1 && closeIdx < colonIdx) || (nextOpen != -1 && nextOpen < colonIdx)) {
                continue;
            }

            String header = this.text.substring(i + 1, colonIdx);
            if (header.equals("val") || header.equals("array")) {
                if (closeIdx != -1) {
                    String key = this.text.substring(colonIdx + 1, closeIdx);
                    int col = this.validPointerPredicate.test(key) ? POINTER_VALID_COLOR : POINTER_INVALID_COLOR;
                    fillRange(colors, i, closeIdx + 1, col);
                } else {
                    fillRange(colors, i, colonIdx + 1, POINTER_VALID_COLOR);
                }
            } else {
                int eqIdx = header.indexOf('=');
                String cmd = eqIdx != -1 ? header.substring(0, eqIdx) : header;
                int col;
                if (this.knownValueModifiers.contains(cmd)) {
                    col = VALUE_MOD_COLOR;
                } else if (this.knownStyleModifiers.contains(cmd)) {
                    col = STYLE_MOD_COLOR;
                } else if (!cmd.isBlank() && !cmd.contains(" ")) {
                    col = UNKNOWN_TAG_COLOR;
                } else {
                    continue;
                }
                fillRange(colors, i, colonIdx + 1, col);
                int matchingClose = findMatchingClose(this.text, i);
                if (matchingClose != -1) {
                    colors[matchingClose] = col;
                }
            }
        }
        return colors;
    }

    private static int findMatchingClose(String raw, int openPos) {
        int depth = 0;
        for (int i = openPos; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '<') depth++;
            else if (c == '>') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static void fillRange(int[] colors, int start, int end, int color) {
        int s = Math.max(0, start);
        int e = Math.min(colors.length, end);
        for (int i = s; i < e; i++) {
            colors[i] = color;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (!this.visible || !this.active) return false;
        if (this.isMouseOver(event.x(), event.y()) && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.setFocused(true);
            int idx = this.getIndexAtPoint(event.x(), event.y());
            this.cursor = idx;
            if (!event.hasShiftDown()) {
                this.selectionAnchor = idx;
            }
            this.dragging = true;
            this.lastBlinkTick = 0;
            this.updateCaretCoords();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.dragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.cursor = this.getIndexAtPoint(event.x(), event.y());
            this.ensureCursorVisible();
            this.updateCaretCoords();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.dragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.dragging = false;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!this.isMouseOver(mouseX, mouseY)) return false;
        this.rebuildLayoutIfNeeded();
        int viewportHeight = Math.max(1, this.getHeight() - PADDING * 2);
        int contentHeight = this.visualLines.size() * LINE_HEIGHT;
        double maxScroll = Math.max(0.0, contentHeight - viewportHeight);
        this.scrollOffset = Mth.clamp(this.scrollOffset - scrollY * LINE_HEIGHT * 2.0, 0.0, maxScroll);
        this.updateCaretCoords();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!this.isFocused()) return false;
        this.lastBlinkTick = 0;

        if (event.isSelectAll()) {
            this.selectionAnchor = 0;
            this.cursor = this.text.length();
            this.updateCaretCoords();
            return true;
        }
        if (event.isCopy()) {
            String selected = this.getSelectedText();
            if (!selected.isEmpty()) {
                Minecraft.getInstance().keyboardHandler.setClipboard(selected);
            }
            return true;
        }
        if (event.isCut()) {
            String selected = this.getSelectedText();
            if (!selected.isEmpty()) {
                Minecraft.getInstance().keyboardHandler.setClipboard(selected);
                this.deleteSelectionOrRange(this.cursor, this.selectionAnchor);
            }
            return true;
        }
        if (event.isPaste()) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null && !clip.isEmpty()) {
                this.insertText(normalizeLineEndings(clip));
            }
            return true;
        }

        boolean shift = event.hasShiftDown();
        boolean ctrl = event.hasControlDown();

        switch (event.key()) {
            case InputConstants.KEY_BACKSPACE -> {
                if (this.hasSelection()) {
                    this.deleteSelectionOrRange(this.cursor, this.selectionAnchor);
                } else if (this.cursor > 0) {
                    int target = ctrl ? this.findWordBoundaryLeft(this.cursor) : this.cursor - 1;
                    this.deleteSelectionOrRange(target, this.cursor);
                }
                return true;
            }
            case InputConstants.KEY_DELETE -> {
                if (this.hasSelection()) {
                    this.deleteSelectionOrRange(this.cursor, this.selectionAnchor);
                } else if (this.cursor < this.text.length()) {
                    int target = ctrl ? this.findWordBoundaryRight(this.cursor) : this.cursor + 1;
                    this.deleteSelectionOrRange(this.cursor, target);
                }
                return true;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                this.insertText("\n");
                return true;
            }
            case InputConstants.KEY_LEFT -> {
                int target = ctrl ? this.findWordBoundaryLeft(this.cursor) : Math.max(0, this.cursor - 1);
                this.moveCursor(target, shift);
                return true;
            }
            case InputConstants.KEY_RIGHT -> {
                int target = ctrl ? this.findWordBoundaryRight(this.cursor) : Math.min(this.text.length(), this.cursor + 1);
                this.moveCursor(target, shift);
                return true;
            }
            case InputConstants.KEY_UP -> {
                this.moveCursorVertically(-1, shift);
                return true;
            }
            case InputConstants.KEY_DOWN -> {
                this.moveCursorVertically(1, shift);
                return true;
            }
            case InputConstants.KEY_PAGEUP -> {
                int linesPerPage = Math.max(1, (this.getHeight() - PADDING * 2) / LINE_HEIGHT);
                this.moveCursorVertically(-linesPerPage, shift);
                return true;
            }
            case InputConstants.KEY_PAGEDOWN -> {
                int linesPerPage = Math.max(1, (this.getHeight() - PADDING * 2) / LINE_HEIGHT);
                this.moveCursorVertically(linesPerPage, shift);
                return true;
            }
            case InputConstants.KEY_HOME -> {
                this.rebuildLayoutIfNeeded();
                VisualLine line = this.visualLines.get(this.findVisualLineForCursor());
                this.moveCursor(ctrl ? 0 : line.start, shift);
                return true;
            }
            case InputConstants.KEY_END -> {
                this.rebuildLayoutIfNeeded();
                VisualLine line = this.visualLines.get(this.findVisualLineForCursor());
                this.moveCursor(ctrl ? this.text.length() : line.end, shift);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!this.isFocused()) return false;
        int cp = event.codepoint();
        if (cp >= 32 && cp != 127 && cp != 167) {
            this.insertText(event.codepointAsString());
            this.lastBlinkTick = 0;
            return true;
        }
        return false;
    }

    private void insertText(String insertion) {
        int start = Math.min(this.cursor, this.selectionAnchor);
        int end = Math.max(this.cursor, this.selectionAnchor);
        this.text = this.text.substring(0, start) + insertion + this.text.substring(end);
        this.cursor = start + insertion.length();
        this.selectionAnchor = this.cursor;
        this.layoutDirty = true;
        this.ensureCursorVisible();
        this.onChanged.accept(this.text);
    }

    private void deleteSelectionOrRange(int a, int b) {
        int start = Mth.clamp(Math.min(a, b), 0, this.text.length());
        int end = Mth.clamp(Math.max(a, b), start, this.text.length());
        if (start == end) return;
        this.text = this.text.substring(0, start) + this.text.substring(end);
        this.cursor = start;
        this.selectionAnchor = start;
        this.layoutDirty = true;
        this.ensureCursorVisible();
        this.onChanged.accept(this.text);
    }

    private boolean hasSelection() {
        return this.cursor != this.selectionAnchor;
    }

    private String getSelectedText() {
        if (!this.hasSelection()) return "";
        return this.text.substring(Math.min(this.cursor, this.selectionAnchor), Math.max(this.cursor, this.selectionAnchor));
    }

    private void moveCursor(int target, boolean keepSelection) {
        this.cursor = Mth.clamp(target, 0, this.text.length());
        if (!keepSelection) {
            this.selectionAnchor = this.cursor;
        }
        this.ensureCursorVisible();
        this.updateCaretCoords();
    }

    private void moveCursorVertically(int deltaLines, boolean keepSelection) {
        this.rebuildLayoutIfNeeded();
        int lineIdx = this.findVisualLineForCursor();
        int targetLineIdx = Mth.clamp(lineIdx + deltaLines, 0, this.visualLines.size() - 1);
        VisualLine current = this.visualLines.get(lineIdx);
        int pixelOffset = this.font.width(current.text.substring(0, Mth.clamp(this.cursor - current.start, 0, current.text.length())));

        VisualLine target = this.visualLines.get(targetLineIdx);
        String prefix = this.font.plainSubstrByWidth(target.text, pixelOffset);
        int targetIdx = target.start + prefix.length();
        this.moveCursor(targetIdx, keepSelection);
    }

    private int findWordBoundaryLeft(int pos) {
        int i = Math.max(0, pos - 1);
        while (i > 0 && Character.isWhitespace(this.text.charAt(i))) i--;
        while (i > 0 && !Character.isWhitespace(this.text.charAt(i - 1))) i--;
        return i;
    }

    private int findWordBoundaryRight(int pos) {
        int len = this.text.length();
        int i = pos;
        while (i < len && !Character.isWhitespace(this.text.charAt(i))) i++;
        while (i < len && Character.isWhitespace(this.text.charAt(i))) i++;
        return i;
    }

    private int getIndexAtPoint(double mouseX, double mouseY) {
        this.rebuildLayoutIfNeeded();
        int contentLeft = this.getX() + PADDING;
        int contentTop = this.getY() + PADDING;
        int relY = (int) (mouseY - contentTop + this.scrollOffset);
        int lineIdx = Mth.clamp(relY / LINE_HEIGHT, 0, Math.max(0, this.visualLines.size() - 1));
        VisualLine line = this.visualLines.get(lineIdx);

        int relX = Math.max(0, (int) (mouseX - contentLeft));
        String prefix = this.font.plainSubstrByWidth(line.text, relX);
        // Snap to closer character edge
        if (prefix.length() < line.text.length()) {
            int wBefore = this.font.width(prefix);
            int wAfter = this.font.width(line.text.substring(0, prefix.length() + 1));
            if (relX - wBefore > wAfter - relX) {
                return line.start + prefix.length() + 1;
            }
        }
        return line.start + prefix.length();
    }

    private void rebuildLayoutIfNeeded() {
        if (!this.layoutDirty) return;
        this.visualLines.clear();

        int maxLineWidth = Math.max(24, this.getWidth() - PADDING * 2 - SCROLLBAR_WIDTH - 4);
        int len = this.text.length();
        int paraStart = 0;

        while (paraStart <= len) {
            int nlIdx = this.text.indexOf('\n', paraStart);
            int paraEnd = nlIdx == -1 ? len : nlIdx;
            if (paraStart == paraEnd) {
                this.visualLines.add(new VisualLine(paraStart, paraEnd, ""));
            } else {
                int pos = paraStart;
                while (pos < paraEnd) {
                    String remaining = this.text.substring(pos, paraEnd);
                    String fitted = this.font.plainSubstrByWidth(remaining, maxLineWidth);
                    if (fitted.isEmpty()) {
                        fitted = remaining.substring(0, 1);
                    }
                    int nextPos = pos + fitted.length();
                    if (nextPos < paraEnd && !Character.isWhitespace(this.text.charAt(nextPos))) {
                        int lastSpace = fitted.lastIndexOf(' ');
                        if (lastSpace > 0) {
                            fitted = fitted.substring(0, lastSpace + 1);
                            nextPos = pos + fitted.length();
                        }
                    }
                    this.visualLines.add(new VisualLine(pos, nextPos, fitted));
                    pos = nextPos;
                }
            }
            if (nlIdx == -1) break;
            paraStart = nlIdx + 1;
        }

        if (this.visualLines.isEmpty()) {
            this.visualLines.add(new VisualLine(0, 0, ""));
        }

        this.layoutDirty = false;
        this.updateCaretCoords();
    }

    private int findVisualLineForCursor() {
        for (int i = 0; i < this.visualLines.size(); i++) {
            VisualLine line = this.visualLines.get(i);
            boolean isLast = i == this.visualLines.size() - 1;
            if (this.cursor >= line.start && (this.cursor < line.end || (this.cursor == line.end && (isLast || this.visualLines.get(i + 1).start > line.end)))) {
                return i;
            }
        }
        return Math.max(0, this.visualLines.size() - 1);
    }

    private void ensureCursorVisible() {
        this.rebuildLayoutIfNeeded();
        int lineIdx = this.findVisualLineForCursor();
        int lineTop = lineIdx * LINE_HEIGHT;
        int lineBottom = lineTop + LINE_HEIGHT;
        int viewportHeight = Math.max(LINE_HEIGHT, this.getHeight() - PADDING * 2);

        if (lineTop < this.scrollOffset) {
            this.scrollOffset = lineTop;
        } else if (lineBottom > this.scrollOffset + viewportHeight) {
            this.scrollOffset = lineBottom - viewportHeight;
        }

        int contentHeight = this.visualLines.size() * LINE_HEIGHT;
        double maxScroll = Math.max(0.0, contentHeight - viewportHeight);
        this.scrollOffset = Mth.clamp(this.scrollOffset, 0.0, maxScroll);
        this.updateCaretCoords();
    }

    private void updateCaretCoords() {
        if (this.visualLines.isEmpty()) return;
        int lineIdx = this.findVisualLineForCursor();
        VisualLine line = this.visualLines.get(lineIdx);
        int localCursor = Mth.clamp(this.cursor - line.start, 0, line.text.length());
        this.caretScreenX = this.getX() + PADDING + this.font.width(line.text.substring(0, localCursor));
        this.caretScreenY = this.getY() + PADDING + lineIdx * LINE_HEIGHT - (int) this.scrollOffset;
    }

    private static String normalizeLineEndings(String input) {
        return input.replace("\r\n", "\n").replace("\r", "\n");
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.rebuildLayoutIfNeeded();
        String title = this.getMessage().getString();
        if (title.isEmpty()) title = "Description Template";
        String contentSummary = this.text.isEmpty()
                ? "empty"
                : (this.text.length() > 100 ? this.text.substring(0, 100) + "..." : this.text);
        output.add(NarratedElementType.TITLE, Component.literal(title + ", multiline text editor, " + contentSummary));
        int lineIdx = this.visualLines.isEmpty() ? 0 : this.findVisualLineForCursor();
        int totalLines = Math.max(1, this.visualLines.size());
        int col = 1;
        if (!this.visualLines.isEmpty()) {
            VisualLine vl = this.visualLines.get(lineIdx);
            col = Math.max(1, (this.cursor - vl.start) + 1);
        }
        output.add(NarratedElementType.POSITION, Component.literal("Line " + (lineIdx + 1) + " of " + totalLines + ", column " + col));
        String acKey = DesignerShortcuts.label(Config.KEY_TRIGGER_AUTOCOMPLETE);
        String hint = acKey.isEmpty()
                ? "Type '<' for pointer and modifier suggestions"
                : "Type '<' or press " + acKey + " for pointer and modifier suggestions";
        output.add(NarratedElementType.USAGE, Component.literal(hint));
    }
}
