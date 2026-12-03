package johnsmith.enchantmentcore.api.client.designer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;

import org.jetbrains.annotations.Nullable;

/**
 * Declarative right-pane form builder DSL for curated enchantment, condition, and spell field editors.
 * <p>
 * Third-party mods use this interface inside {@link NodeEditorSpec} callbacks without managing pixel
 * coordinates, scrolling, scissor clips, modal routing, or undo snapshots directly.
 */
public interface InspectorFormBuilder {

    @FunctionalInterface
    interface CustomBlockRenderer {
        void render(GuiGraphicsExtractor gui, Font font, int x, int y, int width, int height, int mouseX, int mouseY);
    }

    private static Component literalOrEmpty(@Nullable String text) {
        return text == null || text.isEmpty() ? Component.empty() : Component.literal(text);
    }

    /** Adds a bold yellow section divider header. */
    InspectorFormBuilder section(Component title);

    /** Convenience overload for literal section titles. */
    default InspectorFormBuilder section(String title) {
        return section(literalOrEmpty(title));
    }

    /** Adds an inline tinted information, warning, or error banner. */
    InspectorFormBuilder infoBox(Component message, ValidationSeverity severity);

    /** Convenience overload for literal info box messages. */
    default InspectorFormBuilder infoBox(String message, ValidationSeverity severity) {
        return infoBox(literalOrEmpty(message), severity);
    }

    /** Adds a single-line text input backed by {@code targetObj[jsonKey]} with a modal popup edit icon. */
    InspectorFormBuilder textField(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            String hint,
            int maxLen,
            String defaultValue
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder textField(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            String hint,
            int maxLen,
            String defaultValue
    ) {
        return textField(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), hint, maxLen, defaultValue);
    }

