package johnsmith.enchantmentcore.client.gui.screen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Stream;

import johnsmith.enchantmentcore.Constants;
import johnsmith.enchantmentcore.api.client.designer.DesignerSuggestion;
import johnsmith.enchantmentcore.api.client.designer.EditorContext;
import johnsmith.enchantmentcore.api.client.designer.EditorIcon;
import johnsmith.enchantmentcore.api.client.designer.ValidationSeverity;
import johnsmith.enchantmentcore.api.registry.EnchantmentEffectComponents;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionFormatter;
import johnsmith.enchantmentcore.api.tooltip.DynamicDescriptionParser;
import johnsmith.enchantmentcore.api.tooltip.EnchantmentTooltipFormatter;
import johnsmith.enchantmentcore.api.tooltip.TooltipFormatterRegistry;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.AutocompletePopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.ContextMenuPopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerOverlays.SearchGuidePopover;
import johnsmith.enchantmentcore.client.gui.designer.DesignerShortcuts;
import johnsmith.enchantmentcore.client.gui.designer.DesignerTheme;
import johnsmith.enchantmentcore.client.gui.designer.shell.DesignerShellScreen;
import johnsmith.enchantmentcore.client.gui.designer.shell.InspectorFormView;
import johnsmith.enchantmentcore.client.gui.designer.shell.OutlineNode;
import johnsmith.enchantmentcore.client.gui.widget.DescriptionTextArea;
import johnsmith.enchantmentcore.config.Config;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.LevelBasedValue;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Enchantment Description Builder ({@code v2}) built on {@link DesignerShellScreen}.
 * <p>
 * Pairs a Config Overhauled Landing-Page-style left {@code Tokens} &amp; {@code Diagnostics} outline
 * (live {@code DESCRIPTION_ARGS} pointers, value modifiers, style modifiers, and validation findings)
 * with a vertically split right pane featuring a live Minecraft tooltip preview above a syntax-highlighted
 * {@link DescriptionTextArea} with {@code <}-triggered autocomplete, universal snapshot Undo/Redo, and
 * lang JSON export.
 */
public class DescriptionBuilderScreen extends DesignerShellScreen<String> {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final DateTimeFormatter FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private static final EditorIcon ICON_BOOK = EditorIcon.ofItem(Items.ENCHANTED_BOOK);
    private static final EditorIcon ICON_POINTERS = EditorIcon.ofItem(Items.NETHER_STAR);
    private static final EditorIcon ICON_VALUE = EditorIcon.ofItem(Items.PAPER);
    private static final EditorIcon ICON_ARRAY = EditorIcon.ofItem(Items.BOOK);
    private static final EditorIcon ICON_MODIFIER = EditorIcon.ofItem(Items.COMPARATOR);
    private static final EditorIcon ICON_STYLE = EditorIcon.ofItem(Items.BRUSH);
    private static final EditorIcon ICON_DEFAULT_STYLE = EditorIcon.ofItem(Items.GLOW_INK_SAC);
    private static final EditorIcon ICON_DIAG_OK = EditorIcon.ofItem(Items.EMERALD);
    private static final EditorIcon ICON_DIAG_ERROR = EditorIcon.ofItem(Items.REDSTONE_TORCH);
    private static final EditorIcon ICON_DIAG_WARN = EditorIcon.ofItem(Items.TORCH);

    private static final Map<Item, EditorIcon> MODIFIER_ICON_CACHE = new ConcurrentHashMap<>();

    private static EditorIcon resolveModifierIcon(DynamicDescriptionFormatter.ModifierMetadata meta, EditorIcon defaultIcon) {
        if (meta != null) {
            Item item = meta.resolveIcon();
            if (item != null) {
                return MODIFIER_ICON_CACHE.computeIfAbsent(item, EditorIcon::ofItem);
            }
        }
        return defaultIcon;
    }

    private static final int POPUP_BG = 0xF4161622;
    private static final int POPUP_BORDER = 0xFF7788CC;
    private static final int POPUP_ROW_H = 18;
    private static final int POPUP_MAX_VISIBLE = 7;

    private static final EnchantmentTooltipFormatter STANDARD_PREVIEW_FORMATTER = new EnchantmentTooltipFormatter() {
        private static final Identifier ID = Identifier.fromNamespaceAndPath(Constants.MOD_ID, "standard_preview");

        @Override
        public Identifier getId() {
            return ID;
        }

        @Override
        public Component getDisplayName() {
            return Component.literal("Standard Preview");
        }

        @Override
        public Optional<List<Component>> format(Holder<Enchantment> enchantment, int level, ItemStack itemStack) {
            return Optional.empty();
        }

        @Override
        public int getPriority() {
            return Integer.MIN_VALUE;
        }
    };

    private enum MentionKind {
        VAL("VAL", 0xFF55FFFF),
        ARRAY("ARR", 0xFF55DDAA),
        VALUE_MOD("MOD", 0xFF55FF55),
        STYLE_MOD("STY", 0xFFFF77FF);

        final String badge;
        final int color;

        MentionKind(String badge, int color) {
            this.badge = badge;
            this.color = color;
        }
    }

    private record MentionItem(
            MentionKind kind,
            String id,
            String displayLabel,
            String detail,
            String insertSnippet,
            int cursorBackOffset
    ) {}

    private record PaneBtnRect(int x, int y, int w, int h, String label, String tooltip, ItemStack icon, boolean enabled, Runnable onClick) {}

    private sealed interface TokenPayload {
        record InsertToken(String snippet, int backOffset, boolean wrapSelection, String actionLabel) implements TokenPayload {}
        record JumpDiagnostic(int startIndex, int endIndex, String message) implements TokenPayload {}
        record CategoryHeader() implements TokenPayload {}
    }

    private final Holder<Enchantment> enchantmentHolder;
    private final Identifier enchantmentId;
    private final Map<String, LevelBasedValue> descriptionArgs;
    private final int maxEnchantmentLevel;

    private final List<EnchantmentTooltipFormatter> formatters = new ArrayList<>();
    private final List<ItemStack> hostItems = new ArrayList<>();

    private int formatterIndex = 0;
    private int hostItemIndex = 0;
    private int testLevel = 1;
    private String draftText;
    private String baselineText;
    private boolean suppressCoalescedUndo = false;

    private DescriptionTextArea editor;

    private enum DetailSubFocus { NONE, PANE_BUTTON, EDITOR }

    // Right-pane sub-region geometry (computed in layoutRightPane)
    private int previewCardX, previewCardY, previewCardW, previewCardH;
    private int editorHeaderY;
    private int editorBoxX, editorBoxY, editorBoxW, editorBoxH;
    private int statusHintY;
    private final List<PaneBtnRect> paneButtons = new ArrayList<>();
    private DetailSubFocus detailSubFocus = DetailSubFocus.NONE;
    private int detailSubBtnIndex = 0;

    // Live cached preview & diagnostics
    private List<Component> previewLines = List.of();
    private List<DynamicDescriptionParser.Diagnostic> diagnostics = List.of();
    private double previewScroll = 0.0;

    // Floating '<' / Ctrl+Space mention popup state
    private boolean popupDismissedForTrigger = false;
    private int lastTriggerIndex = -1;
    private boolean forcePopupOpen = false;
    private List<MentionItem> filteredMentions = List.of();
    private int selectedMentionIndex = 0;
    private int mentionScrollOffset = 0;
    private int popupX, popupY, popupW, popupH;

    /**
     * Wraps a decoded draft {@link Enchantment} in a keyed {@link Holder} so formatters inspecting
     * {@link Holder#unwrapKey()}, {@link Holder#is(ResourceKey)}, {@link Holder#is(Identifier)},
     * or registry tags ({@link Holder#is(TagKey)} / {@link Holder#tags()}) receive full identity
     * and tag context even when previewing unsaved drafts from the Enchantment Designer.
     *
     * @param value           The live or decoded {@link Enchantment} value.
     * @param targetId        The target enchantment {@link Identifier}.
     * @param registryBacking Optional live registry {@link Holder} used to delegate tag membership.
     * @return A keyed {@link Holder} backed by {@code value} and {@code targetId}.
     */
    public static Holder<Enchantment> createPreviewHolder(
            Enchantment value,
            Identifier targetId,
            Holder<Enchantment> registryBacking
    ) {
        if (value == null) {
            throw new IllegalArgumentException("Preview enchantment value must not be null");
        }
        if (targetId == null || "unknown".equals(targetId.getNamespace())) {
            return Holder.direct(value);
        }
        ResourceKey<Enchantment> key = ResourceKey.create(Registries.ENCHANTMENT, targetId);
        return new KeyedPreviewHolder(key, value, registryBacking);
    }

    private static Holder<Enchantment> ensureKeyedHolder(Holder<Enchantment> holder, Identifier explicitId) {
        if (holder == null || holder.unwrapKey().isPresent()
                || explicitId == null || "unknown".equals(explicitId.getNamespace())) {
            return holder;
        }
        Holder<Enchantment> registryBacking = lookupLiveEnchantmentHolder(explicitId);
        return createPreviewHolder(holder.value(), explicitId, registryBacking);
    }

    private static Holder<Enchantment> lookupLiveEnchantmentHolder(Identifier id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        RegistryAccess ra = null;
        if (mc.level != null) {
            ra = mc.level.registryAccess();
        } else if (mc.getConnection() != null) {
            ra = mc.getConnection().registryAccess();
        }
        if (ra == null) return null;
        return ra.lookup(Registries.ENCHANTMENT)
                .flatMap(reg -> reg.get(ResourceKey.create(Registries.ENCHANTMENT, id)))
                .orElse(null);
    }

    private static final HolderOwner<Enchantment> PREVIEW_HOLDER_OWNER = new HolderOwner<>() {};

