package johnsmith.enchantmentcore.client.gui.designer.shell;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;

/**
 * Hierarchical node displayed in the left {@link OutlineTreeWidget} of any {@link DesignerShellScreen}.
 * Supports arbitrary nesting depth, semantic 16x16 icons, search tags, error propagation, and
 * contextual Edit menu actions (Reset, Duplicate, Delete).
 */
public final class OutlineNode {

    private final String path;
    private final String id;
    private final String label;
    private final String subtitle;
    private final EditorIcon icon;
    private final int accentColor;
    private final String badgeText;
    private final ValidationSeverity ownSeverity;
    private final Set<String> searchTags;
    private final String groupTag;
    private final List<OutlineNode> children;
    private final Runnable onReset;
    private final Runnable onDuplicate;
    private final Runnable onDelete;
    private final Runnable onIconAction;
    private final Object payload;

    private OutlineNode(Builder b) {
        this.path = b.path;
        this.id = b.id;
        this.label = b.label;
        this.subtitle = b.subtitle;
        this.icon = b.icon;
        this.accentColor = b.accentColor;
        this.badgeText = b.badgeText;
        this.ownSeverity = b.ownSeverity;
        this.searchTags = Collections.unmodifiableSet(new LinkedHashSet<>(b.searchTags));
        this.groupTag = b.groupTag;
        this.children = Collections.unmodifiableList(new ArrayList<>(b.children));
        this.onReset = b.onReset;
        this.onDuplicate = b.onDuplicate;
        this.onDelete = b.onDelete;
        this.onIconAction = b.onIconAction;
        this.payload = b.payload;
    }

    public String path() { return this.path; }
    public String id() { return this.id; }
    public String label() { return this.label; }
    public String subtitle() { return this.subtitle; }
    public EditorIcon icon() { return this.icon; }
    public int accentColor() { return this.accentColor; }
    public String badgeText() { return this.badgeText; }
    public ValidationSeverity ownSeverity() { return this.ownSeverity; }
    public Set<String> searchTags() { return this.searchTags; }
    public String groupTag() { return this.groupTag; }
    public List<OutlineNode> children() { return this.children; }
    public Runnable onReset() { return this.onReset; }
    public Runnable onDuplicate() { return this.onDuplicate; }
    public Runnable onDelete() { return this.onDelete; }
    public Runnable onIconAction() { return this.onIconAction; }
    public Object payload() { return this.payload; }

    /**
     * Computes the worst {@link ValidationSeverity} across this node and all of its descendants,
     * allowing collapsed parent nodes to display an error/warning badge.
     */
    public ValidationSeverity aggregateSeverity() {
        ValidationSeverity worst = this.ownSeverity;
        for (OutlineNode child : this.children) {
            worst = ValidationSeverity.worst(worst, child.aggregateSeverity());
            if (worst == ValidationSeverity.ERROR) return worst;
        }
        return worst;
    }

    /**
     * Checks whether this node matches the parsed search query tokens (plain text and {@code #tag} / {@code @tag}).
     */
    public boolean matchesQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) return true;
        String[] tokens = rawQuery.trim().toLowerCase(Locale.ROOT).split("\\s+");
        String labelLow = this.label.toLowerCase(Locale.ROOT);
        String subLow = this.subtitle.toLowerCase(Locale.ROOT);
        String idLow = this.id.toLowerCase(Locale.ROOT);
        String pathLow = this.path.toLowerCase(Locale.ROOT);
        String groupLow = this.groupTag.toLowerCase(Locale.ROOT);

        for (String tok : tokens) {
            if (tok.isEmpty()) continue;
            if (tok.startsWith("#") || tok.startsWith("@")) {
                String tag = tok.substring(1);
                if (tag.isEmpty()) continue;
                if (tag.startsWith("group:")) {
                    String g = tag.substring("group:".length());
                    if (!g.isEmpty() && !groupLow.contains(g) && !pathLow.contains(g)) {
                        return false;
                    }
                } else if (tag.startsWith("id:")) {
                    String idQ = tag.substring("id:".length());
                    if (!idQ.isEmpty() && !idLow.contains(idQ) && !pathLow.contains(idQ)) {
                        return false;
                    }
                } else if (tag.equals("errors") || tag.equals("error") || tag.equals("issues")) {
                    if (this.ownSeverity == null) return false;
                } else {
                    if (!this.searchTags.contains(tag) && !groupLow.contains(tag) && !labelLow.contains(tag)) {
                        return false;
                    }
                }
            } else {
                if (!labelLow.contains(tok) && !subLow.contains(tok) && !idLow.contains(tok) && !groupLow.contains(tok)) {
                    return false;
                }
            }
        }
        return true;
    }

    public static Builder builder(String path, String id, String label) {
        return new Builder(path, id, label);
    }

    public static final class Builder {
        private final String path;
        private final String id;
        private final String label;
        private String subtitle = "";
        private EditorIcon icon = EditorIcon.EMPTY;
        private int accentColor = DesignerTheme.LABEL_PRIMARY;
        private String badgeText = "";
        private ValidationSeverity ownSeverity = null;
        private final Set<String> searchTags = new LinkedHashSet<>();
        private String groupTag = "";
        private final List<OutlineNode> children = new ArrayList<>();
        private Runnable onReset = null;
        private Runnable onDuplicate = null;
        private Runnable onDelete = null;
        private Runnable onIconAction = null;
        private Object payload = null;

        private Builder(String path, String id, String label) {
            this.path = path;
            this.id = id;
            this.label = label != null ? label : id;
        }

        public Builder subtitle(String subtitle) {
            this.subtitle = subtitle != null ? subtitle : "";
            return this;
        }

        public Builder icon(EditorIcon icon) {
            this.icon = icon != null ? icon : EditorIcon.EMPTY;
            return this;
        }

        public Builder accentColor(int color) {
            this.accentColor = color;
            return this;
        }

        public Builder badge(String badge) {
            this.badgeText = badge != null ? badge : "";
            return this;
        }

        public Builder severity(ValidationSeverity severity) {
            this.ownSeverity = severity;
            return this;
        }

        public Builder tag(String tag) {
            if (tag != null && !tag.isBlank()) {
                this.searchTags.add(tag.toLowerCase(Locale.ROOT));
            }
            return this;
        }

        public Builder group(String group) {
            this.groupTag = group != null ? group : "";
            return this;
        }

        public Builder child(OutlineNode child) {
            if (child != null) {
                this.children.add(child);
            }
            return this;
        }

        public Builder children(List<OutlineNode> nodes) {
            if (nodes != null) {
                for (OutlineNode n : nodes) {
                    if (n != null) this.children.add(n);
                }
            }
            return this;
        }

        public Builder onReset(Runnable onReset) {
            this.onReset = onReset;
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

        public Builder onIconAction(Runnable onIconAction) {
            this.onIconAction = onIconAction;
            return this;
        }

        public Builder payload(Object payload) {
            this.payload = payload;
            return this;
        }

        public OutlineNode build() {
            return new OutlineNode(this);
        }
    }
}
