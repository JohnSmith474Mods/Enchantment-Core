package johnsmith.enchantmentcore.api.client.designer;

import java.util.function.Consumer;

import com.google.gson.JsonElement;

import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ItemLike;

/**
 * Describes a child entry shown both inside the left Outline Tree and as an overview card
 * inside its parent's right-pane inspector.
 */
public record ChildNodeSpec(
        String id,
        Component label,
        String summary,
        EditorIcon icon,
        ValidationSeverity severity,
        String badgeText,
        JsonElement jsonElement,
        Runnable onSelect,
        Runnable onMoveUp,
        Runnable onMoveDown,
        Runnable onDuplicate,
        Runnable onDelete,
        Consumer<InspectorFormBuilder> inlineDetailBuilder
) {
    public static Builder builder(String id, Component label) {
        return new Builder(id, label);
    }

    public static Builder builder(String id, String label) {
        return new Builder(id, label != null ? Component.literal(label) : Component.empty());
    }

    public static final class Builder {
        private final String id;
        private final Component label;
        private String summary = "";
        private EditorIcon icon = EditorIcon.EMPTY;
        private ValidationSeverity severity = null;
        private String badgeText = "";
        private JsonElement jsonElement = null;
        private Runnable onSelect = null;
        private Runnable onMoveUp = null;
        private Runnable onMoveDown = null;
        private Runnable onDuplicate = null;
        private Runnable onDelete = null;
        private Consumer<InspectorFormBuilder> inlineDetailBuilder = null;

        private Builder(String id, Component label) {
            this.id = id;
            this.label = label;
        }

        public Builder summary(String summary) {
            this.summary = summary != null ? summary : "";
            return this;
        }

        public Builder icon(EditorIcon icon) {
            this.icon = icon != null ? icon : EditorIcon.EMPTY;
            return this;
        }

        public Builder icon(ItemLike item) {
            this.icon = item != null ? EditorIcon.ofItem(item) : EditorIcon.EMPTY;
            return this;
        }

        public Builder severity(ValidationSeverity severity) {
            this.severity = severity;
            return this;
        }

        public Builder badge(String badgeText) {
            this.badgeText = badgeText != null ? badgeText : "";
            return this;
        }

        public Builder json(JsonElement element) {
            this.jsonElement = element;
            return this;
        }

        public Builder onSelect(Runnable onSelect) {
            this.onSelect = onSelect;
            return this;
        }

        public Builder onMoveUp(Runnable onMoveUp) {
            this.onMoveUp = onMoveUp;
            return this;
        }

        public Builder onMoveDown(Runnable onMoveDown) {
            this.onMoveDown = onMoveDown;
            return this;
        }

        public Builder onDuplicate(Runnable onDuplicate) {
            this.onDuplicate = onDuplicate;
            return this;
        }

        public Builder onDelete(Runnable onDelete) {
            this.onDelete = onDelete;
            return this;
        }

        public Builder detailBuilder(Consumer<InspectorFormBuilder> builder) {
            this.inlineDetailBuilder = builder;
            return this;
        }

        public ChildNodeSpec build() {
            return new ChildNodeSpec(
                    this.id,
                    this.label,
                    this.summary,
                    this.icon,
                    this.severity,
                    this.badgeText,
                    this.jsonElement,
                    this.onSelect,
                    this.onMoveUp,
                    this.onMoveDown,
                    this.onDuplicate,
                    this.onDelete,
                    this.inlineDetailBuilder
            );
        }
    }
}