    private static final class KeyedPreviewHolder extends Holder.Reference<Enchantment> {
        private final ResourceKey<Enchantment> key;
        private final Enchantment value;
        private final Holder<Enchantment> registryBacking;

        private KeyedPreviewHolder(ResourceKey<Enchantment> key, Enchantment value, Holder<Enchantment> registryBacking) {
            super(Type.STAND_ALONE, PREVIEW_HOLDER_OWNER, key, value);
            this.key = key;
            this.value = value;
            this.registryBacking = registryBacking;
        }

        @Override
        public ResourceKey<Enchantment> key() {
            return this.key;
        }

        @Override
        public Enchantment value() {
            return this.value;
        }

        @Override
        public boolean isBound() {
            return true;
        }

        @Override
        public boolean is(Identifier id) {
            return this.key.identifier().equals(id);
        }

        @Override
        public boolean is(ResourceKey<Enchantment> resourceKey) {
            return this.key.equals(resourceKey);
        }

        @Override
        public boolean is(Predicate<ResourceKey<Enchantment>> predicate) {
            return predicate.test(this.key);
        }

        @Override
        public boolean is(TagKey<Enchantment> tagKey) {
            return this.registryBacking != null && this.registryBacking.is(tagKey);
        }

        @Override
        public boolean is(Holder<Enchantment> holder) {
            return holder == this
                    || (this.registryBacking != null && this.registryBacking.is(holder))
                    || holder.is(this.key);
        }

        @Override
        public Stream<TagKey<Enchantment>> tags() {
            return this.registryBacking != null ? this.registryBacking.tags() : Stream.empty();
        }

        @Override
        public Either<ResourceKey<Enchantment>, Enchantment> unwrap() {
            return Either.left(this.key);
        }

        @Override
        public Optional<ResourceKey<Enchantment>> unwrapKey() {
            return Optional.of(this.key);
        }

        @Override
        public Kind kind() {
            return Kind.REFERENCE;
        }

        @Override
        public boolean canSerializeIn(HolderOwner<Enchantment> owner) {
            return this.registryBacking != null && this.registryBacking.canSerializeIn(owner);
        }

        @Override
        public boolean areComponentsBound() {
            return this.registryBacking == null || this.registryBacking.areComponentsBound();
        }

        @Override
        public DataComponentMap components() {
            return this.registryBacking != null ? this.registryBacking.components() : DataComponentMap.EMPTY;
        }

        @Override
        public String toString() {
            return "KeyedPreviewHolder{" + this.key + "=" + this.value + "}";
        }
    }

    public DescriptionBuilderScreen(Holder<Enchantment> enchantmentHolder) {
        this(null, null, enchantmentHolder);
    }

    public DescriptionBuilderScreen(Screen parent, Identifier explicitId, Holder<Enchantment> enchantmentHolder) {
        super(
                Component.literal("Description Builder"),
                parent,
                s -> s != null ? s : "",
                "",
                "pointers"
        );
        this.enchantmentId = explicitId != null
                ? explicitId
                : enchantmentHolder.unwrapKey()
                .map(k -> k.identifier())
                .orElse(Identifier.fromNamespaceAndPath("unknown", "unknown"));
        this.enchantmentHolder = ensureKeyedHolder(enchantmentHolder, this.enchantmentId);

        Map<String, LevelBasedValue> rawArgs = this.enchantmentHolder.value().effects().get(EnchantmentEffectComponents.DESCRIPTION_ARGS);
        this.descriptionArgs = rawArgs != null ? new LinkedHashMap<>(rawArgs) : Map.of();
        this.maxEnchantmentLevel = Math.max(1, this.enchantmentHolder.value().getMaxLevel());

        populateFormatters();
        populateHostItems();
        this.draftText = loadExistingTranslation();
        this.baselineText = this.draftText;
        this.undoHistory.reset(this.draftText, "pointers");
        refreshLiveState(false);
    }

    // -------------------------------------------------------------------------
    // Formatter / Host Item / Translation Key Setup
    // -------------------------------------------------------------------------

    private void populateFormatters() {
        this.formatters.clear();
        List<EnchantmentTooltipFormatter> registered = TooltipFormatterRegistry.getFormatters();
        this.formatters.addAll(registered);
        this.formatters.add(STANDARD_PREVIEW_FORMATTER);

        this.formatterIndex = this.formatters.size() - 1;
        for (int i = 0; i < registered.size(); i++) {
            EnchantmentTooltipFormatter fmt = registered.get(i);
            if (fmt.isEnabled() && !fmt.getId().equals(Identifier.fromNamespaceAndPath(Constants.MOD_ID, "debug"))) {
                this.formatterIndex = i;
                break;
            }
        }
    }

    private void populateHostItems() {
        this.hostItems.clear();
        Set<Item> seen = new LinkedHashSet<>();
        for (Holder<Item> itemHolder : this.enchantmentHolder.value().definition().supportedItems()) {
            Item item = itemHolder.value();
            if (seen.add(item)) {
                this.hostItems.add(item.getDefaultInstance());
                if (this.hostItems.size() >= 10) break;
            }
        }
        if (seen.add(Items.ENCHANTED_BOOK)) {
            this.hostItems.add(Items.ENCHANTED_BOOK.getDefaultInstance());
        }
        if (this.hostItems.isEmpty()) {
            this.hostItems.add(Items.ENCHANTED_BOOK.getDefaultInstance());
        }
    }

    private EnchantmentTooltipFormatter activeFormatter() {
        return this.formatters.get(Mth.clamp(this.formatterIndex, 0, this.formatters.size() - 1));
    }

    private ItemStack activeHostItem() {
        return this.hostItems.get(Mth.clamp(this.hostItemIndex, 0, this.hostItems.size() - 1));
    }

    private String activeTranslationKey() {
        EnchantmentTooltipFormatter formatter = this.activeFormatter();
        String key = formatter.getDescriptionKey(this.enchantmentHolder);
        if ((key == null || key.contains(".unknown."))
                && this.enchantmentId != null
                && !"unknown".equals(this.enchantmentId.getNamespace())) {
            key = formatter.getDescriptionKey(this.enchantmentId);
        }
        return key != null ? key : "enchantment.unknown.enchantment_core.description";
    }

    private String loadExistingTranslation() {
        String key = activeTranslationKey();
        Language lang = Language.getInstance();
        if (!lang.has(key)) {
            return "";
        }
        String raw = lang.getOrDefault(key);
        return raw != null ? raw.replace("\r\n", "\n").replace('\r', '\n') : "";
    }

    private String resolveEnchantmentName() {
        String desc = this.enchantmentHolder.value().description().getString();
        if (desc != null && !desc.isBlank()) {
            return desc;
        }
        return this.enchantmentId.getPath();
    }

    // -------------------------------------------------------------------------
    // DesignerShellScreen Contract
    // -------------------------------------------------------------------------

    @Override
    protected String getDraftState() {
        return this.draftText;
    }

    @Override
    protected void applyDraftState(String snapshot) {
        this.draftText = snapshot != null ? snapshot : "";
        this.dirty = !this.draftText.equals(this.baselineText);
        if (this.editor != null) {
            this.editor.setValueSilently(this.draftText);
        }
        refreshLiveState(true);
    }

    @Override
    protected String getOutlineTitle() {
        return "Tokens";
    }

    @Override
    protected String getDefaultOutlinePath() {
        return "pointers";
    }

    @Override
    protected String getHeaderTitle() {
        return resolveEnchantmentName() + " — Description";
    }

    @Override
    protected String getHeaderIdLine() {
        return activeTranslationKey();
    }

    @Override
    protected String getHeaderSummaryLine() {
        int ptrs = this.descriptionArgs.size();
        return "Formatter: " + activeFormatter().getDisplayName().getString()
                + "  •  Host: " + activeHostItem().getHoverName().getString()
                + "  •  Lv " + this.testLevel + "/" + this.maxEnchantmentLevel
                + "  •  " + ptrs + (ptrs == 1 ? " pointer" : " pointers");
    }

    @Override
    protected EditorIcon getHeaderIcon() {
        return ICON_BOOK;
    }

    @Override
    protected ValidationSeverity getHeaderValidationSeverity() {
        boolean hasWarn = false;
        for (DynamicDescriptionParser.Diagnostic d : this.diagnostics) {
            if (d.severity() == DynamicDescriptionParser.DiagnosticSeverity.ERROR) return ValidationSeverity.ERROR;
            hasWarn = true;
        }
        return hasWarn ? ValidationSeverity.WARNING : null;
    }

    @Override
    protected String getHeaderValidationPillText() {
        int errors = 0, warnings = 0;
        for (DynamicDescriptionParser.Diagnostic d : this.diagnostics) {
            if (d.severity() == DynamicDescriptionParser.DiagnosticSeverity.ERROR) errors++;
            else warnings++;
        }
        if (errors > 0) return "✖ " + errors + (errors == 1 ? " error" : " errors");
        if (warnings > 0) return "⚠ " + warnings + (warnings == 1 ? " warning" : " warnings");
        return "✔ Valid";
    }

    @Override
    protected void onValidationPillClicked() {
        if (this.diagnostics.isEmpty()) {
            showStatus("Description template has no syntax or pointer errors!", ValidationSeverity.INFO);
            return;
        }
        jumpToDiagnostic(this.diagnostics.get(0));
    }

    @Override
    protected int getActiveMaxLevel() {
        return this.maxEnchantmentLevel;
    }

    @Override
    protected Identifier getActiveTargetId() {
        return this.enchantmentId;
    }

    @Override
    protected Set<String> getExistingPointerIds() {
        return this.descriptionArgs.keySet();
    }

