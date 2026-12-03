package johnsmith.enchantmentcore.api.client.designer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ItemLike;

import org.jetbrains.annotations.Nullable;

/**
 * Curated editor descriptor registered in {@link DesignerRegistry} for an enchantment effect component,
 * entity/location/value effect, loot condition, spell field effect, shape, or distance scaling function.
 */
public record NodeEditorSpec(
        Component displayName,
        Component description,
        EditorIcon icon,
        DesignerCategory category,
        Supplier<JsonElement> defaultJsonFactory,
        Function<JsonElement, String> summaryFormatter,
        Function<EditorContext, List<ChildNodeSpec>> childExtractor,
        BiConsumer<EditorContext, InspectorFormBuilder> editor
) {
    public NodeEditorSpec {
        displayName = displayName != null ? displayName : Component.empty();
        description = description != null ? description : Component.empty();
        category = category != null ? category : DesignerCategory.MODDED;
        icon = icon != null ? icon : category.defaultIcon();
        defaultJsonFactory = defaultJsonFactory != null ? defaultJsonFactory : JsonObject::new;
        summaryFormatter = summaryFormatter != null ? summaryFormatter : el -> "";
        childExtractor = childExtractor != null ? childExtractor : ctx -> List.of();
        editor = editor != null ? editor : (ctx, form) -> {};
    }

    public static Builder builder(Component displayName) {
        return new Builder(displayName);
    }

    public static Builder builder(String displayName) {
        return new Builder(Component.literal(displayName));
    }

    public static final class Builder {
        private final Component displayName;
        private Component description = Component.empty();
        private @Nullable EditorIcon icon = null;
        private DesignerCategory category = DesignerCategory.MODDED;
        private Supplier<JsonElement> defaultJsonFactory = JsonObject::new;
        private Function<JsonElement, String> summaryFormatter = el -> "";
        private Function<EditorContext, List<ChildNodeSpec>> childExtractor = ctx -> List.of();
        private BiConsumer<EditorContext, InspectorFormBuilder> editor = (ctx, form) -> {};

        private Builder(Component displayName) {
            this.displayName = displayName;
        }

        public Builder description(Component description) {
            this.description = description != null ? description : Component.empty();
            return this;
        }

        public Builder description(String description) {
            this.description = description != null ? Component.literal(description) : Component.empty();
            return this;
        }

        /**
         * Configures a custom {@link EditorIcon}. Omit this call (or pass {@code null}) to fall back
         * to {@link DesignerCategory#defaultIcon()}.
         */
        public Builder icon(EditorIcon icon) {
            this.icon = icon;
            return this;
        }

        /**
         * Configures an {@link ItemLike} (item, block, deferred holder, or lazy {@code () -> Items.FOO})
         * as this editor's 16x16 icon.
         */
        public Builder icon(ItemLike item) {
            this.icon = item != null ? EditorIcon.ofItem(item) : null;
            return this;
        }

        public Builder category(DesignerCategory category) {
            this.category = category != null ? category : DesignerCategory.MODDED;
            return this;
        }

        public Builder defaultJson(Supplier<JsonElement> factory) {
            this.defaultJsonFactory = factory != null ? factory : JsonObject::new;
            return this;
        }

        public Builder summary(Function<JsonElement, String> formatter) {
            this.summaryFormatter = formatter != null ? formatter : el -> "";
            return this;
        }

        public Builder children(Function<EditorContext, List<ChildNodeSpec>> extractor) {
            this.childExtractor = extractor != null ? extractor : ctx -> List.of();
            return this;
        }

        public Builder editor(BiConsumer<EditorContext, InspectorFormBuilder> editor) {
            this.editor = editor != null ? editor : (ctx, form) -> {};
            return this;
        }

        public NodeEditorSpec build() {
            EditorIcon resolvedIcon = this.icon != null ? this.icon : this.category.defaultIcon();
            return new NodeEditorSpec(
                    this.displayName,
                    this.description,
                    resolvedIcon,
                    this.category,
                    this.defaultJsonFactory,
                    this.summaryFormatter,
                    this.childExtractor,
                    this.editor
            );
        }
    }
}