    /** Adds a generic text field driven by custom getter/setter callbacks (used for non-JSON fields like metadata). */
    InspectorFormBuilder textField(
            String fieldId,
            Component label,
            Component tooltip,
            String currentValue,
            String hint,
            int maxLen,
            Supplier<List<DesignerSuggestion>> suggestions,
            Consumer<String> onChanged
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder textField(
            String fieldId,
            String label,
            @Nullable String tooltip,
            String currentValue,
            String hint,
            int maxLen,
            Supplier<List<DesignerSuggestion>> suggestions,
            Consumer<String> onChanged
    ) {
        return textField(fieldId, literalOrEmpty(label), literalOrEmpty(tooltip), currentValue, hint, maxLen, suggestions, onChanged);
    }

    /** Adds a searchable registry-backed picker (items, blocks, entities, sounds, attributes, mob effects, etc.). */
    InspectorFormBuilder registryPicker(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            ResourceKey<? extends Registry<?>> registryKey,
            boolean allowTags,
            String defaultValue
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder registryPicker(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            ResourceKey<? extends Registry<?>> registryKey,
            boolean allowTags,
            String defaultValue
    ) {
        return registryPicker(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), registryKey, allowTags, defaultValue);
    }

    /** Adds a curated dropdown selector backed by {@code targetObj[jsonKey]}. */
    InspectorFormBuilder enumDropdown(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            List<String> options,
            String defaultValue
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder enumDropdown(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            List<String> options,
            String defaultValue
    ) {
        return enumDropdown(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), options, defaultValue);
    }

    /** Adds a curated dropdown selector driven by custom callbacks. */
    InspectorFormBuilder enumDropdown(
            String fieldId,
            Component label,
            Component tooltip,
            String currentValue,
            List<String> options,
            Consumer<String> onSelected
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder enumDropdown(
            String fieldId,
            String label,
            @Nullable String tooltip,
            String currentValue,
            List<String> options,
            Consumer<String> onSelected
    ) {
        return enumDropdown(fieldId, literalOrEmpty(label), literalOrEmpty(tooltip), currentValue, options, onSelected);
    }

    /** Adds a vanilla toggle button ({@code Enabled} / {@code Disabled}) backed by {@code targetObj[jsonKey]}. */
    InspectorFormBuilder boolToggle(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            boolean defaultValue
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder boolToggle(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            boolean defaultValue
    ) {
        return boolToggle(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), defaultValue);
    }

    /** Adds a vanilla toggle button driven by custom callbacks. */
    InspectorFormBuilder boolToggle(
            String fieldId,
            Component label,
            Component tooltip,
            boolean currentValue,
            String onLabel,
            String offLabel,
            Consumer<Boolean> onChanged
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder boolToggle(
            String fieldId,
            String label,
            @Nullable String tooltip,
            boolean currentValue,
            String onLabel,
            String offLabel,
            Consumer<Boolean> onChanged
    ) {
        return boolToggle(fieldId, literalOrEmpty(label), literalOrEmpty(tooltip), currentValue, onLabel, offLabel, onChanged);
    }

    /** Adds a bounded integer slider (with inline EditBox toggle and +/- steppers) backed by {@code targetObj[jsonKey]}. */
    InspectorFormBuilder boundedInt(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            int sliderMin,
            int sliderMax,
            int hardMin,
            int hardMax,
            int defaultValue
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder boundedInt(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            int sliderMin,
            int sliderMax,
            int hardMin,
            int hardMax,
            int defaultValue
    ) {
        return boundedInt(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), sliderMin, sliderMax, hardMin, hardMax, defaultValue);
    }

    /** Adds a bounded integer slider driven by custom callbacks. */
    InspectorFormBuilder boundedInt(
            String fieldId,
            Component label,
            Component tooltip,
            int currentValue,
            int sliderMin,
            int sliderMax,
            int hardMin,
            int hardMax,
            IntConsumer onChanged
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder boundedInt(
            String fieldId,
            String label,
            @Nullable String tooltip,
            int currentValue,
            int sliderMin,
            int sliderMax,
            int hardMin,
            int hardMax,
            IntConsumer onChanged
    ) {
        return boundedInt(fieldId, literalOrEmpty(label), literalOrEmpty(tooltip), currentValue, sliderMin, sliderMax, hardMin, hardMax, onChanged);
    }

    /** Adds a floating-point numeric input backed by {@code targetObj[jsonKey]}. */
    InspectorFormBuilder numberField(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            double min,
            double max,
            double defaultValue
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder numberField(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            double min,
            double max,
            double defaultValue
    ) {
        return numberField(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), min, max, defaultValue);
    }

    /** Adds a floating-point numeric input driven by custom callbacks. */
    InspectorFormBuilder numberField(
            String fieldId,
            Component label,
            Component tooltip,
            double currentValue,
            double min,
            double max,
            DoubleConsumer onChanged
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder numberField(
            String fieldId,
            String label,
            @Nullable String tooltip,
            double currentValue,
            double min,
            double max,
            DoubleConsumer onChanged
    ) {
        return numberField(fieldId, literalOrEmpty(label), literalOrEmpty(tooltip), currentValue, min, max, onChanged);
    }

    /** Adds a string-list button opening {@code StringListModal} backed by a JSON string array. */
    InspectorFormBuilder stringList(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            String addHint,
            Supplier<List<DesignerSuggestion>> suggestions
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder stringList(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            String addHint,
            Supplier<List<DesignerSuggestion>> suggestions
    ) {
        return stringList(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), addHint, suggestions);
    }

    /** Adds a string-list button driven by custom callbacks. */
    InspectorFormBuilder stringList(
            String fieldId,
            Component label,
            Component tooltip,
            List<String> currentItems,
            String addHint,
            Supplier<List<DesignerSuggestion>> suggestions,
            Consumer<List<String>> onChanged
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder stringList(
            String fieldId,
            String label,
            @Nullable String tooltip,
            List<String> currentItems,
            String addHint,
            Supplier<List<DesignerSuggestion>> suggestions,
            Consumer<List<String>> onChanged
    ) {
        return stringList(fieldId, literalOrEmpty(label), literalOrEmpty(tooltip), currentItems, addHint, suggestions, onChanged);
    }

    /**
     * Adds a {@code LevelBasedValue} summary card row that drills down into the
     * dedicated right-pane LBV inspector when clicked.
     */
    InspectorFormBuilder levelBasedValue(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            double defaultConstant
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder levelBasedValue(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            double defaultConstant
    ) {
        return levelBasedValue(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), defaultConstant);
    }

    /**
     * Adds a {@code LevelBasedValue} summary card backed by custom getter/setter callbacks.
     */
    InspectorFormBuilder levelBasedValue(
            String fieldId,
            Component label,
            Component tooltip,
            Supplier<JsonElement> getter,
            Consumer<JsonElement> setter
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder levelBasedValue(
            String fieldId,
            String label,
            @Nullable String tooltip,
            Supplier<JsonElement> getter,
            Consumer<JsonElement> setter
    ) {
        return levelBasedValue(fieldId, literalOrEmpty(label), literalOrEmpty(tooltip), getter, setter);
    }

    /** Adds a curated {@code FloatProvider} summary &amp; drill-down row. */
    InspectorFormBuilder floatProvider(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip,
            float defaultConstant
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder floatProvider(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip,
            float defaultConstant
    ) {
        return floatProvider(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip), defaultConstant);
    }

    /** Adds a curated {@code SpatialVector} (X, Y, Z + coordinate space) editor block. */
    InspectorFormBuilder spatialVector(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder spatialVector(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip
    ) {
        return spatialVector(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip));
    }

    /**
     * Adds a curated {@code LootItemCondition} ("Requirements") card list with
     * preset picker, per-condition drill-down, and Raw JSON fallback.
     */
    InspectorFormBuilder requirements(
            JsonObject targetObj,
            String jsonKey,
            Component label,
            Component tooltip
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder requirements(
            JsonObject targetObj,
            String jsonKey,
            String label,
            @Nullable String tooltip
    ) {
        return requirements(targetObj, jsonKey, literalOrEmpty(label), literalOrEmpty(tooltip));
    }

    /** Adds a clean overview card list of child nodes (each clickable to drill down, with reorder/duplicate/delete). */
    InspectorFormBuilder childCardList(
            Component sectionTitle,
            List<ChildNodeSpec> children,
            String addButtonLabel,
            Runnable onAdd
    );

    /** Convenience overload accepting a literal section title. */
    default InspectorFormBuilder childCardList(
            String sectionTitle,
            List<ChildNodeSpec> children,
            String addButtonLabel,
            Runnable onAdd
    ) {
        return childCardList(literalOrEmpty(sectionTitle), children, addButtonLabel, onAdd);
    }

    /** Adds a full-width or right-column action button (e.g. {@code "Open in 3D Spell Field Designer ↗"}). */
    InspectorFormBuilder actionButton(
            Component label,
            Component buttonText,
            Component tooltip,
            Runnable onClick
    );

    /** Convenience overload accepting literal label, button text, and optional tooltip strings. */
    default InspectorFormBuilder actionButton(
            String label,
            String buttonText,
            @Nullable String tooltip,
            Runnable onClick
    ) {
        return actionButton(literalOrEmpty(label), literalOrEmpty(buttonText), literalOrEmpty(tooltip), onClick);
    }

    /** Adds an interactive preview slider row (e.g. Live Cost Preview or Level Preview). */
    InspectorFormBuilder previewSlider(
            String sliderId,
            Component label,
            Component tooltip,
            int min,
            int max,
            Supplier<Integer> currentSupplier,
            IntConsumer onChanged,
            IntFunction<String> labelFormatter
    );

    /** Convenience overload accepting literal label and optional tooltip strings. */
    default InspectorFormBuilder previewSlider(
            String sliderId,
            String label,
            @Nullable String tooltip,
            int min,
            int max,
            Supplier<Integer> currentSupplier,
            IntConsumer onChanged,
            IntFunction<String> labelFormatter
    ) {
        return previewSlider(sliderId, literalOrEmpty(label), literalOrEmpty(tooltip), min, max, currentSupplier, onChanged, labelFormatter);
    }

    /** Escape hatch for custom visual blocks inside the right pane. */
    InspectorFormBuilder customBlock(int height, CustomBlockRenderer renderer);
}