    @Override
    protected List<SearchGuidePopover.GuideEntry> buildSearchGuideEntries() {
        return List.of(
                new SearchGuidePopover.GuideEntry("#errors", "Show diagnostic errors & warnings"),
                new SearchGuidePopover.GuideEntry("#group:pointers", "Live DESCRIPTION_ARGS pointers"),
                new SearchGuidePopover.GuideEntry("#group:modifiers", "Value modifiers (<percent>, <round>, ...)"),
                new SearchGuidePopover.GuideEntry("#group:styles", "Style modifiers (<rgb>, <obf>, ...)"),
                new SearchGuidePopover.GuideEntry("#group:diagnostics", "Validation diagnostics")
        );
    }

    @Override
    protected List<ContextMenuPopover.MenuItem> buildFileMenuItems() {
        return List.of(
                ContextMenuPopover.MenuItem.of("Save (Merge description_keys)", DesignerShortcuts.label(Config.KEY_QUICK_SAVE), this::mergeIntoDescriptionKeys),
                ContextMenuPopover.MenuItem.of("Export Timestamped Lang JSON", "", this::exportTimestampedJson),
                ContextMenuPopover.MenuItem.of("Copy JSON Entry", "", this::copyJsonEntry),
                ContextMenuPopover.MenuItem.of("Copy Template Text", "", this::copyTemplateText),
                ContextMenuPopover.MenuItem.sep(),
                ContextMenuPopover.MenuItem.of("Open Exports Folder", "", this::openExportsFolder),
                ContextMenuPopover.MenuItem.sep(),
                ContextMenuPopover.MenuItem.danger("Reload Formatter Translation", this::reloadExistingTranslation)
        );
    }

    @Override
    protected boolean onQuickSave() {
        return mergeIntoDescriptionKeys();
    }

    @Override
    protected List<FooterButtonSpec> buildFooterButtons() {
        return List.of(
                new FooterButtonSpec("Merge Lang Key", 136, false, this::mergeIntoDescriptionKeys),
                new FooterButtonSpec("Done", 136, true, this::onClose)
        );
    }

    @Override
    protected boolean usesCustomDetailPane() {
        return true;
    }

    @Override
    protected boolean hasFocusedDetailTextInput() {
        return this.editor != null && this.editor.isFocused();
    }

    @Override
    protected void populateInspectorForNode(OutlineNode node, InspectorFormView view, EditorContext ctx) {
        // Right pane uses custom vertical split (Live Tooltip Preview + Template Editor)
    }

    // -------------------------------------------------------------------------
    // Outline Tree: Pointers, Value Modifiers, Style Modifiers & Diagnostics
    // -------------------------------------------------------------------------

    @Override
    protected List<OutlineNode> buildOutlineNodes() {
        List<OutlineNode> roots = new ArrayList<>();

        // 1. Pointers (live DESCRIPTION_ARGS keys grouped into Values & Arrays)
        int ptrCount = this.descriptionArgs.size();
        OutlineNode.Builder ptrRoot = OutlineNode.builder("pointers", "pointers", "Pointers")
                .subtitle(ptrCount == 0 ? "No pointers" : ptrCount + (ptrCount == 1 ? " pointer" : " pointers"))
                .icon(ICON_POINTERS)
                .group("pointers")
                .payload(new TokenPayload.CategoryHeader());

        if (!this.descriptionArgs.isEmpty()) {
            OutlineNode.Builder valuesGroup = OutlineNode.builder("pointers/values", "values", "Values")
                    .subtitle(ptrCount + (ptrCount == 1 ? " value" : " values"))
                    .icon(ICON_VALUE)
                    .group("pointers")
                    .tag("pointer").tag("values").tag("val")
                    .payload(new TokenPayload.CategoryHeader());

            OutlineNode.Builder arraysGroup = OutlineNode.builder("pointers/arrays", "arrays", "Arrays")
                    .subtitle(ptrCount + (ptrCount == 1 ? " array" : " arrays"))
                    .icon(ICON_ARRAY)
                    .group("pointers")
                    .tag("pointer").tag("arrays").tag("array")
                    .payload(new TokenPayload.CategoryHeader());

            for (Map.Entry<String, LevelBasedValue> entry : this.descriptionArgs.entrySet()) {
                String key = entry.getKey();
                LevelBasedValue lbv = entry.getValue();
                String singleVal = DynamicDescriptionParser.formatNumber(lbv.calculate(this.testLevel));

                String valPath = "pointers/values/" + key;
                TokenPayload.InsertToken valPayload = new TokenPayload.InsertToken(
                        "<val:" + key + ">", 0, false, "Insert <val:" + key + ">");
                valuesGroup.child(OutlineNode.builder(valPath, "val:" + key, "<val:" + key + ">")
                        .subtitle("Lv " + this.testLevel + " = " + singleVal)
                        .icon(ICON_VALUE)
                        .group("pointers")
                        .tag("pointer").tag("val").tag(key)
                        .payload(valPayload)
                        .onIconAction(() -> insertToken(valPayload, valPath))
                        .build());

                StringBuilder arr = new StringBuilder("[");
                for (int lvl = 1; lvl <= this.maxEnchantmentLevel; lvl++) {
                    arr.append(DynamicDescriptionParser.formatNumber(lbv.calculate(lvl)));
                    if (lvl < this.maxEnchantmentLevel) arr.append(", ");
                }
                arr.append("]");

                String arrPath = "pointers/arrays/" + key;
                TokenPayload.InsertToken arrPayload = new TokenPayload.InsertToken(
                        "<array:" + key + ">", 0, false, "Insert <array:" + key + ">");
                arraysGroup.child(OutlineNode.builder(arrPath, "array:" + key, "<array:" + key + ">")
                        .subtitle(arr.toString())
                        .icon(ICON_ARRAY)
                        .group("pointers")
                        .tag("pointer").tag("array").tag(key)
                        .payload(arrPayload)
                        .onIconAction(() -> insertToken(arrPayload, arrPath))
                        .build());
            }

            ptrRoot.child(valuesGroup.build());
            ptrRoot.child(arraysGroup.build());
        }
        roots.add(ptrRoot.build());

        // 2. Value Modifiers
        Map<String, DynamicDescriptionFormatter.ModifierMetadata> valMods = DynamicDescriptionFormatter.getValueModifierMetadata();
        OutlineNode.Builder modRoot = OutlineNode.builder("modifiers", "modifiers", "Modifiers")
                .subtitle(valMods.size() + " value modifiers")
                .icon(ICON_MODIFIER)
                .group("modifiers")
                .payload(new TokenPayload.CategoryHeader());

        for (DynamicDescriptionFormatter.ModifierMetadata meta : valMods.values()) {
            String modPath = "modifiers/" + meta.name();
            TokenPayload.InsertToken modPayload = new TokenPayload.InsertToken(
                    meta.insertSnippet(), meta.cursorBackOffset(), true, "Insert " + meta.name());
            modRoot.child(OutlineNode.builder(modPath, meta.name(), meta.syntaxHint())
                    .subtitle(meta.description())
                    .icon(resolveModifierIcon(meta, ICON_MODIFIER))
                    .group("modifiers")
                    .tag("modifier").tag(meta.name())
                    .payload(modPayload)
                    .onIconAction(() -> insertToken(modPayload, modPath))
                    .build());
        }
        roots.add(modRoot.build());

        // 3. Style Modifiers (global + active formatter context styles)
        Map<String, DynamicDescriptionFormatter.ModifierMetadata> styles = new LinkedHashMap<>(DynamicDescriptionFormatter.getGlobalStyleModifierMetadata());
        styles.putAll(activeFormatter().getContextStyleMetadata());
        OutlineNode.Builder styleRoot = OutlineNode.builder("styles", "styles", "Styles")
                .subtitle(styles.size() + " style tags")
                .icon(ICON_STYLE)
                .group("styles")
                .payload(new TokenPayload.CategoryHeader());

        for (DynamicDescriptionFormatter.ModifierMetadata meta : styles.values()) {
            String stylePath = "styles/" + meta.name();
            TokenPayload.InsertToken stylePayload = new TokenPayload.InsertToken(
                    meta.insertSnippet(), meta.cursorBackOffset(), true, "Apply " + meta.name());
            styleRoot.child(OutlineNode.builder(stylePath, meta.name(), meta.syntaxHint())
                    .subtitle(meta.description())
                    .icon(resolveModifierIcon(meta, ICON_DEFAULT_STYLE))
                    .group("styles")
                    .tag("style").tag(meta.name())
                    .payload(stylePayload)
                    .onIconAction(() -> insertToken(stylePayload, stylePath))
                    .build());
        }
        roots.add(styleRoot.build());

        // 4. Diagnostics
        ValidationSeverity diagSev = getHeaderValidationSeverity();
        int diagCount = this.diagnostics.size();
        OutlineNode.Builder diagRoot = OutlineNode.builder("diagnostics", "diagnostics", "Diagnostics")
                .subtitle(diagCount == 0 ? "0 issues" : diagCount + (diagCount == 1 ? " issue" : " issues"))
                .icon(diagCount == 0 ? ICON_DIAG_OK : (diagSev == ValidationSeverity.ERROR ? ICON_DIAG_ERROR : ICON_DIAG_WARN))
                .group("diagnostics")
                .severity(diagSev)
                .payload(new TokenPayload.CategoryHeader());

        for (int i = 0; i < this.diagnostics.size(); i++) {
            DynamicDescriptionParser.Diagnostic d = this.diagnostics.get(i);
            ValidationSeverity sev = d.severity() == DynamicDescriptionParser.DiagnosticSeverity.ERROR
                    ? ValidationSeverity.ERROR : ValidationSeverity.WARNING;
            String excerpt = extractDiagnosticExcerpt(d);
            diagRoot.child(OutlineNode.builder("diagnostics/" + i, "diag_" + i, d.message())
                    .subtitle(excerpt.isEmpty() ? ("Chars " + d.startIndex() + ".." + d.endIndex()) : excerpt)
                    .icon(sev == ValidationSeverity.ERROR ? ICON_DIAG_ERROR : ICON_DIAG_WARN)
                    .group("diagnostics")
                    .tag("diagnostic").tag(sev == ValidationSeverity.ERROR ? "error" : "warning")
                    .severity(sev)
                    .payload(new TokenPayload.JumpDiagnostic(d.startIndex(), d.endIndex(), d.message()))
                    .build());
        }
        roots.add(diagRoot.build());

        return roots;
    }

