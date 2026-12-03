package johnsmith.enchantmentcore.client.gui.designer;

import johnsmith.configoverhauled.api.client.input.KeyBindHelper;
import johnsmith.configoverhauled.api.core.property.Property;
import johnsmith.configoverhauled.api.data.KeyBind;
import johnsmith.configoverhauled.api.data.KeyModifier;

import net.minecraft.client.input.KeyEvent;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Client-side helper for matching and formatting Config Overhauled {@link KeyBind} properties
 * used across Enchantment Core's designer screens and 3D viewport.
 */
public final class DesignerShortcuts {

    private DesignerShortcuts() {}

    /**
     * Returns {@code true} if {@code event} matches the configured {@link KeyBind} property.
     */
    public static boolean matches(Property<KeyBind> property, KeyEvent event) {
        if (property == null || event == null) {
            return false;
        }
        KeyBind bind = property.get();
        return bind != null && !bind.isUnbound() && KeyBindHelper.matches(bind, event);
    }

    /**
     * Matches {@code property} against {@code event}, avoiding collisions with text entry when
     * {@code textInputFocused} is {@code true}.
     * <p>
     * When a text input has focus, bindings that could type printable characters (such as plain
     * letters, digits, or Numpad keys with no {@code Ctrl}/{@code Alt}/{@code Super} modifier)
     * are ignored so text entry stays uninterrupted. Non-typing keys (e.g., {@code F1}-{@code F25})
     * and {@code Ctrl}/{@code Alt}/{@code Super} chords continue to trigger.
     */
    public static boolean matchesRespectingTextInput(Property<KeyBind> property, KeyEvent event, boolean textInputFocused) {
        if (property == null || event == null) {
            return false;
        }
        KeyBind bind = property.get();
        if (bind == null || bind.isUnbound()) {
            return false;
        }
        if (textInputFocused && !isSafeWhileTyping(bind, event)) {
            return false;
        }
        return KeyBindHelper.matches(bind, event);
    }

    /**
     * Returns whether {@code bind} (for {@code event}) can safely fire while a text input is focused
     * without stealing printable character typing (e.g. {@code Ctrl+...}, {@code Alt+...},
     * {@code Super+...}, or function keys {@code F1}-{@code F25}).
     */
    public static boolean isSafeWhileTyping(KeyBind bind, KeyEvent event) {
        if (bind == null || bind.isUnbound() || event == null) {
            return false;
        }
        if (bind.hasModifier(KeyModifier.CTRL) || bind.hasModifier(KeyModifier.ALT) || bind.hasModifier(KeyModifier.SUPER)) {
            return true;
        }
        int code = event.key();
        return (code >= InputConstants.KEY_F1 && code <= InputConstants.KEY_F12)
                || (code >= InputConstants.KEY_F13 && code <= InputConstants.KEY_F24);
    }

    /**
     * Returns a compact localized display label for {@code property} (e.g. {@code "Ctrl + S"}),
     * or {@code ""} if the property is unbound.
     */
    public static String label(Property<KeyBind> property) {
        if (property == null) {
            return "";
        }
        KeyBind bind = property.get();
        if (bind == null || bind.isUnbound()) {
            return "";
        }
        return KeyBindHelper.getDisplayName(bind).getString();
    }

    /**
     * Appends {@code " (<shortcut>)"} to {@code base} if {@code property} is bound.
     */
    public static String withShortcutHint(String base, Property<KeyBind> property) {
        String lbl = label(property);
        if (lbl.isEmpty()) {
            return base;
        }
        return base + " (" + lbl + ")";
    }
}
