package johnsmith.enchantmentcore.api.client.designer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import net.minecraft.client.gui.Font;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ItemLike;

import org.jetbrains.annotations.Nullable;

/**
 * Runtime editing context supplied to curated {@link NodeEditorSpec} editors when populating
 * an {@link InspectorFormBuilder} for the currently selected outline node.
 */
public interface EditorContext {

    /** Active Minecraft GUI font. */
    Font font();

    /** Current client/server registry access, or {@code null} if unavailable. */
    RegistryAccess registryAccess();

    /** Unique stable path of the currently selected node (e.g. {@code "effects/minecraft:location_changed/0/0"}). */
    String nodePath();

    /** The target JSON element backing this node. */
    JsonElement element();

    /**
     * Convenience accessor returning {@link #element()} as a {@link JsonObject}, or a fresh empty object
     * if the backing element is not an object.
     */
    default JsonObject asObject() {
        return element() instanceof JsonObject obj ? obj : new JsonObject();
    }

    /** Active enchantment's configured {@code max_level} (at least {@code 1}), used for live LBV previews. */
    int maxLevel();

    /** Active enchantment or spell field target {@link Identifier}. */
    Identifier targetId();

    /** All pointer IDs currently declared elsewhere in the active enchantment (for duplicate checking). */
    Set<String> existingPointerIds();

    /**
     * Records a discrete, immediately undoable mutation and rebuilds the current screen layout.
     *
     * @param actionLabel Human-readable label shown in the {@code Edit} menu (e.g. {@code "Change Operation"}).
     */
    void commit(String actionLabel);

    /**
     * Records a live/continuous mutation (typing or slider drag) coalesced under {@code coalesceKey},
     * optionally rebuilding layout.
     */
    void commitLive(String coalesceKey, String actionLabel, boolean rebuildLayout);

    /**
     * Replaces the backing JSON element of the currently selected node (used by Raw JSON toggle or type switches).
     */
    void replaceNodeElement(JsonElement replacement, String actionLabel);

    /**
     * Navigates the right pane (and outline selection if present) down into a child path segment.
     */
    void navigateToPath(String targetNodePath);

    /**
     * Pushes a virtual drill-down view onto the right-pane breadcrumb stack (used for
     * {@code LevelBasedValue} and {@code Requirements} sub-inspectors).
     */
    void drillDown(String childSegmentId, Component title, EditorIcon icon, Component documentation, Consumer<InspectorFormBuilder> editor);

    /**
     * Convenience overload accepting literal strings and an optional {@link ItemLike} icon.
     */
    default void drillDown(
            String childSegmentId,
            String title,
            @Nullable ItemLike icon,
            @Nullable String documentation,
            Consumer<InspectorFormBuilder> editor
    ) {
        drillDown(
                childSegmentId,
                title != null ? Component.literal(title) : Component.empty(),
                icon != null ? EditorIcon.ofItem(icon) : EditorIcon.EMPTY,
                documentation != null && !documentation.isEmpty() ? Component.literal(documentation) : Component.empty(),
                editor
        );
    }

    /**
     * Navigates back up one breadcrumb level.
     */
    void navigateUp();

    /**
     * Returns any validation error message associated with {@code fieldKey}, or {@code null} if valid.
     */
    String validationError(String fieldKey);

    /**
     * Displays a short transient status toast at the bottom of the screen.
     */
    void showStatus(String message, ValidationSeverity severity);

    /** Opens a centered text edit modal popup. */
    void openTextModal(String title, String initialValue, String hint, int maxLen,
                       List<DesignerSuggestion> suggestions, Consumer<String> onApply);

    /** Opens a centered string list modal popup. */
    void openStringListModal(String title, List<String> initialItems, String addHint,
                             List<DesignerSuggestion> suggestions, Consumer<List<String>> onApply);

    /** Opens a centered Codec-validated JSON edit modal popup. */
    void openJsonModal(String title, String initialJson, Function<String, String> validator,
                       Consumer<String> onApply);

    /** Opens a searchable dropdown popover anchored at the last clicked widget. */
    void openDropdown(int width, boolean searchable, String initialQuery,
                      List<DesignerSuggestion> items, Consumer<DesignerSuggestion> onSelect);
}