    private String extractDiagnosticExcerpt(DynamicDescriptionParser.Diagnostic d) {
        if (this.draftText == null || this.draftText.isEmpty()) return "";
        int s = Mth.clamp(d.startIndex(), 0, this.draftText.length());
        int e = Mth.clamp(Math.max(s, d.endIndex()), s, this.draftText.length());
        if (s == e) return "At offset " + s;
        String token = this.draftText.substring(s, e).replace('\n', ' ');
        return "Token: " + token;
    }

    private void insertToken(TokenPayload.InsertToken ins, String path) {
        if (ins == null || this.editor == null) return;
        this.suppressCoalescedUndo = true;
        try {
            if (ins.wrapSelection()) {
                this.editor.wrapOrInsertSnippet(ins.snippet(), ins.backOffset());
            } else {
                this.editor.insertSnippet(ins.snippet(), ins.backOffset());
            }
        } finally {
            this.suppressCoalescedUndo = false;
        }
        markCustomDetailFocused();
        this.detailSubFocus = DetailSubFocus.EDITOR;
        this.editor.setFocused(true);
        this.undoHistory.push(this.draftText, path != null ? path : "pointers", ins.actionLabel());
        this.popupDismissedForTrigger = false;
        updateMentionPopup();
        announceTransient(ins.actionLabel());
    }

    @Override
    protected void onOutlineNodeSelected(OutlineNode node) {
        if (node == null || this.editor == null) return;
        if (node.payload() instanceof TokenPayload.JumpDiagnostic jd) {
            this.editor.selectRange(jd.startIndex(), jd.endIndex());
            markCustomDetailFocused();
            this.detailSubFocus = DetailSubFocus.EDITOR;
            this.editor.setFocused(true);
            showStatus(jd.message(), ValidationSeverity.WARNING);
        }
    }

    private void jumpToDiagnostic(DynamicDescriptionParser.Diagnostic d) {
        if (this.editor == null || d == null) return;
        this.editor.selectRange(d.startIndex(), d.endIndex());
        markCustomDetailFocused();
        this.detailSubFocus = DetailSubFocus.EDITOR;
        this.editor.setFocused(true);
        showStatus(d.message(), d.severity() == DynamicDescriptionParser.DiagnosticSeverity.ERROR
                ? ValidationSeverity.ERROR : ValidationSeverity.WARNING);
    }

    // -------------------------------------------------------------------------
    // Lifecycle & Right-Pane Split Layout
    // -------------------------------------------------------------------------

    @Override
    protected void init() {
        super.init();
        layoutRightPane(this.rightPaneX, this.bodyTop, this.rightPaneW, this.bodyBottom - this.bodyTop);

        String acHint = DesignerShortcuts.label(Config.KEY_TRIGGER_AUTOCOMPLETE);
        String placeholderText = acHint.isEmpty()
                ? "Type description... Use '<' for pointers & modifiers"
                : "Type description... Use '<' or " + acHint + " for pointers & modifiers";

        if (this.editor == null) {
            this.editor = new DescriptionTextArea(
                    this.font,
                    this.editorBoxX,
                    this.editorBoxY,
                    this.editorBoxW,
                    this.editorBoxH,
                    Component.literal("Enchantment Description Editor")
            );
            this.editor.setPlaceholder(Component.literal(placeholderText));
            this.editor.setValueSilently(this.draftText);
            this.editor.setOnChanged(text -> {
                this.draftText = text;
                this.dirty = !this.draftText.equals(this.baselineText);
                if (!this.suppressCoalescedUndo) {
                    String path = this.outlineTree != null ? this.outlineTree.getSelectedPath() : "pointers";
                    this.undoHistory.pushCoalesced(this.draftText, path, "Edit Description", "desc_typing");
                }
                this.popupDismissedForTrigger = false;
                refreshLiveState(true);
            });
        } else {
            this.editor.setPlaceholder(Component.literal(placeholderText));
            this.editor.setEditorBounds(this.editorBoxX, this.editorBoxY, this.editorBoxW, this.editorBoxH);
            if (!this.editor.getValue().equals(this.draftText)) {
                this.editor.setValueSilently(this.draftText);
            }
        }
        markCustomDetailFocused();
        this.detailSubFocus = DetailSubFocus.EDITOR;
        this.editor.setFocused(true);

        syncSyntaxContext();
        refreshLiveState(true);
    }

    private void layoutRightPane(int x, int y, int w, int h) {
        int innerLeft = x + 8;
        int innerW = Math.max(80, w - 16);
        int previewTop = y + 32; // Below 18px header + 1px divider
        int footerHintH = 12;
        int availH = Math.max(100, (y + h - 8 - footerHintH) - previewTop);

        // Top ~38% Preview Card (clamped so both preview & editor stay spacious)
        int previewH = Mth.clamp((int) (availH * 0.38), 66, 136);
        this.previewCardX = innerLeft;
        this.previewCardY = previewTop;
        this.previewCardW = innerW;
        this.previewCardH = previewH;

        // Divider + 18px Template Editor sub-header
        this.editorHeaderY = this.previewCardY + this.previewCardH + 8;
        this.editorBoxX = innerLeft;
        this.editorBoxY = this.editorHeaderY + 22;
        this.editorBoxW = innerW;
        this.editorBoxH = Math.max(54, (y + h - 8 - footerHintH) - this.editorBoxY);
        this.statusHintY = this.editorBoxY + this.editorBoxH + 3;
    }

    private void syncSyntaxContext() {
        if (this.editor == null) return;
        Set<String> styleMods = new HashSet<>(DynamicDescriptionFormatter.getGlobalStyleModifiers().keySet());
        styleMods.addAll(activeFormatter().getContextStyleModifiers().keySet());
        this.editor.setSyntaxContext(
                this.descriptionArgs::containsKey,
                DynamicDescriptionFormatter.getValueModifiers().keySet(),
                styleMods
        );
    }

