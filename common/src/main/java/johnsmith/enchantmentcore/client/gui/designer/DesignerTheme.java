package johnsmith.enchantmentcore.client.gui.designer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/**
 * Vanilla / Config Overhauled 2.0.0 visual styling tokens, sprite references, and drawing
 * primitives shared by Enchantment Core's authoring screens.
 */
public final class DesignerTheme {

    // Config Overhauled 2.0.0 icon textures (hard dependency)
    public static final Identifier ICON_EDIT = Identifier.fromNamespaceAndPath("config_overhauled", "textures/gui/icon/edit.png");

    // Vanilla Minecraft 26.1 list panel textures (exact Config Overhauled Landing Page parity)
    public static final Identifier MENU_LIST_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/menu_list_background.png");
    public static final Identifier INWORLD_MENU_LIST_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/inworld_menu_list_background.png");
    public static final Identifier INWORLD_HEADER_SEPARATOR = Identifier.withDefaultNamespace("textures/gui/inworld_header_separator.png");
    public static final Identifier INWORLD_FOOTER_SEPARATOR = Identifier.withDefaultNamespace("textures/gui/inworld_footer_separator.png");

    // Vanilla Minecraft 26.1 widget sprites
    public static final Identifier SPRITE_BUTTON = Identifier.withDefaultNamespace("widget/button");
    public static final Identifier SPRITE_BUTTON_HIGHLIGHTED = Identifier.withDefaultNamespace("widget/button_highlighted");
    public static final Identifier SPRITE_BUTTON_DISABLED = Identifier.withDefaultNamespace("widget/button_disabled");
    public static final Identifier SPRITE_SLIDER = Identifier.withDefaultNamespace("widget/slider");
    public static final Identifier SPRITE_SLIDER_HIGHLIGHTED = Identifier.withDefaultNamespace("widget/slider_highlighted");
    public static final Identifier SPRITE_SLIDER_HANDLE = Identifier.withDefaultNamespace("widget/slider_handle");
    public static final Identifier SPRITE_SLIDER_HANDLE_HIGHLIGHTED = Identifier.withDefaultNamespace("widget/slider_handle_highlighted");

    // Config Overhauled 2.0.0 Landing Page color palette
    public static final int CO_DIVIDER_COLOR = 0x66FFFFFF;
    public static final int CO_ROW_SELECTED_BG = 0xFF000000;
    public static final int CO_ROW_FOCUSED_OUTLINE = 0xFFFFFFFF;
    public static final int CO_ROW_GREY_OUTLINE = 0xFF808080;
    public static final int CO_ICON_HOVER_SCRIM = 0xA0909090;
    public static final int CO_NAV_SUBTITLE_COLOR = 0xFF8C8C8C;
    public static final int CO_NAV_SUBTITLE_COLLAPSED_COLOR = 0xFFB8A26A;
    public static final int CO_NESTING_BAR_COLOR = 0x44FFFFFF;
    public static final int CO_NESTING_BAR_SELECTED_COLOR = 0xFFFFFFFF;
    public static final int CO_SCROLLBAR_TRACK = 0x44222222;
    public static final int CO_SCROLLBAR_THUMB = 0xAA9A9A9A;

    // Colors (ARGB) — Vanilla & Config Overhauled 2.0.0 Theme
    public static final int PANEL_BG = 0x88000000;
    public static final int PANEL_HEADER_BG = 0xAA0C0C0C;
    public static final int CARD_INNER_BG = 0x900A0A0A;
    public static final int PANEL_BORDER_INNER = 0xFF555555;

    public static final int SECTION_HEADER_TEXT = 0xFFFFFF55;
    public static final int SECTION_DIVIDER = 0xFF8C8C28;
    public static final int BAR_DIVIDER = 0xFF787878;

    public static final int LABEL_PRIMARY = 0xFFFFFFFF;
    public static final int LABEL_SUBTITLE = 0xFFA0A0A0;
    public static final int LABEL_MUTED = 0xFFAAAAAA;
    public static final int LABEL_DISABLED = 0xFF707070;

    public static final int INPUT_BG = 0xFF000000;
    public static final int INPUT_BORDER_DEFAULT = 0xFFA0A0A0;
    public static final int INPUT_BORDER_FOCUS = 0xFFFFFFFF;
    public static final int INPUT_BORDER_ERROR = 0xFFFF5555;

