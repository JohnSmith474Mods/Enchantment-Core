package johnsmith.enchantmentcore.client.gui.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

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
 * Lightweight self-contained scrollable multiline text editor / code viewer widget
 * using pure Minecraft 26.1 {@link GuiGraphicsExtractor} APIs.
 * Supports read-only code viewing (JSON / Java) as well as live JSON editing with
 * keyboard navigation, selection, copy/paste/cut/select-all, and vertical scrolling.
 */
public class CodeTextArea extends AbstractWidget {
    private static final int PADDING = 5;
    private static final int LINE_HEIGHT = 11;
    private static final int SCROLLBAR_WIDTH = 5;

    private static final int BG_COLOR = 0xE610131C;
    private static final int BORDER_FOCUSED = 0xFF7FA8FF;
    private static final int BORDER_UNFOCUSED = 0xFF424A60;
    private static final int SELECTION_COLOR = 0x804477CC;

    private final Font font;
    private final boolean readOnly;
    private String text = "";
    private int cursor = 0;
    private int selectionAnchor = 0;
    private double scrollOffset = 0.0;
    private boolean dragging = false;
    private int blinkTick = 0;
    private Consumer<String> onChanged = s -> {};

    private final List<LineSpan> lines = new ArrayList<>();
    private boolean layoutDirty = true;

    private record LineSpan(int start, int end, String text) {}

    public CodeTextArea(Font font, int x, int y, int width, int height, Component message, boolean readOnly) {
        super(x, y, width, height, message);
        this.font = font;
        this.readOnly = readOnly;
    }

    public void setOnChanged(Consumer<String> onChanged) {
        this.onChanged = onChanged != null ? onChanged : s -> {};
    }

    public void setText(String newText) {
        String normalized = (newText == null ? "" : newText).replace("\r\n", "\n").replace('\r', '\n');
        if (normalized.equals(this.text)) return;
        this.text = normalized;
        this.cursor = Mth.clamp(this.cursor, 0, this.text.length());
        this.selectionAnchor = this.cursor;
        this.layoutDirty = true;
        this.scrollOffset = Mth.clamp(this.scrollOffset, 0.0, this.getMaxScroll());
    }

    public void tick() {
        this.blinkTick++;
    }

    private void rebuildLinesIfNeeded() {
        if (!this.layoutDirty) return;
        this.layoutDirty = false;
        this.lines.clear();

        int maxLinePx = Math.max(40, this.getWidth() - PADDING * 2 - SCROLLBAR_WIDTH - 4);
        int len = this.text.length();
        int idx = 0;
        while (idx <= len) {
            int nl = this.text.indexOf('\n', idx);
            int hardEnd = nl == -1 ? len : nl;
            if (idx == hardEnd) {
                this.lines.add(new LineSpan(idx, idx, ""));
            } else {
                int pos = idx;
                while (pos < hardEnd) {
                    int end = pos;
                    int width = 0;
                    while (end < hardEnd) {
                        int cw = this.font.width(this.text.substring(end, end + 1));
                        if (width + cw > maxLinePx && end > pos) break;
                        width += cw;
                        end++;
                    }
                    this.lines.add(new LineSpan(pos, end, this.text.substring(pos, end)));
                    pos = end;
                }
            }
            if (nl == -1) break;
            idx = nl + 1;
        }
        if (this.lines.isEmpty()) {
            this.lines.add(new LineSpan(0, 0, ""));
        }
    }

    private double getMaxScroll() {
        this.rebuildLinesIfNeeded();
        int viewH = Math.max(1, this.getHeight() - PADDING * 2);
        return Math.max(0.0, this.lines.size() * LINE_HEIGHT - viewH);
    }

    private void ensureCursorVisible() {
        this.rebuildLinesIfNeeded();
        int lineIdx = findLineForIndex(this.cursor);
        int top = lineIdx * LINE_HEIGHT;
        int bottom = top + LINE_HEIGHT;
        int viewH = Math.max(LINE_HEIGHT, this.getHeight() - PADDING * 2);
        if (top < this.scrollOffset) {
            this.scrollOffset = top;
        } else if (bottom > this.scrollOffset + viewH) {
            this.scrollOffset = bottom - viewH;
        }
        this.scrollOffset = Mth.clamp(this.scrollOffset, 0.0, this.getMaxScroll());
    }