    private void refreshLiveState(boolean updateOutlineTree) {
        EnchantmentTooltipFormatter formatter = activeFormatter();
        this.previewLines = formatter.formatPreview(this.enchantmentHolder, this.testLevel, activeHostItem(), this.draftText);
        this.diagnostics = DynamicDescriptionParser.validate(this.draftText, this.descriptionArgs, formatter.getContextStyleModifiers());
        if (updateOutlineTree && this.outlineTree != null) {
            String prevSelected = this.outlineTree.getSelectedPath();
            this.outlineTree.setRoots(buildOutlineNodes());
            if (prevSelected != null && !prevSelected.isEmpty() && this.outlineTree.findNodeByPath(prevSelected) != null) {
                this.outlineTree.setSelectedPath(prevSelected);
            }
        }
        updateMentionPopup();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.editor != null) {
            this.editor.tick();
        }
    }

    // -------------------------------------------------------------------------
    // Custom Right Pane Rendering (Vertically Split Preview + Template Editor)
    // -------------------------------------------------------------------------

    @Override
    protected void renderCustomDetailPane(GuiGraphicsExtractor gui, int x, int y, int w, int h, int mouseX, int mouseY, float partialTick) {
        layoutRightPane(x, y, w, h);
        if (this.editor != null) {
            this.editor.setEditorBounds(this.editorBoxX, this.editorBoxY, this.editorBoxW, this.editorBoxH);
        }

        int innerLeft = x + 8;
        int innerRight = x + w - 8;
        int headerY = y + 8;
        this.paneButtons.clear();

        // --- Row 1 (18px): Live Preview title + Formatter / Host / Level controls ---
        int rx = innerRight;

        // [+] level button
        int levelCap = Math.max(this.maxEnchantmentLevel, 10);
        rx -= 18;
        this.paneButtons.add(new PaneBtnRect(rx, headerY, 18, 18, "+", "Increase preview enchantment level", ItemStack.EMPTY, this.testLevel < levelCap, () -> {
            if (this.testLevel < levelCap) {
                this.testLevel++;
                refreshLiveState(true);
            }
        }));

        // Level readout badge
        String lvlStr = "Lv " + this.testLevel + "/" + this.maxEnchantmentLevel;
        int lvlW = Math.max(38, this.font.width(lvlStr) + 8);
        rx -= lvlW;
        int lvlX = rx;

        // [-] level button
        rx -= 18;
        this.paneButtons.add(new PaneBtnRect(rx, headerY, 18, 18, "-", "Decrease preview enchantment level", ItemStack.EMPTY, this.testLevel > 1, () -> {
            if (this.testLevel > 1) {
                this.testLevel--;
                refreshLiveState(true);
            }
        }));

        rx -= 4;
        // [Host ▼] picker button (compact icon + chevron)
        int hostW = 36;
        rx -= hostW;
        final int hostBtnX = rx;
        ItemStack host = activeHostItem();
        this.paneButtons.add(new PaneBtnRect(hostBtnX, headerY, hostW, 18, "▼",
                "Host item: " + host.getHoverName().getString() + " (click to change)", host, true,
                () -> openHostItemDropdown(hostBtnX, headerY, 18)));

        rx -= 3;
        // [Formatter ▼] picker button
        String fmtName = activeFormatter().getDisplayName().getString();
        int maxFmtW = Math.max(62, Math.min(110, (rx - innerLeft) - 78));
        String fmtLabel = DesignerTheme.trimToWidth(this.font, fmtName, maxFmtW - 18) + " ▼";
        int fmtW = Math.min(maxFmtW, Math.max(54, this.font.width(fmtLabel) + 12));
        rx -= fmtW;
        final int fmtBtnX = rx;
        this.paneButtons.add(new PaneBtnRect(fmtBtnX, headerY, fmtW, 18, fmtLabel,
                "Tooltip Formatter: " + fmtName + " (click to switch)", ItemStack.EMPTY, true,
                () -> openFormatterDropdown(fmtBtnX, headerY, 18)));

        // Left-aligned bold yellow title ("Preview")
        int titleRight = Math.max(innerLeft + 20, rx - 4);
        int titleTextY = headerY + 5;
        Component previewTitle = Component.literal("Preview").withStyle(ChatFormatting.BOLD, ChatFormatting.YELLOW);
        DesignerTheme.drawMarqueeText(gui, this.font, previewTitle, innerLeft, titleTextY, titleRight, titleTextY + 10,
                DesignerTheme.SECTION_HEADER_TEXT, false, true);

        // Draw level badge between [-] and [+]
        gui.fill(lvlX, headerY, lvlX + lvlW, headerY + 18, 0xA0101018);
        DesignerTheme.drawBorder(gui, lvlX, headerY, lvlW, 18, 0xFF444455);
        gui.centeredText(this.font, lvlStr, lvlX + lvlW / 2, headerY + 5, 0xFFFFFF88);

        // 1px CO divider below Preview header
        gui.fill(innerLeft, y + 28, innerRight, y + 29, DesignerTheme.CO_DIVIDER_COLOR);

        // --- Top Section: Authentic Minecraft Tooltip Preview Card ---
        renderTooltipPreviewCard(gui);

        // --- Middle Divider + Template Editor Header ---
        gui.fill(innerLeft, this.editorHeaderY - 4, innerRight, this.editorHeaderY - 3, DesignerTheme.CO_DIVIDER_COLOR);

        int exRight = innerRight;
        exRight -= 44;
        this.paneButtons.add(new PaneBtnRect(exRight, this.editorHeaderY, 44, 18, "Clear",
                "Clear template text (undoable with " + DesignerShortcuts.label(Config.KEY_UNDO) + ")", ItemStack.EMPTY, !this.draftText.isEmpty(), () -> {
            if (!this.draftText.isEmpty() && this.editor != null) {
                this.suppressCoalescedUndo = true;
                try {
                    this.editor.setValue("");
                } finally {
                    this.suppressCoalescedUndo = false;
                }
                this.undoHistory.push("", this.outlineTree != null ? this.outlineTree.getSelectedPath() : "pointers", "Clear Description");
                markCustomDetailFocused();
                this.detailSubFocus = DetailSubFocus.EDITOR;
                this.editor.setFocused(true);
                this.triggerImmediateNarration(true);
            }
        }));

        exRight -= 3;
        exRight -= 48;
        OutlineNode selectedNode = this.outlineTree != null ? this.outlineTree.findNodeByPath(this.outlineTree.getSelectedPath()) : null;
        TokenPayload.InsertToken selectedToken = (selectedNode != null && selectedNode.payload() instanceof TokenPayload.InsertToken it)
                ? it : null;
        boolean canInsert = selectedToken != null;
        String insertTip = canInsert
                ? ("Insert " + selectedNode.label() + " at cursor")
                : "Select a token in the sidebar to insert";
        final String selectedPath = selectedNode != null ? selectedNode.path() : "pointers";
        this.paneButtons.add(new PaneBtnRect(exRight, this.editorHeaderY, 48, 18, "Insert",
                insertTip, ItemStack.EMPTY, canInsert, () -> {
            if (selectedToken != null) {
                insertToken(selectedToken, selectedPath);
            }
        }));

        int editorTitleRight = Math.max(innerLeft + 24, exRight - 6);
        Component edTitle = Component.literal("Template Editor").withStyle(ChatFormatting.BOLD, ChatFormatting.YELLOW);
        DesignerTheme.drawMarqueeText(gui, this.font, edTitle, innerLeft, this.editorHeaderY + 5, editorTitleRight,
                this.editorHeaderY + 15, DesignerTheme.SECTION_HEADER_TEXT, false, true);

        // Render all pane vanilla buttons (with focus ring if active)
        PaneBtnRect focusedBtn = getFocusedPaneButton();
        for (PaneBtnRect btn : this.paneButtons) {
            boolean hover = btn.enabled() && DesignerTheme.hitTest(mouseX, mouseY, btn.x(), btn.y(), btn.w(), btn.h());
            boolean focused = focusedBtn == btn;
            int textColor = btn.enabled() ? 0xFFFFFFFF : DesignerTheme.LABEL_DISABLED;
            DesignerTheme.drawVanillaButton(gui, btn.x(), btn.y(), btn.w(), btn.h(), btn.enabled(), hover || focused);
            if (focused) {
                gui.outline(btn.x() - 1, btn.y() - 1, btn.w() + 2, btn.h() + 2, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            }
            if (!btn.icon().isEmpty()) {
                gui.item(btn.icon(), btn.x() + 2, btn.y() + 1);
                gui.text(this.font, btn.label(), btn.x() + btn.w() - 10, btn.y() + 5, textColor, true);
            } else {
                gui.centeredText(this.font, btn.label(), btn.x() + btn.w() / 2, btn.y() + 5, textColor);
            }
        }

        // --- Bottom Section: Syntax-Highlighted Multiline DescriptionTextArea ---
        if (this.editor != null) {
            this.editor.extractRenderState(gui, mouseX, mouseY, partialTick);
        }

        // Compact footer hint inside the right pane
        String hintText = this.diagnostics.isEmpty()
                ? "Type '<' or " + DesignerShortcuts.label(Config.KEY_TRIGGER_AUTOCOMPLETE)
                        + " for autocomplete  •  Click icon arrow or Insert to paste"
                : this.diagnostics.get(0).message();
        int hintColor = this.diagnostics.isEmpty()
                ? DesignerTheme.LABEL_MUTED
                : (this.diagnostics.get(0).severity() == DynamicDescriptionParser.DiagnosticSeverity.ERROR
                ? DesignerTheme.BADGE_ERROR : DesignerTheme.BADGE_WARN);
        DesignerTheme.drawMarqueeText(gui, this.font, Component.literal(hintText), innerLeft, this.statusHintY,
                innerRight, this.statusHintY + 10, hintColor, false, true);

        // --- Floating '<' / Autocomplete Popup on Top Stratum ---
        if (this.activeOverlay == null && isPopupVisible()) {
            renderMentionPopup(gui, mouseX, mouseY);
        }
    }

    private void renderTooltipPreviewCard(GuiGraphicsExtractor gui) {
        int cardX = this.previewCardX;
        int cardY = this.previewCardY;
        int cardW = this.previewCardW;
        int cardH = this.previewCardH;

        gui.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xF0100010);
        // Classic Minecraft purple tooltip border
        gui.fill(cardX, cardY, cardX + cardW, cardY + 1, 0xAA5000FF);
        gui.fill(cardX, cardY + cardH - 1, cardX + cardW, cardY + cardH, 0xAA28007F);
        gui.fillGradient(cardX, cardY, cardX + 1, cardY + cardH, 0xAA5000FF, 0xAA28007F);
        gui.fillGradient(cardX + cardW - 1, cardY, cardX + cardW, cardY + cardH, 0xAA5000FF, 0xAA28007F);

        int contentH = 22 + this.previewLines.size() * 11;
        int viewportH = Math.max(16, cardH - 8);
        boolean hasScroll = contentH > viewportH;
        double maxScroll = Math.max(0.0, contentH - viewportH);
        this.previewScroll = Mth.clamp(this.previewScroll, 0.0, maxScroll);

        int clipRight = cardX + cardW - (hasScroll ? 8 : 2);
        gui.enableScissor(cardX + 2, cardY + 2, clipRight, cardY + cardH - 2);

        int drawY = cardY + 5 - (int) this.previewScroll;
        ItemStack host = activeHostItem();
        gui.item(host, cardX + 5, drawY - 2);
        gui.text(this.font, host.getHoverName(), cardX + 24, drawY + 2, 0xFF55FFFF, true);
        drawY += 18;

        for (Component line : this.previewLines) {
            gui.text(this.font, line, cardX + 6, drawY, 0xFFFFFFFF, true);
            drawY += 11;
        }

        gui.disableScissor();

        if (hasScroll) {
            int trackX = cardX + cardW - 6;
            int trackTop = cardY + 3;
            int trackH = Math.max(10, cardH - 6);
            gui.fill(trackX, trackTop, trackX + 4, trackTop + trackH, DesignerTheme.CO_SCROLLBAR_TRACK);
            int thumbH = Math.max(14, (int) ((double) trackH * viewportH / contentH));
            int thumbY = trackTop + (int) Math.round((this.previewScroll / Math.max(1.0, maxScroll)) * Math.max(1, trackH - thumbH));
            gui.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, DesignerTheme.CO_SCROLLBAR_THUMB);
        }
    }

    @Override
    protected void renderCustomDetailPaneTooltip(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        if (isPopupVisible() && DesignerTheme.hitTest(mouseX, mouseY, this.popupX, this.popupY, this.popupW, this.popupH)) {
            return;
        }
        for (PaneBtnRect btn : this.paneButtons) {
            if (!btn.tooltip().isEmpty() && DesignerTheme.hitTest(mouseX, mouseY, btn.x(), btn.y(), btn.w(), btn.h())) {
                gui.setTooltipForNextFrame(this.font, List.of(Component.literal(btn.tooltip())), Optional.empty(), mouseX, mouseY);
                return;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Formatter & Host Item Dropdown Popovers
    // -------------------------------------------------------------------------

    private void openFormatterDropdown(int anchorX, int anchorY, int anchorH) {
        List<DesignerSuggestion> items = new ArrayList<>();
        for (int i = 0; i < this.formatters.size(); i++) {
            EnchantmentTooltipFormatter fmt = this.formatters.get(i);
            String sub = fmt.getId().toString() + (fmt.isEnabled() ? "" : " (disabled)");
            items.add(DesignerSuggestion.entry(String.valueOf(i), fmt.getDisplayName().getString(), sub, "Formatters", null, 0));
        }
        setActiveOverlay(new AutocompletePopover(
                this.font,
                anchorX,
                anchorY,
                anchorH,
                230,
                180,
                this.width,
                this.height,
                false,
                "",
                items,
                picked -> {
                    setActiveOverlay(null);
                    try {
                        int idx = Integer.parseInt(picked.value());
                        selectFormatter(idx);
                    } catch (NumberFormatException ignored) {}
                },
                () -> setActiveOverlay(null),
                null,
                null
        ));
    }

    private void selectFormatter(int idx) {
        if (idx < 0 || idx >= this.formatters.size() || idx == this.formatterIndex) {
            return;
        }
        String previousKey = activeTranslationKey();
        this.formatterIndex = idx;
        String newKey = activeTranslationKey();
        String fmtName = activeFormatter().getDisplayName().getString();
        this.previewScroll = 0.0;

        syncSyntaxContext();
        if (!newKey.equals(previousKey)) {
            String loaded = loadExistingTranslation();
            if (!this.dirty) {
                this.draftText = loaded;
                this.baselineText = loaded;
                this.dirty = false;
                if (this.editor != null) {
                    this.editor.setValueSilently(loaded);
                }
                String selectedPath = this.outlineTree != null ? this.outlineTree.getSelectedPath() : "pointers";
                this.undoHistory.reset(this.draftText, selectedPath);
                this.popupDismissedForTrigger = false;
                this.lastTriggerIndex = -1;
                showStatus(loaded.isEmpty()
                        ? "Switched to " + fmtName + " (no loaded translation)"
                        : "Loaded translation for " + fmtName, ValidationSeverity.INFO);
            } else {
                this.baselineText = loaded;
                this.dirty = !this.draftText.equals(this.baselineText);
                showStatus("Kept unsaved draft — use File ▸ Reload Formatter Translation to load " + fmtName + "'s key",
                        ValidationSeverity.WARNING);
            }
        }
        refreshLiveState(true);
    }

    private void openHostItemDropdown(int anchorX, int anchorY, int anchorH) {
        List<DesignerSuggestion> items = new ArrayList<>();
        for (int i = 0; i < this.hostItems.size(); i++) {
            ItemStack stack = this.hostItems.get(i);
            final Item iconItem = stack.getItem();
            items.add(DesignerSuggestion.entry(
                    String.valueOf(i),
                    stack.getHoverName().getString(),
                    "Preview host item",
                    "Items",
                    EditorIcon.ofItem(iconItem),
                    0
            ));
        }
        setActiveOverlay(new AutocompletePopover(
                this.font,
                anchorX,
                anchorY,
                anchorH,
                210,
                180,
                this.width,
                this.height,
                false,
                "",
                items,
                picked -> {
                    setActiveOverlay(null);
                    try {
                        int idx = Integer.parseInt(picked.value());
                        if (idx >= 0 && idx < this.hostItems.size()) {
                            this.hostItemIndex = idx;
                            refreshLiveState(false);
                        }
                    } catch (NumberFormatException ignored) {}
                },
                () -> setActiveOverlay(null),
                null,
                null
        ));
    }

    // -------------------------------------------------------------------------
    // Floating '<' / Ctrl+Space Autocomplete Popup
    // -------------------------------------------------------------------------

    private void updateMentionPopup() {
        if (this.editor == null || !this.editor.isFocused()) {
            this.filteredMentions = List.of();
            this.forcePopupOpen = false;
            return;
        }

        Optional<DescriptionTextArea.MentionContext> ctxOpt = this.editor.getActiveMention();
        if (ctxOpt.isEmpty() && !this.forcePopupOpen) {
            this.filteredMentions = List.of();
            this.lastTriggerIndex = -1;
            this.popupDismissedForTrigger = false;
            return;
        }

        int triggerIdx = ctxOpt.map(DescriptionTextArea.MentionContext::triggerIndex).orElse(this.editor.getCursorPosition());
        if (triggerIdx != this.lastTriggerIndex) {
            this.lastTriggerIndex = triggerIdx;
            this.popupDismissedForTrigger = false;
        }
        if (this.popupDismissedForTrigger && !this.forcePopupOpen) {
            this.filteredMentions = List.of();
            return;
        }

        String query = ctxOpt.map(DescriptionTextArea.MentionContext::query).orElse("").toLowerCase(Locale.ROOT);
        List<MentionItem> all = buildAllMentionItems();
        List<MentionItem> matches = new ArrayList<>();
        for (MentionItem item : all) {
            if (query.isEmpty()
                    || item.id.toLowerCase(Locale.ROOT).contains(query)
                    || item.displayLabel.toLowerCase(Locale.ROOT).contains(query)
                    || item.insertSnippet.toLowerCase(Locale.ROOT).contains(query)
                    || item.detail.toLowerCase(Locale.ROOT).contains(query)) {
                matches.add(item);
            }
        }

        this.filteredMentions = matches;
        if (matches.isEmpty()) {
            this.selectedMentionIndex = 0;
            this.mentionScrollOffset = 0;
        } else {
            this.selectedMentionIndex = Mth.clamp(this.selectedMentionIndex, 0, matches.size() - 1);
            clampMentionScroll();
        }
        computePopupBounds();
    }

    private List<MentionItem> buildAllMentionItems() {
        List<MentionItem> items = new ArrayList<>();

        for (Map.Entry<String, LevelBasedValue> entry : this.descriptionArgs.entrySet()) {
            String key = entry.getKey();
            LevelBasedValue lbv = entry.getValue();
            String singleVal = DynamicDescriptionParser.formatNumber(lbv.calculate(this.testLevel));
            items.add(new MentionItem(
                    MentionKind.VAL,
                    "val:" + key,
                    "<val:" + key + ">",
                    "Lv " + this.testLevel + " = " + singleVal,
                    "<val:" + key + ">",
                    0
            ));

            StringBuilder arr = new StringBuilder("[");
            for (int lvl = 1; lvl <= this.maxEnchantmentLevel; lvl++) {
                arr.append(DynamicDescriptionParser.formatNumber(lbv.calculate(lvl)));
                if (lvl < this.maxEnchantmentLevel) arr.append(", ");
            }
            arr.append("]");
            items.add(new MentionItem(
                    MentionKind.ARRAY,
                    "array:" + key,
                    "<array:" + key + ">",
                    arr.toString(),
                    "<array:" + key + ">",
                    0
            ));
        }

        for (DynamicDescriptionFormatter.ModifierMetadata meta : DynamicDescriptionFormatter.getValueModifierMetadata().values()) {
            items.add(new MentionItem(
                    MentionKind.VALUE_MOD,
                    meta.name(),
                    meta.syntaxHint(),
                    meta.description(),
                    meta.insertSnippet(),
                    meta.cursorBackOffset()
            ));
        }

        Map<String, DynamicDescriptionFormatter.ModifierMetadata> styles = new LinkedHashMap<>(DynamicDescriptionFormatter.getGlobalStyleModifierMetadata());
        styles.putAll(activeFormatter().getContextStyleMetadata());
        for (DynamicDescriptionFormatter.ModifierMetadata meta : styles.values()) {
            items.add(new MentionItem(
                    MentionKind.STYLE_MOD,
                    meta.name(),
                    meta.syntaxHint(),
                    meta.description(),
                    meta.insertSnippet(),
                    meta.cursorBackOffset()
            ));
        }

        return items;
    }

    private boolean isPopupVisible() {
        return !this.filteredMentions.isEmpty();
    }

    private void clampMentionScroll() {
        if (this.selectedMentionIndex < this.mentionScrollOffset) {
            this.mentionScrollOffset = this.selectedMentionIndex;
        } else if (this.selectedMentionIndex >= this.mentionScrollOffset + POPUP_MAX_VISIBLE) {
            this.mentionScrollOffset = this.selectedMentionIndex - POPUP_MAX_VISIBLE + 1;
        }
        int maxScroll = Math.max(0, this.filteredMentions.size() - POPUP_MAX_VISIBLE);
        this.mentionScrollOffset = Mth.clamp(this.mentionScrollOffset, 0, maxScroll);
    }

    private void computePopupBounds() {
        if (this.editor == null) return;
        int visibleRows = Math.min(POPUP_MAX_VISIBLE, this.filteredMentions.size());
        this.popupW = Math.min(270, Math.max(200, this.editorBoxW - 10));
        this.popupH = visibleRows * POPUP_ROW_H + 6;

        int anchorX = this.editor.getCaretScreenX();
        int anchorY = this.editor.getCaretScreenY() + 13;

        if (anchorX + this.popupW > this.width - 8) {
            anchorX = Math.max(8, this.width - this.popupW - 8);
        }
        if (anchorY + this.popupH > this.height - 30) {
            anchorY = Math.max(30, this.editor.getCaretScreenY() - this.popupH - 2);
        }
        this.popupX = anchorX;
        this.popupY = anchorY;
    }

    private void applySelectedMention() {
        if (!isPopupVisible() || this.editor == null) return;
        MentionItem chosen = this.filteredMentions.get(this.selectedMentionIndex);
        Optional<DescriptionTextArea.MentionContext> ctxOpt = this.editor.getActiveMention();
        this.suppressCoalescedUndo = true;
        try {
            if (ctxOpt.isPresent()) {
                DescriptionTextArea.MentionContext ctx = ctxOpt.get();
                this.editor.applyCompletion(ctx.triggerIndex(), ctx.cursorIndex(), chosen.insertSnippet, chosen.cursorBackOffset);
            } else {
                this.editor.insertSnippet(chosen.insertSnippet, chosen.cursorBackOffset);
            }
        } finally {
            this.suppressCoalescedUndo = false;
        }
        this.undoHistory.push(this.draftText, this.outlineTree != null ? this.outlineTree.getSelectedPath() : "pointers", "Insert " + chosen.displayLabel);
        this.forcePopupOpen = false;
        this.popupDismissedForTrigger = false;
        refreshLiveState(true);
    }

    private void dismissMentionPopup() {
        this.popupDismissedForTrigger = true;
        this.forcePopupOpen = false;
        this.filteredMentions = List.of();
    }

    private void renderMentionPopup(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        computePopupBounds();
        gui.nextStratum();

        gui.fill(this.popupX, this.popupY, this.popupX + this.popupW, this.popupY + this.popupH, POPUP_BG);
        DesignerTheme.drawBorder(gui, this.popupX, this.popupY, this.popupW, this.popupH, POPUP_BORDER);

        int visible = Math.min(POPUP_MAX_VISIBLE, this.filteredMentions.size());
        for (int i = 0; i < visible; i++) {
            int itemIdx = this.mentionScrollOffset + i;
            MentionItem item = this.filteredMentions.get(itemIdx);
            int rowY = this.popupY + 3 + i * POPUP_ROW_H;
            boolean selected = itemIdx == this.selectedMentionIndex;
            boolean hovered = mouseX >= this.popupX + 2 && mouseX <= this.popupX + this.popupW - 2
                    && mouseY >= rowY && mouseY < rowY + POPUP_ROW_H;

            if (selected) {
                gui.fill(this.popupX + 2, rowY, this.popupX + this.popupW - 2, rowY + POPUP_ROW_H, 0x90335599);
                gui.outline(this.popupX + 2, rowY, this.popupW - 4, POPUP_ROW_H, DesignerTheme.CO_ROW_FOCUSED_OUTLINE);
            } else if (hovered) {
                gui.fill(this.popupX + 2, rowY, this.popupX + this.popupW - 2, rowY + POPUP_ROW_H, 0x45334466);
            }

            gui.text(this.font, "[" + item.kind.badge + "]", this.popupX + 5, rowY + 2, item.kind.color, false);
            int labelX = this.popupX + 38;
            String label = DesignerTheme.trimToWidth(this.font, item.displayLabel, this.popupW - 44);
            gui.text(this.font, label, labelX, rowY + 1, 0xFFFFFFFF, false);

            String detail = DesignerTheme.trimToWidth(this.font, item.detail, this.popupW - 44);
            gui.text(this.font, detail, labelX, rowY + 9, 0xFF9999B0, false);
        }
    }

    // -------------------------------------------------------------------------
    // Custom Detail Pane Focus & Narration
    // -------------------------------------------------------------------------

    private List<PaneBtnRect> getFocusablePaneButtons() {
        List<PaneBtnRect> out = new ArrayList<>();
        for (PaneBtnRect btn : this.paneButtons) {
            if (btn.enabled()) {
                out.add(btn);
            }
        }
        out.sort(Comparator.comparingInt(PaneBtnRect::y).thenComparingInt(PaneBtnRect::x));
        return out;
    }

    private PaneBtnRect getFocusedPaneButton() {
        if (this.focusRegion != FocusRegion.DETAIL || this.detailSubFocus != DetailSubFocus.PANE_BUTTON) {
            return null;
        }
        List<PaneBtnRect> btns = getFocusablePaneButtons();
        if (btns.isEmpty()) return null;
        int idx = Mth.clamp(this.detailSubBtnIndex, 0, btns.size() - 1);
        return btns.get(idx);
    }

    @Override
    protected void clearCustomDetailFocus() {
        this.detailSubFocus = DetailSubFocus.NONE;
        if (this.editor != null) {
            this.editor.setFocused(false);
        }
        dismissMentionPopup();
    }

    @Override
    protected boolean enterCustomDetailFocus(boolean fromStart) {
        List<PaneBtnRect> btns = getFocusablePaneButtons();
        if (fromStart) {
            if (!btns.isEmpty()) {
                this.detailSubFocus = DetailSubFocus.PANE_BUTTON;
                this.detailSubBtnIndex = 0;
                if (this.editor != null) this.editor.setFocused(false);
                return true;
            }
            if (this.editor != null) {
                this.detailSubFocus = DetailSubFocus.EDITOR;
                this.editor.setFocused(true);
                return true;
            }
            return false;
        }
        if (this.editor != null) {
            this.detailSubFocus = DetailSubFocus.EDITOR;
            this.editor.setFocused(true);
            return true;
        }
        if (!btns.isEmpty()) {
            this.detailSubFocus = DetailSubFocus.PANE_BUTTON;
            this.detailSubBtnIndex = btns.size() - 1;
            return true;
        }
        return false;
    }

    @Override
    protected boolean moveCustomDetailFocus(int delta) {
        List<PaneBtnRect> btns = getFocusablePaneButtons();
        if (this.detailSubFocus == DetailSubFocus.PANE_BUTTON) {
            int next = this.detailSubBtnIndex + delta;
            if (next >= 0 && next < btns.size()) {
                this.detailSubBtnIndex = next;
                this.triggerImmediateNarration(true);
                return true;
            }
            if (delta > 0 && this.editor != null) {
                this.detailSubFocus = DetailSubFocus.EDITOR;
                this.editor.setFocused(true);
                this.triggerImmediateNarration(true);
                return true;
            }
            return false;
        }
        if (this.detailSubFocus == DetailSubFocus.EDITOR) {
            if (delta < 0 && !btns.isEmpty()) {
                if (this.editor != null) this.editor.setFocused(false);
                dismissMentionPopup();
                this.detailSubFocus = DetailSubFocus.PANE_BUTTON;
                this.detailSubBtnIndex = btns.size() - 1;
                this.triggerImmediateNarration(true);
                return true;
            }
            return false;
        }
        return false;
    }

    @Override
    protected void narrateCustomDetailPane(NarrationElementOutput output) {
        if (this.activeOverlay == null && isPopupVisible() && !this.filteredMentions.isEmpty()) {
            int idx = Mth.clamp(this.selectedMentionIndex, 0, this.filteredMentions.size() - 1);
            MentionItem item = this.filteredMentions.get(idx);
            output.add(NarratedElementType.TITLE, Component.literal(item.displayLabel + ", " + item.kind.badge + " autocomplete suggestion"));
            output.add(NarratedElementType.POSITION, Component.literal((idx + 1) + " of " + this.filteredMentions.size()));
            if (item.detail != null && !item.detail.isEmpty()) {
                output.add(NarratedElementType.HINT, Component.literal(item.detail));
            }
            output.add(NarratedElementType.USAGE, Component.literal("Up and Down arrows to choose, Enter or Tab to insert, Escape to close"));
            return;
        }
        if (this.detailSubFocus == DetailSubFocus.PANE_BUTTON) {
            List<PaneBtnRect> btns = getFocusablePaneButtons();
            if (!btns.isEmpty()) {
                int idx = Mth.clamp(this.detailSubBtnIndex, 0, btns.size() - 1);
                PaneBtnRect btn = btns.get(idx);
                String title;
                if (!btn.icon().isEmpty()) {
                    title = "Preview host item: " + activeHostItem().getHoverName().getString();
                } else if ("-".equals(btn.label())) {
                    title = "Decrease preview level (level " + this.testLevel + ")";
                } else if ("+".equals(btn.label())) {
                    title = "Increase preview level (level " + this.testLevel + ")";
                } else {
                    title = btn.label();
                }
                output.add(NarratedElementType.TITLE, Component.literal(title + ", button"));
                output.add(NarratedElementType.POSITION, Component.literal((idx + 1) + " of " + btns.size() + " in description builder toolbar"));
                if (!btn.tooltip().isEmpty()) {
                    output.add(NarratedElementType.HINT, Component.literal(btn.tooltip()));
                }
                output.add(NarratedElementType.USAGE, Component.literal("Press Enter or Space to activate, Tab to move focus"));
                return;
            }
        }
        if (this.detailSubFocus == DetailSubFocus.EDITOR && this.editor != null) {
            this.editor.updateNarration(output);
            if (!this.diagnostics.isEmpty()) {
                output.add(NarratedElementType.HINT, Component.literal(this.diagnostics.get(0).message()));
            }
            output.add(NarratedElementType.USAGE, Component.literal(
                    "Type template text, press " + DesignerShortcuts.label(Config.KEY_TRIGGER_AUTOCOMPLETE)
                            + " for autocomplete, Tab to move focus"));
        }
    }

    // -------------------------------------------------------------------------
    // Input Routing (Mention Popup + Vertically Split Right Pane)
    // -------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (this.activeOverlay == null && isPopupVisible() && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            double mx = event.x();
            double my = event.y();
            if (mx >= this.popupX && mx <= this.popupX + this.popupW && my >= this.popupY && my <= this.popupY + this.popupH) {
                int relRow = (int) ((my - (this.popupY + 3)) / POPUP_ROW_H);
                int idx = this.mentionScrollOffset + relRow;
                if (idx >= 0 && idx < this.filteredMentions.size()) {
                    this.selectedMentionIndex = idx;
                    DesignerTheme.playClickSound();
                    applySelectedMention();
                    this.triggerImmediateNarration(true);
                    return true;
                }
            } else {
                dismissMentionPopup();
            }
        }
        return super.mouseClicked(event, isDoubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.activeOverlay == null && isPopupVisible()
                && mouseX >= this.popupX && mouseX <= this.popupX + this.popupW
                && mouseY >= this.popupY && mouseY <= this.popupY + this.popupH) {
            int maxScroll = Math.max(0, this.filteredMentions.size() - POPUP_MAX_VISIBLE);
            this.mentionScrollOffset = Mth.clamp(this.mentionScrollOffset - (int) Math.signum(scrollY), 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.activeOverlay == null) {
            if (DesignerShortcuts.matches(Config.KEY_TRIGGER_AUTOCOMPLETE, event) && this.editor != null && this.editor.isFocused()) {
                this.forcePopupOpen = true;
                this.popupDismissedForTrigger = false;
                updateMentionPopup();
                this.triggerImmediateNarration(true);
                return true;
            }
            if (isPopupVisible()) {
                switch (event.key()) {
                    case InputConstants.KEY_UP -> {
                        this.selectedMentionIndex = (this.selectedMentionIndex - 1 + this.filteredMentions.size()) % this.filteredMentions.size();
                        clampMentionScroll();
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    case InputConstants.KEY_DOWN -> {
                        this.selectedMentionIndex = (this.selectedMentionIndex + 1) % this.filteredMentions.size();
                        clampMentionScroll();
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    case InputConstants.KEY_TAB -> {
                        if (!event.hasShiftDown()) {
                            applySelectedMention();
                            this.triggerImmediateNarration(true);
                            return true;
                        }
                        dismissMentionPopup();
                    }
                    case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                        applySelectedMention();
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    case InputConstants.KEY_ESCAPE -> {
                        dismissMentionPopup();
                        this.triggerImmediateNarration(true);
                        return true;
                    }
                    default -> {}
                }
            }
        }
        return super.keyPressed(event);
    }

    @Override
    protected boolean mouseClickedCustomDetailPane(MouseButtonEvent event, boolean isDoubleClick) {
        for (PaneBtnRect btn : this.paneButtons) {
            if (DesignerTheme.hitTest(event.x(), event.y(), btn.x(), btn.y(), btn.w(), btn.h())) {
                if (btn.enabled()) {
                    markCustomDetailFocused();
                    this.detailSubFocus = DetailSubFocus.PANE_BUTTON;
                    List<PaneBtnRect> focusable = getFocusablePaneButtons();
                    int idx = focusable.indexOf(btn);
                    if (idx >= 0) this.detailSubBtnIndex = idx;
                    if (this.editor != null) this.editor.setFocused(false);
                    DesignerTheme.playClickSound();
                    btn.onClick().run();
                }
                return true;
            }
        }
        if (this.editor != null) {
            boolean insideEditor = DesignerTheme.hitTest(event.x(), event.y(), this.editorBoxX, this.editorBoxY, this.editorBoxW, this.editorBoxH);
            if (insideEditor && this.editor.mouseClicked(event, isDoubleClick)) {
                markCustomDetailFocused();
                this.detailSubFocus = DetailSubFocus.EDITOR;
                this.editor.setFocused(true);
                updateMentionPopup();
                this.triggerImmediateNarration(true);
                return true;
            }
            if (!insideEditor) {
                this.editor.setFocused(false);
                updateMentionPopup();
            }
        }
        return false;
    }

    @Override
    protected boolean mouseDraggedCustomDetailPane(MouseButtonEvent event, double dragX, double dragY) {
        return this.editor != null && this.editor.mouseDragged(event, dragX, dragY);
    }

    @Override
    protected boolean mouseReleasedCustomDetailPane(MouseButtonEvent event) {
        return this.editor != null && this.editor.mouseReleased(event);
    }

    @Override
    protected boolean mouseScrolledCustomDetailPane(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (DesignerTheme.hitTest(mouseX, mouseY, this.previewCardX, this.previewCardY, this.previewCardW, this.previewCardH)) {
            int contentH = 22 + this.previewLines.size() * 11;
            int viewportH = Math.max(16, this.previewCardH - 8);
            double maxScroll = Math.max(0.0, contentH - viewportH);
            this.previewScroll = Mth.clamp(this.previewScroll - scrollY * 14.0, 0.0, maxScroll);
            return true;
        }
        return this.editor != null && this.editor.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected boolean keyPressedCustomDetailPane(KeyEvent event) {
        if (this.detailSubFocus == DetailSubFocus.PANE_BUTTON) {
            List<PaneBtnRect> btns = getFocusablePaneButtons();
            if (!btns.isEmpty()) {
                int idx = Mth.clamp(this.detailSubBtnIndex, 0, btns.size() - 1);
                int key = event.key();
                if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                    DesignerTheme.playClickSound();
                    btns.get(idx).onClick().run();
                    return true;
                }
                if (key == InputConstants.KEY_RIGHT) {
                    this.detailSubBtnIndex = (idx + 1) % btns.size();
                    this.triggerImmediateNarration(true);
                    return true;
                }
                if (key == InputConstants.KEY_LEFT) {
                    this.detailSubBtnIndex = Math.floorMod(idx - 1, btns.size());
                    this.triggerImmediateNarration(true);
                    return true;
                }
            }
            return false;
        }
        if (this.detailSubFocus == DetailSubFocus.EDITOR && this.editor != null && this.editor.isFocused()) {
            boolean handled = this.editor.keyPressed(event);
            if (handled) updateMentionPopup();
            return handled;
        }
        return false;
    }

    @Override
    protected boolean charTypedCustomDetailPane(CharacterEvent event) {
        if (this.detailSubFocus == DetailSubFocus.EDITOR && this.editor != null && this.editor.isFocused()) {
            boolean handled = this.editor.charTyped(event);
            if (handled) updateMentionPopup();
            return handled;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Export, Merge & Clipboard Actions
    // -------------------------------------------------------------------------

    private void exportTimestampedJson() {
        String namespace = this.enchantmentId.getNamespace();
        String key = activeTranslationKey();
        Path dir = Paths.get("enchantment_core", "export", namespace, "lang");
        String fileName = "en_us_" + LocalDateTime.now().format(FILE_TIMESTAMP) + ".json";
        Path file = dir.resolve(fileName);

        JsonObject root = new JsonObject();
        root.addProperty(key, this.draftText);

        try {
            Files.createDirectories(dir);
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
            this.baselineText = this.draftText;
            this.dirty = false;
            showStatus("Exported: " + file.getFileName(), ValidationSeverity.INFO);
            sendClickableChatPath("Exported enchantment description to:\n", file.toAbsolutePath().toString());
        } catch (IOException e) {
            Constants.LOG.error("Failed to export enchantment description JSON", e);
            showStatus("Export failed: " + e.getMessage(), ValidationSeverity.ERROR);
        }
    }

    private boolean mergeIntoDescriptionKeys() {
        String namespace = this.enchantmentId.getNamespace();
        String key = activeTranslationKey();
        Path dir = Paths.get("enchantment_core", "export", namespace);
        Path file = dir.resolve("description_keys.json");

        JsonObject root = new JsonObject();
        try {
            Files.createDirectories(dir);
            if (Files.exists(file)) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    JsonElement parsed = JsonParser.parseReader(reader);
                    if (parsed != null && parsed.isJsonObject()) {
                        root = parsed.getAsJsonObject();
                    }
                }
            }
            root.addProperty(key, this.draftText);
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
            this.baselineText = this.draftText;
            this.dirty = false;
            showStatus("Merged key into description_keys.json", ValidationSeverity.INFO);
            sendClickableChatPath("Merged description key into:\n", file.toAbsolutePath().toString());
            return true;
        } catch (IOException e) {
            Constants.LOG.error("Failed to merge description key into description_keys.json", e);
            showStatus("Merge failed: " + e.getMessage(), ValidationSeverity.ERROR);
            return false;
        }
    }

    private void copyJsonEntry() {
        String entry = GSON.toJson(activeTranslationKey()) + ": " + GSON.toJson(this.draftText);
        Minecraft.getInstance().keyboardHandler.setClipboard(entry);
        showStatus("Copied JSON entry to clipboard", ValidationSeverity.INFO);
    }

    private void copyTemplateText() {
        Minecraft.getInstance().keyboardHandler.setClipboard(this.draftText);
        showStatus("Copied template text to clipboard", ValidationSeverity.INFO);
    }

    private void openExportsFolder() {
        try {
            Path dir = Paths.get("enchantment_core", "export", this.enchantmentId.getNamespace());
            johnsmith.enchantmentcore.client.design.DesignStorage.openDirectory(dir);
        } catch (Exception e) {
            showStatus("Could not open folder: " + e.getMessage(), ValidationSeverity.ERROR);
        }
    }

    private void reloadExistingTranslation() {
        String loaded = loadExistingTranslation();
        this.draftText = loaded;
        this.baselineText = loaded;
        this.dirty = false;
        if (this.editor != null) {
            this.editor.setValueSilently(loaded);
        }
        this.popupDismissedForTrigger = false;
        this.lastTriggerIndex = -1;
        String selectedPath = this.outlineTree != null ? this.outlineTree.getSelectedPath() : "pointers";
        this.undoHistory.push(this.draftText, selectedPath, "Reload Translation");
        refreshLiveState(true);
        String fmtName = activeFormatter().getDisplayName().getString();
        showStatus(loaded.isEmpty()
                ? "Reloaded " + fmtName + " (no loaded translation)"
                : "Reloaded translation for " + fmtName, ValidationSeverity.WARNING);
    }

    private void sendClickableChatPath(String prefix, String absPath) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(
                    Component.literal(prefix)
                            .append(Component.literal(absPath).withStyle(style -> style
                                    .withColor(Config.LINK_COLOR.get())
                                    .withUnderlined(true)
                                    .withClickEvent(new ClickEvent.CopyToClipboard(absPath))
                                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy file path")))))
            );
        }
    }
}