    public static final int POPUP_BG = 0xF2101010;
    public static final int POPUP_ROW_HOVER = 0x45FFFFFF;
    public static final int POPUP_ROW_SELECTED = 0x65AAAAAA;
    public static final int MODAL_SCRIM = 0xA8000000;

    public static final int BTN_BG = 0xFF4A4A4A;
    public static final int BTN_HOVER_BG = 0xFF626262;
    public static final int BTN_DISABLED_BG = 0xFF2B2B2B;
    public static final int BTN_ACCENT_BG = 0xFF5A5A5A;
    public static final int BTN_ACCENT_HOVER = 0xFF747474;
    public static final int BTN_DANGER_BG = 0xFF6E2222;
    public static final int BTN_DANGER_HOVER = 0xFF8C2D2D;

    public static final int BADGE_VALID = 0xFF55FF55;
    public static final int BADGE_WARN = 0xFFFFAA00;
    public static final int BADGE_ERROR = 0xFFFF5555;
    public static final int BADGE_INFO = 0xFFE0E0E0;

    public static final int SCROLLBAR_TRACK = 0x80000000;
    public static final int SCROLLBAR_THUMB = 0xFF808080;

    public static final int ROW_GAP = 0;
    public static final int ICON_BTN_SIZE = 20;

    private DesignerTheme() {}

