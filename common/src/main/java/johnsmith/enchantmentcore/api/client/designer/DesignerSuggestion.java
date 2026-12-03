package johnsmith.enchantmentcore.api.client.designer;

import net.minecraft.world.level.ItemLike;

import org.jetbrains.annotations.Nullable;

/**
 * Immutable suggestion or section header entry displayed in Designer Suite searchable dropdowns,
 * autocomplete popovers, text-edit modals, and string-list pickers.
 *
 * @param value       Value emitted to callbacks when the user selects this entry (empty for headers).
 * @param title       Primary label rendered in the popup row.
 * @param subtitle    Optional secondary detail text rendered below {@code title}.
 * @param group       Optional grouping label used to auto-insert section headers when filtering.
 * @param icon        Optional 16x16 {@link EditorIcon} rendered to the left of the label.
 * @param isHeader    When {@code true}, renders as a non-selectable category separator row.
 * @param accentColor ARGB title color, or {@code 0} to use the designer theme's default primary text color.
 */
public record DesignerSuggestion(
        String value,
        String title,
        String subtitle,
        String group,
        @Nullable EditorIcon icon,
        boolean isHeader,
        int accentColor
) {
    /** Default golden-yellow ARGB color for section header rows. */
    public static final int DEFAULT_HEADER_COLOR = 0xFFFFD866;

    /**
     * Creates a non-selectable section header row.
     */
    public static DesignerSuggestion header(String title) {
        String safe = title != null ? title : "";
        return new DesignerSuggestion("", safe, "", safe, null, true, DEFAULT_HEADER_COLOR);
    }

    /**
     * Creates a simple suggestion whose display title matches its emitted {@code value}.
     */
    public static DesignerSuggestion of(String value) {
        String safe = value != null ? value : "";
        return new DesignerSuggestion(safe, safe, "", "", null, false, 0);
    }

    /**
     * Creates a suggestion with an explicit display {@code title}.
     */
    public static DesignerSuggestion of(String value, String title) {
        return new DesignerSuggestion(
                value != null ? value : "",
                title != null ? title : "",
                "",
                "",
                null,
                false,
                0
        );
    }

    /**
     * Creates a suggestion with display {@code title} and {@code subtitle}.
     */
    public static DesignerSuggestion of(String value, String title, String subtitle) {
        return new DesignerSuggestion(
                value != null ? value : "",
                title != null ? title : "",
                subtitle != null ? subtitle : "",
                "",
                null,
                false,
                0
        );
    }

    /**
     * Creates a full suggestion entry with explicit group, optional {@link EditorIcon}, and accent color.
     */
    public static DesignerSuggestion entry(
            String value,
            String title,
            String subtitle,
            String group,
            @Nullable EditorIcon icon,
            int accentColor
    ) {
        return new DesignerSuggestion(
                value != null ? value : "",
                title != null ? title : "",
                subtitle != null ? subtitle : "",
                group != null ? group : "",
                icon,
                false,
                accentColor
        );
    }

    /**
     * Returns a copy of this suggestion with the given {@link EditorIcon}.
     */
    public DesignerSuggestion withIcon(@Nullable EditorIcon icon) {
        return new DesignerSuggestion(this.value, this.title, this.subtitle, this.group, icon, this.isHeader, this.accentColor);
    }

    /**
     * Returns a copy of this suggestion using the given {@link ItemLike} as its 16x16 icon.
     */
    public DesignerSuggestion withItemIcon(@Nullable ItemLike item) {
        return withIcon(item != null ? EditorIcon.ofItem(item) : null);
    }

    /**
     * Returns a copy of this suggestion assigned to the given grouping label.
     */
    public DesignerSuggestion withGroup(@Nullable String group) {
        return new DesignerSuggestion(this.value, this.title, this.subtitle, group != null ? group : "", this.icon, this.isHeader, this.accentColor);
    }

    /**
     * Returns a copy of this suggestion with the given ARGB accent color ({@code 0} for theme default).
     */
    public DesignerSuggestion withAccentColor(int accentColor) {
        return new DesignerSuggestion(this.value, this.title, this.subtitle, this.group, this.icon, this.isHeader, accentColor);
    }
}