    private int findLineForIndex(int index) {
        for (int i = 0; i < this.lines.size(); i++) {
            LineSpan span = this.lines.get(i);
            if (index >= span.start && index <= span.end) {
                if (index == span.end && i + 1 < this.lines.size() && this.lines.get(i + 1).start == index) {
                    continue;
                }
                return i;
            }
        }
        return Math.max(0, this.lines.size() - 1);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.rebuildLinesIfNeeded();
        int x = this.getX();
        int y = this.getY();
        int w = this.getWidth();
        int h = this.getHeight();

        guiGraphics.fill(x, y, x + w, y + h, BG_COLOR);
        int border = this.isFocused() ? BORDER_FOCUSED : BORDER_UNFOCUSED;
        guiGraphics.fill(x, y, x + w, y + 1, border);
        guiGraphics.fill(x, y + h - 1, x + w, y + h, border);
        guiGraphics.fill(x, y, x + 1, y + h, border);
        guiGraphics.fill(x + w - 1, y, x + w, y + h, border);

        guiGraphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);

        int contentLeft = x + PADDING;
        int contentTop = y + PADDING;
        int selStart = Math.min(this.cursor, this.selectionAnchor);
        int selEnd = Math.max(this.cursor, this.selectionAnchor);

        for (int i = 0; i < this.lines.size(); i++) {
            LineSpan span = this.lines.get(i);
            int ly = contentTop + i * LINE_HEIGHT - (int) this.scrollOffset;
            if (ly + LINE_HEIGHT < y || ly > y + h) continue;

            if (selStart != selEnd && selEnd > span.start && selStart < span.end) {
                int ls = Math.max(0, selStart - span.start);
                int le = Math.min(span.text.length(), selEnd - span.start);
                int sx1 = contentLeft + this.font.width(span.text.substring(0, ls));
                int sx2 = contentLeft + this.font.width(span.text.substring(0, le));
                guiGraphics.fill(sx1, ly - 1, sx2, ly + LINE_HEIGHT - 1, SELECTION_COLOR);
            }

            int lineCol = pickLineColor(span.text);
            guiGraphics.text(this.font, span.text, contentLeft, ly, lineCol, false);
        }

        if (!this.readOnly && this.isFocused() && (this.blinkTick / 10) % 2 == 0) {
            int lineIdx = findLineForIndex(this.cursor);
            LineSpan span = this.lines.get(lineIdx);
            int local = Mth.clamp(this.cursor - span.start, 0, span.text.length());
            int cx = contentLeft + this.font.width(span.text.substring(0, local));
            int cy = contentTop + lineIdx * LINE_HEIGHT - (int) this.scrollOffset;
            if (cy + LINE_HEIGHT >= y && cy <= y + h) {
                guiGraphics.fill(cx, cy - 1, cx + 1, cy + LINE_HEIGHT - 2, 0xFFFFFFFF);
            }
        }

        // Scrollbar
        double maxScroll = this.getMaxScroll();
        if (maxScroll > 0.0) {
            int trackH = h - 4;
            int thumbH = Math.max(14, (int) (trackH * (h / (double) (h + maxScroll))));
            int thumbY = y + 2 + (int) ((trackH - thumbH) * (this.scrollOffset / maxScroll));
            int sx = x + w - SCROLLBAR_WIDTH - 2;
            guiGraphics.fill(sx, y + 2, sx + SCROLLBAR_WIDTH, y + h - 2, 0x40FFFFFF);
            guiGraphics.fill(sx, thumbY, sx + SCROLLBAR_WIDTH, thumbY + thumbH, 0xAA99AACC);
        }