    /**
     * Plays the standard vanilla Minecraft UI button click sound.
     */
    public static void playClickSound() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
        }
    }

    /**
     * Draws a Config Overhauled-style neutral dark translucent panel with a crisp border.
     */
    public static void drawPanel(GuiGraphicsExtractor gui, int x, int y, int w, int h, int bg) {
        if (w <= 2 || h <= 2) return;
        gui.fill(x, y, x + w, y + h, bg);
        drawBorder(gui, x, y, w, h, PANEL_BORDER_INNER);
    }

    /**
     * Draws a crisp 1px border around a rectangle.
     */
    public static void drawBorder(GuiGraphicsExtractor gui, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        gui.fill(x, y, x + w, y + 1, color);
        gui.fill(x, y + h - 1, x + w, y + h, color);
        gui.fill(x, y, x + 1, y + h, color);
        gui.fill(x + w - 1, y, x + w, y + h, color);
    }

    /**
     * Draws a vanilla Minecraft beveled stone button using official 26.1 widget sprites.
     */
    public static void drawVanillaButton(GuiGraphicsExtractor gui, int x, int y, int w, int h, boolean enabled, boolean hovered) {
        if (w <= 0 || h <= 0) return;
        Identifier sprite = !enabled ? SPRITE_BUTTON_DISABLED : (hovered ? SPRITE_BUTTON_HIGHLIGHTED : SPRITE_BUTTON);
        gui.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, w, h);
    }

    /**
     * Draws a 20x20 vanilla button hosting one of Config Overhauled's 16x16 icon textures.
     */
    public static void drawIconButton(GuiGraphicsExtractor gui, int x, int y, Identifier iconTexture, boolean enabled, boolean hovered) {
        drawVanillaButton(gui, x, y, ICON_BTN_SIZE, ICON_BTN_SIZE, enabled, hovered);
        int tint = enabled ? 0xFFFFFFFF : 0x70FFFFFF;
        gui.blit(
                GuiPipeline.TEXTURED,
                iconTexture,
                x + 2,
                y + 2,
                0.0F,
                0.0F,
                16,
                16,
                16,
                16,
                16,
                16,
                tint
        );
    }

    /**
     * Draws a vanilla Minecraft slider control with track, handle, and centered text label.
     */
    public static void drawVanillaSlider(
            GuiGraphicsExtractor gui,
            Font font,
            int x,
            int y,
            int w,
            int h,
            double normalizedValue,
            String label,
            boolean hovered,
            boolean dragging
    ) {
        if (w <= 10 || h <= 0) return;
        double clamped = Math.clamp(normalizedValue, 0.0, 1.0);
        boolean activeVisual = hovered || dragging;
        gui.blitSprite(GuiPipeline.TEXTURED, activeVisual ? SPRITE_SLIDER_HIGHLIGHTED : SPRITE_SLIDER, x, y, w, h);
        int handleW = 8;
        int handleX = x + (int) Math.round(clamped * (w - handleW));
        gui.blitSprite(GuiPipeline.TEXTURED, activeVisual ? SPRITE_SLIDER_HANDLE_HIGHLIGHTED : SPRITE_SLIDER_HANDLE, handleX, y, handleW, h);
        gui.centeredText(font, trimToWidth(font, label, w - 8), x + w / 2, y + (h - 8) / 2, LABEL_PRIMARY);
    }

    /**
     * Draws a compact neutral bordered box (used for badges, dropdown rows, and subtle inline pills).
     */
    public static void drawFlatButton(GuiGraphicsExtractor gui, int x, int y, int w, int h, int bg, int border) {
        gui.fill(x, y, x + w, y + h, bg);
        drawBorder(gui, x, y, w, h, border);
    }

    /**
     * Draws a single-line horizontally clipped string with ellipsis when exceeding {@code maxWidth}.
     */
    public static String trimToWidth(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 6) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        int ellW = font.width("...");
        if (maxWidth <= ellW) {
            return "";
        }
        return font.plainSubstrByWidth(text, maxWidth - ellW) + "...";
    }

    /**
     * Clips a bold-styled string to fit within {@code maxWidth} pixels.
     */
    public static String trimToWidthBold(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 6) {
            return "";
        }
        if (font.width(Component.literal(text).withStyle(ChatFormatting.BOLD)) <= maxWidth) {
            return text;
        }
        int ellW = font.width(Component.literal("...").withStyle(ChatFormatting.BOLD));
        if (maxWidth <= ellW) {
            return "";
        }
        int target = maxWidth - ellW;
        int len = text.length();
        while (len > 0 && font.width(Component.literal(text.substring(0, len)).withStyle(ChatFormatting.BOLD)) > target) {
            len--;
        }
        return text.substring(0, len) + "...";
    }

    /**
     * Draws a vanilla Minecraft list panel backdrop with top {@code HEADER_SEPARATOR} and bottom
     * {@code FOOTER_SEPARATOR} textures and no side borders — matching Config Overhauled's Landing Page.
     */
    public static void drawVanillaPanel(GuiGraphicsExtractor gui, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        boolean inWorld = mc != null && mc.level != null;
        Identifier listBg = inWorld ? INWORLD_MENU_LIST_BACKGROUND : MENU_LIST_BACKGROUND;
        Identifier headerSep = inWorld ? INWORLD_HEADER_SEPARATOR : Screen.HEADER_SEPARATOR;
        Identifier footerSep = inWorld ? INWORLD_FOOTER_SEPARATOR : Screen.FOOTER_SEPARATOR;

        gui.blit(GuiPipeline.TEXTURED, listBg, x, y, (float) (x + width), (float) (y + height), width, height, 32, 32);
        gui.blit(GuiPipeline.TEXTURED, headerSep, x, y - 2, 0.0F, 0.0F, width, 2, 32, 2);
        gui.blit(GuiPipeline.TEXTURED, footerSep, x, y + height, 0.0F, 0.0F, width, 2, 32, 2);
    }

    /**
     * Renders clipped marquee-scrolling text when a label overflows its horizontal bounds,
     * using Config Overhauled's smooth cosine ping-pong scrolling curve.
     */
    public static void drawMarqueeText(
            GuiGraphicsExtractor gui,
            Font font,
            Component text,
            int minX,
            int minY,
            int maxX,
            int maxY,
            int color,
            boolean centered,
            boolean dropShadow
    ) {
        int availableWidth = maxX - minX;
        if (availableWidth <= 0 || maxY <= minY) return;

        int textWidth = font.width(text);
        int textY = minY + (maxY - minY - font.lineHeight) / 2;

        if (textWidth <= availableWidth) {
            int drawX = centered ? minX + (availableWidth - textWidth) / 2 : minX;
            gui.text(font, text, drawX, textY, color, dropShadow);
            return;
        }

        int overflow = textWidth - availableWidth;
        double seconds = System.nanoTime() / 1_000_000_000.0;
        double scrollDuration = Math.max((double) overflow * 0.5, 3.0);
        double phase = Math.sin((Math.PI / 2.0) * Math.cos((Math.PI * 2.0) * seconds / scrollDuration)) / 2.0 + 0.5;
        double offset = Mth.lerp(phase, 0.0, (double) overflow);

        gui.enableScissor(minX, minY, maxX, maxY);
        gui.text(font, text, minX - (int) offset, textY, color, dropShadow);
        gui.disableScissor();
    }

    public static boolean hitTest(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