        guiGraphics.disableScissor();
    }

    private static int pickLineColor(String line) {
        String trimmed = line.trim();
        if (trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*")) {
            return 0xFF7B8CA6;
        }
        if (trimmed.startsWith("import ") || trimmed.startsWith("public ") || trimmed.startsWith("private ") || trimmed.startsWith("return ")) {
            return 0xFFCC99FF;
        }
        if (trimmed.startsWith("\"") && trimmed.contains("\":")) {
            return 0xFF88DDFF;
        }
        return 0xFFE4EAF4;
    }

    private int getIndexAt(double mouseX, double mouseY) {
        this.rebuildLinesIfNeeded();
        int relY = (int) (mouseY - (this.getY() + PADDING) + this.scrollOffset);
        int lineIdx = Mth.clamp(relY / LINE_HEIGHT, 0, this.lines.size() - 1);
        LineSpan span = this.lines.get(lineIdx);
        int relX = (int) (mouseX - (this.getX() + PADDING));
        int best = 0;
        int acc = 0;
        for (int i = 0; i < span.text.length(); i++) {
            int cw = this.font.width(span.text.substring(i, i + 1));
            if (acc + cw / 2 >= relX) break;
            acc += cw;
            best = i + 1;
        }
        return span.start + best;
    }

    private String getSelectedText() {
        int s = Math.min(this.cursor, this.selectionAnchor);
        int e = Math.max(this.cursor, this.selectionAnchor);
        return s == e ? "" : this.text.substring(s, e);
    }

    private void replaceSelection(String replacement) {
        if (this.readOnly) return;
        int s = Math.min(this.cursor, this.selectionAnchor);
        int e = Math.max(this.cursor, this.selectionAnchor);
        String clean = replacement.replace("\r\n", "\n").replace('\r', '\n');
        this.text = this.text.substring(0, s) + clean + this.text.substring(e);
        this.cursor = s + clean.length();
        this.selectionAnchor = this.cursor;
        this.layoutDirty = true;
        this.ensureCursorVisible();
        this.onChanged.accept(this.text);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (!this.visible || !this.active) return false;
        if (this.isMouseOver(event.x(), event.y()) && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.setFocused(true);
            int idx = this.getIndexAt(event.x(), event.y());
            this.cursor = idx;
            if (!event.hasShiftDown()) {
                this.selectionAnchor = idx;
            }
            this.dragging = true;
            this.blinkTick = 0;
            return true;
        }
        this.setFocused(false);
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.dragging && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            this.cursor = this.getIndexAt(event.x(), event.y());
            this.ensureCursorVisible();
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
        this.scrollOffset = Mth.clamp(this.scrollOffset - scrollY * LINE_HEIGHT * 2.5, 0.0, this.getMaxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!this.isFocused()) return false;
        this.blinkTick = 0;

        if (event.isSelectAll()) {
            this.selectionAnchor = 0;
            this.cursor = this.text.length();
            return true;
        }
        if (event.isCopy()) {
            String sel = this.getSelectedText();
            Minecraft.getInstance().keyboardHandler.setClipboard(sel.isEmpty() ? this.text : sel);
            return true;
        }
        int pageStep = Math.max(LINE_HEIGHT * 3, this.getHeight() - LINE_HEIGHT * 2);
        if (this.readOnly) {
            return switch (event.key()) {
                case InputConstants.KEY_UP -> {
                    this.scrollOffset = Mth.clamp(this.scrollOffset - LINE_HEIGHT * 2, 0.0, this.getMaxScroll());
                    yield true;
                }
                case InputConstants.KEY_DOWN -> {
                    this.scrollOffset = Mth.clamp(this.scrollOffset + LINE_HEIGHT * 2, 0.0, this.getMaxScroll());
                    yield true;
                }
                case InputConstants.KEY_PAGEUP -> {
                    this.scrollOffset = Mth.clamp(this.scrollOffset - pageStep, 0.0, this.getMaxScroll());
                    yield true;
                }
                case InputConstants.KEY_PAGEDOWN -> {
                    this.scrollOffset = Mth.clamp(this.scrollOffset + pageStep, 0.0, this.getMaxScroll());
                    yield true;
                }
                case InputConstants.KEY_HOME -> {
                    this.scrollOffset = 0.0;
                    yield true;
                }
                case InputConstants.KEY_END -> {
                    this.scrollOffset = this.getMaxScroll();
                    yield true;
                }
                default -> false;
            };
        }
        if (event.isCut()) {
            String sel = this.getSelectedText();
            if (!sel.isEmpty()) {
                Minecraft.getInstance().keyboardHandler.setClipboard(sel);
                this.replaceSelection("");
            }
            return true;
        }
        if (event.isPaste()) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null && !clip.isEmpty()) {
                this.replaceSelection(clip);
            }
            return true;
        }

        boolean shift = event.hasShiftDown();
        boolean ctrl = event.hasControlDown();
        switch (event.key()) {
            case InputConstants.KEY_BACKSPACE -> {
                if (this.cursor != this.selectionAnchor) {
                    this.replaceSelection("");
                } else if (this.cursor > 0) {
                    int target = ctrl ? findWordBoundaryLeft(this.cursor) : this.cursor - 1;
                    this.text = this.text.substring(0, target) + this.text.substring(this.cursor);
                    this.cursor = target;
                    this.selectionAnchor = target;
                    this.layoutDirty = true;
                    this.ensureCursorVisible();
                    this.onChanged.accept(this.text);
                }
                return true;
            }
            case InputConstants.KEY_DELETE -> {
                if (this.cursor != this.selectionAnchor) {
                    this.replaceSelection("");
                } else if (this.cursor < this.text.length()) {
                    int target = ctrl ? findWordBoundaryRight(this.cursor) : this.cursor + 1;
                    this.text = this.text.substring(0, this.cursor) + this.text.substring(target);
                    this.layoutDirty = true;
                    this.onChanged.accept(this.text);
                }
                return true;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (ctrl) {
                    return false; // Let modal / screen Ctrl+Enter apply shortcut handle it
                }
                this.replaceSelection("\n");
                return true;
            }
            case InputConstants.KEY_TAB -> {
                if (shift || ctrl) {
                    return false; // Allow Shift+Tab / Ctrl+Tab to exit focus without trapping keyboard users
                }
                this.replaceSelection("  ");
                return true;
            }
            case InputConstants.KEY_LEFT -> {
                this.cursor = ctrl ? findWordBoundaryLeft(this.cursor) : Math.max(0, this.cursor - 1);
                if (!shift) this.selectionAnchor = this.cursor;
                this.ensureCursorVisible();
                return true;
            }
            case InputConstants.KEY_RIGHT -> {
                this.cursor = ctrl ? findWordBoundaryRight(this.cursor) : Math.min(this.text.length(), this.cursor + 1);
                if (!shift) this.selectionAnchor = this.cursor;
                this.ensureCursorVisible();
                return true;
            }
            case InputConstants.KEY_UP -> {
                this.moveVertical(-1, shift);
                return true;
            }
            case InputConstants.KEY_DOWN -> {
                this.moveVertical(1, shift);
                return true;
            }
            case InputConstants.KEY_PAGEUP -> {
                int linesPerPage = Math.max(1, (this.getHeight() - PADDING * 2) / LINE_HEIGHT);
                this.moveVertical(-linesPerPage, shift);
                return true;
            }
            case InputConstants.KEY_PAGEDOWN -> {
                int linesPerPage = Math.max(1, (this.getHeight() - PADDING * 2) / LINE_HEIGHT);
                this.moveVertical(linesPerPage, shift);
                return true;
            }
            case InputConstants.KEY_HOME -> {
                this.rebuildLinesIfNeeded();
                this.cursor = ctrl ? 0 : this.lines.get(findLineForIndex(this.cursor)).start;
                if (!shift) this.selectionAnchor = this.cursor;
                this.ensureCursorVisible();
                return true;
            }
            case InputConstants.KEY_END -> {
                this.rebuildLinesIfNeeded();
                this.cursor = ctrl ? this.text.length() : this.lines.get(findLineForIndex(this.cursor)).end;
                if (!shift) this.selectionAnchor = this.cursor;
                this.ensureCursorVisible();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private int findWordBoundaryLeft(int pos) {
        int i = Math.max(0, pos - 1);
        while (i > 0 && Character.isWhitespace(this.text.charAt(i))) i--;
        while (i > 0 && !Character.isWhitespace(this.text.charAt(i - 1))) i--;
        return i;
    }

    private int findWordBoundaryRight(int pos) {
        int len = this.text.length();
        int i = Math.min(len, pos);
        while (i < len && !Character.isWhitespace(this.text.charAt(i))) i++;
        while (i < len && Character.isWhitespace(this.text.charAt(i))) i++;
        return i;
    }

    private void moveVertical(int delta, boolean shift) {
        this.rebuildLinesIfNeeded();
        int curLine = findLineForIndex(this.cursor);
        int targetLine = Mth.clamp(curLine + delta, 0, this.lines.size() - 1);
        int col = this.cursor - this.lines.get(curLine).start;
        LineSpan target = this.lines.get(targetLine);
        this.cursor = Mth.clamp(target.start + col, target.start, target.end);
        if (!shift) this.selectionAnchor = this.cursor;
        this.ensureCursorVisible();
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!this.isFocused() || this.readOnly) return false;
        int cp = event.codepoint();
        if (cp >= 32 && cp != 127) {
            this.replaceSelection(event.codepointAsString());
            return true;
        }
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.rebuildLinesIfNeeded();
        String title = this.getMessage().getString();
        if (title.isEmpty()) title = "Code";
        String role = this.readOnly ? "read-only code view" : "multiline code editor";
        int totalLines = Math.max(1, this.lines.size());
        if (this.readOnly) {
            output.add(NarratedElementType.TITLE, Component.literal(title + ", " + role + ", " + totalLines + " lines"));
            output.add(NarratedElementType.USAGE, Component.literal("Use Up, Down, Page Up, and Page Down to scroll, or Ctrl+C to copy"));
        } else {
            int lineIdx = findLineForIndex(this.cursor);
            LineSpan span = this.lines.get(lineIdx);
            int col = Math.max(1, (this.cursor - span.start) + 1);
            String snippet = span.text.trim();
            if (snippet.length() > 80) snippet = snippet.substring(0, 80) + "...";
            String desc = title + ", " + role + (snippet.isEmpty() ? ", empty line" : ", " + snippet);
            output.add(NarratedElementType.TITLE, Component.literal(desc));
            output.add(NarratedElementType.POSITION, Component.literal("Line " + (lineIdx + 1) + " of " + totalLines + ", column " + col));
            output.add(NarratedElementType.USAGE, Component.literal("Type to edit, Shift+Tab to leave editor"));
        }
    }
}
